package com.doctornowhere.sea;

import com.doctornowhere.block.ModBlocks;
import com.doctornowhere.network.Net;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.command.argument.BlockArgumentParser;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The wooden bridges of the roads lie on the water, so a piece of them is taken out when a ship comes and put back behind
 * it. Only the planks, rails and posts of a road count: whatever players have built elsewhere is left alone.
 */
final class Bridges {
	private static final int FLAGS = Block.NOTIFY_LISTENERS | Block.FORCE_STATE | Block.SKIP_DROPS;
	private static final int CLEAR = 24;
	private static final double LEVEL = Waters.LEVEL + 0.5;

	private Bridges() {}

	private static boolean part(BlockState s) {
		return s.isOf(Blocks.SPRUCE_PLANKS) || s.isOf(Blocks.SPRUCE_FENCE) || s.isOf(Blocks.SPRUCE_LOG);
	}

	/** Whether a road runs there, as far as a bridge is wide. */
	private static boolean road(WarMap map, double x, double z) {
		for (WarMap.Road r : map.roads) {
			double dx = r.b().x() - r.a().x(), dz = r.b().z() - r.a().z(), len = dx * dx + dz * dz, pad = Math.abs(r.bend()) * 1.3 + 6;
			double t = ((x - r.a().x()) * dx + (z - r.a().z()) * dz) / len;
			if (t < 0 || t > 1 || Math.abs((x - r.a().x()) * dz - (z - r.a().z()) * dx) / Math.sqrt(len) > pad) continue;
			for (int i = -20; i <= 20; i++) {
				double[] q = r.at(MathHelper.clamp(t + i * 2 / Math.sqrt(len), 0, 1));
				if (Math.hypot(q[0] - x, q[1] - z) < 4.5) return true;
			}
		}
		return false;
	}

	/** Takes out what is in front of a ship. a: which way it goes, in degrees. */
	static void open(War war, Vec3d at, float a, double from, double reach, int half) {
		double fx = -Math.sin(Math.toRadians(a)), fz = Math.cos(Math.toRadians(a));
		int n = 0;
		for (double d = from; d <= reach; d += 0.7) {
			BlockPos m = BlockPos.ofFloored(at.x + fx * d, LEVEL, at.z + fz * d);
			if (!war.world.isChunkLoaded(m.getX() >> 4, m.getZ() >> 4)) return;
			boolean any = false;
			for (int s = -half; s <= half && !any; s++) any = part(war.world.getBlockState(BlockPos.ofFloored(at.x + fx * d - fz * s, LEVEL, at.z + fz * d + fx * s)));
			if (!any || !road(war.map, m.getX(), m.getZ())) continue;
			for (double s = -half; s <= half; s += 0.7) for (int y = Waters.LEVEL + 2; y >= Waters.LEVEL - 4; y--) {
				BlockPos p = BlockPos.ofFloored(at.x + fx * d - fz * s, y, at.z + fz * d + fx * s);
				BlockState is = war.world.getBlockState(p);
				if (!part(is) || war.world.getBlockState(p.up()).isOf(ModBlocks.TRACK) || !war.world.isChunkLoaded(p.getX() >> 4, p.getZ() >> 4)) continue;
				war.save.sea.open.putIfAbsent(p.getX() + " " + p.getY() + " " + p.getZ(), BlockArgumentParser.stringifyBlockState(is));
				war.world.setBlockState(p, (y < Waters.LEVEL ? Blocks.WATER : Blocks.AIR).getDefaultState(), FLAGS);
				n++;
			}
		}
		if (n > 12) for (ServerPlayerEntity p : war.world.getPlayers()) if (p.squaredDistanceTo(at) < 90 * 90) Net.sound(p, "creak2", at.add(fx * reach, 0, fz * reach), 4F, 0.8F);
	}


	/** Puts back what no ship is near any more. Once a second. */
	static void close(War war, List<Vec3d> ships) {
		if (war.save.sea.open.isEmpty()) return;
		for (Map.Entry<String, String> e : new ArrayList<>(war.save.sea.open.entrySet())) {
			String[] q = e.getKey().split(" ");
			BlockPos p = new BlockPos(Integer.parseInt(q[0]), Integer.parseInt(q[1]), Integer.parseInt(q[2]));
			if (!war.world.isChunkLoaded(p.getX() >> 4, p.getZ() >> 4)) continue;
			boolean near = false;
			for (Vec3d s : ships) near |= Math.hypot(s.x - p.getX(), s.z - p.getZ()) < CLEAR;
			if (near) continue;
			war.save.sea.open.remove(e.getKey());
			BlockState is = war.world.getBlockState(p);
			if (!is.isAir() && is.getFluidState().isEmpty()) continue; // somebody has put something else there
			try {
				war.world.setBlockState(p, BlockArgumentParser.block(Registries.BLOCK, e.getValue(), false).blockState(), FLAGS);
			} catch (CommandSyntaxException x) {
				war.world.setBlockState(p, Blocks.SPRUCE_PLANKS.getDefaultState(), FLAGS);
			}
		}
	}
}
