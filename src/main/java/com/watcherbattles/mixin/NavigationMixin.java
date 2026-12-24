package com.watcherbattles.mixin;

import com.watcherbattles.Drilled;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ai.pathing.EntityNavigation;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Wherever somebody in the line was about to wander off to, they go to their place in it instead. */
@Mixin(EntityNavigation.class)
public abstract class NavigationMixin {
	@Shadow
	@Final
	protected MobEntity entity;
	@Unique
	private boolean battles$going;

	@Shadow
	public abstract boolean startMovingTo(double x, double y, double z, double speed);

	@Inject(method = "startMovingTo(DDDD)Z", at = @At("HEAD"), cancellable = true)
	private void battles$place(double x, double y, double z, double speed, CallbackInfoReturnable<Boolean> cir) {
		battles$hold(cir);
	}

	@Inject(method = "startMovingTo(Lnet/minecraft/entity/Entity;D)Z", at = @At("HEAD"), cancellable = true)
	private void battles$place(Entity to, double speed, CallbackInfoReturnable<Boolean> cir) {
		battles$hold(cir);
	}

	@Unique
	private void battles$hold(CallbackInfoReturnable<Boolean> cir) {
		if (battles$going || !(entity instanceof Drilled d) || d.battles$station() == null) return;
		Vec3d s = d.battles$station();
		double dx = s.x - entity.getX(), dz = s.z - entity.getZ();
		if (dx * dx + dz * dz < 0.5 && Math.abs(s.y - entity.getY()) < 1.3) {
			cir.setReturnValue(true);
			return;
		}
		battles$going = true;
		try {
			cir.setReturnValue(startMovingTo(s.x, s.y, s.z, d.battles$pace()));
		} finally {
			battles$going = false;
		}
	}
}
