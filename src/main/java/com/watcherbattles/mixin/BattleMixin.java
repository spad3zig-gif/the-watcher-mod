package com.watcherbattles.mixin;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.watcherbattles.BattleView;
import com.watcherbattles.BattlesMod;
import com.watcherbattles.Fight;
import com.watcherbattles.Plan;
import com.doctornowhere.war.WarSave;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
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
	@Mutable
	private double from;
	@Shadow(remap = false)
	@Final
	@Mutable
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
	@Shadow(remap = false)
	@Final
	private double[] held;

	/** Decided once, when it starts. */
	@Unique
	private int battles$size;
	@Unique
	private int battles$turnout;
	@Unique
	private Fight battles$fight;
	/** Whether The Watcher itself is asking just now, or somebody has typed a command. */
	@Unique
	private boolean battles$ticking;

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
		battles$fight = Fight.begin(this);
	}

	@Unique
	private Plan battles$plan() {
		return battles$fight == null ? null : battles$fight.plan();
	}

	@Inject(method = "tick", at = @At("HEAD"), cancellable = true, remap = false)
	private void battles$before(CallbackInfo ci) {
		if (over || battles$fight == null) return;
		if (battles$fight.tick()) {
			ci.cancel(); // not until everybody is where they belong
			return;
		}
		battles$ticking = true;
		if (battles$fight.holds()) held[held.length - 1] = Math.min(held[held.length - 1], 0.9); // the hall does not go before the reserves do
	}

	@Inject(method = "tick", at = @At("RETURN"), remap = false)
	private void battles$after(CallbackInfo ci) {
		battles$ticking = false;
	}

	/** Ten minutes at the outside, says The Watcher. */
	@ModifyConstant(method = "tick", constant = @Constant(intValue = 12000), remap = false)
	private int battles$longest(int limit) {
		return battles$fight == null ? limit : battles$fight.longest();
	}

	@ModifyConstant(method = "tick", constant = @Constant(intValue = 500), remap = false)
	private int battles$tanks(int gap) {
		return battles$fight == null ? gap : battles$fight.vehicleGap();
	}

	@Redirect(method = "tick", at = @At(value = "FIELD", target = "Lcom/doctornowhere/war/WarSave$Person;faction:Ljava/lang/String;"), remap = false)
	private String battles$colours(WarSave.Person p) {
		return battles$fight == null ? p.faction : battles$fight.colours(p);
	}

	/** Without a plan, at least quickly enough to be there at the same time. The Watcher sends eight at a time. */
	@Inject(method = "tick", at = @At("TAIL"), remap = false)
	private void battles$more(CallbackInfo ci) {
		if (battles$plan() != null && battles$plan().leads() || over || left <= 0 || mine.isEmpty() || age % 40 != 0) return;
		int missing = battles$size - mine.size();
		if (missing >= Math.min(6, left)) wave(Math.min(Math.max(8, battles$size / 5), missing));
	}

	@Inject(method = "wave", at = @At("HEAD"), cancellable = true, remap = false)
	private void battles$wave(int n, CallbackInfo ci) {
		if (battles$plan() != null && battles$plan().leads()) ci.cancel(); // squads go when the whistle says so
	}

	/** Tanks and trucks come round the ends of the trenches. */
	@Inject(method = "edge", at = @At("HEAD"), cancellable = true, remap = false)
	private void battles$edge(double extra, CallbackInfoReturnable<Vec3d> cir) {
		if (battles$plan() == null || !battles$plan().leads()) return;
		Vec3d v = battles$plan().flank();
		if (v != null) cir.setReturnValue(v);
	}

	@Inject(method = "end", at = @At("HEAD"), cancellable = true, remap = false)
	private void battles$end(boolean won, CallbackInfo ci) {
		if (over || battles$fight == null) return;
		if (battles$ticking && battles$fight.holds()) ci.cancel(); // there is more to come, on one side or the other
		else battles$fight.end(won);
	}

	// The Watcher 0.16 has armies behind its battles. Older versions have neither of these methods, and that is all right.

	/** An army has been put behind this one: it still turns out as many as were asked for here. */
	@Inject(method = "take", at = @At("HEAD"), require = 0, expect = 0, remap = false)
	private void battles$armyBehind(CallbackInfo ci) {
		battles$turnout = total;
	}

	@Inject(method = "take", at = @At("RETURN"), require = 0, expect = 0, remap = false)
	private void battles$turnout(CallbackInfo ci) {
		if (battles$turnout > 0) total = left = battles$turnout;
	}

	/** Everybody has gone, and the rest of it is decided without anybody looking. */
	@Inject(method = "suspend", at = @At("HEAD"), require = 0, expect = 0, remap = false)
	private void battles$alone(CallbackInfo ci) {
		if (battles$fight != null) battles$fight.end(false);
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
	public void battles$from(double angle) {
		from = angle;
		landed = true; // wherever there is a trench there is ground to drive on
		if (points.size() > 1) points.set(0, new Vec3d(site.x() + Math.cos(angle) * (site.size().radius - 9), points.get(0).y, site.z() + Math.sin(angle) * (site.size().radius - 9))); // the gate they will be at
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
	public double[] battles$held() {
		return held;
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

	@Override
	public void battles$draft(int n) {
		left += n;
	}

	@Override
	public boolean battles$dry() {
		return landed;
	}
}
