package com.watcherbattles.mixin;

import com.doctornowhere.survival.Survival;
import com.watcherbattles.Fight;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Five seconds is for people who are alone. In a battle there is an army that might come. */
@Mixin(value = Survival.class, remap = false)
public abstract class SurvivalMixin {
	@ModifyConstant(method = "goDown", constant = @Constant(intValue = 100), remap = false)
	private static int battles$longer(int ticks, ServerPlayerEntity p, DamageSource source) {
		return Fight.helped(p) ? 45 * 20 : ticks;
	}

	@ModifyConstant(method = "goDown", constant = @Constant(stringValue = "You are down. Nobody is coming."), remap = false)
	private static String battles$hope(String said, ServerPlayerEntity p, DamageSource source) {
		return Fight.helped(p) ? "You are down. Hold on." : said;
	}
}
