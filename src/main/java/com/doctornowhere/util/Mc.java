package com.doctornowhere.util;

import net.minecraft.block.BlockState;
import net.minecraft.entity.Entity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/** Small world-query helpers shared by the creatures and the events. */
public final class Mc {
	private Mc() {}

	public static Vec3d pos(Entity e) {
		return new Vec3d(e.getX(), e.getY(), e.getZ());
	}

	public static ServerWorld world(ServerPlayerEntity p) {
		return (ServerWorld) p.getEntityWorld();
	}

	public static float yawTo(Vec3d from, Vec3d to) {
		return (float) Math.toDegrees(Math.atan2(to.z - from.z, to.x - from.x)) - 90F;
	}

	/** Horizontal point at a distance, measured relative to where the player is facing (0 = ahead, 180 = behind). */
	public static Vec3d around(ServerPlayerEntity p, double relativeAngle, double distance) {
		double a = Math.toRadians(p.getYaw() + relativeAngle);
		return new Vec3d(p.getX() - Math.sin(a) * distance, p.getY(), p.getZ() + Math.cos(a) * distance);
	}

	public static boolean isLookingAt(ServerPlayerEntity p, Entity e, double minDot) {
		Vec3d eye = p.getEyePos();
		Vec3d to = new Vec3d(e.getX(), e.getY() + (e instanceof com.doctornowhere.entity.WatcherEntity w ? w.creature.face() : e.getHeight() * 0.75), e.getZ());
		if (p.getRotationVec(1F).dotProduct(to.subtract(eye).normalize()) < minDot) return false;
		return clearLine(p, to);
	}

	public static boolean clearLine(ServerPlayerEntity p, Vec3d to) {
		return p.getEntityWorld().raycast(new RaycastContext(p.getEyePos(), to, RaycastContext.ShapeType.VISUAL, RaycastContext.FluidHandling.NONE, p)).getType() == HitResult.Type.MISS;
	}

	/** Whether anybody would see something appear here. */
	public static boolean watched(ServerWorld w, Vec3d at) {
		for (ServerPlayerEntity p : w.getPlayers()) {
			if (p.isSpectator() || p.squaredDistanceTo(at) > 120 * 120) continue;
			if (p.getRotationVec(1F).dotProduct(at.subtract(p.getEyePos()).normalize()) > 0.25 && clearLine(p, at)) return true;
		}
		return false;
	}

	public static boolean isOutside(ServerPlayerEntity p) {
		return p.getEntityWorld().isSkyVisible(p.getBlockPos());
	}

	/** Nearest standable spot to a point, searching a little up and down. Never loads chunks. */
	public static Optional<Vec3d> standNear(World world, Vec3d at, float height) {
		int x = MathHelper.floor(at.x);
		int z = MathHelper.floor(at.z);
		if (!world.isChunkLoaded(x >> 4, z >> 4)) return Optional.empty();
		int y0 = MathHelper.floor(at.y);
		for (int i = 0; i <= 24; i++) {
			int y = y0 + ((i & 1) == 0 ? i / 2 : -(i + 1) / 2);
			if (canStand(world, new BlockPos(x, y, z), height)) return Optional.of(new Vec3d(x + 0.5, y, z + 0.5));
		}
		return Optional.empty();
	}

	public static boolean canStand(World world, BlockPos feet, float height) {
		BlockPos below = feet.down();
		BlockState floor = world.getBlockState(below);
		if (!floor.isSolidBlock(world, below) || !floor.getFluidState().isEmpty()) return false;
		for (int i = 0; i < MathHelper.ceil(height); i++) {
			BlockPos p = feet.up(i);
			BlockState s = world.getBlockState(p);
			if (!s.getCollisionShape(world, p).isEmpty() || !s.getFluidState().isEmpty()) return false;
		}
		return true;
	}

	public static List<BlockPos> find(ServerPlayerEntity p, int radius, int vertical, Predicate<BlockState> test) {
		List<BlockPos> out = new ArrayList<>();
		World w = p.getEntityWorld();
		BlockPos c = p.getBlockPos();
		for (BlockPos b : BlockPos.iterateOutwards(c, radius, vertical, radius)) {
			if (w.isChunkLoaded(b.getX() >> 4, b.getZ() >> 4) && test.test(w.getBlockState(b))) out.add(b.toImmutable());
		}
		return out;
	}
}
