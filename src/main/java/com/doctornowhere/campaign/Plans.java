package com.doctornowhere.campaign;

import com.doctornowhere.rail.Rail;
import com.doctornowhere.rail.Rails;
import com.doctornowhere.war.Blast;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * What a whole side is trying to do for the next half hour, with all of its armies. None of it is new: every plan here has
 * been tried by somebody, and it works, or goes wrong, for the reasons it did then.
 */
public final class Plans {
	public enum Kind {
		PINCERS("Pincers", "Stalingrad, November 1942", "Nobody attacks the city. Two armies take the places left and right of it, and then it is alone."),
		STARVE("Shut them in", "Vicksburg, 1863", "An army sits down in front of the gates and waits. Nothing goes in. Hunger does the rest."),
		FALSE_ARMY("An army that is not there", "Calais, 1944", "Fires, tents and painted logs in front of one town. The real army goes to another one."),
		TUNNEL("Under the wall", "Messines, 1917", "They dig for a week with their hands, and then a piece of the wall is gone."),
		AT_DAWN("While they sleep", "Trenton, 1776", "They wait for the dark, and come when nobody would."),
		BITE("Bite and hold", "Flanders, September 1917", "One small place, no further than the bread can follow, and then the next one."),
		INNER_LINES("First one, then the other", "Champagne, February 1814", "Two enemies, one army. All of it goes against the first before the second gets there."),
		BURNT_EARTH("Nothing left for them", "Russia, 1812", "They leave the town, and burn what could feed anybody. Then they wait until the others are hungry."),
		THREE_LINES("Let them come", "Kursk, 1943", "They know where it will be. They dig, line behind line, and hit back when the others are tired.");

		public final String title, when, how;

		Kind(String title, String when, String how) {
			this.title = title;
			this.when = when;
			this.how = how;
		}
	}

	public static final class Plan {
		public Kind kind = Kind.BITE;
		public int faction, enemy, stage;
		/** The town it is about, the ones it goes through first, and who does it. */
		public int target = -1;
		public List<Integer> first = new ArrayList<>(), armies = new ArrayList<>();
		/** The army that is not there. */
		public int decoy = -1;
		public long began, since;
		public double work;
		/** Whether the other side has noticed. */
		public boolean out;
	}

	private Plans() {}

	private static boolean on(Campaign c) {
		return c.settings().warPlans;
	}

	public static Plan of(Campaign c, int faction) {
		for (Plan p : c.save.plans) if (p.faction == faction) return p;
		return null;
	}

	/** Whether the people in this town have been digging. */
	static boolean dug(Campaign c, int site) {
		for (Plan p : c.save.plans) if (p.kind == Kind.THREE_LINES && p.target == site) return true;
		return false;
	}

	/** Whether somebody else decides where this army goes. */
	static boolean busy(Campaign c, Army a) {
		for (Plan p : c.save.plans) if (p.armies.contains(a.id)) return true;
		return a.decoy;
	}

	private static boolean free(Campaign c, Army a, int f) {
		return a.faction == f && a.fights() && !a.decoy && a.player == null && a.raids < 0 && a.engagement < 0 && a.order == Army.Order.REST && a.fit() >= Math.max(16, a.most * 0.45) && a.supplies > 34 && !busy(c, a);
	}

	private static double there(Campaign c, WarMap.Site t) {
		return c.war.town(t).overrun ? 10 : Math.max(6, c.standing(t) * Math.max(0.15, c.war.town(t).strength / 100));
	}

	private static List<WarMap.Site> around(Campaign c, WarMap.Site s) {
		return c.war.map.neighbors(s);
	}

	private static boolean touches(Campaign c, WarMap.Site t, Faction f) {
		for (WarMap.Site n : around(c, t)) if (c.war.owner(n) == f && !c.war.town(n).overrun) return true;
		return false;
	}

