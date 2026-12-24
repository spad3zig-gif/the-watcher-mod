package com.watcherbattles;

import net.minecraft.util.math.Vec3d;

/** A soldier with a place in the line. While there is one, that is where they go and where they stay, whatever else they had in mind. */
public interface Drilled {
	Vec3d battles$station();

	double battles$pace();

	/** @param at null to let them think for themselves again */
	void battles$station(Vec3d at, double pace);

	/** On the ground, and waiting for somebody. */
	void battles$down();
}
