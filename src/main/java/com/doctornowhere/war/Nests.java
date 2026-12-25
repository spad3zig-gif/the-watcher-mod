package com.doctornowhere.war;

import com.doctornowhere.block.ModBlocks;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.Creature;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.event.HorrorContext;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.item.ModItems;
import com.doctornowhere.network.Net;
import com.doctornowhere.survival.Scenes;
import com.doctornowhere.survival.Survival;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.WarMap.Site;
import com.doctornowhere.war.WarMap.Size;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.item.ItemStack;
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

/**
 * The Unseen: the monsters as a side of their own. They hold ground in nests that grow if nobody kills them, they take
 * towns, they hunt whoever is out between the walls, and they notice how you got away last time.
 */
public final class Nests {
	private static final Map<UUID, Double> PRESSURE = new HashMap<>();
	private static final Map<UUID, Long> CALM = new HashMap<>();
	private static final int[] GROWS = {0, 3, 7, 14};

	private Nests() {}

	public static void clear() {
		PRESSURE.clear();
		CALM.clear();
	}

	/** One possible nest in every other cell, away from the towns. */
	static void seed(War war) {
		if (!war.save.nests.isEmpty()) return;
		java.util.Random r = new java.util.Random(WarMap.mix(war.map.seed, 5, 1234));
		int id = 0;
		for (int i = 0; i < WarMap.SIDE; i++) for (int j = 0; j < WarMap.SIDE; j++) {
			if ((i + j) % 2 != 0) continue;
			int x = i * WarMap.CELL - WarMap.HALF + 30 + r.nextInt(WarMap.CELL - 60), z = j * WarMap.CELL - WarMap.HALF + 30 + r.nextInt(WarMap.CELL - 60);
			if (Math.hypot(x, z) < 420 || war.map.near(x, z, 70) != null) continue;
			WarSave.Nest n = new WarSave.Nest();
			n.id = id++;
			n.x = x;
			n.z = z;
			n.age = r.nextInt(6);
			n.alive = r.nextInt(3) > 0;
			n.quietUntil = n.alive ? -1 : r.nextInt(12);
			war.save.nests.add(n);
		}
	}

	/** Blood nearby makes them grow. */
	static void feed(War war, double x, double z) {
		for (WarSave.Nest n : war.save.nests) if (n.alive && Math.hypot(n.x - x, n.z - z) < 420) n.age += 0.02;
	}

	public static WarSave.Nest near(War war, double x, double z, double within) {
		WarSave.Nest best = null;
		for (WarSave.Nest n : war.save.nests) if (n.alive && Math.hypot(n.x - x, n.z - z) < within) {
			within = Math.hypot(n.x - x, n.z - z);
			best = n;
		}
		return best;
	}

	static void second(War war) {
		if (!DnConfig.get().war.nests) return;
		ServerWorld w = war.world;
		long now = w.getTime();
		if (now % 600 < 20) for (WarSave.Nest n : war.save.nests) {
			if (!n.alive) {
				if (n.quietUntil >= 0 && war.day() >= n.quietUntil) {
					n.alive = true;
					n.stage = 1;
					n.age = 0;
					n.drawn = 0;
				}
				continue;
			}
			n.age += (Sky.now(war).equals("black") ? 2 : 1) * 600 / 24000.0;
			int s = 1;
			for (int i = 0; i < 4; i++) if (n.age >= GROWS[i]) s = i + 1;
			n.stage = s;
			// the big ones go for towns
			if (n.stage >= 3 && w.getRandom().nextInt(n.stage == 4 ? 220 : 420) == 0) {
				Site t = null;
				for (Site o : war.map.sites) if (!war.town(o).overrun && o.size() != Size.BIG && (n.stage == 4 || o.size() == Size.VILLAGE) && o.distance(n.x, n.z) < 700 && !war.occupied().contains(o.id())) t = o;
				if (t != null && war.save.towns.values().stream().filter(x -> x.overrun).count() < 40 && Horde.of(t) == null) war.overrun(t);
			}
		}
		for (ServerPlayerEntity p : w.getPlayers()) {
			if (p.isSpectator()) continue;
			WarSave.Nest n = near(war, p.getX(), p.getZ(), 90);
			if (n != null && n.drawn < n.stage && w.isChunkLoaded(n.x >> 4, n.z >> 4)) draw(war, n);
			if (n != null && n.stage == 4 && Math.hypot(n.x - p.getX(), n.z - p.getZ()) < 16 && Math.abs(p.getY() - n.y) < 14 && war.person(p).scenes.add("heart" + n.id)) Scenes.heart(p, n.x + 0.5, n.y + 1.5, n.z + 0.5);
			if (!DnConfig.get().war.monstersOutsideTowns || com.doctornowhere.story.Ending.asleep()) continue;
			pressure(p, war, n);
			learn(p, war);
			if (war.truce()) walkers(p, war);
			Site s = war.siteAt(p);
			if (s != null && war.town(s).overrun && p.getRandom().nextInt(16) == 0) hunt(p, war, 1);
		}
	}

