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
	 */
	public record Situation(double odds, double morale, double enemyMorale, int mine, double room, double rough, boolean defending, boolean town, double rested, int steps) {}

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
				case LINE -> 40 + (s.defending ? 22 : 0) + (s.odds < 1 ? 14 : 0) + (o.caution - 50) * 0.35 + (o.discipline - 50) * 0.2 - s.rough * 14;
				case WEDGE -> 34 + (s.odds > 1.05 ? 14 : -4) + (s.enemyMorale < 48 ? 14 : 0) + (o.bravery - 50) * 0.3 + (o.aggression - 50) * 0.3 - (s.defending ? 22 : 0) - (s.mine < 9 ? 12 : 0);
				case FLANK -> 33 + (s.odds > 0.85 && s.mine >= 16 ? 14 : -16) + s.room * 12 + (o.intelligence - 50) * 0.35 - (s.defending ? 8 : 0);
				case ENCIRCLE -> s.odds < 1.35 || s.mine < 24 ? -20 : 32 + (s.odds - 1.35) * 24 + s.room * 14 + (o.aggression - 50) * 0.25;
				case SKIRMISH -> 35 + s.rough * 26 + (1 - s.room) * 10 + (s.odds < 0.75 ? 12 : 0) + (o.adaptability - 50) * 0.25;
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
		double blur = (1 - o.judgment()) * 0.35, odds = s.odds * (1 + r.nextGaussian() * blur) * (0.85 + o.confidence / 330.0); // what he thinks they are
		double nerve = s.morale + (o.bravery - 50) * 0.25 + (o.morale - 50) * 0.15;
		if (nerve < 30 || odds < 0.42 - (o.bravery - 50) * 0.003 && s.steps > 20 && !s.town) return s.defending && s.town && nerve > 20 ? Action.HOLD : Action.WITHDRAW;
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
