package com.doctornowhere.story;

import com.doctornowhere.DoctorNowhereMod;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.dream.DreamWorld;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.VehicleEntity;
import com.doctornowhere.item.GunItem;
import com.doctornowhere.mission.Missions;
import com.doctornowhere.mission.Skill;
import com.doctornowhere.mission.Squads;
import com.doctornowhere.network.Net;
import com.doctornowhere.prison.Captivity;
import com.doctornowhere.util.Guard;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.doctornowhere.war.WarSave;
import com.google.gson.JsonObject;
import net.minecraft.advancement.AdvancementEntry;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.world.Heightmap;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** What a person has done: a tally, the advancements that go with it, and in the first hours one line that says what to do next. */
public final class Story {
	/** Who was inside a town when it got dark, and which one. */
	private static final Map<UUID, Integer> DUSK = new HashMap<>();

	private Story() {}

	public static void clear() {
		DUSK.clear();
		Ending.clear();
	}

	// ---------------------------------------------------------------- the tally

	public static void did(ServerPlayerEntity p, String key) {
		did(p, key, 1);
	}

	/** Somebody did something, so often. Never in anybody's way: whatever goes wrong here is only a line that is missing. */
	public static void did(ServerPlayerEntity p, String key, int n) {
		War war = War.get();
		if (war == null || p == null || n <= 0 || p.isRemoved()) return;
		Guard.run("the tally", () -> {
			int now = war.person(p).tally.merge(key, n, Integer::sum);
			check(p, key, now);
		});
	}

	/** The same for something that is counted elsewhere. */
	private static void at(ServerPlayerEntity p, WarSave.Person w, String key, int now) {
		if (w.tally.getOrDefault(key, 0) >= now) return;
		w.tally.put(key, now);
		check(p, key, now);
	}

	private static void check(ServerPlayerEntity p, String key, int now) {
		for (Feat f : Feat.values()) if (f.key.equals(key) && now >= f.need) grant(p, f);
	}

	private static void grant(ServerPlayerEntity p, Feat f) {
		AdvancementEntry a = p.getEntityWorld().getServer().getAdvancementLoader().get(DoctorNowhereMod.id(f.id()));
		if (a == null || p.getAdvancementTracker().getProgress(a).isDone()) return;
		if (f != Feat.ROOT) grant(p, Feat.ROOT);
		p.getAdvancementTracker().grantCriterion(a, "done");
	}

	static int tally(WarSave.Person w, String key) {
		return w.tally.getOrDefault(key, 0);
	}

	static boolean done(WarSave.Person w, Feat f) {
		return tally(w, f.key) >= f.need;
	}

	// ---------------------------------------------------------------- once a second

	public static void second(War war) {
		Guard.run("the end of the war", () -> Ending.second(war));
		long time = Math.floorMod(war.world.getTimeOfDay(), 24000);
		for (ServerPlayerEntity p : war.server.getPlayerManager().getPlayerList()) {
			if (p.isSpectator() || com.doctornowhere.survival.Opening.waiting(p)) continue;
			WarSave.Person w = war.person(p);
			Guard.run("the first hour", () -> look(war, p, w, time));
		}
	}


	private static void look(War war, ServerPlayerEntity p, WarSave.Person w, long time) {
		WarMap.Site s = p.getEntityWorld() == war.world ? war.siteAt(p) : null;
		boolean inside = s != null && !war.town(s).overrun;
		if (inside) at(p, w, "town", 1);
		at(p, w, "names", w.seen.size());
		at(p, w, "notes", w.notes.size());
		if (time > 12500 && time < 23500) { // from dusk, or from when he went to bed
			if (!inside) DUSK.remove(p.getUuid());
			else if (time < 14000) DUSK.put(p.getUuid(), s.id());
		} else if (inside && DUSK.remove(p.getUuid()) instanceof Integer id && id == s.id()) at(p, w, "night", 1);
		if (p.getVehicle() instanceof VehicleEntity v) {
			if (v.kind() == VehicleEntity.Kind.TRAIN && v.getVelocity().horizontalLength() + Math.hypot(v.getX() - v.lastX, v.getZ() - v.lastZ) > 0.1) at(p, w, "train", 1);
			if (v.kind() == VehicleEntity.Kind.HELICOPTER && v.getFirstPassenger() == p && v.getY() > war.world.getTopY(Heightmap.Type.MOTION_BLOCKING, v.getBlockX(), v.getBlockZ()) + 5) at(p, w, "flew", 1);
		}
		if (p.age % 60 < 20) {
			if (!done(w, Feat.ARMED)) for (int i = 0; i < p.getInventory().size(); i++) if (p.getInventory().getStack(i).getItem() instanceof GunItem g && g.kind != GunItem.Kind.PISTOL) at(p, w, "armed", 1);
			if (!done(w, Feat.SIDE) && (w.faction != null || w.standing.values().stream().anyMatch(n -> n >= Ending.TRUST))) at(p, w, "side", 1);
			if (!done(w, Feat.SKILL)) for (Skill k : Skill.values()) if (k.of(p) >= 10) at(p, w, "skill", 1);
			if (!done(w, Feat.SQUAD) && Squads.of(p).size() > 1) at(p, w, "squad", 1);
			next(war, p, w);
		}
	}

	// ---------------------------------------------------------------- what now

