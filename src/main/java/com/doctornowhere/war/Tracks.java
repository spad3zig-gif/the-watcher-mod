package com.doctornowhere.war;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.Creature;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.VehicleEntity;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.network.Net;
import com.doctornowhere.util.Mc;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.SnowBlock;
import net.minecraft.entity.Entity;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.Heightmap;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What walks over soft ground leaves something behind. Marks are kept here and drawn by each player's own game, so the world
 * is never changed. Anybody can follow them, and the monsters do.
 */
public final class Tracks {
	/** Order known to the drawing side: BOOT, CLAW, HAND, TIRE, TREAD, BLOOD, SMEAR, DRAG. */
	public static final int BOOT = 0, CLAW = 1, HAND = 2, TIRE = 3, TREAD = 4, BLOOD = 5, SMEAR = 6, DRAG = 7;
	public static final int LIFE = 20 * 60 * 14;
	private static final int A_CHUNK = 140;

	private record Mark(float x, float y, float z, int yaw, int kind, long born, UUID who, int strength) {}

	private static final class Foot {
		Vec3d last;
		boolean left;
		long seen;
	}

	private static final Map<Long, ArrayDeque<Mark>> MARKS = new HashMap<>();
	private static final Map<Integer, Foot> FEET = new HashMap<>();
	private static final Map<UUID, Set<Long>> SENT = new HashMap<>();
	private static final Map<UUID, List<Mark>> FRESH = new HashMap<>();
	private static int count;

	private Tracks() {}

	public static void clear() {
		MARKS.clear();
		FEET.clear();
		SENT.clear();
		FRESH.clear();
		count = 0;
	}

	public static void forget(UUID p) {
		SENT.remove(p);
		FRESH.remove(p);
	}

	public static int count() {
		return count;
	}

	/** How well the ground under something takes a print, 0 to 100. */
	private static int soft(ServerWorld w, BlockPos feet) {
		BlockState at = w.getBlockState(feet), b = w.getBlockState(feet.down());
		if (at.isOf(Blocks.SNOW) || b.isOf(Blocks.SNOW_BLOCK) || b.isOf(Blocks.POWDER_SNOW)) return 100;
		boolean wet = w.isRaining() && w.isSkyVisible(feet);
		if (b.isOf(Blocks.MUD) || b.isOf(Blocks.SOUL_SAND) || b.isOf(Blocks.CLAY)) return 90;
		if (b.isIn(BlockTags.SAND) || b.isOf(Blocks.FARMLAND) || b.isOf(Blocks.SOUL_SOIL)) return 80;
		if (b.isOf(Blocks.DIRT) || b.isOf(Blocks.COARSE_DIRT) || b.isOf(Blocks.ROOTED_DIRT) || b.isOf(Blocks.PODZOL) || b.isOf(Blocks.DIRT_PATH) || b.isOf(Blocks.MYCELIUM) || b.isOf(Blocks.PACKED_MUD)) return wet ? 90 : 62;
		if (b.isOf(Blocks.GRASS_BLOCK) || b.isOf(Blocks.GRAVEL)) return wet ? 70 : 40;
		return 0;
	}

	/** Where the surface is drawn, which on snow is higher than where feet stand. */
	private static double top(ServerWorld w, BlockPos feet, double y) {
		BlockState at = w.getBlockState(feet);
		return at.isOf(Blocks.SNOW) ? feet.getY() + at.get(SnowBlock.LAYERS) / 8.0 : y;
	}

