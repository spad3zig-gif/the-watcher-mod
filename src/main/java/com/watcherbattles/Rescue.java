package com.watcherbattles;

import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.SoldierEntity.Role;
import com.doctornowhere.survival.Injuries;
import com.doctornowhere.survival.Survival;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Ballistics;
import com.doctornowhere.war.War;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;

/** Somebody always goes back for the ones on the ground: whoever is nearest, and a medic from further off and faster. */
final class Rescue {
	private static final class Job {
		SoldierEntity by;
		LivingEntity who;
		Vec3d station;
		double pace;
		int ticks, age;
	}

	private final Fight fight;
	private final List<Job> jobs = new ArrayList<>();
	int saved;

	Rescue(Fight fight) {
		this.fight = fight;
	}

	boolean busy(SoldierEntity s) {
		for (Job j : jobs) if (j.by == s) return true;
		return false;
	}

	private boolean attended(LivingEntity e) {
		for (Job j : jobs) if (j.who == e) return true;
		return false;
	}

	private static boolean down(LivingEntity e) {
		return e.isAlive() && !e.isRemoved() && (e instanceof SoldierEntity s ? s.stance() == SoldierEntity.DOWN && (s.limbs() & (SoldierEntity.RIGHT_LEG | SoldierEntity.LEFT_LEG)) == 0 : e instanceof ServerPlayerEntity p && Survival.isDown(p) && !p.hasVehicle());
	}

	/** Not everybody who is hit that hard is dead. @return whether this one is only on the ground */
	static boolean lives(SoldierEntity s, DamageSource source) {
		if (!BattlesMod.settings().soldiersRevive || Fight.at(s.site) == null || !s.role().fights || s.stance() == SoldierEntity.DOWN || s.stance() == SoldierEntity.SURRENDER || s.limbs() != 0 || source.isOf(Ballistics.BLED) || s.getRandom().nextInt(100) >= 40) return false;
		s.setHealth(3F);
		Squad.drill(s).battles$down();
		return true;
	}

	/** Every ten ticks. */
	void tick() {
		for (Job j : List.copyOf(jobs)) work(j);
		List<SoldierEntity> able = new ArrayList<>(), hurt = new ArrayList<>();
		for (LivingEntity e : War.combatants(fight.w)) if (e instanceof SoldierEntity s && s.isAlive() && s.site == fight.site.id() && s.role().fights) {
			if (down(s)) hurt.add(s);
			else if ((s.stance() == SoldierEntity.NORMAL || s.stance() == SoldierEntity.AIMING) && !s.isStunned() && !s.hasVehicle() && s.limbs() == 0 && !busy(s)) able.add(s);
		}
		for (ServerPlayerEntity p : fight.audience()) if (down(p) && !attended(p)) {
			boolean attack = fight.side(p) == Fight.Side.ATTACK;
			SoldierEntity s = nearest(able, p, attack, 60);
			if (s == null) continue;
			start(s, p);
			able.remove(s);
			p.sendMessage(net.minecraft.text.Text.literal("Somebody is coming for you.").formatted(net.minecraft.util.Formatting.GRAY), true);
		}
		int most = Math.max(2, fight.b.battles$size() / 6);
		for (SoldierEntity h : hurt) {
			if (jobs.size() >= most * 2) break;
			if (attended(h)) continue;
			SoldierEntity s = nearest(able, h, h.attacker, 18);
			if (s == null) continue;
			start(s, h);
			able.remove(s);
		}
	}

	private SoldierEntity nearest(List<SoldierEntity> able, LivingEntity who, boolean attacker, double reach) {
		SoldierEntity best = null;
		double least = reach;
		for (SoldierEntity s : able) {
			if (s.attacker != attacker || !attacker && s.faction() != fight.us || s == who) continue;
			double d = s.distanceTo(who) * (s.role() == Role.MEDIC ? 0.45 : 1) + (s.getTarget() != null && s.distanceTo(s.getTarget()) < 7 ? 12 : 0);
			if (d < least) {
				least = d;
				best = s;
			}
		}
		return best;
	}

	private void start(SoldierEntity by, LivingEntity who) {
		Job j = new Job();
		j.by = by;
		j.who = who;
		j.station = Squad.drill(by).battles$station();
		j.pace = Squad.drill(by).battles$pace();
		jobs.add(j);
	}

	private void work(Job j) {
		j.age += 10;
		if (!down(j.who) || !j.by.isAlive() || j.by.stance() == SoldierEntity.DOWN || j.by.stance() == SoldierEntity.SURRENDER || j.age > 700) {
			finish(j);
			return;
		}
		Vec3d at = Mc.pos(j.who);
		if (j.by.squaredDistanceTo(j.who) > 5.5) {
			j.by.setSneaking(false);
			Squad.order(j.by, at, 1.45);
			j.ticks = 0;
			return;
		}
		if (j.ticks == 0) fight.w.playSound(null, j.who.getX(), j.who.getY(), j.who.getZ(), SoundEvents.ITEM_ARMOR_EQUIP_LEATHER.value(), SoundCategory.PLAYERS, 1F, 0.8F);
		j.ticks += 10;
		Squad.drill(j.by).battles$station(Mc.pos(j.by), 1);
		j.by.getNavigation().stop();
		j.by.setSneaking(true);
		j.by.getLookControl().lookAt(j.who);
		j.by.swingHand(Hand.MAIN_HAND);
		if (j.ticks < (j.by.role() == Role.MEDIC ? 30 : 60)) return;
		if (j.who instanceof SoldierEntity s) {
			s.patch();
			saved++;
		} else if (j.who instanceof ServerPlayerEntity p) {
			Survival.up(p);
			if (j.by.role() == Role.MEDIC) Injuries.clear(p);
			p.setHealth(Math.min(p.getMaxHealth(), 12F));
			p.sendMessage(net.minecraft.text.Text.literal("\"On your feet. Come on.\"").formatted(net.minecraft.util.Formatting.GRAY), false);
			saved++;
		}
		finish(j);
	}

	private void finish(Job j) {
		jobs.remove(j);
		if (j.by.isAlive()) {
			j.by.setSneaking(false);
			if (j.station == null) Squad.free(j.by);
			else Squad.order(j.by, j.station, j.pace);
		}
	}

	void clear() {
		for (Job j : List.copyOf(jobs)) finish(j);
	}
}
