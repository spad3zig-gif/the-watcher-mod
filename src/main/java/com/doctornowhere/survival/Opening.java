package com.doctornowhere.survival;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.Creature;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.WatcherEntity;
import java.util.List;
import com.doctornowhere.entity.VehicleEntity;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.item.ModItems;
import com.doctornowhere.network.Net;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.Roads;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarSave;
import com.doctornowhere.world.gen.WarFeature;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import net.minecraft.world.TeleportTarget;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * How a new world begins. The first person in decides: start now, or wait for friends. While waiting, time stands still and
 * nothing can touch anybody. Then everyone sees it together and wakes in the same convoy.
 */
public final class Opening {
	private static final Map<UUID, Vec3d> LOBBY = new HashMap<>();
	private static final Set<UUID> READY = new HashSet<>();
	private static UUID host;
	private static long stopped = -1;

	private Opening() {}

	public static boolean waiting(ServerPlayerEntity p) {
		return LOBBY.containsKey(p.getUuid());
	}

	public static void clear() {
		LOBBY.clear();
		READY.clear();
		host = null;
		stopped = -1;
	}

	public static void joined(ServerPlayerEntity p) {
		War war = War.get();
		if (war == null || !DnConfig.get().survival.opening || !DnConfig.get().war.enabled || !DnConfig.get().structures.towns) return;
		WarSave.Person me = war.person(p);
		if (me.scenes.contains("opening") || p.getEntityWorld() != war.world) return;
		if (war.save.begun) { // the others are already out there
			late(p, war);
			return;
		}
		if (war.world.getTime() > 20 * 60 * 20) { // an old world: leave it as it is
			war.save.begun = true;
			me.scenes.add("opening");
			return;
		}
		if (host == null) host = p.getUuid();
		war.save.waiting = true;
		if (stopped < 0) stopped = war.world.getTimeOfDay();
		LOBBY.put(p.getUuid(), Mc.pos(p));
		send(war);
	}

	/** Back to the very beginning, for trying it out. */
	public static void force(ServerPlayerEntity p) {
		War war = War.get();
		host = p.getUuid();
		war.save.waiting = true;
		stopped = war.world.getTimeOfDay();
		LOBBY.put(p.getUuid(), Mc.pos(p));
		send(war);
	}

	/** Everybody's list, whenever it changes. */
	private static void send(War war) {
		JsonArray names = new JsonArray();
		for (UUID u : LOBBY.keySet()) {
			ServerPlayerEntity p = war.server.getPlayerManager().getPlayer(u);
			if (p == null) continue;
			JsonObject n = new JsonObject();
			n.addProperty("name", p.getGameProfile().name());
			n.addProperty("ready", READY.contains(u));
			n.addProperty("host", u.equals(host));
			names.add(n);
		}
		for (UUID u : LOBBY.keySet()) {
			ServerPlayerEntity p = war.server.getPlayerManager().getPlayer(u);
			if (p == null) continue;
			JsonObject o = new JsonObject();
			o.add("players", names);
			o.addProperty("host", u.equals(host));
			o.addProperty("ready", READY.contains(u));
			o.addProperty("chosen", chosen);
			Net.data(p, "lobby", o.toString());
		}
	}

	private static boolean chosen;

	public static void act(ServerPlayerEntity p, String what) {
		War war = War.get();
		if (war == null || !waiting(p)) return;
		boolean mine = p.getUuid().equals(host);
		switch (what) {
			case "start" -> {
				if (mine) begin(war);
			}
			case "wait" -> {
				if (mine) {
					chosen = true;
					send(war);
				}
			}
			case "ready" -> {
				if (!READY.remove(p.getUuid())) READY.add(p.getUuid());
				send(war);
			}
			default -> { }
		}
	}

	public static void left(ServerPlayerEntity p) {
		if (LOBBY.remove(p.getUuid()) == null) return;
		READY.remove(p.getUuid());
		if (p.getUuid().equals(host)) host = LOBBY.isEmpty() ? null : LOBBY.keySet().iterator().next();
		if (War.get() != null) {
			if (LOBBY.isEmpty()) War.get().save.waiting = false;
			else send(War.get());
		}
	}

	static void tick(MinecraftServer server, War war) {
		if (LOBBY.isEmpty()) return;
		if (stopped >= 0 && war.world.getTimeOfDay() != stopped) war.world.setTimeOfDay(stopped);
		if (server.getTicks() % 20 == 0) for (Map.Entry<UUID, Vec3d> e : LOBBY.entrySet()) {
			ServerPlayerEntity p = server.getPlayerManager().getPlayer(e.getKey());
			if (p != null && p.squaredDistanceTo(e.getValue()) > 2) p.networkHandler.requestTeleport(e.getValue().x, e.getValue().y, e.getValue().z, p.getYaw(), p.getPitch());
		}
		if (server.getTicks() % 100 == 0) send(war); // in case somebody closed it
	}

