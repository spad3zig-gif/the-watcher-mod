package com.doctornowhere.campaign;

/** What a faction has besides its towns. */
public final class Realm {
	/** What it can get better at. Each level costs more than the one before. */
	public enum Tech { ARMS("Arms"), ARMOR("Armor"), MEDICINE("Medicine"), SUPPLY("Supply"), WALLS("Fortification"), INDUSTRY("Industry"), FARMING("Farming");

		public final String title;

		Tech(String title) {
			this.title = title;
		}
	}

	public double treasury = 120, research;
	public int[] tech = new int[Tech.values().length];
	/** What it is working on. */
	public int studying;
	/** How every other side stands with it, from -100 to 100, and whether they are allies. */
	public int[] feeling = new int[0];
	public boolean[] ally = new boolean[0];
	public long lastRaised = -100000;
	public int battlesWon, battlesLost, soldiersLost;

	public int level(Tech t) {
		return tech[t.ordinal()];
	}

	static double cost(int level) {
		return 60 * Math.pow(1.7, level);
	}
}