	/** One side's turn to think further than tomorrow. */
	static void turn(Campaign c, Faction f, List<WarMap.Site> mine, Random r) {
		if (!on(c)) {
			c.save.plans.clear();
			return;
		}
		Plan p = of(c, f.ordinal());
		if (p != null) {
			p.armies.removeIf(i -> c.army(i) == null);
			if (!go(c, p, f, mine, r)) drop(c, p);
			return;
		}
		if (c.war.truce()) return;
		if (defend(c, f, mine, r)) return;
		if (r.nextDouble() > 0.5 * c.settings().aggression) return;
		List<Army> free = new ArrayList<>();
		for (Army a : c.save.armies) if (free(c, a, f.ordinal())) free.add(a);
		if (free.isEmpty()) return;
		free.sort(java.util.Comparator.comparingInt(a -> -a.fit()));
		Army main = free.getFirst();
		Officer o = c.officer(main.commander);
		int wits = o == null ? 50 : (o.intelligence + o.experience) / 2;
		if (r.nextInt(100) > 25 + wits * 0.6) return; // otherwise it is just the next town again
		Plan best = null;
		double most = 0;
		int enemies = 0;
		List<Faction> seen = new ArrayList<>();
		for (WarMap.Site m : mine) for (WarMap.Site t : around(c, m)) {
			Faction them = c.war.owner(t);
			if (Campaign.peace(f, them) || c.war.battles.containsKey(t.id()) || c.besieged(t.id())) continue;
			if (!seen.contains(them)) {
				seen.add(them);
				enemies++;
			}
			double odds = main.fit() / there(c, t), size = 1 + t.size().ordinal() * 0.7, near = 1 / (1 + t.distance(main.x, main.z) / 1500);
			for (Kind k : Kind.values()) {
				List<Integer> first = new ArrayList<>();
				double v = switch (k) {
					case PINCERS -> {
						if (free.size() < 2 || t.size() == WarMap.Size.VILLAGE) yield 0;
						for (WarMap.Site n : around(c, t)) if (c.war.owner(n) == them && touches(c, n, f) && free.get(1).fit() > there(c, n) * 0.8) first.add(n.id());
						yield first.size() < 2 ? 0 : 2.4;
					}
					case STARVE -> t.size() == WarMap.Size.VILLAGE || odds < 0.45 || odds > 1.6 || c.war.town(t).overrun ? 0 : 1.7;
					case FALSE_ARMY -> {
						for (WarMap.Site m2 : mine) for (WarMap.Site t2 : around(c, m2)) if (first.isEmpty() && t2 != t && c.war.owner(t2) == them && t2.distance(t.x(), t.z()) > 500) first.add(t2.id());
						yield first.isEmpty() || odds < 0.8 ? 0 : 0.7 + wits * 0.006;
					}
					case TUNNEL -> t.size() == WarMap.Size.VILLAGE || odds < 0.75 || c.war.town(t).overrun ? 0 : 1.2;
					case AT_DAWN -> odds < 0.55 || odds > 1.4 ? 0 : 1.5;
					case BITE -> t.size() != WarMap.Size.VILLAGE || odds < 1.05 ? 0 : 1.5;
					case INNER_LINES -> enemies < 2 || free.size() < 2 ? 0 : 1.7;
					default -> 0;
				};
				if (k.ordinal() == c.realm(f.ordinal()).lastPlan) v *= 0.2;
				v *= size * near * (War.rivals(f, them) ? 1.4 : 1) * (0.6 + r.nextDouble() * 0.8);
				if (v <= most) continue;
				most = v;
				best = new Plan();
				best.kind = k;
				best.enemy = them.ordinal();
				best.target = t.id();
				best.first = first;
			}
		}
		if (best == null) return;
		best.faction = f.ordinal();
		c.realm(f.ordinal()).lastPlan = best.kind.ordinal();
		best.began = best.since = c.save.clock;
		int want = switch (best.kind) {
			case PINCERS -> 2;
			case INNER_LINES -> free.size();
			default -> 1;
		};
		for (int i = 0; i < Math.min(want, free.size()); i++) best.armies.add(free.get(i).id);
		c.save.plans.add(best);
		WarMap.Site t = c.war.map.byId(best.target);
		c.record("plan", War.title(f) + " have a plan for " + t.name() + ": " + best.kind.title.toLowerCase(java.util.Locale.ROOT) + ", like " + best.kind.when + ".");
		if (best.kind != Kind.AT_DAWN && best.kind != Kind.FALSE_ARMY) blind(c, f, t, r);
	}

