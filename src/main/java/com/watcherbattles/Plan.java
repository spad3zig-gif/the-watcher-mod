package com.watcherbattles;

import com.doctornowhere.entity.Creature;
import com.doctornowhere.entity.ShellEntity;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.SoldierEntity.Role;
import com.doctornowhere.entity.VehicleEntity;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.network.Net;
import com.doctornowhere.util.Guard;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * How one battle is meant to go: shelling, everybody to the trench, the whistle, one wave after another across the field, and
 * what both sides do when the trench is lost. The Watcher still decides who has won.
 */
public final class Plan {
	/** When The Watcher stops shelling and lets them come. */
	private static final int WHISTLE = 600;

	private enum Step { SURVEYING, DIGGING, READY, NONE }

	private final BattleView b;
	private final Fight fight;
	private final ServerWorld w;
	private final WarMap.Site site;
	private final Faction us, them;
	private Trench trench;
	/** The sides of town that have been looked at, best first in the end. */
	private final List<Trench> looked = new ArrayList<>();
	private final java.util.Map<Trench, Double> marks = new java.util.HashMap<>();
	private final List<Squad> squads = new ArrayList<>();
	private final List<SoldierEntity> line = new ArrayList<>(), reserve = new ArrayList<>();
	private final List<UUID> guns = new ArrayList<>();
	/** Who has which place on the step. The others wait behind them until there is one. */
	private final java.util.Map<SoldierEntity, Integer> places = new java.util.HashMap<>();
	private final java.util.Set<SoldierEntity> escort = new java.util.HashSet<>();
	private Step step = Step.SURVEYING;
	private Squad counter;
	private int waves, nextWave, sent, holding, stormed, clock, counterAt, barrageUntil;
	private boolean manned, fallen, visited, stood;

	private Plan(BattleView b, Fight fight, Trench t) {
		this.b = b;
		this.fight = fight;
		w = b.battles$world();
		site = b.battles$site();
		us = b.battles$defender();
		them = b.battles$attacker();
		trench = t;
	}

	static Plan make(BattleView b, Fight fight) {
		if (!BattlesMod.settings().trenchesAndFormations || Double.isNaN(b.battles$from())) return null;
		Plan[] out = new Plan[1];
		Guard.run("a battle plan", () -> out[0] = new Plan(b, fight, new Trench(b.battles$world(), b.battles$site(), b.battles$from(), BattlesMod.size(), Ground.of(b.battles$site().id(), b.battles$from()))));
		return out[0];
	}

	/** Whether the squads are under orders. Until then, and where the ground is no good, The Watcher sends them its own way. */
	public boolean leads() {
		return step != Step.NONE;
	}

	private List<ServerPlayerEntity> audience() {
		return w.getPlayers(p -> site.distance(p.getX(), p.getZ()) < site.size().radius + 130);
	}

	private void tell(String s, Formatting f) {
		for (ServerPlayerEntity p : audience()) p.sendMessage(Text.literal(s).formatted(f), false);
	}

	private void sound(String id, Vec3d at, float volume, float pitch) {
		for (ServerPlayerEntity p : audience()) if (p.squaredDistanceTo(at) < 200 * 200) Net.sound(p, id, at, volume, pitch);
	}

	/** @param on whether the battle has begun, or everybody is still getting ready for it */
	void tick(boolean on) {
		if (step == Step.NONE) return;
		clock++;
		int age = on ? b.battles$age() : 0;
		if (!Guard.run("a battle plan", () -> run(age))) {
			step = Step.NONE;
			letGo();
		}
	}

	private void run(int age) {
		if (clock % 160 == 1) tickets();
		if (step == Step.SURVEYING) {
			if (clock > 4 && !survey()) return;
			if (clock <= 4) return;
			for (Trench t : looked.subList(0, Math.min(4, looked.size()))) {
				if (marks.get(t) < 0.55) break;
				if (t.saved.dug && !t.stands()) t.saved.dug = false; // somebody has filled it in
				if (!t.survey(us)) continue;
				trench = t;
				step = Step.DIGGING;
				b.battles$from(t.from);
				tell("They are digging in outside the walls.", Formatting.GRAY);
				break;
			}
			looked.clear();
			marks.clear();
			if (step == Step.SURVEYING) {
				step = Step.NONE;
				letGo();
			}
			return;
		}
		if (step == Step.DIGGING) {
			if (!trench.dig(400)) return;
			Ground.keep(trench.saved);
			step = Step.READY;
		}
		trench.dig(60); // the flag, later on
		if (!manned) man();
		if (age < WHISTLE) {
			before(age);
			return;
		}
		if (!stood) standTo();
		if (age >= nextWave) wave(age);
		if (age % 10 == 0) for (Squad s : squads) if (s.count()) s.step(trench, w, age / 10, fallen, b.battles$points(), this::busy);
		if (age % 20 == 0) second(age);
	}

