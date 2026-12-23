package com.doctornowhere.war;

import com.doctornowhere.war.TownPlan.Lot;
import net.minecraft.block.*;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.Direction;

import java.util.Random;

/** The one building each faction has that nobody else does. */
final class Landmarks {
	private final Paint p;
	private final WarMap.Site site;
	private final Faction.Style s;
	private final int y;

	Landmarks(Paint p, WarMap.Site site, int y) {
		this.p = p;
		this.site = site;
		this.s = site.home().style;
		this.y = y;
	}

	void draw(Lot l, Random r) {
		int x = l.cx(), z = l.cz();
		switch (site.home()) {
			case COLLECTORS -> cages(x, z, r);
			case FORSAKEN -> shrine(x, z, r);
			case FREE_CAMPS -> scrapTower(x, z, r);
			case NINTH_DIVISION -> parade(x, z, r);
			case LANTERN_GUARD -> lampTower(x, z);
			case SALT_REPUBLIC -> saltPans(x, z, r);
			case HOLLOW_CROWN -> throne(x, z);
			case VESPER_INSTITUTE -> specimen(x, z, r);
			case IRONMOUTH_UNION -> forge(x, z, r);
			case DROWNED_FLEET -> ship(x, z, r);
			case PALE_ROAD -> wagons(x, z, r);
			case HEARTHLESS -> pits(x, z, r);
			case BLACK_ORCHARD -> orchard(x, z, r);
			case ALDER_RANGERS -> treehouse(x, z, r);
			case GLASS_EYE -> cameras(x, z, r);
		}
	}

	/** Rows of cages under floodlights, one of them open. */
	private void cages(int x, int z, Random r) {
		p.box(x - 6, y - 1, z - 6, x + 6, y - 1, z + 6, Blocks.GRAY_CONCRETE);
		for (int i = 0; i < 4; i++) {
			int cx = x + (i % 2 == 0 ? -4 : 3), cz = z + (i < 2 ? -4 : 3);
			for (int a = -2; a <= 2; a++) for (int b = -2; b <= 2; b++) {
				boolean edge = Math.abs(a) == 2 || Math.abs(b) == 2;
				if (edge) for (int k = 0; k < 3; k++) if (!(i == 3 && a == 0 && b == -2)) p.set(cx + a, y + k, cz + b, Blocks.IRON_BARS);
				p.set(cx + a, y + 3, cz + b, edge ? Blocks.POLISHED_DEEPSLATE : Blocks.IRON_BARS);
			}
			p.set(cx, y, cz, i == 3 ? com.doctornowhere.block.ModBlocks.remains(0) : Blocks.HAY_BLOCK.getDefaultState());
			p.set(cx + 1, y, cz + 1, Blocks.CAULDRON);
		}
		for (int k = 0; k < 9; k++) p.set(x, y + k, z, Blocks.IRON_BARS);
		for (int[] a : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) p.set(x + a[0], y + 8, z + a[1], Blocks.OCHRE_FROGLIGHT);
	}

	/** A pit with something carved above it, and candles for whoever is listening. */
	private void shrine(int x, int z, Random r) {
		for (int a = -6; a <= 6; a++) for (int b = -6; b <= 6; b++) {
			double d = Math.hypot(a, b);
			if (d > 6.3) continue;
			if (d < 2.6) {
				for (int k = -9; k < 0; k++) p.set(x + a, y + k, z + b, k == -9 ? com.doctornowhere.block.ModBlocks.FLESH : Blocks.AIR);
			} else if (d < 3.6) {
				for (int k = -9; k < 0; k++) p.set(x + a, y + k, z + b, k % 3 == 0 ? Blocks.POLISHED_BLACKSTONE_BRICKS : Blocks.BLACKSTONE);
			} else {
				p.set(x + a, y - 1, z + b, r.nextInt(3) == 0 ? Blocks.SOUL_SOIL : Blocks.PACKED_MUD);
				if (d > 5 && r.nextInt(3) == 0) p.set(x + a, y, z + b, Blocks.BLACK_CANDLE.getDefaultState().with(Properties.CANDLES, 1 + r.nextInt(4)).with(Properties.LIT, true));
			}
		}
		// a tall black shape with too many arms
		for (int k = 0; k < 9; k++) p.set(x, y + k, z - 5, k == 7 ? Blocks.CARVED_PUMPKIN : Blocks.STRIPPED_DARK_OAK_WOOD);
		for (int i = 1; i <= 4; i++) for (int j : new int[]{-1, 1}) {
			p.set(x + i * j, y + 5 + i / 2, z - 5, Blocks.DARK_OAK_FENCE);
			p.set(x + i * j, y + 3 - i / 3, z - 5, Blocks.DARK_OAK_FENCE);
		}
		for (int j : new int[]{-4, 4}) {
			p.set(x + j, y + 6, z - 5, Blocks.SOUL_LANTERN.getDefaultState().with(Properties.HANGING, true));
			p.set(x + j, y, z + 4, Blocks.BONE_BLOCK);
			p.set(x + j, y + 1, z + 4, Blocks.SKELETON_SKULL);
		}
		p.set(x, y, z + 5, com.doctornowhere.block.ModBlocks.CULT_DOOR);
		p.set(x, y - 1, z + 5, Blocks.CRYING_OBSIDIAN);
	}