	/** Before anything else, the line by which help would come. */
	private static void blind(Campaign c, Faction f, WarMap.Site t, Random r) {
		if (!Rails.on() || !com.doctornowhere.config.DnConfig.get().rail.sabotage) return;
		for (Rail l : Rails.at(c.war, t)) if (!l.closed && l.breaks.isEmpty() && r.nextInt(3) > 0) Rails.raid(c.war, l, f, 0.2 + r.nextDouble() * 0.6);
	}

	private static void drop(Campaign c, Plan p) {
		c.save.plans.remove(p);
		Army d = c.army(p.decoy);
		if (d != null) c.disband(d);
		for (int id : p.armies) if (c.army(id) != null) c.army(id).rings = -1;
	}

	private static void next(Campaign c, Plan p) {
		p.stage++;
		p.since = c.save.clock;
	}

	/** @return whether they are still at it */
	private static boolean go(Campaign c, Plan p, Faction f, List<WarMap.Site> mine, Random r) {
		WarMap.Site t = c.war.map.byId(p.target);
		if (t == null || c.save.clock - p.began > 60 * 45 || c.war.truce()) return false;
		if (p.kind == Kind.THREE_LINES) return trenches(c, p, f, t);
		if (p.kind == Kind.BURNT_EARTH) return burnt(c, p, f, t);
		if (p.armies.isEmpty()) return false;
		if (Campaign.peace(f, c.war.owner(t))) return false; // taken, or they have made it up
		List<Army> all = new ArrayList<>();
		for (int id : p.armies) all.add(c.army(id));
		boolean idle = all.stream().allMatch(a -> a.engagement < 0 && a.order == Army.Order.REST);
		int fit = all.stream().mapToInt(Army::fit).sum();
		if (fit < 12 || all.stream().allMatch(a -> a.supplies < 14)) return false;
		return switch (p.kind) {
			case PINCERS -> {
				if (p.stage == 0) {
					for (int i = 0; i < Math.min(2, all.size()); i++) c.send(all.get(i), c.war.map.byId(p.first.get(i)), Army.Order.MARCH);
					next(c, p);
				} else if (p.stage == 1 && idle) {
					int won = 0;
					for (int id : p.first.subList(0, 2)) if (c.war.owner(c.war.map.byId(id)) == f) won++;
					if (won == 0) yield false;
					c.war.news(War.title(f) + " have " + (won == 2 ? "both sides of " : "one side of ") + t.name() + ". Nobody has fired a shot at the city itself.");
					for (Army a : all) camp(c, a, t);
					next(c, p);
				} else if (p.stage == 2 && idle && hunger(c, p, f, t, all, 0.75, r)) yield storm(c, p, t, all);
				yield true;
			}
			case STARVE -> {
				if (p.stage == 0) {
					camp(c, all.getFirst(), t);
					next(c, p);
				} else if (p.stage == 1 && idle && hunger(c, p, f, t, all, 0.5, r)) yield storm(c, p, t, all);
				yield p.stage < 3;
			}
			case TUNNEL -> {
				if (p.stage == 0) {
					camp(c, all.getFirst(), t);
					next(c, p);
				} else if (p.stage == 1 && idle && all.getFirst().rings == t.id()) {
					p.work += 1 + r.nextDouble();
					if (p.work > 5 && !p.out && r.nextInt(3) == 0) {
						p.out = true;
						c.war.news("People in " + t.name() + " hear something under the floor at night.");
						if (r.nextInt(3) == 0) { // and dig from the other side
							c.war.news("They have found the tunnel under the wall of " + t.name() + ", and closed it.");
							yield false;
						}
					}
					if (p.work > 10) yield mine(c, p, t, all.getFirst(), r);
				}
				yield p.stage < 2;
			}
			case AT_DAWN -> {
				Army a = all.getFirst();
				if (p.stage == 0) { // to the town in front of it, and then nobody lights a fire
					WarMap.Site from = null;
					for (WarMap.Site n : around(c, t)) if (c.war.owner(n) == f && (from == null || n.distance(a.x, a.z) < from.distance(a.x, a.z))) from = n;
					if (from == null) yield false;
					if (from.distance(a.x, a.z) > from.size().radius + 70) c.send(a, from, Army.Order.MARCH);
					next(c, p);
				} else if (p.stage == 1 && idle && c.dark()) {
					if (c.send(a, t, Army.Order.MARCH) != null) yield false;
					a.quiet = true;
					next(c, p);
				}
				yield p.stage < 2 || !idle;
			}
			case BITE -> {
				Army a = all.getFirst();
				if (a.supplies < 70 && idle) yield true; // no further than the bread
				if (idle) {
					if (p.stage >= 1) yield false;
					if (c.send(a, t, Army.Order.MARCH) != null) yield false;
					next(c, p);
				}
				yield true;
			}
			case INNER_LINES -> {
				if (p.stage == 0) {
					WarMap.Site at = null;
					for (WarMap.Site n : around(c, t)) if (c.war.owner(n) == f) at = n;
					if (at == null) yield false;
					for (Army a : all) if (at.distance(a.x, a.z) > at.size().radius + 70) c.send(a, at, Army.Order.MARCH);
					next(c, p);
				} else if (p.stage == 1 && (idle || c.save.clock - p.since > 60 * 12)) {
					c.war.news("All the armies of " + War.title(f) + " are in one place now, and it is close to " + t.name() + ".");
					for (Army a : all) if (a.engagement < 0) c.send(a, t, Army.Order.MARCH);
					next(c, p);
				}
				yield p.stage < 2 || !idle;
			}
			case FALSE_ARMY -> {
				WarMap.Site fake = c.war.map.byId(p.first.getFirst());
				if (p.stage == 0) {
					WarMap.Site from = null;
					for (WarMap.Site n : around(c, fake)) if (c.war.owner(n) == f) from = n;
					if (from == null) yield false;
					Army d = c.raise(f, from, 8, true);
					d.decoy = true;
					double k = Math.hypot(fake.x() - from.x(), fake.z() - from.z());
					d.x = from.x() + (fake.x() - from.x()) / k * (from.size().radius + 95);
					d.z = from.z() + (fake.z() - from.z()) / k * (from.size().radius + 95);
					p.decoy = d.id;
					c.war.news("Whoever comes from there says the same: " + War.title(f) + " are gathering in front of " + fake.name() + ". There are fires as far as you can see.");
					next(c, p);
				} else if (p.stage == 1 && c.save.clock - p.since > 150) {
					// the others believe it, unless somebody has gone to have a look
					if (c.army(p.decoy) != null) for (Army e : c.save.armies) if (e.faction == p.enemy && e.fights() && e.player == null && e.engagement < 0 && e.order == Army.Order.REST && r.nextInt(4) > 0) c.send(e, fake, Army.Order.MARCH);
					if (c.send(all.getFirst(), t, Army.Order.MARCH) != null) yield false;
					next(c, p);
				}
				yield p.stage < 2 || !idle;
			}
			default -> false;
		};
	}

