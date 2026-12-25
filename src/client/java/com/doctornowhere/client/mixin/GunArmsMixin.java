package com.doctornowhere.client.mixin;

import com.doctornowhere.client.gun.GunHold;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The arms of somebody who holds a gun. */
@Mixin(PlayerEntityModel.class)
public abstract class GunArmsMixin {
	@Inject(method = "setAngles(Lnet/minecraft/client/render/entity/state/PlayerEntityRenderState;)V", at = @At("TAIL"), require = 0)
	private void doctorNowhere$hold(PlayerEntityRenderState state, CallbackInfo ci) {
		GunHold.pose((BipedEntityModel<?>) (Object) this, state);
	}
}