	private void scrapTower(int x, int z, Random r) {
		Block[] junk = {Blocks.SPRUCE_PLANKS, Blocks.OAK_PLANKS, Blocks.IRON_BLOCK, Blocks.WAXED_EXPOSED_COPPER, Blocks.BARREL, Blocks.COBBLESTONE, Blocks.GRAY_WOOL, Blocks.WAXED_OXIDIZED_COPPER};
		for (int k = 0; k < 14; k++) {
			int w = k < 5 ? 3 : 2;
			for (int a = -w; a <= w; a++) for (int b = -w; b <= w; b++) {
				boolean edge = Math.abs(a) == w || Math.abs(b) == w;
				Block j = junk[r.nextInt(junk.length)];
				int roll = r.nextInt(10);
				if (edge && !(k < 2 && a == 0 && b == w) && (roll > 0 || k < 3)) p.set(x + a, y + k, z + b, j);
				else if (!edge && k % 5 == 4 && !(a == 0 && b == -1)) p.set(x + a, y + k, z + b, Blocks.OAK_PLANKS);
			}
			p.set(x, y + k, z - w, Blocks.OAK_PLANKS);
			p.ladder(x, y + k, z - w + 1, Direction.SOUTH);
		}
		for (int k = 14; k < 18; k++) p.set(x, y + k, z - 2, Blocks.SPRUCE_FENCE);
		for (int a = 1; a <= 4; a++) for (int k = 15; k < 18; k++) p.set(x + a, y + k, z - 2, a % 2 == 0 ? Blocks.GREEN_WOOL : Blocks.LIME_WOOL);
		// tents round the foot of it
		for (int i : new int[]{-5, 5}) for (int b = -2; b <= 2; b++) {
			p.set(x + i - 1, y, z + b, Blocks.BROWN_WOOL);
			p.set(x + i + 1, y, z + b, Blocks.BROWN_WOOL);
			p.set(x + i, y + 1, z + b, Blocks.BROWN_WOOL);
		}
		p.set(x, y, z + 5, Blocks.CAMPFIRE);
	}

	private void parade(int x, int z, Random r) {
		for (int a = -6; a <= 6; a++) for (int b = -6; b <= 6; b++) p.set(x + a, y - 1, z + b, (a + b) % 4 == 0 ? Blocks.POLISHED_ANDESITE : Blocks.GRAVEL == s.ground() ? Blocks.ANDESITE : s.ground());
		for (int k = 0; k < 12; k++) p.set(x, y + k, z - 4, Blocks.IRON_BARS);
		for (int a = 1; a <= 5; a++) for (int k = 8; k < 12; k++) p.set(x + a, y + k, z - 4, k == 9 || k == 10 ? Blocks.GREEN_WOOL : Blocks.BLACK_WOOL);
		for (int a = -4; a <= 4; a += 2) p.set(x + a, y, z + 5, Blocks.TARGET);
		for (int a = -5; a <= 5; a++) if (Math.abs(a) > 1) {
			p.set(x + a, y, z - 6, Blocks.SANDSTONE);
			p.slab(x + a, y + 1, z - 6, Blocks.SMOOTH_SANDSTONE_SLAB, false);
		}
		// names of the dead, room for more
		for (int a : new int[]{-5, 5}) for (int k = 0; k < 4; k++) p.box(x + a, y + k, z - 1, x + a, y + k, z + 1, k == 3 ? Blocks.CHISELED_STONE_BRICKS : Blocks.STONE_BRICKS);
	}

