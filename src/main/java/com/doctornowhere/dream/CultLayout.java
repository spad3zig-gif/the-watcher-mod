package com.doctornowhere.dream;

import com.doctornowhere.block.ModBlocks;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

/**
 * Under the shrines: one place, the same for everybody, so friends can come in after you. Drawn as a floor plan.
 * # wall, . floor, c candles, B bars, D a cell door, T the table, P the pit, X the way up, K the chest with your things,
 * h hanging things, s straw, b a bench, F an altar, w a cultist's bed, k where the key hangs.
 */
public final class CultLayout {
	public static final int FLOOR = 60, LOWEST = 40, HIGHEST = 76;
	private static final String[] PLAN = {
			"#########################################################",
			"#########################################################",
			"##.......##.........##.....................##..........##",
			"##.h...h.##.c.....c.##...c......F......c...##.w..w..w..##",
			"##.......##....T....##.....................##..........##",
			"##...c...##.........##......c.......c......##..........##",
			"##.h...h.##.c.....c.##.........PPP.........##.w..w..w..##",
			"##........#....h....##...c....PPPPP....c...##....c.....##",
			"##..................##........PPPPP...........c........##",
			"##........#.........##........PPPPP....................##",
			"##.......##....................PPP.........##..........##",
			"##..K.K..##.........##......c.......c......##.w..w..w..##",
			"##.......##.c.....c.##.....................##..........##",
			"##...c...######.######...c.............c...##....k.....##",
			"###########...........##.........c.........##..........##",
			"###########.c.......c.########....................########",
			"###########...........########.....c.....c......#########",
			"###########.........................................c..##",
			"###########...........#######......................##..##",
			"######################################.#################",
			"##sss.B..............B.sss############.#################",
			"##s...B......c.......B...s############.#################",
			"##....D..............D....############.#################",
			"##..b.B..............B.b..############.#################",
			"#######..............######...........................##",
			"##sss.B..............B.sss##..c.....................c.##",
			"##s...B......c.......B...s##..........................##",
			"##....D..............D....................XX..........##",
			"##..b.B..............B.b..##..........................##",
			"#######..............#######..c.....................c.##",
			"##sss.B..............B.sss##..........................##",
			"##s...B......c.......B...s###############################",
			"##....D..............D....###############################",
			"##..b.B..............B.b..###############################",
			"#########################################################",
			"#########################################################"};

	private CultLayout() {}

	private static char plan(int x, int z) {
		if (z < 0 || z >= PLAN.length) return '#';
		String r = PLAN[z];
		return x < 0 || x >= r.length() ? '#' : r.charAt(x);
	}

	/** Middle of the first of these on the plan, standing on the floor. */
	public static BlockPos find(char c, int nth) {
		for (int z = 0; z < PLAN.length; z++) for (int x = 0; x < PLAN[z].length(); x++) if (PLAN[z].charAt(x) == c && nth-- == 0) return new BlockPos(x, FLOOR, z);
		return new BlockPos(30, FLOOR, 17);
	}

	/** Where somebody wakes up in one of the six cells. */
	public static BlockPos cell(int n) {
		int[][] c = {{4, 22}, {23, 22}, {4, 27}, {23, 27}, {4, 32}, {23, 32}};
		int[] q = c[Math.floorMod(n, 6)];
		return new BlockPos(q[0], FLOOR, q[1]);
	}

	public static final BlockPos TABLE = new BlockPos(15, FLOOR, 5), RITUAL = new BlockPos(32, FLOOR, 12), ENTRY = new BlockPos(38, FLOOR, 27), HALL = new BlockPos(14, FLOOR, 24);

	private static int height(int x, int z) {
		return x >= 22 && x <= 42 && z >= 2 && z <= 14 ? 12 : 4; // the ritual hall is tall
	}

	private static int hash(int x, int y, int z) {
		int h = x * 374761393 + y * 668265263 + z * 1274126177;
		h = (h ^ h >>> 13) * 1274126177;
		return (h ^ h >>> 16) & 0x7FFFFFFF;
	}

