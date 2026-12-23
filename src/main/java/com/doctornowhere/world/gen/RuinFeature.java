package com.doctornowhere.world.gen;

import com.doctornowhere.block.ModBlocks;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.ModEntities;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.LanternBlock;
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
 * A village everyone left. Some houses have no doors, one has too many, one is papered yellow inside like somewhere you
 * dreamed about, and the well still has water in it.
 */
public class RuinFeature extends Feature<DefaultFeatureConfig> {
	public RuinFeature() {
		super(DefaultFeatureConfig.CODEC);
	}

	@Override
	public boolean generate(FeatureContext<DefaultFeatureConfig> ctx) {
		if (!DnConfig.get().structures.abandonedVillages) return false;
		return build(ctx.getWorld(), ctx.getOrigin(), ctx.getRandom(), false);
	}

	public static boolean build(StructureWorldAccess world, BlockPos origin, Random random, boolean force) {
		Build b = new Build(world, random);
		int cx = origin.getX(), cz = origin.getZ();
		if (!force && (b.wet(cx, cz) || CityFeature.isCity(world.getSeed(), cx, cz))) return false;
		int[] range = b.range(cx, cz, 11);
		if (!force && range[1] - range[0] > 7) return false;
		// paths in a cross
		for (int d = -13; d <= 13; d++) {
			for (int w = -1; w <= 1; w++) {
				path(b, cx + d, cz + w);
				path(b, cx + w, cz + d);
			}
		}
		well(b, cx, cz);
		int[][] spots = {{-7, -7}, {7, -7}, {-7, 7}, {7, 7}};
		int dreamy = random.nextInt(4), doorless = (dreamy + 1 + random.nextInt(3)) % 4;
		for (int i = 0; i < 4; i++) {
			if (random.nextInt(6) == 0 && i != dreamy) continue;
			house(b, cx + spots[i][0], cz + spots[i][1], i == dreamy, i == doorless, spots[i][1] < 0 ? Direction.SOUTH : Direction.NORTH);
		}
		// a door standing in the field on its own
		int fx = cx + (random.nextBoolean() ? 11 : -11), fz = cz + random.nextInt(7) - 3;
		int fy = b.ground(fx, fz);
		b.set(fx, fy + 2, fz, Blocks.OAK_PLANKS);
		b.door(fx, fy, fz, Blocks.OAK_DOOR, Direction.EAST);
		b.set(fx, fy - 1, fz, Blocks.OAK_PLANKS);
		if (random.nextInt(3) == 0) b.spawn(ModEntities.FORSAKEN, cx + 0.5, b.ground(cx + 3, cz + 3), cz + 3.5);
		return true;
	}

	private static void path(Build b, int x, int z) {
		int y = b.ground(x, z) - 1;
		if (b.get(x, y, z).isOf(Blocks.GRASS_BLOCK) || b.get(x, y, z).isOf(Blocks.DIRT)) b.set(x, y, z, b.r.nextInt(3) == 0 ? Blocks.GRAVEL.getDefaultState() : Blocks.DIRT_PATH.getDefaultState());
		b.air(x, y + 1, z, y + 3);
	}

