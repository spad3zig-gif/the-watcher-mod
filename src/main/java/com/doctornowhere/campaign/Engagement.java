package com.doctornowhere.campaign;

import com.doctornowhere.campaign.Mind.Action;
import com.doctornowhere.campaign.Mind.Situation;
import com.doctornowhere.war.Faction;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * A battle as numbers: who is in the line, who is waiting, what each side's officers are trying to do. One step is two
 * seconds. Squads that are standing on the ground in front of a player are left to fight it out themselves; everybody else
 * goes on in here beside them.
 */
public final class Engagement {
	public static final class Side {
		public int faction;
		public List<Integer> armies = new ArrayList<>();
		public Formation formation = Formation.LINE;
		public Action action = Action.ADVANCE;
		public int started, dead, hurt, arrived, changes, captured, wrecked;
		/** Parts of a vehicle that have been shot off. */
		public double rust;
		public double morale = 72;
		/** Fractions of a person who has not quite fallen yet. */
		public double owed;
		/** Steps since they gave the order to go. */
		public int leaving;
		public boolean called;
		/** Steps without anybody in the line. */
		public int empty;
		/** Steps until its officers look at it again. */
		public int next;
		/** What they have said out loud already: 1 the hill, 2 cover, 4 the dark, 8 the road behind them. */
		public int said;
		/** What their commander has remembered from a book, since which step, how far it has got, and whether the others have fallen for it. */
		public Tactic tactic;
		public int since, stage, until;
		public boolean caught, thought;
		/** One of their officers has just said no. */
		public transient boolean grumble;
	}

	public int id, site = -1;
	public double x, z, heading;
	public Side a = new Side(), b = new Side();
	/** For a town: 0 is outside the walls and 1 is the hall. */
	public double ground;
	public int steps;
	/** For the open field: how far from the middle each line stands, towards the second side. */
	public double lineA, lineB;
	public boolean over;
	/** 0 nobody yet, 1 the attackers, 2 the defenders. */
	public int winner;
	public String name = "";
	/** What they are fighting over, once somebody has had a look at it. */
	public Land land;
	/** For a town with walls: how much of the wall they came to still stands, from 100 down to 0, and the steps they have been standing in front of it. */
	public double wall;
	public int siege;

	/** Its front line as people, while a player is near enough. */
	public transient Field field;
	/** Being fought in a town in front of a player, by {@link com.doctornowhere.war.Battle}. */
	public transient boolean town;
	/** Until which step the defenders are still looking for their boots. */
	public int surprise;
	transient boolean asked;
	transient long moved;
	public transient long spoke;
	transient long told;

	public Side side(boolean first) {
		return first ? a : b;
	}

	/** Tanks and trucks that are not standing in front of anybody, as people. */
	private double iron(Campaign c, Side s) {
		int t = 0, k = 0;
		for (int id : s.armies) if (c.army(id) != null) {
			t += c.army(id).tanks;
			k += c.army(id).trucks;
		}
		if (field != null) {
			t -= field.riding(s == a, true);
			k -= field.riding(s == a, false);
		}
		int fly = 0;
		for (int id : s.armies) if (c.army(id) != null) fly += c.army(id).choppers;
		if (field != null) fly -= field.flying(s == a);
		return Wheels.worth(Math.max(0, t), Math.max(0, k)) + Math.max(0, fly) * 6;
	}

	public int vehicles(Campaign c, boolean first) {
		int n = 0;
		for (int id : side(first).armies) if (c.army(id) != null) n += c.army(id).tanks + c.army(id).trucks;
		return n;
	}

	private List<Squad> squads(Campaign c, Side s) {
		List<Squad> out = new ArrayList<>();
		for (int id : s.armies) {
			Army m = c.army(id);
			if (m != null) out.addAll(m.squads);
		}
		return out;
	}

	public int count(Campaign c, boolean first) {
		int n = 0;
		for (Squad s : squads(c, side(first))) n += s.men.fit();
		return n;
	}

	/** How much of it each side thinks of as open ground, and how hilly it is. */
	private double rough() {
		return site >= 0 ? 0.35 : land != null ? Math.min(1, land.rough * 0.6 + land.woods * 0.5) : (Math.floorMod(id * 7919, 100)) / 130.0;
	}

