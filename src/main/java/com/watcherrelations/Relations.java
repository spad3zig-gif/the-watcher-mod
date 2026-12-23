package com.watcherrelations;

import com.doctornowhere.entity.CollectorEntity;
import com.doctornowhere.entity.ForsakenEntity;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarSave;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import net.minecraft.entity.LivingEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.WorldSavePath;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * What an admin has decided about a player and a faction. How well somebody is liked is The Watcher's own number and stays
 * there; only the things its rules cannot say are kept here, in a file of their own beside the world.
 */
public final class Relations {
	/** The five things an admin can pick. */
	public enum Level {
		ALLY("Ally", 100), FRIENDLY("Friendly", 60), NEUTRAL("Neutral", 0), HOSTILE("Hostile", -60), ENEMY("Enemy", -100);

		public final String title;
		public final int standing;

		Level(String title, int standing) {
			this.title = title;
			this.standing = standing;
		}
	}

	/**
	 * ALLY: never shoots first, whatever happens. PASS: a side that shoots strangers, or is at war with theirs, makes an
	 * exception for as long as they behave. ENEMY: shoots on sight, whatever happens.
	 */
	enum Rule { ALLY, PASS, ENEMY }

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static Map<String, Map<String, Rule>> rules = new HashMap<>();
	private static Path file;
	private static boolean dirty;

	private Relations() {}

	static void load(MinecraftServer server) {
		file = server.getSavePath(WorldSavePath.ROOT).resolve("watcher_relations.json");
		rules = new HashMap<>();
		if (!Files.exists(file)) return;
		try {
			Map<String, Map<String, Rule>> m = GSON.fromJson(Files.readString(file), new TypeToken<Map<String, Map<String, Rule>>>() {}.getType());
			if (m != null) m.forEach((k, v) -> {
				if (v != null) rules.put(k, new HashMap<>(v));
			});
		} catch (IOException | JsonParseException e) {
			RelationsMod.LOGGER.error("Could not read {}. Nobody has any special relations until it is fixed.", file, e);
		}
	}

	static void clear() {
		dirty = false;
		rules = new HashMap<>();
		file = null;
	}

	/** Everything that changes in one go is written once, at the end of the tick. */
	private static void changed() {
		dirty = true;
	}

