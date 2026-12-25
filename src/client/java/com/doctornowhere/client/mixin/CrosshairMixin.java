package com.doctornowhere.client.mixin;

import com.doctornowhere.client.gun.GunView;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** You aim with the sights of a gun, not with a cross in the air. */
@Mixin(InGameHud.class)
public abstract class CrosshairMixin {
	@Inject(method = "renderCrosshair", at = @At("HEAD"), cancellable = true, require = 0)
	private void doctorNowhere$cross(DrawContext context, RenderTickCounter tick, CallbackInfo ci) {
		if (GunView.holds(MinecraftClient.getInstance().player)) ci.cancel();
	}
}
