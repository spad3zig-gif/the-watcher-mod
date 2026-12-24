package com.doctornowhere.entity;

import net.minecraft.block.BlockState;
import net.minecraft.entity.ai.control.MoveControl;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.shape.VoxelShape;

/** Moves something heavy: it has to get going, it has to slow down, and it cannot turn on the spot while it runs. Speeds here are blocks a tick. */
final class BeastMoves extends MoveControl {
	private final WatcherEntity me;
	/** How fast it is going, forward. */
	float going;

	BeastMoves(WatcherEntity me) {
		super(me);
		this.me = me;
	}

	@Override
	public void tick() {
		if (!me.real()) {
			super.tick();
			return;
		}
		Nature n = me.nature();
		float want = 0;
		if (state == State.MOVE_TO || state == State.JUMPING) {
			double dx = targetX - me.getX(), dz = targetZ - me.getZ(), dy = targetY - me.getY(), flat = dx * dx + dz * dz;
			if (state == State.JUMPING && !me.isOnGround()) want = going;
			else {
				state = State.WAIT;
				if (flat + dy * dy > 2.5E-7) {
					float to = (float) (MathHelper.atan2(dz, dx) * MathHelper.DEGREES_PER_RADIAN) - 90F, off = Math.abs(MathHelper.wrapDegrees(to - me.getYaw()));
					float fast = MathHelper.clamp(going / n.run(), 0, 1);
					me.setYaw(wrapDegrees(me.getYaw(), to, n.turn() * (1 - 0.5F * fast)));
					// too sharp for this speed: slow down for it, as anything with weight does
					want = (float) speed * (off > 110 ? 0.05F : off > 60 ? 0.40F : off > 30 ? 0.75F : 1);
					BlockPos at = me.getBlockPos();
					BlockState s = me.getEntityWorld().getBlockState(at);
					VoxelShape shape = s.getCollisionShape(me.getEntityWorld(), at);
					if (dy > me.getStepHeight() && flat < Math.max(1.0F, me.getWidth()) || !shape.isEmpty() && me.getY() < shape.getMax(net.minecraft.util.math.Direction.Axis.Y) + at.getY() && !s.isIn(BlockTags.DOORS) && !s.isIn(BlockTags.FENCES)) {
						me.getJumpControl().setActive();
						state = State.JUMPING;
					}
				}
			}
		}
		going = going < want ? Math.min(want, going + n.accel()) : Math.max(want, going - n.accel() * 1.7F - 0.004F);
		// the game multiplies this with itself and with the grip of the ground: this gives the speed that was asked for
		me.setMovementSpeed(going < 0.004F ? 0 : MathHelper.sqrt(going / 2.16F));
	}
}
