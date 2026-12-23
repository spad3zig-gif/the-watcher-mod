package com.doctornowhere.client.mixin;

import net.minecraft.client.render.GameRenderer;
import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The potion lifts the dark a little. It does not take it away. */
@Mixin(GameRenderer.class)
public abstract class NightVisionMixin {
	@Inject(method = "getNightVisionStrength", at = @At("RETURN"), cancellable = true, require = 0)
	private static void doctorNowhere$dim(LivingEntity entity, float tick, CallbackInfoReturnable<Float> cir) {
		cir.setReturnValue(cir.getReturnValueF() * 0.22F);
	}
}
