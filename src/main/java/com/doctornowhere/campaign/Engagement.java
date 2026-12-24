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

	/** Its front line as people, while a player is near enough. */
	public transient Field field;
	/** Being fought in a town in front of a player, by {@link com.doctornowhere.war.Battle}. */
	public transient boolean town;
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
		return Wheels.worth(Math.max(0, t), Math.max(0, k));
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
		return site >= 0 ? 0.35 : (Math.floorMod(id * 7919, 100)) / 130.0;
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
		return new Situation(mine * quality(c, me) / (theirs * quality(c, them)), me.morale, them.morale, n, town ? 0.25 : 1 - rough() * 0.5, rough(), !first && town || !first && me.action == Action.HOLD, town, rested / mine, steps);
	}

	private static double quality(Campaign c, Side s) {
		Realm r = c.realm(s.faction);
		return 1 + r.level(Realm.Tech.ARMS) * 0.07 + r.level(Realm.Tech.ARMOR) * 0.05;
	}

	/** Two seconds of it. */
	public void step(Campaign c, Random r) {
		if (over) return;
		steps++;
		for (boolean first : new boolean[]{true, false}) {
			Side s = side(first);
			s.armies.removeIf(i -> c.army(i) == null);
			if (--s.next <= 0) {
				s.next = 6 + r.nextInt(5);
				think(c, first, r);
			}
		}
		if (!town) {
			double pace = c.settings().battlePace;
			fire(c, true, pace, r);
			fire(c, false, pace, r);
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
		double how = s.action == Action.PRESS ? 1.3 : s.action == Action.HOLD ? 0.85 : s.action == Action.WITHDRAW ? 0.45 : 1;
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
		if (site >= 0 && first && s.action != Action.HOLD) ground = Math.max(0, Math.min(1, ground + (mine.size() - theirs.size() * 0.85) * 0.0011 * pace + (s.action == Action.PRESS ? 0.0016 : 0.0002)));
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
		float lift = o == null ? 0.02F : 0.05F + o.discipline * 0.0011F + o.bravery * 0.0006F, tired = town ? 0 : Math.min(0.5F, Math.max(0, steps - 110) * 0.0011F); // nobody can do this for ever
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
				if (no && !g.defiant) c.say(this, s, sub.name + " of the " + g.name + " will not do it. His people form a " + thinks.title + " instead.", false);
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
		if (!s.called && steps > 8 && Mind.call(o, now)) {
			s.called = true;
			c.help(this, first);
		}
		if (s.action == Action.WITHDRAW && before != Action.WITHDRAW) c.speak(this, s, "back", false);
		if (s.action == Action.PRESS && before != Action.PRESS) c.speak(this, s, "press", false);
		if (s.formation != was && steps > 3 && c.speak(this, s, voice(s.formation), false) == null && !c.settings().officerVoices) c.say(this, s, o.name + ": \"" + order(s.formation) + "\"", false);
		if (s.action == Action.WITHDRAW && before != Action.WITHDRAW) c.say(this, s, o.name + " has given the order to fall back.", true);
		if (s.action == Action.PRESS && before != Action.PRESS) c.say(this, s, who(f) + " are attacking with everything they have.", false);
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
			boolean gone = fit == 0 || s.empty > 5 || !town && s.morale < 23 && steps > 15 || !town && fit < (s.started + s.arrived) * 0.13;
			if (s.action == Action.WITHDRAW && !town) {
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