	/** The first thing on the list that somebody has not done, or null when he knows his way about. */
	static Feat first(ServerPlayerEntity p, WarSave.Person w) {
		for (Feat f : Feat.FIRST) {
			if (done(w, f)) continue;
			if (f == Feat.BANDAGE && !w.bleeding && !w.deepWound) continue;
			return f;
		}
		return null;
	}

	static String hint(Feat f) {
		return switch (f) {
			case BANDAGE -> "You are bleeding. Hold the bandage and keep the right mouse button down.";
			case LIGHTS -> "Follow the road to the nearest town. Your war map shows it.";
			case WORK -> "Use the notice board in a town. Take work, do it, hand it in.";
			case CHEST -> "Look into the chests in town. Nobody minds.";
			case ARMED -> "Find or buy a real gun. Traders in towns take emeralds.";
			case NIGHT -> "Be inside a town when it gets dark, and stay until morning.";
			case NAMES -> "Find two more towns. The war map shows the ones you have heard of.";
			case MISSION -> "Ask the official in a town for a mission. They pay best.";
			case SIDE -> "Join a side with an official, or work for one until it trusts you.";
			case BATTLE -> "Stay with a battle until it is over. You do not have to fight.";
			default -> f.text;
		};
	}

	private static void next(War war, ServerPlayerEntity p, WarSave.Person w) {
		if (!DnConfig.get().ending.firstHour || w.hideGoals || p.isCreative() || p.getEntityWorld() != war.world || Missions.of(p) != null || Captivity.held(p) || Captivity.hunted(p) || DreamWorld.isElsewhere(p) || w.captive) return;
		Feat f = first(p, w);
		if (f == null) {
			if (w.told || !done(w, Feat.LIGHTS)) return;
			w.told = true;
			p.sendMessage(Text.literal("You know your way about now. This war can end, and in more than one way: /goals").formatted(Formatting.GOLD), false);
			return;
		}
		JsonObject o = new JsonObject();
		o.addProperty("t", "What now");
		o.addProperty("g", hint(f));
		o.addProperty("a", 0);
		if (f == Feat.LIGHTS || f == Feat.NAMES && w.pointAt >= 0 && !w.seen.contains(w.pointAt)) {
			WarMap.Site s = w.pointAt >= 0 ? war.map.byId(w.pointAt) : war.map.nearest(p.getX(), p.getZ());
			if (s != null) {
				o.addProperty("x", s.x());
				o.addProperty("y", (int) p.getY());
				o.addProperty("z", s.z());
			}
		} else if (f == Feat.NAMES) {
			o.addProperty("n", f.need);
			o.addProperty("d", Math.min(f.need, w.seen.size()));
		}
		Net.data(p, "mission", o.toString());
	}

	// ---------------------------------------------------------------- the page

	/** What to do first, and how it could end. */
	public static void page(ServerPlayerEntity p) {
		War war = War.get();
		if (war == null) return;
		WarSave.Person w = war.person(p);
		List<Missions.Card> all = new ArrayList<>();
		Feat now = first(p, w);
		if (now != null) for (Feat f : Feat.FIRST) {
			if (f == Feat.BANDAGE && now != Feat.BANDAGE) continue;
			boolean done = done(w, f);
			if (done) continue;
			all.add(new Missions.Card(f.title, hint(f), f == now ? "now" : "", "", -1, f == now));
			if (all.size() >= 3) break;
		}
		all.addAll(Ending.cards(war, p, w));
		int have = 0;
		for (Feat f : Feat.FIRST) if (done(w, f)) have++;
		String head = now == null ? "Three ways out of this. You need one." : "The first steps: " + have + " of " + Feat.FIRST.length + ". And three ways out of this.";
		if (!war.save.ending.over.isEmpty()) head = Ending.standing(war);
		Missions.cards(p, "How this could end", head, all, now == null ? List.of() : List.<String[]>of(new String[]{w.hideGoals ? "Show me what to do next" : "Stop telling me what to do", "dn act goals " + (w.hideGoals ? "show" : "hide")}));
	}

	public static void act(ServerPlayerEntity p, String what) {
		War war = War.get();
		if (war == null) return;
		String[] a = what.trim().split(" ");
		switch (a[0]) {
			case "hide", "show" -> {
				war.person(p).hideGoals = a[0].equals("hide");
				if (a[0].equals("hide")) Net.data(p, "mission", "{}");
				page(p);
			}
			case "" -> page(p);
			default -> Ending.act(war, p, a);
		}
	}

	// ---------------------------------------------------------------- things other parts of the war tell us

	/** Somebody has died, and somebody did it. */
	public static void killed(SoldierEntity s, net.minecraft.entity.Entity by) {
		if (by instanceof ServerPlayerEntity p) did(p, s.role().fights ? "soldiers" : "civilians");
	}

	/** Everybody near enough to have seen it. */
	public static void saw(War war, net.minecraft.util.math.Vec3d at, double far, String key) {
		for (ServerPlayerEntity p : war.world.getPlayers()) if (!p.isSpectator() && p.squaredDistanceTo(at) < far * far) did(p, key);
	}

	static boolean busy(ServerPlayerEntity p) {
		return Missions.of(p) != null || Captivity.held(p) || Captivity.hunted(p) || DreamWorld.isElsewhere(p) || Mc.world(p) == null;
	}
}
