package com.doctornowhere.campaign;

import com.doctornowhere.war.TownPlan;

/** A building the town has put up since anybody first drew it on a map. It stands on the same grid as the rest of the town, outside the walls. */
public final class Plot {
	public static final int BUILDING = 0, STANDING = 1, LEFT = 2;

	/** Which square of the grid. */
	public int i, j;
	/** The floor people stand on. */
	public int y;
	public int kind, side, floors = 1;
	public long seed;
	public int state = BUILDING;
	/** Whether there is a street to it. */
	public boolean paved;

	public TownPlan.Kind kind() {
		return TownPlan.Kind.values()[Math.floorMod(kind, TownPlan.Kind.values().length)];
	}
}