	/** Out of range, across the road. */
	private static void camp(Campaign c, Army a, WarMap.Site t) {
		if (c.send(a, t, Army.Order.MARCH) == null) a.rings = t.id();
	}

	/** Nothing goes in. @param until how strong they may still be when it is time. @return whether it is time */
	private static boolean hunger(Campaign c, Plan p, Faction f, WarMap.Site t, List<Army> all, double until, Random r) {
		boolean there = false;
		for (Army a : all) there |= a.rings == t.id() && t.distance(a.x, a.z) < t.size().radius + 190;
		if (!there) return c.save.clock - p.since > 60 * 14;
		City k = c.city(t.id());
		var w = c.war.town(t);
		k.food = Math.max(0, k.food * 0.86 - k.people * 0.25);
		k.prosperity = Math.max(0, k.prosperity - 3);
		w.supply = Math.max(0, w.supply - 9);
		w.strength = Math.max(18, w.strength - 5 - (k.food < k.people ? 4 : 0));
		p.work++;
		if (p.work == 3) c.war.news("Nothing has gone into " + t.name() + " for days. " + War.title(f) + " are sitting on every road.");
		if (k.food < k.people * 0.6 && w.strength < 40 && r.nextInt(5) == 0) { // the white flag
			c.war.news(t.name() + " has opened its gates. There was nothing left to eat, and nobody left to be brave for.");
			c.war.resolve(t, f, true, false);
			for (Army a : all) {
				a.rings = -1;
				c.release(a);
			}
			return false;
		}
		return w.strength < until * 100 && p.work > 4;
	}

