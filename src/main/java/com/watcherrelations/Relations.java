package com.watcherrelations;

import com.doctornowhere.entity.CollectorEntity;
import com.doctornowhere.entity.ForsakenEntity;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.doctornowhere.war.WarSave;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import net.minecraft.entity.LivingEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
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
	public enum Rule { ALLY, PASS, ENEMY }

	/** What can be allowed or refused by itself, whatever they think of somebody. */
	public enum Door {
		TRADE("Trading", "They sell to them"), ENTER("Their towns", "They let them walk in"), ARMORY("The armory", "They open it when asked"), MISSIONS("Missions", "They have work for them");

		public final String title, about;

		Door(String title, String about) {
			this.title = title;
			this.about = about;
		}
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static Data data = new Data();
	private static Path file;
	private static boolean dirty;
	/** How long somebody has been standing in a town that does not want them, in seconds. */
	private static final Map<UUID, Integer> INSIDE = new HashMap<>();
	private static final int LEAVE = 10;

	private Relations() {}

	public static Data data() {
		return data;
	}

	static void load(MinecraftServer server) {
		file = server.getSavePath(WorldSavePath.ROOT).resolve("watcher_relations.json");
		data = new Data();
		if (!Files.exists(file)) return;
		try {
			JsonObject o = GSON.fromJson(Files.readString(file), JsonObject.class);
			if (o == null) return;
			if (o.has("version")) {
				Data d = GSON.fromJson(o, Data.class);
				if (d != null) data = d;
			} else { // before 1.2 there were only the rules
				Map<String, Map<String, Rule>> m = GSON.fromJson(o, new TypeToken<Map<String, Map<String, Rule>>>() {}.getType());
				if (m != null) m.forEach((k, v) -> {
					if (v != null) data.rules.put(k, new HashMap<>(v));
				});
			}
		} catch (IOException | JsonParseException e) {
			RelationsMod.LOGGER.error("Could not read {}. Nobody has any special relations until it is fixed.", file, e);
			data = new Data();
			file = file.resolveSibling("watcher_relations_new.json"); // and the broken one is left alone
		}
	}

	static void clear() {
		dirty = false;
		data = new Data();
		file = null;
		INSIDE.clear();
	}

	/** Everything that changes in one go is written once, at the end of the tick. */
	static void changed() {
		dirty = true;
	}

	static void write() {
		if (file == null || !dirty) return;
		dirty = false;
		try {
			Path t = file.resolveSibling(file.getFileName() + ".tmp");
			Files.writeString(t, GSON.toJson(data));
			Files.move(t, file, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			RelationsMod.LOGGER.error("Could not save {}", file, e);
		}
		if (War.get() != null) War.get().write(); // so both halves are always from the same moment
	}

	private static Rule rule(UUID who, Faction f) {
		Map<String, Rule> m = data.rules.get(who.toString());
		return m == null ? null : m.get(f.id);
	}

	private static void rule(UUID who, Faction f, Rule r) {
		Map<String, Rule> m = data.rules.computeIfAbsent(who.toString(), k -> new HashMap<>());
		if (r == null) m.remove(f.id);
		else m.put(f.id, r);
		if (m.isEmpty()) data.rules.remove(who.toString());
	}

	/** @return yes, no, or null when it is left to them */
	public static Boolean door(UUID who, Faction f, Door d) {
		var m = data.doors.get(who.toString());
		var n = m == null || f == null ? null : m.get(f.id);
		return n == null ? null : n.get(d.name());
	}

	public static void door(Who w, Faction f, Door d, Boolean yes) {
		var m = data.doors.computeIfAbsent(w.key(), k -> new HashMap<>());
		var n = m.computeIfAbsent(f.id, k -> new HashMap<>());
		if (yes == null) n.remove(d.name());
		else n.put(d.name(), yes);
		if (n.isEmpty()) m.remove(f.id);
		if (m.isEmpty()) data.doors.remove(w.key());
		changed();
	}

	/** Whether somebody is between the houses of a town of theirs. */
	private static boolean inside(ServerPlayerEntity p, Faction f) {
		WarMap.Site s = War.get().siteAt(p);
		return s != null && !War.get().town(s).overrun && War.get().owner(s) == f;
	}

	/** @return whether they shoot this player on sight, or null when The Watcher's own rules decide */
	public static Boolean shoots(ServerPlayerEntity p, Faction f) {
		if (f == null || War.get() == null) return null;
		Rule r = rule(p.getUuid(), f);
		if (r == Rule.ALLY) return false;
		if (r == Rule.ENEMY) return true;
		Boolean in = door(p.getUuid(), f, Door.ENTER);
		if (in != null && inside(p, f)) {
			if (!in && INSIDE.getOrDefault(p.getUuid(), 0) > LEAVE) return true;
			if (in) return wantedFor(Who.of(p), f) > 0;
		}
		return r == null ? null : wantedFor(Who.of(p), f) > 0 || standing(Who.of(p), f) <= -50;
	}

	/** Once a second: whoever is not wanted in a town is told so, and has a moment to turn round. */
	static void second(MinecraftServer server) {
		War war = War.get();
		if (war == null) return;
		for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
			String n = p.getGameProfile().name();
			if (!n.equals(data.names.put(p.getUuidAsString(), n))) changed();
			WarMap.Site s = data.doors.containsKey(p.getUuidAsString()) && !p.isCreative() && !p.isSpectator() ? war.siteAt(p) : null;
			if (s == null || war.town(s).overrun || !Boolean.FALSE.equals(door(p.getUuid(), war.owner(s), Door.ENTER)) || rule(p.getUuid(), war.owner(s)) == Rule.ALLY) {
				INSIDE.remove(p.getUuid());
				continue;
			}
			int k = INSIDE.merge(p.getUuid(), 1, Integer::sum);
			if (k == 1) p.sendMessage(Text.literal(War.title(war.owner(s)) + " do not want you in " + s.name() + ". You have " + LEAVE + " seconds to turn round.").formatted(Formatting.RED), false);
			else if (k <= LEAVE) p.sendMessage(Text.literal("Leave " + s.name() + ": " + (LEAVE + 1 - k)).formatted(Formatting.RED), true);
			else if (k == LEAVE + 1) p.sendMessage(Text.literal("They have stopped asking.").formatted(Formatting.DARK_RED), false);
		}
		long now = war.world.getTime();
		for (Data.Timed t : java.util.List.copyOf(data.timed)) if (t.until <= now) {
			data.timed.remove(t);
			for (Data.Pair b : t.before) {
				restore(b);
				tell(b.who, Faction.byId(b.faction));
			}
			changed();
			History.note("The clock", "Time is up: " + t.text);
		}
	}

	/** Raiders are not soldiers and never ask the war. The one exception: somebody who has just hit them. */
	public static boolean leavesAlone(LivingEntity who, LivingEntity target) {
		if (!(target instanceof ServerPlayerEntity p) || !(who instanceof CollectorEntity) && !(who instanceof ForsakenEntity)) return false;
		return who.getAttacker() != p && Boolean.FALSE.equals(shoots(p, who instanceof CollectorEntity ? Faction.COLLECTORS : Faction.FORSAKEN));
	}

	// ---------------------------------------------------------------- reading

	private static WarSave.Person person(Who w) {
		return War.get().save.person(w.id());
	}

	public static int standing(Who w, Faction f) {
		return person(w).standing.getOrDefault(f.id, 0);
	}

	public static int standing(ServerPlayerEntity p, Faction f) {
		return standing(Who.of(p), f);
	}

	public static boolean member(Who w, Faction f) {
		return f.id.equals(person(w).faction);
	}

	public static boolean member(ServerPlayerEntity p, Faction f) {
		return member(Who.of(p), f);
	}

	/** @return for how many more seconds they are being hunted by this faction */
	public static int wantedFor(Who w, Faction f) {
		return (int) Math.max(0, (person(w).wanted.getOrDefault(f.id, 0L) - War.get().world.getTime() + 19) / 20);
	}

	private static boolean atWar(Who w, Faction f) {
		Faction mine = person(w).faction == null ? null : Faction.byId(person(w).faction);
		return mine != null && mine != f && War.rivals(mine, f);
	}

	/** In a few words, what would happen if they walked in now. */
	public static String now(Who w, Faction f) {
		Rule r = rule(w.id(), f);
		int s = standing(w, f);
		if (r == Rule.ENEMY) return "Enemy, always";
		if (r == Rule.ALLY) return "Ally, always";
		if (wantedFor(w, f) > 0) return "Hunting them for " + wantedFor(w, f) + " more seconds";
		if (member(w, f)) return "Member";
		if (r == null && atWar(w, f)) return "Hostile, at war with their faction";
		if (r == null && f.hostileToStrangers()) return "Hostile to every stranger";
		return s <= -50 ? "Hostile" : s >= 30 ? "Friendly" : "Neutral";
	}

	public static String now(ServerPlayerEntity p, Faction f) {
		return now(Who.of(p), f);
	}

	/** @return how many more minutes this lasts, or 0 when nothing is going to end */
	public static int minutesLeft(Who w, Faction f) {
		for (Data.Timed t : data.timed) for (Data.Pair b : t.before) if (b.who.equals(w.key()) && b.faction.equals(f.id)) return (int) Math.max(1, (t.until - War.get().world.getTime() + 1199) / 1200);
		return 0;
	}

	// ---------------------------------------------------------------- changing

	public static void set(Who p, Faction f, Level l) {
		WarSave.Person w = person(p);
		w.standing.put(f.id, l.standing);
		w.wanted.remove(f.id);
		if (l.standing < 0 && member(p, f)) w.faction = null; // nobody shoots at their own
		boolean strangers = f.hostileToStrangers() || atWar(p, f);
		rule(p.id(), f, switch (l) {
			case ALLY -> Rule.ALLY;
			case ENEMY -> Rule.ENEMY;
			case FRIENDLY, NEUTRAL -> strangers ? Rule.PASS : null;
			case HOSTILE -> null;
		});
		changed();
	}

	public static void set(ServerPlayerEntity p, Faction f, Level l) {
		set(Who.of(p), f, l);
	}

	/** Only the number. Everything else about the two of them stays as it is. */
	public static void number(Who p, Faction f, int to) {
		person(p).standing.put(f.id, Math.max(-100, Math.min(100, to)));
		changed();
	}

	public static void join(Who p, Faction f) {
		WarSave.Person w = person(p);
		w.faction = f.id;
		w.joined = War.get().day();
		w.deserterUntil = 0;
		w.wanted.remove(f.id);
		w.standing.merge(f.id, 25, Math::max);
		if (rule(p.id(), f) == Rule.ENEMY) rule(p.id(), f, null);
		changed();
	}

	/** Out, without being called a deserter. */
	public static void leave(Who p) {
		person(p).faction = null;
		person(p).deserterUntil = 0;
		changed();
	}

	/** Calls off whoever is hunting them. */
	public static void forgive(Who p, Faction f) {
		person(p).wanted.remove(f.id);
		changed();
	}

	/** As if they had only just arrived. */
	public static void reset(Who p) {
		WarSave.Person w = person(p);
		w.standing.clear();
		w.wanted.clear();
		w.faction = null;
		w.deserterUntil = 0;
		data.rules.remove(p.key());
		data.doors.remove(p.key());
		data.timed.forEach(t -> t.before.removeIf(b -> b.who.equals(p.key())));
		data.timed.removeIf(t -> t.before.isEmpty());
		changed();
	}

	// ---------------------------------------------------------------- how it was before

	static Data.Pair before(Who w, Faction f) {
		Data.Pair b = new Data.Pair();
		WarSave.Person q = person(w);
		b.who = w.key();
		b.faction = f.id;
		b.standing = q.standing.get(f.id);
		b.wanted = q.wanted.getOrDefault(f.id, 0L);
		b.member = member(w, f);
		b.rule = rule(w.id(), f);
		var m = data.doors.get(w.key());
		b.doors = m == null || !m.containsKey(f.id) ? null : new HashMap<>(m.get(f.id));
		return b;
	}

	static void restore(Data.Pair b) {
		Faction f = Faction.byId(b.faction);
		if (f == null || War.get() == null) return;
		UUID id = UUID.fromString(b.who);
		WarSave.Person q = War.get().save.person(id);
		if (b.standing == null) q.standing.remove(f.id);
		else q.standing.put(f.id, b.standing);
		if (b.wanted > War.get().world.getTime()) q.wanted.put(f.id, b.wanted);
		else q.wanted.remove(f.id);
		if (b.member && q.faction == null) q.faction = f.id;
		rule(id, f, b.rule);
		var m = data.doors.computeIfAbsent(b.who, k -> new HashMap<>());
		if (b.doors == null || b.doors.isEmpty()) m.remove(f.id);
		else m.put(f.id, new HashMap<>(b.doors));
		if (m.isEmpty()) data.doors.remove(b.who);
		changed();
	}

	/** Whatever was going to end between these two does not any more. */
	static void forgetClock(String who, String faction) {
		data.timed.forEach(t -> t.before.removeIf(b -> b.who.equals(who) && b.faction.equals(faction)));
		data.timed.removeIf(t -> t.before.isEmpty());
	}

	/** @param was how it is to be again when the time is up */
	static void clock(java.util.List<Data.Pair> was, int minutes, String text) {
		Data.Timed t = new Data.Timed();
		for (Data.Pair b : was) {
			Data.Pair first = b; // a change on top of a change goes back to what was before both
			for (Data.Timed o : data.timed) for (Data.Pair x : o.before) if (x.who.equals(b.who) && x.faction.equals(b.faction)) first = x;
			t.before.add(first);
		}
		for (Data.Pair b : was) forgetClock(b.who, b.faction);
		t.until = War.get().world.getTime() + minutes * 1200L;
		t.text = text;
		data.timed.add(t);
		changed();
	}

	/** If the admins want players to know. */
	static void tell(String who, Faction f) {
		if (!data.tell || f == null || War.get() == null) return;
		ServerPlayerEntity p = War.get().server.getPlayerManager().getPlayer(UUID.fromString(who));
		if (p != null) p.sendMessage(Text.literal(War.title(f)).withColor(RelationsCommand.readable(War.color(f))).append(Text.literal(" see you differently now: " + now(p, f).replaceFirst(",.*", "").toLowerCase(java.util.Locale.ROOT).replace("hunting them", "they are hunting you") + ".").formatted(Formatting.GRAY)), false);
	}
}
