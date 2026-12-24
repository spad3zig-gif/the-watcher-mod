package com.doctornowhere.campaign;

import java.util.Random;

/** Somebody who decides things. No two of them would do the same. Every trait runs from 0 to 100. */
public final class Officer {
	public int id;
	public String name = "";
	public int intelligence, experience, confidence, bravery, caution, loyalty, discipline, aggression, adaptability, morale;
	public int battles, wins;
	/** The uuid of the player this is, or null. */
	public String player;

	/** @param temper how a faction likes its officers: aggression above or below the middle */
	public static Officer born(int id, int experience, int temper, Random r) {
		Officer o = new Officer();
		o.id = id;
		o.name = Trooper.name(r);
		o.experience = clamp(experience + spread(r, 12));
		o.intelligence = clamp(52 + spread(r, 22));
		o.confidence = clamp(50 + spread(r, 24));
		o.bravery = clamp(55 + temper / 2 + spread(r, 22));
		o.caution = clamp(50 - temper / 2 + spread(r, 24));
		o.loyalty = clamp(66 + spread(r, 20));
		o.discipline = clamp(58 + spread(r, 22));
		o.aggression = clamp(48 + temper + spread(r, 22));
		o.adaptability = clamp(50 + spread(r, 24));
		o.morale = clamp(70 + spread(r, 12));
		return o;
	}

	private static int spread(Random r, int by) {
		return (int) Math.round(r.nextGaussian() * by);
	}

	static int clamp(double v) {
		return (int) Math.max(0, Math.min(100, v));
	}

	/** How seldom he gets it wrong, from 0 to 1. */
	double judgment() {
		return (intelligence * 0.45 + experience * 0.55) / 100;
	}

	void fought(boolean won) {
		battles++;
		if (won) wins++;
		experience = clamp(experience + (won ? 6 : 4) * (1 + adaptability / 100.0));
		confidence = clamp(confidence + (won ? 7 : -8));
		morale = clamp(morale + (won ? 6 : -10));
	}

	/** The one thing people say about him. */
	public String known() {
		int most = 0;
		String s = "steady";
		int[] v = {aggression, caution, bravery, intelligence, adaptability, 100 - discipline, 100 - loyalty, 100 - experience};
		String[] w = {"aggressive", "careful", "fearless", "clever", "quick to change his mind", "undisciplined", "looking out for himself", "green"};
		for (int i = 0; i < v.length; i++) if (v[i] > most && v[i] > 68) {
			most = v[i];
			s = w[i];
		}
		return s;
	}
}
