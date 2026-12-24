package com.doctornowhere.entity;

import java.util.EnumMap;
import java.util.Map;

/**
 * What kind of animal it is. Speeds in blocks a tick: a player walks 0.22 and sprints 0.28.
 *
 * @param accel    how quickly it gets there; heavy ones take a while, and as long to stop
 * @param turn     degrees a tick when standing; at a run it can only turn about half as fast, which is how you get away from it
 * @param sight    blocks, by daylight, at somebody walking upright
 * @param hearing  1 is a dog
 * @param smell    how far it can follow blood
 * @param stamina  seconds of running it has in it
 * @param low      gets down on its hands to come through doors and windows
 * @param digs     comes out of the ground, and goes back into it
 * @param ceiling  can hang from a ceiling
 * @param heavy    breaks a door in one or two blows
 * @param pack     does not come alone
 * @param freezes  never moves while somebody watches
 * @param stubborn does not break off when it is hurt
 * @param windup   ticks between lifting its arm and the blow: the moment to step aside
 */
public record Nature(float walk, float run, float accel, float turn, float sight, float hearing, float smell, float stamina, boolean climbs, boolean low, boolean digs, boolean ceiling, boolean heavy, boolean pack, boolean freezes, boolean stubborn, boolean leaps, int windup, float reach) {
	private static final Map<Creature, Nature> ALL = new EnumMap<>(Creature.class);

	private static void put(Creature c, double walk, double run, double accel, double turn, double sight, double hearing, double smell, double stamina, int windup, double reach, String can) {
		ALL.put(c, new Nature((float) walk, (float) run, (float) accel, (float) turn, (float) sight, (float) hearing, (float) smell, (float) stamina, can.contains("climb"), can.contains("low"), can.contains("dig"), can.contains("ceiling"), can.contains("heavy"), can.contains("pack"), can.contains("freeze"), can.contains("stubborn"), can.contains("leap"), windup, (float) reach));
	}

	static {
		put(Creature.PALE_WITNESS, 0.13, 0.38, 0.022, 9, 80, 0.7, 0.4, 18, 10, 2.9, "low");
		put(Creature.HOLLOW_SWARM, 0.19, 0.46, 0.070, 24, 26, 1.4, 0.8, 9, 7, 2.3, "climb dig ceiling pack leap");
		put(Creature.THE_REMNANT, 0.07, 0.15, 0.020, 7, 30, 0.8, 0.5, 600, 11, 2.0, "stubborn");
		put(Creature.SKYBOUND, 0.17, 0.34, 0.010, 4, 110, 0.6, 0.2, 60, 16, 5.0, "heavy stubborn");
		put(Creature.DAYSTAR, 0.12, 0.30, 0.030, 10, 90, 0.5, 0.2, 20, 10, 2.5, "");
		put(Creature.THE_MAW, 0.19, 0.48, 0.040, 13, 44, 1.0, 1.4, 11, 7, 2.6, "dig pack leap");
		put(Creature.THE_CHOIR, 0.08, 0.15, 0.008, 5, 34, 1.5, 0.6, 600, 14, 2.9, "heavy stubborn dig");
		put(Creature.THE_TENANT, 0.12, 0.47, 0.060, 18, 40, 1.1, 0.6, 14, 7, 2.6, "climb low ceiling freeze");
		put(Creature.THE_STITCHER, 0.12, 0.30, 0.030, 11, 46, 0.9, 0.9, 25, 8, 3.0, "climb low ceiling");
		put(Creature.THE_MOURNER, 0.09, 0.42, 0.050, 14, 34, 0.8, 0.3, 14, 8, 2.4, "low stubborn");
		put(Creature.THE_USHER, 0.10, 0.24, 0.020, 8, 50, 0.6, 0.2, 60, 10, 2.4, "stubborn");
		put(Creature.THE_KENNEL, 0.21, 0.50, 0.045, 12, 40, 1.5, 3.0, 13, 7, 2.6, "pack leap");
		put(Creature.THE_UNDERSTUDY, 0.16, 0.35, 0.040, 15, 48, 1.0, 0.4, 20, 7, 2.2, "low climb");
		put(Creature.THE_WIDOW_MACHINE, 0.10, 0.26, 0.006, 2.6, 60, 0.5, 0.2, 600, 15, 4.2, "heavy stubborn");
		put(Creature.THE_QUIET, 0.11, 0.36, 0.040, 13, 44, 1.6, 0.4, 16, 9, 2.6, "low");
	}

	public static Nature of(Creature c) {
		return ALL.get(c);
	}

	/** The same animal where it is cold, wet, dark or dry. */
	public static Nature of(Creature c, int land) {
		Nature n = ALL.get(c);
		boolean big = c == Creature.SKYBOUND || c == Creature.THE_WIDOW_MACHINE;
		return switch (land) {
			// waits under the snow; heavier, and not as quick
			case 1 -> new Nature(n.walk, n.run * 0.95F, n.accel, n.turn, n.sight, n.hearing * 1.1F, n.smell, n.stamina * 1.2F, n.climbs, n.low, !big, n.ceiling, n.heavy, n.pack, n.freezes, n.stubborn, n.leaps, n.windup, n.reach);
			// slower, but its nose is better and it does not get tired
			case 2 -> new Nature(n.walk, n.run * 0.90F, n.accel, n.turn, n.sight * 0.8F, n.hearing, n.smell * 2, n.stamina * 2, n.climbs, n.low, n.digs, n.ceiling, n.heavy, n.pack, n.freezes, n.stubborn, n.leaps, n.windup, n.reach);
			// up a tree and down again
			case 3 -> new Nature(n.walk, n.run, n.accel, n.turn * 1.15F, n.sight * 0.8F, n.hearing * 1.35F, n.smell, n.stamina, n.climbs, n.low, n.digs, n.ceiling, n.heavy, n.pack, n.freezes, n.stubborn, n.leaps || !big && n.run > 0.3F, n.windup, n.reach);
			// thin and fast, and it sees you from very far away
			case 4 -> new Nature(n.walk * 1.1F, n.run * 1.10F, n.accel, n.turn, n.sight * 1.4F, n.hearing, n.smell, n.stamina * 0.8F, n.climbs, n.low, n.digs, n.ceiling, n.heavy, n.pack, n.freezes, n.stubborn, n.leaps, n.windup, n.reach);
			default -> n;
		};
	}
}
