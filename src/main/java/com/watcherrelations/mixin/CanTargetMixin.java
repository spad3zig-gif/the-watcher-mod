package com.watcherrelations.mixin;

import com.watcherrelations.Relations;
import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Raiders pass over a friend when they look for somebody to go after, and carry on with their real enemies. */
@Mixin(LivingEntity.class)
public abstract class CanTargetMixin {
	@Inject(method = "canTarget(Lnet/minecraft/entity/LivingEntity;)Z", at = @At("HEAD"), cancellable = true)
	private void watcherRelations$canTarget(LivingEntity target, CallbackInfoReturnable<Boolean> cir) {
		if (Relations.leavesAlone((LivingEntity) (Object) this, target)) cir.setReturnValue(false);
	}
}
