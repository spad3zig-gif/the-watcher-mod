package com.doctornowhere.dream;

import com.doctornowhere.block.ModBlocks;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.EmptyBlockView;

/**
 * The second place you can wake up after dying, or after stepping through a rift. It never repeats: every visit starts
 * somewhere new in it, so no two are the same. It is open everywhere, with nothing sealed, so a way out can always be walked to.
 */
public final class ElsewhereLayout {
	/** A dark field of lamp posts, a street of houses with their lights on, flooded tiles, an empty shopping hall. */
	public enum Theme { FIELD, HOUSES, POOLS, MALL }

	public static final int REGION = 64;
	public static final int FLOOR = 64;
	public static final int LOWEST = FLOOR - 3;
	public static final int HIGHEST = FLOOR + 10;
	private static final BlockState AIR = Blocks.AIR.getDefaultState();

	private ElsewhereLayout() {}

	private static double roll(int x, int z, int salt) {
		long h = x * 341873128712L + z * 132897987541L + salt * 9871237L + 0x2545F4914F6CDD1DL;
		h = (h ^ (h >>> 29)) * 0xBF58476D1CE4E5B9L;
		h = (h ^ (h >>> 32)) * 0x94D049BB133111EBL;
		return ((h ^ (h >>> 31)) >>> 11) * 0x1.0p-53;
	}

	public static Theme theme(int x, int z) {
		return Theme.values()[(int) (roll(Math.floorDiv(x, REGION), Math.floorDiv(z, REGION), 1) * 4)];
	}

	/** One way out in every square of two by two regions, somewhere inside it. */
	private static BlockPos exitOf(int bx, int bz) {
		int ox = 12 + (int) (roll(bx, bz, 2) * (2 * REGION - 24)), oz = 12 + (int) (roll(bx, bz, 3) * (2 * REGION - 24));
		return new BlockPos(bx * 2 * REGION + ox, FLOOR + 1, bz * 2 * REGION + oz);
	}

	public static BlockPos nearestExit(int x, int z) {
		int bx = Math.floorDiv(x, 2 * REGION), bz = Math.floorDiv(z, 2 * REGION);
		BlockPos best = null;
		for (int i = -1; i <= 1; i++) {
			for (int j = -1; j <= 1; j++) {
				BlockPos e = exitOf(bx + i, bz + j);
				if (best == null || e.getSquaredDistance(x, FLOOR + 1, z) < best.getSquaredDistance(x, FLOOR + 1, z)) best = e;
			}
		}
		return best;
	}

	private static BlockState door(int y) {
		return Blocks.OAK_DOOR.getDefaultState().with(DoorBlock.HALF, y == FLOOR + 1 ? DoubleBlockHalf.LOWER : DoubleBlockHalf.UPPER);
	}

	/** A fence post with a lantern on top. */
	private static BlockState post(int y) {
		return y <= FLOOR + 3 ? Blocks.DARK_OAK_FENCE.getDefaultState() : y == FLOOR + 4 ? Blocks.LANTERN.getDefaultState() : AIR;
	}

