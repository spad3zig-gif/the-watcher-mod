package com.doctornowhere.rail;

import com.doctornowhere.block.ModBlocks;
import com.doctornowhere.campaign.Army;
import com.doctornowhere.campaign.Campaign;
import com.doctornowhere.campaign.City;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.VehicleEntity;
import com.doctornowhere.entity.VehicleEntity.Kind;
import com.doctornowhere.item.ModItems;
import com.doctornowhere.mission.Missions;
import com.doctornowhere.mission.Skill;
import com.doctornowhere.network.Net;
import com.doctornowhere.rail.Rail.Break;
import com.doctornowhere.rail.Rail.Load;
import com.doctornowhere.rail.Rail.State;
import com.doctornowhere.rail.Rail.Train;
import com.doctornowhere.survival.Life;
import com.doctornowhere.util.Guard;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Ballistics;
import com.doctornowhere.war.Blast;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.Loot;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * The railways, and the war about them. What happens here has all happened: Haupt's people rebuilding a bridge in nine
 * days out of beanpoles and cornstalks, Sherman's bending the rails round trees, the blockhouses along every line in the
 * Transvaal, Lawrence with a box of gelignite under the Hejaz line, and trains with cannons on them that push two empty
 * cars in front of them, because somebody else has to find the mine.
 */
public final class Rails {
	/** From how far a train is there, and from how far it is only a dot on a map again. */
	private static final double SEEN = 210, GONE = 250, BRAKE = 0.0036, PULL = 0.0024;
	private static final Random R = new Random();

	/** Something under the rails. */
	private record Charge(int rail, int cell, UUID by, boolean wire, BlockPos at) {}

	/** People who have come to do that. */
	private static final class Raid {
		int rail, cell, left = 90, busy;
		Faction by;
		final List<SoldierEntity> people = new ArrayList<>();
		boolean done;
	}

	private static final List<Charge> CHARGES = new ArrayList<>();
	private static final List<Raid> RAIDS = new ArrayList<>();
	private static final Map<Long, List<SoldierEntity>> POSTS = new HashMap<>();
	private static final Map<Long, Long> MANNED = new HashMap<>();
	private static long clock;
	/** The longest any sixteen rails have taken, in milliseconds. */
	public static double slowest;

	private Rails() {}

	public static boolean on() {
		return DnConfig.get().rail.enabled;
	}

	public static void clear() {
		CHARGES.clear();
		RAIDS.clear();
		POSTS.clear();
		MANNED.clear();
		Line.clear();
	}

	// ---------------------------------------------------------------- the lines

	public static java.util.Collection<Rail> all(War war) {
		if (war.save.rails.isEmpty()) for (Line.Link l : Line.links(war.map)) {
			Rail r = new Rail();
			r.id = l.id();
			r.length = Math.max(80, l.length() - l.a().size().radius - l.b().size().radius - 148);
			war.save.rails.put(l.id(), r);
		}
		return war.save.rails.values();
	}

	public static Rail rail(War war, int id) {
		all(war);
		return war.save.rails.get(id);
	}

	public static Line.Link link(War war, Rail r) {
		return r.link != null ? r.link : (r.link = Line.link(war.map, r.id));
	}

	/** The line itself, once somebody has worked out where it goes. */
	static Line line(War war, Rail r) {
		if (r.line != null) return r.line;
		Line l = Line.get(war.world, war.map, link(war, r));
		if (l == null) return null;
		if (r.train != null && Math.abs(r.length - l.length) > 1) r.train.s *= l.length / r.length;
		r.length = l.length;
		r.works = new Works(war.world, l);
		return r.line = l;
	}

	public static Line lineNow(War war, Rail r) {
		Line.now(war.world, war.map, link(war, r));
		return line(war, r);
	}

	/** Whose trains run on it, or null when the two ends are at war, or one of them is dead. */
	public static Faction owner(War war, Rail r) {
		Line.Link l = link(war, r);
		Faction a = war.owner(l.a()), b = war.owner(l.b());
		if (war.town(l.a()).overrun || war.town(l.b()).overrun || !Campaign.peace(a, b) && a != b) return null;
		if (a == Faction.FORSAKEN || b == Faction.FORSAKEN) return null;
		return a;
	}

	/** Whether this side can use it from one end to the other. */
	public static boolean open(War war, Rail r, Faction f) {
		Line.Link l = link(war, r);
		return on() && !r.cut() && owner(war, r) != null && Campaign.friends(f, war.owner(l.a())) && Campaign.friends(f, war.owner(l.b()));
	}

	public static List<Rail> at(War war, WarMap.Site s) {
		List<Rail> out = new ArrayList<>();
		for (Rail r : all(war)) if (link(war, r).touches(s)) out.add(r);
		return out;
	}

	/** Whether a line runs along a front, and somebody should sleep beside it with a rifle. */
	static boolean exposed(War war, Rail r) {
		Line.Link l = link(war, r);
		for (WarMap.Site s : new WarMap.Site[]{l.a(), l.b()}) for (WarMap.Site n : war.map.neighbors(s)) if (War.rivals(war.owner(s), war.owner(n))) return true;
		return false;
	}

	// ---------------------------------------------------------------- time

	public static void tick(War war) {
		if (!on() || war.save.day < 0) return;
		clock = war.world.getTime();
		for (Rail r : war.save.rails.values()) {
			Train t = r.train;
			if (t != null && t.seen != null) Guard.run("a train", () -> move(war, r, t, 1));
			if (r.gang != null && !r.breaks.isEmpty()) Guard.run("a repair crew", () -> {
				if (!r.gang.tick(r.breaks.getFirst())) {
					r.gang.go();
					r.gang = null;
					r.crew = -240; // nobody is keen on being the next one
				}
			});
		}
		build(war);
	}

	/** Some of the line, close to whoever is there to see it. */
	private static void build(War war) {
		int spent = 0;
		for (ServerPlayerEntity p : war.world.getPlayers()) for (Rail r : all(war)) {
			if (r.closed || link(war, r).off(p.getX(), p.getZ()) > 420) continue;
			Line l = line(war, r);
			if (l == null || r.built.size() >= Works.sections(l)) continue;
			int c = l.near(p.getX(), p.getZ(), 170);
			if (c < 0) continue;
			for (int k = 0; k <= 12 && spent < 1; k++) for (int side = -1; side <= 1; side += 2) {
				int s = c / Works.SECTION + k * side;
				if (s < 0 || s >= Works.sections(l) || r.built.contains(s) || spent >= 1 || !r.works.ready(s)) continue;
				if (r.works.taken(s)) {
					r.closed = true;
					scrap(war, r);
					return;
				}
				spent++;
				long began = System.nanoTime();
				r.works.build(s, r::broken);
				slowest = Math.max(slowest, (System.nanoTime() - began) / 1e6);
				r.built.add(s);
			}
			if (spent > 0) return;
		}
	}

	/** Lays the whole of it that can be laid, at once. For tests, and for people who have asked. */
	public static int buildAll(War war, Rail r) {
		Line l = lineNow(war, r);
		int n = 0;
		for (int s = 0; s < Works.sections(l); s++) if (!r.built.contains(s) && r.works.ready(s)) {
			r.works.build(s, r::broken);
			r.built.add(s);
			n++;
		}
		return n;
	}

	/** Trains go on while nobody is there, and while somebody is letting time pass. */
	public static void pass(War war) {
		if (on()) for (Rail r : all(war)) if (!r.closed && (r.train == null || r.train.seen == null)) run(war, r);
	}

	public static void second(War war) {
		if (!on()) return;
		for (Rail r : all(war)) {
			if (r.closed) continue;
			Guard.run("a railway", () -> run(war, r));
			Guard.run("repairs", () -> repair(war, r));
		}
		Guard.run("guard posts", () -> posts(war));
		Guard.run("people with charges", () -> raids(war));
		if (clock % 1200 < 20) Guard.run("the war on rails", () -> strategy(war));
	}

	// ---------------------------------------------------------------- one train

	private static final Kind[] LOCAL = {Kind.LOCO, Kind.TENDER, Kind.COACH, Kind.COACH, Kind.BOXCAR}, GOODS = {Kind.LOCO, Kind.TENDER, Kind.BOXCAR, Kind.BOXCAR, Kind.FLATCAR, Kind.BOXCAR},
			TROOPS = {Kind.LOCO, Kind.TENDER, Kind.COACH, Kind.BOXCAR, Kind.BOXCAR, Kind.FLATCAR}, ARMORED = {Kind.FLATCAR, Kind.GUNWAGON, Kind.BOXCAR, Kind.LOCO, Kind.TENDER, Kind.GUNWAGON};

	/** Half of the length of a car, couplers included. */
	static double half(Kind k) {
		return switch (k) {
			case LOCO -> 3.6;
			case TENDER -> 2.0;
			case BOXCAR -> 2.85;
			case COACH, GUNWAGON -> 3.25;
			case FLATCAR -> 2.65;
			default -> 1.2;
		};
	}

