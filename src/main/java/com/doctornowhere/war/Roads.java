package com.doctornowhere.war;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.SoldierEntity.Role;
import com.doctornowhere.entity.VehicleEntity;
import com.doctornowhere.network.Net;
import com.doctornowhere.util.Guard;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.WarMap.Site;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.Heightmap;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** What a traveler meets between towns, and things that happen a little later. */
public final class Roads {
	private record Later(long at, Runnable run) {}

	private static final List<Later> LATER = new ArrayList<>();
	private static final Map<UUID, Long> NEXT = new HashMap<>();
	private static long ticks;

	private Roads() {}

	public static void later(int in, Runnable r) {
		LATER.add(new Later(ticks + in, r));
	}

	public static void clear() {
		LATER.clear();
		NEXT.clear();
	}

	public static void tick(MinecraftServer server) {
		ticks++;
		if (LATER.isEmpty()) return;
		List<Later> due = new ArrayList<>();
		LATER.removeIf(l -> l.at <= ticks && due.add(l));
		for (Later l : due) Guard.run("delayed event", l.run);
	}

	private static boolean wet(ServerWorld w, Vec3d at) {
		int x = (int) Math.floor(at.x), z = (int) Math.floor(at.z);
		return !w.getFluidState(new BlockPos(x, w.getTopY(Heightmap.Type.WORLD_SURFACE, x, z) - 1, z)).isEmpty();
	}

