package com.doctornowhere.dream;

import com.doctornowhere.block.ModBlocks;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.RedstoneLampBlock;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.EmptyBlockView;

/**
 * The third place: the Intake, where the Collectors bring people. Corridors in a grid that never ends, with a room in every
 * square of it. The corridors are never blocked and every room opens onto one, so a way out can always be walked to.
 */
public final class IntakeLayout {
	public enum Wing { WHITE, ALARM, DARK, ROTTEN }

	public enum Room { CELLS, SURGERY, SERVERS, ARCHIVE, TANKS, CANTEEN, EXIT }

	public static final int CELL = 16;
	/** One way out in every square this big. */
	public static final int REGION = 64;
	public static final int FLOOR = 64;
	public static final int LOWEST = FLOOR - 1;
	public static final int CEILING = FLOOR + 5;
	public static final int HIGHEST = FLOOR + 6;
	private static final BlockState AIR = Blocks.AIR.getDefaultState();

	private IntakeLayout() {}

	private static double roll(int x, int z, int salt) {
		long h = x * 341873128712L + z * 132897987541L + salt * 7654321L + 0x1B873593CC9E2D51L;
		h = (h ^ (h >>> 29)) * 0xBF58476D1CE4E5B9L;
		h = (h ^ (h >>> 32)) * 0x94D049BB133111EBL;
		return ((h ^ (h >>> 31)) >>> 11) * 0x1.0p-53;
	}

	public static Wing wing(int x, int z) {
		return Wing.values()[(int) (roll(Math.floorDiv(x, REGION), Math.floorDiv(z, REGION), 1) * Wing.values().length)];
	}

	private static BlockPos exitOf(int bx, int bz) {
		int n = REGION / CELL;
		int rx = (int) (roll(bx, bz, 2) * n), rz = (int) (roll(bx, bz, 3) * n);
		return new BlockPos(bx * REGION + rx * CELL + 9, FLOOR + 1, bz * REGION + rz * CELL + 11);
	}

	public static BlockPos nearestExit(int x, int z) {
		int bx = Math.floorDiv(x, REGION), bz = Math.floorDiv(z, REGION);
		BlockPos best = null;
		for (int i = -1; i <= 1; i++) {
			for (int j = -1; j <= 1; j++) {
				BlockPos e = exitOf(bx + i, bz + j);
				if (best == null || e.getSquaredDistance(x, FLOOR + 1, z) < best.getSquaredDistance(x, FLOOR + 1, z)) best = e;
			}
		}
		return best;
	}

	public static Room room(int x, int z) {
		int cx = Math.floorDiv(x, CELL), cz = Math.floorDiv(z, CELL);
		BlockPos e = exitOf(Math.floorDiv(x, REGION), Math.floorDiv(z, REGION));
		if (Math.floorDiv(e.getX(), CELL) == cx && Math.floorDiv(e.getZ(), CELL) == cz) return Room.EXIT;
		return Room.values()[(int) (roll(cx, cz, 4) * (Room.values().length - 1))];
	}

	public static boolean hall(int x, int z) {
		return Math.floorMod(x, CELL) < 4 || Math.floorMod(z, CELL) < 4;
	}

	private static BlockState s(Block b) {
		return b.getDefaultState();
	}

	private static BlockState wall(Wing w, int y, int x, int z) {
		if (y == FLOOR + 3) return s(w == Wing.ALARM ? Blocks.RED_CONCRETE : Blocks.BLACK_CONCRETE);
		if (y > FLOOR + 3) return s(w == Wing.ROTTEN && roll(x, z, y) < 0.3 ? Blocks.LIGHT_GRAY_TERRACOTTA : w == Wing.DARK ? Blocks.GRAY_CONCRETE : Blocks.WHITE_CONCRETE);
		return s(switch (w) {
			case WHITE -> Blocks.CYAN_TERRACOTTA;
			case ALARM -> Blocks.GRAY_CONCRETE;
			case DARK -> Blocks.BLACK_TERRACOTTA;
			case ROTTEN -> roll(x, z, y) < 0.35 ? Blocks.BROWN_TERRACOTTA : Blocks.GREEN_TERRACOTTA;
		});
	}

	private static BlockState ceiling(Wing w, int x, int z) {
		int lx = Math.floorMod(x, CELL), lz = Math.floorMod(z, CELL);
		boolean light = lx == 1 && lz % 8 == 1 || lz == 1 && lx % 8 == 1 || lx == 9 && lz == 9;
		if (!light) return s(ModBlocks.CEILING);
		double r = roll(x, z, 5);
		return switch (w) {
			case WHITE -> s(r < 0.85 ? ModBlocks.LAMP : ModBlocks.LAMP_OFF);
			case ALARM -> r < 0.7 ? s(Blocks.REDSTONE_LAMP).with(RedstoneLampBlock.LIT, true) : s(ModBlocks.LAMP_OFF);
			case DARK -> s(r < 0.18 ? ModBlocks.LAMP : ModBlocks.LAMP_OFF);
			case ROTTEN -> s(r < 0.45 ? ModBlocks.LAMP : ModBlocks.LAMP_OFF);
		};
	}

