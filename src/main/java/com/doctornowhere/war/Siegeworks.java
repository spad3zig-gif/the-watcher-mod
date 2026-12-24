package com.doctornowhere.war;

import com.doctornowhere.campaign.Campaign;
import com.doctornowhere.campaign.City;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.VehicleEntity;
import com.doctornowhere.network.Net;
import com.doctornowhere.war.WarMap.Site;
import com.doctornowhere.war.WarMap.Size;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.entity.LivingEntity;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.Heightmap;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A town wall in a battle: the gates that are shut, the stones that come out of it one shell at a time, the hole in the
 * end, and the people who fill it in again when it is over. Only blocks that belong to the wall ever change.
 */
public final class Siegeworks {
	private static final int FLAGS = Block.NOTIFY_LISTENERS | Block.FORCE_STATE;
	/** Towns where somebody is filling in a hole. */
	private static final Map<Integer, Masons> WORK = new HashMap<>();

	private final War war;
	private final ServerWorld w;
	private final Site site;
	private final int y;
	/** Which side of town they are on. */
	public double angle;
	/** What the wall can still take, and what it could take when they came. */
	private double left;
	private final double whole, was;
	private boolean open;
	/** Ticks they have stood in front of it. */
	public int waited;

	private Siegeworks(War war, Site site, double angle, double wall) {
		this.war = war;
		this.site = site;
		w = war.world;
		y = war.map.height(w, site);
		this.angle = angle;
		was = wall;
		Campaign c = Campaign.get();
		int walls = c == null ? 0 : c.realm(war.owner(site).ordinal()).level(com.doctornowhere.campaign.Realm.Tech.WALLS);
		whole = left = Math.max(1, (site.size() == Size.BIG ? 2700 : 1900) * wall / 100 * (1 + walls * 0.08) * DnConfig.get().campaign.siegeLength);
	}

	/** @return null when there is no wall to speak of, or nobody may break anything */
	static Siegeworks of(War war, Site site, double angle, double wall) {
		Campaign c = Campaign.get();
		if (c == null || !c.walled(site) || wall < 8 || !DnConfig.get().war.blockDamage) return null;
		return new Siegeworks(war, site, angle, wall);
	}

	/** Big Battles digs trenches outside the walls and sends people in and out of the gates: there the wall is open from the start. */
	static boolean dugIn() {
		return FabricLoader.getInstance().isModLoaded("watcher_battles");
	}

	public boolean open() {
		return open;
	}

	/** From 0 to 100. */
	public double stands() {
		return open ? 0 : Math.max(1, left / whole * was);
	}

	// ---------------------------------------------------------------- the blocks

	private static int tall(Site s) {
		return s.size() == Size.BIG ? 9 : 6;
	}

	/** Every block of the wall within so many blocks to either side of this place, as it was built. */
	static Map<BlockPos, BlockState> stones(War war, Site s, double angle, double half) {
		int r = s.size().radius, y = war.map.height(war.world, s), x = (int) Math.round(s.x() + Math.cos(angle) * (r - 1.5)), z = (int) Math.round(s.z() + Math.sin(angle) * (r - 1.5)), n = (int) Math.ceil(half) + 3;
		Paint p = new Paint(war.world, x - n, z - n, x + n, z + n, true);
		TownBuilder.walls(p, s, y, x - n, z - n, x + n, z + n);
		Map<BlockPos, BlockState> out = new LinkedHashMap<>();
		p.plan().entrySet().stream().filter(e -> !e.getValue().isAir() && Math.abs(aside(s, e.getKey(), angle)) <= half).sorted(java.util.Comparator.comparingInt((Map.Entry<BlockPos, BlockState> e) -> e.getKey().getY()).thenComparingInt(e -> e.getKey().getX()).thenComparingInt(e -> e.getKey().getZ())).forEach(e -> out.put(e.getKey(), e.getValue()));
		return out;
	}

