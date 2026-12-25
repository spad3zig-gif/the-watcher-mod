package com.doctornowhere.campaign;

import com.doctornowhere.campaign.Detachment.Body;
import com.doctornowhere.campaign.Mind.Action;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.VehicleEntity;
import com.doctornowhere.network.Net;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;

/** The front of a battle in the open, as people. The rest of both armies goes on fighting by the numbers behind them. */
public final class Field {
	private final Campaign c;
	private final Engagement e;
	private final Detachment a, b;
	private int age, after;

	/** A tank or a truck on loan from an army, the same as the people. */
	private record Ride(Army army, VehicleEntity v, boolean tank, boolean first, double right) {}

	private final List<Ride> rides = new ArrayList<>();

	int riding(boolean first, boolean tank) {
		int n = 0;
		for (Ride r : rides) if (r.first == first && r.tank == tank) n++;
		return n;
	}

	/** Something with a rotor, for a minute or so. */
	private record Wing(Army army, VehicleEntity v, boolean first, int until) {}

	private final List<Wing> wings = new ArrayList<>();
	private int nextWing = 700;

	/** Somebody has asked for one right now. */
	public void calls() {
		nextWing = age;
	}

	int flying(boolean first) {
		int n = 0;
		for (Wing w : wings) if (w.first == first) n++;
		return n;
	}

	/** Now and then somebody has called for one. */
	private void sky() {
		for (Wing w : List.copyOf(wings)) {
			if (w.v.isRemoved() || w.v.falling()) {
				wings.remove(w);
				w.army.choppers = Math.max(0, w.army.choppers - 1);
				Engagement.Side s = e.side(w.first);
				s.wrecked++;
				c.say(e, s, "One of their helicopters is down.", true);
			} else if (age > w.until) {
				wings.remove(w);
				w.v.discard();
			} else {
				double[] p = at(w.first ? e.lineB : e.lineA, 0);
				w.v.orders = new Vec3d(p[0], w.v.getY(), p[1]);
			}
		}
		if (age < nextWing || c.settings().vehiclesPerSide == 0 || c.load.level() >= 3 || e.over) return;
		nextWing = age + 500 + c.world.getRandom().nextInt(500);
		boolean first = c.world.getRandom().nextBoolean();
		for (int k = 0; k < 2; k++, first = !first) for (int id : e.side(first).armies) {
			Army m = c.army(id);
			if (m == null || m.choppers <= flying(first)) continue;
			double[] p = at(first ? -95 : 95, c.world.getRandom().nextInt(41) - 20);
			int y = c.ground(p[0], p[1]);
			if (y == Integer.MIN_VALUE) continue;
			VehicleEntity v = VehicleEntity.spawn(c.world, new Vec3d(p[0], y + 26, p[1]), VehicleEntity.Kind.HELICOPTER, Faction.at(m.faction), (float) Math.toDegrees(first ? e.heading : e.heading + Math.PI) - 90);
			if (v == null) continue;
			v.site = SoldierEntity.CAMPAIGN;
			v.attacker = first;
			double[] to = at(first ? e.lineB : e.lineA, 0);
			v.orders = new Vec3d(to[0], y + 26, to[1]);
			wings.add(new Wing(m, v, first, age + 1100));
			c.say(e, e.side(first), "There is a helicopter coming in.", false);
			return;
		}
	}

	public int riding() {
		return rides.size();
	}

	/** One more of them comes up from behind. */
	private void roll(boolean first) {
		int here = riding(first, true) + riding(first, false), most = c.load.level() >= 3 ? 0 : Math.max(0, c.settings().vehiclesPerSide - c.load.level());
		if (here >= most) return;
		for (int id : e.side(first).armies) {
			Army m = c.army(id);
			if (m == null) continue;
			int t = 0, k = 0;
			for (Ride r : rides) if (r.army == m) {
				if (r.tank) t++;
				else k++;
			}
			boolean tank = m.tanks > t;
			if (!tank && m.trucks <= k) continue;
			double right = (here % 2 == 0 ? 1 : -1) * (13 + here * 6), line = first ? e.lineA - (age < 5 ? 9 : 40) : e.lineB + (age < 5 ? 9 : 40);
			double[] p = at(line, right);
			Vec3d spot = Wheels.room(c, p[0], p[1]);
			if (spot == null) return;
			VehicleEntity v = Wheels.spawn(c, m, tank, spot, first ? e.heading : e.heading + Math.PI, first);
			if (v != null) rides.add(new Ride(m, v, tank, first, right));
			return;
		}
	}

