package com.watcherbattles.mixin;

import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.war.Faction;
import com.watcherbattles.BattlesMod;
import com.watcherbattles.Drilled;
import com.watcherbattles.Fight;
import com.watcherbattles.Hunters;
import net.minecraft.entity.LivingEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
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

	@Shadow(remap = false)
	private void goDown(int bleed) { }

	@Override
	public void battles$down() {
		goDown(20 * 40);
	}

	/** Not only the monsters that are already running at somebody, and not the wounded: they have stopped being a danger. */
	@Inject(method = "goodTarget", at = @At("HEAD"), cancellable = true, remap = false)
	private void battles$targets(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
		SoldierEntity me = (SoldierEntity) (Object) this;
		if (BattlesMod.settings().soldiersHuntMonsters && e instanceof WatcherEntity m) cir.setReturnValue(me.faction() != Faction.FORSAKEN && Hunters.real(m));
		else if (BattlesMod.settings().soldiersRevive && e instanceof SoldierEntity s && s.stance() == SoldierEntity.DOWN) cir.setReturnValue(false);
	}

	/** In a battle it matters which side a player is on, and nothing else. */
	@Inject(method = "hates", at = @At("HEAD"), cancellable = true, remap = false)
	private void battles$sides(ServerPlayerEntity p, CallbackInfoReturnable<Boolean> cir) {
		SoldierEntity me = (SoldierEntity) (Object) this;
		Boolean b = Fight.hates(me.site, me.attacker, me.faction(), me.role().fights, p);
		if (b != null) cir.setReturnValue(b);
	}
}