	Situation see(Campaign c, boolean first) {
		Side me = side(first), them = side(!first);
		double mine = 0.01, theirs = 0.01, rested = 0;
		int n = 0;
		for (Squad s : squads(c, me)) {
			double p = s.power();
			mine += p;
			n += s.size();
			if (s.reserve) rested += p;
		}
		for (Squad s : squads(c, them)) theirs += s.power();
		mine += iron(c, me);
		theirs += iron(c, them);
		boolean town = site >= 0;
		return new Situation(mine * quality(c, me) / (theirs * quality(c, them)), me.morale, them.morale, n, town ? 0.25 : 1 - rough() * 0.5, rough(), !first && town || !first && me.action == Action.HOLD, town, rested / mine, steps).on(land == null || town ? 0 : land.above(first), land == null || town ? 0 : land.woods, land == null || town ? 0 : land.water, c.dark(), wall > 0);
	}

	private static double quality(Campaign c, Side s) {
		Realm r = c.realm(s.faction);
		double fed = 0;
		int n = 0;
		for (int id : s.armies) if (c.army(id) != null) {
			fed += c.army(id).garrison ? 100 : c.army(id).supplies;
			n++;
		}
		return (1 + r.level(Realm.Tech.ARMS) * 0.07 + r.level(Realm.Tech.ARMOR) * 0.05) * (n == 0 ? 1 : 0.68 + 0.32 * Math.min(1, fed / n / 45)); // nobody fights well without bread and rounds
	}

	/** Two seconds of it. */
	public void step(Campaign c, Random r) {
		if (over) return;
		steps++;
		if (site < 0 && land == null && !asked) {
			asked = true;
			c.survey(this);
		}
		for (boolean first : new boolean[]{true, false}) {
			Side s = side(first);
			s.armies.removeIf(i -> c.army(i) == null);
			if (--s.next <= 0) {
				s.next = s.tactic != null ? 2 : 6 + r.nextInt(5);
				think(c, first, r);
			}
		}
		if (!town) {
			double pace = c.settings().battlePace;
			fire(c, true, pace, r);
			fire(c, false, pace, r);
			if (site >= 0 && wall > 0) batter(c, pace, r);
		}
		for (boolean first : new boolean[]{true, false}) {
			Side s = side(first);
			rally(c, s, r);
			if (town || !front(c, s).isEmpty() || squads(c, s).stream().anyMatch(q -> q.shown)) s.empty = 0;
			else { // nobody is left in the line: whoever was kept back is not kept back any longer
				s.empty++;
				for (Squad q : squads(c, s)) if (q.reserve) {
					q.reserve = false;
					q.formation = s.formation;
				}
			}
		}
		judge(c, r);
	}

	/** People in the line who are not standing in front of anybody. */
	private List<Squad> front(Campaign c, Side s) {
		List<Squad> all = squads(c, s), out = new ArrayList<>();
		int total = 0;
		for (Squad q : all) total += q.size();
		int room = site >= 0 ? 9 + (int) (Math.sqrt(total) * 0.5) : 10 + (int) (Math.sqrt(total) * 0.9);
		for (Squad q : all) if (!q.shown && !q.reserve && q.broken <= 0 && q.size() > 0 && out.size() < room) out.add(q);
		return out;
	}