	private void lampTower(int x, int z) {
		for (int k = 0; k < 22; k++) {
			double w = k < 3 ? 3.6 : k < 17 ? 2.6 : 3.4;
			for (int a = -4; a <= 4; a++) for (int b = -4; b <= 4; b++) {
				double d = Math.hypot(a, b);
				if (d > w) continue;
				boolean shell = d > w - 1.1;
				if (k >= 18 && k < 21) {
					if (shell && (a == 0 || b == 0 || Math.abs(a) == Math.abs(b))) p.set(x + a, y + k, z + b, Blocks.QUARTZ_PILLAR);
					else if (shell) p.set(x + a, y + k, z + b, Blocks.YELLOW_STAINED_GLASS);
					else p.set(x + a, y + k, z + b, Blocks.SHROOMLIGHT);
				} else if (k == 21 || k == 17) p.set(x + a, y + k, z + b, Blocks.SMOOTH_QUARTZ);
				else if (shell && !(b > 0 && a == 0 && k < 2)) p.set(x + a, y + k, z + b, k % 5 == 4 ? Blocks.POLISHED_DIORITE : Blocks.CALCITE);
			}
			if (k < 17) p.ladder(x, y + k, z - 1, Direction.SOUTH);
		}
		for (int i : new int[]{-5, 5}) for (int j : new int[]{-5, 5}) {
			p.set(x + i, y, z + j, Blocks.DIORITE_WALL);
			p.light(x + i, y + 1, z + j, Blocks.LANTERN, false);
		}
	}

	private void saltPans(int x, int z, Random r) {
		for (int a = -6; a <= 6; a++) for (int b = -6; b <= 6; b++) {
			boolean rim = a % 4 == 2 || a % 4 == -2 || b % 4 == 2 || b % 4 == -2;
			if (rim) p.set(x + a, y - 1, z + b, Blocks.SMOOTH_SANDSTONE);
			else {
				p.set(x + a, y - 2, z + b, Blocks.CALCITE);
				if (r.nextInt(3) == 0) p.set(x + a, y - 1, z + b, Blocks.QUARTZ_BLOCK);
				else p.water(x + a, y - 1, z + b);
			}
		}
		for (int k = 0; k < 4; k++) for (int a = -k; a <= k; a++) for (int b = -k; b <= k; b++) p.set(x + a, y + 3 - k, z + b, Blocks.CALCITE);
		p.set(x, y + 4, z, Blocks.QUARTZ_PILLAR);
	}

	private void throne(int x, int z) {
		// a chapel with no roof over the seat
		for (int a = -6; a <= 6; a++) for (int b = -6; b <= 6; b++) {
			boolean ex = Math.abs(a) == 6, ez = Math.abs(b) == 6;
			p.set(x + a, y - 1, z + b, Math.abs(a) <= 1 ? Blocks.RED_WOOL : (a + b) % 2 == 0 ? Blocks.POLISHED_BLACKSTONE : Blocks.POLISHED_DIORITE);
			if (!ex && !ez) continue;
			boolean door = b == 6 && Math.abs(a) <= 1;
			for (int k = 0; k < 10; k++) {
				if (door && k < 4) continue;
				boolean glass = ex && Math.abs(b) % 4 == 2 && k > 1 && k < 8 || b == -6 && Math.abs(a) <= 2 && k > 2 && k < 9;
				p.set(x + a, y + k, z + b, glass ? Blocks.RED_STAINED_GLASS : k == 9 && (a + b) % 2 == 0 ? Blocks.AIR : (a * 7 + b * 3 + k) % 9 == 0 ? Blocks.CRACKED_STONE_BRICKS : Blocks.STONE_BRICKS);
			}
		}
		p.box(x - 2, y, z - 5, x + 2, y, z - 3, Blocks.POLISHED_BLACKSTONE_BRICKS);
		p.stairs(x, y + 1, z - 4, Blocks.QUARTZ_STAIRS, Direction.NORTH);
		p.set(x, y + 2, z - 5, Blocks.GOLD_BLOCK);
		p.set(x, y + 3, z - 5, Blocks.GOLD_BLOCK);
		p.set(x - 1, y + 2, z - 5, Blocks.GOLD_BLOCK);
		p.set(x + 1, y + 2, z - 5, Blocks.GOLD_BLOCK);
		for (int b = -1; b <= 4; b += 2) for (int a : new int[]{-4, -3, 3, 4}) p.stairs(x + a, y, z + b, Blocks.DARK_OAK_STAIRS, Direction.SOUTH);
		for (int a : new int[]{-3, 3}) {
			p.set(x + a, y, z - 4, Blocks.GOLD_BLOCK);
			p.set(x + a, y + 1, z - 4, Blocks.CANDLE.getDefaultState().with(Properties.CANDLES, 4).with(Properties.LIT, true));
		}
	}