	/** Looks at one side of town each tick, the one they are coming from first. @return whether that was enough */
	private boolean survey() {
		int n = looked.size();
		double a = b.battles$from() + (n % 2 == 0 ? 1 : -1) * ((n + 1) / 2) * Math.PI / 12;
		Trench t = n == 0 ? trench : new Trench(w, site, a, BattlesMod.size(), Ground.of(site.id(), a));
		double mark = t.score() - (n + 1) / 2 * 0.006; // all else being equal, they do not go out of their way
		looked.add(t);
		marks.put(t, mark);
		if (mark < 0.93 && n < 23) return false;
		looked.sort((x, y) -> Double.compare(marks.get(y), marks.get(x)));
		BattlesMod.LOGGER.info("The ground outside {}: {} of 100 at best, after looking at {} sides", site.name(), Math.round(marks.get(looked.get(0)) * 100), looked.size());
		return true;
	}

	/** So that the far side of the field is not frozen while everybody watches from the walls. */
	private void tickets() {
		for (double s = -trench.half * 0.8; s <= trench.half * 0.8 + 1; s += trench.half * 0.8) for (double d : new double[]{0, Trench.ACROSS}) {
			double a = trench.from + s / trench.front, q = trench.front + d;
			w.getChunkManager().addTicket(ChunkTicketType.PORTAL, new ChunkPos((int) Math.floor(site.x() + Math.cos(a) * q) >> 4, (int) Math.floor(site.z() + Math.sin(a) * q) >> 4), 4);
		}
	}

	// ---------------------------------------------------------------- before the whistle

	private static Vec3d spot(int[] p) {
		return new Vec3d(p[0] + 0.5, p[1] + 0.5, p[2] + 0.5); // on the half block
	}

	/** Most of the garrison to the trench, the rest kept back for when it goes wrong. */
	private void man() {
		manned = true;
		List<SoldierEntity> all = w.getEntitiesByClass(SoldierEntity.class, new Box(site.x() - 200, -64, site.z() - 200, site.x() + 200, 320, site.z() + 200), s -> s.isAlive() && s.site == site.id() && !s.attacker && s.role().fights && s.faction() == us && s.role() != Role.SNIPER && s.role() != Role.MEDIC && s.stance() != SoldierEntity.DOWN);
		int back = all.size() < 8 ? 0 : all.size() / 5, room = trench.saved.posts.size() + trench.saved.covers.size() / 3;
		for (SoldierEntity s : all) {
			if (reserve.size() < back) reserve.add(s);
			else if (line.size() < room) line.add(s);
			else reserve.add(s);
		}
		for (int i = 0; i < line.size(); i++) {
			SoldierEntity s = line.get(i);
			if (s.stance() == SoldierEntity.SITTING || s.stance() == SoldierEntity.LYING) s.stance(SoldierEntity.NORMAL);
			s.orders = shelter(i);
		}
		for (int[] g : trench.saved.guns) {
			VehicleEntity v = VehicleEntity.spawn(w, spot(g), VehicleEntity.Kind.GUN_NEST, us, (float) Math.toDegrees(trench.from) - 90);
			if (v == null) continue;
			v.site = site.id();
			guns.add(v.getUuid());
			SoldierEntity crew = SoldierEntity.spawn(w, spot(g), us, Role.GUNNER, site.id());
			if (crew != null) crew.startRiding(v, true, true);
		}
	}

	/** Gives every empty place on the step to whoever is nearest. */
	private void assign() {
		places.keySet().removeIf(s -> !s.isAlive() || s.isRemoved() || s.stance() == SoldierEntity.DOWN || s.stance() == SoldierEntity.SURRENDER || !line.contains(s));
		List<Integer> free = new ArrayList<>();
		for (int i = 0; i < trench.saved.posts.size(); i++) if (!places.containsValue(i)) free.add(i);
		for (int i : free) {
			SoldierEntity best = null;
			double least = 1e9;
			for (SoldierEntity s : line) {
				if (places.containsKey(s) || !s.isAlive() || s.stance() == SoldierEntity.DOWN || busy(s)) continue;
				double d = s.squaredDistanceTo(spot(trench.saved.posts.get(i)));
				if (d < least) {
					least = d;
					best = s;
				}
			}
			if (best == null) return;
			places.put(best, i);
		}
	}

