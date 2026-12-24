package com.doctornowhere.campaign;

import net.minecraft.server.MinecraftServer;

/** How much of it this computer can carry just now. Quick to give way, slow to ask for more. */
public final class Load {
	private static final double[] ACTIVE = {1, 0.8, 0.6, 0.42, 0.28}, SLOWER = {1, 1.25, 1.6, 2.1, 3};

	private double ms = 20;
	private int level, calm, trouble;
	private long since;
	/** Nanoseconds spent on the campaign in the last second, a tick on average, and the longest of them. */
	private long spent, worst, shownSpent, shownWorst;
	private int ticks;

	void tick(MinecraftServer server, boolean adaptive) {
		if (server.getTicks() % 20 != 0) return;
		shownSpent = ticks == 0 ? 0 : spent / ticks;
		shownWorst = worst;
		spent = worst = 0;
		ticks = 0;
		double now = server.getAverageTickTime();
		ms += (now - ms) * 0.25;
		if (!adaptive) {
			level = 0;
			return;
		}
		Runtime r = Runtime.getRuntime();
		boolean tight = r.totalMemory() - r.freeMemory() > r.maxMemory() * 0.93;
		if (ms > 42 || tight) {
			trouble++;
			calm = 0;
		} else if (ms < 30) {
			calm++;
			trouble = 0;
		} else calm = trouble = 0; // near enough: leave it alone
		if (trouble >= 5 && level < ACTIVE.length - 1) {
			level++;
			trouble = 0;
		} else if (calm >= 30 && level > 0) {
			level--;
			calm = 0;
		}
	}

	void took(long nanos) {
		spent += nanos;
		worst = Math.max(worst, nanos);
		ticks++;
	}

	/** 0 is everything, 4 is as little as it goes. */
	public int level() {
		return level;
	}

	public void force(int l) {
		level = Math.max(0, Math.min(ACTIVE.length - 1, l));
		calm = trouble = 0;
	}

	public double milliseconds() {
		return ms;
	}

	int active(int most) {
		return Math.max(8, (int) (most * ACTIVE[level]));
	}

	int every(int ticks) {
		return Math.max(2, (int) (ticks * SLOWER[level]));
	}

	double particles() {
		return ACTIVE[level];
	}

	public long microsPerTick() {
		return shownSpent / 1000;
	}

	public long worstMicros() {
		return shownWorst / 1000;
	}
}
