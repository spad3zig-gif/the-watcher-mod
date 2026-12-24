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
	/** Until when, on the campaign's own clock, they have promised not to shoot, and until when they trade. */
	public long[] truce = new long[0], trade = new long[0];
	/** How many battles they had lost when they last agreed on anything. */
	public int tired;
	/** What they tried last, because the others have seen it; and since when they have left nothing standing. */
	public int lastPlan = -1;
	public long lastBurnt = -100000;
	public long lastRaised = -100000;
	public int battlesWon, battlesLost, soldiersLost;

	void room(int sides) {
		if (feeling.length < sides) feeling = java.util.Arrays.copyOf(feeling, sides);
		if (ally.length < sides) ally = java.util.Arrays.copyOf(ally, sides);
		if (truce == null || truce.length < sides) truce = truce == null ? new long[sides] : java.util.Arrays.copyOf(truce, sides);
		if (trade == null || trade.length < sides) trade = trade == null ? new long[sides] : java.util.Arrays.copyOf(trade, sides);
		if (tech.length < Tech.values().length) tech = java.util.Arrays.copyOf(tech, Tech.values().length);
	}

	public int level(Tech t) {
		return tech[t.ordinal()];
	}

	static double cost(int level) {
		return 60 * Math.pow(1.7, level);
	}
}