	private void fire(Campaign c, boolean first, double pace, Random r) {
		Side s = side(first), t = side(!first);
		List<Squad> mine = front(c, s), theirs = front(c, t);
		if (mine.isEmpty() || theirs.isEmpty()) return;
		double p = 0, cover = 0;
		for (Squad q : mine) p += q.power() * q.formation.attack * (0.45 + q.morale / 130);
		p += iron(c, s) * 0.8;
		for (Squad q : theirs) cover += q.formation.defence;
		cover /= theirs.size();
		if (!first && site >= 0) p *= 1.12;
		if (first && site >= 0) cover *= 1.25 - ground * 0.3 + c.realm(t.faction).level(Realm.Tech.WALLS) * 0.05;
		if (land != null && site < 0) {
			p *= 1 + land.above(first) * 0.17; // down the hill it is easier
			cover *= 1 + land.woods * (t.action == Action.HOLD ? 0.4 : 0.18);
			if (t.action != Action.HOLD) cover *= 1 - land.water * 0.35; // up to the waist in it
		}
		if (c.dark()) p *= owls(s.faction) ? 0.95 : 0.76;
		boolean storm = s.action == Action.PRESS;
		if (wall > 0) { // from one side of a wall to the other
			if (first) {
				cover *= storm ? 1.7 : 2;
				if (!storm) p *= 0.3;
			} else p *= storm(t) ? 1.15 : 0.24;
		}
		p *= Tactic.hits(this, s);
		cover *= Tactic.stands(this, t);
		if (s.tactic == Tactic.BARRAGE) cover *= 0.84;
		double how = storm ? 1.3 : s.action == Action.HOLD ? 0.85 : s.action == Action.WITHDRAW ? 0.45 : 1;
		if (t.action == Action.PRESS) how *= 1.12;
		t.owed += p * quality(c, s) / quality(c, t) * how * 0.0034 * pace / cover * (0.7 + r.nextDouble() * 0.6);
		if (iron(c, t) > 0) {
			t.rust += p * how * 0.00009 * pace * (0.4 + r.nextDouble() * 1.2);
			for (; t.rust >= 1; t.rust--) for (int id : t.armies) {
				Army m = c.army(id);
				if (m == null || m.tanks + m.trucks == 0) continue;
				Wheels.lost(c, m, m.trucks == 0 || m.tanks > 0 && r.nextInt(5) < 2);
				break;
			}
		}
		Officer o = c.commander(s);
		while (t.owed >= 1 && !theirs.isEmpty()) {
			t.owed--;
			Squad q = theirs.get(r.nextInt(theirs.size()));
			for (int k = 0, i = r.nextInt(q.size()); k < q.size(); k++, i = (i + 1) % q.size()) {
				if (Trooper.wound(q.men.get(i)) != 0) continue;
				fall(c, t, q, i, r.nextInt(100) < 38 + c.realm(t.faction).level(Realm.Tech.MEDICINE) * 5);
				break;
			}
			c.kill(s, r);
			if (q.men.fit() == 0) theirs.remove(q);
			if (o != null && r.nextInt(40) == 0) o.experience = Officer.clamp(o.experience + 1);
		}
		if (site >= 0 && first && (wall > 0 ? storm : s.action != Action.HOLD)) ground = Math.max(0, Math.min(wall > 0 ? 0.55 : 1, ground + (mine.size() - theirs.size() * 0.85) * 0.0011 * pace * (wall > 0 ? 0.45 : 1) + (storm ? 0.0016 : 0.0002)));
	}

	private boolean storm(Side s) {
		return s.action == Action.PRESS || s.action == Action.ADVANCE;
	}

	/** Those who are at home in the dark. */
	static boolean owls(int f) {
		return switch (Faction.at(f).look()) {
			case ALDER_RANGERS, GLASS_EYE, FORSAKEN, HEARTHLESS -> true;
			default -> false;
		};
	}

	/** Guns against stone, for two seconds. */
	private void batter(Campaign c, double pace, Random r) {
		siege++;
		double guns = 0.13 + c.realm(a.faction).level(Realm.Tech.INDUSTRY) * 0.02;
		for (int id : a.armies) if (c.army(id) != null) guns += c.army(id).tanks * 0.07 + Math.min(0.12, c.army(id).fit() * 0.0004);
		if (Faction.at(a.faction).look() == Faction.IRONMOUTH_UNION) guns *= 1.5; // they have brought a drill
		if (b.action == Action.ADVANCE || b.action == Action.PRESS) guns *= 0.4; // somebody is in between the guns
		double was = wall;
		wall = Math.max(0, wall - guns * pace * (0.5 + r.nextDouble()) / (1 + c.realm(b.faction).level(Realm.Tech.WALLS) * 0.12) / Math.max(0.05, c.settings().siegeLength));
		if (was > 60 && wall <= 60 || was > 30 && wall <= 30) {
			c.speak(this, a, "wall", false);
			c.say(this, a, wall > 40 ? "The wall is cracking." : "The wall will not stand much longer.", true);
		}
		if (wall <= 0) c.breached(this, r);
	}

	/** One person down. Whoever is next to him sees it. */
	void fall(Campaign c, Side s, Squad q, int i, boolean lives) {
		long t = q.men.get(i);
		if (lives) {
			q.men.set(i, Trooper.wound(t, 3));
			s.hurt++;
		} else {
			q.men.remove(i);
			s.dead++;
			c.people.fell(t, name);
			c.lost(s, t);
		}
		q.morale = Math.max(0, q.morale - 62F / Math.max(5, q.size() + 1) - (Trooper.rank(t) >= 3 ? 7 : 0));
		if (q.morale < 24 && q.broken <= 0 && !q.shown) {
			q.broken = 22;
			q.formation = Formation.RESERVE;
		}
	}

