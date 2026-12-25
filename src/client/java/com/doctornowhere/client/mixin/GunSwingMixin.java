package com.doctornowhere.client.mixin;

import com.doctornowhere.client.gun.GunView;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.util.Hand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Opening a door swings the hand, and the server takes that for the trigger: so with a gun in it, it does not. */
@Mixin(ClientPlayerEntity.class)
public abstract class GunSwingMixin {
	@Inject(method = "swingHand", at = @At("HEAD"), cancellable = true, require = 0)
	private void doctorNowhere$swing(Hand hand, CallbackInfo ci) {
		if (hand == Hand.MAIN_HAND && GunView.holds((ClientPlayerEntity) (Object) this)) ci.cancel();
	}
}
