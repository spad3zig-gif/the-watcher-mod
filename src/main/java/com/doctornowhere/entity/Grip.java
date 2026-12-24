package com.doctornowhere.entity;

/** Where a giant's right hand is while it picks somebody up, in blocks from between its feet. The same on both sides, so that whoever is in it is where the hand is. */
public final class Grip {
	/** When it closes, when it is all the way up, when it lets go. */
	public static final int CLOSES = 12, UP = 34, THROWS = 74, OVER = 92;

	private Grip() {}

	private static float smooth(float t) {
		t = Math.max(0, Math.min(1, t));
		return t * t * (3 - 2 * t);
	}

	private static float lerp(float t, float a, float b) {
		return a + (b - a) * t;
	}

	/** @param low for the one that crawls @return to its right, up, and forward */
	public static float[] at(boolean low, float t) {
		float top = low ? 6.4F : 11.6F, reach = low ? 6.6F : 5.6F;
		float down = smooth(t / CLOSES), up = smooth((t - CLOSES) / (UP - CLOSES)), out = smooth((t - THROWS + 10) / 10), back = smooth((t - THROWS - 4) / 14);
		float x = lerp(down, 2.6F, 0.6F), y = lerp(down, low ? 2.4F : 4.5F, 0.9F), z = lerp(down, 1.5F, reach);
		x = lerp(up, x, 0.9F);
		y = lerp(up, y, top) + (t > UP && t < THROWS - 10 ? 0.15F * (float) Math.sin(t * 0.25) : 0);
		z = lerp(up, z, low ? 4.6F : 3.6F);
		// arm back, and away
		y = lerp(out, y, top + 1.2F);
		z = lerp(out, z, t < THROWS ? 0.5F : low ? 7F : 6.5F);
		return new float[]{lerp(back, x, 2.6F), lerp(back, y, low ? 2.4F : 4.5F), lerp(back, z, 1.5F)};
	}
}