	private void rally(Campaign c, Side s, Random r) {
		double sum = 0;
		int n = 0;
		Officer o = c.commander(s);
		float lift = o == null ? 0.02F : 0.05F + o.discipline * 0.0011F + o.bravery * 0.0006F, tired = town ? 0 : Math.min(0.5F, Math.max(0, steps - siege - 110) * 0.0011F); // nobody can do this for ever
		for (Squad q : squads(c, s)) {
			if (q.broken > 0 && --q.broken == 0) { // back in line, and they have not forgotten why they left it
				q.morale = Math.max(q.morale, 40);
				q.formation = s.formation;
			}
			q.morale = Math.max(0, Math.min(90, q.morale + lift * (q.reserve || q.broken > 0 ? 3 : 1) - (q.reserve ? tired * 0.4F : tired)));
			sum += q.morale * q.size();
			n += q.size();
		}
		double loss = s.started == 0 ? 0 : (s.dead + s.hurt * 0.6) / (double) (s.started + s.arrived);
		s.morale = n == 0 ? 0 : Math.max(0, sum / n - loss * 34);
	}

	/** Every fifteen seconds or so each side's officers look up and decide. */
	private void think(Campaign c, boolean first, Random r) {
		Side s = side(first);
		Officer o = c.commander(s);
		if (o == null || s.armies.isEmpty()) return;
		Faction f = Faction.at(s.faction);
		Situation now = see(c, first);
		Formation was = s.formation;
		Action before = s.action;
		boolean told = c.commanded(s); // a player has said what to do
		if (!told) {
			String fixed = c.settings().formations;
			Formation only = Formation.of(fixed);
			s.formation = only != null && only != Formation.COLUMN ? only : Mind.formation(o, f, now, s.formation, r);
			s.action = Mind.action(o, now, r);
			if (c.settings().tactics && steps >= 2) {
				if (s.tactic == null && !s.thought) {
					s.thought = steps > 26; // twice he may look at it, and then it is what it is
					s.tactic = plan(c, s, first, o, now, r);
					if (s.tactic != null) {
						s.thought = true;
						s.since = steps;
						s.stage = s.until = 0;
						s.caught = false;
						c.say(this, s, o.name + ": \"" + s.tactic.order + "\"", true);
						c.record("tactic", o.name + " at " + name + ": " + s.tactic.title.toLowerCase(java.util.Locale.ROOT) + ", " + s.tactic.example + ".");
					}
				}
				if (s.tactic != null) s.tactic.steer(c, this, s, side(!first), o, now, r);
			}
		}
		if (s.formation != was) s.changes++;
		boolean fresh = s.formation != was || steps < 12;
		for (int id : s.armies) {
			Army m = c.army(id);
			if (m == null) continue;
			for (Group g : m.groups) {
				Officer sub = c.officer(g.officer);
				if (sub == null || g.level != 1) continue;
				Formation thinks = Mind.formation(sub, f, now, g.formation, r);
				boolean no = !told && fresh && Mind.defies(sub, o, s.formation, thinks, r);
				if (no && !g.defiant) {
					c.say(this, s, sub.name + " of the " + g.name + " will not do it, and forms a " + thinks.title + " instead.", false);
					s.grumble = true;
				}
				g.defiant = no;
				g.formation = no ? thinks : s.formation;
			}
			for (int i = 0; i < m.squads.size(); i++) {
				Squad q = m.squads.get(i);
				if (q.broken > 0) continue;
				if (q.reserve) q.formation = Formation.RESERVE;
				else if (s.formation == Formation.FLANK && i % 4 == 3) q.formation = Formation.WEDGE; // the ones who go round
				else if (q.group >= 0 && q.group < m.groups.size()) q.formation = m.groups.get(q.group).formation;
				else q.formation = s.formation;
			}
		}
		if (Mind.commit(o, now, r)) {
			int sent = 0;
			for (Squad q : squads(c, s)) if (q.reserve && (sent < 2 || r.nextInt(3) > 0)) {
				q.reserve = false;
				q.formation = s.formation;
				q.morale = Math.min(90, q.morale + 6);
				sent += q.size();
			}
			if (sent > 0) {
				c.speak(this, s, "keep", false);
				c.say(this, s, o.name + " sends in " + sent + " who have been waiting.", true);
			}
		} else if (now.rested() < 0.05 && now.morale() > 40 && steps % 40 < 10) { // somebody has to get their breath back
			Squad tired = null;
			for (Squad q : squads(c, s)) if (!q.shown && !q.reserve && q.morale < 45 && (tired == null || q.morale < tired.morale)) tired = q;
			if (tired != null) tired.reserve = true;
		}
		if (!told) remark(c, s, o, now);
		if (!s.called && steps > 8 && Mind.call(o, now)) {
			s.called = true;
			c.help(this, first);
		}
		if (s.action == Action.WITHDRAW && before != Action.WITHDRAW) c.speak(this, s, "back", false);
		if (s.action == Action.PRESS && before != Action.PRESS) c.speak(this, s, "press", false);
		if (s.formation != was && steps > 3 && c.speak(this, s, voice(s.formation), false) == null && !c.settings().officerVoices) c.say(this, s, o.name + ": \"" + order(s.formation) + "\"", false);
		if (s.action == Action.WITHDRAW && before != Action.WITHDRAW && s.tactic == null) c.say(this, s, o.name + " has given the order to fall back.", true);
		if (s.action == Action.PRESS && before != Action.PRESS) c.say(this, s, who(f) + " are attacking with everything they have.", false);
	}