	static double length(Train t) {
		double n = 0;
		for (int i = t.gone; i < t.cars.size(); i++) n += half(t.cars.get(i)) * 2;
		return n;
	}

	/** Puts another set of cars behind it. */
	static void load(Train t, Load l) {
		t.load = l;
		t.cars = new ArrayList<>(List.of(l == Load.LOCAL ? LOCAL : l == Load.GOODS ? GOODS : l == Load.TROOPS ? TROOPS : ARMORED));
		t.gone = 0;
	}

	/** The end that goes first, in blocks from the first station. */
	static double lead(Train t) {
		return t.way == t.face ? t.s : t.s - t.face * length(t);
	}

	private static double middle(Train t) {
		return t.s - t.face * length(t) / 2;
	}

	/** Where its middle has to be for it to stand at a station. */
	private static double stop(Rail r, boolean end) {
		return end ? r.length - Line.STOP : Line.STOP;
	}

	/** Has it standing in one of the two stations. */
	static void park(Rail r, Train t, boolean end) {
		t.way = end ? -1 : 1;
		t.face = t.way;
		t.s = stop(r, end) + t.face * length(t) / 2;
		t.v = 0;
		t.state = State.WAITING;
		t.noticed = t.whistled = false;
	}

	/** @return which station it stands in: 0, 1, or -1 when it is on its way */
	static int standing(Rail r, Train t) {
		if (t.state != State.WAITING) return -1;
		return middle(t) > r.length / 2 ? 1 : 0;
	}

	/** Once a second for every line. */
	private static void run(War war, Rail r) {
		Train t = r.train;
		Faction f = owner(war, r);
		if (t == null) {
			if (f == null || r.cut() || clock < r.next) return;
			t = r.train = new Train();
			t.faction = f.ordinal();
			load(t, R.nextInt(3) == 0 ? Load.GOODS : Load.LOCAL);
			park(r, t, R.nextBoolean());
			t.wait = 20 + R.nextInt(90);
		}
		Train x = t;
		show(war, r, x);
		if (x.seen == null) for (int i = 0; i < 4; i++) if (r.train == x) move(war, r, x, 5);
		if (r.train != x) return;
		switch (x.state) {
			case WAITING -> wait(war, r, x, f);
			case HELD -> {
				x.wait++;
				if (r.breaks.isEmpty() && x.wait > 6) {
					x.state = State.RUNNING;
					x.noticed = false;
				} else if (x.wait > 45 && x.taken == null) { // back to where it came from
					x.way = -x.way;
					x.state = State.RUNNING;
					x.noticed = false;
					announce(war, r, x, "The train goes back. The line is cut.");
				}
				for (Break b : r.breaks) if (!b.known && Math.abs(b.at * r.length - lead(x)) < 90) known(war, r, b);
			}
			case WRECKED -> {
				if (++x.wait > 540 && (x.seen == null || x.wait > 1500)) scrap(war, r);
			}
			default -> { }
		}
	}

	private static void wait(War war, Rail r, Train t, Faction f) {
		boolean end = standing(r, t) == 1;
		WarMap.Site here = end ? link(war, r).b() : link(war, r).a(), there = link(war, r).other(here);
		if (f == null) { // the border has closed in front of it
			t.wait = Math.max(t.wait, 30);
			if (t.load != Load.ARMORED && t.seen == null) load(t, Load.GOODS);
		} else t.faction = f.ordinal();
		t.wait--;
		if (t.taken != null) return;
		Campaign c = Campaign.get();
		if (t.wait > 25 && !t.armies.isEmpty()) t.wait = 25;
		if (t.wait == 20) announce(war, r, t, "The train to " + there.name() + " leaves in twenty seconds.");
		if (t.wait > 0) return;
		if (r.cut() && r.breaks.stream().anyMatch(b -> b.known) || f == null && t.load != Load.ARMORED) {
			t.wait = 20;
			return;
		}
		if (f == null) { // a sortie: out to the gap, a few shells, and back
			if (R.nextInt(4) > 0) {
				t.wait = 60;
				return;
			}
		}
		t.way = end ? -1 : 1;
		if (t.face != t.way && t.load != Load.ARMORED && (t.seen == null || !near(war, r, middle(t), 46))) { // round the engine, while nobody is looking
			double m = middle(t);
			hide(t);
			t.face = t.way;
			t.s = m + t.face * length(t) / 2;
		}
		if (c != null && t.load != Load.LOCAL && t.load != Load.ARMORED && t.cargo <= 0 && t.armies.isEmpty()) {
			City k = c.city(here.id()), q = c.city(there.id());
			double much = Math.max(0, Math.min(k.food * 0.2, k.people * 2));
			if (q.food < k.food) {
				k.food -= much;
				t.cargo = much;
			}
		}
		t.state = State.RUNNING;
		t.noticed = t.whistled = false;
		whistle(war, r, t, 2);
	}

	private static void arrived(War war, Rail r, Train t, boolean end) {
		WarMap.Site s = end ? link(war, r).b() : link(war, r).a();
		t.state = State.WAITING;
		t.v = 0;
		t.wait = t.load == Load.ARMORED ? 150 + R.nextInt(120) : 70 + R.nextInt(60);
		Campaign c = Campaign.get();
		if (c != null) {
			if (t.cargo > 0) {
				c.city(s.id()).food += t.cargo;
				c.city(s.id()).prosperity = Math.min(100, c.city(s.id()).prosperity + 1.5);
				c.realm(t.faction).treasury += t.cargo * 0.04;
			}
			for (int id : t.armies) {
				Army a = c.army(id);
				if (a != null) land(war, r, a, end);
			}
		}
		t.cargo = 0;
		t.armies.clear();
		if (t.taken != null) prize(war, r, t, s);
		if (t.seen == null) load(t, exposed(war, r) && R.nextInt(3) == 0 && !t.cars.isEmpty() ? Load.ARMORED : R.nextInt(5) < 2 ? Load.GOODS : Load.LOCAL);
		double m = stop(r, end);
		t.s = m + t.face * length(t) / 2;
		announce(war, r, t, s.name() + ".");
	}

	/** @param dt how many ticks at once */
	private static void move(War war, Rail r, Train t, int dt) {
		if (t.state == State.RUNNING) {
			Line l = r.line;
			double lead = lead(t), goal = stop(r, t.way > 0) + t.way * length(t) / 2;
			double left = (goal - lead) * t.way, top = t.load.speed * DnConfig.get().rail.speed * (t.gone > 0 ? 0.6 : 1) * (t.boiler < 45 ? 0.55 : 1);
			// what is in the way
			Break gap = null;
			double far = 1e9;
			for (Break b : r.breaks) {
				double d = (edge(r, b, t.way) - lead) * t.way;
				if (d > -1.5 && d < far) {
					far = d;
					gap = b;
				}
			}
			if (l != null && t.seen != null) {
				int c = l.cell(lead);
				if (l.ys[Math.min(l.n - 1, c + 5)] != l.ys[Math.max(0, c - 5)]) top *= (l.ys[Math.min(l.n - 1, c + 5)] > l.ys[Math.max(0, c - 5)]) == t.way > 0 ? 0.8 : 1.08;
				int[] a = l.step(c), z = l.step(Math.max(0, Math.min(l.n - 1, c + t.way * 14)));
				if (a[0] != z[0] || a[1] != z[1]) top *= 0.8;
			}
			ServerPlayerEntity by = driver(t);
			if (by != null) top = drive(war, r, t, by, top);
			else if (t.taken != null) top = 0;
			if (gap != null && by == null) {
				double sight = war.world.isDay() ? war.world.isRaining() ? 38 : 62 : 15; // as far as a carbide lamp goes
				if (t.load == Load.ARMORED) sight *= 1.3;
				if (gap.known || t.noticed || far < sight) {
					if (!t.noticed && t.seen != null) whistle(war, r, t, 4);
					t.noticed = true;
					left = Math.min(left, far - 2);
				}
			}
			double road = (goal - lead) * t.way; // brakes are brakes: a gap that has been seen too late is still there
			double want = Math.min(top, Math.sqrt(Math.max(0, 2 * BRAKE * left)) * 0.96);
			t.v = t.v < want ? Math.min(want, t.v + PULL * dt * (t.v < 0.1 ? 0.7 : 1)) : Math.max(want, t.v - BRAKE * 1.15 * dt);
			double go = Math.min(t.v * dt, Math.max(0, road));
			t.s += t.way * go;
			lead += t.way * go;
			if (gap != null && far - go < 0.4) {
				if (t.v > 0.13) derail(war, r, t, gap);
				else {
					t.v = 0;
					t.state = State.HELD;
					t.wait = 0;
				}
				return;
			}
			if (gap != null && t.noticed && left < 0.6 && t.v < 0.1 || gap != null && t.noticed && t.v < 0.004 && left < 6) {
				t.v = 0;
				t.state = State.HELD;
				t.wait = 0;
				announce(war, r, t, "The rails are gone. Somebody has been here before us.");
				return;
			}
			if (t.seen != null && !t.whistled && left < 90) {
				t.whistled = true;
				whistle(war, r, t, 1);
			}
			double rest = (goal - lead) * t.way; // not "left": stopping short of a gap is not arriving
			if (rest <= 0.15 || rest < 1.2 && t.v < 0.01 && by == null) {
				arrived(war, r, t, t.way > 0);
				return;
			}
			if (l != null) mined(war, r, t, lead);
			if (t.seen != null && t.v > 0.05) sweep(war, r, t, lead);
		}
		if (t.seen != null) {
			place(war, r, t);
			guns(war, r, t);
			if (t.v > 0.04 && r.line != null) Guard.run("the engine", () -> steam(war, t));
		}
	}

