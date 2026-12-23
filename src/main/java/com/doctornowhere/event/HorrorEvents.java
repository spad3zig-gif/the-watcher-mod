package com.doctornowhere.event;

import com.doctornowhere.entity.Creature;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.entity.WatcherEntity.Mode;
import com.doctornowhere.event.HorrorEvent.Category;
import com.doctornowhere.network.Net;
import com.doctornowhere.util.Mc;
import com.doctornowhere.world.HorrorSave;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.CropBlock;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** The event catalogue. Ids are what /dn event takes. */
public final class HorrorEvents {
	public static final Map<String, HorrorEvent> ALL = new LinkedHashMap<>();
	public static final java.util.Set<String> BLOODY = java.util.Set.of("red_trail", "handprints", "wall_writing", "remains", "room_bleeds", "slaughter");
	public static final Map<String, List<String>> CHAINS = new LinkedHashMap<>();
	/** Need somebody else nearby; they never happen to a player on their own. */
	public static final java.util.Set<String> GROUP = java.util.Set.of("behind_friend", "headcount", "left_behind", "everyone_hears");

	private static final Map<Creature, String> SHORT = shorts(Creature.PALE_WITNESS, "witness", Creature.HOLLOW_SWARM, "swarm", Creature.THE_REMNANT, "remnant", Creature.SKYBOUND, "skybound",
			Creature.DAYSTAR, "daystar", Creature.THE_MAW, "maw", Creature.THE_CHOIR, "choir", Creature.THE_TENANT, "tenant", Creature.THE_STITCHER, "stitcher", Creature.THE_MOURNER, "mourner",
			Creature.THE_USHER, "usher", Creature.THE_KENNEL, "kennel", Creature.THE_UNDERSTUDY, "understudy", Creature.THE_WIDOW_MACHINE, "widow", Creature.THE_QUIET, "quiet");

	private static Map<Creature, String> shorts(Object... kv) {
		Map<Creature, String> m = new java.util.EnumMap<>(Creature.class);
		for (int i = 0; i < kv.length; i += 2) m.put((Creature) kv[i], (String) kv[i + 1]);
		return m;
	}

	private HorrorEvents() {}

	static void add(String id, Category cat, int stage, double weight, int cooldown, Creature c, HorrorEvent.Action a) {
		if (ALL.put(id, new HorrorEvent(id, cat, stage, weight, cooldown, c, a)) != null) throw new IllegalStateException("Duplicate event " + id);
	}

	private static void chain(String id, int stage, Creature c, String... steps) {
		CHAINS.put(id, List.of(steps));
		add(id, Category.CHAIN, stage, 1.2, 5400, c, x -> x.director().beginChain(x.player(), id));
	}

	static {
		audio();
		environment();
		creatures();
		chat();
		major();
		HomeEvents.register();
		outside();
		group();
		war();
		chain("chain_home", 1, null, "yard_watch", "window_tap", "circling_steps", "window_witness", "home_message", "house_goes_dark", "window_all");
		chain("chain_witness", 2, Creature.PALE_WITNESS, "radio_static", "sight_witness", "voice_witness", "torches_out", "stalk_witness", "red_trail", "glimpse_behind");
		chain("chain_swarm", 2, Creature.HOLLOW_SWARM, "insect_hum", "crops_wither", "voice_swarm", "sight_swarm", "cobwebs", "hunt_swarm");
		chain("chain_remnant", 2, Creature.THE_REMNANT, "chest_behind", "room_changed", "child_humming", "voice_remnant", "remnant_in_room", "sight_remnant");
		chain("chain_skybound", 2, Creature.SKYBOUND, "distant_groan", "leaves_gone", "sight_skybound", "animals_stare", "follow_skybound", "voice_skybound");
		chain("chain_daystar", 2, Creature.DAYSTAR, "ringing", "sight_daystar", "voice_daystar", "distant_lights", "sun_too_close");
		chain("chain_maw", 2, Creature.THE_MAW, "footsteps_behind", "voice_maw", "sight_maw", "remains", "hunt_maw");
		chain("chain_choir", 3, Creature.THE_CHOIR, "child_humming", "voice_choir", "sight_choir", "room_bleeds", "hunt_choir");
		chain("chain_tenant", 2, Creature.THE_TENANT, "knocking", "voice_tenant", "wall_writing", "window_tenant", "hunt_tenant");
		chain("chain_stitcher", 2, Creature.THE_STITCHER, "footsteps_behind", "voice_stitcher", "sight_stitcher", "remains", "hunt_stitcher");
		chain("chain_usher", 2, Creature.THE_USHER, "knocking", "sight_usher", "every_door_opens", "hunt_usher");
		chain("chain_kennel", 2, Creature.THE_KENNEL, "red_trail", "sight_kennel", "hunt_kennel");
		chain("chain_understudy", 2, Creature.THE_UNDERSTUDY, "footsteps_behind", "sight_understudy", "window_tap", "hunt_understudy");
		chain("chain_widow", 3, Creature.THE_WIDOW_MACHINE, "distant_groan", "sight_widow", "hunt_widow");
		chain("chain_quiet", 2, Creature.THE_QUIET, "sight_quiet", "torches_out", "hunt_quiet");
		chain("chain_mourner", 2, Creature.THE_MOURNER, "weeping", "voice_mourner", "sight_mourner", "room_changed", "hunt_mourner");
	}

	// ---- only heard ---------------------------------------------------------------------------------------------

