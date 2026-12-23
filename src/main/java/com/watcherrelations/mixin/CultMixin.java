package com.watcherrelations.mixin;

import com.doctornowhere.survival.Cult;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import com.watcherrelations.Relations;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The cult does not come for a friend in the night. */
@Mixin(value = Cult.class, remap = false)
public abstract class CultMixin {
	@Inject(method = "marksAtHome", at = @At("HEAD"), cancellable = true, remap = false)
	private static void watcherRelations$marks(ServerPlayerEntity p, War war, CallbackInfoReturnable<Boolean> cir) {
		if (Boolean.FALSE.equals(Relations.shoots(p, Faction.FORSAKEN))) cir.setReturnValue(false);
	}

	@Inject(method = "slept", at = @At("HEAD"), cancellable = true, remap = false)
	private static void watcherRelations$slept(ServerPlayerEntity p, CallbackInfo ci) {
		if (Boolean.FALSE.equals(Relations.shoots(p, Faction.FORSAKEN))) ci.cancel();
	}
}
