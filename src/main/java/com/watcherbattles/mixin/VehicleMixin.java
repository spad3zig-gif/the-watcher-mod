package com.watcherbattles.mixin;

import com.doctornowhere.entity.VehicleEntity;
import com.watcherbattles.Fight;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.server.world.ServerWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The same for their tanks. */
@Mixin(VehicleEntity.class)
public abstract class VehicleMixin {
	@Inject(method = "damage", at = @At("HEAD"), cancellable = true)
	private void battles$spare(ServerWorld w, DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
		VehicleEntity me = (VehicleEntity) (Object) this;
		if (Fight.spared(me.site, me.attacker, me.faction(), source)) cir.setReturnValue(false);
	}
}