	// ---------------------------------------------------------------- the nest itself

	private static void draw(War war, WarSave.Nest n) {
		ServerWorld w = war.world;
		if (n.drawn == 0 && !w.getFluidState(new BlockPos(n.x, w.getTopY(Heightmap.Type.WORLD_SURFACE, n.x, n.z) - 1, n.z)).isEmpty()) { // nothing takes root at sea
			n.alive = false;
			n.quietUntil = -1;
			return;
		}
		if (n.y == Integer.MIN_VALUE) n.y = w.getTopY(Heightmap.Type.OCEAN_FLOOR, n.x, n.z) - 6;
		java.util.Random r = new java.util.Random(n.id * 91L + n.stage);
		int radius = 3 + n.stage * 2;
		for (int s = n.drawn + 1; s <= n.stage; s++) {
			int out = 4 + s * 5;
			for (int x = -out; x <= out; x++) for (int z = -out; z <= out; z++) { // flesh over the ground
				double d = Math.hypot(x, z);
				if (d > out || r.nextDouble() > 1.15 - d / out) continue;
				int gx = n.x + x, gz = n.z + z;
				if (!w.isChunkLoaded(gx >> 4, gz >> 4)) continue;
				int y = w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, gx, gz) - 1;
				BlockPos at = new BlockPos(gx, y, gz);
				if (w.getBlockState(at).getHardness(w, at) < 0 || !w.getFluidState(at).isEmpty()) continue;
				w.setBlockState(at, ModBlocks.NEST_FLESH.getDefaultState(), Block.NOTIFY_LISTENERS);
				if (r.nextInt(26) == 0) w.setBlockState(at.up(), ModBlocks.remains(r.nextInt(3)), Block.NOTIFY_LISTENERS);
				if (s > 1 && r.nextInt(60) == 0) for (int h = 1; h < 3 + r.nextInt(4); h++) w.setBlockState(at.up(h), (r.nextBoolean() ? Blocks.BONE_BLOCK : ModBlocks.NEST_FLESH).getDefaultState(), Block.NOTIFY_LISTENERS);
			}
		}
		// the hole and the chamber
		for (int x = -radius - 1; x <= radius + 1; x++) for (int z = -radius - 1; z <= radius + 1; z++) for (int y = -3; y <= radius; y++) {
			double d = Math.sqrt(x * x + z * z + (y > 0 ? y * y * 1.5 : y * y * 2.5));
			if (d > radius + 1) continue;
			BlockPos at = new BlockPos(n.x + x, n.y + y, n.z + z);
			if (!w.isChunkLoaded(at.getX() >> 4, at.getZ() >> 4)) continue;
			BlockState was = w.getBlockState(at);
			if (was.isOf(ModBlocks.NEST_HEART) || was.getHardness(w, at) < 0) continue;
			w.setBlockState(at, d > radius - 0.4 ? (r.nextInt(9) == 0 ? Blocks.BONE_BLOCK : r.nextInt(14) == 0 ? Blocks.SHROOMLIGHT : ModBlocks.NEST_FLESH).getDefaultState() : Blocks.CAVE_AIR.getDefaultState(), Block.NOTIFY_LISTENERS);
		}
		int top = w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, n.x + radius - 1, n.z);
		for (int y = n.y; y <= top + 1; y++) for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
			BlockPos at = new BlockPos(n.x + radius - 1 + x, y, n.z + z);
			w.setBlockState(at, Blocks.CAVE_AIR.getDefaultState(), Block.NOTIFY_LISTENERS);
			if (x == -1 && z == 0 && y < top) w.setBlockState(at.west(), ModBlocks.NEST_FLESH.getDefaultState(), Block.NOTIFY_LISTENERS);
		}
		for (int y = n.y; y < top; y++) if (y % 2 == 0) w.setBlockState(new BlockPos(n.x + radius, y, n.z + 1), ModBlocks.NEST_FLESH.getDefaultState(), Block.NOTIFY_LISTENERS); // footholds
		else w.setBlockState(new BlockPos(n.x + radius, y, n.z - 1), ModBlocks.NEST_FLESH.getDefaultState(), Block.NOTIFY_LISTENERS);
		BlockPos heart = new BlockPos(n.x, n.y + 1, n.z);
		w.setBlockState(heart.down(), Blocks.BONE_BLOCK.getDefaultState(), Block.NOTIFY_LISTENERS);
		w.setBlockState(heart, ModBlocks.NEST_HEART.getDefaultState(), Block.NOTIFY_LISTENERS);
		for (int i = 0; i < n.stage; i++) {
			BlockPos c = heart.add(r.nextInt(5) - 2, -1, r.nextInt(5) - 2);
			if (c.getX() == heart.getX() && c.getZ() == heart.getZ() || !w.getBlockState(c).isAir()) continue;
			w.setBlockState(c, Blocks.BARREL.getDefaultState(), Block.NOTIFY_LISTENERS);
			if (w.getBlockEntity(c) instanceof net.minecraft.block.entity.BarrelBlockEntity b) {
				int k = 0;
				for (ItemStack s : Loot.town(Loot.Kind.NEST, r)) b.setStack(k++, s);
			}
			break;
		}
		n.drawn = n.stage;
	}

	private static WarSave.Nest at(BlockPos p) {
		War war = War.get();
		return war == null ? null : near(war, p.getX(), p.getZ(), 6);
	}

	/** Takes a piece. It is still beating, and the rest of it knows where it is. */
	public static void cut(ServerPlayerEntity p, BlockPos at) {
		War war = War.get();
		if (war == null) return;
		if (p.getInventory().contains(s -> s.isOf(ModItems.NEST_PIECE))) {
			p.sendMessage(Text.literal("You are already carrying one."), true);
			return;
		}
		p.giveItemStack(new ItemStack(ModItems.NEST_PIECE));
		Net.sound(p, "gore", Vec3d.ofCenter(at), 1.2F, 0.7F);
		p.sendMessage(Text.literal("It is warm, and it is pulling. They will come for it.").formatted(Formatting.DARK_RED, Formatting.ITALIC), false);
		hunt(p, war, 2);
	}

	public static void killed(ServerPlayerEntity p, BlockPos at) {
		WarSave.Nest n = at(at);
		if (n != null) dies(n, p);
	}

	/** @param p whoever did it, or null when it burned */
	static void dies(WarSave.Nest n, ServerPlayerEntity p) {
		War war = War.get();
		if (war == null || !n.alive) return;
		BlockPos at = new BlockPos(n.x, n.y == Integer.MIN_VALUE ? 60 : n.y + 1, n.z);
		Random r = war.world.getRandom();
		n.alive = false;
		n.quietUntil = war.day() + 5;
		n.drawn = 0;
		if (p != null) com.doctornowhere.story.Story.did(p, "nest");
		war.news("Something died in the ground near " + war.map.nearest(n.x, n.z).name() + ". The road is quieter.");
		for (ServerPlayerEntity o : war.world.getPlayers()) if (Math.hypot(o.getX() - n.x, o.getZ() - n.z) < 90) {
			Net.sound(o, "choir", Vec3d.ofCenter(at), 4F, 0.5F);
			Net.effect(o, "shake", 60);
			CALM.put(o.getUuid(), war.world.getTime() + 20L * 60 * 12);
			PRESSURE.put(o.getUuid(), 0.0);
			o.sendMessage(Text.literal("The nest is dead. This land will be quiet for a few days.").formatted(Formatting.GREEN), false);
		}
		for (int i = 0; p != null && i < 3; i++) Block.dropStack(war.world, at, new ItemStack(i == 0 ? ModItems.CERAMIC_PLATE : ModItems.KEVLAR_FIBER, 1 + r.nextInt(3)));
	}

	// ---------------------------------------------------------------- being hunted

	private static double wanted(ServerPlayerEntity p, War war, WarSave.Nest n) {
		WarSave.Person w = war.person(p);
		double k = 0.05;
		if (war.world.isNight()) k += 0.14;
		if (n != null) k += 0.05 * n.stage;
		if (com.doctornowhere.story.Ending.risen()) k += 0.08;
		if (w.bleeding) k += 0.08;
		if (w.sanity < 40) k += 0.04;
		if (war.world.getLightLevel(p.getBlockPos()) < 4) k += 0.04;
		if (Sky.sees(war, p)) k += 0.3;
		k += Noise.of(p) * 0.035 + w.marks.size() * 0.03;
		if (p.getInventory().contains(s -> s.isOf(ModItems.NEST_PIECE))) k += 0.5;
		if (p.isSneaking()) k *= 0.6;
		if ("forsaken".equals(w.faction)) k *= 0.25;
		return k * switch (DnConfig.get().war.difficulty) {
			case "story" -> 0.5;
			case "nightmare" -> 1.8;
			default -> 1;
		};
	}

	/** How close they are to making up their minds about somebody. 0 to 100. */
	private static void pressure(ServerPlayerEntity p, War war, WarSave.Nest n) {
		if (p.isCreative() || HorrorDirector.get().data(p).safe || Survival.untouchable(p) || Survival.isDown(p)) return;
		UUID id = p.getUuid();
		double v = PRESSURE.getOrDefault(id, 0.0);
		boolean piece = p.getInventory().contains(s -> s.isOf(ModItems.NEST_PIECE));
		boolean underground = p.getY() < 40 && !Mc.isOutside(p);
		if (war.isInside(p) && !piece && !war.truce()) v = Math.max(0, v - 2);
		else {
			boolean fresh = HorrorDirector.get().data(p).secondsPlayed < 60 * 20; // the first twenty minutes are only looking
			if (CALM.getOrDefault(id, 0L) > war.world.getTime() && !piece) v = Math.max(0, v - 0.3);
			else v += wanted(p, war, n) * (fresh ? 0.35 : 1) * (underground ? 0.6 : 1);
			if (fresh) v = Math.min(v, 55);
		}
		Random r = p.getRandom();
		HorrorDirector d = HorrorDirector.get();
		if (v > 30 && v < 60 && r.nextInt(70) == 0) d.run(p, com.doctornowhere.event.HorrorEvents.ALL.values().stream().skip(r.nextInt(com.doctornowhere.event.HorrorEvents.ALL.size())).findFirst().orElseThrow());
		if (v >= 60 && r.nextInt(45) == 0) stalk(p, war);
		if (v >= 100) {
			hunt(p, war, n != null && n.stage > 2 || r.nextInt(4) == 0 ? 2 : 1);
			v = 25;
		}
		PRESSURE.put(id, Math.min(100, v));
	}

	public static double pressureOf(ServerPlayerEntity p) {
		return PRESSURE.getOrDefault(p.getUuid(), 0.0);
	}

	private static Creature pick(ServerPlayerEntity p, War war) {
		List<Creature> all = new ArrayList<>(List.of(Creature.THE_MAW, Creature.THE_STITCHER, Creature.THE_TENANT, Creature.HOLLOW_SWARM, Creature.PALE_WITNESS, Creature.THE_KENNEL, Creature.THE_UNDERSTUDY, Creature.THE_QUIET));
		if (war.world.isDay()) all.addAll(List.of(Creature.DAYSTAR, Creature.THE_KENNEL));
		else all.addAll(List.of(Creature.THE_CHOIR, Creature.THE_MOURNER, Creature.THE_QUIET));
		if (war.person(p).bleeding) all.addAll(List.of(Creature.THE_KENNEL, Creature.THE_KENNEL, Creature.THE_KENNEL));
		for (String m : war.person(p).marks) for (int i = 0; i < 4; i++) if (Creature.byId(m) != null) all.add(Creature.byId(m)); // it has your mark
		Site s = war.map.near(p.getX(), p.getZ(), 90);
		if (s != null && war.town(s).fell > war.day() - 4) all.addAll(List.of(Creature.THE_WIDOW_MACHINE, Creature.THE_WIDOW_MACHINE));
		switch (Legends.land(war.world, p.getBlockPos())) { // every country has its own
			case 1 -> all.addAll(List.of(Creature.THE_MAW, Creature.THE_MAW, Creature.PALE_WITNESS, Creature.PALE_WITNESS, Creature.THE_QUIET));
			case 2 -> all.addAll(List.of(Creature.HOLLOW_SWARM, Creature.HOLLOW_SWARM, Creature.THE_CHOIR, Creature.THE_STITCHER, Creature.HOLLOW_SWARM));
			case 3 -> all.addAll(List.of(Creature.THE_TENANT, Creature.THE_TENANT, Creature.THE_UNDERSTUDY, Creature.THE_STITCHER, Creature.THE_KENNEL));
			case 4 -> all.addAll(List.of(Creature.HOLLOW_SWARM, Creature.THE_KENNEL, Creature.THE_KENNEL, Creature.THE_MAW, Creature.THE_MAW));
			default -> { }
		}
		all.removeIf(c -> !DnConfig.get().creature(c).enabled);
		return all.isEmpty() ? Creature.THE_MAW : all.get(p.getRandom().nextInt(all.size()));
	}

	private static void stalk(ServerPlayerEntity p, War war) {
		HorrorDirector d = HorrorDirector.get();
		new HorrorContext(d, p, d.data(p)).spawn(pick(p, war), 24, 40, p.getRandom().nextInt(360), 30, WatcherEntity.Mode.STALK, 50, true);
	}

	/** They come. Where from depends on what you have been doing. */
	public static int hunt(ServerPlayerEntity p, War war, int n) {
		HorrorDirector d = HorrorDirector.get();
		double[] h = war.person(p).habits;
		int came = 0;
		for (int i = 0; i < n; i++) {
			double angle = h[1] > 40 ? 180 : p.getRandom().nextInt(360); // those who shoot from far away are come at from behind
			if (h[5] > 40) angle = 0; // those who run are waited for
			WatcherEntity m = new HorrorContext(d, p, d.data(p)).spawn(pick(p, war), 16, 32, angle, 40, WatcherEntity.Mode.HUNT, 55, true);
			if (m == null) continue;
			came++;
			m.addCommandTag("unseen");
			came += followers(m, p, war);
		}
		if (came > 0) {
			Net.sound(p, "dread", p.getEyePos(), 1F, 0.9F);
			if (h[4] > 40) outLights(p, war); // those who hide in the light lose it first
		}
		return came;
	}

	/** Some of them never come alone. */
	private static int followers(WatcherEntity first, ServerPlayerEntity p, War war) {
		if (!DnConfig.get().monsters.packs || !first.real() || !com.doctornowhere.entity.Nature.of(first.creature).pack()) return 0;
		int n = switch (DnConfig.get().war.difficulty) {
			case "story" -> p.getRandom().nextInt(2);
			case "nightmare" -> 1 + p.getRandom().nextInt(3);
			default -> 1 + p.getRandom().nextInt(2);
		};
		com.doctornowhere.entity.Pack pack = new com.doctornowhere.entity.Pack();
		pack.add(first);
		int came = 0;
		for (int i = 0; i < n; i++) {
			if (!HorrorDirector.get().mayAppear(p, first.creature)) break;
			var at = Mc.standNear(war.world, Mc.pos(first).add(p.getRandom().nextInt(9) - 4, 0, p.getRandom().nextInt(9) - 4), first.creature.height);
			if (at.isEmpty()) continue;
			WatcherEntity m = HorrorDirector.get().spawn(p, first.creature, at.get(), WatcherEntity.Mode.HUNT, 20 * 60, true);
			if (m == null) continue;
			m.setHealth(m.getMaxHealth() * 0.6F); // the young ones
			pack.add(m);
			came++;
		}
		if (came > 0) first.setHealth(first.getMaxHealth() * 0.8F);
		return came;
	}

	private static void outLights(ServerPlayerEntity p, War war) {
		int n = 0;
		HorrorDirector d = HorrorDirector.get();
		HorrorContext x = new HorrorContext(d, p, d.data(p));
		for (BlockPos b : BlockPos.iterateOutwards(p.getBlockPos(), 9, 4, 9)) {
			if (n >= 8) break;
			if (war.world.getBlockState(b).getLuminance() > 9 && x.illusion(b.toImmutable(), Blocks.AIR.getDefaultState(), 40)) n++;
		}
		if (n > 0) Net.sound(p, "minecraft:block.fire.extinguish", p.getEyePos(), 0.8F, 0.8F);
	}

	/** Habits: 0 hiding in small rooms, 1 sniping, 2 high places, 3 behind doors, 4 light, 5 running. */
	private static void learn(ServerPlayerEntity p, War war) {
		double[] h = war.person(p).habits;
		if (h == null || h.length < 6) war.person(p).habits = h = new double[6];
		boolean chased = false;
		for (WatcherEntity w : HorrorDirector.get().watchers()) if (w.isHunting() && w.getEntityWorld() == p.getEntityWorld() && w.squaredDistanceTo(p) < 40 * 40) chased = true;
		if (chased) {
			ServerWorld w = war.world;
			BlockPos at = p.getBlockPos();
			int walls = 0;
			for (var dir : net.minecraft.util.math.Direction.Type.HORIZONTAL) if (w.getBlockState(at.offset(dir, 1)).isSolidBlock(w, at.offset(dir, 1)) || w.getBlockState(at.offset(dir, 2)).isSolidBlock(w, at.offset(dir, 2))) walls++;
			if (walls >= 3) h[0] += 0.6;
			if (com.doctornowhere.item.GunItem.scoped(p)) h[1] += 1;
			if (p.getY() - w.getTopY(Heightmap.Type.OCEAN_FLOOR, at.getX() + 8, at.getZ() + 8) > 6) h[2] += 0.6;
			for (BlockPos b : BlockPos.iterateOutwards(at, 3, 1, 3)) if (w.getBlockState(b).isIn(net.minecraft.registry.tag.BlockTags.DOORS)) {
				h[3] += 0.4;
				break;
			}
			if (w.getLightLevel(net.minecraft.world.LightType.BLOCK, at) > 11) h[4] += 0.4;
			if (p.isSprinting()) h[5] += 0.4;
		}
		for (int i = 0; i < 6; i++) h[i] = Math.max(0, Math.min(100, h[i] - 0.004));
	}

	/** What a hunter does about it when you have shut yourself in. */
	public static void adapt(WatcherEntity m, ServerPlayerEntity p) {
		War war = War.get();
		if (war == null || p.getEntityWorld() != war.world || m.age % 40 != 0) return;
		double[] h = war.person(p).habits;
		if (h[3] > 25 || h[0] > 25) for (BlockPos b : BlockPos.iterateOutwards(m.getBlockPos(), 2, 2, 2)) {
			BlockState s = war.world.getBlockState(b);
			if (s.getBlock() instanceof net.minecraft.block.DoorBlock && !s.get(net.minecraft.state.property.Properties.OPEN)) {
				if (h[3] > 60 && DnConfig.get().war.blockDamage && s.isIn(net.minecraft.registry.tag.BlockTags.WOODEN_DOORS)) war.world.breakBlock(b, false, m);
				else war.world.setBlockState(b, s.with(net.minecraft.state.property.Properties.OPEN, true));
				Net.sound(p, "knock", Vec3d.ofCenter(b), 1.4F, 0.8F);
				return;
			}
		}
		if (h[2] > 25 && p.getY() - m.getY() > 3 && m.horizontalCollision) m.setVelocity(m.getVelocity().x, 0.5, m.getVelocity().z); // it has learned to climb
	}

	// ---------------------------------------------------------------- truce nights

	private static void walkers(ServerPlayerEntity p, War war) {
		if (p.getRandom().nextInt(26) != 0) return;
		HorrorDirector d = HorrorDirector.get();
		Creature[] c = {Creature.SKYBOUND, Creature.THE_CHOIR, Creature.PALE_WITNESS, Creature.THE_USHER, Creature.THE_MOURNER};
		boolean out = Mc.isOutside(p);
		new HorrorContext(d, p, d.data(p)).spawn(c[p.getRandom().nextInt(c.length)], 20, 50, p.getRandom().nextInt(360), 40, out ? WatcherEntity.Mode.HUNT : WatcherEntity.Mode.WATCH, 45, true);
		if (out) Survival.sanity(p, -3);
	}

	/** A piece of a heart left in a town brings them there. */
	static void bait(War war, SoldierEntity near) {
		Site s = war.map.byId(near.site);
		if (s != null && !Horde.start(war, s, 1)) war.overrun(s);
	}
}
