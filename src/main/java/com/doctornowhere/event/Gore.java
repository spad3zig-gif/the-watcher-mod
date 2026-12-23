package com.doctornowhere.event;

import com.doctornowhere.block.ModBlocks;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.util.Mc;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Blood on the floor, on the walls and in the air. In the ordinary world the marks are illusions, never real blocks. */
public final class Gore {
	private Gore() {}

	/** A burst from something that has just been hit. */
	public static void burst(ServerWorld world, Entity from, int amount) {
		if (!DnConfig.get().environment.bloodLikeEffects) return;
		if (DnConfig.get().performance.lowEnd) amount = Math.max(4, amount / 4);
		world.spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, Blocks.REDSTONE_BLOCK.getDefaultState()), from.getX(), from.getY() + from.getHeight() * 0.6, from.getZ(), amount, 0.25, 0.35, 0.25, 0.15);
		world.spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, ModBlocks.FLESH.getDefaultState()), from.getX(), from.getY() + from.getHeight() * 0.5, from.getZ(), amount / 2, 0.2, 0.3, 0.2, 0.1);
	}

	private static boolean floor(HorrorContext x, BlockPos p) {
		return x.world().getBlockState(p).isAir() && x.world().getBlockState(p.down()).isSolidBlock(x.world(), p.down());
	}

	/** Remains in a pool, with splashes around it. */
	public static boolean scene(HorrorContext x, BlockPos middle, int seconds) {
		BlockPos at = Mc.standNear(x.world(), Vec3d.ofCenter(middle), 1).map(BlockPos::ofFloored).orElse(null);
		if (at == null || !floor(x, at)) return false;
		x.illusion(at, ModBlocks.remains(x.random().nextInt(3)), seconds);
		int placed = 0;
		for (BlockPos p : BlockPos.iterateOutwards(at, 3, 1, 3)) {
			double d = Math.sqrt(p.getSquaredDistance(at));
			if (d < 0.5 || x.random().nextDouble() > 1.05 - d * 0.28 || !floor(x, p)) continue;
			boolean lump = d < 2.3 && x.random().nextInt(7) == 0;
			if (x.illusion(p.toImmutable(), lump ? ModBlocks.remains(2) : ModBlocks.blood(d < 1.6 ? x.random().nextInt(2) : 2 + x.random().nextInt(2)), seconds)) placed++;
		}
		walls(x, at, 4, 5, 0, seconds);
		return placed > 2;
	}

	/** Strands under whatever is overhead: leaves, a ceiling, a branch. */
	public static int hang(HorrorContext x, BlockPos middle, int radius, int limit, int seconds) {
		int placed = 0;
		for (BlockPos p : BlockPos.iterateOutwards(middle, radius, 6, radius)) {
			if (placed >= limit) break;
			if (x.random().nextInt(5) != 0 || !x.world().getBlockState(p).isAir() || x.world().getBlockState(p.up()).getCollisionShape(x.world(), p.up()).isEmpty()) continue;
			if (x.illusion(p.toImmutable(), ModBlocks.hanging(x.random().nextInt(4)), seconds)) placed++;
		}
		return placed;
	}

	/** Somebody who has just been hurt leaves a trail for a while, seen by them alone. It does no damage. */
	public static void bleed(HorrorContext x) {
		if (!DnConfig.get().environment.bloodLikeEffects) return;
		drop(x, 0);
		for (int i = 1; i <= 10; i++) {
			int n = i;
			x.later(i * 14, () -> drop(x, n < 4 ? 2 : 3));
		}
	}

	/** One mark on the ground where the player is standing now. */
	public static void drop(HorrorContext x, int variant) {
		BlockPos at = x.player().getBlockPos();
		if (floor(x, at)) x.illusion(at, ModBlocks.blood(variant), 60);
	}

	/** Under a creature that is hunting. */
	public static void track(ServerWorld world, net.minecraft.server.network.ServerPlayerEntity p, BlockPos at) {
		if (!DnConfig.get().environment.bloodLikeEffects) return;
		HorrorDirector d = HorrorDirector.get();
		HorrorContext x = new HorrorContext(d, p, d.data(p));
		if (x.world() == world && floor(x, at)) x.illusion(at, ModBlocks.blood(2 + x.random().nextInt(2)), 40);
	}

	/** @param words 0 for prints and splashes, 4 for writing */
	public static int walls(HorrorContext x, BlockPos middle, int radius, int limit, int words, int seconds) {
		List<BlockPos> spots = new ArrayList<>();
		for (BlockPos p : BlockPos.iterateOutwards(middle, radius, 2, radius)) if (x.world().getBlockState(p).isAir()) spots.add(p.toImmutable());
		Collections.shuffle(spots, new java.util.Random(x.random().nextLong()));
		int placed = 0;
		for (BlockPos p : spots) {
			if (placed >= limit) break;
			for (Direction d : Direction.Type.HORIZONTAL) {
				BlockPos behind = p.offset(d.getOpposite());
				if (!x.world().getBlockState(behind).isSolidBlock(x.world(), behind)) continue;
				if (x.illusion(p, ModBlocks.bloodWall(d, words + x.random().nextInt(4)), seconds)) placed++;
				break;
			}
		}
		return placed;
	}
}