	/** A glass hall round a sealed tank, and whatever is still in the tank. */
	private void specimen(int x, int z, Random r) {
		for (int a = -6; a <= 6; a++) for (int b = -6; b <= 6; b++) {
			boolean edge = Math.abs(a) == 6 || Math.abs(b) == 6, corner = Math.abs(a) == 6 && Math.abs(b) == 6;
			p.set(x + a, y - 1, z + b, (a + b) % 2 == 0 ? Blocks.WHITE_CONCRETE : Blocks.SMOOTH_QUARTZ);
			for (int k = 0; k < 7; k++) if (edge && !(b == 6 && Math.abs(a) <= 1 && k < 3)) p.set(x + a, y + k, z + b, corner || a % 3 == 0 && b % 3 == 0 || k == 0 ? Blocks.QUARTZ_BLOCK : Blocks.LIGHT_BLUE_STAINED_GLASS);
			p.set(x + a, y + 7, z + b, edge || a % 3 == 0 || b % 3 == 0 ? Blocks.SMOOTH_QUARTZ : Blocks.GLASS);
		}
		for (int k = 0; k < 6; k++) for (int a = -2; a <= 2; a++) for (int b = -2; b <= 2; b++) {
			double d = Math.hypot(a, b);
			if (d > 2.4) continue;
			if (k == 0 || k == 5) p.set(x + a, y + k, z + b, Blocks.IRON_BLOCK);
			else if (d > 1.5) p.set(x + a, y + k, z + b, Blocks.GREEN_STAINED_GLASS);
			else p.water(x + a, y + k, z + b);
		}
		p.set(x, y + 1, z, com.doctornowhere.block.ModBlocks.FLESH);
		p.set(x, y + 2, z, com.doctornowhere.block.ModBlocks.FLESH);
		p.set(x, y + 3, z, Blocks.SKELETON_SKULL);
		for (int a : new int[]{-4, 4}) for (int b = -4; b <= 4; b += 2) p.set(x + a, y, z + b, new Block[]{Blocks.BREWING_STAND, Blocks.LECTERN, Blocks.IRON_BLOCK, Blocks.CAULDRON}[r.nextInt(4)]);
	}