	/** The end of a gap that a train going this way reaches first. */
	private static double edge(Rail r, Break b, int way) {
		if (r.line == null) return b.at * r.length;
		int c = r.cell(b.at);
		return r.line.arc(way > 0 ? c : Math.min(r.line.n - 1, c + b.rails - 1));
	}

	// ---------------------------------------------------------------- to be seen

	private static boolean near(War war, Rail r, double s, double reach) {
		if (r.line == null) {
			Line.Link l = link(war, r);
			for (ServerPlayerEntity p : war.world.getPlayers()) if (l.off(p.getX(), p.getZ()) < 460) {
				line(war, r);
				break;
			}
			if (r.line == null) return false;
		}
		double[] at = r.line.at(s);
		for (ServerPlayerEntity p : war.world.getPlayers()) if ((p.getX() - at[0]) * (p.getX() - at[0]) + (p.getZ() - at[2]) * (p.getZ() - at[2]) < reach * reach) return true;
		return false;
	}

	private static void show(War war, Rail r, Train t) {
		double m = middle(t);
		if (t.seen == null) {
			if (!near(war, r, m, SEEN) || !laid(r, t)) return;
			t.seen = new ArrayList<>();
			t.crew = new ArrayList<>();
			if (t.boiler <= 0) t.boiler = 100;
			place(war, r, t);
			man(war, r, t);
		} else if (!near(war, r, m, GONE)) hide(t);
	}

	/** Whether there is anything for it to stand on. */
	private static boolean laid(Rail r, Train t) {
		if (r.line == null) return false;
		int a = r.line.cell(t.s), b = r.line.cell(t.s - t.face * length(t));
		return r.built.contains(a / Works.SECTION) && r.built.contains(b / Works.SECTION);
	}

	static void hide(Train t) {
		if (t.crew != null) for (SoldierEntity s : t.crew) s.discard();
		if (t.seen != null) for (VehicleEntity v : t.seen) if (v != null) v.discard();
		t.seen = null;
		t.crew = null;
	}