	/** The trucks themselves, once, the first time anybody is near enough to see them. */
	public static void column(War war, boolean now) {
		if (war.save.column) return;
		List<double[]> all = WarFeature.column(war.map, war.world);
		double[] mid = all.get(4);
		if (!now && war.world.getClosestPlayer(mid[0], 64, mid[1], 110, false) == null) return;
		war.save.column = true;
		for (int i = 0; i < 9; i++) {
			double[] q = all.get(i);
			int x = (int) Math.floor(q[0]), z = (int) Math.floor(q[1]);
			war.world.getChunk(x >> 4, z >> 4);
			VehicleEntity.hulk(war.world, new Vec3d(q[0], war.world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z) + 0.1, q[1]), VehicleEntity.Kind.HULK, Faction.NINTH_DIVISION, (float) q[2], (float) q[3]);
		}
	}

	/** Where the overturned truck lies. */
	public static Vec3d wreck(War war) {
		BlockPos c = WarFeature.convoy(war.map, war.world);
		for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) war.world.getChunk((c.getX() >> 4) + i, (c.getZ() >> 4) + j);
		double[] q = WarFeature.column(war.map, war.world).get(3);
		double a = Math.toRadians(q[2]), x = q[0] + Math.cos(a) * 3, z = q[1] + Math.sin(a) * 3; // beside it
		int y = war.world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
		var s = Mc.standNear(war.world, new Vec3d(x, y, z), 2F);
		return s.orElse(new Vec3d(x, y, z));
	}

	public static void begin(War war) {
		Set<UUID> all = new HashSet<>(LOBBY.keySet());
		clear();
		war.save.waiting = false;
		war.save.begun = true;
		war.world.setTimeOfDay(war.world.getTimeOfDay() / 24000 * 24000 + 12300); // dusk
		Vec3d at = wreck(war);
		column(war, true);
		boolean first = true;
		for (UUID u : all) {
			ServerPlayerEntity p = war.server.getPlayerManager().getPlayer(u);
			if (p == null) continue;
			start(p, war, at, true);
			if (first) dress(war, at, p);
			first = false;
		}
	}

	private static void start(ServerPlayerEntity p, War war, Vec3d at, boolean film) {
		WarSave.Person me = war.person(p);
		me.scenes.add("opening");
		Net.data(p, "close", "{}");
		// friends come round a few steps from each other, not inside each other
		var spot = at;
		for (int i = 0; i < 12; i++) {
			double turn = i * 2.4, r = i == 0 ? 0 : 2.5 + i * 0.35;
			var q = Mc.standNear(war.world, at.add(Math.cos(turn) * r, 0, Math.sin(turn) * r), 2F).orElse(null);
			if (q == null || war.world.getPlayers(o -> o != p && !o.isSpectator() && o.squaredDistanceTo(q) < 4.5).size() > 0) continue;
			spot = q;
			break;
		}
		p.teleportTo(new TeleportTarget(war.world, spot, Vec3d.ZERO, (float) WarFeature.column(war.map, war.world).get(9)[2], 0F, TeleportTarget.NO_OP));
		p.setSpawnPoint(new ServerPlayerEntity.Respawn(net.minecraft.world.WorldProperties.SpawnPoint.create(war.world.getRegistryKey(), BlockPos.ofFloored(spot), 0F, 0F), true), false);
		ItemStack gun = new ItemStack(ModItems.PISTOL);
		com.doctornowhere.item.Loading.set(gun, 4); // somebody has used it already
		p.giveItemStack(gun);
		p.giveItemStack(com.doctornowhere.item.MagazineItem.with(ModItems.PISTOL_MAGAZINE, 5));
		p.giveItemStack(new ItemStack(ModItems.BANDAGE));
		p.giveItemStack(new ItemStack(ModItems.WAR_MAP));
		p.giveItemStack(new ItemStack(net.minecraft.item.Items.TORCH, 3));
		giveMap(war, p, me);
		if (!film) return;
		double x = at.x, y = at.y, z = at.z;
		List<double[]> all = WarFeature.column(war.map, war.world);
		double[] e = all.get(9), m = all.get(5), b = all.get(0);
		double len = Math.max(1, Math.hypot(e[0] - b[0], e[1] - b[1])), fx = (e[0] - b[0]) / len, fz = (e[1] - b[1]) / len, nx = -fz, nz = fx, ey = ground(war, e[0], e[1]);
		double lies = Math.toRadians(all.get(3)[2]), rx = Math.cos(lies), rz = Math.sin(lies);
		new Scenes.Film().at(0, m[0] - fx * 34 + nx * 26, y + 30, m[1] - fz * 34 + nz * 26, m[0], y, m[1]).at(170, m[0] - fx * 10 + nx * 17, y + 11, m[1] - fz * 10 + nz * 17, m[0], y + 1, m[1])
				.at(171, b[0] - fx * 9 + nx * 4, y + 6, b[1] - fz * 9 + nz * 4, m[0], y + 1, m[1]).at(318, x - fx * 5 + nx * 4.4, y + 4.4, z - fz * 5 + nz * 4.4, m[0] + fx * 6, y + 1, m[1] + fz * 6)
				.at(319, e[0] - fx * 15 + nx * 2, Math.max(ey, ground(war, e[0] - fx * 15 + nx * 2, e[1] - fz * 15 + nz * 2)) + 1.9, e[1] - fz * 15 + nz * 2, e[0], ey + 2.4, e[1])
				.at(455, e[0] - fx * 8 + nx * 1.1, Math.max(ey, ground(war, e[0] - fx * 8 + nx * 1.1, e[1] - fz * 8 + nz * 1.1)) + 1.7, e[1] - fz * 8 + nz * 1.1, e[0], ey + 2.8, e[1])
				.at(456, x + rx * 5 + fx * 3, y + 2.8, z + rz * 5 + fz * 3, x - rx * 2, y + 0.9, z - rz * 2).at(580, x + rx * 1.6 + fx * 0.6, y + 1.5, z + rz * 1.6 + fz * 0.6, x - rx, y + 0.5, z - rz)
				.say(30, 150, "The war is eleven years old", "Nobody remembers who gave the order").say(170, 300, "Your convoy left at noon", "Nine trucks. You were in the third").say(320, 450, "Something was standing in the road", "").say(470, 575, "", "It is still here").sound(2, "drone").sound(300, "dread").sound(440, "maw").play(p);
		Roads.later(585, () -> {
			if (p.isRemoved()) return;
			Net.effect(p, "wake", 90);
			Injuries.bleed(p);
			p.sendMessage(Text.literal("You have a bandage. Everyone else is dead.").formatted(Formatting.GRAY), false);
			p.sendMessage(Text.literal("There are lights down the road. Go quietly.").formatted(Formatting.GRAY), false);
		});
	}

	private static double ground(War war, double x, double z) {
		int a = (int) Math.floor(x), b = (int) Math.floor(z);
		war.world.getChunk(a >> 4, b >> 4);
		return war.world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, a, b);
	}

	private static void giveMap(War war, ServerPlayerEntity p, WarSave.Person me) {
		var s = war.map.nearest(p.getX(), p.getZ());
		me.heard.add(s.id());
		me.pointAt = s.id();
	}

	/** The others in the trucks, and what is eating them. */
	private static void dress(War war, Vec3d at, ServerPlayerEntity p) {
		var r = war.world.getRandom();
		for (int i = 0; i < 7; i++) {
			var s = Mc.standNear(war.world, at.add(r.nextInt(23) - 11, 0, r.nextInt(17) - 8), 1F);
			if (s.isEmpty()) continue;
			SoldierEntity e = SoldierEntity.spawn(war.world, s.get(), Faction.NINTH_DIVISION, SoldierEntity.Role.REGULAR, -3);
			if (e != null) e.damage(war.world, war.world.getDamageSources().genericKill(), 10000F);
		}
		// what they stopped for: there while the film looks at the road, gone afterwards
		Roads.later(240, () -> { // once the land there has had time to load
			if (p.isRemoved()) return;
			double[] q = WarFeature.column(war.map, war.world).get(9);
			WatcherEntity stood = HorrorDirector.get().spawn(p, Creature.PALE_WITNESS, new Vec3d(q[0], ground(war, q[0], q[1]), q[1]), WatcherEntity.Mode.WATCH, 220, true);
			if (stood == null) return;
			stood.hold();
			stood.setYaw((float) q[2] + 180);
			stood.setHeadYaw((float) q[2] + 180);
			stood.setBodyYaw((float) q[2] + 180);
		});
		Roads.later(600, () -> {
			if (p.isRemoved()) return;
			var s = Mc.standNear(war.world, at.add(15, 0, -7), 2F);
			if (s.isEmpty()) return;
			WatcherEntity m = HorrorDirector.get().spawn(p, Creature.THE_MAW, s.get(), WatcherEntity.Mode.WATCH, 20 * 90, true);
			if (m != null) m.staged().feed(20 * 75); // busy, unless somebody makes a noise
		});
	}

	private static void late(ServerPlayerEntity p, War war) {
		Vec3d at = wreck(war);
		boolean still = war.world.getPlayers(o -> o != p && o.squaredDistanceTo(at) < 70 * 70).size() > 0;
		if (still) {
			start(p, war, at, false);
			Net.effect(p, "wake", 80);
			p.sendMessage(Text.literal("You come round in the wreck. The others are close.").formatted(Formatting.GRAY), false);
			return;
		}
		var s = war.map.nearest(at.x, at.z);
		war.world.getChunk(s.x() >> 4, s.z() >> 4);
		start(p, war, new Vec3d(s.x() + 8.5, war.map.height(war.world, s), s.z() + 8.5), false);
		Net.effect(p, "wake", 60);
		p.sendMessage(Text.literal("Somebody found you on the road and brought you to " + s.name() + ".").formatted(Formatting.GRAY), false);
	}
}
