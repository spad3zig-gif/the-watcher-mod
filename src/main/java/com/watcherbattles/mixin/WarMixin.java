package com.watcherbattles.mixin;

import com.doctornowhere.entity.VehicleEntity;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.watcherbattles.BattlesMod;
import com.watcherbattles.Fight;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The town has as many to hold it as come to take it, less whatever it has lost lately. */
@Mixin(value = War.class, remap = false)
public abstract class WarMixin {
	@Shadow(remap = false)
	public abstract com.doctornowhere.war.WarSave.Town town(WarMap.Site s);

	@Inject(method = "soldiersFor", at = @At("HEAD"), cancellable = true, remap = false)
	private void watcherBattles$soldiers(WarMap.Site s, CallbackInfoReturnable<Integer> cir) {
		int n = s.size() == WarMap.Size.VILLAGE ? Math.min(12, Math.max(4, BattlesMod.size() / 5)) : BattlesMod.size();
		cir.setReturnValue((int) Math.round(n * Math.max(0.35, town(s).strength / 100)));
	}

	@Inject(method = "angryVehicle", at = @At("HEAD"), cancellable = true, remap = false)
	private static void watcherBattles$sides(VehicleEntity v, ServerPlayerEntity p, CallbackInfoReturnable<Boolean> cir) {
		Boolean b = Fight.hates(v.site, v.attacker, v.faction(), true, p);
		if (b != null) cir.setReturnValue(b);
	}
}
