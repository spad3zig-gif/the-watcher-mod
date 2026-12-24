package com.doctornowhere.campaign;

import com.doctornowhere.campaign.Mind.Action;
import com.doctornowhere.campaign.Mind.Situation;
import com.doctornowhere.war.Faction;

import java.util.Random;

/**
 * Things that have been done on a battlefield before, and what they did to the people on the other side of it. An officer
 * who has read enough remembers one of them when the ground and the numbers look right. It lasts for as long as it lasted
 * then: every one of them has a moment in which it can go wrong.
 */
public enum Tactic {
	CANNAE("The middle gives way", "as Hannibal did at Cannae in 216 BC", "Let the middle go back. Slowly. Wait for the wings."),
	OBLIQUE("Everything on one wing", "as Frederick did at Leuthen in 1757", "Make a noise on the left. All of it goes in on the right."),
	REVERSE_SLOPE("Behind the crest", "as Wellington did at Waterloo in 1815", "Lie down behind the crest. Nobody gets up before I say so."),
	FEIGNED("Running, and turning round", "as the Normans are said to have done at Hastings in 1066", "Run. Look as if you mean it. Then turn round."),
	DEPTH("Three lines, one behind the other", "as at Kursk in 1943", "The first line holds as long as it can, and comes back to the second."),
	STORM("Small groups, past everything that shoots back", "as the storm troops did in the spring of 1918", "In small groups. Go past what holds. Somebody else will see to it."),
	BARRAGE("Walking behind their own shells", "as at Vimy in 1917", "Fifty paces behind the shells, and no closer. Walk."),
	NARROWS("A narrow place, and nobody leaves it", "as at Thermopylae in 480 BC", "They can only come at us a few at a time. Here is good enough.");

	/** What it is, who did it, and what he says to his people. */
	public final String title, example, order;

	Tactic(String title, String example, String order) {
		this.title = title;
		this.example = example;
		this.order = order;
	}

	/** Which one comes to his mind, or null. */
	static Tactic think(Engagement e, Engagement.Side s, boolean first, Officer o, Situation now, double fed, Random r) {
		if (r.nextInt(100) > 18 + (o.intelligence - 40) * 0.7 + (o.experience - 40) * 0.35) return null; // most of them have not read that much
		Tactic best = null;
		double most = 38 + r.nextInt(20);
		boolean def = now.defending();
		Faction f = Faction.at(s.faction);
		for (Tactic t : values()) {
			double v = switch (t) {
				case CANNAE -> now.town() || now.odds() < 0.7 || now.odds() > 1.5 || now.mine() < 24 ? 0 : 42 + now.room() * 14 + (o.intelligence - 50) * 0.5 - now.water() * 30 - now.woods() * 22;
				case OBLIQUE -> now.town() || now.odds() < 0.75 || now.mine() < 18 ? 0 : 44 + (o.discipline - 50) * 0.4 + now.room() * 8 - (def ? 14 : 0);
				case REVERSE_SLOPE -> now.town() || now.high() < 0.15 ? 0 : 58 + now.high() * 26 + (o.caution - 50) * 0.3;
				case FEIGNED -> now.town() || now.odds() > 1.3 || now.mine() < 14 ? 0 : 40 + (o.discipline - 50) * 0.35 + (o.adaptability - 50) * 0.35 + now.woods() * 14;
				case DEPTH -> !def || now.mine() < 24 ? 0 : 46 + (o.caution - 50) * 0.4 + (now.odds() < 0.9 ? 12 : 0) + (now.town() ? 10 : 0);
				case STORM -> def || now.mine() < 14 ? 0 : 42 + now.rough() * 14 + (now.town() ? 12 : 0) + (o.adaptability - 50) * 0.35 + (o.bravery - 50) * 0.2 + (now.dark() ? 8 : 0);
				case BARRAGE -> def || fed < 55 || now.mine() < 20 ? 0 : 45 + (fed - 55) * 0.2 + (o.discipline - 50) * 0.3 - (now.dark() ? 20 : 0) + (f.look() == Faction.IRONMOUTH_UNION || f.look() == Faction.NINTH_DIVISION ? 9 : 0);
				case NARROWS -> now.odds() > 0.62 || now.town() && !def ? 0 : 48 + now.rough() * 22 + now.water() * 18 + (o.bravery - 50) * 0.4;
			};
			v += r.nextGaussian() * 9;
			if (v > most) {
				most = v;
				best = t;
			}
		}
		return best;
	}

	/** Steps since he thought of it. */
	private static int age(Engagement e, Engagement.Side s) {
		return e.steps - s.since;
	}

	/** Whether they are only pretending to run. */
	static boolean pretends(Engagement e, Engagement.Side s) {
		return s.tactic == FEIGNED && age(e, s) >= 6 && age(e, s) < 15;
	}

