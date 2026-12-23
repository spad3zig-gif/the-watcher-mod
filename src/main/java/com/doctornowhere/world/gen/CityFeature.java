package com.doctornowhere.world.gen;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.ModEntities;
import com.doctornowhere.item.ModItems;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.gen.feature.DefaultFeatureConfig;
import net.minecraft.world.gen.feature.Feature;
import net.minecraft.world.gen.feature.util.FeatureContext;

import java.util.List;

/**
 * Abandoned cities, built one chunk at a time so that they can be as large as they like: every chunk inside a city gets
 * its streets and one building, tallest in the middle, broken and empty, windows out.
 */
public class CityFeature extends Feature<DefaultFeatureConfig> {
	/** One possible city per cell. */
	public static final int CELL = 736;

	public CityFeature() {
		super(DefaultFeatureConfig.CODEC);
	}

	public record City(int x, int z, int radius) {}

	private static long mix(long seed, int a, int b) {
		long h = seed ^ (a * 0x9E3779B97F4A7C15L) ^ (b * 0xC2B2AE3D27D4EB4FL);
		h ^= h >>> 33;
		h *= 0xFF51AFD7ED558CCDL;
		h ^= h >>> 33;
		h *= 0xC4CEB9FE1A85EC53L;
		return h ^ (h >>> 33);
	}

	public static City cityAt(long seed, int x, int z) {
		int cx = Math.floorDiv(x, CELL), cz = Math.floorDiv(z, CELL);
		long h = mix(seed, cx, cz);
		if (Math.floorMod(h, 100) >= 32) return null;
		int ox = 160 + (int) Math.floorMod(h >>> 8, CELL - 320), oz = 160 + (int) Math.floorMod(h >>> 24, CELL - 320);
		int radius = 72 + (int) Math.floorMod(h >>> 40, 72);
		return new City(cx * CELL + ox, cz * CELL + oz, radius);
	}

	public static boolean isCity(long seed, int x, int z) {
		if (town(seed, x, z)) return true;
		if (!DnConfig.get().structures.cities) return false;
		City c = cityAt(seed, x, z);
		return c != null && Math.hypot(x - c.x, z - c.z) < c.radius + 24;
	}

	/** Land the war has already built on. */
	static boolean town(long seed, int x, int z) {
		return DnConfig.get().structures.towns && com.doctornowhere.war.WarMap.of(seed).near(x, z, 44) != null;
	}

	@Override
	public boolean generate(FeatureContext<DefaultFeatureConfig> ctx) {
		if (!DnConfig.get().structures.cities) return false;
		BlockPos o = ctx.getOrigin();
		int x0 = o.getX() & ~15, z0 = o.getZ() & ~15;
		City c = cityAt(ctx.getWorld().getSeed(), x0 + 8, z0 + 8);
		if (c == null) return false;
		double d = Math.hypot(x0 + 8 - c.x, z0 + 8 - c.z);
		if (d > c.radius || town(ctx.getWorld().getSeed(), x0 + 8, z0 + 8)) return false;
		return block(ctx.getWorld(), x0, z0, ctx.getRandom(), 1 - d / c.radius);
	}

	private static final Block[][] FACADES = {
			{Blocks.STONE_BRICKS, Blocks.CRACKED_STONE_BRICKS, Blocks.MOSSY_STONE_BRICKS},
			{Blocks.LIGHT_GRAY_CONCRETE, Blocks.GRAY_CONCRETE, Blocks.LIGHT_GRAY_CONCRETE},
			{Blocks.BRICKS, Blocks.BRICKS, Blocks.MUD_BRICKS},
			{Blocks.POLISHED_ANDESITE, Blocks.ANDESITE, Blocks.POLISHED_ANDESITE},
			{Blocks.DEEPSLATE_BRICKS, Blocks.CRACKED_DEEPSLATE_BRICKS, Blocks.DEEPSLATE_TILES},
	};

