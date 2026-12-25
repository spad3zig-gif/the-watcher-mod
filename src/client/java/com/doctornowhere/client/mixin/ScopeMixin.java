package com.doctornowhere.client.mixin;

import com.doctornowhere.item.GunItem;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Crouching with the sniper zooms in. If another mod is in the way it simply does not zoom. */
@Mixin(AbstractClientPlayerEntity.class)
public abstract class ScopeMixin {
	@Inject(method = "getFovMultiplier", at = @At("RETURN"), cancellable = true, require = 0)
	private void doctorNowhere$scope(boolean firstPerson, float effectScale, CallbackInfoReturnable<Float> cir) {
		if (firstPerson && GunItem.scoped((AbstractClientPlayerEntity) (Object) this)) cir.setReturnValue(cir.getReturnValueF() * 0.2F);
	}
}
