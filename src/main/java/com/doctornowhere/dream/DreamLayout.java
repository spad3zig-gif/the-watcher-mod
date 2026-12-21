package com.doctornowhere.dream;

import com.doctornowhere.block.ModBlocks;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

/**
 * Decides every block of the dream from its coordinates alone. The whole place repeats every {@link #PERIOD} blocks in both
 * directions, so walking far enough in a straight line brings you back into rooms you have already been in.
 */
public final class DreamLayout {
	public enum Zone { HALLS, POOLS, LAWN, PLAYROOM, FLESH }

	public static final int CELL = 48;
	public static final int CELLS = 4;
	public static final int PERIOD = CELL * CELLS;
	public static final int FLOOR = 64;
	public static final int LOWEST = 58;
	public static final int HIGHEST = 82;
	private static final BlockState AIR = Blocks.AIR.getDefaultState();
	private static final Zone[][] MAP = {
			{Zone.HALLS, Zone.HALLS, Zone.POOLS, Zone.PLAYROOM},
			{Zone.HALLS, Zone.LAWN, Zone.LAWN, Zone.HALLS},
			{Zone.FLESH, Zone.HALLS, Zone.POOLS, Zone.HALLS},
			{Zone.PLAYROOM, Zone.HALLS, Zone.FLESH, Zone.HALLS}};
	/** Doorways out, as x and z inside one repeat. One is easy to find by luck; the other is somewhere you will not want to go. */
	public static final int[][] EXITS = {{24, 2 * CELL + 24}, {3 * CELL + 25, CELL + 25}};

	private DreamLayout() {}

	private static int wrap(int v) {
		return Math.floorMod(v, PERIOD);
	}

	public static Zone zone(int x, int z, boolean gore) {
		Zone k = MAP[wrap(z) / CELL][wrap(x) / CELL];
		return k == Zone.FLESH && !gore ? Zone.HALLS : k;
	}

	/** Repeatable randomness from 0 to 1. */
	private static double roll(int x, int z, int salt) {
		long h = wrap(x) * 341873128712L + wrap(z) * 132897987541L + salt * 9871237L + 0x5DEECE66DL;
		h = (h ^ (h >>> 29)) * 0xBF58476D1CE4E5B9L;
		h = (h ^ (h >>> 32)) * 0x94D049BB133111EBL;
		return ((h ^ (h >>> 31)) >>> 11) * 0x1.0p-53;
	}

	private static int ceiling(Zone k) {
		return switch (k) {
			case HALLS, FLESH -> FLOOR + 5;
			case PLAYROOM -> FLOOR + 6;
			case POOLS -> FLOOR + 8;
			case LAWN -> FLOOR + 14;
		};
	}

	private static BlockState wall(Zone k, int x, int y, int z) {
		return switch (k) {
			case HALLS -> ModBlocks.WALLPAPER.getDefaultState();
			case POOLS -> ModBlocks.TILE.getDefaultState();
			case LAWN -> ModBlocks.SKY.getDefaultState();
			case PLAYROOM -> (y - FLOOR <= 2 ? Blocks.PINK_CONCRETE : Blocks.LIGHT_BLUE_CONCRETE).getDefaultState();
			case FLESH -> (roll(x + y * 7, z + y * 13, 40) < 0.045 ? ModBlocks.FLESH_EYE : ModBlocks.FLESH).getDefaultState();
		};
	}