	/** Up on the step, or right behind it. */
	private void up(SoldierEntity s, int i, double pace) {
		Integer k = places.get(s);
		s.setSneaking(k == null);
		Squad.order(s, k == null ? shelter(i) : spot(trench.saved.posts.get(k)), pace);
	}

	/** The bottom of the trench nearest to somebody's place on the step. */
	private Vec3d shelter(int i) {
		if (i >= trench.saved.posts.size()) return spot(trench.saved.covers.get((i * 3 + 1) % trench.saved.covers.size()));
		int[] post = trench.saved.posts.get(i % trench.saved.posts.size()), best = null;
		double least = 1e9;
		for (int[] c : trench.saved.covers) {
			double q = Math.hypot(c[0] - post[0], c[2] - post[2]);
			if (q < least) {
				least = q;
				best = c;
			}
		}
		return spot(best == null ? post : best);
	}

	private void before(int age) {
		if (clock % 10 == 0) shelter();
		if (age > 0 && age % 40 == 0 && guns()) shell(trench.at(w.getRandom().nextDouble() * trench.half * 2 - trench.half, w.getRandom().nextInt(17) + 2));
		if (clock % 25 == 0 && here() < b.battles$size() && b.battles$left() > 0) muster();
		if (clock % 10 == 0) for (Squad s : squads) if (s.count()) gather(s);
		if (clock > 300 && clock % 16 == 0 && them == Faction.HOLLOW_CROWN) sound("minecraft:block.note_block.basedrum", trench.at(0, home()), 4F, clock % 64 == 0 ? 0.8F : 0.6F);
		if (age == 340 && them == Faction.FORSAKEN) sound("chant", trench.at(0, home()), 6F, 1F);
		if (age == WHISTLE - 80) tell("The shelling has stopped.", Formatting.GRAY);
	}

	private boolean guns() {
		return them != Faction.FORSAKEN && them != Faction.HEARTHLESS && them != Faction.ALDER_RANGERS;
	}

	/** Heads down until the shelling stops. */
	private void shelter() {
		for (int i = 0; i < line.size(); i++) {
			SoldierEntity s = line.get(i);
			if (!s.isAlive() || s.stance() == SoldierEntity.DOWN || busy(s)) continue;
			Vec3d at = shelter(i);
			if (Squad.there(s, at, 7)) {
				s.setSneaking(true);
				Squad.order(s, at, 1.1);
			} else if (clock > 420 && !stood && w.getPlayers(p -> p.squaredDistanceTo(s) < 18 * 18 || p.squaredDistanceTo(at) < 18 * 18).isEmpty()) {
				s.getNavigation().stop();
				s.refreshPositionAndAngles(at.x, at.y, at.z, s.getYaw(), 0); // there are more ways out of town than they can think of in the time
				Squad.order(s, at, 1);
			} else if (stood) Squad.order(s, at, 1.3);
			else if (s.orders == null && s.getTarget() == null) s.orders = at;
		}
	}

	private void shell(Vec3d at) {
		ShellEntity.launch(w, null, at.add(0, 70, 0), new Vec3d(0, -1.4, 0), ShellEntity.Kind.MORTAR);
	}

	// ---------------------------------------------------------------- the other side

	private int here() {
		return b.battles$mine().size();
	}

	/** One more squad, marching up from behind. */
	private void muster() {
		List<Role> roster = SoldierEntity.WarRoster.valueOf(site.size().name()).roles;
		int n = Math.min(8, Math.min(b.battles$left(), b.battles$size() - here()));
		if (n <= 0) return;
		double width = trench.half * 0.8 - 6, k = squads.size() % 5;
		double lane = width * new double[]{0, -0.55, 0.55, -1, 1}[(int) k];
		Squad q = new Squad(squads.size(), lane, home(), Squad.shape(them));
		SoldierEntity first = null;
		for (int i = 0; i < n; i++) {
			Vec3d at = trench.at(lane + (i % 2 == 0 ? 1 : -1), home() + 10 + i);
			var in = Mc.standNear(w, at, 2F);
			SoldierEntity s = SoldierEntity.spawn(w, in.orElse(at), them, i == 0 && site.size() != WarMap.Size.VILLAGE ? Role.OFFICER : roster.get((sent + i) % roster.size()), site.id());
			if (s == null) continue;
			if (first == null) first = s;
			s.leader = first;
			b.battles$enlist(s);
			q.men.add(s);
		}
		sent += n;
		squads.add(q);
	}

