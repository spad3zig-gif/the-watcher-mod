package com.doctornowhere.mission;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.network.Net;
import com.doctornowhere.survival.Injuries;
import com.doctornowhere.survival.Survival;
import com.doctornowhere.war.War;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Players who go out together: who is in it, and what each of them does. */
public final class Squads {
	public static final int MOST = 6;
	private static final List<Set<UUID>> ALL = new ArrayList<>();
	private static final Map<UUID, UUID> ASKED = new HashMap<>();
	private static final Set<UUID> SHOWN = new java.util.HashSet<>();

	private Squads() {}

	public static void clear() {
		ALL.clear();
		ASKED.clear();
		SHOWN.clear();
	}

	private static void say(ServerPlayerEntity p, String s) {
		p.sendMessage(Text.literal(s).formatted(Formatting.GRAY), false);
	}

	private static Set<UUID> set(UUID id) {
		for (Set<UUID> s : ALL) if (s.contains(id)) return s;
		return null;
	}

	/** Everybody in the same squad who is here, whoever is asked about first. */
	public static List<ServerPlayerEntity> of(ServerPlayerEntity p) {
		List<ServerPlayerEntity> out = new ArrayList<>(List.of(p));
		Set<UUID> s = set(p.getUuid());
		if (s != null) for (UUID u : s) {
			ServerPlayerEntity o = p.getEntityWorld().getServer().getPlayerManager().getPlayer(u);
			if (o != null && o != p) out.add(o);
		}
		return out;
	}

	public static boolean same(PlayerEntity a, PlayerEntity b) {
		Set<UUID> s = set(a.getUuid());
		return a == b || s != null && s.contains(b.getUuid());
	}

	// ---------------------------------------------------------------- what somebody does in it

	public static Job job(PlayerEntity p) {
		War war = War.get();
		return war == null || !(p instanceof ServerPlayerEntity s) || !DnConfig.get().missions.roles ? null : Job.by(war.person(s).job);
	}

	public static boolean is(PlayerEntity p, Job j) {
		return job(p) == j;
	}

	/** Whether somebody with this job is with them. */
	public static boolean with(ServerPlayerEntity p, Job j, double reach) {
		for (ServerPlayerEntity o : of(p)) if (is(o, j) && o.getEntityWorld() == p.getEntityWorld() && o.squaredDistanceTo(p) < reach * reach) return true;
		return false;
	}

	public static void choose(ServerPlayerEntity p, String what) {
		War war = War.get();
		Job j = Job.by(what.trim());
		if (war == null) return;
		if (what.isBlank()) {
			page(p);
			return;
		}
		if (j == null && !what.trim().equals("none")) {
			say(p, "There is no such role.");
			return;
		}
		if (Missions.of(p) != null) {
			say(p, "Not in the middle of a mission.");
			return;
		}
		if (j != null) for (ServerPlayerEntity o : of(p)) if (o != p && is(o, j)) {
			say(p, o.getGameProfile().name() + " already does that. One of each.");
			return;
		}
		war.person(p).job = j == null ? "" : j.name();
		if (j == null) say(p, "You do a bit of everything.");
		else {
			p.sendMessage(Text.literal(j.title + ". ").formatted(Formatting.GOLD).append(Text.literal(j.does).formatted(Formatting.GRAY)), false);
			for (ServerPlayerEntity o : of(p)) if (o != p) say(o, p.getGameProfile().name() + " is the " + j.title.toLowerCase(java.util.Locale.ROOT) + " now.");
		}
	}

	private static void page(ServerPlayerEntity p) {
		StringBuilder t = new StringBuilder();
		for (ServerPlayerEntity o : of(p)) if (o != p) t.append(t.isEmpty() ? "With you: " : ", ").append(o.getGameProfile().name()).append(job(o) == null ? "" : " (" + job(o).title.toLowerCase(java.util.Locale.ROOT) + ")");
		if (t.isEmpty()) t.append("You are on your own. /squad invite and a name asks somebody to come along.");
		List<Missions.Card> all = new ArrayList<>();
		for (Job j : Job.values()) {
			String by = "";
			for (ServerPlayerEntity o : of(p)) if (o != p && is(o, j)) by = o.getGameProfile().name();
			boolean me = is(p, j);
			all.add(new Missions.Card(j.title, j.does, me ? "you" : by, by.isEmpty() && !me ? "dn act role " + j.name().toLowerCase(java.util.Locale.ROOT) : "", -1, me));
		}
		List<String[]> foot = new ArrayList<>();
		if (job(p) != null) foot.add(new String[]{"A bit of everything", "dn act role none"});
		foot.add(new String[]{"What you have learned", "dn act skills"});
		foot.add(new String[]{"Close", ""});
		Missions.cards(p, "Your squad", t.toString(), all, foot);
	}

