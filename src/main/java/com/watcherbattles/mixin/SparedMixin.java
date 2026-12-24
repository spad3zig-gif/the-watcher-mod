package com.watcherbattles.mixin;

import com.doctornowhere.entity.SoldierEntity;
import com.watcherbattles.Fight;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.server.world.ServerWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Nobody shoots the people they said they would stand beside, on purpose or not. */
@Mixin(SoldierEntity.class)
public abstract class SparedMixin {
	@Inject(method = "damage", at = @At("HEAD"), cancellable = true)
	private void battles$spare(ServerWorld w, DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
		SoldierEntity me = (SoldierEntity) (Object) this;
		if (Fight.spared(me.site, me.attacker, me.faction(), source)) cir.setReturnValue(false);
	}
}