	double home() {
		return trench.both ? Trench.ACROSS : 30;
	}

	/** Down into their own trench, or into line where there is none, and then they wait. */
	private void gather(Squad q) {
		if (q.state != Squad.State.WAITING) return;
		List<int[]> places = trench.saved.gather;
		for (int i = 0; i < q.men.size(); i++) {
			SoldierEntity s = q.men.get(i);
			if (busy(s) || s.stance() == SoldierEntity.DOWN) continue;
			Vec3d at = trench.at(q.lane + (i - q.men.size() / 2.0) * 1.9, home());
			if (!places.isEmpty()) {
				int[] best = null;
				double least = 1e9, want = q.lane + (i - q.men.size() / 2.0) * 1.9;
				for (int[] p : places) if (Math.abs(p[3] - want) < least) {
					least = Math.abs(p[3] - want);
					best = p;
				}
				at = spot(best);
			}
			s.setSneaking(Squad.there(s, at, 3));
			Squad.order(s, at, 1.2);
		}
	}

	private void wave(int age) {
		List<Squad> ready = new ArrayList<>();
		for (Squad s : squads) if (s.state == Squad.State.WAITING && s.count()) ready.add(s);
		if (ready.isEmpty()) {
			nextWave = age + 60;
			return;
		}
		int n = Math.max(1, waves == 0 ? (ready.size() + 2) / 3 : waves % 4 == 3 ? (ready.size() + 1) / 2 : Math.min(2 + w.getRandom().nextInt(2), ready.size())); // now and then everything at once
		for (int i = 0; i < n; i++) {
			Squad s = ready.get(i);
			s.state = Squad.State.CROSSING;
			for (SoldierEntity m : s.men) m.setSneaking(false);
		}
		boolean mob = Squad.shape(them) == Squad.Shape.MOB;
		Vec3d at = trench.at(0, home());
		if (mob) sound("forsaken_horn", at, 9F, 1.1F);
		else for (int i = 0; i < 3; i++) { // three blasts, all along the line
			int k = i;
			com.doctornowhere.war.Roads.later(i * 9, () -> {
				for (int j = -1; j <= 1; j++) sound("minecraft:block.note_block.flute", trench.at(j * trench.half * 0.6, home()), 7F, 1.88F + 0.05F * k);
			});
		}
		for (int i = 0; i < Math.min(3, n); i++) if (!ready.get(i).men.isEmpty()) ready.get(i).men.get(0).say("fight", 2F);
		if (waves == 0) tell(mob ? "They are not waiting any longer. Here they come." : "Whistles, from across the field. They are coming over the top.", Formatting.RED);
		else tell(waves % 4 == 3 ? "All of them at once this time." : "Another wave.", Formatting.RED);
		smoke(age);
		if (!mob && waves % 2 == 0) for (int i = 0; i < 5; i++) { // shells walk ahead of them
			int k = i;
			com.doctornowhere.war.Roads.later(20 + i * 22, () -> shell(trench.at(w.getRandom().nextDouble() * trench.half * 1.6 - trench.half * 0.8, 21 - k * 4)));
		}
		waves++;
		nextWave = age + (waves == 1 ? 300 : 620 + w.getRandom().nextInt(460)); // long enough to fetch the wounded in
		if (guns() && waves % 3 == 0 && !fallen) barrageUntil = nextWave; // and before some of them the guns start again
	}

	private void smoke(int age) {
		for (int i = 0; i < 6; i++) {
			Vec3d c = trench.at((i - 2.5) * trench.half * 0.36, 17);
			for (int k = 0; k < 5; k++) com.doctornowhere.war.Roads.later(k * 14, () -> w.spawnParticles(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, false, c.x, c.y + 0.4, c.z, 5, 2.4, 0.3, 2.4, 0.006));
		}
	}

	// ---------------------------------------------------------------- once it has begun