	private void forge(int x, int z, Random r) {
		p.box(x - 6, y - 1, z - 6, x + 6, y - 1, z + 6, Blocks.POLISHED_DEEPSLATE);
		// the furnace and its chimney
		for (int k = 0; k < 16; k++) {
			int w = k < 4 ? 3 : k < 7 ? 2 : 1;
			for (int a = -w; a <= w; a++) for (int b = -w; b <= w; b++) {
				boolean edge = Math.abs(a) == w || Math.abs(b) == w;
				if (edge && !(b == w && a == 0 && k > 0 && k < 3 && w == 3)) p.set(x - 2 + a, y + k, z - 2 + b, r.nextInt(5) == 0 ? Blocks.CRACKED_DEEPSLATE_BRICKS : Blocks.DEEPSLATE_BRICKS);
				else if (k == 0) p.set(x - 2 + a, y + k, z - 2 + b, Blocks.MAGMA_BLOCK);
			}
		}
		p.set(x - 2, y + 15, z - 2, Blocks.CAMPFIRE.getDefaultState().with(Properties.SIGNAL_FIRE, true));
		p.set(x - 2, y + 14, z - 2, Blocks.HAY_BLOCK);
		// a crane over the shaft
		for (int k = 0; k < 9; k++) p.set(x + 4, y + k, z + 4, Blocks.STRIPPED_SPRUCE_LOG);
		for (int a = 0; a < 6; a++) p.set(x + 4 - a, y + 8, z + 4, Blocks.STRIPPED_SPRUCE_LOG.getDefaultState().with(PillarBlock.AXIS, Direction.Axis.X));
		for (int k = 3; k < 8; k++) p.set(x, y + k, z + 4, Blocks.IRON_CHAIN);
		p.set(x, y + 2, z + 4, Blocks.IRON_BLOCK);
		for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) for (int k = -12; k < 0; k++) p.set(x + a, y + k, z + 4 + b, k == -12 ? Blocks.DEEPSLATE_BRICKS : Blocks.AIR);
		p.box(x - 1, y - 12, z + 4, x + 1, y - 12, z + 5, Blocks.REINFORCED_DEEPSLATE); // sealed
		for (int b = 3; b <= 5; b++) {
			p.set(x - 2, y, z + b, Blocks.DEEPSLATE_BRICK_WALL);
			p.set(x + 2, y, z + b, Blocks.DEEPSLATE_BRICK_WALL);
		}
		for (int i = 0; i < 5; i++) p.set(x + 3 + r.nextInt(3), y, z - 5 + r.nextInt(4), new Block[]{Blocks.ANVIL, Blocks.COAL_BLOCK, Blocks.RAW_IRON_BLOCK, Blocks.BLAST_FURNACE}[r.nextInt(4)]);
	}

	/** A ship lying on its keel with people living in it. */
	private void ship(int x, int z, Random r) {
		for (int b = -7; b <= 7; b++) {
			double shape = Math.sqrt(Math.max(0, 1 - Math.pow(b / 7.6, 2)));
			int w = (int) Math.round(4 * shape);
			for (int k = 0; k < 6; k++) {
				int ww = Math.max(0, w - Math.max(0, 2 - k));
				for (int a = -ww; a <= ww; a++) {
					boolean side = Math.abs(a) == ww || Math.abs(b) == 7;
					int roll = r.nextInt(12);
					if (k == 0 || k == 4) p.set(x + a, y + k, z + b, Blocks.OAK_PLANKS);
					else if (side && roll > 0) p.set(x + a, y + k, z + b, k == 5 ? Blocks.OAK_FENCE : roll < 4 ? Blocks.STRIPPED_OAK_LOG : Blocks.DARK_OAK_PLANKS);
				}
			}
		}
		for (int k = 5; k < 17; k++) p.set(x, y + k, z - 1, Blocks.STRIPPED_OAK_LOG);
		for (int a = -4; a <= 4; a++) p.set(x + a, y + 14, z - 1, Blocks.OAK_FENCE);
		for (int a = -4; a <= 4; a++) for (int k = 8; k < 14; k++) if (r.nextInt(4) > 0) p.set(x + a, y + k, z - 1, a == 0 ? Blocks.STRIPPED_OAK_LOG : Blocks.WHITE_WOOL);
		for (int k = 0; k < 2; k++) p.set(x + 4 - (k == 0 ? 2 : 1), y + k + 1, z + 1, Blocks.AIR);
		p.set(x + 3, y + 1, z, Blocks.AIR);
		p.set(x + 3, y + 2, z, Blocks.AIR);
		p.stairs(x + 4, y, z, Blocks.OAK_STAIRS, Direction.WEST);
		p.light(x, y + 3, z + 2, Blocks.LANTERN, true);
		p.set(x, y + 1, z + 4, Blocks.BARREL);
		p.set(x - 1, y + 1, z - 4, Blocks.BARREL);
		for (int k = 0; k < 4; k++) p.set(x + 6, y + k, z + 5, Blocks.IRON_CHAIN);
	}

	private void wagons(int x, int z, Random r) {
		for (int i = 0; i < 5; i++) {
			double a = i * Math.PI * 2 / 5;
			int cx = x + (int) Math.round(Math.cos(a) * 4.5), cz = z + (int) Math.round(Math.sin(a) * 4.5);
			Block c = new Block[]{Blocks.WHITE_WOOL, Blocks.BROWN_WOOL, Blocks.LIGHT_GRAY_WOOL}[r.nextInt(3)];
			for (int u = -1; u <= 1; u++) for (int v = -2; v <= 2; v++) {
				p.set(cx + u, y + 1, cz + v, Blocks.BIRCH_PLANKS);
				if (Math.abs(u) == 1 && Math.abs(v) == 1) p.set(cx + u, y, cz + v, Blocks.DARK_OAK_TRAPDOOR.getDefaultState().with(Properties.OPEN, true).with(Properties.HORIZONTAL_FACING, u > 0 ? Direction.EAST : Direction.WEST));
				if (Math.abs(u) == 1 && Math.abs(v) < 2) p.set(cx + u, y + 2, cz + v, c);
				if (Math.abs(v) < 2) p.set(cx + u, y + 3, cz + v, c);
			}
			p.set(cx, y + 2, cz, Blocks.BARREL);
		}
		p.set(x, y - 1, z, Blocks.COBBLESTONE);
		p.set(x, y, z, Blocks.CAMPFIRE);
		for (int k = 0; k < 7; k++) p.set(x + 1, y + k, z + 2, Blocks.BIRCH_FENCE);
		for (int a = 2; a <= 4; a++) p.set(x + a, y + 6, z + 2, Blocks.BROWN_WOOL);
	}

	private void pits(int x, int z, Random r) {
		for (int i = 0; i < 4; i++) {
			int cx = x + (i % 2 == 0 ? -3 : 3), cz = z + (i < 2 ? -3 : 3);
			for (int a = -2; a <= 2; a++) for (int b = -2; b <= 2; b++) if (a * a + b * b <= 5) p.set(cx + a, y - 1, cz + b, a == 0 && b == 0 ? Blocks.MAGMA_BLOCK : Blocks.BLACKSTONE);
			p.set(cx, y, cz, Blocks.CAMPFIRE);
			for (int a : new int[]{-2, 2}) for (int k = 0; k < 3; k++) p.set(cx + a, y + k, cz, Blocks.MANGROVE_FENCE);
			for (int a = -1; a <= 1; a++) p.set(cx + a, y + 2, cz, Blocks.MANGROVE_FENCE);
			p.set(cx, y + 1, cz, com.doctornowhere.block.ModBlocks.hanging(r.nextInt(4)));
		}
		p.box(x - 1, y, z - 6, x + 1, y, z + 6, Blocks.STRIPPED_MANGROVE_LOG);
		for (int b = -5; b <= 5; b += 2) {
			p.set(x, y + 1, z + b, b % 4 == 1 ? Blocks.SKELETON_SKULL : Blocks.BROWN_CARPET);
			p.stairs(x - 2, y, z + b, Blocks.BLACKSTONE_STAIRS, Direction.EAST);
			p.stairs(x + 2, y, z + b, Blocks.BLACKSTONE_STAIRS, Direction.WEST);
		}
	}

	private void orchard(int x, int z, Random r) {
		for (int a = -6; a <= 6; a++) for (int b = -6; b <= 6; b++) p.set(x + a, y - 1, z + b, r.nextInt(6) == 0 ? Blocks.ROOTED_DIRT : Blocks.GRASS_BLOCK);
		for (int a = -4; a <= 4; a += 4) for (int b = -4; b <= 4; b += 4) {
			if (a == 0 && b == 0) continue;
			int t = 3 + r.nextInt(2);
			for (int u = -2; u <= 2; u++) for (int v = -2; v <= 2; v++) for (int k = t - 1; k <= t + 1; k++) {
				int roll = r.nextInt(9);
				if (Math.abs(u) + Math.abs(v) + Math.abs(k - t) * 2 <= 3) p.leaves(x + a + u, y + k, z + b + v, roll < 2 ? Blocks.CHERRY_LEAVES : roll < 5 ? Blocks.DARK_OAK_LEAVES : Blocks.AZALEA_LEAVES);
			}
			for (int k = 0; k < t; k++) p.set(x + a, y + k, z + b, Blocks.DARK_OAK_LOG);
			p.set(x + a, y - 1, z + b, Blocks.COARSE_DIRT);
			p.set(x + a, y - 2, z + b, Blocks.BONE_BLOCK);
		}
		p.set(x, y, z, Blocks.BEE_NEST);
		p.set(x, y + 1, z, Blocks.OAK_FENCE);
		p.light(x, y + 2, z, Blocks.LANTERN, false);
	}

	private void treehouse(int x, int z, Random r) {
		for (int k = -1; k < 18; k++) for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
			if (Math.abs(a) == 1 && Math.abs(b) == 1 && k > 2) continue;
			p.set(x + a, y + k, z + b, Blocks.SPRUCE_WOOD);
		}
		for (int lvl : new int[]{6, 12}) {
			int w = lvl == 6 ? 5 : 4;
			for (int a = -w; a <= w; a++) for (int b = -w; b <= w; b++) {
				double d = Math.hypot(a, b);
				if (d > w + 0.4 || Math.abs(a) <= 1 && Math.abs(b) <= 1 || a == 0 && b == 2) continue;
				p.set(x + a, y + lvl, z + b, Blocks.SPRUCE_PLANKS);
				if (d > w - 0.7) p.set(x + a, y + lvl + 1, z + b, Blocks.SPRUCE_FENCE);
				if (d < w - 0.5 && d > w - 2 && lvl == 6 && a < 0) for (int k = 1; k < 4; k++) p.set(x + a, y + lvl + k, z + b, k == 2 && b == 0 ? Blocks.GLASS_PANE : Blocks.STRIPPED_SPRUCE_WOOD);
			}
			p.light(x + 2, y + lvl + 1, z - 2, Blocks.LANTERN, false);
		}
		for (int k = 0; k < 13; k++) p.ladder(x, y + k, z + 2, Direction.SOUTH);
		for (int k = 14; k < 21; k++) {
			int w = 6 - Math.abs(k - 16);
			for (int a = -w; a <= w; a++) for (int b = -w; b <= w; b++) if (Math.hypot(a, b) <= w && r.nextInt(6) > 0 && !(Math.abs(a) <= 1 && Math.abs(b) <= 1 && k < 18)) p.leaves(x + a, y + k, z + b, Blocks.SPRUCE_LEAVES);
		}
		p.set(x + 3, y + 7, z + 1, Blocks.FLETCHING_TABLE);
		p.set(x + 3, y + 7, z, Blocks.TARGET);
		for (int i = 0; i < 5; i++) p.set(x + 2 + i % 2, y + 5 - i % 3, z + 3 - i, Blocks.BONE_BLOCK);
	}

	/** A windowless office with one wall of eyes looking out. */
	private void cameras(int x, int z, Random r) {
		for (int a = -6; a <= 6; a++) for (int b = -6; b <= 6; b++) {
			boolean edge = Math.abs(a) == 6 || Math.abs(b) == 6;
			p.set(x + a, y - 1, z + b, Blocks.POLISHED_ANDESITE);
			for (int k = 0; k < 8; k++) {
				if (!edge) continue;
				if (b == 6 && a == 0 && k < 2) continue;
				p.facing(x + a, y + k, z + b, b == 6 && k > 2 && k < 7 && (a + k) % 2 == 0 ? Blocks.OBSERVER : k == 7 ? Blocks.SMOOTH_STONE : Blocks.LIGHT_GRAY_CONCRETE, Direction.SOUTH);
			}
			p.set(x + a, y + 8, z + b, Blocks.SMOOTH_STONE);
		}
		for (int a = -5; a <= 5; a++) for (int k = 0; k < 6; k++) p.set(x + a, y + k, z - 5, k == 0 ? Blocks.IRON_BLOCK : (a + k) % 3 == 0 ? Blocks.SEA_LANTERN : Blocks.BLACK_STAINED_GLASS);
		for (int a = -4; a <= 4; a += 2) {
			p.set(x + a, y, z - 2, Blocks.CHISELED_BOOKSHELF);
			p.stairs(x + a, y, z, Blocks.POLISHED_ANDESITE_STAIRS, Direction.SOUTH);
			p.set(x + a, y, z + 3, Blocks.CHISELED_BOOKSHELF);
			p.set(x + a, y + 1, z + 3, Blocks.CHISELED_BOOKSHELF);
		}
		for (int k = 9; k < 15; k++) p.set(x + 4, y + k, z - 4, Blocks.IRON_BARS);
		p.set(x + 4, y + 15, z - 4, Blocks.REDSTONE_BLOCK);
	}
}
