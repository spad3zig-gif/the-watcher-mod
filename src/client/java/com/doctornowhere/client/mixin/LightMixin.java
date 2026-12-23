package com.doctornowhere.client.mixin;

import com.doctornowhere.client.render.Lens;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.render.LightmapTextureManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The dark is part of the game. Whatever the brightness is set to, the light is written over again last. */
@Mixin(value = LightmapTextureManager.class, priority = 2000)
public abstract class LightMixin {
	@Shadow
	@Final
	private GpuTextureView glTextureView;

	@Inject(method = "update", at = @At("TAIL"))
	private void doctorNowhere$light(float tick, CallbackInfo ci) {
		Lens.light(glTextureView, tick);
	}
}