	/** One chunk of city. @param core 1 in the middle, 0 at the edge */
	public static boolean block(StructureWorldAccess world, int x0, int z0, Random r, double core) {
		Build b = new Build(world, r);
		if (b.wet(x0 + 8, z0 + 8)) return false;
		// streets along two sides of every chunk, so they join up into a grid
		for (int i = 0; i < 16; i++) {
			for (int j = 0; j < 16; j++) {
				if (i > 1 && j > 1) continue;
				int x = x0 + i, z = z0 + j;
				if (b.wet(x, z)) continue;
				int g = b.ground(x, z);
				b.air(x, g, z, g + 5);
				BlockState road = r.nextInt(14) == 0 ? Blocks.GRAVEL.getDefaultState() : r.nextInt(9) == 0 ? Blocks.COBBLESTONE.getDefaultState() : r.nextInt(6) == 0 ? Blocks.ANDESITE.getDefaultState() : Blocks.GRAY_CONCRETE.getDefaultState();
				b.foundation(x, g - 2, z, Blocks.STONE.getDefaultState());
				b.set(x, g - 1, z, road);
				if (r.nextInt(40) == 0) b.set(x, g, z, Blocks.DEAD_BUSH.getDefaultState());
			}
		}
		// a dead street light
		int lg = b.ground(x0 + 2, z0 + 2);
		if (r.nextInt(3) == 0) {
			for (int h = 0; h < 4; h++) b.set(x0 + 2, lg + h, z0 + 2, Blocks.STONE_BRICK_WALL);
			b.set(x0 + 2, lg + 4, z0 + 2, Blocks.IRON_BARS);
		}
		int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
		for (int i = 3; i <= 13; i += 5) for (int j = 3; j <= 13; j += 5) {
			int g = b.ground(x0 + i, z0 + j);
			lo = Math.min(lo, g);
			hi = Math.max(hi, g);
		}
		if (hi - lo > 9) return true; // too steep: only the streets
		int y0 = b.ground(x0 + 8, z0 + 8);
		int floors = 1 + (int) (core * core * 8) + r.nextInt(3);
		if (r.nextInt(7) == 0) floors = 1; // a gap: a lot, a parking lot, a ruin
		Block[] mat = FACADES[r.nextInt(FACADES.length)];
		int top = y0 + floors * 4;
		int collapse = r.nextInt(3) == 0 ? 1 + r.nextInt(Math.max(1, floors * 2)) : 0;
		// foundation and clearing
		for (int i = 3; i <= 13; i++) {
			for (int j = 3; j <= 13; j++) {
				int x = x0 + i, z = z0 + j;
				b.foundation(x, y0 - 1, z, mat[0].getDefaultState());
				b.air(x, y0, z, top + 6);
			}
		}
		for (int i = 3; i <= 13; i++) {
			for (int j = 3; j <= 13; j++) {
				int x = x0 + i, z = z0 + j;
				boolean edgeX = i == 3 || i == 13, edgeZ = j == 3 || j == 13, edge = edgeX || edgeZ, corner = edgeX && edgeZ;
				int colTop = top - (collapse > 0 ? r.nextInt(collapse + 1) : 0);
				for (int y = y0 - 1; y <= colTop; y++) {
					int level = (y - y0) % 4;
					BlockState s = null;
					if (y == y0 - 1 || level == 3) {
						// floors, with holes; the ladder shaft stays open
						boolean shaft = i == 12 && j == 12 && y > y0;
						if (edge) s = mat[0].getDefaultState();
						else if (!shaft && (y == y0 - 1 || r.nextInt(9) != 0)) s = r.nextInt(5) == 0 ? Blocks.COBBLESTONE.getDefaultState() : Blocks.SMOOTH_STONE.getDefaultState();
					} else if (corner) {
						s = mat[2].getDefaultState();
					} else if (edge) {
						boolean windowCol = (edgeX ? j : i) % 3 != 2;
						boolean window = level >= 1 && level <= 2 && windowCol && y > y0 + 2;
						if (window) s = r.nextInt(5) < 3 ? Blocks.AIR.getDefaultState() : r.nextBoolean() ? Blocks.GRAY_STAINED_GLASS.getDefaultState() : Blocks.GLASS.getDefaultState();
						else s = r.nextInt(25) == 0 ? Blocks.AIR.getDefaultState() : (r.nextInt(7) == 0 ? mat[1] : mat[0]).getDefaultState();
					} else if (r.nextInt(70) == 0 && y > y0) {
						s = Blocks.COBWEB.getDefaultState();
					}
					if (s != null) b.set(x, y, z, s);
				}
			}
		}
		// a way up
		for (int y = y0; y < top - (collapse > 0 ? collapse : 0) - 1; y++) b.ladder(x0 + 12, y, z0 + 12, Direction.WEST);
		// a way in, from the street
		b.air(x0 + 8, y0, z0 + 3, y0 + 2);
		b.air(x0 + 3, y0, z0 + 8, y0 + 2);
		// rubble where the top came down
		if (collapse > 0) {
			for (int k = 0; k < 10; k++) {
				int x = x0 + 2 + r.nextInt(13), z = z0 + 2 + r.nextInt(13);
				if (x - x0 > 2 && x - x0 < 14 && z - z0 > 2 && z - z0 < 14) continue;
				b.set(x, b.ground(x, z), z, r.nextBoolean() ? Blocks.COBBLESTONE.getDefaultState() : mat[1].getDefaultState());
			}
		}
		// what was left behind
		if (r.nextInt(5) == 0) {
			int floor = r.nextInt(floors);
			b.chest(x0 + 5, y0 + floor * 4, z0 + 5, Direction.SOUTH, List.of(new ItemStack(ModItems.ROUNDS, r.nextInt(8)), new ItemStack(Items.BREAD, r.nextInt(3)), new ItemStack(Items.PAPER, 1 + r.nextInt(4)),
					new ItemStack(r.nextInt(12) == 0 ? ModItems.SHELLS : Items.ROTTEN_FLESH, 1 + r.nextInt(4))));
		}
		if (r.nextInt(16) == 0 && DnConfig.get().factions.collectors) b.spawn(ModEntities.COLLECTOR, x0 + 9.5, y0, z0 + 6.5);
		if (r.nextInt(6) == 0) b.spawn(ModEntities.FORSAKEN, x0 + 7.5, y0, z0 + 7.5);
		return true;
	}
}
