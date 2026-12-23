package com.doctornowhere.client.mixin;

import com.doctornowhere.client.render.Lens;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** World and hand are drawn; hearts and hotbar are not. */
@Mixin(value = GameRenderer.class, priority = 2000)
public abstract class FilmMixin {
	@Inject(method = "renderWorld", at = @At("RETURN"), require = 0)
	private void doctorNowhere$film(RenderTickCounter counter, CallbackInfo ci) {
		Lens.film();
	}
}