	/** Puts one car where it belongs. @param reach from the middle to where its wheels are; @param way which way its front looks */
	static void put(Line l, VehicleEntity v, double s, double reach, int way) {
		double[] a = l.at(s + way * reach), b = l.at(s - way * reach);
		double dx = a[0] - b[0], dy = a[1] - b[1], dz = a[2] - b[2];
		v.railTo((a[0] + b[0]) / 2, (a[1] + b[1]) / 2, (a[2] + b[2]) / 2, (float) Math.toDegrees(Math.atan2(-dx, dz)), (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))));
	}

	private static void place(War war, Rail r, Train t) {
		if (r.line == null || t.state == State.WRECKED) return;
		double at = 0;
		while (t.seen.size() < t.cars.size()) t.seen.add(null);
		for (int i = t.gone; i < t.cars.size(); i++) {
			Kind k = t.cars.get(i);
			double h = half(k), s = t.s - t.face * (at + h);
			at += h * 2;
			VehicleEntity v = t.seen.get(i);
			if (v == null || v.isRemoved()) {
				double[] p = r.line.at(s);
				if (!war.world.isChunkLoaded(MathHelper.floor(p[0]) >> 4, MathHelper.floor(p[2]) >> 4)) continue;
				v = VehicleEntity.spawn(war.world, new Vec3d(p[0], p[1], p[2]), k, Faction.at(t.faction), 0);
				if (v == null) continue;
				v.onRails = true;
				v.train = r.id;
				t.seen.set(i, v);
			}
			put(r.line, v, s, h * 0.62, t.face);
		}
	}

	private static VehicleEntity car(Train t, Kind k) {
		if (t.seen != null) for (VehicleEntity v : t.seen) if (v != null && !v.isRemoved() && v.kind() == k) return v;
		return null;
	}

	/** The driver, the fireman, and whoever is sitting on it with a gun. */
	private static void man(War war, Rail r, Train t) {
		Faction f = Faction.at(t.faction);
		boolean war_ = exposed(war, r);
		for (VehicleEntity v : t.seen) {
			if (v == null) continue;
			int n = switch (v.kind()) {
				case LOCO -> t.taken == null ? 2 : 0;
				case GUNWAGON -> 3;
				case BOXCAR -> t.load == Load.TROOPS || t.load == Load.ARMORED ? 4 : war_ && t.load == Load.GOODS ? 1 : 0;
				case FLATCAR -> t.load == Load.TROOPS ? 3 : t.load == Load.GOODS && war_ ? 2 : 0;
				case COACH -> t.load == Load.TROOPS ? 4 : 2;
				default -> 0;
			};
			for (int i = 0; i < n; i++) {
				boolean crew = v.kind() == Kind.LOCO, people = v.kind() == Kind.COACH && t.load == Load.LOCAL;
				SoldierEntity s = SoldierEntity.spawn(war.world, Mc.pos(v).add(0, 1, 0), f, crew || people ? SoldierEntity.Role.CIVILIAN : v.kind() == Kind.GUNWAGON && i == 0 ? SoldierEntity.Role.GUNNER : SoldierEntity.Role.REGULAR, -3);
				if (s == null) continue;
				if (crew) s.addCommandTag("engine");
				s.startRiding(v);
				t.crew.add(s);
			}
		}
	}

	/** Smoke, and what the wheels say. */
	private static void steam(War war, Train t) {
		VehicleEntity v = car(t, Kind.LOCO);
		if (v == null) return;
		if (clock % 2 == 0) {
			Vec3d f = Vec3d.fromPolar(0, v.getYaw()), at = Mc.pos(v).add(f.multiply(2.5)).add(0, 3, 0);
			war.world.spawnParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, at.x, at.y, at.z, 1, 0.1, 0.1, 0.1, 0.02);
			if (clock % 6 == 0) war.world.spawnParticles(ParticleTypes.CLOUD, v.getX() + f.x * 2.6, v.getY() + 0.5, v.getZ() + f.z * 2.6, 2, 0.7, 0.1, 0.7, 0.01);
		}
	}

	private static void whistle(War war, Rail r, Train t, int times) {
		VehicleEntity v = car(t, Kind.LOCO);
		if (v == null) return;
		for (int i = 0; i < times; i++) {
			int k = i;
			com.doctornowhere.war.Roads.later(1 + i * (times > 2 ? 9 : 26), () -> {
				if (v.isRemoved()) return;
				for (ServerPlayerEntity p : war.world.getPlayers()) if (p.squaredDistanceTo(v) < 260 * 260) Net.sound(p, times > 2 || k == 0 && times == 2 ? "train_toot" : "train_whistle", Mc.pos(v).add(0, 2.5, 0), 9F, 1F);
			});
		}
	}

	/** To everybody at the train and at the station. */
	private static void announce(War war, Rail r, Train t, String s) {
		if (t.seen == null || r.line == null) return;
		double[] at = r.line.at(middle(t));
		for (ServerPlayerEntity p : war.world.getPlayers()) if (p.squaredDistanceTo(at[0], at[1], at[2]) < 40 * 40) p.sendMessage(Text.literal(s).formatted(Formatting.GOLD), true);
	}

	// ---------------------------------------------------------------- driving it

	private static ServerPlayerEntity driver(Train t) {
		VehicleEntity v = car(t, Kind.LOCO);
		return v != null && v.getFirstPassenger() instanceof ServerPlayerEntity p ? p : null;
	}

	/** Forward opens it up, back brakes. Nobody steers a train. */
	private static double drive(War war, Rail r, Train t, ServerPlayerEntity p, double top) {
		var in = p.getPlayerInput();
		if (in.forward()) t.want = Math.min(1.25, t.want + 0.012);
		if (in.backward()) t.want = Math.max(0, t.want - 0.03);
		if (in.jump() && clock % 34 < 1) whistle(war, r, t, 1);
		if (clock % 5 == 0) p.sendMessage(Text.literal("Steam " + (int) (t.want * 80) + "%   " + (int) (t.v * 72) + " km/h   boiler " + (int) t.boiler + "%").formatted(t.boiler < 45 ? Formatting.RED : Formatting.GRAY), true);
		if (t.want > 1.1 && clock % 40 == 0 && R.nextInt(5) == 0) t.boiler -= 1; // it was never meant to
		return top * t.want;
	}

	/** Somebody has climbed up. @return what to tell him, or null when he has to stay down */
	public static String climb(ServerPlayerEntity p, VehicleEntity v) {
		War war = War.get();
		Rail r = war == null || v.train < 0 ? null : war.save.rails.get(v.train);
		Train t = r == null ? null : r.train;
		if (t == null || t.state == State.WRECKED) return null;
		Faction f = Faction.at(t.faction);
		boolean foe = war.angryTo(f, p);
		if (v.kind() == Kind.LOCO) {
			boolean crew = v.getPassengerList().stream().anyMatch(e -> e instanceof SoldierEntity s && s.isAlive());
			if (crew) {
				p.sendMessage(Text.literal(foe ? "Its crew is still on it." : "\"Get down from there. This is not a toy.\""), true);
				return null;
			}
			t.taken = p.getUuidAsString();
			if (t.state != State.RUNNING) {
				int s = standing(r, t);
				if (s >= 0) t.way = s == 1 ? -1 : 1;
				t.state = State.RUNNING;
				t.noticed = false;
				t.want = 0;
			}
			if (!foe && !f.id.equals(war.person(p).faction)) {
				war.standing(p, f, -25);
				war.outrage(p, f, 600);
			}
			return "Forward for more steam, back to brake, jump for the whistle. Bring it to a station of your own people.";
		}
		if (t.load == Load.LOCAL && !foe && v.kind() == Kind.COACH && t.state != State.HELD && !f.id.equals(war.person(p).faction)) {
			if (!Life.pay(p, Items.EMERALD, 2)) {
				p.sendMessage(Text.literal("A ticket is two emeralds."), true);
				return null;
			}
		}
		Line.Link l = link(war, r);
		WarMap.Site to = t.state == State.WAITING ? standing(r, t) == 1 ? l.a() : l.b() : t.way > 0 ? l.b() : l.a();
		return "To " + to.name() + (t.state == State.WAITING ? ", in " + (int) Math.max(1, t.wait) + " seconds" : "") + ". Crouch to jump off.";
	}

	private static void prize(War war, Rail r, Train t, WarMap.Site s) {
		ServerPlayerEntity p = war.server.getPlayerManager().getPlayer(UUID.fromString(t.taken));
		t.taken = null;
		Faction was = Faction.at(t.faction), now = war.owner(s);
		if (p == null || war.angryTo(now, p)) return;
		VehicleEntity v = car(t, Kind.LOCO);
		if (v != null) p.stopRiding();
		if (was == now) {
			p.sendMessage(Text.literal("\"You have brought it back. We will not ask.\""), false);
			return;
		}
		int pay = (int) (70 * DnConfig.get().missions.pay);
		Life.reward(p, pay);
		war.standing(p, now, 25);
		war.standing(p, was, -25);
		t.faction = now.ordinal();
		war.news("Somebody drove an engine of " + War.title(was) + " into " + s.name() + ". They are still painting it.");
		p.sendMessage(Text.literal("They want to know how you did it. " + pay + " emeralds.").formatted(Formatting.GOLD), false);
	}

	// ---------------------------------------------------------------- what it meets

	/** Nobody stops a train by standing in front of it. */
	private static void sweep(War war, Rail r, Train t, double lead) {
		double[] a = r.line.at(lead + t.way * 0.6);
		Box b = new Box(a[0] - 1.1, a[1] - 0.2, a[2] - 1.1, a[0] + 1.1, a[1] + 2.4, a[2] + 1.1);
		Vec3d push = new Vec3d(a[0] - r.line.at(lead - t.way)[0], 0, a[2] - r.line.at(lead - t.way)[2]).normalize();
		for (LivingEntity e : war.world.getEntitiesByClass(LivingEntity.class, b, e -> e.isAlive() && !e.hasVehicle() && !e.isSpectator())) {
			e.damage(war.world, Ballistics.source(war.world, Ballistics.MAULED, car(t, Kind.LOCO)), (float) (e instanceof ServerPlayerEntity ? 5 + t.v * 14 : 20 + t.v * 90));
			Vec3d side = push.rotateY(R.nextBoolean() ? 1.1F : -1.1F);
			e.setVelocity(side.x * (0.4 + t.v), 0.35, side.z * (0.4 + t.v));
			e.velocityDirty = true;
			if (e instanceof ServerPlayerEntity p) Net.sound(p, "thud", p.getEyePos(), 1F, 0.8F);
		}
		// planks, carts and fences: they are not in the way for long
		if (clock % 2 == 0) for (BlockPos p : BlockPos.iterate(MathHelper.floor(a[0] - 0.8), MathHelper.floor(a[1] + 0.4), MathHelper.floor(a[2] - 0.8), MathHelper.floor(a[0] + 0.8), MathHelper.floor(a[1] + 2.2), MathHelper.floor(a[2] + 0.8))) {
			var s = war.world.getBlockState(p);
			if (s.isOf(ModBlocks.TRACK) || s.getCollisionShape(war.world, p).isEmpty()) continue;
			float hard = s.getHardness(war.world, p);
			if (hard >= 0 && hard < 3.6F) {
				war.world.breakBlock(p.toImmutable(), true);
				t.v *= 0.93;
			} else if (t.v > 0.2) {
				Break g = new Break((double) r.line.cell(lead) / (r.line.n - 1), 1, false, "", clock);
				r.breaks.add(g);
				derail(war, r, t, g);
				return;
			} else {
				t.v = 0;
				t.state = State.HELD;
				t.wait = 0;
				return;
			}
		}
	}

	private static void mined(War war, Rail r, Train t, double lead) {
		if (CHARGES.isEmpty()) return;
		int c = r.line.cell(lead);
		for (Charge x : List.copyOf(CHARGES)) if (x.rail == r.id && !x.wire && (c - x.cell) * t.way >= 0 && Math.abs(c - x.cell) < 14) blow(war, x);
	}

	/** Off the rails, all of it or the first part of it. */
	static void derail(War war, Rail r, Train t, Break b) {
		double fast = t.v;
		known(war, r, b);
		t.state = State.WRECKED;
		if (t.seen != null && r.line != null) {
			double[] at = r.line.at(MathHelper.clamp(t.s, 0, r.length));
			com.doctornowhere.story.Story.saw(war, new Vec3d(at[0], at[1], at[2]), 130, "wreck");
		}
		t.v = 0;
		t.wait = 0;
		Campaign c = Campaign.get();
		Line.Link l = link(war, r);
		double[] at = r.line == null ? null : r.line.at(lead(t));
		if (c != null) for (int id : t.armies) {
			Army a = c.army(id);
			if (a == null) continue;
			int n = 0;
			for (var q : a.squads) for (int i = q.size() - 1; i >= 0; i--) if (R.nextDouble() < 0.06 + fast * 0.35) {
				q.men.remove(i);
				n++;
			}
			a.lost += n;
			off(war, r, a, at == null ? null : new Vec3d(at[0], at[1], at[2]));
			war.news("The " + a.name + " were on the train that went off the rails between " + l.a().name() + " and " + l.b().name() + ". " + n + " of them are dead.");
		}
		else war.news("A train has gone off the rails between " + l.a().name() + " and " + l.b().name() + ".");
		if (t.armies.isEmpty()) war.news("A train has gone off the rails between " + l.a().name() + " and " + l.b().name() + ".");
		t.armies.clear();
		if (t.seen == null || r.line == null) {
			r.train = null;
			r.next = clock + 20 * 60 * 6;
			return;
		}
		List<VehicleEntity> order = new ArrayList<>(t.seen);
		if (t.way != t.face) java.util.Collections.reverse(order);
		int k = 0, thrown = Math.max(1, (int) Math.round(fast * 9));
		for (VehicleEntity v : order) {
			if (v == null || v.isRemoved()) continue;
			for (Entity e : List.copyOf(v.getPassengerList())) {
				if (k < thrown + 1) {
					e.stopRiding();
					Vec3d side = Vec3d.fromPolar(0, v.getYaw() + (R.nextBoolean() ? 80 : -80)).multiply(0.5 + fast);
					e.setVelocity(side.x, 0.4, side.z);
					e.velocityDirty = true;
					if (e instanceof LivingEntity x) x.damage(war.world, Ballistics.source(war.world, Ballistics.MAULED, null), (float) (e instanceof ServerPlayerEntity ? 4 + fast * 12 : 6 + fast * R.nextInt(60)));
				}
			}
			if (k < thrown) {
				int side = (k & 1) == 0 ? 1 : -1;
				v.derail(side * (float) (k == 0 ? 34 + fast * 60 : 18 + R.nextInt(60)), side * (0.9 + fast * 2.2 + R.nextDouble()), (float) (R.nextInt(50) - 25) * side, fast * (4 - k));
				if (v.kind() == Kind.BOXCAR || v.kind() == Kind.FLATCAR) v.stores = 4;
				if (v.kind() == Kind.LOCO) {
					Vec3d p = Mc.pos(v);
					com.doctornowhere.war.Roads.later(14, () -> {
						Blast.at(war.world, v, p.add(0, 1.2, 0), 2.2F, false, false);
						war.world.spawnParticles(ParticleTypes.CLOUD, p.x, p.y + 1.5, p.z, 90, 1.6, 1, 1.6, 0.18);
					});
				}
			} else if (v.kind() == Kind.BOXCAR) v.stores = 3;
			k++;
		}
		for (SoldierEntity s : t.crew) if (s.isAlive() && !s.hasVehicle() && s.role().fights) s.station(null, 1);
		for (ServerPlayerEntity p : war.world.getPlayers()) if (at != null && p.squaredDistanceTo(at[0], at[1], at[2]) < 240 * 240) {
			Net.sound(p, "train_crash", new Vec3d(at[0], at[1], at[2]), 10F, 1F);
			if (p.squaredDistanceTo(at[0], at[1], at[2]) < 50 * 50) Net.effect(p, "shake", 16);
		}
	}

	/** Somebody is shooting at it. */
	public static void hit(VehicleEntity v, float amount, Entity by, boolean blast) {
		War war = War.get();
		Rail r = war == null ? null : war.save.rails.get(v.train);
		Train t = r == null ? null : r.train;
		if (t == null || t.state == State.WRECKED) return;
		if (v.kind() == Kind.LOCO) {
			t.boiler -= amount * (blast ? 0.5F : 0.05F) * (t.load == Load.ARMORED ? 0.45F : 1);
			if (t.boiler <= 0) {
				Break b = new Break(r.line == null ? 0.5 : (double) r.line.cell(lead(t)) / (r.line.n - 1), 1, false, by instanceof ServerPlayerEntity p ? p.getGameProfile().name() : "", clock);
				r.breaks.add(b);
				r.works.hole(r.cell(b.at));
				t.v = Math.max(t.v, 0.12);
				derail(war, r, t, b);
			}
		}
		if (by instanceof ServerPlayerEntity p) {
			Faction f = Faction.at(t.faction);
			if (!war.angryTo(f, p)) war.standing(p, f, -10);
			war.outrage(p, f, 420);
		}
		for (SoldierEntity s : t.crew == null ? List.<SoldierEntity>of() : t.crew) if (by instanceof LivingEntity e && s.isAlive() && s.role().fights && s.getTarget() == null && s.squaredDistanceTo(e) < 80 * 80) s.setTarget(e);
	}

	/** The cannons of an armored train. */
	private static void guns(War war, Rail r, Train t) {
		if (t.load != Load.ARMORED || t.state == State.WRECKED || clock % 5 != 0) return;
		for (VehicleEntity v : t.seen) if (v != null && !v.isRemoved() && v.kind() == Kind.GUNWAGON && v.getPassengerList().stream().anyMatch(e -> e instanceof SoldierEntity)) v.wagon(war.world);
	}

	// ---------------------------------------------------------------- armies on it

	/**
	 * Whoever has to go from one city to the next takes the train if there is one: that is how a million people were moved
	 * in two weeks in August 1914, and why everybody has looked at timetables ever since.
	 * @return whether this army is not to walk just now
	 */
	public static boolean carries(Campaign c, Army a) {
		War war = c.war;
		if (!on() || !DnConfig.get().rail.armies) return false;
		if (a.rail >= 0) {
			Rail r = war.save.rails.get(a.rail);
			Train t = r == null ? null : r.train;
			if (r == null || r.closed || t != null && t.state == State.WRECKED || !(t != null && t.armies.contains(a.id)) && (!open(war, r, Faction.at(a.faction)) || c.save.clock - a.railSince > 260)) {
				a.rail = -1;
				a.path = null;
				if (t != null) t.armies.remove((Integer) a.id);
				return false;
			}
			if (t == null) return true;
			if (t.armies.contains(a.id)) {
				double[] at = r.line != null ? r.line.at(MathHelper.clamp(middle(t), 0, r.length)) : null;
				Line.Link l = link(war, r);
				double f = MathHelper.clamp(middle(t) / r.length, 0, 1);
				a.x = at != null ? at[0] : l.a().x() + (l.b().x() - l.a().x()) * f;
				a.z = at != null ? at[2] : l.a().z() + (l.b().z() - l.a().z()) * f;
				return true;
			}
			WarMap.Site here = a.railFrom == link(war, r).b().id() ? link(war, r).b() : link(war, r).a();
			int s = standing(r, t);
			if (s < 0 || t.taken != null || (s == 1) != (here.id() == link(war, r).b().id())) return true;
			if (t.load != Load.TROOPS && t.seen != null && near(war, r, middle(t), 30) && t.wait > 4) return true;
			if (t.load != Load.TROOPS) {
				double m = middle(t);
				hide(t);
				load(t, Load.TROOPS);
				t.s = m + t.face * length(t) / 2;
				t.wait = 24;
			}
			t.armies.add(a.id);
			announce(war, r, t, "Soldiers. Everybody else can wait.");
			return true;
		}
		if (a.order != Army.Order.MARCH || a.raids >= 0 || a.escort != null || a.seen != null || a.travelled > 30 || a.route.size() < 2) return false;
		WarMap.Site from = war.map.near(a.x, a.z, 100);
		if (from == null || from.size() == WarMap.Size.VILLAGE) return false;
		Rail best = null;
		int far = 0;
		for (Rail r : at(war, from)) {
			int k = a.route.indexOf(link(war, r).other(from).id());
			if (k > far && open(war, r, Faction.at(a.faction))) {
				far = k;
				best = r;
			}
		}
		if (best == null) return false;
		a.rail = best.id;
		a.railFrom = from.id();
		a.railSince = c.save.clock;
		return true;
	}

	private static void land(War war, Rail r, Army a, boolean end) {
		WarMap.Site s = end ? link(war, r).b() : link(war, r).a();
		a.x = s.x();
		a.z = s.z();
		off(war, r, a, null);
	}

	/** Down from the cars, and on from here on foot. */
	private static void off(War war, Rail r, Army a, Vec3d at) {
		if (at != null) {
			a.x = at.x;
			a.z = at.z;
		}
		a.rail = -1;
		WarMap.Site to = war.map.byId(a.target);
		Campaign c = Campaign.get();
		if (c == null || to == null) return;
		if (c.send(a, to, Army.Order.MARCH) != null) c.release(a);
	}

	/** How far an army is from the last station that still gets trains, in blocks: nobody in 1914 could go much further than eighty miles from his. */
	public static double railhead(War war, Faction f, double x, double z) {
		double best = 1e9;
		if (on()) for (Rail r : all(war)) if (open(war, r, f)) for (WarMap.Site s : new WarMap.Site[]{link(war, r).a(), link(war, r).b()}) best = Math.min(best, Math.hypot(s.x() - x, s.z() - z));
		return best;
	}

	// ---------------------------------------------------------------- cutting it

	private static Rail railAt(War war, BlockPos p) {
		for (Rail r : all(war)) if (r.line != null && link(war, r).off(p.getX(), p.getZ()) < 420) {
			int c = exact(r.line, p);
			if (c >= 0) return r;
		}
		return null;
	}

	private static int exact(Line l, BlockPos p) {
		for (int i = 0; i < l.n; i++) if (l.xs[i] == p.getX() && l.zs[i] == p.getZ() && Math.abs(l.ys[i] - p.getY()) < 2) return i;
		return -1;
	}

	/** One rail has been taken up by hand. */
	public static void torn(ServerPlayerEntity p, BlockPos at) {
		War war = War.get();
		if (war == null || p.getEntityWorld() != war.world || !on()) return;
		Rail r = railAt(war, at);
		if (r == null) return;
		int c = exact(r.line, at);
		if (r.broken(c)) return;
		cut(war, r, c, 1, false, p.getGameProfile().name(), false);
		blame(war, r, p, 6);
	}

	private static void blame(War war, Rail r, ServerPlayerEntity p, int much) {
		Line.Link l = link(war, r);
		for (WarMap.Site s : new WarMap.Site[]{l.a(), l.b()}) {
			Faction f = war.owner(s);
			boolean seen = !war.world.getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(48), e -> e.isAlive() && e.faction() == f && e.canSee(p)).isEmpty();
			if (seen) {
				war.standing(p, f, -much * 2);
				war.outrage(p, f, 420);
			}
			String mine = war.person(p).faction;
			if (mine != null && War.rivals(Faction.byId(mine), f)) war.standing(p, Faction.byId(mine), much / 2);
		}
	}

	static Break cut(War war, Rail r, int cell, int rails, boolean bridge, String by, boolean ruined) {
		// next to an old one: the same gap, only longer
		for (Break b : r.breaks) {
			int c = r.cell(b.at);
			if (cell + rails >= c - 2 && cell <= c + b.rails + 2) {
				int from = Math.min(c, cell), to = Math.max(c + b.rails, cell + rails);
				b.at = (double) from / (r.line.n - 1);
				b.rails = to - from;
				b.bridge |= bridge;
				b.ruined |= ruined;
				for (int i = from; i < to; i++) r.works.hole(i);
				return b;
			}
		}
		Break b = new Break(r.line == null ? 0.5 : (double) cell / (r.line.n - 1), rails, bridge, by, clock);
		b.ruined = ruined;
		r.breaks.add(b);
		if (r.line != null) for (int i = 0; i < rails; i++) {
			int c = Math.min(r.line.n - 1, cell + i);
			if (!war.world.isChunkLoaded(r.line.xs[c] >> 4, r.line.zs[c] >> 4)) continue;
			r.works.hole(c);
			if (bridge) r.works.deck(c, false);
		}
		return b;
	}

	/** Whoever leaves takes the rails with him, or at least makes sure that nobody else can use them. */
	public static void ruin(War war, Rail r, WarMap.Site t, String by) {
		boolean end = link(war, r).b().id() == t.id();
		double at = end ? 0.86 : 0.1;
		Break b;
		if (r.line != null) b = cut(war, r, (int) (at * (r.line.n - 1)), 14, false, by, true);
		else {
			b = new Break(at, 14, false, by, clock);
			b.ruined = true;
			r.breaks.add(b);
		}
		known(war, r, b);
	}

	private static void known(War war, Rail r, Break b) {
		if (b.known) return;
		b.known = true;
		Line.Link l = link(war, r);
		war.news("The line between " + l.a().name() + " and " + l.b().name() + " is cut" + (b.bridge ? ". The bridge is gone" : "") + (b.ruined ? ", and the rails are hanging in the trees" : "") + ".");
	}

	/** @param wire set off by hand, by somebody who has the patience to let the empty cars go by */
	public static boolean plant(ServerPlayerEntity p, BlockPos at, boolean wire) {
		War war = War.get();
		if (war == null || p.getEntityWorld() != war.world || !on()) return false;
		Rail r = railAt(war, at);
		if (r == null) return false;
		int c = exact(r.line, at);
		if (CHARGES.stream().anyMatch(x -> x.rail == r.id && Math.abs(x.cell - c) < 2)) {
			p.sendMessage(Text.literal("There is one already."), true);
			return false;
		}
		CHARGES.add(new Charge(r.id, c, p.getUuid(), wire, at.toImmutable()));
		Net.sound(p, "minecraft:block.gravel.place", Vec3d.ofCenter(at), 1F, 0.8F);
		if (wire) {
			if (Life.count(p, ModItems.EXPLODER) == 0) p.giveItemStack(new ItemStack(ModItems.EXPLODER));
			p.sendMessage(Text.literal("Wired. Get away from it, and push the handle when the engine is over it."), true);
		} else p.sendMessage(Text.literal("It goes off under the first wheels. Crouch while you set it if you would rather do that yourself."), true);
		return true;
	}

	/** The handle goes down. */
	public static boolean push(ServerPlayerEntity p) {
		War war = War.get();
		boolean any = false;
		if (war != null) for (Charge x : List.copyOf(CHARGES)) if (x.wire && x.by.equals(p.getUuid()) && p.squaredDistanceTo(Vec3d.ofCenter(x.at)) < 110 * 110) {
			blow(war, x);
			any = true;
		}
		return any;
	}

	private static void blow(War war, Charge x) {
		CHARGES.remove(x);
		Rail r = war.save.rails.get(x.rail);
		if (r == null || r.line == null) return;
		ServerPlayerEntity by = war.server.getPlayerManager().getPlayer(x.by);
		boolean bridge = r.works.timber(x.cell);
		Break b = cut(war, r, Math.max(0, x.cell - (bridge ? 3 : 1)), bridge ? 7 : 3, bridge, by == null ? "" : by.getGameProfile().name(), false);
		Blast.at(war.world, by, Vec3d.ofCenter(x.at).add(0, 0.6, 0), 3.4F, false, false);
		if (by != null) blame(war, r, by, 14);
		Train t = r.train;
		if (t == null || t.seen == null || t.state == State.WRECKED) return;
		// which car is over it
		double at = r.line.arc(x.cell), k = 0;
		for (int i = t.gone; i < t.cars.size(); i++) {
			double h = half(t.cars.get(i)), m = t.s - t.face * (k + h);
			k += h * 2;
			if (Math.abs(m - at) > h + 1.2) continue;
			if (t.cars.get(i) == Kind.FLATCAR && i == t.gone && t.cars.size() - t.gone > 1) { // that is what it is there for
				VehicleEntity v = t.seen.get(i);
				if (v != null) v.derail(50, 2.2, 30, 0.5);
				t.gone++;
				t.s -= t.face * h * 2;
				t.v *= 0.3;
				t.noticed = true;
				announce(war, r, t, "It was only the empty car. They are still coming.");
				return;
			}
			t.v = Math.max(t.v, 0.3);
			derail(war, r, t, b);
			return;
		}
		if (t.state == State.RUNNING) t.noticed = true;
	}

	// ---------------------------------------------------------------- putting it back

	private static void repair(War war, Rail r) {
		if (r.breaks.isEmpty()) {
			r.crew = -1;
			if (r.gang != null) r.gang.go();
			r.gang = null;
			return;
		}
		Faction f = owner(war, r);
		Break b = r.breaks.getFirst();
		if (!b.known && clock - b.since > 20 * 150) known(war, r, b);
		if (r.crew < -1) {
			r.crew++;
			return;
		}
		if (f == null || !b.known || r.train != null && r.train.state == State.WRECKED && r.train.wait < 200) return;
		boolean fromEnd = b.at > 0.5;
		if (r.crew < 0) { // forty seconds to get everybody out of bed, then the way there
			r.crew = b.rails * (b.bridge ? 11 : 5) * (b.ruined ? 1.8 : 1) * DnConfig.get().rail.repairs + 10;
			b.since = clock + (long) (20 * (40 + Math.min(b.at, 1 - b.at) * r.length / 5.2));
			return;
		}
		boolean near = near(war, r, b.at * r.length, 170);
		if (near && r.gang == null && r.line != null && clock > b.since - 20 * 35) {
			double s = MathHelper.clamp(b.at * r.length + (fromEnd ? 130 : -130), 8, r.length - 8);
			if (r.train != null && r.train.seen != null && Math.abs(middle(r.train) - s) < 30) s = MathHelper.clamp(b.at * r.length + (fromEnd ? 30 : -30), 8, r.length - 8);
			int c = r.line.cell(s);
			if (r.built.contains(c / Works.SECTION) && war.world.isChunkLoaded(r.line.xs[c] >> 4, r.line.zs[c] >> 4)) r.gang = new RepairCrew(war, r, f, fromEnd, s);
		} else if (!near && r.gang != null) {
			r.gang.go();
			r.gang = null;
		}
		if (r.gang == null && !near && clock > b.since) r.crew--;
		if (r.crew > 0) return;
		// one rail, or all of them when nobody is there to count
		int c = r.cell(b.at) + (fromEnd ? b.rails - 1 : 0);
		if (r.line != null && near) {
			lay(war, r, b, fromEnd);
			r.crew = b.rails > 0 ? (b.bridge ? 11 : 5) * (b.ruined ? 1.8 : 1) * DnConfig.get().rail.repairs : -1;
		} else {
			while (b.rails > 0) lay(war, r, b, fromEnd);
			r.crew = -1;
		}
		if (b.rails <= 0) mended(war, r, b);
	}

	private static void lay(War war, Rail r, Break b, boolean fromEnd) {
		if (r.line != null) {
			int c = r.cell(b.at) + (fromEnd ? b.rails - 1 : 0);
			if (c < r.line.n && war.world.isChunkLoaded(r.line.xs[c] >> 4, r.line.zs[c] >> 4) && r.built.contains(c / Works.SECTION)) {
				if (b.bridge) r.works.deck(c, true);
				r.works.rail(c);
			} else r.built.remove(c / Works.SECTION); // somebody will see to it when the place is there again
			if (!fromEnd) b.at = (double) (r.cell(b.at) + 1) / (r.line.n - 1);
		}
		b.rails--;
	}

	private static void mended(War war, Rail r, Break b) {
		r.breaks.remove(b);
		if (!r.breaks.isEmpty()) return;
		Line.Link l = link(war, r);
		war.news("Trains run again between " + l.a().name() + " and " + l.b().name() + ".");
		if (r.train != null && r.train.state == State.WRECKED && r.train.wait > 200) scrap(war, r);
		r.next = Math.min(r.next, clock + 20 * 60);
	}

	/** Somebody with a rail on his shoulder. @return whether it has been used */
	public static boolean mend(ServerPlayerEntity p, BlockPos at) {
		War war = War.get();
		if (war == null || p.getEntityWorld() != war.world || !on()) return false;
		for (Rail r : all(war)) if (r.line != null && !r.breaks.isEmpty()) for (Break b : r.breaks) {
			int c = r.cell(b.at), e = Math.min(r.line.n - 1, c + b.rails - 1);
			boolean first = p.squaredDistanceTo(Vec3d.ofCenter(r.line.rail(c))) < 25, last = p.squaredDistanceTo(Vec3d.ofCenter(r.line.rail(e))) < 25;
			if (!first && !last) continue;
			lay(war, r, b, !first);
			Net.sound(p, "minecraft:block.anvil.place", Vec3d.ofCenter(at), 0.6F, 1.3F);
			Skill.MECHANICS.learn(p, 4);
			Faction f = owner(war, r);
			if (f != null && !war.angryTo(f, p)) {
				Life.reward(p, Math.max(1, (int) (3 * DnConfig.get().missions.pay)));
				war.standing(p, f, 1);
			}
			int left = b.rails;
			if (left <= 0) mended(war, r, b);
			p.sendMessage(Text.literal(left <= 0 ? "That was the last one. Trains can run again." : left + (left == 1 ? " rail is" : " rails are") + " still missing."), true);
			return true;
		}
		p.sendMessage(Text.literal("There is no gap here that it would fit into."), true);
		return false;
	}

	private static void scrap(War war, Rail r) {
		if (r.train != null) {
			hide(r.train);
			Campaign c = Campaign.get();
			if (c != null) for (int id : r.train.armies) if (c.army(id) != null) c.army(id).rail = -1;
		}
		r.train = null;
		r.next = clock + 20 * 90;
	}

	// ---------------------------------------------------------------- guard posts

	private static void posts(War war) {
		for (Rail r : all(war)) {
			if (r.line == null) continue;
			for (ServerPlayerEntity p : war.world.getPlayers()) {
				int c = r.line.near(p.getX(), p.getZ(), 110);
				if (c < 0) continue;
				for (int i = Math.max(0, c - 110); i < Math.min(r.line.n, c + 110); i++) if (Works.post(r.line, i) && r.built.contains(i / Works.SECTION)) guard(war, r, i);
			}
		}
		POSTS.entrySet().removeIf(e -> {
			e.getValue().removeIf(s -> !s.isAlive() || s.isRemoved());
			if (e.getValue().isEmpty()) return true;
			for (ServerPlayerEntity p : war.world.getPlayers()) if (p.squaredDistanceTo(e.getValue().getFirst()) < 150 * 150) return false;
			e.getValue().forEach(Entity::discard);
			MANNED.remove(e.getKey());
			return true;
		});
	}

	private static void guard(War war, Rail r, int i) {
		long key = (long) r.id << 32 | i;
		if (POSTS.containsKey(key) || MANNED.getOrDefault(key, -99999L) > clock - 20 * 60 * 8 || !exposed(war, r)) return;
		Line.Link l = link(war, r);
		Faction f = war.owner(i < r.line.n / 2 ? l.a() : l.b());
		if (f == Faction.FORSAKEN) return;
		BlockPos c = Works.post(war.world, r.line, i);
		if (!war.world.isChunkLoaded(c.getX() >> 4, c.getZ() >> 4)) return;
		int y = c.getY() + 8;
		while (y > c.getY() - 9 && !war.world.getBlockState(new BlockPos(c.getX(), y, c.getZ())).isOf(net.minecraft.block.Blocks.SPRUCE_PLANKS)) y--;
		if (y <= c.getY() - 9) return;
		List<SoldierEntity> in = new ArrayList<>();
		double[][] at = {{0.5, 1, 0.5}, {0.5, -3.95, 0.5}, {-0.5, 1, 1.5}};
		for (int k = 0; k < 3; k++) {
			Vec3d v = new Vec3d(c.getX() + at[k][0], y + at[k][1], c.getZ() + at[k][2]);
			SoldierEntity s = SoldierEntity.spawn(war.world, v, f, k == 0 ? SoldierEntity.Role.GUNNER : SoldierEntity.Role.REGULAR, -3);
			if (s == null) continue;
			s.station(v, 0.8);
			in.add(s);
		}
		if (!in.isEmpty()) POSTS.put(key, in);
		MANNED.put(key, (long) clock);
	}

	// ---------------------------------------------------------------- the war about it

	/** Once a minute: who would like which line not to work. */
	private static void strategy(War war) {
		if (!DnConfig.get().rail.sabotage || war.truce()) return;
		List<Rail> want = new ArrayList<>();
		Map<Rail, Faction> by = new HashMap<>();
		for (Rail r : all(war)) {
			Faction f = owner(war, r);
			if (f == null || r.cut()) continue;
			Line.Link l = link(war, r);
			for (WarMap.Site s : new WarMap.Site[]{l.a(), l.b()}) for (WarMap.Site n : war.map.neighbors(s)) {
				Faction o = war.owner(n);
				if (War.rivals(o, f) && !war.town(n).overrun && !by.containsKey(r)) {
					by.put(r, o);
					want.add(r);
					Campaign c = Campaign.get();
					if (c != null && (c.besieged(l.a().id()) || c.besieged(l.b().id()))) for (int i = 0; i < 4; i++) want.add(r); // before anything else, the road by which help comes
				}
			}
		}
		if (want.isEmpty() || R.nextInt(100) > 34) return;
		Rail r = want.get(R.nextInt(want.size()));
		raid(war, r, by.get(r), 0.15 + R.nextDouble() * 0.7);
	}

	/** A few people with a charge set out for a line. */
	public static void raid(War war, Rail r, Faction by, double where) {
		if (near(war, r, where * r.length, 190) && r.line != null) {
			Raid x = new Raid();
			x.rail = r.id;
			x.by = by;
			x.cell = r.cell(where);
			if (!r.built.contains(x.cell / Works.SECTION)) return;
			BlockPos at = r.line.rail(x.cell);
			int[] t = r.line.step(x.cell);
			int side = R.nextBoolean() ? 1 : -1;
			for (int i = 0; i < 5; i++) {
				var v = Mc.standNear(war.world, new Vec3d(at.getX() - t[1] * side * 34 + R.nextInt(5), at.getY(), at.getZ() + t[0] * side * 34 + R.nextInt(5)), 2F);
				SoldierEntity s = v.isEmpty() ? null : SoldierEntity.spawn(war.world, v.get(), by, i == 0 ? SoldierEntity.Role.OFFICER : SoldierEntity.Role.REGULAR, -3);
				if (s != null) x.people.add(s);
			}
			if (!x.people.isEmpty()) RAIDS.add(x);
			return;
		}
		// nobody sees it: a guard post makes it half as likely
		if (R.nextDouble() < 0.4) {
			war.news(War.title(by) + " sent people to a railway line, and they did not come back.");
			return;
		}
		boolean bridge = R.nextInt(3) == 0, ruined = R.nextInt(3) == 0;
		if (r.line != null) cut(war, r, MathHelper.clamp(r.cell(where), Line.YARD, r.line.n - Line.YARD - 8), bridge ? 7 : 3 + R.nextInt(5), bridge, War.title(by), ruined);
		else {
			Break b = new Break(where, bridge ? 7 : 3 + R.nextInt(5), bridge, War.title(by), clock);
			b.ruined = ruined;
			r.breaks.add(b);
		}
	}

	private static void raids(War war) {
		RAIDS.removeIf(x -> {
			x.people.removeIf(s -> !s.isAlive() || s.isRemoved());
			Rail r = war.save.rails.get(x.rail);
			if (x.people.isEmpty() || r == null || r.line == null || --x.left < -60) {
				x.people.forEach(Entity::discard);
				return true;
			}
			BlockPos at = r.line.rail(x.cell);
			Vec3d c = Vec3d.ofBottomCenter(at);
			if (!x.done) {
				int close = 0;
				for (int i = 0; i < x.people.size(); i++) {
					SoldierEntity s = x.people.get(i);
					if (s.getTarget() == null) s.station(c.add(i % 3 - 1, 0, i / 3 * 2 - 1), 1);
					if (s.squaredDistanceTo(c) < 16) close++;
				}
				if (close > 0) {
					x.busy++;
					if (x.busy % 3 == 0) war.world.playSound(null, at, net.minecraft.sound.SoundEvents.BLOCK_GRAVEL_BREAK, net.minecraft.sound.SoundCategory.BLOCKS, 0.7F, 0.8F);
				}
				if (x.busy < 14) return false;
				x.done = true;
				x.left = Math.min(x.left, 0);
				Vec3d away = Mc.pos(x.people.getFirst()).add((R.nextDouble() - 0.5) * 20, 0, (R.nextDouble() - 0.5) * 20).subtract(c).normalize().multiply(60);
				for (SoldierEntity s : x.people) {
					s.station(null, 1);
					s.orders = c.add(away);
				}
				boolean bridge = r.works.timber(x.cell);
				com.doctornowhere.war.Roads.later(20 * 9, () -> {
					Blast.at(war.world, null, c.add(0, 0.6, 0), 3.2F, false, false);
					cut(war, r, Math.max(0, x.cell - 2), bridge ? 7 : 5, bridge, War.title(x.by), false);
				});
				return false;
			}
			boolean watched = false;
			for (SoldierEntity s : x.people) watched |= Mc.watched(war.world, Mc.pos(s));
			if (!watched && x.left < -20) {
				x.people.forEach(Entity::discard);
				return true;
			}
			return false;
		});
	}

	// ---------------------------------------------------------------- for the board and the map

	/** The station this player is standing in, or null. */
	public static Rail station(War war, ServerPlayerEntity p, boolean[] end) {
		for (Rail r : all(war)) if (r.line != null) for (int e = 0; e < 2; e++) {
			BlockPos b = r.line.rail(e == 0 ? 0 : r.line.n - 1);
			if (p.squaredDistanceTo(Vec3d.ofCenter(b)) > 46 * 46) continue;
			end[0] = e == 1;
			return r;
		}
		return null;
	}

	/** @return whether this board belongs to a station */
	public static boolean board(ServerPlayerEntity p) {
		War war = War.get();
		if (war == null || !on() || p.getEntityWorld() != war.world) return false;
		boolean[] end = new boolean[1];
		Rail r = station(war, p, end);
		if (r == null) return false;
		Line.Link l = link(war, r);
		WarMap.Site here = end[0] ? l.b() : l.a(), there = l.other(here);
		Faction f = owner(war, r);
		List<Missions.Card> all = new ArrayList<>();
		Train t = r.train;
		int min = (int) Math.round(r.length / (12.0 * Math.max(0.2, DnConfig.get().rail.speed)) / 60 + 0.5);
		if (t != null) {
			String what = switch (t.load) {
				case LOCAL -> "Passenger train";
				case GOODS -> "Goods train";
				case TROOPS -> "Troop train";
				case ARMORED -> "Armored train";
			};
			int s = standing(r, t);
			boolean mine = s == (end[0] ? 1 : 0);
			String when = t.state == State.WRECKED ? "It is lying beside the line." : t.state == State.HELD ? "It is standing in front of a gap." : mine ? t.wait > 0 ? "At the platform. It leaves in about " + (int) Math.max(5, t.wait) + " seconds." : "At the platform, and waiting for the line."
					: s >= 0 ? "In " + there.name() + "." : (t.way > 0) == end[0] ? "On its way here." : "On its way to " + there.name() + ".";
			all.add(new Missions.Card(what + (t.state == State.WAITING && mine ? " to " + there.name() : ""), when + (t.load == Load.LOCAL ? " Sit down in one of the coaches, two emeralds, free for its own people." : " You can jump on. Nobody sells tickets for it."), min + " min", "", -1, mine));
		} else all.add(new Missions.Card("No train", f == null ? "The two ends of this line are at war with each other." : r.cut() ? "Not before the line is whole again." : "They are putting one together.", "", "", -1, false));
		for (Break b : r.breaks) if (b.known) {
			double d = (end[0] ? 1 - b.at : b.at) * r.length;
			all.add(new Missions.Card("The line is cut", (int) d + " blocks from here. " + b.rails + (b.rails == 1 ? " rail is" : " rails are") + " missing" + (b.bridge ? ", and the bridge under them" : "") + "." + (r.crew >= 0 ? " A crew is on it." : "") + " Whoever lays one is paid for it.", b.rails * Math.max(1, (int) (3 * DnConfig.get().missions.pay)) + " emeralds", "", -1, false));
		}
		Missions.cards(p, here.name() + ", the station", "The line to " + there.name() + (f == null ? ". Nobody runs it." : ", run by " + War.title(f) + "."), all, List.of(new String[]{"Rails to lay, eight for 6 emeralds", "dn act rail buy"}, new String[]{"Close", ""}));
		return true;
	}

	public static void act(ServerPlayerEntity p, String what) {
		War war = War.get();
		boolean[] end = new boolean[1];
		if (war == null || !on() || !what.trim().equals("buy") || station(war, p, end) == null) return;
		if (!Life.pay(p, Items.EMERALD, 6)) {
			p.sendMessage(Text.literal("\"Six emeralds.\""), true);
			return;
		}
		ItemStack s = new ItemStack(ModItems.RAILS, 8);
		if (!p.giveItemStack(s)) p.dropItem(s, false);
	}

	/** For the map after each day. */
	public static JsonArray map(War war, java.util.function.Predicate<WarMap.Site> knows) {
		JsonArray out = new JsonArray();
		if (!on()) return out;
		for (Rail r : all(war)) {
			Line.Link l = link(war, r);
			if (r.closed || !knows.test(l.a()) || !knows.test(l.b())) continue;
			JsonObject o = new JsonObject();
			JsonArray xy = new JsonArray();
			if (r.line != null) for (int i = 0; ; i = Math.min(r.line.n - 1, i + 24)) {
				xy.add(r.line.xs[i]);
				xy.add(r.line.zs[i]);
				if (i == r.line.n - 1) break;
			}
			else for (WarMap.Site s : new WarMap.Site[]{l.a(), l.b()}) {
				xy.add(s.x());
				xy.add(s.z());
			}
			o.add("p", xy);
			o.addProperty("run", owner(war, r) != null);
			JsonArray cuts = new JsonArray();
			for (Break b : r.breaks) if (b.known) {
				double[] at = r.line != null ? r.line.at(b.at * r.length) : new double[]{l.a().x() + (l.b().x() - l.a().x()) * b.at, 0, l.a().z() + (l.b().z() - l.a().z()) * b.at};
				cuts.add((int) at[0]);
				cuts.add((int) at[2]);
			}
			o.add("cut", cuts);
			Train t = r.train;
			if (t != null && t.state != State.WRECKED) {
				double f = MathHelper.clamp(middle(t) / r.length, 0, 1);
				double[] at = r.line != null ? r.line.at(f * r.length) : new double[]{l.a().x() + (l.b().x() - l.a().x()) * f, 0, l.a().z() + (l.b().z() - l.a().z()) * f};
				o.addProperty("tx", (int) at[0]);
				o.addProperty("tz", (int) at[2]);
				o.addProperty("t", t.load.name().toLowerCase(java.util.Locale.ROOT));
			}
			out.add(o);
		}
		return out;
	}

	/** What is in a car that is lying on its side. */
	public static ItemStack stores(VehicleEntity v) {
		List<ItemStack> l = Loot.town(R.nextInt(3) == 0 ? Loot.Kind.ARMORY : Loot.Kind.CONVOY, new Random(R.nextLong()));
		return l.isEmpty() ? new ItemStack(Items.BREAD, 5) : l.get(R.nextInt(l.size()));
	}

	/** For the test, and for whoever is bored. */
	public static String describe(Rail r) {
		Train t = r.train;
		return "line " + r.id + ", " + (int) r.length + " blocks, " + r.built.size() + " sections" + (r.closed ? ", closed" : "") + ", " + r.breaks.size() + " gaps" + (r.breaks.isEmpty() ? "" : " (" + r.breaks.getFirst().rails + " rails, crew " + (int) r.crew + (r.gang == null ? "" : ", there") + ")") + (t == null ? ", no train" : ", " + t.load + " " + t.state + " at " + (int) t.s + " way " + t.way + " face " + t.face + String.format(" v %.2f", t.v) + " wait " + (int) t.wait + (t.seen == null ? ", unseen" : ", " + t.seen.stream().filter(v -> v != null && !v.isRemoved()).count() + " cars, " + t.crew.stream().filter(s -> s.isAlive() && !s.isRemoved()).count() + " people") + ", armies " + t.armies);
	}

	/** Has a train of this sort standing in one of the stations, and about to leave. */
	public static Train order(War war, Rail r, Load what, boolean end, Faction f, int in) {
		if (r.train != null) hide(r.train);
		Train t = r.train = new Train();
		t.faction = f.ordinal();
		load(t, what);
		park(r, t, end);
		t.wait = in;
		return t;
	}

	public static Break cutAt(War war, Rail r, int cell, int rails, boolean bridge, boolean known) {
		Break b = cut(war, r, cell, rails, bridge, "somebody", false);
		if (known) known(war, r, b);
		return b;
	}
}