	/** A point on the nearest road some way ahead of a player, or null. */
	public static Vec3d ahead(War war, ServerPlayerEntity p, double min, double max) {
		Vec3d best = null;
		double least = 40 * 40;
		Vec3d look = p.getRotationVec(1F);
		for (WarMap.Road r : war.map.roads) {
			if (Math.min(r.a().distance(p.getX(), p.getZ()), r.b().distance(p.getX(), p.getZ())) > r.length() + 60) continue;
			for (int i = 0; i <= 60; i++) {
				double[] q = r.at(i / 60.0);
				double d = Math.hypot(q[0] - p.getX(), q[1] - p.getZ());
				if (d > min && d < max && (q[0] - p.getX()) * look.x + (q[1] - p.getZ()) * look.z > 0 && war.map.near(q[0], q[1], 8) == null) {
					// only if the player is on that road too
					for (int j = 0; j <= 60; j++) {
						double[] o = r.at(j / 60.0);
						double near = (o[0] - p.getX()) * (o[0] - p.getX()) + (o[1] - p.getZ()) * (o[1] - p.getZ());
						if (near < least) {
							least = near;
							best = new Vec3d(q[0], 0, q[1]);
						}
					}
				}
			}
		}
		if (best == null || !war.world.isChunkLoaded((int) best.x >> 4, (int) best.z >> 4) || wet(war.world, best)) return null;
		return new Vec3d(best.x + 0.5, war.world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) best.x, (int) best.z), best.z + 0.5);
	}

	static void second(War war) {
		ServerWorld w = war.world;
		long now = w.getTime();
		Random r = w.getRandom();
		for (ServerPlayerEntity p : w.getPlayers()) {
			if (p.isSpectator() || war.isInside(p) || war.save.waiting) continue;
			long next = NEXT.computeIfAbsent(p.getUuid(), k -> now + 20L * 70);
			if (now < next) continue;
			NEXT.put(p.getUuid(), now + 20L * (50 + r.nextInt(100)));
			if (war.truce()) continue;
			Vec3d at = ahead(war, p, 38, 62);
			if (at != null) meet(war, p, at, r.nextInt(100));
			else if (DnConfig.get().war.tracks && r.nextInt(3) == 0) Tracks.find(war, p, r.nextInt(100));
			else if (r.nextInt(5) == 0) {
				Vec3d side = Mc.around(p, r.nextInt(120) - 60, 40);
				int y = w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) side.x, (int) side.z);
				if (!wet(w, side)) deserters(war, new Vec3d(side.x, y, side.z), p);
			}
		}
	}

	/** @param k 0 to 99, which decides who it is */
	public static String meet(War war, ServerPlayerEntity p, Vec3d at, int k) {
		ServerWorld w = war.world;
		boolean night = w.isNight();
		if (night && k < 26) {
			if (w.getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(120), s -> s.role() == Role.HITCHHIKER).isEmpty()) SoldierEntity.spawn(w, at.add(2.5, 0, 0), Faction.PALE_ROAD, Role.HITCHHIKER, -1);
			return "hitchhiker";
		}
		if (!night && k < 34) {
			convoy(war, at);
			return "convoy";
		}
		if (k < 66) {
			refugees(war, at, k % 6 == 0);
			return "refugees";
		}
		if (k < 80) {
			deserters(war, at, p);
			return "deserters";
		}
		Faction a = Faction.ALL[k % 15], b = Faction.ALL[(k + 4) % 15]; // two patrols who have just met
		for (int i = 0; i < 3; i++) {
			stand(w, at.add(-7, 0, i * 2 - 2), a, Role.REGULAR);
			stand(w, at.add(7, 0, i * 2 - 2), b, Role.REGULAR);
		}
		return "skirmish";
	}

	private static SoldierEntity stand(ServerWorld w, Vec3d at, Faction f, Role r) {
		var s = Mc.standNear(w, at, 2F);
		if (s.isEmpty()) return null;
		SoldierEntity e = SoldierEntity.spawn(w, s.get(), f, r, -1);
		if (e != null) later(20 * 240, () -> {
			if (e.isAlive() && w.getClosestPlayer(e, 40) == null) e.discard();
			else later(20 * 200, e::discard);
		});
		return e;
	}

	public static void convoy(War war, Vec3d at) {
		Site s = war.map.nearest(at.x, at.z);
		Faction f = war.owner(s);
		for (int i = 0; i < 2; i++) {
			VehicleEntity v = VehicleEntity.spawn(war.world, at.add(i * 5, 0.5, i * 3), VehicleEntity.Kind.GUN_TRUCK, f, 0);
			if (v == null) continue;
			v.orders = new Vec3d(s.x(), at.y, s.z());
			later(20 * 200, v::discard);
		}
		for (int i = 0; i < 4; i++) {
			SoldierEntity e = stand(war.world, at.add(i * 2 - 3, 0, 4), f, i == 0 ? Role.OFFICER : Role.REGULAR);
			if (e != null) e.orders = new Vec3d(s.x(), at.y, s.z());
		}
	}

	public static void refugees(War war, Vec3d at, boolean fake) {
		Faction f = Faction.ALL[war.world.getRandom().nextInt(15)];
		for (int i = 0; i < 4; i++) stand(war.world, at.add(i * 1.6 - 3, 0, i % 2 * 2), f, fake && i < 2 ? Role.FAKE : Role.REFUGEE);
	}

	public static void deserters(War war, Vec3d at, ServerPlayerEntity p) {
		Random r = war.world.getRandom();
		boolean hungry = r.nextBoolean();
		for (int i = 0, n = 3 + r.nextInt(3); i < n; i++) {
			SoldierEntity e = stand(war.world, at.add(r.nextInt(7) - 3, 0, r.nextInt(7) - 3), Faction.ALL[r.nextInt(15)], Role.DESERTER);
			if (e != null) e.attacker = hungry;
		}
		if (hungry) later(60, () -> {
			if (p.isAlive() && p.squaredDistanceTo(at) < 70 * 70) p.sendMessage(Text.literal("Somebody in the trees says to put your bag down.").formatted(Formatting.GRAY, Formatting.ITALIC), false);
		});
	}

	/** After a battle: people still out there between the lines, and some who only sound like it. */
	static void wounded(War war, Site site, Faction a, Faction b) {
		Random r = war.world.getRandom();
		int n = DnConfig.get().performance.lowEnd ? 3 : 6;
		for (int i = 0; i < n; i++) {
			double ang = r.nextDouble() * Math.PI * 2, d = site.size().radius + 14 + r.nextInt(26);
			int x = (int) (site.x() + Math.cos(ang) * d), z = (int) (site.z() + Math.sin(ang) * d);
			if (!war.world.isChunkLoaded(x >> 4, z >> 4)) continue;
			var s = Mc.standNear(war.world, new Vec3d(x, war.world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z), z), 1F);
			if (s.isEmpty()) continue;
			SoldierEntity e = SoldierEntity.spawn(war.world, s.get(), r.nextBoolean() ? a : b, r.nextInt(4) == 0 ? Role.FAKE : Role.WOUNDED, -3);
			if (e == null) continue;
			e.stance(SoldierEntity.DOWN);
			later(20 * 60 * 9, e::discard);
		}
	}

	// ---------------------------------------------------------------- the night train

	/** The tunnels are straight lines at one depth, so a train only has to keep going. */
	static void train(VehicleEntity v) {
		ServerWorld w = (ServerWorld) v.getEntityWorld();
		double r = Math.toRadians(v.getYaw());
		int phase = v.age % 700;
		double speed = v.age < 160 ? 0 : 0.62;
		Vec3d d = new Vec3d(-Math.sin(r) * speed, 0, Math.cos(r) * speed);
		if (v.age == 150) for (var e : v.getPassengerList()) if (e instanceof ServerPlayerEntity p) Net.sound(p, "engine_train", p.getEyePos(), 3F, 0.7F);
		BlockPos ahead = BlockPos.ofFloored(v.getX() + d.x * 6, v.getY() + 1, v.getZ() + d.z * 6);
		if (!w.isChunkLoaded(ahead.getX() >> 4, ahead.getZ() >> 4)) return;
		if (speed > 0 && w.getBlockState(ahead).isSolidBlock(w, ahead)) { // the end of the line, or a corner
			for (int turn : new int[]{90, -90}) {
				double t = Math.toRadians(v.getYaw() + turn);
				BlockPos side = BlockPos.ofFloored(v.getX() - Math.sin(t) * 5, v.getY() + 1, v.getZ() + Math.cos(t) * 5);
				if (!w.getBlockState(side).isSolidBlock(w, side)) {
					v.setYaw(v.getYaw() + turn);
					return;
				}
			}
			for (var e : List.copyOf(v.getPassengerList())) {
				e.stopRiding();
				if (e instanceof ServerPlayerEntity p) p.sendMessage(Text.literal("The doors open. This is where it stops."), true);
			}
			v.discard();
			return;
		}
		v.setPosition(v.getX() + d.x, v.getY(), v.getZ() + d.z);
		if (phase == 500 && v.hasPassengers()) for (var e : v.getPassengerList()) if (e instanceof ServerPlayerEntity p) {
			Net.effect(p, "dark", 70);
			p.sendMessage(Text.literal(p.getRandom().nextBoolean() ? "There were fewer people in the carriage before the lights went out." : "Somebody has sat down behind you.").formatted(Formatting.GRAY, Formatting.ITALIC), false);
			com.doctornowhere.survival.Survival.sanity(p, -6);
		}
		if (v.age > 20 * 60 * 8) v.discard();
	}
}