	private Tactic plan(Campaign c, Side s, boolean first, Officer o, Situation now, Random r) {
		if (!first && site >= 0 && steps < 6 && Plans.dug(c, site)) return Tactic.DEPTH;
		double fed = 0;
		for (Army m : c.armies(s)) fed = Math.max(fed, m.garrison ? 80 : m.supplies);
		return Tactic.think(this, s, first, o, now, fed, r);
	}

	/** What he has noticed. Each thing once. */
	private void remark(Campaign c, Side s, Officer o, Situation now) {
		if (steps < 3) return;
		int bit = 0;
		String say = null, voice = null;
		if (Math.abs(now.high()) > 0.32 && (s.said & 1) == 0) {
			bit = 1;
			voice = "high";
			say = now.high() > 0 ? s.action == Action.HOLD ? o.name + " has the hill and is not coming down from it." : null : s.formation == Formation.FLANK ? "They have the hill. " + o.name + " is sending people round it." : o.name + " wants that hill.";
		} else if (now.dark() && owls(s.faction) && (s.said & 4) == 0) {
			bit = 4;
			voice = "dark";
		} else if ((now.woods() > 0.45 || s.action == Action.HOLD) && (s.said & 2) == 0) {
			bit = 2;
			voice = "cover";
		} else if ((s.said & 8) == 0 && hungry(c, s)) {
			bit = 8;
			voice = "cut";
			say = "Nothing has come up the road to them for days. It is beginning to show.";
		}
		if (bit == 0) return;
		s.said |= bit;
		c.speak(this, s, voice, false);
		if (say != null) c.say(this, s, say, false);
	}

	private boolean hungry(Campaign c, Side s) {
		for (int id : s.armies) if (c.army(id) != null && !c.army(id).garrison && c.army(id).supplies < 25) return true;
		return false;
	}

	private static String who(Faction f) {
		return com.doctornowhere.war.War.title(f);
	}

	/** Which of an officer's lines goes with it. */
	static String voice(Formation f) {
		return switch (f) {
			case WEDGE -> "wedge";
			case FLANK -> "flank";
			case ENCIRCLE -> "ring";
			case SKIRMISH -> "loose";
			case RESERVE, COLUMN -> "back";
			default -> "line";
		};
	}

	static String order(Formation f) {
		return switch (f) {
			case LINE -> "Close up. Two ranks. Nobody goes back.";
			case WEDGE -> "On me, in a wedge.";
			case FLANK -> "Hold them here. The rest of you, round the side.";
			case ENCIRCLE -> "Spread out and close it behind them.";
			case SKIRMISH -> "Keep apart. Pick your shots.";
			case RESERVE -> "Get out of it for a minute. Breathe.";
			case COLUMN -> "Two by two. Move.";
		};
	}

	private void judge(Campaign c, Random r) {
		if (town) return; // that is for the people in it to decide
		for (boolean first : new boolean[]{true, false}) {
			Side s = side(first);
			int fit = count(c, first);
			boolean gone = fit == 0 || s.empty > 5 || !town && s.morale < 23 && steps > 15 && (wall <= 0 || first) || !town && fit < (s.started + s.arrived) * 0.13;
			if (s.action == Action.WITHDRAW && !town && !Tactic.pretends(this, s)) {
				if (++s.leaving > 9) gone = true;
			} else s.leaving = 0;
			if (gone) {
				end(c, !first);
				return;
			}
		}
		if (site >= 0 && !town && ground >= 1) end(c, true);
	}

	void end(Campaign c, boolean attackers) {
		if (over) return;
		over = true;
		winner = attackers ? 1 : 2;
		c.ended(this, attackers);
	}
}