	private void standTo() {
		stood = true;
		assign();
		for (int i = 0; i < line.size(); i++) {
			SoldierEntity s = line.get(i);
			if (!s.isAlive() || busy(s)) continue;
			up(s, i, 1.2);
		}
		for (SoldierEntity s : line) if (s.isAlive() && s.role() == Role.OFFICER) {
			s.say("fight", 2F);
			break;
		}
		if (waves < 1) tell("\"Stand to!\"", Formatting.GOLD);
	}

	private void second(int age) {
		var r = w.getRandom();
		if (barrageUntil > 0) {
			int to = barrageUntil - age;
			if (to <= 240 && to > 220) tell("Shells. Heads down.", Formatting.GOLD);
			if (to <= 240 && to > 20 && !fallen) {
				shelter();
				for (int i = 0; i < 2; i++) shell(trench.at(r.nextDouble() * trench.half * 2 - trench.half, r.nextInt(14) - 3));
			} else if (to <= 20) {
				barrageUntil = 0;
				if (!fallen) standTo();
			}
		}
		if (w.isNight() && age % 400 == 0) ShellEntity.launch(w, null, trench.at(r.nextInt(31) - 15, 12 + r.nextInt(14)).add(0, 4, 0), new Vec3d(0, 1.1, 0), ShellEntity.Kind.FLARE);
		// whoever is left behind the lines goes to make up the numbers
		if (age % 100 == 0 && b.battles$left() > 0 && here() < b.battles$size() * 0.9) muster();
		if (age % 40 == 0) for (Squad s : squads) if (s.state == Squad.State.WAITING && s.count()) gather(s);
		line.removeIf(s -> !s.isAlive());
		reserve.removeIf(s -> !s.isAlive());
		if (!fallen && age % 40 == 0 && (barrageUntil == 0 || barrageUntil - age > 240)) {
			for (int i = line.size(); i < trench.saved.posts.size() + 2 && reserve.size() > b.battles$size() / 12; i++) line.add(reserve.remove(reserve.size() - 1)); // nobody leaves a gap
			assign();
			for (int i = 0; i < line.size(); i++) if (line.get(i).stance() != SoldierEntity.DOWN && !busy(line.get(i))) up(line.get(i), i, 1.25);
		}
		// who has the trench
		int in = 0, out = 0;
		for (var e : War.combatants(w)) {
			if (!(e instanceof SoldierEntity s) || !s.isAlive() || !s.role().fights || s.site != site.id() || s.stance() == SoldierEntity.DOWN || s.stance() == SoldierEntity.SURRENDER) continue;
			double[] q = trench.where(s.getX(), s.getZ());
			if (Math.abs(q[0]) > trench.half + 3 || q[1] < -9 || q[1] > 7) continue;
			if (s.attacker) in++;
			else if (s.faction() == us) out++;
		}
		boolean theirs = fallen ? !(out >= 3 && out > in * 1.5) : in >= Math.max(3, Math.min(6, b.battles$size() / 6)) && in > out * 1.6 || in >= 2 && out == 0;
		holding = theirs == fallen ? 0 : holding + 1;
		if (holding >= 3) {
			holding = 0;
			if (theirs) lose(age);
			else regain();
		}
		if (fallen && counter == null && age > counterAt && reserve.size() + line.size() >= Math.max(4, b.battles$size() / 6)) counter(age);
		if (fallen && age % 100 == 0) guard();
		if (counter != null) {
			if (counter.count()) push(age);
			else counter = null; // nobody left to go
		}
		if (!visited && BattlesMod.settings().monstersOnTheField && age > WHISTLE + 500 && age % 100 == 0) {
			visited = r.nextInt(w.isNight() ? 4 : 12) == 0;
			if (visited) visit();
		}
	}

	/** Whoever is not out there goes where it is worst, the hall before anything else. */
	private void guard() {
		double[] held = b.battles$held();
		int worst = -1;
		for (int i = 0; i < held.length; i++) if (held[i] > 0 && (worst < 0 || held[i] < 1 || held[worst] >= 1)) worst = i;
		Vec3d to = b.battles$points().get(worst < 0 ? 0 : worst);
		var r = w.getRandom();
		for (List<SoldierEntity> l : List.of(reserve, line)) for (SoldierEntity s : l) {
			if (!s.isAlive() || s.stance() == SoldierEntity.DOWN || busy(s) || counter != null && counter.men.contains(s) || s.getTarget() != null || s.squaredDistanceTo(to) < 11 * 11) continue;
			Squad.free(s);
			s.orders = to.add(r.nextInt(11) - 5, 0, r.nextInt(11) - 5);
		}
	}

