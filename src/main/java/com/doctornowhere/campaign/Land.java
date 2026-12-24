package com.doctornowhere.campaign;

import net.minecraft.block.BlockState;
import net.minecraft.registry.tag.BiomeTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;

/** What the ground is like where two sides meet: who stands higher, what grows on it, and whether there is a river in the way. */
public final class Land {
	/** 0 flat, 1 broken; how much of it is wood, and how much is water. */
	public double rough, woods, water;
	/** How many blocks higher the second side stands. */
	public double rise;

	/** Reads the world generator and not the chunks, so it may be done anywhere, and away from the main thread. */
	static Land survey(ServerWorld w, double x, double z, double heading) {
		var cm = w.getChunkManager();
		var gen = cm.getChunkGenerator();
		var noise = cm.getNoiseConfig();
		var sampler = noise.getMultiNoiseSampler();
		double fx = Math.cos(heading), fz = Math.sin(heading);
		int sea = gen.getSeaLevel(), n = 0;
		double near = 0, far = 0, sum = 0;
		double[] h = new double[15];
		Land l = new Land();
		for (int i = -2; i <= 2; i++) for (int j = -1; j <= 1; j++) {
			int px = (int) (x + fx * i * 22 - fz * j * 34), pz = (int) (z + fz * i * 22 + fx * j * 34), y = gen.getHeight(px, pz, Heightmap.Type.WORLD_SURFACE_WG, w, noise);
			if (y <= sea) l.water += 1 / 15.0;
			var b = gen.getBiomeSource().getBiome(px >> 2, Math.max(y, sea) >> 2, pz >> 2, sampler);
			if (b.isIn(BiomeTags.IS_FOREST) || b.isIn(BiomeTags.IS_TAIGA) || b.isIn(BiomeTags.IS_JUNGLE)) l.woods += 1 / 15.0;
			h[n++] = y;
			sum += y;
			if (i < 0) near += y / 6.0;
			if (i > 0) far += y / 6.0;
		}
		l.rise = far - near;
		double mean = sum / n, off = 0;
		for (int i = 0; i < n; i++) off += Math.abs(h[i] - mean - l.rise * (i / 3 - 2) / 3.0) / n; // what is left of it once the slope is taken away
		l.rough = Math.min(1, off / 5);
		return l;
	}

	/** How much higher one side stands than the other, from -1 to 1. */
	public double above(boolean first) {
		return Math.max(-1, Math.min(1, (first ? -rise : rise) / 10));
	}

	String words() {
		return (Math.abs(rise) < 3 ? "level ground" : "a slope") + (woods > 0.5 ? " in the woods" : woods > 0.2 ? " with trees" : "") + (water > 0.12 ? " and water" : "") + (rough > 0.5 ? ", broken" : "");
	}

	// ---------------------------------------------------------------- on the ground

	/** Somewhere within a few steps of here with something solid between it and where they are shooting from, or null. */
	static Vec3d cover(Campaign c, Vec3d at, double face) {
		ServerWorld w = c.world;
		double fx = Math.cos(face), fz = Math.sin(face);
		Vec3d best = null;
		double least = 1e9;
		for (int i = -3; i <= 3; i++) for (int j = -3; j <= 3; j++) {
			int x = (int) Math.floor(at.x) + i, z = (int) Math.floor(at.z) + j;
			if (!w.isChunkLoaded(x >> 4, z >> 4)) continue;
			int y = c.ground(x, z);
			if (Math.abs(y - at.y) > 2) continue;
			int bx = (int) Math.floor(x + 0.5 + fx * 1.1), bz = (int) Math.floor(z + 0.5 + fz * 1.1);
			if (bx == x && bz == z || !w.isChunkLoaded(bx >> 4, bz >> 4)) continue;
			BlockPos in = new BlockPos(bx, y, bz), here = new BlockPos(x, y, z);
			BlockState s = w.getBlockState(in);
			if (!s.isOpaqueFullCube() && !s.isIn(net.minecraft.registry.tag.BlockTags.WALLS)) continue;
			if (!w.getBlockState(here).getCollisionShape(w, here).isEmpty() || !w.getBlockState(here.up()).getCollisionShape(w, here.up()).isEmpty() || !w.getFluidState(here).isEmpty()) continue;
			double d = Math.hypot(i, j) + (w.getBlockState(in.up()).isOpaqueFullCube() ? 0 : 0.6); // a whole tree is better than a stone
			if (d < least) {
				least = d;
				best = new Vec3d(x + 0.5, y, z + 0.5);
			}
		}
		return best;
	}
}