	private static void add(ServerWorld w, double x, double y, double z, float yaw, int kind, UUID who, int strength) {
		Mark m = new Mark((float) x, (float) y, (float) z, Math.floorMod(Math.round(yaw), 360), kind, w.getTime(), who, strength);
		ArrayDeque<Mark> l = MARKS.computeIfAbsent(ChunkPos.toLong((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4), k -> new ArrayDeque<>());
		l.addLast(m);
		count++;
		if (l.size() > A_CHUNK) {
			l.pollFirst();
			count--;
		}
		for (ServerPlayerEntity p : w.getPlayers()) if (p.squaredDistanceTo(x, y, z) < 80 * 80) FRESH.computeIfAbsent(p.getUuid(), k -> new ArrayList<>()).add(m);
	}

	/** One print, or one drop, if the ground there will take it. */
	public static void print(ServerWorld w, Vec3d at, float yaw, int kind, UUID who) {
		BlockPos feet = BlockPos.ofFloored(at.x, at.y + 0.2, at.z);
		int s = kind == BLOOD || kind == SMEAR ? w.getBlockState(feet.down()).isSolidBlock(w, feet.down()) ? 100 : 0 : soft(w, feet);
		if (s > 0) add(w, at.x, top(w, feet, at.y), at.z, yaw, kind, who, s);
	}

	private static int foot(Creature c) {
		return switch (c) {
			case PALE_WITNESS, SKYBOUND, THE_MAW, THE_STITCHER, THE_KENNEL, THE_WIDOW_MACHINE -> CLAW;
			case HOLLOW_SWARM, THE_REMNANT, THE_CHOIR, THE_MOURNER -> HAND;
			default -> BOOT;
		};
	}

	private static void step(ServerWorld w, Entity e, long now) {
		boolean machine = e instanceof VehicleEntity;
		if (!machine && (!e.isOnGround() || e.hasVehicle() || e.isSneaking())) return; // careful feet leave nothing
		Foot f = FEET.computeIfAbsent(e.getId(), k -> new Foot());
		f.seen = now;
		Vec3d at = Mc.pos(e);
		if (f.last == null || f.last.squaredDistanceTo(at) > 36) {
			f.last = at;
			return;
		}
		double dx = at.x - f.last.x, dz = at.z - f.last.z, d = Math.hypot(dx, dz);
		int kind = e instanceof WatcherEntity c ? foot(c.creature) : e instanceof VehicleEntity v ? v.kind() == VehicleEntity.Kind.TANK ? TREAD : TIRE : BOOT;
		if (d < (machine ? 0.9 : kind == BOOT ? 0.75 : 1.15)) return;
		float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
		f.last = at;
		f.left = !f.left;
		double sx = dz / d, sz = -dx / d;
		if (machine) {
			double half = kind == TREAD ? 1.25 : 0.85;
			for (int s : new int[]{-1, 1}) print(w, at.add(sx * half * s, 0, sz * half * s), yaw, kind, e.getUuid());
			return;
		}
		double side = (f.left ? 1 : -1) * (kind == BOOT ? 0.13 : e.getWidth() * 0.28);
		print(w, at.add(sx * side, 0, sz * side), yaw, kind, e.getUuid());
		if (DnConfig.get().environment.bloodLikeEffects && e instanceof net.minecraft.entity.LivingEntity l) {
			boolean hurt = l.getHealth() < l.getMaxHealth() * 0.45F || e instanceof ServerPlayerEntity p && War.get() != null && War.get().person(p).bleeding;
			if (hurt && w.getRandom().nextInt(3) == 0) print(w, at.add(w.getRandom().nextGaussian() * 0.2, 0, w.getRandom().nextGaussian() * 0.2), w.getRandom().nextInt(360), BLOOD, e.getUuid());
		}
	}

	static void tick(War war) {
		if (!DnConfig.get().war.tracks) return;
		ServerWorld w = war.world;
		int t = war.server.getTicks();
		long now = w.getTime();
		if (t % 4 == 0) {
			Set<Integer> done = new HashSet<>();
			for (ServerPlayerEntity p : w.getPlayers()) {
				if (p.isSpectator() || p.getAbilities().flying) continue;
				if (done.add(p.getId())) step(w, p, now);
				for (Entity e : w.getOtherEntities(p, p.getBoundingBox().expand(48, 24, 48), x -> x instanceof SoldierEntity || x instanceof WatcherEntity || x instanceof VehicleEntity v && !v.kind().dead())) {
					if (e instanceof VehicleEntity v && v.kind() != VehicleEntity.Kind.TANK && v.kind() != VehicleEntity.Kind.TRUCK && v.kind() != VehicleEntity.Kind.GUN_TRUCK) continue;
					if (e instanceof WatcherEntity c && c.onlyVisibleTo() != null) continue;
					if (done.add(e.getId())) step(w, e, now);
				}
			}
		}
		if (t % 10 == 3) for (ServerPlayerEntity p : w.getPlayers()) send(p, now);
		if (t % 100 == 7) {
			FEET.values().removeIf(f -> now - f.seen > 200);
			int old = w.isRaining() ? LIFE / 3 : LIFE;
			for (var it = MARKS.values().iterator(); it.hasNext(); ) {
				ArrayDeque<Mark> l = it.next();
				while (!l.isEmpty() && now - l.peekFirst().born > old) {
					l.pollFirst();
					count--;
				}
				if (l.isEmpty()) it.remove();
			}
		}
		if (t % 20 == 11) scent(w, now);
	}

	private static void send(ServerPlayerEntity p, long now) {
		Set<Long> have = SENT.computeIfAbsent(p.getUuid(), k -> new HashSet<>());
		JsonArray a = new JsonArray();
		int cx = p.getBlockX() >> 4, cz = p.getBlockZ() >> 4;
		have.removeIf(c -> Math.abs(ChunkPos.getPackedX(c) - cx) > 6 || Math.abs(ChunkPos.getPackedZ(c) - cz) > 6);
		List<Mark> fresh = FRESH.remove(p.getUuid());
		if (fresh != null) for (Mark m : fresh) if (have.contains(ChunkPos.toLong((int) Math.floor(m.x) >> 4, (int) Math.floor(m.z) >> 4))) write(a, m, now);
		for (int i = -3; i <= 3; i++) for (int j = -3; j <= 3; j++) {
			long c = ChunkPos.toLong(cx + i, cz + j);
			if (!have.add(c)) continue;
			ArrayDeque<Mark> l = MARKS.get(c);
			if (l != null) for (Mark m : l) write(a, m, now);
		}
		if (a.isEmpty()) return;
		JsonObject o = new JsonObject();
		o.add("m", a);
		Net.data(p, "tracks", o.toString());
	}

	private static void write(JsonArray a, Mark m, long now) {
		a.add(Math.round(m.x * 32));
		a.add(Math.round(m.y * 64));
		a.add(Math.round(m.z * 32));
		a.add(m.yaw);
		a.add(m.kind | m.strength << 4);
		a.add((int) (now - m.born));
	}

	/** Monsters with nothing better to do pick up a player's trail and walk along it. */
	private static void scent(ServerWorld w, long now) {
		for (ServerPlayerEntity p : w.getPlayers()) {
			if (p.isCreative() || p.isSpectator() || com.doctornowhere.event.HorrorDirector.get().data(p).safe) continue;
			for (WatcherEntity e : w.getEntitiesByClass(WatcherEntity.class, p.getBoundingBox().expand(90, 30, 90), x -> x.isAlive() && x.instinct() == null && !x.isHunting() && x.squaredDistanceTo(p) > 14 * 14 && x.creature.ordinal() > 4)) {
				Vec3d to = follow(p.getUuid(), Mc.pos(e), now);
				if (to != null) e.getNavigation().startMovingTo(to.x, to.y, to.z, 1.0);
			}
		}
	}

	/** The newest mark one person left within reach of a nose at this place, or null. */
	public static Vec3d follow(UUID who, Vec3d nose, long now) {
		Mark best = null;
		int cx = (int) Math.floor(nose.x) >> 4, cz = (int) Math.floor(nose.z) >> 4;
		for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) {
			ArrayDeque<Mark> l = MARKS.get(ChunkPos.toLong(cx + i, cz + j));
			if (l == null) continue;
			for (Mark m : l) if (who.equals(m.who) && now - m.born < 20 * 100 && (best == null || m.born > best.born) && Math.hypot(m.x - nose.x, m.z - nose.z) < 15 && Math.abs(m.y - nose.y) < 6) best = m;
		}
		return best == null ? null : new Vec3d(best.x, best.y, best.z);
	}