	private static boolean storm(Campaign c, Plan p, WarMap.Site t, List<Army> all) {
		for (Army a : all) {
			a.rings = -1;
			if (t.distance(a.x, a.z) < t.size().radius + 210) c.attack(a, t);
			else c.send(a, t, Army.Order.MARCH);
		}
		p.stage = 9;
		return false;
	}

	/** A week's work, and four seconds. */
	private static boolean mine(Campaign c, Plan p, WarMap.Site t, Army a, Random r) {
		a.rings = -1;
		Engagement e = c.attack(a, t);
		if (e == null) return false;
		c.war.news("The ground under the wall of " + t.name() + " went up this morning. They heard it four towns away.");
		double at = e.heading + Math.PI;
		Vec3d v = new Vec3d(t.x() + Math.cos(at) * t.size().radius, 0, t.z() + Math.sin(at) * t.size().radius);
		int y = c.ground(v.x, v.z);
		for (ServerPlayerEntity q : c.world.getPlayers()) {
			double d = Math.hypot(q.getX() - v.x, q.getZ() - v.z);
			if (d < 900) com.doctornowhere.network.Net.sound(q, d < 150 ? "blast" : "blast_far", q.getEyePos().add(v.subtract(Mc(q)).normalize().multiply(12)), d < 150 ? 4F : 2F, 0.6F);
			if (d < 300) com.doctornowhere.network.Net.effect(q, "shake", 40);
		}
		if (y != Integer.MIN_VALUE) for (int i = 0; i < 7; i++) {
			Vec3d b = new Vec3d(v.x + r.nextInt(13) - 6, y - 2 + i % 3 * 2, v.z + r.nextInt(13) - 6);
			com.doctornowhere.war.Roads.later(1 + i * 4, () -> Blast.at(c.world, null, b, 5F, false, false));
		}
		if (e.wall > 0) c.breached(e, r);
		for (Squad q : c.armies(e.b).stream().flatMap(m -> m.squads.stream()).toList()) q.morale = Math.max(10, q.morale - 14);
		p.stage = 9;
		return false;
	}

	private static Vec3d Mc(ServerPlayerEntity q) {
		return new Vec3d(q.getX(), 0, q.getZ());
	}

	// ---------------------------------------------------------------- when it is the others who come