	/** Where they go, and which of them are not coming back. */
	private void drive() {
		for (Ride r : List.copyOf(rides)) {
			if (r.v.isRemoved()) {
				rides.remove(r);
				if (r.v.health() <= 0) Wheels.lost(c, r.army, r.tank);
				continue;
			}
			Engagement.Side s = e.side(r.first);
			double line = r.first ? e.lineA : e.lineB, back = r.first ? -1 : 1;
			double far = s.action == Action.PRESS ? line - back * 3 : s.action == Action.WITHDRAW ? line + back * 30 : line + back * 5;
			double[] p = at(far, r.right);
			int y = c.ground(p[0], p[1]);
			r.v.orders = y == Integer.MIN_VALUE ? null : new Vec3d(p[0], y, p[1]);
		}
	}

	Field(Campaign c, Engagement e) {
		this.c = c;
		this.e = e;
		a = new Detachment(c, null);
		b = new Detachment(c, null);
		if (e.lineA == 0 && e.lineB == 0) {
			e.lineA = -30;
			e.lineB = 30;
		}
		for (int i = 0; i < 12; i++) if (!bring(i % 2 == 0)) break;
	}

	public int alive() {
		return a.alive() + b.alive();
	}

	public int alive(boolean first) {
		return (first ? a : b).alive();
	}

	/** Everybody goes back into the records, just as they are. */
	public void leave() {
		a.leave();
		b.leave();
		drive(); // so that one that has just burnt out is counted
		for (Ride r : rides) r.v.discard();
		rides.clear();
		for (Wing w : wings) if (!w.v.falling()) w.v.discard();
		wings.clear();
	}

	/** How many of them may be here, and how that is shared out. */
	private int share(boolean first) {
		int mine = Math.max(1, e.count(c, true)), theirs = Math.max(1, e.count(c, false)), room = Math.max(12, c.room() - (c.active() - (e.field == this ? alive() : 0))); // it is not on the list yet while it is being set up
		double k = MathHelper.clamp(mine / (double) (mine + theirs), 0.32, 0.68);
		return (int) (room * (first ? k : 1 - k));
	}

	/** One more squad. Later on they come up from behind. @return whether there was one */
	private boolean bring(boolean first) {
		Detachment d = first ? a : b;
		Engagement.Side s = e.side(first);
		int room = share(first) - d.alive();
		if (room < 3) return true;
		Army from = null;
		Squad next = null;
		for (int id : s.armies) {
			Army m = c.army(id);
			if (m == null) continue;
			for (Squad q : m.squads) if (!q.shown && q.broken <= 0 && q.men.fit() > 0 && q.men.fit() <= room && (next == null || next.reserve && !q.reserve)) {
				next = q;
				from = m;
			}
		}
		if (next == null) return false;
		double line = first ? e.lineA : e.lineB, back = first ? -1 : 1, side = (d.bodies.size() % 2 == 0 ? 1 : -1) * ((d.bodies.size() + 1) / 2) * 13;
		double[] p = at(line + back * (age < 5 ? 0 : 36), side);
		d.show(from, next, p[0], p[1], first ? e.heading : e.heading + Math.PI, room);
		return true;
	}

	/** A place on the field: so far towards the second side, and so far to the right of that. */
	private double[] at(double forward, double right) {
		double fx = Math.cos(e.heading), fz = Math.sin(e.heading);
		return new double[]{e.x + fx * forward - fz * right, e.z + fz * forward + fx * right};
	}

