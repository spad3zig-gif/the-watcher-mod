package com.doctornowhere.campaign;

import com.doctornowhere.war.Faction;

import java.util.Random;

/** What an officer makes of it. Good ones are right more often; none of them always is. */
public final class Mind {
	public enum Action { ADVANCE("moving up", "moving up"), HOLD("holding", "holding"), PRESS("attacking with everything", "attacking"), WITHDRAW("falling back", "falling back");

		public final String title, brief;

		Action(String title, String brief) {
			this.title = title;
			this.brief = brief;
		}
	}

	/**
	 * @param odds   our strength against theirs, 1 when it is even
	 * @param room   0 between houses, 1 in open fields
	 * @param rough  0 flat, 1 hills and woods
	 * @param rested how much of our side has not been in it yet, from 0 to 1
	 * @param high   how much higher we stand than they do, from -1 to 1
	 * @param woods  how much of it is trees, and how much is water
	 * @param dark   whether it is night
	 * @param wall   whether there is a wall between them that still stands
	 */
	public record Situation(double odds, double morale, double enemyMorale, int mine, double room, double rough, boolean defending, boolean town, double rested, int steps, double high, double woods, double water, boolean dark, boolean wall) {
		public Situation(double odds, double morale, double enemyMorale, int mine, double room, double rough, boolean defending, boolean town, double rested, int steps) {
			this(odds, morale, enemyMorale, mine, room, rough, defending, town, rested, steps, 0, 0, 0, false, false);
		}

		public Situation on(double high, double woods, double water, boolean dark, boolean wall) {
			return new Situation(odds, morale, enemyMorale, mine, room, rough, defending, town, rested, steps, high, woods, water, dark, wall);
		}
	}

	private Mind() {}

	/** How each side has always done it, before any officer has an opinion. */
	private static double habit(Faction f, Formation k) {
		return switch (f.look()) {
			case ALDER_RANGERS, PALE_ROAD, GLASS_EYE -> k == Formation.SKIRMISH ? 16 : k == Formation.LINE ? -6 : 0;
			case HOLLOW_CROWN, NINTH_DIVISION, LANTERN_GUARD -> k == Formation.LINE ? 13 : k == Formation.SKIRMISH ? -5 : 0;
			case IRONMOUTH_UNION, DROWNED_FLEET, SALT_REPUBLIC -> k == Formation.WEDGE ? 12 : 0;
			case HEARTHLESS, FORSAKEN -> k == Formation.ENCIRCLE ? 20 : k == Formation.LINE ? -18 : 0;
			case BLACK_ORCHARD, VESPER_INSTITUTE, COLLECTORS -> k == Formation.FLANK ? 13 : 0;
			default -> k == Formation.SKIRMISH || k == Formation.FLANK ? 5 : 0;
		};
	}

	public static Formation formation(Officer o, Faction f, Situation s, Formation now, Random r) {
		Formation best = now;
		double most = -1e9, blur = (1 - o.judgment()) * 26;
		for (Formation k : Formation.values()) {
			double v = switch (k) {
				case LINE -> 40 + (s.defending ? 22 : 0) + (s.odds < 1 ? 14 : 0) + (o.caution - 50) * 0.35 + (o.discipline - 50) * 0.2 - s.rough * 14 + s.high * 12 - s.woods * 11 + s.water * 14;
				case WEDGE -> 34 + (s.odds > 1.05 ? 14 : -4) + (s.enemyMorale < 48 ? 14 : 0) + (o.bravery - 50) * 0.3 + (o.aggression - 50) * 0.3 - (s.defending ? 22 : 0) - (s.mine < 9 ? 12 : 0) + s.high * 9 - s.water * 30 - s.woods * 6;
				case FLANK -> 31 + (s.odds > 0.85 && s.mine >= 16 ? 12 : -16) + s.room * 8 + (o.intelligence - 50) * 0.35 - (s.defending ? 8 : 0) + Math.max(0, -s.high) * 26 - (s.dark ? 5 : 0); // nobody clever walks straight up a hill
				case ENCIRCLE -> s.odds < 1.35 || s.mine < 24 ? -20 : 32 + (s.odds - 1.35) * 24 + s.room * 14 + (o.aggression - 50) * 0.25 - s.water * 40 - (s.dark ? 8 : 0);
				case SKIRMISH -> 35 + s.rough * 26 + (1 - s.room) * 10 + (s.odds < 0.75 ? 12 : 0) + (o.adaptability - 50) * 0.25 + s.woods * 20 + (s.dark ? 5 : 0);
				case RESERVE -> s.morale < 34 ? 46 + (o.caution - 50) * 0.3 : -30;
				case COLUMN -> -40; // only ever on a road
			};
			v += habit(f, k) + r.nextGaussian() * blur + (k == now ? 7 + (100 - o.adaptability) * 0.1 : 0); // changing it in the middle of a fight costs something
			if (v > most) {
				most = v;
				best = k;
			}
		}
		return best;
	}

	public static Action action(Officer o, Situation s, Random r) {
		double blur = (1 - o.judgment()) * 0.35, odds = s.odds * (1 + r.nextGaussian() * blur) * (0.85 + o.confidence / 330.0) * (1 + s.high * 0.18); // what he thinks they are
		double nerve = s.morale + (o.bravery - 50) * 0.25 + (o.morale - 50) * 0.15;
		if (nerve < 30 || odds < 0.42 - (o.bravery - 50) * 0.003 && s.steps > 20 && !s.town) return s.defending && s.town && nerve > 20 ? Action.HOLD : Action.WITHDRAW;
		if (s.wall && !s.defending) return odds > 1.9 - (o.aggression - 50) * 0.012 ? Action.PRESS : Action.HOLD; // over the wall, or wait for the guns to do their work
		if (!s.town && s.high > 0.32 && s.steps < 45 && odds < 1.5 && o.caution + o.intelligence > o.aggression + 30) return Action.HOLD; // let them come up
		if (!s.town && s.water > 0.2 && s.steps < 45 && odds < 1.5 && o.caution > 45) return Action.HOLD;
		if (s.defending) return odds > 1.45 && o.aggression > 55 ? Action.ADVANCE : Action.HOLD;
		if (odds > 1.35 - (o.aggression - 50) * 0.006 || s.enemyMorale < 38) return Action.PRESS;
		return odds < 0.8 + (o.caution - 50) * 0.004 ? Action.HOLD : Action.ADVANCE;
	}

	/** Whether to send in the ones who have been kept back. */
	static boolean commit(Officer o, Situation s, Random r) {
		if (s.rested <= 0) return false;
		double want = (s.enemyMorale < 45 ? 0.35 : 0) + (s.morale < 50 ? 0.4 : 0) + (s.odds < 0.8 ? 0.25 : 0) + (o.aggression - o.caution) * 0.003;
		return want + r.nextGaussian() * 0.12 > 0.42;
	}

	static boolean call(Officer o, Situation s) {
		return s.odds < 0.95 + (o.caution - 50) * 0.006 - (o.confidence - 50) * 0.003 || s.morale < 48;
	}

	/** Whether somebody further down does what he thinks is right instead. */
	static boolean defies(Officer sub, Officer over, Formation told, Formation thinks, Random r) {
		if (told == thinks) return false;
		double k = (100 - sub.loyalty) * 0.35 + (100 - sub.discipline) * 0.35 + sub.confidence * 0.2 + (sub.experience - over.experience) * 0.3;
		return r.nextDouble() * 100 < k - 28;
	}
}
