package com.doctornowhere.client.mixin;

import com.doctornowhere.client.gun.GunView;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** With a gun in the hand the left button is its trigger, and neither hits people nor breaks blocks. */
@Mixin(MinecraftClient.class)
public abstract class GunKeysMixin {
	@Inject(method = "doAttack", at = @At("HEAD"), cancellable = true, require = 0)
	private void doctorNowhere$trigger(CallbackInfoReturnable<Boolean> cir) {
		if (!GunView.holds(((MinecraftClient) (Object) this).player)) return;
		GunView.pulled();
		cir.setReturnValue(false);
	}

	@Inject(method = "handleBlockBreaking", at = @At("HEAD"), cancellable = true, require = 0)
	private void doctorNowhere$dig(boolean breaking, CallbackInfo ci) {
		if (GunView.holds(((MinecraftClient) (Object) this).player)) ci.cancel();
	}
}
