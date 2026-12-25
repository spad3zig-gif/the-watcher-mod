package com.doctornowhere.client.mixin;

import com.doctornowhere.item.GunItem;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Aiming brings things closer, and a scope far closer. If another mod is in the way it simply does not zoom. */
@Mixin(AbstractClientPlayerEntity.class)
public abstract class ScopeMixin {
	@Inject(method = "getFovMultiplier", at = @At("RETURN"), cancellable = true, require = 0)
	private void doctorNowhere$scope(boolean firstPerson, float effectScale, CallbackInfoReturnable<Float> cir) {
		if (!firstPerson || !((Object) this instanceof net.minecraft.client.network.ClientPlayerEntity p) || !com.doctornowhere.client.gun.GunView.holds(p)) return;
		float a = com.doctornowhere.client.gun.GunView.aim(1);
		cir.setReturnValue(cir.getReturnValueF() * (GunItem.glass(p.getMainHandStack()) ? a > 0.93F && GunItem.aiming(p) ? 0.2F : 1 - 0.1F * a : 1 - 0.26F * a));
	}
}