	/** Is this column wall between floor and ceiling? */
	private static boolean solid(Zone k, int x, int z) {
		int cx = wrap(x) % CELL, cz = wrap(z) % CELL;
		if (cx == 0 || cz == 0) { // the edge of a zone: a wall with a few gaps
			if (cx == 0 && cz == 0) return true;
			int along = cx == 0 ? cz : cx;
			return !((along % 12 == 5 || along % 12 == 6 || along % 12 == 7) && (along / 12 == 1 || roll(wrap(x) / CELL * 31 + along / 12, wrap(z) / CELL * 17 + (cx == 0 ? 5 : 9), 1) < 0.55));
		}
		if (nearExit(x, z, 6)) return false;
		switch (k) {
			case HALLS, FLESH -> {
				int gx = Math.floorDiv(cx, 6), gz = Math.floorDiv(cz, 6), lx = cx % 6, lz = cz % 6;
				if (lx == 0 && lz == 0) return true;
				double keep = k == Zone.FLESH ? 0.52 : 0.42;
				int ox = wrap(x) / CELL * 8 + gx, oz = wrap(z) / CELL * 8 + gz;
				if (lx == 0) return roll(ox, oz, 2) < keep;
				if (lz == 0) return roll(ox, oz, 3) < keep;
				return false;
			}
			case POOLS -> {
				return (cx % 12 == 0 || cx % 12 == 1) && (cz % 12 == 0 || cz % 12 == 1);
			}
			case PLAYROOM -> {
				if (cx % 16 == 0 && cz % 16 > 5) return true;
				return cx % 8 < 2 && cz % 8 < 2 && roll(cx / 8 + wrap(x) / CELL * 6, cz / 8 + wrap(z) / CELL * 6, 5) < 0.35;
			}
			default -> {
				return false;
			}
		}
	}

	private static boolean nearExit(int x, int z, int r) {
		for (int[] e : EXITS) if (Math.abs(wrap(x) - e[0]) <= r && Math.abs(wrap(z) - e[1]) <= r) return true;
		return false;
	}

	/** Water, or the tiled basin holding it. */
	private static boolean pool(int x, int z) {
		int cx = wrap(x) % CELL % 12, cz = wrap(z) % CELL % 12;
		return cx >= 3 && cx <= 10 && cz >= 3 && cz <= 10 && roll(wrap(x) / 12, wrap(z) / 12, 6) < 0.72 && !nearExit(x, z, 6);
	}

	public static BlockState at(int x, int y, int z, boolean gore) {
		if (y < LOWEST || y > HIGHEST) return AIR;
		Zone k = zone(x, z, gore);
		int top = ceiling(k);
		if (y == LOWEST || y == HIGHEST) return ModBlocks.CEILING.getDefaultState();
		boolean solid = solid(k, x, z);
		if (y >= top) return ceilingBlock(k, x, y - top, z);
		if (y <= FLOOR) return floor(k, x, y, z, solid);
		if (solid) return wall(k, x, y, z);

		// a doorway of light in a plain frame
		for (int[] e : EXITS) {
			int dx = wrap(x) - e[0], dz = wrap(z) - e[1];
			if (dz == 0 && Math.abs(dx) <= 1 && y <= FLOOR + 3) {
				return dx == 0 && y <= FLOOR + 2 ? ModBlocks.WAY_OUT.getDefaultState() : Blocks.WHITE_CONCRETE.getDefaultState();
			}
		}
		if (y == FLOOR + 1 || y == FLOOR + 2) {
			BlockState thing = furniture(k, x, y, z);
			if (thing != null) return thing;
		}
		if (gore && k == Zone.FLESH && y == top - 1 && roll(x * 3 + 11, z * 3 + 5, 61) < 0.14) return ModBlocks.hanging(Math.floorMod(x * 7 + z * 3, 4));
		if (gore) {
			BlockState mess = mess(k, x, y, z);
			if (mess != null) return mess;
		}
		return AIR;
	}

	private static BlockState ceilingBlock(Zone k, int x, int above, int z) {
		int cx = wrap(x) % CELL, cz = wrap(z) % CELL;
		if (above > 0) return ModBlocks.CEILING.getDefaultState();
		switch (k) {
			case HALLS -> {
				if (cx % 6 == 3 && (cz % 6 == 3 || cz % 6 == 2)) return (roll(cx / 6 + wrap(x) / CELL * 8, cz / 6 + wrap(z) / CELL * 8, 7) < 0.2 ? ModBlocks.LAMP_OFF : ModBlocks.LAMP).getDefaultState();
				return ModBlocks.CEILING.getDefaultState();
			}
			case PLAYROOM -> {
				return (cx % 8 == 4 && cz % 8 == 4 ? ModBlocks.LAMP : ModBlocks.SKY).getDefaultState();
			}
			case POOLS -> {
				return ((cx % 12 == 6 || cx % 12 == 0) && cz % 12 >= 4 && cz % 12 <= 8 ? ModBlocks.LAMP : ModBlocks.TILE).getDefaultState();
			}
			case LAWN -> {
				return ModBlocks.SKY.getDefaultState();
			}
			default -> {
				return (cx % 12 == 3 && cz % 12 == 3 ? Blocks.SHROOMLIGHT : ModBlocks.FLESH).getDefaultState();
			}
		}
	}

