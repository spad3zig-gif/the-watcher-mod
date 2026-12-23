package com.doctornowhere.world.gen;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.ModEntities;
import com.doctornowhere.item.ModItems;
import net.minecraft.block.Blocks;
import net.minecraft.block.LanternBlock;
import net.minecraft.block.PillarBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.gen.feature.DefaultFeatureConfig;
import net.minecraft.world.gen.feature.Feature;
import net.minecraft.world.gen.feature.util.FeatureContext;

import java.util.ArrayList;
import java.util.List;

/** A survivor camp: a barricade of whatever they could carry, tents, a fire, a watchtower, and people with guns to sell. */
public class CampFeature extends Feature<DefaultFeatureConfig> {
	public CampFeature() {
		super(DefaultFeatureConfig.CODEC);
	}

	@Override
	public boolean generate(FeatureContext<DefaultFeatureConfig> ctx) {
		if (!DnConfig.get().structures.survivorCamps) return false;
		return build(ctx.getWorld(), ctx.getOrigin(), ctx.getRandom(), false);
	}

	public static boolean build(StructureWorldAccess world, BlockPos origin, Random random, boolean force) {
		Build b = new Build(world, random);
		int cx = origin.getX(), cz = origin.getZ();
		if (!force && (b.wet(cx, cz) || CityFeature.isCity(world.getSeed(), cx, cz))) return false;
		int[] range = b.range(cx, cz, 8);
		if (!force && range[1] - range[0] > 4) return false;
		int y = b.ground(cx, cz);
		// level the ground
		for (int dx = -10; dx <= 10; dx++) {
			for (int dz = -10; dz <= 10; dz++) {
				double d = Math.sqrt(dx * dx + dz * dz);
				if (d > 10) continue;
				int x = cx + dx, z = cz + dz;
				b.air(x, y, z, y + 7);
				b.foundation(x, y - 1, z, Blocks.DIRT.getDefaultState());
				b.set(x, y - 1, z, random.nextInt(4) == 0 ? Blocks.COARSE_DIRT.getDefaultState() : random.nextInt(5) == 0 ? Blocks.DIRT_PATH.getDefaultState() : Blocks.GRASS_BLOCK.getDefaultState());
				// the barricade, with a way in on the south side
				if (d >= 8.2 && d < 9.4 && !(dz > 6 && Math.abs(dx) <= 1)) {
					int tall = 2 + (random.nextInt(4) == 0 ? 1 : 0);
					for (int h = 0; h < tall; h++) {
						b.set(x, y + h, z, b.pick(Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_LOG, Blocks.BARREL, Blocks.HAY_BLOCK, Blocks.COBBLESTONE, Blocks.SPRUCE_PLANKS, Blocks.MOSSY_COBBLESTONE, Blocks.STRIPPED_SPRUCE_LOG));
					}
				}
			}
		}
		// lights on posts around the inside of the wall
		for (int i = 0; i < 6; i++) {
			double a = i * Math.PI / 3 + 0.4;
			int x = cx + (int) Math.round(Math.cos(a) * 7), z = cz + (int) Math.round(Math.sin(a) * 7);
			b.set(x, y, z, Blocks.SPRUCE_FENCE);
			b.set(x, y + 1, z, Blocks.SPRUCE_FENCE);
			b.set(x, y + 2, z, Blocks.LANTERN.getDefaultState().with(LanternBlock.HANGING, false));
		}
		// the fire, with logs to sit on
		b.set(cx, y - 1, cz, Blocks.COBBLESTONE);
		b.set(cx, y, cz, Blocks.CAMPFIRE);
		for (int[] s : new int[][]{{2, 0}, {-2, 0}, {0, 2}, {0, -2}}) b.set(cx + s[0], y, cz + s[1], Blocks.SPRUCE_LOG.getDefaultState().with(PillarBlock.AXIS, s[0] == 0 ? Direction.Axis.X : Direction.Axis.Z));
		// tents
		tent(b, cx + 4, y, cz - 4, Blocks.BROWN_WOOL);
		tent(b, cx - 5, y, cz + 1, Blocks.GREEN_WOOL);
		tent(b, cx + 3, y, cz + 3, Blocks.GRAY_WOOL);
		// watchtower
		int tx = cx - 4, tz = cz - 5;
		for (int h = 0; h < 5; h++) {
			b.set(tx, y + h, tz, Blocks.SPRUCE_LOG);
			b.set(tx + 2, y + h, tz, Blocks.SPRUCE_LOG);
			b.set(tx, y + h, tz + 2, Blocks.SPRUCE_LOG);
			b.set(tx + 2, y + h, tz + 2, Blocks.SPRUCE_LOG);
			b.set(tx + 1, y + h, tz + 2, Blocks.SPRUCE_PLANKS);
			b.ladder(tx + 1, y + h, tz + 3, Direction.SOUTH);
		}
		for (int dx = 0; dx <= 2; dx++) for (int dz = 0; dz <= 2; dz++) b.set(tx + dx, y + 5, tz + dz, Blocks.SPRUCE_PLANKS);
		for (int dx = 0; dx <= 2; dx += 2) for (int dz = 0; dz <= 2; dz += 2) b.set(tx + dx, y + 6, tz + dz, Blocks.SPRUCE_FENCE);
		b.set(tx + 2, y + 7, tz + 2, Blocks.LANTERN.getDefaultState().with(LanternBlock.HANGING, false));
		// supplies
		List<ItemStack> loot = new ArrayList<>();
		loot.add(new ItemStack(ModItems.ROUNDS, 6 + random.nextInt(10)));
		loot.add(new ItemStack(ModItems.SHELLS, 2 + random.nextInt(6)));
		loot.add(new ItemStack(Items.BREAD, 2 + random.nextInt(5)));
		loot.add(new ItemStack(Items.TORCH, 4 + random.nextInt(8)));
		loot.add(new ItemStack(Items.PAPER, 1 + random.nextInt(3)));
		if (random.nextInt(8) == 0) loot.add(new ItemStack(ModItems.PISTOL));
		b.chest(cx + 5, y, cz - 1, Direction.WEST, loot);
		b.set(cx + 5, y, cz - 2, Blocks.BARREL);
		b.set(cx + 5, y, cz, Blocks.CRAFTING_TABLE);
		// people
		b.spawn(ModEntities.SURVIVOR, cx + 1.5, y, cz + 1.5);
		b.spawn(ModEntities.SURVIVOR, cx - 1.5, y, cz - 1.5);
		b.spawn(ModEntities.GUARD, tx + 1.5, y + 6, tz + 1.5);
		b.spawn(ModEntities.GUARD, cx + 0.5, y, cz + 6.5);
		return true;
	}

	private static void tent(Build b, int x, int y, int z, net.minecraft.block.Block wool) {
		for (int dz = 0; dz < 4; dz++) {
			b.set(x - 1, y, z + dz, wool);
			b.set(x + 1, y, z + dz, wool);
			b.set(x, y + 1, z + dz, wool);
			b.air(x, y, z + dz, y);
		}
		b.set(x, y, z, wool);
		b.set(x, y, z + 1, Blocks.WHITE_CARPET);
	}
}