	/** The whole wall, as far as it is loaded, from the ground up. */
	private static List<Map.Entry<BlockPos, BlockState>> ring(War war, Site s) {
		int r = s.size().radius + 1, y = war.map.height(war.world, s);
		Paint p = new Paint(war.world, s.x() - r, s.z() - r, s.x() + r, s.z() + r, true);
		TownBuilder.walls(p, s, y, s.x() - r, s.z() - r, s.x() + r, s.z() + r);
		List<Map.Entry<BlockPos, BlockState>> out = new ArrayList<>();
		for (Map.Entry<BlockPos, BlockState> e : p.plan().entrySet()) if (!e.getValue().isAir() && war.world.isChunkLoaded(e.getKey().getX() >> 4, e.getKey().getZ() >> 4)) out.add(e);
		out.sort(java.util.Comparator.comparingInt((Map.Entry<BlockPos, BlockState> e) -> e.getKey().getY()).thenComparingInt(e -> e.getKey().getX()).thenComparingInt(e -> e.getKey().getZ()));
		return out;
	}

	/** How far to the side of a line from the middle of town. */
	private static double aside(Site s, BlockPos p, double angle) {
		return -(p.getX() + 0.5 - s.x()) * Math.sin(angle) + (p.getZ() + 0.5 - s.z()) * Math.cos(angle);
	}

	private static double half(Site s) {
		return s.size() == Size.BIG ? 4.2 : 3.4;
	}