	// ---------------------------------------------------------------- getting together

	public static void act(ServerPlayerEntity p, String line) {
		String[] a = line.trim().split(" ", 2);
		var all = p.getEntityWorld().getServer().getPlayerManager();
		ServerPlayerEntity o = a.length > 1 ? all.getPlayer(a[1].trim()) : null;
		switch (a[0]) {
			case "invite" -> {
				if (o == null || o == p) {
					say(p, "Nobody by that name is here.");
					return;
				}
				Set<UUID> s = set(p.getUuid());
				if (s != null && s.size() >= MOST) {
					say(p, "That is as many as fit in one squad.");
					return;
				}
				ASKED.put(o.getUuid(), p.getUuid());
				say(p, "You have asked " + o.getGameProfile().name() + ".");
				o.sendMessage(Text.literal(p.getGameProfile().name() + " wants you in the squad. ").formatted(Formatting.GOLD).append(Text.literal("[Join]").styled(x -> x.withColor(Formatting.GREEN).withBold(true).withClickEvent(new ClickEvent.RunCommand("/squad join " + p.getGameProfile().name())))), false);
			}
			case "join" -> {
				if (o == null || !o.getUuid().equals(ASKED.get(p.getUuid()))) {
					say(p, "They have not asked you.");
					return;
				}
				ASKED.remove(p.getUuid());
				join(p, o);
			}
			case "leave" -> {
				if (set(p.getUuid()) == null) {
					say(p, "You are not in a squad.");
					return;
				}
				List<ServerPlayerEntity> left = of(p);
				leave(p.getUuid());
				for (ServerPlayerEntity x : left) say(x, x == p ? "You are on your own again." : p.getGameProfile().name() + " has left the squad.");
			}
			case "role" -> choose(p, a.length > 1 ? a[1] : "");
			default -> page(p);
		}
	}

	public static void join(ServerPlayerEntity p, ServerPlayerEntity to) {
		Set<UUID> s = set(to.getUuid());
		if (s != null && (s.contains(p.getUuid()) || s.size() >= MOST)) return;
		leave(p.getUuid());
		if (s == null) {
			s = new LinkedHashSet<>(List.of(to.getUuid()));
			ALL.add(s);
		}
		s.add(p.getUuid());
		War war = War.get();
		Job j = job(p);
		if (war != null && j != null) for (ServerPlayerEntity o : of(p)) if (o != p && is(o, j)) {
			war.person(p).job = "";
			say(p, o.getGameProfile().name() + " is the " + j.title.toLowerCase(java.util.Locale.ROOT) + " here. Pick something else with /squad role.");
			break;
		}
		for (ServerPlayerEntity o : of(p)) say(o, o == p ? "You are with " + to.getGameProfile().name() + " now." : p.getGameProfile().name() + " is with you now.");
	}

	private static void leave(UUID id) {
		for (Set<UUID> s : ALL) s.remove(id);
		ALL.removeIf(s -> s.size() < 2);
	}

	/** Once a second: how everybody is, for the corner of the screen. */
	static void second(War war) {
		for (ServerPlayerEntity p : war.server.getPlayerManager().getPlayerList()) {
			List<ServerPlayerEntity> all = of(p);
			if (all.size() < 2 && !DnConfig.get().missions.squadList || !DnConfig.get().missions.squadList) {
				if (SHOWN.remove(p.getUuid())) Net.data(p, "squad", "{\"m\":[]}");
				continue;
			}
			JsonArray m = new JsonArray();
			boolean medic = is(p, Job.MEDIC);
			for (ServerPlayerEntity o : all) {
				if (o == p) continue;
				JsonObject j = new JsonObject();
				j.addProperty("n", o.getGameProfile().name());
				j.addProperty("j", job(o) == null ? "" : job(o).title);
				j.addProperty("h", o.isAlive() ? Math.round(o.getHealth() / o.getMaxHealth() * 100) : 0);
				j.addProperty("d", o.getEntityWorld() == p.getEntityWorld() ? (int) o.distanceTo(p) : -1);
				j.addProperty("s", Survival.isDown(o) ? "down" : medic && war.person(o).bleeding ? "bleeding" : medic && Injuries.hurt(o) ? "hurt" : "");
				m.add(j);
			}
			if (m.isEmpty() && !SHOWN.contains(p.getUuid())) continue;
			JsonObject o = new JsonObject();
			o.add("m", m);
			Net.data(p, "squad", o.toString());
			if (m.isEmpty()) SHOWN.remove(p.getUuid());
			else SHOWN.add(p.getUuid());
		}
	}
}
