package com.doctornowhere.client.mixin;

import com.doctornowhere.client.world.ClientWar;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.render.fog.AtmosphericFogModifier;
import net.minecraft.client.render.fog.FogData;
import net.minecraft.client.world.ClientWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The weather closes in. Never a setting: everybody sees equally little. */
@Mixin(AtmosphericFogModifier.class)
public abstract class FogMixin {
	@Inject(method = "applyStartEndModifier", at = @At("TAIL"), require = 0)
	private void doctorNowhere$weather(FogData data, Camera camera, ClientWorld world, float viewDistance, RenderTickCounter counter, CallbackInfo ci) {
		float k = Math.max(ClientWar.fog, Math.max(ClientWar.ash * 0.75F, Math.max(ClientWar.snow * 0.8F, ClientWar.black * 0.6F)));
		if (k < 0.01F) return;
		float end = 30 + (1 - k) * 260;
		data.environmentalStart = Math.min(data.environmentalStart, end * 0.05F);
		data.environmentalEnd = Math.min(data.environmentalEnd, end);
		data.skyEnd = Math.min(data.skyEnd, end * 1.2F);
		data.cloudEnd = Math.min(data.cloudEnd, end * 1.2F);
	}
}
