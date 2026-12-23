package com.doctornowhere.client.mixin;

import com.doctornowhere.client.world.ClientWar;
import net.minecraft.client.render.SkyRendering;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.world.MoonPhase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** The new moon is drawn as an eye. On an ordinary new moon you get the thinnest crescent; on some nights you get the eye. */
@Mixin(SkyRendering.class)
public abstract class MoonMixin {
	@ModifyVariable(method = "renderMoon", at = @At("HEAD"), argsOnly = true, require = 0)
	private MoonPhase doctorNowhere$phase(MoonPhase phase) {
		return ClientWar.eye > 0.3F ? MoonPhase.NEW_MOON : phase == MoonPhase.NEW_MOON ? MoonPhase.WAXING_CRESCENT : phase;
	}

	/** The sky above goes the way the air has gone. */
	@ModifyVariable(method = "renderTopSky", at = @At("HEAD"), argsOnly = true, require = 0)
	private int doctorNowhere$dull(int color) {
		float light = ((color >> 16 & 255) + (color >> 8 & 255) + (color & 255)) / 3F;
		color = mix(color, light * 0.56F, light * 0.48F, light * 0.41F, ClientWar.smoke * 0.75F);
		color = mix(color, light * 0.58F, light * 0.54F, light * 0.50F, ClientWar.ash * 0.95F);
		color = mix(color, light * 0.12F, light * 0.11F, light * 0.14F, ClientWar.black * 0.95F);
		color = mix(color, light * 0.82F, light * 0.84F, light * 0.86F, ClientWar.fog * 0.95F);
		color = mix(color, light * 0.94F, light * 0.96F, light, ClientWar.snow * 0.9F);
		return mix(color, 14, 1, 2, ClientWar.eye * 0.6F);
	}

	private static int mix(int c, float r, float g, float b, float k) {
		int x = (int) ((c >> 16 & 255) + (r - (c >> 16 & 255)) * k), y = (int) ((c >> 8 & 255) + (g - (c >> 8 & 255)) * k), z = (int) ((c & 255) + (b - (c & 255)) * k);
		return c & 0xFF000000 | Math.max(0, Math.min(255, x)) << 16 | Math.max(0, Math.min(255, y)) << 8 | Math.max(0, Math.min(255, z));
	}

	@ModifyVariable(method = "renderMoon", at = @At("HEAD"), argsOnly = true, require = 0)
	private MatrixStack doctorNowhere$closer(MatrixStack matrices) {
		if (ClientWar.eye > 0.3F) {
			float s = 1 + 1.9F * ClientWar.eye;
			matrices.scale(s, 1, s);
		}
		return matrices;
	}
}