	private static boolean defend(Campaign c, Faction f, List<WarMap.Site> mine, Random r) {
		for (Army a : c.save.armies) {
			if (a.order != Army.Order.MARCH || !a.fights() || a.faction == f.ordinal() || a.target < 0) continue;
			WarMap.Site t = c.war.map.byId(a.target);
			if (t == null || c.war.owner(t) != f || c.war.town(t).overrun || Campaign.peace(f, Faction.at(a.faction))) continue;
			double odds = a.fit() / there(c, t);
			Plan p = new Plan();
			p.faction = f.ordinal();
			p.enemy = a.faction;
			p.target = t.id();
			p.began = p.since = c.save.clock;
			if (odds > 2.1 && mine.size() > 4 && t.size() != WarMap.Size.BIG && r.nextInt(4) == 0 && c.save.clock - c.realm(f.ordinal()).lastBurnt > 60 * 90) {
				c.realm(f.ordinal()).lastBurnt = c.save.clock;
				p.kind = Kind.BURNT_EARTH;
				City k = c.city(t.id());
				k.food = 0;
				k.materials *= 0.1;
				k.prosperity = 5;
				k.damage = Math.min(100, k.damage + 22);
				c.war.town(t).supply = 0;
				c.war.town(t).strength = Math.min(c.war.town(t).strength, 25);
				for (Rail l : Rails.on() ? Rails.at(c.war, t) : List.<Rail>of()) if (!l.closed && l.breaks.isEmpty()) Rails.ruin(c.war, l, t, War.title(f));
				c.war.news(War.title(f) + " are leaving " + t.name() + ". The stores are burning, and the rails hang in the trees.");
			} else if (odds > 0.6 && odds < 2.4 && r.nextInt(2) == 0) {
				p.kind = Kind.THREE_LINES;
				c.war.town(t).strength = Math.min(100, c.war.town(t).strength + 12);
				c.war.news("They are digging in " + t.name() + ", day and night, and they know from which side it will come.");
			} else continue;
			c.save.plans.add(p);
			c.record("plan", War.title(f) + " have a plan for " + t.name() + ": " + p.kind.title.toLowerCase(java.util.Locale.ROOT) + ", like " + p.kind.when + ".");
			return true;
		}
		return false;
	}

	private static boolean trenches(Campaign c, Plan p, Faction f, WarMap.Site t) {
		if (c.war.owner(t) != f) return false;
		if (c.besieged(t.id())) {
			p.stage = 1;
			return true;
		}
		if (p.stage == 1) { // held: and now it goes the other way
			Army best = null;
			for (Army a : c.save.armies) if (free(c, a, f.ordinal()) && (best == null || t.distance(a.x, a.z) < t.distance(best.x, best.z))) best = a;
			WarMap.Site to = null;
			for (WarMap.Site n : around(c, t)) if (c.war.owner(n).ordinal() == p.enemy) to = n;
			if (best != null && to != null && c.send(best, to, Army.Order.MARCH) == null) c.war.news(War.title(f) + " have held " + t.name() + ", and they have not stopped there.");
			return false;
		}
		return c.save.clock - p.since < 60 * 12;
	}

	private static boolean burnt(Campaign c, Plan p, Faction f, WarMap.Site t) {
		if (c.war.owner(t) == f) return c.save.clock - p.since < 60 * 10; // they have not even come
		if (p.stage == 0) {
			next(c, p);
			for (Army a : c.save.armies) if (a.faction == p.enemy && t.distance(a.x, a.z) < 260) a.supplies = Math.max(6, a.supplies * 0.4F);
			c.war.news("There is nothing in " + t.name() + ". Not a loaf, not a roof, not a well that is any good.");
			return true;
		}
		if (c.save.clock - p.since < 60 * 5) return true;
		for (Army a : c.save.armies) if (free(c, a, f.ordinal()) && c.send(a, t, Army.Order.MARCH) == null) {
			c.war.news(War.title(f) + " are coming back for " + t.name() + ". The others have been eating their horses.");
			break;
		}
		return false;
	}