	public static BlockState at(int x, int y, int z) {
		if (y < LOWEST || y > HIGHEST) return AIR;
		if (y == LOWEST) return ModBlocks.CEILING.getDefaultState();
		Theme t = theme(x, z);
		BlockPos e = nearestExit(x, z);
		int dx = x - e.getX(), dz = z - e.getZ();
		if (Math.abs(dx) <= 5 && Math.abs(dz) <= 5) {
			if (y <= FLOOR) return floor(t);
			if (dz == 0 && Math.abs(dx) <= 1 && y <= FLOOR + 3) return dx == 0 && y <= FLOOR + 2 ? ModBlocks.WAY_OUT.getDefaultState() : Blocks.WHITE_CONCRETE.getDefaultState();
			return AIR;
		}
		int lx = Math.floorMod(x, 16), lz = Math.floorMod(z, 16), cx = Math.floorDiv(x, 16), cz = Math.floorDiv(z, 16);
		switch (t) {
			case FIELD -> {
				if (y <= FLOOR) return floor(t);
				if (lx == 8 && lz == 8 && roll(cx, cz, 4) < 0.3) return post(y);
				if (lx == 3 && lz == 11 && y <= FLOOR + 2 && roll(cx, cz, 5) < 0.12) return door(y); // a door with nothing behind it
				if (y == FLOOR + 1) {
					double r = roll(x, z, 6);
					if (r < 0.008) return (r < 0.004 ? Blocks.POPPY : Blocks.OXEYE_DAISY).getDefaultState();
					if (r < 0.09) return Blocks.SHORT_GRASS.getDefaultState();
				}
				return AIR;
			}
			case HOUSES -> {
				if (y <= FLOOR) return floor(t);
				if (lx >= 2 && lx <= 10 && lz >= 2 && lz <= 10 && roll(cx, cz, 7) < 0.55) {
					if (y == FLOOR + 4) return (lx == 6 && lz == 6 ? ModBlocks.LAMP : ModBlocks.CEILING).getDefaultState();
					if (y > FLOOR + 4) return AIR;
					boolean edge = lx == 2 || lx == 10 || lz == 2 || lz == 10;
					if (!edge) return lx == 8 && lz == 4 && y == FLOOR + 1 && roll(cx, cz, 8) < 0.6 ? Blocks.OAK_STAIRS.getDefaultState() : AIR;
					if (lz == 10 && (lx == 6 || lx == 7) && y <= FLOOR + 2) return AIR; // the way in, left open
					boolean window = y == FLOOR + 2 && ((lz == 2 || lz == 10) && (lx == 4 || lx == 8) || (lx == 2 || lx == 10) && (lz == 4 || lz == 8));
					return window ? Blocks.GLASS.getDefaultState() : ModBlocks.WALLPAPER.getDefaultState();
				}
				if (lx == 13 && lz == 13 && roll(cx, cz, 9) < 0.35) return post(y);
				return AIR;
			}
			case POOLS -> {
				int px = Math.floorMod(x, 12), pz = Math.floorMod(z, 12);
				boolean pool = px >= 3 && px <= 9 && pz >= 3 && pz <= 9 && roll(Math.floorDiv(x, 12), Math.floorDiv(z, 12), 10) < 0.7;
				if (y == FLOOR && pool) return Blocks.WATER.getDefaultState();
				if (y <= FLOOR) return floor(t);
				if (px <= 1 && pz <= 1) return y <= FLOOR + 7 ? ModBlocks.TILE.getDefaultState() : y == FLOOR + 8 ? ModBlocks.LAMP.getDefaultState() : AIR;
				return AIR;
			}
			default -> {
				if (y <= FLOOR) return floor(t);
				if (y == FLOOR + 6) {
					boolean lamp = Math.floorMod(x, 8) == 4 && Math.floorMod(z, 8) == 4;
					return (lamp ? roll(x, z, 11) < 0.3 ? ModBlocks.LAMP_OFF : ModBlocks.LAMP : ModBlocks.CEILING).getDefaultState();
				}
				if (y < FLOOR + 6 && Math.floorMod(x, 12) <= 1 && Math.floorMod(z, 12) <= 1) return ModBlocks.WALLPAPER.getDefaultState();
				return AIR;
			}
		}
	}

	private static BlockState floor(Theme t) {
		return switch (t) {
			case FIELD, HOUSES -> ModBlocks.TURF.getDefaultState();
			case POOLS -> ModBlocks.TILE.getDefaultState();
			case MALL -> ModBlocks.CARPET.getDefaultState();
		};
	}

	public static boolean open(int x, int z) {
		for (int y = 1; y <= 2; y++) if (!at(x, FLOOR + y, z).getCollisionShape(EmptyBlockView.INSTANCE, BlockPos.ORIGIN).isEmpty()) return false;
		return true;
	}

	public static boolean standable(int x, int z) {
		BlockPos e = nearestExit(x, z);
		if (Math.abs(e.getX() - x) <= 2 && Math.abs(e.getZ() - z) <= 2) return false;
		return at(x, FLOOR, z).isOpaqueFullCube() && open(x, z) && at(x, FLOOR + 1, z).isAir();
	}
}
