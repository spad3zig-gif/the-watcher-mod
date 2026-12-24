package com.watcherbattles.mixin;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.watcherbattles.BattleView;
import com.watcherbattles.BattlesMod;
import com.watcherbattles.Plan;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Everybody who was promised turns up, and they come with a plan. */
@Mixin(targets = "com.doctornowhere.war.Battle", remap = false)
public abstract class BattleMixin implements BattleView {
	@Shadow(remap = false)
	@Final
	private War war;
	@Shadow(remap = false)
	@Final
	private ServerWorld w;
	@Shadow(remap = false)
	@Final
	public WarMap.Site site;
	@Shadow(remap = false)
	@Final
	public Faction attacker;
	@Shadow(remap = false)
	@Final
	public Faction defender;
	@Shadow(remap = false)
	@Final
	private Set<UUID> mine;
	@Shadow(remap = false)
	@Final
	private List<Vec3d> points;
	@Shadow(remap = false)
	@Final
	private double from;
	@Shadow(remap = false)
	@Final
	private boolean landed;
	@Shadow(remap = false)
	private int age;
	@Shadow(remap = false)
	private int left;
	@Shadow(remap = false)
	private int total;
	@Shadow(remap = false)
	private int vehicles;
	@Shadow(remap = false)
	private int joined;
	@Shadow(remap = false)
	private boolean over;

	/** Decided once, when it starts. */
	@Unique
	private int battles$size;
	@Unique
	private Plan battles$plan;

	@Shadow(remap = false)
	private void wave(int n) { }

	@Redirect(method = {"<init>", "tick"}, at = @At(value = "FIELD", target = "Lcom/doctornowhere/config/DnConfig$War;armySize:I"), remap = false)
	private int battles$army(DnConfig.War war) {
		return BattlesMod.size();
	}

	@Inject(method = "<init>", at = @At("RETURN"), remap = false)
	private void battles$begin(War war, WarMap.Site at, Faction attacker, CallbackInfo ci) {
		int n = BattlesMod.size();
		boolean village = at.size() == WarMap.Size.VILLAGE; // a handful of people with pistols
		battles$size = village ? Math.min(16, Math.max(5, n / 3)) : n;
		if (village) total = left = battles$size;
		else vehicles = Math.min(9, Math.max(vehicles, 2 + n / 12));
		if (landed) battles$plan = Plan.make(this);
	}

	@Inject(method = "tick", at = @At("HEAD"), remap = false)
	private void battles$plan(CallbackInfo ci) {
		if (!over && battles$plan != null) battles$plan.tick();
	}

	/** Without a plan, at least quickly enough to be there at the same time. The Watcher sends eight at a time. */
	@Inject(method = "tick", at = @At("TAIL"), remap = false)
	private void battles$more(CallbackInfo ci) {
		if (battles$plan != null && battles$plan.leads() || over || left <= 0 || mine.isEmpty() || age % 40 != 0) return;
		int missing = battles$size - mine.size();
		if (missing >= Math.min(6, left)) wave(Math.min(Math.max(8, battles$size / 5), missing));
	}

	@Inject(method = "wave", at = @At("HEAD"), cancellable = true, remap = false)
	private void battles$wave(int n, CallbackInfo ci) {
		if (battles$plan != null && battles$plan.leads()) ci.cancel(); // squads go when the whistle says so
	}

	/** Tanks and trucks come round the ends of the trenches. */
	@Inject(method = "edge", at = @At("HEAD"), cancellable = true, remap = false)
	private void battles$edge(double extra, CallbackInfoReturnable<Vec3d> cir) {
		if (battles$plan == null || !battles$plan.leads()) return;
		Vec3d v = battles$plan.flank();
		if (v != null) cir.setReturnValue(v);
	}

	@Inject(method = "end", at = @At("HEAD"), remap = false)
	private void battles$end(boolean won, CallbackInfo ci) {
		if (!over && battles$plan != null) battles$plan.end(won);
	}

	@Override
	public War battles$war() {
		return war;
	}

	@Override
	public ServerWorld battles$world() {
		return w;
	}

	@Override
	public WarMap.Site battles$site() {
		return site;
	}

	@Override
	public Faction battles$attacker() {
		return attacker;
	}

	@Override
	public Faction battles$defender() {
		return defender;
	}

	@Override
	public double battles$from() {
		return from;
	}

	@Override
	public int battles$age() {
		return age;
	}

	@Override
	public int battles$left() {
		return left;
	}

	@Override
	public Set<UUID> battles$mine() {
		return mine;
	}

	@Override
	public List<Vec3d> battles$points() {
		return points;
	}

	@Override
	public int battles$size() {
		return battles$size;
	}

	@Override
	public void battles$enlist(SoldierEntity s) {
		s.attacker = true;
		mine.add(s.getUuid());
		left--;
		joined++;
	}
}