	// ---------------------------------------------------------------- the army that is not there

	private static final java.util.Map<Integer, com.doctornowhere.mission.Props> FAKES = new java.util.HashMap<>();

	static void clear() {
		FAKES.clear();
		com.doctornowhere.mission.Props.forget();
	}

	/** Every few seconds: fires for people who come to have a look. */
	static void look(Campaign c) {
		for (Army a : c.save.armies) {
			if (!a.decoy || FAKES.containsKey(a.id) || c.nearest(a.x, a.z) > 130 || c.ground(a.x, a.z) == Integer.MIN_VALUE) continue;
			var p = new com.doctornowhere.mission.Props(c.war, a.id * 77L + 5).keep();
			FAKES.put(a.id, p);
			for (int i = 0; i < 9; i++) {
				double t = i * 2.4, d = 6 + i * 3.1;
				p.fire(a.x + Math.cos(t) * d, a.z + Math.sin(t) * d);
			}
			for (int i = 0; i < 5; i++) {
				double t = i * 1.31 + 0.4, d = 11 + i * 3;
				p.tent(a.x + Math.cos(t) * d, a.z + Math.sin(t) * d, net.minecraft.util.math.Direction.Type.HORIZONTAL.random(c.world.getRandom()), net.minecraft.block.Blocks.WHITE_WOOL);
			}
			for (int i = 0; i < 4; i++) { // cannon, from a distance
				double t = i * 1.57, x = a.x + Math.cos(t) * 24, z = a.z + Math.sin(t) * 24;
				p.on(x, z, net.minecraft.block.Blocks.STRIPPED_DARK_OAK_LOG.getDefaultState().with(net.minecraft.state.property.Properties.AXIS, i % 2 == 0 ? net.minecraft.util.math.Direction.Axis.X : net.minecraft.util.math.Direction.Axis.Z));
			}
		}
		for (ServerPlayerEntity q : c.world.getPlayers()) for (Army a : c.save.armies) if (a.decoy && Math.hypot(a.x - q.getX(), a.z - q.getZ()) < 16) for (Plan p : c.save.plans) if (p.decoy == a.id && !p.out) {
			p.out = true;
			WarMap.Site t = c.war.map.byId(p.target);
			q.sendMessage(net.minecraft.text.Text.literal("The tents are empty. The cannon are painted logs. Eight people walk from fire to fire and make noise."), false);
			String mine = c.war.person(q).faction;
			if (mine != null && mine.equals(Faction.at(p.enemy).id)) { // and now somebody knows
				c.war.standing(q, Faction.at(p.enemy), 20);
				c.war.news("The army in front of " + c.war.map.nearest(a.x, a.z).name() + " is not one. Somebody went and looked. It must be " + (t == null ? "somewhere else" : t.name()) + ".");
				for (Army e : c.save.armies) if (e.faction == p.enemy && e.fights() && e.player == null && e.engagement < 0 && t != null && e.order != Army.Order.SERVE) c.send(e, t, Army.Order.MARCH);
			}
		}
		FAKES.entrySet().removeIf(e -> {
			if (c.army(e.getKey()) != null) return false;
			e.getValue().let();
			return true;
		});
	}

	/** For the war room: your own side's plans, and of the others' only what everybody has heard. */
	public static JsonArray list(Campaign c, String faction) {
		JsonArray out = new JsonArray();
		for (Plan p : c.save.plans) {
			Faction f = Faction.at(p.faction);
			WarMap.Site t = c.war.map.byId(p.target);
			if (t == null || !f.id.equals(faction)) continue;
			JsonObject o = new JsonObject();
			o.addProperty("title", p.kind.title + ": " + t.name());
			o.addProperty("text", p.kind.how + " (" + p.kind.when + ")");
			out.add(o);
		}
		return out;
	}
}