	private static BlockState floor(Zone k, int x, int y, int z, boolean solid) {
		if (k == Zone.POOLS && !solid && pool(x, z) && wrap(x) % CELL != 0 && wrap(z) % CELL != 0) {
			if (y > FLOOR - 4) return Blocks.WATER.getDefaultState();
		}
		return switch (k) {
			case HALLS -> ModBlocks.CARPET.getDefaultState();
			case POOLS -> ModBlocks.TILE.getDefaultState();
			case LAWN -> ModBlocks.TURF.getDefaultState();
			case FLESH -> ModBlocks.FLESH.getDefaultState();
			case PLAYROOM -> ((Math.floorDiv(x, 2) + Math.floorDiv(z, 2) & 1) == 0 ? Blocks.YELLOW_WOOL : Blocks.WHITE_WOOL).getDefaultState();
		};
	}

	/** Ordinary things in the wrong place. */
	private static BlockState furniture(Zone k, int x, int y, int z) {
		boolean low = y == FLOOR + 1;
		int cx = wrap(x) % CELL, cz = wrap(z) % CELL;
		switch (k) {
			case LAWN -> {
				if (cx % 16 == 8 && cz % 16 == 8 && roll(x, z, 8) < 0.8) { // doors with nothing behind them
					return Blocks.OAK_DOOR.getDefaultState().with(DoorBlock.HALF, low ? DoubleBlockHalf.LOWER : DoubleBlockHalf.UPPER);
				}
				if (low && roll(x, z, 9) < 0.012) return (roll(x, z, 10) < 0.5 ? Blocks.POPPY : Blocks.OXEYE_DAISY).getDefaultState();
			}
			case PLAYROOM -> {
				double r = roll(Math.floorDiv(wrap(x), 2), Math.floorDiv(wrap(z), 2), 11);
				if (low && r < 0.035) return (r < 0.012 ? Blocks.RED_WOOL : r < 0.024 ? Blocks.LIME_WOOL : Blocks.BLUE_WOOL).getDefaultState();
				if (low && cx % 16 > 10 && cz % 16 > 1 && cz % 16 < 5) return (roll(x, z, 12) < 0.5 ? Blocks.ORANGE_CARPET : Blocks.PURPLE_CARPET).getDefaultState();
			}
			case HALLS -> {
				if (low && roll(x, z, 13) < 0.004) return (roll(x, z, 14) < 0.5 ? Blocks.OAK_STAIRS : Blocks.FLOWER_POT).getDefaultState();
			}
			default -> { }
		}
		return null;
	}

	private static BlockState mess(Zone k, int x, int y, int z) {
		double much = k == Zone.FLESH ? 5 : k == Zone.HALLS ? 1 : 0.45;
		if (y == FLOOR + 1 && !(k == Zone.POOLS && pool(x, z))) {
			// gathers in places instead of being spread evenly
			boolean scene = roll(Math.floorDiv(wrap(x), 8), Math.floorDiv(wrap(z), 8), 20) < 0.07 * much;
			double r = roll(x, z, 21);
			if (r < (scene ? 0.05 : 0.0008 * much)) return ModBlocks.remains((int) (roll(x, z, 22) * 4));
			if (r < (scene ? 0.42 : 0.012 * much)) return ModBlocks.blood((int) (roll(x, z, 23) * 4));
		}
		if (y == FLOOR + 2 && k != Zone.LAWN && roll(x, z, 24) < 0.02 * much) {
			for (Direction d : Direction.Type.HORIZONTAL) {
				int bx = x - d.getOffsetX(), bz = z - d.getOffsetZ();
				if (solid(zone(bx, bz, true), bx, bz)) return ModBlocks.bloodWall(d, (int) (roll(x, z, 25) * 8));
			}
		}
		return null;
	}