	private static void well(Build b, int cx, int cz) {
		int y = b.ground(cx, cz);
		for (int dx = -2; dx <= 2; dx++) {
			for (int dz = -2; dz <= 2; dz++) {
				b.foundation(cx + dx, y - 1, cz + dz, Blocks.COBBLESTONE.getDefaultState());
				boolean rim = Math.abs(dx) == 2 || Math.abs(dz) == 2;
				b.set(cx + dx, y - 1, cz + dz, Blocks.MOSSY_COBBLESTONE);
				if (rim) b.set(cx + dx, y, cz + dz, b.pick(Blocks.COBBLESTONE, Blocks.MOSSY_COBBLESTONE));
				else {
					for (int d = 1; d <= 4; d++) b.set(cx + dx, y - d, cz + dz, Blocks.WATER);
					b.air(cx + dx, y, cz + dz, y + 3);
				}
			}
		}
		for (int[] c : new int[][]{{-2, -2}, {2, -2}, {-2, 2}, {2, 2}}) {
			b.set(cx + c[0], y + 1, cz + c[1], Blocks.OAK_FENCE);
			b.set(cx + c[0], y + 2, cz + c[1], Blocks.OAK_FENCE);
		}
		for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) if (b.r.nextInt(5) != 0) b.set(cx + dx, y + 3, cz + dz, Blocks.OAK_SLAB);
	}

	private static void house(Build b, int cx, int cz, boolean dreamy, boolean doorless, Direction front) {
		int y = b.ground(cx, cz);
		int wallH = 4;
		for (int dx = -3; dx <= 3; dx++) {
			for (int dz = -3; dz <= 3; dz++) {
				int x = cx + dx, z = cz + dz;
				boolean edge = Math.abs(dx) == 3 || Math.abs(dz) == 3, corner = Math.abs(dx) == 3 && Math.abs(dz) == 3;
				b.foundation(x, y - 1, z, Blocks.COBBLESTONE.getDefaultState());
				b.set(x, y - 1, z, edge ? Blocks.COBBLESTONE.getDefaultState() : dreamy ? Blocks.YELLOW_WOOL.getDefaultState() : b.pick(Blocks.OAK_PLANKS, Blocks.OAK_PLANKS, Blocks.SPRUCE_PLANKS));
				for (int h = 0; h < wallH; h++) {
					BlockState s;
					if (corner) s = Blocks.OAK_LOG.getDefaultState();
					else if (edge) {
						boolean window = h == 1 && (Math.abs(dx) == 1 || Math.abs(dz) == 1) && b.r.nextInt(3) != 0;
						if (window) s = b.r.nextInt(3) == 0 ? Blocks.AIR.getDefaultState() : Blocks.GLASS_PANE.getDefaultState();
						else if (b.r.nextInt(9) == 0) s = Blocks.AIR.getDefaultState(); // rotted through
						else s = dreamy && h > 0 ? Blocks.YELLOW_TERRACOTTA.getDefaultState() : b.pick(Blocks.OAK_PLANKS, Blocks.OAK_PLANKS, Blocks.COBBLESTONE, Blocks.STRIPPED_OAK_LOG);
					} else s = Blocks.AIR.getDefaultState();
					b.set(x, y + h, z, s);
				}
				// a roof with holes in it
				if (b.r.nextInt(dreamy ? 30 : 6) != 0) b.set(x, y + wallH, z, dreamy ? Blocks.SMOOTH_SANDSTONE.getDefaultState() : b.pick(Blocks.DARK_OAK_PLANKS, Blocks.DARK_OAK_SLAB, Blocks.SPRUCE_PLANKS));
				if (!edge && b.r.nextInt(12) == 0 && !dreamy) b.set(x, y + wallH - 1, z, Blocks.COBWEB);
			}
		}
		int dx = front.getOffsetX(), dz = front.getOffsetZ();
		int doorX = cx + dx * 3, doorZ = cz + dz * 3;
		if (doorless) {
			b.set(doorX, y, doorZ, Blocks.OAK_PLANKS);
			b.set(doorX, y + 1, doorZ, Blocks.OAK_PLANKS);
		} else {
			b.door(doorX, y, doorZ, Blocks.OAK_DOOR, front.getOpposite());
		}
		if (dreamy) {
			// lit for nobody, and a hand on the wall
			b.set(cx, y + wallH - 1, cz, Blocks.LANTERN.getDefaultState().with(LanternBlock.HANGING, true));
			b.set(cx - 2, y, cz - 2, Blocks.WHITE_CARPET);
			b.set(cx + 2, y, cz - 2, Blocks.WHITE_CARPET);
			if (DnConfig.get().environment.disturbingDetails) b.set(cx - dx * 2, y + 1, cz - dz * 2, ModBlocks.print(front, b.r.nextInt(4)));
		} else {
			b.set(cx + 2, y, cz + 2, Blocks.CRAFTING_TABLE);
			if (b.r.nextInt(2) == 0) b.chest(cx - 2, y, cz + 2, Direction.EAST, List.of(new ItemStack(Items.BREAD, 1 + b.r.nextInt(3)), new ItemStack(Items.ROTTEN_FLESH, b.r.nextInt(4)), new ItemStack(Items.EMERALD, b.r.nextInt(4))));
		}
	}
}
