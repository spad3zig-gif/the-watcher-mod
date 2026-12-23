package com.doctornowhere.world.gen;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.CollectorEntity;
import com.doctornowhere.entity.ModEntities;
import com.doctornowhere.entity.SurvivorEntity;
import com.doctornowhere.item.ModItems;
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

import java.util.ArrayList;
import java.util.List;

/** Where the Collectors work from: a concrete yard, a bunker, a mast, and a cage with somebody still in it. Break the bars. */
public class OutpostFeature extends Feature<DefaultFeatureConfig> {
	public OutpostFeature() {
		super(DefaultFeatureConfig.CODEC);
	}

	@Override
	public boolean generate(FeatureContext<DefaultFeatureConfig> ctx) {
		if (!DnConfig.get().structures.collectorOutposts || !DnConfig.get().factions.collectors) return false;
		return build(ctx.getWorld(), ctx.getOrigin(), ctx.getRandom(), false);
	}

	public static boolean build(StructureWorldAccess world, BlockPos origin, Random random, boolean force) {
		Build b = new Build(world, random);
		int cx = origin.getX(), cz = origin.getZ();
		if (!force && (b.wet(cx, cz) || CityFeature.isCity(world.getSeed(), cx, cz))) return false;
		int[] range = b.range(cx, cz, 9);
		if (!force && range[1] - range[0] > 5) return false;
		int y = b.ground(cx, cz), R = 10;
		for (int dx = -R; dx <= R; dx++) {
			for (int dz = -R; dz <= R; dz++) {
				int x = cx + dx, z = cz + dz;
				b.air(x, y, z, y + 8);
				b.foundation(x, y - 1, z, Blocks.STONE.getDefaultState());
				b.set(x, y - 1, z, b.pick(Blocks.GRAY_CONCRETE, Blocks.GRAY_CONCRETE, Blocks.ANDESITE, Blocks.STONE));
				boolean edge = Math.abs(dx) == R || Math.abs(dz) == R, gate = dz == R && Math.abs(dx) <= 1;
				if (!edge || gate) continue;
				boolean post = dx % 5 == 0 && dz % 5 == 0;
				for (int h = 0; h < 4; h++) b.set(x, y + h, z, post || h < 2 ? Blocks.LIGHT_GRAY_CONCRETE : Blocks.IRON_BARS);
				if (post) b.set(x, y + 4, z, Blocks.IRON_BARS);
			}
		}
		b.set(cx - 2, y + 4, cz + R, Blocks.REDSTONE_BLOCK);
		b.set(cx + 2, y + 4, cz + R, Blocks.REDSTONE_BLOCK);
		// the bunker
		for (int dx = -7; dx <= 1; dx++) {
			for (int dz = -8; dz <= -2; dz++) {
				boolean edge = dx == -7 || dx == 1 || dz == -8 || dz == -2, door = dz == -2 && dx == -3;
				for (int h = 0; h < 4; h++) {
					if (!edge || door && h < 2) continue;
					boolean slit = h == 1 && dz == -2 && (dx == -5 || dx == -1);
					b.set(cx + dx, y + h, cz + dz, slit ? Blocks.IRON_BARS : h == 3 ? Blocks.BLACK_CONCRETE : Blocks.GRAY_CONCRETE);
				}
				b.set(cx + dx, y + 4, cz + dz, dx == -3 && dz == -5 ? Blocks.SEA_LANTERN : Blocks.GRAY_CONCRETE);
			}
		}
		b.set(cx - 6, y, cz - 7, Blocks.IRON_BLOCK);
		b.set(cx - 5, y, cz - 7, Blocks.SMOKER);
		b.set(cx, y, cz - 7, Blocks.CAULDRON);
		b.set(cx, y, cz - 6, Blocks.CAULDRON);
		List<ItemStack> loot = new ArrayList<>();
		loot.add(new ItemStack(ModItems.ROUNDS, 12 + random.nextInt(16)));
		loot.add(new ItemStack(ModItems.SHELLS, 4 + random.nextInt(8)));
		loot.add(new ItemStack(Items.IRON_INGOT, 3 + random.nextInt(6)));
		loot.add(new ItemStack(Items.EMERALD, 2 + random.nextInt(6)));
		loot.add(new ItemStack(Items.GUNPOWDER, 2 + random.nextInt(5)));
		loot.add(new ItemStack(Items.NAME_TAG, 1 + random.nextInt(3)));
		loot.add(new ItemStack(ModItems.SNIPER_ROUNDS, random.nextInt(4)));
		if (random.nextInt(12) == 0) loot.add(new ItemStack(ModItems.SNIPER));
		int gun = random.nextInt(6);
		if (gun < 2) loot.add(new ItemStack(gun == 0 ? ModItems.SHOTGUN : ModItems.PISTOL));
		b.chest(cx - 3, y, cz - 7, Direction.SOUTH, loot);
		// the mast
		for (int h = 0; h < 13; h++) b.set(cx + 7, y + h, cz - 7, h % 4 == 3 ? Blocks.IRON_BLOCK : Blocks.IRON_BARS);
		b.set(cx + 7, y + 13, cz - 7, Blocks.REDSTONE_BLOCK);
		for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) b.set(cx + 7 + d[0], y + 11, cz - 7 + d[1], Blocks.IRON_BARS);
		// the cage
		for (int dx = 3; dx <= 7; dx++) {
			for (int dz = 2; dz <= 6; dz++) {
				boolean edge = dx == 3 || dx == 7 || dz == 2 || dz == 6;
				for (int h = 0; h < 3; h++) if (edge) b.set(cx + dx, y + h, cz + dz, Blocks.IRON_BARS);
				b.set(cx + dx, y + 3, cz + dz, Blocks.SMOOTH_STONE_SLAB);
			}
		}
		b.set(cx + 6, y, cz + 5, Blocks.HAY_BLOCK);
		SurvivorEntity held = b.spawn(ModEntities.SURVIVOR, cx + 5.5, y, cz + 4.5);
		if (held != null) held.addCommandTag(CollectorEntity.CAPTIVE);
		// crates and lights in the yard
		for (int[] c : new int[][]{{-7, 4}, {-6, 4}, {-7, 5}, {-2, 7}}) b.set(cx + c[0], y, cz + c[1], Blocks.BARREL);
		b.set(cx - 7, y + 1, cz + 4, Blocks.BARREL);
		for (int[] c : new int[][]{{-8, 8}, {8, 8}, {8, -3}}) {
			for (int h = 0; h < 4; h++) b.set(cx + c[0], y + h, cz + c[1], Blocks.STONE_BRICK_WALL);
			b.set(cx + c[0], y + 4, cz + c[1], Blocks.SEA_LANTERN);
		}
		b.spawn(ModEntities.COLLECTOR, cx - 2.5, y, cz - 4.5);
		b.spawn(ModEntities.COLLECTOR, cx + 0.5, y, cz + 7.5);
		b.spawn(ModEntities.COLLECTOR, cx + 2.5, y, cz + 0.5);
		b.spawn(ModEntities.COLLECTOR, cx - 5.5, y, cz + 1.5);
		return true;
	}
}