	/** What lies in front of the hole and behind it, the same every time. */
	private static Map<BlockPos, BlockState> rubble(War war, Site s, double angle) {
		ServerWorld w = war.world;
		java.util.Random r = new java.util.Random(s.seed() ^ Math.round(angle * 1000));
		Map<BlockPos, BlockState> out = new LinkedHashMap<>();
		for (int i = 0; i < 46; i++) {
			double d = s.size().radius - 1.5 + r.nextGaussian() * 3, a = (r.nextDouble() - 0.5) * half(s) * 2.6;
			int x = (int) Math.floor(s.x() + Math.cos(angle) * d - Math.sin(angle) * a), z = (int) Math.floor(s.z() + Math.sin(angle) * d + Math.cos(angle) * a);
			BlockState b = (r.nextInt(3) == 0 ? Blocks.GRAVEL : r.nextBoolean() ? Blocks.COBBLESTONE_SLAB : Blocks.STONE_BRICK_SLAB).getDefaultState();
			if (Math.abs(a) < 1.2) continue; // there is always a way through the middle
			out.put(new BlockPos(x, w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z), z), b);
		}
		return out;
	}

	private static boolean loaded(ServerWorld w, Site s, double angle) {
		int x = (int) (s.x() + Math.cos(angle) * s.size().radius), z = (int) (s.z() + Math.sin(angle) * s.size().radius);
		for (int a = -12; a <= 12; a += 12) for (int b = -12; b <= 12; b += 12) if (!w.isChunkLoaded(x + a >> 4, z + b >> 4)) return false;
		return true;
	}

	/** Takes the wall out here, all of it. */
	private static void carve(War war, Site s, double angle, boolean loud) {
		ServerWorld w = war.world;
		Random r = w.getRandom();
		double half = half(s);
		int y = war.map.height(w, s);
		for (Map.Entry<BlockPos, BlockState> e : stones(war, s, angle, half + 1.6).entrySet()) {
			BlockPos p = e.getKey();
			double off = Math.abs(aside(s, p, angle)), up = p.getY() - y;
			if (off > half && r.nextInt(3) > 0 && up < tall(s) - 1 || off > half + up * 0.12 + 1) continue; // ragged at the edges
			if (!w.getBlockState(p).isOf(e.getValue().getBlock())) continue; // not theirs, or not there
			w.setBlockState(p, Blocks.AIR.getDefaultState(), FLAGS);
			if (loud && r.nextInt(5) == 0) w.spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, e.getValue()), p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 8, 0.6, 0.6, 0.6, 0.1);
		}
		for (Map.Entry<BlockPos, BlockState> e : rubble(war, s, angle).entrySet()) if (w.getBlockState(e.getKey()).isAir() && w.getBlockState(e.getKey().down()).isOpaqueFullCube()) w.setBlockState(e.getKey(), e.getValue(), FLAGS);
		war.town(s).wrecked = war.day();
	}

	// ---------------------------------------------------------------- gates

	/** The four ways in: every place a bar goes, and the small door in the middle of each. */
	private static void gates(War war, Site s, boolean shut) {
		ServerWorld w = war.world;
		int y = war.map.height(w, s);
		double r = s.size().radius - 1.5;
		for (Direction d : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST}) {
			boolean along = d.getAxis() == Direction.Axis.Z;
			int sign = d.getOffsetX() + d.getOffsetZ();
			List<BlockPos> bars = new ArrayList<>();
			boolean here = true;
			for (int o = 6; o <= 10; o++) {
				int far = (int) Math.floor(Math.sqrt(r * r - o * o)) * sign;
				BlockPos b = along ? new BlockPos(s.x() + o, y, s.z() + far) : new BlockPos(s.x() + far, y, s.z() + o);
				if (!w.isChunkLoaded(b.getX() >> 4, b.getZ() >> 4)) here = false;
				for (int k = 0; k < 5; k++) bars.add(b.up(k));
			}
			if (!here) continue;
			for (int i = 0; i < bars.size(); i++) {
				BlockPos b = bars.get(i);
				BlockState is = w.getBlockState(b);
				boolean door = i == 10 || i == 11;
				if (!shut) {
					if (is.isOf(Blocks.IRON_BARS) || door && is.isOf(Blocks.SPRUCE_DOOR)) w.setBlockState(b, Blocks.AIR.getDefaultState(), FLAGS);
				} else if (is.isAir()) w.setBlockState(b, door ? Blocks.SPRUCE_DOOR.getDefaultState().with(DoorBlock.FACING, d).with(DoorBlock.HALF, i == 10 ? DoubleBlockHalf.LOWER : DoubleBlockHalf.UPPER) : Blocks.IRON_BARS.getDefaultState(), FLAGS);
			}
			if (!shut) continue;
			for (BlockPos b : bars) if (w.getBlockState(b).isOf(Blocks.IRON_BARS)) w.setBlockState(b, Block.postProcessState(w.getBlockState(b), w, b), FLAGS);
			w.playSound(null, bars.get(12), net.minecraft.sound.SoundEvents.BLOCK_IRON_DOOR_CLOSE, SoundCategory.BLOCKS, 3F, 0.6F);
		}
	}

	/** Before the first shell falls. */
	void shut() {
		City k = city();
		if (k == null || dugIn()) return;
		k.shut = true;
		gates(war, site, true);
	}

	private City city() {
		Campaign c = Campaign.get();
		return c == null ? null : c.city(site.id());
	}

	// ---------------------------------------------------------------- while it stands

	/** Where somebody waits for it to come down. */
	Vec3d camp(int i) {
		double a = angle + (i % 9 - 4) * 0.085, d = site.size().radius + 25 + i % 4 * 4;
		int x = (int) Math.floor(site.x() + Math.cos(a) * d), z = (int) Math.floor(site.z() + Math.sin(a) * d);
		int g = w.isChunkLoaded(x >> 4, z >> 4) ? w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z) : y;
		Vec3d at = new Vec3d(x + 0.5, g, z + 0.5);
		Campaign c = Campaign.get();
		Vec3d behind = c == null ? null : c.cover(at, angle + Math.PI);
		return behind == null ? at : behind;
	}

	/** The middle of the hole, a few steps inside. */
	Vec3d gap() {
		int r = site.size().radius - 9;
		return new Vec3d(site.x() + Math.cos(angle) * r, y, site.z() + Math.sin(angle) * r);
	}

	/** One tick of guns against stone. @param attackers how many of them are here @return whether it has just come down */
	boolean tick(int attackers) {
		if (open) return false;
		waited++;
		if (waited == 30) man();
		if (waited % 40 == 0) stand();
		int tanks = 0;
		VehicleEntity gun = null;
		if (waited % 45 == 0) {
			for (VehicleEntity v : w.getEntitiesByClass(VehicleEntity.class, new net.minecraft.util.math.Box(site.x() - 200, -64, site.z() - 200, site.x() + 200, 320, site.z() + 200), v -> v.site == site.id() && v.attacker && v.kind() == VehicleEntity.Kind.TANK)) {
				tanks++;
				gun = v;
				v.orders = camp(tanks * 3);
			}
			double blow = attackers == 0 ? 0 : 45 * (1 + Math.min(3, tanks) * 0.55 + Math.min(20, attackers) * 0.012);
			if (blow > 0 && loaded(w, site, angle)) {
				hit(gun);
				left -= blow * (0.7 + w.getRandom().nextDouble() * 0.6);
			}
		}
		if (left > 0) return false;
		fall();
		return true;
	}

	/** One shell, and what it takes with it. */
	private void hit(VehicleEntity gun) {
		Random r = w.getRandom();
		double off = (r.nextDouble() - 0.5) * half(site) * 1.9, d = site.size().radius - 0.4;
		Vec3d at = new Vec3d(site.x() + Math.cos(angle) * d - Math.sin(angle) * off, y + 1.2 + r.nextDouble() * (tall(site) - 2), site.z() + Math.sin(angle) * d + Math.cos(angle) * off);
		if (gun != null) {
			Vec3d from = gun.getEntityPos().add(0, 2, 0);
			for (ServerPlayerEntity p : w.getPlayers()) if (p.squaredDistanceTo(from) < 200 * 200) Net.sound(p, "cannon", from, 10F, 1F);
			w.spawnParticles(ParticleTypes.LARGE_SMOKE, from.x, from.y, from.z, 12, 0.3, 0.2, 0.3, 0.05);
		} else if (Horde.of(site) == null) {
			Vec3d far = new Vec3d(site.x() + Math.cos(angle) * (site.size().radius + 90), y + 6, site.z() + Math.sin(angle) * (site.size().radius + 90)); // from somewhere behind the trees
			for (ServerPlayerEntity p : w.getPlayers()) if (p.squaredDistanceTo(at) < 180 * 180) Net.sound(p, "blast_far", far, 8F, 1.2F);
		}
		Roads.later(gun != null ? 4 : 14, () -> {
			if (open) return;
			Blast.against(w, at, 1.8F);
			double size = 1.3 + r.nextDouble() * 0.9;
			for (Map.Entry<BlockPos, BlockState> e : stones(war, site, angle, half(site) + 2).entrySet()) {
				BlockPos p = e.getKey();
				if (p.getY() == y || p.toCenterPos().squaredDistanceTo(at) > size * size || !w.getBlockState(p).isOf(e.getValue().getBlock())) continue;
				w.setBlockState(p, Blocks.AIR.getDefaultState(), FLAGS);
				w.spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, e.getValue()), p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 14, 0.4, 0.4, 0.4, 0.12);
			}
			war.town(site).wrecked = war.day();
		});
	}

	/** Something hits it that is not a gun. @return whether it has just come down */
	boolean struck(double blow) {
		if (open || !loaded(w, site, angle)) return false;
		hit(null);
		left -= blow;
		if (left > 0) return false;
		fall();
		return true;
	}

	private void fall() {
		if (open) return;
		open = true;
		carve(war, site, angle, true);
		Vec3d at = new Vec3d(site.x() + Math.cos(angle) * (site.size().radius - 1.5), y + 2, site.z() + Math.sin(angle) * (site.size().radius - 1.5));
		Blast.against(w, at, 3F);
		w.spawnParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, at.x, at.y, at.z, DnConfig.get().performance.lowEnd ? 10 : 60, 3.5, 2, 3.5, 0.03);
		w.spawnParticles(ParticleTypes.EXPLOSION, at.x, at.y + 1, at.z, 8, 2.5, 1.5, 2.5, 0);
		for (ServerPlayerEntity p : w.getPlayers()) if (p.squaredDistanceTo(at) < 90 * 90) Net.effect(p, "shake", 26);
		Campaign c = Campaign.get();
		if (c != null) c.breach(site, angle, true);
	}

	/** The wall is down before it starts: somebody has dug a trench up to it. */
	void atOnce() {
		if (loaded(w, site, angle)) fall();
		else open = true;
	}

	/** A player has set something off close to a wall that is under attack. */
	static void felt(ServerWorld w, net.minecraft.entity.Entity by, Vec3d at, float power) {
		War war = War.get();
		if (war == null || war.world != w || power < 2 || !(by instanceof ServerPlayerEntity)) return;
		Site s = war.map.near(at.x, at.z, 4);
		Battle b = s == null ? null : war.battles.get(s.id());
		Siegeworks k = b == null ? null : b.works();
		if (k == null || k.open || Math.abs(s.distance(at.x, at.z) - s.size().radius + 1.5) > 4 || Math.abs(at.y - k.y) > 11) return;
		k.left -= 130 * power / 3;
		if (k.left <= 0) k.angle = Math.atan2(at.z - s.z(), at.x - s.x()); // wherever that was
	}

	private final Map<SoldierEntity, Vec3d> up = new LinkedHashMap<>();

	/** A few of them go up onto the wall. */
	void man() {
		if (dugIn()) return;
		int want = site.size() == Size.BIG ? 6 : 4;
		for (LivingEntity e : War.combatants(w)) {
			if (up.size() >= want) break;
			if (!(e instanceof SoldierEntity s) || s.site != site.id() || s.attacker || !s.role().fights || s.role() == SoldierEntity.Role.MEDIC || s.stance() == SoldierEntity.DOWN || s.stance() == SoldierEntity.SURRENDER || w.isPlayerInRange(s.getX(), s.getY(), s.getZ(), 14)) continue;
			Vec3d v = perch();
			if (v == null) return; // there is no room up there
			s.refreshPositionAndAngles(v.x, v.y, v.z, (float) Math.toDegrees(Math.atan2(v.z - site.z(), v.x - site.x())) - 90, 0);
			up.put(s, v);
		}
	}

	/** The next place on top of the wall, near where it is being shot at, that somebody can stand on. Not every wall is flat up there. */
	private Vec3d perch() {
		for (int i = 0; i < 24; i++) for (double d : new double[]{2.3, 1.5, 3.1}) {
			double a = angle + (i % 2 == 0 ? 1 : -1) * (half(site) + 4 + i * 1.6) / site.size().radius, r = site.size().radius - d;
			int x = (int) Math.floor(site.x() + Math.cos(a) * r), z = (int) Math.floor(site.z() + Math.sin(a) * r);
			if (!w.isChunkLoaded(x >> 4, z >> 4) || up.values().stream().anyMatch(o -> Math.hypot(o.x - x - 0.5, o.z - z - 0.5) < 1.8)) continue;
			for (int h : new int[]{0, 1, -1, 2}) {
				BlockPos at = new BlockPos(x, y + tall(site) + h, z);
				if (w.getBlockState(at).isAir() && w.getBlockState(at.up()).isAir() && w.getBlockState(at.down()).isSideSolidFullSquare(w, at.down(), net.minecraft.util.math.Direction.UP)) return new Vec3d(x + 0.5, at.getY(), z + 0.5);
			}
		}
		return null;
	}

	/** They stay up there for as long as there is anything to stand on. */
	void stand() {
		up.keySet().removeIf(s -> !s.isAlive() || s.isRemoved() || s.getY() < y + tall(site) - 2.5);
		up.forEach((s, v) -> s.station(v, 1));
	}

	/** And come down when it is over. */
	void down() {
		up.keySet().forEach(s -> s.station(null, 1));
		up.clear();
	}

	public int onTheWall() {
		return up.size();
	}

	// ---------------------------------------------------------------- afterwards, and far away

	/** People filling in a hole. */
	private static final class Masons {
		final Site site;
		final City.Breach breach;
		final List<Map.Entry<BlockPos, BlockState>> steps;
		int next;
		SoldierEntity[] hands = new SoldierEntity[0];

		Masons(Site site, City.Breach breach, List<Map.Entry<BlockPos, BlockState>> steps) {
			this.site = site;
			this.breach = breach;
			this.steps = steps;
		}
	}

	/** Once a second for the towns people are near. */
	static void second(War war) {
		Campaign c = Campaign.get();
		if (c == null) return;
		ServerWorld w = war.world;
		List<Site> near = new ArrayList<>();
		for (ServerPlayerEntity p : w.getPlayers()) {
			Site s = war.map.near(p.getX(), p.getZ(), 80);
			if (s != null && !near.contains(s)) near.add(s);
		}
		WORK.values().removeIf(m -> !near.contains(m.site) || war.battles.containsKey(m.site.id()));
		for (Site s : near) {
			City k = c.city(s.id());
			if (k == null || war.battles.containsKey(s.id()) || Horde.of(s) != null) continue;
			if (k.shut) {
				k.shut = false;
				gates(war, s, false);
			}
			if (k.breaches.isEmpty()) continue;
			boolean fighting = c.besieged(s.id()), whole = k.wall >= 100 || !c.walled(s);
			for (City.Breach b : List.copyOf(k.breaches)) {
				if (!b.open) {
					if (whole) k.breaches.remove(b); // it was filled in before anybody came to look
					else if (loaded(w, s, b.angle)) {
						carve(war, s, b.angle, false);
						b.open = true;
					}
				} else if (!fighting && !WORK.containsKey(s.id()) && loaded(w, s, b.angle) && !war.town(s).overrun) {
					List<Map.Entry<BlockPos, BlockState>> steps = new ArrayList<>();
					for (Map.Entry<BlockPos, BlockState> e : rubble(war, s, b.angle).entrySet()) for (int h = -1; h <= 1; h++) if (w.getBlockState(e.getKey().up(h)) == e.getValue()) steps.add(Map.entry(e.getKey().up(h), Blocks.AIR.getDefaultState()));
					java.util.Set<BlockPos> first = new java.util.HashSet<>();
					for (var e : steps) first.add(e.getKey());
					for (Map.Entry<BlockPos, BlockState> e : ring(war, s)) if (first.contains(e.getKey()) || w.getBlockState(e.getKey()).isReplaceable()) steps.add(e); // and every stone that a shell has knocked out anywhere else
					Masons m = new Masons(s, b, steps);
					double r = s.size().radius - 6;
					m.hands = war.hands(s, new Vec3d(s.x() + Math.cos(b.angle) * r, war.map.height(w, s), s.z() + Math.sin(b.angle) * r), 3);
					WORK.put(s.id(), m);
				}
			}
		}
	}

	/** Every few ticks: one more stone, as far as they have stones. */
	static void tick(War war, long t) {
		if (WORK.isEmpty() || t % 5 != 0) return;
		Campaign c = Campaign.get();
		if (c == null) return;
		ServerWorld w = war.world;
		for (Masons m : List.copyOf(WORK.values())) {
			City k = c.city(m.site.id());
			if (m.next >= m.steps.size()) {
				WORK.remove(m.site.id());
				k.breaches.remove(m.breach);
				if (k.breaches.isEmpty()) k.wall = Math.max(k.wall, 100);
				for (SoldierEntity s : m.hands) if (s.isAlive()) s.post = war.home(m.site);
				for (ServerPlayerEntity p : w.getPlayers()) if (m.site.distance(p.getX(), p.getZ()) < m.site.size().radius + 80) p.sendMessage(net.minecraft.text.Text.literal("The wall of " + m.site.name() + " is closed again.").formatted(net.minecraft.util.Formatting.GRAY), false);
				continue;
			}
			if (m.next > m.steps.size() * Math.max(0.12, k.wall / 100)) continue; // the carts have not come yet
			Map.Entry<BlockPos, BlockState> e = m.steps.get(m.next++);
			BlockPos at = e.getKey();
			BlockState is = w.getBlockState(at);
			if (e.getValue().isAir() ? is.isAir() : !is.isReplaceable()) continue; // somebody has put something there
			w.setBlockState(at, e.getValue(), FLAGS);
			BlockState heard = e.getValue().isAir() ? is : e.getValue();
			w.playSound(null, at, heard.getSoundGroup().getPlaceSound(), SoundCategory.BLOCKS, 0.8F, 0.8F);
			for (SoldierEntity s : m.hands) if (s.isAlive()) {
				s.getLookControl().lookAt(at.toCenterPos());
				if (w.getRandom().nextInt(2) == 0) s.swingHand(net.minecraft.util.Hand.MAIN_HAND);
			}
		}
	}

	static void clear() {
		WORK.clear();
	}

	/** For the tests: how many blocks are missing from the wall here. */
	public static int missing(War war, Site s, double angle, double half) {
		int n = 0;
		for (Map.Entry<BlockPos, BlockState> e : stones(war, s, angle, half).entrySet()) if (!war.world.getBlockState(e.getKey()).isOf(e.getValue().getBlock())) n++;
		return n;
	}
}
