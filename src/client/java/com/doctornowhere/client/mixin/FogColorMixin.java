package com.doctornowhere.client.mixin;

import com.doctornowhere.client.world.ClientWar;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.fog.FogRenderer;
import net.minecraft.client.world.ClientWorld;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Ash is grey, the rain is nearly black, and when the eye is open everything is a little red. */
@Mixin(FogRenderer.class)
public abstract class FogColorMixin {
	@Inject(method = "getFogColor", at = @At("RETURN"), require = 0)
	private void doctorNowhere$tint(Camera camera, float tick, ClientWorld world, int viewDistance, float skyDarkness, CallbackInfoReturnable<Vector4f> cir) {
		Vector4f c = cir.getReturnValue();
		if (c == null) return;
		float light = (c.x + c.y + c.z) / 3;
		mix(c, light * 0.58F, light * 0.5F, light * 0.43F, ClientWar.smoke * 0.72F);
		mix(c, light * 0.62F, light * 0.58F, light * 0.54F, ClientWar.ash * 0.9F);
		mix(c, light * 0.16F, light * 0.15F, light * 0.18F, ClientWar.black * 0.9F);
		mix(c, light * 0.8F, light * 0.82F, light * 0.84F, ClientWar.fog * 0.8F);
		mix(c, light * 0.95F, light * 0.97F, light, ClientWar.snow * 0.8F);
		mix(c, 0.10F, 0.012F, 0.014F, ClientWar.eye * 0.7F);
	}

	// The last stop before the numbers go to the graphics card, so a mod that takes fog away does not take the weather away.
	@ModifyVariable(method = "applyFog(Ljava/nio/ByteBuffer;ILorg/joml/Vector4f;FFFFFF)V", at = @At("HEAD"), ordinal = 0, argsOnly = true, require = 0)
	private float doctorNowhere$start(float start) {
		return ClientWar.sight() > 300 ? start : Math.min(start, ClientWar.sight() * 0.05F);
	}

	@ModifyVariable(method = "applyFog(Ljava/nio/ByteBuffer;ILorg/joml/Vector4f;FFFFFF)V", at = @At("HEAD"), ordinal = 1, argsOnly = true, require = 0)
	private float doctorNowhere$end(float end) {
		return ClientWar.sight() > 300 ? end : Math.min(end, ClientWar.sight());
	}

	@ModifyVariable(method = "applyFog(Ljava/nio/ByteBuffer;ILorg/joml/Vector4f;FFFFFF)V", at = @At("HEAD"), ordinal = 4, argsOnly = true, require = 0)
	private float doctorNowhere$sky(float end) {
		return ClientWar.sight() > 300 ? end : Math.min(end, ClientWar.sight() * 1.2F);
	}

	private static void mix(Vector4f c, float r, float g, float b, float k) {
		c.x += (r - c.x) * k;
		c.y += (g - c.y) * k;
		c.z += (b - c.z) * k;
	}
}