	/** Shells that come down in a row in front of the ones who walk behind them. */
	private void barrage() {
		for (boolean first : new boolean[]{true, false}) {
			Engagement.Side s = e.side(first);
			if (s.tactic != Tactic.BARRAGE || age % 16 != (first ? 3 : 11)) continue;
			double line = first ? e.lineA : e.lineB, ahead = first ? 1 : -1;
			java.util.Random r = new java.util.Random(age * 31L + e.id);
			double[] p = at(line + ahead * (22 + r.nextInt(9)), r.nextInt(61) - 30);
			int y = c.ground(p[0], p[1]);
			if (y != Integer.MIN_VALUE) com.doctornowhere.war.Blast.at(c.world, null, new Vec3d(p[0], y + 0.2, p[1]), 2.1F, true, false);
		}
	}

	public void tick() {
		age++;
		barrage();
		if (age % 20 == 0) {
			a.count();
			b.count();
		}
		if (age % 20 == 7) drive();
		if (age % 20 == 12) sky();
		if (age % 60 == 3 && !e.over) for (boolean first : new boolean[]{true, false}) roll(first);
		if (age == 75 || age == 185) c.reply(e, e.side(age == 75), "seen");
		if (age % 40 == 25) for (boolean first : new boolean[]{true, false}) {
			int k = first ? 0 : 1, n = e.side(first).dead;
			if (n - fell[k] >= 3 && age > quiet) { // more of them than anybody can overlook
				quiet = age + 500;
				c.reply(e, e.side(first), "down");
			}
			fell[k] = n;
		}
		if (age == 30 || age == 130) c.speak(e, e.side(age == 30), Engagement.voice(e.side(age == 30).formation), false); // whoever has just come here hears what they are up to
		if (e.over) {
			over();
			return;
		}
		if (age % 40 == 0) for (boolean first : new boolean[]{true, false}) numbers(first);
		if (age % 20 == 0) lines();
		int every = c.load.every(c.settings().aiInterval);
		for (boolean first : new boolean[]{true, false}) {
			Detachment d = first ? a : b;
			for (int i = 0; i < d.bodies.size(); i++) if ((age + i * 2 + (first ? 0 : 1)) % every == 0) move(d, d.bodies.get(i), i, first);
		}
		if (age % 60 == 0) look();
	}

	/** People are brought up as others fall, and sent back when this computer cannot carry them. */
	private void numbers(boolean first) {
		Detachment d = first ? a : b;
		int share = share(first), n = d.alive();
		if (n < share - 4) {
			bring(first);
			if (n < share * 0.6) bring(first); // they are here again after somebody has come back
		}
		else if (n > share * 1.3 + 4) {
			Body far = null;
			double most = -1;
			for (Body k : d.bodies) {
				if (k.fighting() && d.bodies.size() > 2 && n < share * 1.7) continue; // unless there is no other way
				double q = 1e9;
				for (ServerPlayerEntity p : c.world.getPlayers()) q = Math.min(q, Math.hypot(p.getX() - k.x, p.getZ() - k.z));
				if (q > most) {
					most = q;
					far = k;
				}
			}
			if (far != null) d.hide(far);
		}
	}

	/** The two lines come together, or draw apart. */
	private void lines() {
		double gap = e.lineB - e.lineA;
		for (boolean first : new boolean[]{true, false}) {
			Engagement.Side s = e.side(first);
			double go = switch (s.action) {
				case ADVANCE -> gap > 17 ? 0.95 : 0;
				case PRESS -> gap > 5 ? 1.5 : 0;
				case HOLD -> crest(first);
				case WITHDRAW -> -1.7;
			} * s.formation.speed;
			if (first) e.lineA = MathHelper.clamp(e.lineA + go, -70, 60);
			else e.lineB = MathHelper.clamp(e.lineB - go, -60, 70);
		}
	}

	private final int[] fell = {9999, 9999};
	private int quiet = 240;
	private final double[] crest = {Double.NaN, Double.NaN};
	private int surveyed = -1000;