	private void lose(int age) {
		fallen = true;
		counterAt = age + 500;
		barrageUntil = 0;
		stormed++;
		trench.flag(them);
		tell(stormed == 1 ? "The trench has fallen. They are dropping back to the gate." : "They have lost the trench again.", Formatting.RED);
		Vec3d gate = b.battles$points().get(0);
		var r = w.getRandom();
		for (SoldierEntity s : line) { // in good order, more or less
			Squad.free(s);
			s.orders = gate.add(r.nextInt(13) - 6, 0, r.nextInt(13) - 6);
			if (r.nextInt(3) > 0) s.setTarget(null);
		}
		cheer(them, true);
	}

	private void regain() {
		fallen = false;
		trench.flag(us);
		tell("The trench is theirs again.".replace("theirs", War.title(us) + "'s"), Formatting.GREEN);
		if (counter != null) {
			counter.release();
			counter = null;
		}
		line.addAll(reserve);
		reserve.clear();
		assign();
		for (int i = 0; i < line.size(); i++) if (!busy(line.get(i))) up(line.get(i), i, 1.25);
		cheer(us, false);
	}

	private void cheer(Faction f, boolean attackers) {
		int n = 0;
		for (var e : War.combatants(w)) if (n < 3 && e instanceof SoldierEntity s && s.isAlive() && s.faction() == f && s.attacker == attackers && s.role().fights && s.stance() != SoldierEntity.DOWN) {
			double[] q = trench.where(s.getX(), s.getZ());
			if (Math.abs(q[0]) < trench.half + 6 && Math.abs(q[1]) < 12) com.doctornowhere.war.Roads.later(10 + 50 * n++, () -> {
				if (s.isAlive()) s.say("win", 1.7F);
			});
		}
	}

	/** Everybody who can still stand, in ranks, back the way they came. */
	private void counter(int age) {
		counterAt = age + 1500;
		counter = new Squad(0, 0, -15, Squad.Shape.WEDGE);
		for (SoldierEntity s : reserve) if (s.stance() != SoldierEntity.DOWN) counter.men.add(s);
		for (SoldierEntity s : line) if (s.stance() != SoldierEntity.DOWN && counter.men.size() < 18) counter.men.add(s);
		counter.men.sort((x, y) -> Boolean.compare(y.role() == Role.OFFICER, x.role() == Role.OFFICER));
		counter.men.get(0).say("fight", 2F);
		tell("They are going back for the trench.", Formatting.GOLD);
		sound("bells", new Vec3d(site.x(), Mc.pos(counter.men.get(0)).y + 10, site.z()), 5F, 1.1F);
	}

	private void push(int age) {
		int near = 0, able = 0;
		for (int i = 0; i < counter.men.size(); i++) {
			SoldierEntity s = counter.men.get(i);
			if (s.stance() == SoldierEntity.DOWN || busy(s)) continue;
			able++;
			Vec3d at = trench.at((i % 9 - 4) * 2.4 + (i / 9 % 2), counter.d - i / 9 * 2.4); // nine abreast
			if (Squad.there(s, at, 5)) near++;
			Squad.order(s, at, 1.3);
		}
		if (near >= able * 0.5 || age % 100 == 0) counter.d += 2.6;
		if (counter.d > 3) {
			counter.release();
			counter = null;
		}
	}

	/** Something has been listening to all this. It does not belong to anybody. */
	private void visit() {
		ServerPlayerEntity p = null;
		Vec3d at = trench.at(w.getRandom().nextInt(25) - 12, 20);
		for (ServerPlayerEntity o : audience()) if (!o.isSpectator() && (p == null || o.squaredDistanceTo(at) < p.squaredDistanceTo(at))) p = o;
		if (p == null || HorrorDirector.get().data(p).safe) return;
		Creature[] all = {Creature.THE_STITCHER, Creature.THE_MAW, Creature.THE_KENNEL, Creature.PALE_WITNESS};
		WatcherEntity m = HorrorDirector.get().spawn(p, all[w.getRandom().nextInt(all.length)], at, WatcherEntity.Mode.HUNT, 20 * 90, true);
		if (m == null) return;
		tell("Something has walked out between the lines. Both sides are shooting at it.", Formatting.DARK_RED);
		sound("dread", at, 6F, 0.9F);
	}