	static void write() {
		if (file == null || !dirty) return;
		dirty = false;
		try {
			Path t = file.resolveSibling(file.getFileName() + ".tmp");
			Files.writeString(t, GSON.toJson(rules));
			Files.move(t, file, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			RelationsMod.LOGGER.error("Could not save {}", file, e);
		}
		if (War.get() != null) War.get().write(); // so both halves are always from the same moment
	}

	private static Rule rule(UUID who, Faction f) {
		Map<String, Rule> m = rules.get(who.toString());
		return m == null ? null : m.get(f.id);
	}

	private static void rule(ServerPlayerEntity p, Faction f, Rule r) {
		Map<String, Rule> m = rules.computeIfAbsent(p.getUuidAsString(), k -> new HashMap<>());
		if (r == null) m.remove(f.id);
		else m.put(f.id, r);
		if (m.isEmpty()) rules.remove(p.getUuidAsString());
	}

	/** @return whether they shoot this player on sight, or null when The Watcher's own rules decide */
	public static Boolean shoots(ServerPlayerEntity p, Faction f) {
		Rule r = f == null ? null : rule(p.getUuid(), f);
		if (r == null || War.get() == null) return null;
		return switch (r) {
			case ALLY -> false;
			case ENEMY -> true;
			case PASS -> wantedFor(p, f) > 0 || standing(p, f) <= -50;
		};
	}

	/** Raiders are not soldiers and never ask the war. The one exception: somebody who has just hit them. */
	public static boolean leavesAlone(LivingEntity who, LivingEntity target) {
		if (!(target instanceof ServerPlayerEntity p) || !(who instanceof CollectorEntity) && !(who instanceof ForsakenEntity)) return false;
		return who.getAttacker() != p && Boolean.FALSE.equals(shoots(p, who instanceof CollectorEntity ? Faction.COLLECTORS : Faction.FORSAKEN));
	}

	// ---------------------------------------------------------------- reading

	private static WarSave.Person person(ServerPlayerEntity p) {
		return War.get().person(p);
	}

	public static int standing(ServerPlayerEntity p, Faction f) {
		return person(p).standing.getOrDefault(f.id, 0);
	}

	public static boolean member(ServerPlayerEntity p, Faction f) {
		return f.id.equals(person(p).faction);
	}

	/** @return for how many more seconds they are being hunted by this faction */
	public static int wantedFor(ServerPlayerEntity p, Faction f) {
		return (int) Math.max(0, (person(p).wanted.getOrDefault(f.id, 0L) - War.get().world.getTime() + 19) / 20);
	}

	private static boolean atWar(ServerPlayerEntity p, Faction f) {
		Faction mine = person(p).faction == null ? null : Faction.byId(person(p).faction);
		return mine != null && mine != f && War.rivals(mine, f);
	}

	/** In a few words, what would happen if they walked in now. */
	public static String now(ServerPlayerEntity p, Faction f) {
		Rule r = rule(p.getUuid(), f);
		int s = standing(p, f);
		if (r == Rule.ENEMY) return "Enemy, always";
		if (r == Rule.ALLY) return "Ally, always";
		if (wantedFor(p, f) > 0) return "Hunting them for " + wantedFor(p, f) + " more seconds";
		if (member(p, f)) return "Member";
		if (r == null && atWar(p, f)) return "Hostile, at war with their faction";
		if (r == null && f.hostileToStrangers()) return "Hostile to every stranger";
		return s <= -50 ? "Hostile" : s >= 30 ? "Friendly" : "Neutral";
	}

	// ---------------------------------------------------------------- changing

	public static void set(ServerPlayerEntity p, Faction f, Level l) {
		WarSave.Person w = person(p);
		w.standing.put(f.id, l.standing);
		w.wanted.remove(f.id);
		if (l.standing < 0 && member(p, f)) w.faction = null; // nobody shoots at their own
		boolean strangers = f.hostileToStrangers() || atWar(p, f);
		rule(p, f, switch (l) {
			case ALLY -> Rule.ALLY;
			case ENEMY -> Rule.ENEMY;
			case FRIENDLY, NEUTRAL -> strangers ? Rule.PASS : null;
			case HOSTILE -> null;
		});
		changed();
	}

	/** Only the number. Everything else about the two of them stays as it is. */
	public static void number(ServerPlayerEntity p, Faction f, int to) {
		person(p).standing.put(f.id, Math.max(-100, Math.min(100, to)));
		changed();
	}

	public static void join(ServerPlayerEntity p, Faction f) {
		WarSave.Person w = person(p);
		w.faction = f.id;
		w.joined = War.get().day();
		w.deserterUntil = 0;
		w.wanted.remove(f.id);
		w.standing.merge(f.id, 25, Math::max);
		if (rule(p.getUuid(), f) == Rule.ENEMY) rule(p, f, null);
		changed();
	}

	/** Out, without being called a deserter. */
	public static void leave(ServerPlayerEntity p) {
		person(p).faction = null;
		person(p).deserterUntil = 0;
		changed();
	}

	/** Calls off whoever is hunting them. */
	public static void forgive(ServerPlayerEntity p, Faction f) {
		person(p).wanted.remove(f.id);
		changed();
	}

	/** As if they had only just arrived. */
	public static void reset(ServerPlayerEntity p) {
		WarSave.Person w = person(p);
		w.standing.clear();
		w.wanted.clear();
		w.faction = null;
		w.deserterUntil = 0;
		rules.remove(p.getUuidAsString());
		changed();
	}
}
