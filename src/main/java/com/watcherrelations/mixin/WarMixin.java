package com.watcherrelations.mixin;

import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import com.watcherrelations.Relations;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The war asks here first whether an admin has already decided. */
@Mixin(value = War.class, remap = false)
public abstract class WarMixin {
	@Inject(method = "unwelcome", at = @At("HEAD"), cancellable = true, remap = false)
	private void watcherRelations$shoots(Faction f, ServerPlayerEntity p, boolean attacking, boolean close, CallbackInfoReturnable<Boolean> cir) {
		Boolean b = Relations.shoots(p, f);
		if (b != null) cir.setReturnValue(b);
	}

	@Inject(method = "hostile", at = @At("HEAD"), cancellable = true, remap = false)
	private void watcherRelations$hostile(ServerPlayerEntity p, Faction f, CallbackInfoReturnable<Boolean> cir) {
		Boolean b = Relations.shoots(p, f);
		if (b != null) cir.setReturnValue(b);
	}
}