	public static BlockState at(int x, int y, int z, boolean gore) {
		if (y < LOWEST || y > HIGHEST) return AIR;
		if (y == LOWEST || y == HIGHEST) return s(Blocks.GRAY_CONCRETE);
		Wing w = wing(x, z);
		if (y == CEILING) return ceiling(w, x, z);
		int lx = Math.floorMod(x, CELL), lz = Math.floorMod(z, CELL), cx = Math.floorDiv(x, CELL), cz = Math.floorDiv(z, CELL);
		if (hall(x, z)) {
			if (y == FLOOR) return s(lx == 0 || lz == 0 && lx > 3 ? Blocks.YELLOW_TERRACOTTA : ((x + z) & 1) == 0 ? Blocks.SMOOTH_STONE : Blocks.POLISHED_ANDESITE);
			return y == FLOOR + 4 && w == Wing.ROTTEN && roll(x, z, 6) < 0.04 ? s(Blocks.COBWEB) : AIR;
		}
		Room room = room(x, z);
		boolean edge = lx == 4 || lx == 15 || lz == 4 || lz == 15;
		if (y == FLOOR) return s(edge ? Blocks.SMOOTH_STONE : room == Room.SURGERY ? ModBlocks.TILE : room == Room.CANTEEN || room == Room.ARCHIVE ? Blocks.LIGHT_GRAY_CONCRETE : Blocks.SMOOTH_STONE);
		if (edge) {
			boolean way = lz == 4 && (lx == 9 || lx == 10) || lx == 15 && (lz == 9 || lz == 10) && roll(cx, cz, 7) < 0.6;
			if (way && y <= FLOOR + 3) return AIR;
			boolean glass = y == FLOOR + 2 && lz == 4 && (lx == 6 || lx == 7 || lx == 12 || lx == 13) && roll(cx, cz, 8) < 0.7;
			return glass ? s(Blocks.GLASS) : wall(w, y, x, z);
		}
		int h = y - FLOOR; // 1 is standing on the floor
		switch (room) {
			case CELLS -> {
				boolean front = lx == 8 || lx == 11, divide = (lz == 8 || lz == 11) && (lx < 8 || lx > 11);
				if (front && lz != 6 && lz != 9 && lz != 13) return s(Blocks.IRON_BARS);
				if (front && h > 2) return s(Blocks.IRON_BARS); // over the open gate
				if (divide) return wall(w, y, x, z);
				if (h == 1 && (lx == 5 || lx == 14) && (lz == 5 || lz == 10 || lz == 14)) return s(Blocks.SMOOTH_STONE_SLAB);
				return AIR;
			}
			case SURGERY -> {
				if ((lx == 9 || lx == 10) && lz >= 9 && lz <= 11 && h == 1) return s(Blocks.QUARTZ_SLAB);
				if (lx == 5 && lz > 6 && lz < 13 && lz % 2 == 1 && h == 1) return s(Blocks.CAULDRON);
				if (lx == 14 && lz > 6 && lz < 14 && h <= 2) return s(h == 1 ? Blocks.IRON_BLOCK : Blocks.IRON_BARS);
				if (gore && h == 1 && Math.abs(lx - 9.5) < 3.2 && Math.abs(lz - 10) < 3.6 && roll(x, z, 9) < 0.38) return ModBlocks.blood((int) (roll(x, z, 10) * 4));
				return AIR;
			}
			case SERVERS -> {
				if ((lx == 6 || lx == 8 || lx == 11 || lx == 13) && lz >= 7 && lz <= 13 && h <= 3) return s(roll(x + y * 31, z, 11) < 0.1 ? Blocks.SEA_LANTERN : roll(x, z + y * 17, 12) < 0.3 ? Blocks.GRAY_CONCRETE : Blocks.BLACK_CONCRETE);
				return AIR;
			}
			case ARCHIVE -> {
				if ((lz == 7 || lz == 10 || lz == 13) && lx >= 6 && lx <= 13 && h <= 3) return s(roll(x, z + y * 13, 13) < 0.2 ? Blocks.SPRUCE_PLANKS : Blocks.BOOKSHELF);
				return AIR;
			}
			case TANKS -> {
				int tx = lx <= 9 ? 7 : 12, dx = Math.abs(lx - tx), dz = Math.abs(lz - 10);
				if (dx <= 1 && dz <= 1) {
					if (h == 4) return s(Blocks.SMOOTH_STONE);
					if (dx == 0 && dz == 0) return h == 2 && gore ? s(ModBlocks.FLESH) : s(Blocks.WATER);
					return s(Blocks.LIGHT_BLUE_STAINED_GLASS);
				}
				return AIR;
			}
			case CANTEEN -> {
				if ((lx == 7 || lx == 12) && (lz == 7 || lz == 10 || lz == 13) && h == 1) return s(Blocks.SMOOTH_STONE_SLAB);
				return AIR;
			}
			case EXIT -> {
				if (lz == 11 && lx >= 8 && lx <= 10 && h <= 3) return lx == 9 && h <= 2 ? s(ModBlocks.WAY_OUT) : s(Blocks.WHITE_CONCRETE);
				return AIR;
			}
		}
		return AIR;
	}

	public static boolean open(int x, int z) {
		for (int y = 1; y <= 2; y++) if (!at(x, FLOOR + y, z, true).getCollisionShape(EmptyBlockView.INSTANCE, BlockPos.ORIGIN).isEmpty()) return false;
		return true;
	}

	public static boolean standable(int x, int z) {
		BlockPos e = nearestExit(x, z);
		if (Math.abs(e.getX() - x) <= 2 && Math.abs(e.getZ() - z) <= 2) return false;
		return at(x, FLOOR, z, true).isOpaqueFullCube() && open(x, z) && at(x, FLOOR + 1, z, true).isAir();
	}
}
