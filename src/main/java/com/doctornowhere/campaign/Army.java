package com.doctornowhere.campaign;

import java.util.ArrayList;
import java.util.List;

/** People, who leads them, and where they are going. */
public final class Army {
	public enum Order { REST, MARCH, FIGHT, RETREAT, SERVE }

	public int id, faction;
	/** The town that raised it, and feeds it. */
	public int home = -1;
	public String name = "";
	public double x, z;
	public int commander = -1, second = -1;
	public Order order = Order.REST;
	/** Where it is going, by way of which towns, and how far it has come. */
	public int target = -1;
	public List<Integer> route = new ArrayList<>();
	public double travelled;
	public float supplies = 100;
	public List<Squad> squads = new ArrayList<>();
	public List<Group> groups = new ArrayList<>();
	public int tier = -1;
	public int most, lost, kills;
	/** What they have that drives. */
	public int tanks, trucks;
	/** And what flies. */
	public int choppers;
	/** The side whose base they are on their way to, or -1. */
	public int raids = -1;
	/** The people inside a town's walls: here only for as long as the siege lasts. */
	public boolean garrison;
	public int engagement = -1;
	/** The player who gives it its orders, or null. */
	public String player;
	public long idleSince;
	/** For a supply column: what it carries and how much, which army it is for, who walks beside it and for how much, and how far along the road somebody is waiting. */
	public String cargo, escort;
	/** People who were only ever there to carry something. Without it they are nobody's army. */
	public boolean carriers;
	public double load, trouble;
	public int feeds = -1, reward;

	/** The line whose train it is waiting for or sitting in, or -1; the station it got in at, and since when. */
	public int rail = -1, railFrom = -1;
	/** The ship it is on, or is waiting for, and where that goes. */
	public int ship = -1, shipTo = -1;
	public long railSince;

	/** The town it is sitting in front of without attacking it, or -1. */
	public int rings = -1;
	/** Eight people, two hundred fires. */
	public boolean decoy;
	/** On its way in the dark, to somebody who is asleep. */
	public boolean quiet;

	/** The road it is on, worked out again after loading. */
	public transient double[][] path;
	public transient double length;
	/** Its people on the road, while somebody can see them. */
	public transient Detachment seen;
	/** Not on the road before this tick: the ones who were in the battle are still walking off. */
	transient long shy;

	/** Whether they have come to fight, and not to hold a wall or to carry bread. */
	public boolean fights() {
		return !garrison && !carriers && !decoy;
	}

	public int size() {
		int n = 0;
		for (Squad s : squads) n += s.size();
		return n;
	}

	/** What drives, in words, or nothing. */
	public String wheels() {
		return tanks + trucks + choppers == 0 ? "" : tanks + trucks == 0 ? choppers + (choppers == 1 ? " helicopter" : " helicopters") : (tanks > 0 ? tanks + (tanks == 1 ? " tank" : " tanks") : "") + (tanks > 0 && trucks > 0 ? " and " : "") + (trucks > 0 ? trucks + (trucks == 1 ? " truck" : " trucks") : "") + (choppers > 0 ? ", " + choppers + (choppers == 1 ? " helicopter" : " helicopters") : "");
	}

	public int fit() {
		int n = 0;
		for (Squad s : squads) n += s.men.fit();
		return n;
	}

	public float morale() {
		double m = 0;
		int n = 0;
		for (Squad s : squads) {
			m += s.morale * s.size();
			n += s.size();
		}
		return n == 0 ? 0 : (float) (m / n);
	}

	/** @return the squad that has him, or null */
	public Squad with(int trooper) {
		for (Squad s : squads) if (s.men.find(trooper) >= 0) return s;
		return null;
	}
}
