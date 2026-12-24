package com.doctornowhere.campaign;

import com.doctornowhere.war.WarMap;

import java.util.Random;

/** The people of one town, as numbers. Only the ones somebody could meet are ever more than that. */
public final class City {
	public enum District { HOMES, MARKET, WORKSHOPS, FARMS, BARRACKS, OFFICES, SUBURBS }

	public double people, housing, food, materials, prosperity = 55, damage;
	/** Blocks of each kind. */
	public int[] districts = new int[District.values().length];
	/** Trained and waiting to be told where to go. */
	public double recruits;
	/** What is being built now, or -1, and how far along it is. */
	public int building = -1;
	public double progress;
	public int peak, level;
	public long taken = -1;
	/** What stands outside the old town, what is still to be put up there, and the squares of ground that players have made their own. */
	public java.util.List<Plot> plots = new java.util.ArrayList<>();
	public java.util.List<Integer> owed = new java.util.ArrayList<>();
	public java.util.Set<Integer> touched = new java.util.HashSet<>();
	/** How much of the wall stands, from 0 to 100, and where it does not. */
	public double wall = 100;
	public java.util.List<Breach> breaches = new java.util.ArrayList<>();
	/** Whether the gates are shut. */
	public boolean shut;
	/** The last thing it finished building, or -1. */
	transient int last = -1;

	/** A hole in the wall, seen from the middle of town. */
	public static final class Breach {
		public double angle;
		/** Whether the blocks are gone, or only the numbers say so yet; and whether somebody is filling it in. */
		public boolean open, mending;
	}

	static City found(WarMap.Site s) {
		Random r = new Random(s.seed() ^ 0x51F7);
		City c = new City();
		double[] base = {70 + r.nextInt(190), 2400 + r.nextInt(5200), 11000 + r.nextInt(17000)};
		c.people = base[s.size().ordinal()];
		c.housing = c.people * (1.05 + r.nextDouble() * 0.2);
		int blocks = Math.max(1, (int) (c.people / 420));
		c.districts[District.HOMES.ordinal()] = blocks;
		c.districts[District.MARKET.ordinal()] = Math.max(1, blocks / 6);
		c.districts[District.WORKSHOPS.ordinal()] = Math.max(s.size() == WarMap.Size.VILLAGE ? 0 : 1, blocks / 5);
		c.districts[District.FARMS.ordinal()] = Math.max(1, (int) Math.ceil((c.people * 1.04 - c.districts[District.MARKET.ordinal()] * 260) / 640)); // nobody starts out hungry
		c.districts[District.BARRACKS.ordinal()] = s.size().ordinal() * 2;
		c.districts[District.OFFICES.ordinal()] = s.size().ordinal();
		c.food = c.people * 6;
		c.materials = 40 + c.people / 40;
		c.recruits = c.people * 0.012 + s.size().ordinal() * 12;
		c.peak = (int) c.people;
		return c;
	}

	public int of(District d) {
		return districts[d.ordinal()];
	}

	public int blocks() {
		int n = 0;
		for (int d : districts) n += d;
		return n;
	}

	public String kind() {
		return people < 60 ? "Outpost" : people < 1000 ? "Village" : people < 5000 ? "Town" : people < 15000 ? "City" : people < 40000 ? "Large city" : "Metropolis";
	}
}