	private static boolean open(int x, int z, boolean gore) {
		for (int y = 1; y <= 2; y++) {
			if (!at(x, FLOOR + y, z, gore).getCollisionShape(net.minecraft.world.EmptyBlockView.INSTANCE, BlockPos.ORIGIN).isEmpty()) return false;
		}
		return true;
	}

	/** Every column you can walk to from a way out. Some rooms are sealed, and nobody should ever wake up in one. */
	private static final class Reachable {
		static final boolean[] GORE = flood(true);
		static final boolean[] CLEAN = flood(false);

		private static boolean[] flood(boolean gore) {
			boolean[] seen = new boolean[PERIOD * PERIOD];
			java.util.ArrayDeque<Integer> queue = new java.util.ArrayDeque<>();
			for (int[] e : EXITS) {
				seen[e[1] * PERIOD + e[0]] = true;
				queue.add(e[1] * PERIOD + e[0]);
			}
			while (!queue.isEmpty()) {
				int at = queue.poll(), x = at % PERIOD, z = at / PERIOD;
				for (int i = 0; i < 4; i++) {
					int nx = wrap(x + (i == 0 ? 1 : i == 1 ? -1 : 0)), nz = wrap(z + (i == 2 ? 1 : i == 3 ? -1 : 0));
					if (seen[nz * PERIOD + nx] || !open(nx, nz, gore)) continue;
					seen[nz * PERIOD + nx] = true;
					queue.add(nz * PERIOD + nx);
				}
			}
			return seen;
		}
	}

	/** Can a person wake up here: dry, clear, and able to walk out? */
	public static boolean standable(int x, int z, boolean gore) {
		return (gore ? Reachable.GORE : Reachable.CLEAN)[wrap(z) * PERIOD + wrap(x)] && !solid(zone(x, z, gore), x, z) && !nearExit(x, z, 2) && at(x, FLOOR, z, gore).isOpaqueFullCube()
				&& at(x, FLOOR + 1, z, gore).getCollisionShape(net.minecraft.world.EmptyBlockView.INSTANCE, BlockPos.ORIGIN).isEmpty()
				&& at(x, FLOOR + 2, z, gore).getCollisionShape(net.minecraft.world.EmptyBlockView.INSTANCE, BlockPos.ORIGIN).isEmpty();
	}

	/** The compass quarter with the longest clear view: 0 south, 1 west, 2 north, 3 east, matching player yaw / 90. */
	public static int openView(int x, int z, boolean gore) {
		int best = 0, bestLength = -1;
		for (int q = 0; q < 4; q++) {
			int n = 0;
			while (n < 30 && open(x + (q == 1 ? -1 : q == 3 ? 1 : 0) * (n + 1), z + (q == 0 ? 1 : q == 2 ? -1 : 0) * (n + 1), gore)) n++;
			if (n > bestLength) {
				bestLength = n;
				best = q;
			}
		}
		return best;
	}

	/** The closest way out, counting every repeat. */
	public static BlockPos nearestExit(int x, int z) {
		BlockPos best = null;
		for (int[] e : EXITS) {
			int ex = x + Math.floorMod(e[0] - x + PERIOD / 2, PERIOD) - PERIOD / 2;
			int ez = z + Math.floorMod(e[1] - z + PERIOD / 2, PERIOD) - PERIOD / 2;
			BlockPos p = new BlockPos(ex, FLOOR + 1, ez);
			if (best == null || p.getSquaredDistance(x, FLOOR + 1, z) < best.getSquaredDistance(x, FLOOR + 1, z)) best = p;
		}
		return best;
	}
}