	private static void audio() {
		add("knocking", Category.AUDIO, 0, 3, 900, null, x -> {
			List<BlockPos> doors = Mc.find(x.player(), 8, 3, s -> s.isIn(BlockTags.DOORS));
			if (doors.isEmpty() && Mc.isOutside(x.player())) return false;
			x.sound("knock", doors.isEmpty() ? x.behind(5) : Vec3d.ofCenter(doors.get(0)), 0.9);
			return true;
		});
		add("footsteps_behind", Category.AUDIO, 0, 3, 700, null, x -> {
			int steps = 4 + x.random().nextInt(4);
			for (int i = 0; i < steps; i++) {
				double d = 9 - i * (6.0 / steps);
				x.later(i * 9 + 1, () -> x.sound("step", x.behind(d).add(0, -1.3, 0), 0.8));
			}
			return true;
		});
		add("underground_rumble", Category.AUDIO, 0, 2.5, 900, null, x -> {
			x.sound("rumble", Mc.pos(x.player()).add(0, -10, 0), 1);
			return true;
		});
		add("breathing", Category.AUDIO, 1, 2, 900, null, x -> {
			if (x.world().getLightLevel(x.player().getBlockPos()) > 7) return false;
			x.sound("breath", x.behind(1.6), 0.7);
			return true;
		});
		add("radio_static", Category.AUDIO, 1, 2, 900, Creature.PALE_WITNESS, x -> {
			x.sound("radio", x.behind(14), 0.9);
			return true;
		});
		add("creaking", Category.AUDIO, 0, 2, 700, null, x -> {
			if (Mc.isOutside(x.player())) return false;
			x.sound("creak", x.behind(6).add(0, 2, 0), 0.8);
			return true;
		});
		add("mining_in_the_walls", Category.AUDIO, 0, 2, 900, null, x -> {
			if (x.player().getY() > 50 || Mc.isOutside(x.player())) return false;
			Vec3d at = x.behind(9);
			for (int i = 0; i < 7; i++) x.later(1 + i * 6, () -> x.sound("minecraft:block.stone.hit", at, 0.7));
			x.later(46, () -> x.sound("minecraft:block.stone.break", at, 0.9));
			return true;
		});
		add("chest_behind", Category.AUDIO, 1, 2, 900, Creature.THE_REMNANT, x -> {
			List<BlockPos> chests = Mc.find(x.player(), 10, 3, s -> s.isOf(Blocks.CHEST) || s.isOf(Blocks.BARREL));
			if (chests.isEmpty()) return false;
			Vec3d at = Vec3d.ofCenter(chests.get(x.random().nextInt(chests.size())));
			x.sound("minecraft:block.chest.open", at, 0.7);
			x.later(50, () -> x.sound("minecraft:block.chest.close", at, 0.7));
			return true;
		});
		add("child_humming", Category.AUDIO, 2, 1.4, 1800, Creature.THE_REMNANT, x -> {
			x.sound("child_hum", x.behind(11), 0.8);
			return true;
		});
		add("insect_hum", Category.AUDIO, 1, 1.8, 900, Creature.HOLLOW_SWARM, x -> {
			for (int i = 0; i < 3; i++) x.later(1 + i * 28, () -> x.sound("swarm", x.behind(8), 0.8));
			return true;
		});
		add("distant_groan", Category.AUDIO, 1, 1.8, 1200, Creature.SKYBOUND, x -> {
			if (!Mc.isOutside(x.player())) return false;
			x.sound("skybound", x.behind(34).add(0, 8, 0), 1);
			return true;
		});
		add("ringing", Category.AUDIO, 1, 1.4, 1200, Creature.DAYSTAR, x -> {
			if (!x.world().isDay() || !Mc.isOutside(x.player())) return false;
			x.sound("daystar", x.behind(20), 0.8);
			return true;
		});
		add("sudden_silence", Category.AUDIO, 1, 1.6, 1500, null, x -> {
			x.effect("silence", 160);
			x.later(130, () -> x.sound("breath", x.behind(2.5), 0.45));
			return true;
		});
		add("heartbeat", Category.AUDIO, 2, 1.5, 1200, null, x -> {
			x.sound("heartbeat", x.player().getEyePos(), 0.8);
			x.effect("vignette", 80);
			return true;
		});
	}

	// ---- seen by one player only, never written to the world ------------------------------------------------------

	static final Predicate<BlockState> LIGHTS = s -> s.isOf(Blocks.TORCH) || s.isOf(Blocks.WALL_TORCH) || s.isOf(Blocks.LANTERN) || s.isOf(Blocks.SOUL_TORCH) || s.isOf(Blocks.SOUL_WALL_TORCH) || s.isOf(Blocks.SOUL_LANTERN);

