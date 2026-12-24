package com.watcherbattles.mixin;

import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.war.Faction;
import com.watcherbattles.BattlesMod;
import com.watcherbattles.Drilled;
import com.watcherbattles.Hunters;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = SoldierEntity.class, remap = false)
public abstract class SoldierMixin implements Drilled {
	@Unique
	private Vec3d battles$station;
	@Unique
	private double battles$pace = 1;

	@Override
	public Vec3d battles$station() {
		return battles$station;
	}

	@Override
	public double battles$pace() {
		return battles$pace;
	}

	@Override
	public void battles$station(Vec3d at, double pace) {
		battles$station = at;
		battles$pace = pace;
	}

	/** Not only the ones that are already running at somebody: anything they can see that should not be there. */
	@Inject(method = "goodTarget", at = @At("HEAD"), cancellable = true, remap = false)
	private void battles$monsters(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
		if (BattlesMod.settings().soldiersHuntMonsters && e instanceof WatcherEntity m) cir.setReturnValue(((SoldierEntity) (Object) this).faction() != Faction.FORSAKEN && Hunters.real(m));
	}
}