	/** Whoever stands still would rather do it on top of something. @return which way to go to get there */
	private double crest(boolean first) {
		if (!c.settings().landMatters) return 0;
		if (age - surveyed > 400) {
			surveyed = age;
			for (int k = 0; k < 2; k++) {
				double line = k == 0 ? e.lineA : e.lineB, back = k == 0 ? -1 : 1, best = line, most = -1e9;
				for (int i = -3; i <= 6; i++) {
					double f = line + back * i * 3, h = 0;
					int n = 0;
					for (int j = -2; j <= 2; j++) {
						double[] p = at(f, j * 9);
						int y = c.ground(p[0], p[1]);
						if (y == Integer.MIN_VALUE) continue;
						h += y;
						n++;
					}
					if (n < 4) continue;
					double v = h / n - Math.abs(i) * 0.25;
					if (v > most) {
						most = v;
						best = f;
					}
				}
				crest[k] = best;
			}
		}
		double to = crest[first ? 0 : 1], line = first ? e.lineA : e.lineB, d = (to - line) * (first ? 1 : -1);
		return Double.isNaN(to) || Math.abs(d) < 1.5 ? 0 : Math.signum(d) * 0.7;
	}

	/** For the tests and for whoever is watching: people behind trees and stones. */
	public int hidden() {
		return a.hidden() + b.hidden();
	}

	private void move(Detachment d, Body k, int i, boolean first) {
		Engagement.Side s = e.side(first);
		Squad q = k.squad;
		int m = d.bodies.size();
		double line = first ? e.lineA : e.lineB, their = first ? e.lineB : e.lineA, ahead = first ? 1 : -1, width = 0;
		for (Body o : d.bodies) width = Math.max(width, Math.min(26, o.formation.width(o.men.size())));
		double right = (i % 2 == 0 ? 1 : -1) * ((i + 1) / 2) * Math.max(8, width);
		double forward = line, face = first ? e.heading : e.heading + Math.PI, pace = (s.action == Action.PRESS || s.action == Action.WITHDRAW ? 1.3 : 1.05) * k.formation.speed;
		boolean fighting = k.fighting();
		if (q.morale < 22 || k.running > 0) { // they have had enough
			if (k.running++ > 14) {
				q.broken = 22;
				d.hide(k);
				return;
			}
			forward = line - ahead * (18 + k.running * 4);
			pace = 1.45;
		} else if (q.formation == Formation.RESERVE) forward = line - ahead * 20;
		else if (s.formation == Formation.FLANK && q.formation == Formation.WEDGE) { // out to the side first, and then in
			double out = (i % 2 == 0 ? 1 : -1) * (m * 6.5 + 20);
			double[] me = local(k.x, k.z);
			right = out;
			if (Math.abs(me[1] - out) < 9) {
				forward = their + ahead * 2;
				right = out * 0.55;
				face = Math.atan2(e.z + Math.sin(e.heading) * their - k.z, e.x + Math.cos(e.heading) * their - k.x);
			}
			pace *= 1.1;
		} else if (s.formation == Formation.ENCIRCLE && m > 2) { // a ring, open at the back until the last of them close it
			double turn = ((i + 0.5) / m - 0.5) * Math.PI * 1.5, far = s.action == Action.PRESS ? 10 : 18;
			forward = their - ahead * Math.cos(turn) * far;
			right = Math.sin(turn) * far;
			double[] c0 = at(their, 0), p0 = at(forward, right);
			face = Math.atan2(c0[1] - p0[1], c0[0] - p0[0]);
		}
		boolean wait = fighting && k.running == 0 && (age / 130 + i) % 2 == 0 && s.action != Action.WITHDRAW; // half of them shoot while the other half move
		double[] to = at(forward, right);
		double dx = to[0] - k.x, dz = to[1] - k.z, left = Math.hypot(dx, dz), step = c.load.every(c.settings().aiInterval) / 20.0 * 3.4 * pace;
		k.face = face;
		if (s.action == Action.PRESS && Math.abs(their - line) < 9 && fighting) k.loose = Math.max(k.loose, 6);
		double there = d.form(k, pace, wait || s.action == Action.HOLD && k.running == 0 && (fighting || k.formation == Formation.LINE || k.formation == Formation.SKIRMISH));
		if (wait || left < 0.6) return;
		if (there < 0.5 && ++k.late < 8 && k.running == 0) return; // nobody is left behind, up to a point
		k.late = 0;
		double f = Math.min(1, step / left);
		k.x += dx * f;
		k.z += dz * f;
	}