	/** Lays a trail over the ground that is already there, as if somebody had come this way a while ago. */
	public static int trail(ServerWorld w, Vec3d from, Vec3d to, int kind, boolean blood) {
		Random r = w.getRandom();
		double len = Math.hypot(to.x - from.x, to.z - from.z), stride = kind == DRAG || kind == SMEAR ? 0.62 : kind == BOOT ? 0.8 : 1.25;
		if (len < 1) return 0;
		double dx = (to.x - from.x) / len, dz = (to.z - from.z) / len, bend = (r.nextDouble() - 0.5) * len * 0.35;
		UUID who = UUID.randomUUID();
		int n = 0, before = count;
		Vec3d last = from;
		for (double d = 0; d < len; d += stride) {
			double off = Math.sin(d / len * Math.PI) * bend + Math.sin(d * 0.5) * 0.35, x = from.x + dx * d - dz * off, z = from.z + dz * d + dx * off;
			if (!w.isChunkLoaded((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4)) continue;
			int y = w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
			float yaw = (float) Math.toDegrees(Math.atan2(-(x - last.x), z - last.z));
			last = new Vec3d(x, y, z);
			double side = kind == DRAG || kind == SMEAR ? 0 : (n++ % 2 == 0 ? 1 : -1) * (kind == BOOT ? 0.14 : 0.3);
			print(w, new Vec3d(x - dz * side, y, z + dx * side), yaw, kind, who);
			if (blood && DnConfig.get().environment.bloodLikeEffects && r.nextInt(3) == 0) print(w, new Vec3d(x + r.nextGaussian() * 0.25, y, z + r.nextGaussian() * 0.25), r.nextInt(360), BLOOD, who);
		}
		return count - before;
	}

	/** Somebody came through here hurt, or was brought through. What is at the end of it depends. */
	public static String find(War war, ServerPlayerEntity p, int k) {
		ServerWorld w = war.world;
		Random r = w.getRandom();
		Vec3d a = Mc.around(p, r.nextInt(160) - 80, 14 + r.nextInt(8));
		double away = Math.atan2(a.z - p.getZ(), a.x - p.getX()) + (r.nextDouble() - 0.5);
		Vec3d b = new Vec3d(a.x + Math.cos(away) * 34, 0, a.z + Math.sin(away) * 34);
		if (!w.isChunkLoaded((int) b.x >> 4, (int) b.z >> 4)) return null;
		b = new Vec3d(b.x, w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) b.x, (int) b.z), b.z);
		var spot = Mc.standNear(w, b, 1.5F);
		if (spot.isEmpty() || !w.getFluidState(BlockPos.ofFloored(spot.get()).down()).isEmpty()) return null;
		if (k < 45) { // still alive, for now
			if (trail(w, a, spot.get(), BOOT, true) < 8) return null;
			SoldierEntity e = SoldierEntity.spawn(w, spot.get(), Faction.ALL[r.nextInt(15)], r.nextInt(5) == 0 ? SoldierEntity.Role.FAKE : SoldierEntity.Role.WOUNDED, -3);
			if (e != null) {
				e.stance(SoldierEntity.DOWN);
				Roads.later(20 * 60 * 9, e::discard);
			}
			return "wounded";
		}
		if (k < 75) { // something pulled him off the road
			if (trail(w, a, spot.get(), DRAG, true) < 8) return null;
			SoldierEntity e = SoldierEntity.spawn(w, spot.get(), Faction.ALL[r.nextInt(15)], SoldierEntity.Role.REGULAR, -3);
			if (e != null) e.damage(w, w.getDamageSources().generic(), 1000F);
			return "dragged";
		}
		if (trail(w, a, spot.get(), CLAW, false) < 6) return null;
		return "claws"; // it only went by
	}

	/** Something walked round the house while everybody slept. */
	public static void circled(ServerWorld w, Vec3d home, double radius) {
		int kind = w.getRandom().nextBoolean() ? CLAW : HAND;
		UUID who = UUID.randomUUID();
		for (double a = 0, n = 0; a < Math.PI * 2 * 1.2; a += 1.3 / radius, n++) {
			double d = radius + Math.sin(a * 3) * 1.4 + (n % 2 == 0 ? 0.3 : -0.3), x = home.x + Math.cos(a) * d, z = home.z + Math.sin(a) * d;
			if (!w.isChunkLoaded((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4)) continue;
			print(w, new Vec3d(x, w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z)), z), (float) Math.toDegrees(a), kind, who);
		}
	}
}
