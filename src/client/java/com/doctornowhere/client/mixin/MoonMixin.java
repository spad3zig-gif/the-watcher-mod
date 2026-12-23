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

	@ModifyVariable(method = "renderMoon", at = @At("HEAD"), argsOnly = true, require = 0)
	private MatrixStack doctorNowhere$closer(MatrixStack matrices) {
		if (ClientWar.eye > 0.3F) {
			float s = 1 + 1.9F * ClientWar.eye;
			matrices.scale(s, 1, s);
		}
		return matrices;
	}
}
