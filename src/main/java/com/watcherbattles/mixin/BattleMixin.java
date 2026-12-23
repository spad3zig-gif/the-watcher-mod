package com.watcherbattles.mixin;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.watcherbattles.BattlesMod;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Set;
import java.util.UUID;

/** Everybody who was promised turns up, and quickly enough to be there at the same time. */
@Mixin(targets = "com.doctornowhere.war.Battle", remap = false)
public abstract class BattleMixin {
	@Shadow(remap = false)
	@Final
	public WarMap.Site site;
	@Shadow(remap = false)
	@Final
	private Set<UUID> mine;
	@Shadow(remap = false)
	private int age, left, total, vehicles;
	@Shadow(remap = false)
	private boolean over;

	/** Decided once, when it starts. */
	@Unique
	private int watcherBattles$size;

	@Shadow(remap = false)
	private void wave(int n) { }

	@Redirect(method = {"<init>", "tick"}, at = @At(value = "FIELD", target = "Lcom/doctornowhere/config/DnConfig$War;armySize:I"), remap = false)
	private int watcherBattles$army(DnConfig.War war) {
		return BattlesMod.size();
	}

	@Inject(method = "<init>", at = @At("RETURN"), remap = false)
	private void watcherBattles$begin(War war, WarMap.Site at, Faction attacker, CallbackInfo ci) {
		int n = BattlesMod.size();
		watcherBattles$size = at.size() == WarMap.Size.VILLAGE ? Math.min(16, Math.max(5, n / 3)) : n; // a village is a handful of people with pistols
		if (at.size() == WarMap.Size.VILLAGE) total = left = watcherBattles$size;
		else vehicles = Math.min(9, Math.max(vehicles, 2 + n / 12));
	}

	/** The Watcher sends eight at a time, which would take all day. */
	@Inject(method = "tick", at = @At("TAIL"), remap = false)
	private void watcherBattles$more(CallbackInfo ci) {
		if (over || left <= 0 || mine.isEmpty() || age % 40 != 0) return; // it sends the first ones itself
		int missing = watcherBattles$size - mine.size();
		if (missing >= Math.min(6, left)) wave(Math.min(Math.max(8, watcherBattles$size / 5), missing));
	}
}