	public static BlockState at(int x, int y, int z, boolean gore) {
		if (y < LOWEST || y > HIGHEST) return Blocks.AIR.getDefaultState();
		char c = plan(x, z);
		int h = hash(x, y, z), up = y - FLOOR;
		BlockState rock = (h % 5 == 0 ? Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS : h % 7 == 0 ? Blocks.GILDED_BLACKSTONE : Blocks.POLISHED_BLACKSTONE_BRICKS).getDefaultState();
		if (h % 7 == 0) rock = Blocks.BLACKSTONE.getDefaultState();
		if (x < -1 || z < -1 || x > 57 || z > PLAN.length) return Blocks.DEEPSLATE.getDefaultState();
		if (c == '#') return rock;
		int tall = height(x, z);
		if (up >= tall) return up == tall && h % 23 == 0 ? Blocks.CRYING_OBSIDIAN.getDefaultState() : rock;
		if (c == 'P') {
			if (up >= 0) return Blocks.AIR.getDefaultState();
			return y > LOWEST + 1 ? Blocks.AIR.getDefaultState() : ModBlocks.FLESH.getDefaultState();
		}
		if (up == -1) {
			if (plan(x + 1, z) == 'P' || plan(x - 1, z) == 'P' || plan(x, z + 1) == 'P' || plan(x, z - 1) == 'P') return Blocks.CHISELED_POLISHED_BLACKSTONE.getDefaultState();
			return h % 6 == 0 && gore ? Blocks.SOUL_SOIL.getDefaultState() : h % 4 == 0 ? Blocks.POLISHED_BLACKSTONE.getDefaultState() : rock;
		}
		if (up < -1) return rock;
		return switch (c) {
			case 'c' -> up == 0 ? Blocks.CANDLE.getDefaultState().with(Properties.CANDLES, 1 + h % 4).with(Properties.LIT, true) : Blocks.AIR.getDefaultState();
			case 'B' -> Blocks.IRON_BARS.getDefaultState().with(Properties.NORTH, true).with(Properties.SOUTH, true);
			case 'D' -> up < 2 ? Blocks.IRON_DOOR.getDefaultState().with(DoorBlock.FACING, x < 14 ? Direction.EAST : Direction.WEST).with(DoorBlock.HALF, up == 0 ? DoubleBlockHalf.LOWER : DoubleBlockHalf.UPPER) : Blocks.IRON_BARS.getDefaultState().with(Properties.NORTH, true).with(Properties.SOUTH, true);
			case 'T' -> up == 0 ? Blocks.SMOOTH_STONE_SLAB.getDefaultState() : up == 3 ? Blocks.SOUL_LANTERN.getDefaultState().with(Properties.HANGING, true) : Blocks.AIR.getDefaultState();
			case 'K' -> up == 0 ? Blocks.CHEST.getDefaultState().with(Properties.HORIZONTAL_FACING, Direction.SOUTH) : Blocks.AIR.getDefaultState();
			case 'h' -> up == 3 ? Blocks.IRON_CHAIN.getDefaultState() : up == 2 && gore ? ModBlocks.hanging(h % 4) : Blocks.AIR.getDefaultState();
			case 's' -> up == 0 ? (h % 3 == 0 ? Blocks.HAY_BLOCK : Blocks.YELLOW_CARPET).getDefaultState() : Blocks.AIR.getDefaultState();
			case 'b' -> up == 0 ? Blocks.CAULDRON.getDefaultState() : Blocks.AIR.getDefaultState();
			case 'F' -> up == 0 ? Blocks.CHISELED_POLISHED_BLACKSTONE.getDefaultState() : up == 1 ? Blocks.SOUL_CAMPFIRE.getDefaultState() : Blocks.AIR.getDefaultState();
			case 'w' -> up == 0 ? Blocks.BLACK_WOOL.getDefaultState() : Blocks.AIR.getDefaultState();
			case 'k' -> up == 0 ? Blocks.BARREL.getDefaultState() : up == 1 ? Blocks.TRIPWIRE_HOOK.getDefaultState() : Blocks.AIR.getDefaultState();
			case 'X' -> up < 3 ? ModBlocks.CULT_DOOR.getDefaultState() : Blocks.AIR.getDefaultState();
			default -> {
				if (up == 0 && gore && h % 37 == 0) yield ModBlocks.blood(h % 4);
				if (up == tall - 1 && h % 41 == 0) yield Blocks.COBWEB.getDefaultState();
				yield Blocks.AIR.getDefaultState();
			}
		};
	}

	/** From every cell, once its door is open, you can walk to the way up and to the chest with your things. */
	public static boolean escapable() {
		for (int n = 0; n < 6; n++) {
			java.util.Set<BlockPos> seen = new java.util.HashSet<>();
			java.util.ArrayDeque<BlockPos> q = new java.util.ArrayDeque<>();
			q.add(cell(n));
			seen.add(cell(n));
			boolean up = false, chest = false;
			while (!q.isEmpty()) {
				BlockPos b = q.poll();
				if (plan(b.getX(), b.getZ()) == 'X') up = true;
				for (Direction d : Direction.Type.HORIZONTAL) {
					BlockPos o = b.offset(d);
					if (plan(o.getX(), o.getZ()) == 'K') chest = true;
					if (open(o.getX(), o.getZ()) && seen.add(o)) q.add(o);
				}
			}
			if (!up || !chest) return false;
		}
		return true;
	}

	public static boolean open(int x, int z) {
		char c = plan(x, z);
		return c != '#' && c != 'B' && c != 'P' && c != 'K' && c != 'T' && c != 'F' && c != 'w' && c != 'k' && c != 'b';
	}

	public static int width() {
		return PLAN[0].length();
	}

	public static int depth() {
		return PLAN.length;
	}
}