	private static void environment() {
		add("one_torch_out", Category.ENVIRONMENT, 0, 2.5, 600, null, x -> lightsOut(x, 9, 1, 40));
		add("torches_out", Category.ENVIRONMENT, 1, 2, 1200, null, x -> lightsOut(x, 14, 60, 18));
		add("door_opens", Category.ENVIRONMENT, 0, 2.5, 900, null, x -> {
			List<BlockPos> doors = closedDoors(x, 10);
			if (doors.isEmpty()) return false;
			openDoor(x, doors.get(0), 9);
			return true;
		});
		add("every_door_opens", Category.ENVIRONMENT, 3, 1.4, 2400, null, x -> {
			List<BlockPos> doors = closedDoors(x, 16);
			if (doors.size() < 2) return false;
			doors.stream().limit(12).forEach(d -> openDoor(x, d, 14));
			return true;
		});
		add("distant_lights", Category.ENVIRONMENT, 1, 2, 1200, null, x -> {
			if (!x.world().isNight() || !Mc.isOutside(x.player())) return false;
			double angle = (x.random().nextDouble() - 0.5) * 60;
			int placed = 0;
			for (int i = -1; i <= 1; i++) {
				BlockPos p = surface(x, Mc.around(x.player(), angle + i * 5, 46));
				if (p != null && x.illusion(p.up(1), Blocks.SHROOMLIGHT.getDefaultState(), 14)) placed++;
			}
			return placed > 0;
		});
		add("leaves_gone", Category.ENVIRONMENT, 1, 1.8, 1500, Creature.SKYBOUND, x -> {
			List<BlockPos> leaves = Mc.find(x.player(), 13, 10, s -> s.isIn(BlockTags.LEAVES));
			if (leaves.size() < 25) return false;
			leaves.stream().limit(380).forEach(p -> x.illusion(p, Blocks.AIR.getDefaultState(), 28));
			x.sound("skybound", x.behind(18).add(0, 8, 0), 0.6);
			return true;
		});
		add("crops_wither", Category.ENVIRONMENT, 1, 1.8, 1200, Creature.HOLLOW_SWARM, x -> {
			List<BlockPos> crops = Mc.find(x.player(), 14, 4, s -> s.getBlock() instanceof CropBlock);
			if (crops.size() < 6) return false;
			for (BlockPos p : crops) if (x.random().nextInt(5) != 0) x.illusion(p, x.random().nextInt(9) == 0 ? Blocks.COBWEB.getDefaultState() : Blocks.DEAD_BUSH.getDefaultState(), 40);
			x.sound("swarm", x.behind(7), 0.8);
			return true;
		});
		add("red_trail", Category.ENVIRONMENT, 1, 2, 1500, null, x -> {
			double angle = (x.random().nextDouble() - 0.5) * 80;
			int placed = 0;
			for (int i = 3; i < 17; i++) {
				if (x.random().nextInt(6) == 0) continue;
				Vec3d at = Mc.around(x.player(), angle + Math.sin(i * 0.8) * 5, i);
				BlockPos p = Mc.standNear(x.world(), at, 1).map(BlockPos::ofFloored).orElse(null);
				if (p != null && Math.abs(p.getY() - x.player().getY()) < 5 && x.world().getBlockState(p).isAir() && x.illusion(p, com.doctornowhere.block.ModBlocks.blood(i > 14 ? 1 : 2 + x.random().nextInt(2)), 60)) placed++;
			}
			return placed > 4;
		});
		add("handprints", Category.ENVIRONMENT, 1, 1.8, 1500, null, x -> Gore.walls(x, x.player().getBlockPos(), 7, 6, 0, 70) > 1);
		add("wall_writing", Category.ENVIRONMENT, 2, 1.6, 1800, null, x -> {
			if (Gore.walls(x, x.player().getBlockPos(), 7, 2, 4, 70) == 0) return false;
			x.sound("gore", x.behind(4), 0.6);
			return true;
		});
		add("remains", Category.ENVIRONMENT, 2, 1.8, 1800, null, x -> {
			if (!Gore.scene(x, BlockPos.ofFloored(Mc.around(x.player(), (x.random().nextDouble() - 0.5) * 90, 9 + x.random().nextInt(5))), 90)) return false;
			x.sound("gore", x.behind(8), 0.7);
			return true;
		});
		add("room_bleeds", Category.ENVIRONMENT, 3, 1.5, 2400, null, x -> {
			if (Mc.isOutside(x.player())) return false;
			BlockPos c = x.player().getBlockPos();
			for (int wave = 0; wave < 6; wave++) {
				x.later(1 + wave * 16, () -> {
					Gore.walls(x, c, 6, 7, 0, 45);
					x.sound("gore", x.behind(5), 0.5);
				});
			}
			x.later(110, () -> Gore.scene(x, c, 40));
			x.effect("blood", 200);
			return true;
		});
		add("slaughter", Category.ENVIRONMENT, 2, 1.6, 2400, Creature.THE_MAW, x -> {
			// Only where there is something to have been killed.
			if (!Mc.isOutside(x.player())) return false;
			List<AnimalEntity> herd = x.world().getEntitiesByClass(AnimalEntity.class, x.player().getBoundingBox().expand(28), AnimalEntity::isAlive);
			if (herd.size() < 3) return false;
			int made = 0;
			for (AnimalEntity a : herd) {
				if (made >= 3) break;
				if (a.squaredDistanceTo(x.player()) > 25 && Gore.scene(x, a.getBlockPos(), 90)) made++;
			}
			if (made == 0) return false;
			Gore.hang(x, herd.get(0).getBlockPos(), 8, 6, 90);
			x.sound("gore", Mc.pos(herd.get(0)), 1);
			x.later(50, () -> x.sound("maw", x.behind(26), 0.7));
			return true;
		});
		add("cobwebs", Category.ENVIRONMENT, 1, 1.8, 1500, Creature.HOLLOW_SWARM, x -> {
			if (Mc.isOutside(x.player())) return false;
			int placed = 0;
			for (BlockPos p : airNear(x, 9)) {
				if (placed < 14 && corner(x, p) && x.illusion(p, Blocks.COBWEB.getDefaultState(), 45)) placed++;
			}
			return placed > 2;
		});
		add("room_changed", Category.ENVIRONMENT, 1, 2, 1800, Creature.THE_REMNANT, x -> {
			HorrorSave.Room r = knownRoom(x, 0, 32);
			if (r == null) return false;
			BlockPos c = new BlockPos(r.x(), r.y(), r.z());
			Block[] odd = {Blocks.CANDLE, Blocks.FLOWER_POT, Blocks.WITHER_ROSE, Blocks.SKELETON_SKULL, Blocks.WHITE_CARPET, Blocks.RED_CARPET};
			int placed = 0;
			for (BlockPos p : BlockPos.iterateOutwards(c, 5, 2, 5)) {
				if (placed >= 7) break;
				if (x.random().nextInt(4) == 0 && x.world().getBlockState(p).isAir() && Mc.canStand(x.world(), p, 1)
						&& x.illusion(p.toImmutable(), odd[x.random().nextInt(odd.length)].getDefaultState(), 90)) placed++;
			}
			return placed > 1;
		});
		add("carved_faces", Category.ENVIRONMENT, 2, 1.6, 1800, null, x -> {
			if (!Mc.isOutside(x.player())) return false;
			int placed = 0;
			for (int i = 0; i < 5; i++) {
				BlockPos p = surface(x, Mc.around(x.player(), i * 72, 15 + x.random().nextInt(5)));
				if (p == null) continue;
				BlockPos me = x.player().getBlockPos();
				int dx = me.getX() - p.getX(), dz = me.getZ() - p.getZ();
				var facing = Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? net.minecraft.util.math.Direction.EAST : net.minecraft.util.math.Direction.WEST) : (dz > 0 ? net.minecraft.util.math.Direction.SOUTH : net.minecraft.util.math.Direction.NORTH);
				if (x.illusion(p, Blocks.CARVED_PUMPKIN.getDefaultState().with(net.minecraft.block.CarvedPumpkinBlock.FACING, facing), 25)) placed++;
			}
			return placed > 2;
		});
	}

	// ---- something is there -------------------------------------------------------------------------------------

	private static void creatures() {
		add("sight_witness", Category.ENTITY, 1, 2.2, 900, Creature.PALE_WITNESS, x -> x.spawn(Creature.PALE_WITNESS, 28, 52, 0, 65, Mode.WATCH, 60, false) != null);
		add("sight_swarm", Category.ENTITY, 1, 2, 900, Creature.HOLLOW_SWARM, x -> x.spawn(Creature.HOLLOW_SWARM, 16, 32, 0, 80, Mode.WATCH, 45, false) != null);
		add("sight_remnant", Category.ENTITY, 1, 2, 900, Creature.THE_REMNANT, x -> x.spawn(Creature.THE_REMNANT, 12, 26, 0, 70, Mode.WATCH, 60, false) != null);
		add("sight_skybound", Category.ENTITY, 1, 2, 900, Creature.SKYBOUND, x -> Mc.isOutside(x.player()) && x.spawn(Creature.SKYBOUND, 50, 78, 0, 60, Mode.WATCH, 70, false) != null);
		add("sight_daystar", Category.ENTITY, 1, 2, 900, Creature.DAYSTAR, x -> x.world().isDay() && Mc.isOutside(x.player()) && x.spawn(Creature.DAYSTAR, 32, 56, 0, 60, Mode.WATCH, 60, false) != null);
		add("glimpse_behind", Category.ENTITY, 2, 1.4, 1800, Creature.PALE_WITNESS, x -> {
			WatcherEntity w = x.spawn(Creature.PALE_WITNESS, 6, 9, 180, 25, Mode.GLIMPSE, 8, false);
			if (w == null) return false;
			x.sound("breath", w.getEyePos(), 0.9);
			return true;
		});
		add("stalk_witness", Category.ENTITY, 2, 1.8, 1500, Creature.PALE_WITNESS, x -> x.spawn(Creature.PALE_WITNESS, 26, 40, 180, 60, Mode.STALK, 110, false) != null);
		add("follow_skybound", Category.ENTITY, 2, 1.8, 1500, Creature.SKYBOUND, x -> Mc.isOutside(x.player()) && x.spawn(Creature.SKYBOUND, 44, 64, 180, 55, Mode.STALK, 150, false) != null);
		add("remnant_in_room", Category.ENTITY, 2, 2.2, 1500, Creature.THE_REMNANT, x -> {
			HorrorSave.Room r = knownRoom(x, 7, 40);
			if (r == null || !x.director().mayAppear(x.player(), Creature.THE_REMNANT)) return false;
			return Mc.standNear(x.world(), new Vec3d(r.x() + 0.5, r.y(), r.z() + 0.5), Creature.THE_REMNANT.height)
					.map(at -> x.director().spawn(x.player(), Creature.THE_REMNANT, at, Mode.WATCH, 20 * 150, false)).isPresent();
		});
		add("hunt_swarm", Category.ENTITY, 3, 1.3, 2400, Creature.HOLLOW_SWARM, x -> x.spawn(Creature.HOLLOW_SWARM, 18, 26, 180, 90, Mode.HUNT, 25, true) != null);
		add("hunt_witness", Category.ENTITY, 4, 0.9, 3000, Creature.PALE_WITNESS, x -> {
			if (x.spawn(Creature.PALE_WITNESS, 20, 30, 0, 60, Mode.HUNT, 22, true) == null) return false;
			x.sound("drone", x.player().getEyePos(), 0.8);
			return true;
		});
		add("sight_maw", Category.ENTITY, 1, 1.8, 900, Creature.THE_MAW, x -> x.spawn(Creature.THE_MAW, 20, 34, 0, 60, Mode.GLIMPSE, 25, false) != null);
		add("hunt_maw", Category.ENTITY, 2, 1.8, 1800, Creature.THE_MAW, x -> x.spawn(Creature.THE_MAW, 16, 24, 180, 80, Mode.WATCH, 45, true) != null);
		add("maw_ambush", Category.ENTITY, 4, 1.1, 3000, Creature.THE_MAW, x -> {
			int n = 0;
			for (int i = 0; i < 2; i++) if (x.spawn(Creature.THE_MAW, 18, 26, 90 + i * 180, 30, Mode.HUNT, 30, true) != null) n++;
			return n > 0;
		});
		add("sight_choir", Category.ENTITY, 2, 1.5, 1200, Creature.THE_CHOIR, x -> x.spawn(Creature.THE_CHOIR, 30, 46, 0, 60, Mode.GLIMPSE, 25, false) != null);
		add("hunt_choir", Category.ENTITY, 3, 1.5, 2400, Creature.THE_CHOIR, x -> x.spawn(Creature.THE_CHOIR, 22, 32, 0, 100, Mode.WATCH, 75, true) != null);
		add("hunt_tenant", Category.ENTITY, 2, 1.8, 1800, Creature.THE_TENANT, x -> x.spawn(Creature.THE_TENANT, 14, 24, 180, 70, Mode.WATCH, 80, false) != null);
		add("sight_stitcher", Category.ENTITY, 1, 1.8, 900, Creature.THE_STITCHER, x -> x.spawn(Creature.THE_STITCHER, 24, 40, 0, 60, Mode.GLIMPSE, 25, false) != null);
		add("hunt_stitcher", Category.ENTITY, 2, 1.8, 1800, Creature.THE_STITCHER, x -> x.spawn(Creature.THE_STITCHER, 14, 22, 180, 100, Mode.WATCH, 50, true) != null);
		add("sight_mourner", Category.ENTITY, 1, 1.8, 900, Creature.THE_MOURNER, x -> x.spawn(Creature.THE_MOURNER, 18, 32, 0, 60, Mode.WATCH, 60, false) != null);
		add("sight_usher", Category.ENTITY, 1, 1.6, 900, Creature.THE_USHER, x -> x.spawn(Creature.THE_USHER, 16, 30, 0, 60, Mode.WATCH, 45, true) != null);
		add("hunt_usher", Category.ENTITY, 2, 1.4, 2000, Creature.THE_USHER, x -> x.spawn(Creature.THE_USHER, 8, 14, 180, 60, Mode.WATCH, 50, true) != null);
		add("sight_kennel", Category.ENTITY, 1, 1.6, 900, Creature.THE_KENNEL, x -> x.spawn(Creature.THE_KENNEL, 28, 42, 0, 60, Mode.GLIMPSE, 25, false) != null);
		add("hunt_kennel", Category.ENTITY, 2, 1.7, 1800, Creature.THE_KENNEL, x -> x.spawn(Creature.THE_KENNEL, 22, 32, 0, 180, Mode.HUNT, 40, true) != null);
		add("sight_understudy", Category.ENTITY, 1, 1.8, 900, Creature.THE_UNDERSTUDY, x -> x.spawn(Creature.THE_UNDERSTUDY, 22, 34, 0, 50, Mode.WATCH, 60, false) != null);
		add("hunt_understudy", Category.ENTITY, 2, 1.5, 1800, Creature.THE_UNDERSTUDY, x -> x.spawn(Creature.THE_UNDERSTUDY, 14, 22, 180, 70, Mode.HUNT, 35, true) != null);
		add("sight_widow", Category.ENTITY, 2, 0.9, 1800, Creature.THE_WIDOW_MACHINE, x -> x.spawn(Creature.THE_WIDOW_MACHINE, 34, 50, 0, 60, Mode.GLIMPSE, 30, true) != null);
		add("hunt_widow", Category.ENTITY, 3, 0.9, 3000, Creature.THE_WIDOW_MACHINE, x -> x.spawn(Creature.THE_WIDOW_MACHINE, 26, 36, 0, 120, Mode.HUNT, 60, true) != null);
		add("sight_quiet", Category.ENTITY, 1, 1.4, 1200, Creature.THE_QUIET, x -> x.spawn(Creature.THE_QUIET, 20, 32, 180, 60, Mode.WATCH, 40, true) != null);
		add("hunt_quiet", Category.ENTITY, 2, 1.4, 2000, Creature.THE_QUIET, x -> x.spawn(Creature.THE_QUIET, 18, 26, 180, 60, Mode.HUNT, 40, true) != null);
		add("hunt_mourner", Category.ENTITY, 3, 1.4, 2400, Creature.THE_MOURNER, x -> x.spawn(Creature.THE_MOURNER, 18, 26, 0, 120, Mode.HUNT, 24, true) != null);
		add("surrounded", Category.ENTITY, 4, 1, 3600, Creature.PALE_WITNESS, x -> {
			int n = 0;
			for (int i = 0; i < 5; i++) if (x.spawn(Creature.PALE_WITNESS, 17, 24, i * 72, 10, Mode.WATCH, 14, false) != null) n++;
			if (n > 0) x.sound("drone", x.player().getEyePos(), 0.9);
			return n > 0;
		});
		// Straight at you, flat out, and gone at the last step. It never touches you.
		add("it_rushes", Category.ENTITY, 3, 1.4, 2400, Creature.THE_MAW, x -> x.spawn(Creature.THE_MAW, 18, 28, 0, 40, Mode.RUSH, 9, false) != null);
		add("tenant_rushes", Category.ENTITY, 3, 1.2, 2400, Creature.THE_TENANT, x -> x.spawn(Creature.THE_TENANT, 16, 26, 0, 40, Mode.RUSH, 9, false) != null);
		add("shared_sighting", Category.ENTITY, 2, 1.2, 1800, Creature.SKYBOUND, x -> Mc.isOutside(x.player()) && x.spawn(Creature.SKYBOUND, 50, 74, 0, 70, Mode.WATCH, 60, true) != null);
	}

	// ---- chat ---------------------------------------------------------------------------------------------------

	private static void chat() {
		add("strange_message", Category.CHAT, 1, 2.2, 900, null, x -> {
			x.say(switch (x.stage()) {
				case 0, 1 -> x.pick("was that you?", "it is quieter than it should be.", "you left something open.", "count the trees again.");
				case 2 -> x.pick("it was closer when you were not looking.", "someone has been standing in your doorway.", "you have walked past it twice now.", "do not answer the knocking.");
				case 3 -> x.pick("it knows which room you sleep in.", "it has started using your footsteps.", "you built this place around it.", "it likes the windows.");
				default -> x.pick("there was never anyone else here.", "it is not outside anymore.", "you can stop pretending you have not seen it.", "it remembers every world you closed.");
			});
			return true;
		});
		add("observed_message", Category.CHAT, 1, 2.6, 900, null, x -> {
			ServerPlayerEntity p = x.player();
			String biome = x.world().getBiome(p.getBlockPos()).getIdAsString().replaceFirst("^.*:", "").replace('_', ' ');
			List<String> lines = new ArrayList<>();
			lines.add("the " + biome + " was empty before you came.");
			if (!p.getMainHandStack().isEmpty()) lines.add("put the " + p.getMainHandStack().getItem().getName().getString().toLowerCase(java.util.Locale.ROOT) + " down.");
			int deep = x.world().getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, p.getBlockX(), p.getBlockZ()) - p.getBlockY();
			if (deep > 15) lines.add("you are " + deep + " blocks under the grass. it is not.");
			if (p.getHealth() < p.getMaxHealth() * 0.5F) lines.add("you are bleeding. it can tell.");
			if (x.world().isNight()) lines.add("you should be asleep. it was counting on it.");
			if (x.data().rooms.size() > 2) lines.add("you have " + x.data().rooms.size() + " places you feel safe. it has been in all of them.");
			x.say(lines.get(x.random().nextInt(lines.size())));
			return true;
		});
		add("system_message", Category.CHAT, 1, 1.5, 1500, null, x -> {
			int online = x.world().getServer().getCurrentPlayerCount();
			x.system(x.pick(
					"There are " + (online + 1) + " of a max of " + x.world().getServer().getMaxPlayerCount() + " players online",
					"Saved the game (1 change was not made by a player)",
					"Unable to unload chunk: something is still standing in it",
					"Respawn point set"));
			return true;
		});
		for (Creature c : Creature.values()) {
			// A voice with nobody attached to it.
			add("voice_" + SHORT.get(c), Category.CHAT, 2, 1, 1500, c, x -> {
				x.recite(x.behind(9), 1, List.of(c.id + ".idle" + (1 + x.random().nextInt(4))));
				return true;
			});
		}
		add("someone_else_saw", Category.CHAT, 2, 2, 1200, null, x -> {
			String me = x.player().getUuidAsString();
			for (HorrorSave.Sighting s : x.director().data().sightings) {
				if (s.playerId().equals(me)) continue;
				x.say(switch (s.creature()) {
					case "pale_witness" -> s.playerName() + " saw someone in the window. did they tell you?";
					case "hollow_swarm" -> s.playerName() + " heard it in the walls. ask them.";
					case "the_remnant" -> s.playerName() + " was not alone in that room.";
					case "skybound" -> s.playerName() + " counted one tree too many.";
					case "the_maw" -> s.playerName() + " outran it. so it came here.";
					case "the_choir" -> s.playerName() + " was asked to join. they said your name instead.";
					case "the_stitcher" -> s.playerName() + " got away, but not all of the thread came out.";
					case "the_mourner" -> s.playerName() + " made it stop crying. they should not have.";
					case "the_tenant" -> s.playerName() + " has something living in their walls. it is not theirs.";
					default -> s.playerName() + " looked straight at it. do not stand near them at noon.";
				});
				return true;
			}
			return false;
		});
		add("remembers_you", Category.CHAT, 2, 1.8, 1500, null, x -> {
			if (x.data().lastCreature == null || x.data().encounters < 2) return false;
			x.say(x.pick("that was " + x.data().encounters + " times now. you only noticed some of them.", "it has not left. you just stopped seeing it.", "the last one is still facing you."));
			return true;
		});
	}

	// ---- big ones -----------------------------------------------------------------------------------------------

	private static void major() {
		add("broadcast", Category.MAJOR, 3, 1.4, 3600, null, x -> {
			for (ServerPlayerEntity p : x.world().getServer().getPlayerManager().getPlayerList()) {
				HorrorSave.PlayerData d = x.director().data(p);
				if (d.safe) continue;
				HorrorContext c = new HorrorContext(x.director(), p, d);
				c.sound("broadcast", p.getEyePos(), 0.8);
				int end = c.recite(null, 70, List.of("broadcast.line1", "broadcast.line3", "broadcast.line" + (4 + c.random().nextInt(3)), "broadcast.line9"));
				c.effect("static", Math.min(400, end));
			}
			return true;
		});
		add("selected", Category.MAJOR, 2, 1.5, 4200, null, x -> {
			List<String> lines = new ArrayList<>(List.of("broadcast.line2", "broadcast.line7"));
			if (com.doctornowhere.config.DnConfig.get().voice.sayPlayerNames) {
				x.data().name.toLowerCase(java.util.Locale.ROOT).chars().filter(ch -> ch >= 'a' && ch <= 'z' || ch >= '0' && ch <= '9').limit(16).forEach(ch -> lines.add("spell." + (char) ch));
			}
			lines.add("broadcast.line8");
			x.effect("silence", 1);
			x.sound("radio", x.player().getEyePos(), 0.5);
			int end = x.recite(null, 60, lines);
			x.effect("static", Math.min(400, end));
			return true;
		});
		add("wrong_storm", Category.MAJOR, 3, 1.2, 4800, null, x -> {
			if (x.world().isRaining()) return false;
			x.world().setWeather(0, 20 * 100, true, true);
			x.sound("drone", x.player().getEyePos(), 0.9);
			return true;
		});
		add("villagers_stare", Category.MAJOR, 2, 2, 1800, null, x -> stare(x, VillagerEntity.class, 3, () -> x.sound("minecraft:block.bell.use", x.behind(20), 1)));
		add("animals_stare", Category.MAJOR, 1, 1.6, 1500, null, x -> stare(x, AnimalEntity.class, 3, () -> x.effect("silence", 120)));
		add("sun_too_close", Category.MAJOR, 3, 1.2, 3000, Creature.DAYSTAR, x -> {
			if (!x.world().isDay() || !Mc.isOutside(x.player())) return false;
			int n = 0;
			for (int i = 0; i < 4; i++) if (x.spawn(Creature.DAYSTAR, 30, 46, i * 90, 20, Mode.WATCH, 16, false) != null) n++;
			if (n == 0) return false;
			x.effect("burn", 120);
			x.sound("daystar", x.player().getEyePos(), 1);
			return true;
		});
	}

	// ---- on the player's own desktop. Each client decides for itself whether to show any of it. ----------------------

	private static ServerPlayerEntity friend(HorrorContext x, double min, double max) {
		for (ServerPlayerEntity o : x.world().getPlayers()) {
			double d = o.distanceTo(x.player());
			if (o != x.player() && o.isAlive() && !o.isSpectator() && d >= min && d <= max && !x.director().data(o).safe) return o;
		}
		return null;
	}

	private static void group() {
		// Standing right behind a friend. Everyone can see it but them, and it is gone the moment they turn round.
		add("behind_friend", Category.ENTITY, 2, 2.4, 1500, Creature.PALE_WITNESS, x -> {
			ServerPlayerEntity f = friend(x, 5, 30);
			if (f == null || !Mc.isLookingAt(x.player(), f, 0.6)) return false;
			Creature c = x.random().nextBoolean() ? Creature.PALE_WITNESS : Creature.THE_TENANT;
			if (!x.director().mayAppear(x.player(), c)) return false;
			var at = Mc.standNear(x.world(), Mc.around(f, 180, 2.2), c.height);
			if (at.isEmpty()) return false;
			WatcherEntity w = x.director().spawn(x.player(), c, at.get(), Mode.WATCH, 20 * 25, true);
			if (w == null) return false;
			w.hideFrom(f.getUuid());
			return true;
		});
		add("headcount", Category.CHAT, 1, 2, 1800, null, x -> {
			int n = x.audience().size();
			if (n < 2) return false;
			x.say(x.pick("there are " + n + " of you here. it counted " + (n + 1) + ".", "one of you came back wrong.", "it has been walking with you. it is " + (n + 1) + " now.", "stay together. it only needs one of you alone."));
			return true;
		});
		// Only for whoever has wandered away from everybody else.
		add("left_behind", Category.CHAT, 1, 2.6, 900, null, x -> {
			if (!alone(x.player())) return false;
			x.player().sendMessage(net.minecraft.text.Text.literal(x.pick("you left them behind.", "they cannot hear you from here.", "nobody is coming. they did not see you go.", "it waited until you were alone.")).formatted(net.minecraft.util.Formatting.GRAY, net.minecraft.util.Formatting.ITALIC));
			x.sound("breath", x.behind(2.5), 0.9);
			return true;
		});
		// Every player online hears it at once, wherever they are, each from right behind them.
		add("everyone_hears", Category.MAJOR, 2, 1.4, 2400, null, x -> {
			var all = x.world().getServer().getPlayerManager().getPlayerList();
			if (all.size() < 2) return false;
			for (ServerPlayerEntity o : all) {
				if (x.director().data(o).safe || com.doctornowhere.dream.DreamWorld.isIn(o)) continue;
				HorrorContext c = new HorrorContext(x.director(), o, x.director().data(o));
				for (int i = 0; i < 6; i++) {
					double d = 8 - i * 1.1;
					c.later(1 + i * 9, () -> com.doctornowhere.network.Net.sound(o, "step", c.behind(d).add(0, -1.3, 0), 0.9F, 1F));
				}
				c.later(60, () -> com.doctornowhere.network.Net.sound(o, "breath", o.getEyePos().add(o.getRotationVec(1F).multiply(-1)), 1F, 1F));
			}
			return true;
		});
	}

	/** Others are playing in this world, but none of them are anywhere near. */
	public static boolean alone(ServerPlayerEntity p) {
		boolean others = false;
		for (ServerPlayerEntity o : Mc.world(p).getPlayers()) {
			if (o == p || o.isSpectator()) continue;
			others = true;
			if (o.squaredDistanceTo(p) < 50 * 50) return false;
		}
		return others;
	}

	private static void outside() {
		// Not outside the game: outside this world. It closes again if nobody walks in.
		add("rift_opens", Category.MAJOR, 1, 1.5, 1500, null, x -> x.director().rifts().open(x));
		add("outside_window", Category.MAJOR, 0, 3.2, 300, null, x -> {
			x.effect(x.random().nextBoolean() ? "desk_title" : "desk_shiver", 120);
			return true;
		});
		add("outside_figure", Category.MAJOR, 1, 3.4, 420, null, x -> {
			x.effect("desk_figure", 70);
			return true;
		});
		add("outside_notes", Category.MAJOR, 1, 2.8, 480, null, x -> {
			x.effect("desk_notes", 90);
			return true;
		});
		add("outside_face", Category.MAJOR, 2, 2.2, 600, null, x -> {
			x.effect("silence", 1);
			x.later(50, () -> {
				x.effect("desk_face", 16);
				x.sound("scare", x.player().getEyePos(), 0.8);
			});
			return true;
		});
	}

	// ---- the war going on somewhere else ---------------------------------------------------------------------------

	private static void war() {
		add("distant_war", Category.AUDIO, 1, 1.6, 1500, null, x -> {
			Vec3d far = Mc.around(x.player(), x.random().nextDouble() * 360, 60 + x.random().nextInt(30));
			com.doctornowhere.world.Factions.gunfire(x.world(), far, 5 + x.random().nextInt(5), 10);
			x.later(90, () -> x.sound("forsaken_horn", far, 3));
			return true;
		});
		add("survivor_radio", Category.AUDIO, 1, 1.4, 1800, null, x -> {
			x.effect("static", 60);
			x.sound("radio", x.player().getEyePos(), 0.5);
			x.recite(null, 20, List.of("survivor.radio" + (1 + x.random().nextInt(6))));
			return true;
		});
		add("forsaken_chant", Category.AUDIO, 2, 1.2, 2400, null, x -> {
			x.recite(x.behind(26), 10, List.of("forsaken.line" + (1 + x.random().nextInt(6))));
			return true;
		});
		add("weeping", Category.AUDIO, 1, 1.8, 1200, null, x -> {
			x.sound("mourner", x.behind(14), 0.9);
			return true;
		});
		add("collection_notice", Category.AUDIO, 1, 1.4, 2100, null, x -> {
			Vec3d far = Mc.around(x.player(), x.random().nextDouble() * 360, 40);
			x.sound("collector_siren", far, 2.5);
			x.recite(far, 60, List.of("collector.notice" + (1 + x.random().nextInt(4))));
			return true;
		});
		add("curfew_broadcast", Category.AUDIO, 1, 1.1, 2400, null, x -> {
			x.effect("static", 40);
			x.recite(null, 40, List.of("broadcast.line" + (10 + x.random().nextInt(4))));
			return true;
		});
	}

	// ---- helpers ------------------------------------------------------------------------------------------------

	private static boolean lightsOut(HorrorContext x, int radius, int limit, int seconds) {
		List<BlockPos> lights = Mc.find(x.player(), radius, 6, LIGHTS);
		if (lights.isEmpty()) return false;
		if (limit == 1) Collections.shuffle(lights, new java.util.Random(x.random().nextLong()));
		int n = Math.min(limit, lights.size());
		for (int i = 0; i < n; i++) {
			BlockPos p = lights.get(i);
			x.later(1 + (limit == 1 ? 0 : i * 3), () -> {
				if (x.illusion(p, Blocks.AIR.getDefaultState(), seconds)) x.sound("minecraft:block.fire.extinguish", Vec3d.ofCenter(p), 0.35);
			});
		}
		return true;
	}

	private static List<BlockPos> closedDoors(HorrorContext x, int radius) {
		return Mc.find(x.player(), radius, 4, s -> s.getBlock() instanceof DoorBlock && !s.get(DoorBlock.OPEN) && s.get(DoorBlock.HALF) == DoubleBlockHalf.LOWER);
	}

	private static void openDoor(HorrorContext x, BlockPos lower, int seconds) {
		for (BlockPos p : List.of(lower, lower.up())) {
			BlockState s = x.world().getBlockState(p);
			if (s.getBlock() instanceof DoorBlock) x.illusion(p, s.with(DoorBlock.OPEN, true), seconds);
		}
		x.sound("creak", Vec3d.ofCenter(lower), 0.9);
	}

	/** First air block above the ground, or null if that is not loaded, is water, or is far above or below the player. */
	private static BlockPos surface(HorrorContext x, Vec3d at) {
		int bx = (int) Math.floor(at.x), bz = (int) Math.floor(at.z);
		if (!x.world().isChunkLoaded(bx >> 4, bz >> 4)) return null;
		BlockPos p = new BlockPos(bx, x.world().getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, bx, bz), bz);
		boolean fits = x.world().getBlockState(p).isAir() && x.world().getBlockState(p.down()).getFluidState().isEmpty();
		return fits && Math.abs(p.getY() - x.player().getY()) < 24 ? p : null;
	}

	private static List<BlockPos> airNear(HorrorContext x, int radius) {
		List<BlockPos> air = Mc.find(x.player(), radius, 4, BlockState::isAir);
		Collections.shuffle(air, new java.util.Random(x.random().nextLong()));
		return air;
	}

	private static boolean corner(HorrorContext x, BlockPos p) {
		if (p.getSquaredDistance(x.player().getX(), x.player().getY(), x.player().getZ()) < 6 || !solid(x, p.up())) return false;
		return (solid(x, p.north()) || solid(x, p.south())) && (solid(x, p.east()) || solid(x, p.west()));
	}

	private static boolean solid(HorrorContext x, BlockPos p) {
		return x.world().getBlockState(p).isSolidBlock(x.world(), p);
	}

	private static HorrorSave.Room knownRoom(HorrorContext x, double min, double max) {
		String dim = x.world().getRegistryKey().getValue().toString();
		List<HorrorSave.Room> fit = new ArrayList<>();
		for (HorrorSave.Room r : x.data().rooms) {
			double d = Math.sqrt(x.player().getBlockPos().getSquaredDistance(r.x(), r.y(), r.z()));
			if (r.dimension().equals(dim) && d >= min && d <= max) fit.add(r);
		}
		return fit.isEmpty() ? null : fit.get(x.random().nextInt(fit.size()));
	}

	private static <T extends MobEntity> boolean stare(HorrorContext x, Class<T> type, int least, Runnable start) {
		List<T> mobs = x.world().getEntitiesByClass(type, x.player().getBoundingBox().expand(24), MobEntity::isAlive);
		if (mobs.size() < least) return false;
		start.run();
		for (int t = 1; t < 200; t += 2) {
			x.later(t, () -> {
				for (T m : mobs) {
					if (!m.isAlive()) continue;
					m.getNavigation().stop();
					m.getLookControl().lookAt(x.player(), 60, 60);
					m.setBodyYaw(Mc.yawTo(Mc.pos(m), Mc.pos(x.player())));
				}
			});
		}
		return true;
	}
}
