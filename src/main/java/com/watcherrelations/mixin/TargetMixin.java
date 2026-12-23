package com.watcherrelations.mixin;

import com.watcherrelations.Relations;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Raiders and patrols are pointed straight at a player when they arrive. Not at a friend. */
@Mixin(MobEntity.class)
public abstract class TargetMixin {
	@Inject(method = "setTarget", at = @At("HEAD"), cancellable = true)
	private void watcherRelations$target(LivingEntity target, CallbackInfo ci) {
		if (target != null && Relations.leavesAlone((MobEntity) (Object) this, target)) ci.cancel();
	}
}