	/** The other way round: from the world to the field. */
	private double[] local(double x, double z) {
		double dx = x - e.x, dz = z - e.z, fx = Math.cos(e.heading), fz = Math.sin(e.heading);
		return new double[]{dx * fx + dz * fz, -dx * fz + dz * fx};
	}

	/** Smoke, guns that are too far off to see, and how it stands. */
	private void look() {
		var r = c.world.getRandom();
		double more = c.load.particles();
		for (int i = 0; i < 3; i++) if (r.nextDouble() < more) {
			double[] p = at(MathHelper.lerp(r.nextDouble(), e.lineA, e.lineB), r.nextInt(61) - 30);
			int y = c.ground(p[0], p[1]);
			if (y != Integer.MIN_VALUE) c.world.spawnParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, p[0], y + 0.5, p[1], (int) (8 * more), 2.6, 0.3, 2.6, 0.008);
		}
		if (r.nextInt(3) == 0) {
			double[] p = at(r.nextBoolean() ? -90 : 90, r.nextInt(121) - 60);
			for (ServerPlayerEntity o : c.world.getPlayers()) if (Math.hypot(o.getX() - e.x, o.getZ() - e.z) < 180) Net.sound(o, "blast_far", new Vec3d(p[0], o.getY() + 6, p[1]), 8F, 0.9F + r.nextFloat() * 0.2F);
		}
		if (!c.settings().battleReport) return;
		for (ServerPlayerEntity p : c.world.getPlayers()) if (Math.hypot(p.getX() - e.x, p.getZ() - e.z) < 130) p.sendMessage(side(true).append(Text.literal("   ")).append(side(false)), true);
	}

	private net.minecraft.text.MutableText side(boolean first) {
		Engagement.Side s = e.side(first);
		return Text.literal(War.title(Faction.at(s.faction)).replaceFirst("^The ", "")).styled(t -> t.withColor(Campaign.bright(War.color(Faction.at(s.faction))))).append(Text.literal(" " + e.count(c, first) + ", " + s.formation.name().toLowerCase(java.util.Locale.ROOT) + ", " + s.action.brief).formatted(Formatting.GRAY));
	}

	/** Those who have won stay a little; the others do not. */
	private void over() {
		if (after++ == 0) {
			int n = 0;
			for (boolean first : new boolean[]{true, false}) for (Body k : (first ? a : b).bodies) {
				boolean won = e.winner == (first ? 1 : 2);
				double[] far = at((first ? -1 : 1) * 95, local(k.x, k.z)[1]);
				for (SoldierEntity s : new ArrayList<>(k.men.values())) {
					s.setTarget(null);
					s.setSneaking(false);
					s.station(null, 1);
					if (won && n < 3 && s.hasCustomName()) com.doctornowhere.war.Roads.later(20 + 60 * n++, () -> {
						if (s.isAlive()) s.say("win", 1.7F);
					});
					int y = c.ground(far[0], far[1]);
					if (!won && y != Integer.MIN_VALUE) s.station(new Vec3d(far[0] + s.getId() % 9, y, far[1] + s.getId() % 7), 1.4);
				}
			}
		}
		if (after > 240) {
			List<Detachment> both = List.of(a, b);
			both.forEach(Detachment::leave);
			drive();
			for (Ride r : rides) r.v.discard();
			rides.clear();
			e.field = null;
		}
	}
}