	/** What everybody does about it just now. */
	void steer(Campaign c, Engagement e, Engagement.Side s, Engagement.Side them, Officer o, Situation now, Random r) {
		int t = age(e, s);
		switch (this) {
			case CANNAE -> {
				if (t < 26) set(s, Formation.LINE, Action.HOLD);
				else if (t < 80) {
					if (s.stage == 0) {
						s.stage = 1;
						s.caught = storms(them);
						c.say(e, s, s.caught ? "The wings have closed. They are standing on each other's feet in there." : "The wings go round, but nobody has followed the middle.", true);
					}
					set(s, Formation.ENCIRCLE, Action.PRESS);
				} else done(s);
			}
			case OBLIQUE -> {
				if (t < 14) set(s, Formation.SKIRMISH, Action.ADVANCE);
				else if (t < 62) {
					if (s.stage == 0) {
						s.stage = 1;
						c.say(e, s, "It was never the left. All of them are coming in on the right.", true);
					}
					set(s, Formation.FLANK, Action.PRESS);
				} else done(s);
			}
			case REVERSE_SLOPE -> {
				if (t < 90 && (s.stage == 0 || t < s.until)) set(s, Formation.LINE, Action.HOLD);
				if (s.stage == 0 && t > 10 && storms(them)) {
					s.stage = 1;
					s.until = t + 26;
					c.say(e, s, "They get up behind the crest, all at once, at forty paces.", true);
				}
				if (t >= 90 || s.stage == 1 && t >= s.until) done(s);
			}
			case FEIGNED -> {
				if (t < 6) set(s, Formation.LINE, Action.HOLD);
				else if (t < 15) set(s, Formation.SKIRMISH, Action.WITHDRAW);
				else if (t < 48) {
					if (s.stage == 0) {
						Officer q = c.commander(them);
						s.stage = 1;
						s.caught = q == null || r.nextInt(100) > q.caution * 0.45 + q.experience * 0.4;
						c.say(e, s, s.caught ? "They turn round. The ones who were chasing them have no line any more." : "Nobody comes after them. " + (q == null ? "They" : q.name) + " has seen that before.", true);
						if (s.caught) them.morale = Math.max(20, them.morale - 8);
					}
					set(s, Formation.WEDGE, s.caught ? Action.PRESS : Action.HOLD);
				} else done(s);
			}
			case DEPTH -> {
				if (s.stage == 0) {
					set(s, Formation.LINE, Action.HOLD);
					if (t > 60 || t > 24 && them.morale < 50) {
						s.stage = 1;
						s.until = t + 34;
						c.say(e, s, "They have come as far as they will come. Now it goes the other way.", true);
						for (Army a : c.armies(s)) for (Squad q : a.squads) q.reserve = false;
					}
				} else if (t < s.until) set(s, Formation.WEDGE, Action.PRESS);
				else done(s);
			}
			case STORM -> {
				if (t < 64) set(s, Formation.SKIRMISH, Action.PRESS);
				else done(s);
			}
			case BARRAGE -> {
				if (s.stage == 0) {
					s.stage = 1;
					for (Army a : c.armies(s)) a.supplies = Math.max(5, a.supplies - 9);
				}
				if (t < 46) set(s, Formation.LINE, Action.ADVANCE);
				else done(s);
			}
			case NARROWS -> {
				if (now.morale() > 17 && t < 120) set(s, Formation.LINE, Action.HOLD);
				else done(s);
			}
		}
	}

	private static boolean storms(Engagement.Side s) {
		return s.action == Action.PRESS || s.action == Action.ADVANCE;
	}

	private static void set(Engagement.Side s, Formation f, Action a) {
		s.formation = f;
		s.action = a;
	}

	private static void done(Engagement.Side s) {
		s.tactic = null;
		s.stage = 0;
	}

	/** How much harder they hit because of it. */
	static double hits(Engagement e, Engagement.Side s) {
		double v = e.surprise > e.steps ? s == e.a ? 1.45 : 0.55 : 1;
		if (s.tactic == null) return v;
		int t = age(e, s);
		return v * switch (s.tactic) {
			case CANNAE -> s.stage == 0 ? 0.85 : s.caught ? 1.55 : 1.05;
			case OBLIQUE -> s.stage == 0 ? 0.7 : 1.32;
			case REVERSE_SLOPE -> s.stage == 1 && t < s.until - 16 ? 1.9 : 1.05;
			case FEIGNED -> s.stage == 0 ? 0.5 : s.caught ? 1.75 : 0.9;
			case DEPTH -> s.stage == 0 ? 0.95 : 1.35;
			case STORM -> t < 44 ? 1.3 : 0.9; // and then they are far ahead of everybody who carries anything
			case BARRAGE -> 1.28;
			case NARROWS -> 1.1;
		};
	}

	/** How much better they stand. */
	static double stands(Engagement e, Engagement.Side s) {
		if (s.tactic == null) return 1;
		return switch (s.tactic) {
			case CANNAE -> s.stage == 0 ? 1.12 : 1;
			case REVERSE_SLOPE -> s.stage == 0 ? 1.6 : 1.1;
			case FEIGNED -> s.stage == 0 ? 0.9 : 1;
			case DEPTH -> s.stage == 0 ? 1.3 : 0.95;
			case STORM -> 1.18;
			case NARROWS -> 1.6;
			default -> 1;
		};
	}
}