	/** Round the end of the trenches, where there is nothing to fall into. */
	public Vec3d flank() {
		for (int i = 0; i < 8; i++) {
			int side = w.getRandom().nextBoolean() ? 1 : -1;
			Vec3d at = trench.at(side * (trench.half + 8 + w.getRandom().nextInt(6)), home() - i * 3);
			var p = net.minecraft.util.math.BlockPos.ofFloored(at);
			if (w.isChunkLoaded(p.getX() >> 4, p.getZ() >> 4) && w.getFluidState(p.down()).isEmpty()) return at;
		}
		return null;
	}

	// ---------------------------------------------------------------- afterwards

	private void letGo() {
		for (Squad s : squads) s.release();
		if (counter != null) counter.release();
		for (SoldierEntity s : line) Squad.free(s);
		for (SoldierEntity s : reserve) Squad.free(s);
		for (SoldierEntity s : w.getEntitiesByClass(SoldierEntity.class, new Box(site.x() - 260, -64, site.z() - 260, site.x() + 260, 320, site.z() + 260), s -> s.site == site.id())) Squad.free(s); // and whoever has dropped out of a squad since
		for (UUID u : guns) if (w.getEntity(u) instanceof VehicleEntity v) {
			List.copyOf(v.getPassengerList()).forEach(net.minecraft.entity.Entity::stopRiding);
			v.discard();
		}
		guns.clear();
	}

	public void end(boolean won) {
		Guard.run("a battle plan", () -> {
			if (step == Step.READY) {
				trench.flag(won ? them : us);
				trench.dig(100);
				if (!won) sound("minecraft:block.note_block.flute", trench.at(0, home()), 7F, 1.3F); // back, everybody back
			}
			letGo();
		});
		step = Step.NONE;
	}

	String describe() {
		int crossing = 0, waiting = 0, streets = 0;
		for (Squad s : squads) switch (s.state) {
			case WAITING -> waiting += s.men.size();
			case CROSSING, STORMING -> crossing += s.men.size();
			default -> streets += s.men.size();
		}
		return step + ", waves " + waves + ", " + line.size() + " in the line (" + trench.saved.posts.size() + " places), " + reserve.size() + " in reserve, attackers waiting " + waiting + ", crossing " + crossing + ", in the streets " + streets + ", trench " + (fallen ? "lost" : "held") + (counter != null ? ", counter-attack under way" : "");
	}

	/** Attackers in their places, and all who have one. */
	public int[] formed() {
		int in = 0, all = 0;
		for (Squad q : squads) if (q.state == Squad.State.CROSSING) for (SoldierEntity s : q.men) {
			Vec3d at = Squad.drill(s).battles$station();
			if (at == null || !s.isAlive() || s.stance() == SoldierEntity.DOWN) continue;
			all++;
			if (Squad.there(s, at, 4.5)) in++;
		}
		return new int[]{in, all};
	}

	/** Whether they ever took it. */
	public boolean lost() {
		return stormed > 0;
	}

	/** Whether they have it now. */
	public boolean fallen() {
		return fallen;
	}

	public boolean ready() {
		return step == Step.READY;
	}

	/** People who have just come up from the rear. */
	void join(SoldierEntity s) {
		if (step != Step.READY || s.role() == Role.SNIPER || s.role() == Role.MEDIC) return;
		if (fallen || line.size() >= trench.saved.posts.size() + trench.saved.covers.size() / 3) reserve.add(s);
		else {
			line.add(s);
			s.orders = null;
			Squad.order(s, shelter(line.size() - 1), 1.3);
		}
	}

	/** Whoever runs beside the trucks. They do nothing else until they are there. */
	List<SoldierEntity> escort(boolean attackers) {
		List<SoldierEntity> l = new ArrayList<>();
		if (attackers) {
			for (Squad q : squads) for (SoldierEntity s : q.men) if (l.size() < 10 && s.isAlive()) l.add(s);
		} else for (SoldierEntity s : line) if (l.size() < 10 && s.isAlive() && s.stance() != SoldierEntity.DOWN) l.add(s);
		escort.addAll(l);
		return l;
	}

	void dismiss(List<SoldierEntity> l) {
		escort.removeAll(l);
	}

	/** Whether somebody has something else to do just now. */
	boolean busy(SoldierEntity s) {
		return escort.contains(s) || fight.rescue.busy(s);
	}


	public Trench trench() {
		return trench;
	}

	public List<SoldierEntity> line() {
		return line;
	}
}
