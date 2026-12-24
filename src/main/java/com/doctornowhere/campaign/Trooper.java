package com.doctornowhere.campaign;

import com.doctornowhere.entity.SoldierEntity.Role;

import java.util.Random;

/**
 * One soldier, in one number. Thousands of these cost less than a single chunk.
 * number 24 | experience 8 | skill 6 | loyalty 5 | rank 3 | role 3 | wound 2 | gear 3 | face 10
 */
public final class Trooper {
	public static final Role[] ROLES = {Role.MILITIA, Role.REGULAR, Role.ELITE, Role.MEDIC, Role.SNIPER, Role.GUNNER, Role.OFFICER};
	public static final String[] RANKS = {"Recruit", "Private", "Corporal", "Sergeant", "Lieutenant", "Captain", "Major", "General"};
	private static final String[] FIRST = {"Ada", "Anton", "Beck", "Bram", "Cass", "Clem", "Dara", "Dov", "Edda", "Emil", "Faye", "Finn", "Greta", "Gus", "Hana", "Hale", "Ines", "Ivo", "Jory", "June", "Kit", "Kaya", "Lars", "Lena", "Mack", "Mira", "Nils", "Nora", "Otto", "Orla", "Pavel", "Pia", "Quinn", "Rafe", "Rosa", "Sten", "Sula", "Tam", "Thea", "Ulf", "Vera", "Wes", "Willa", "Yann", "Zora"};
	private static final String[] LAST = {"Abel", "Ash", "Barrow", "Birch", "Calder", "Crane", "Dunn", "Ellery", "Farrow", "Finch", "Gage", "Grieve", "Hask", "Holt", "Ibsen", "Jarrow", "Keel", "Kestrel", "Lamb", "Lorne", "Marsh", "Mercer", "Nash", "Orchard", "Pike", "Quill", "Rook", "Sable", "Sexton", "Tarn", "Thorne", "Umber", "Vance", "Voss", "Ward", "Wick", "Yarrow"};

	private Trooper() {}

	private static long put(long t, int at, int bits, int v) {
		long mask = (1L << bits) - 1;
		return t & ~(mask << at) | (Math.max(0, Math.min(mask, v)) & mask) << at;
	}

	private static int get(long t, int at, int bits) {
		return (int) (t >>> at & (1L << bits) - 1);
	}

	public static long recruit(int id, int training, Random r) {
		int k = r.nextInt(20);
		long t = put(0, 0, 24, id & 0xFFFFFF);
		t = skill(t, 8 + training * 6 + r.nextInt(18));
		t = loyalty(t, 12 + r.nextInt(16));
		t = role(t, k == 0 ? 3 : k == 1 ? 4 : k < 4 ? 5 : training > 1 || r.nextInt(3) < training ? 1 : 0);
		t = gear(t, training);
		return put(t, 54, 10, r.nextInt(1024));
	}

	public static int id(long t) {
		return get(t, 0, 24);
	}

	public static int xp(long t) {
		return get(t, 24, 8);
	}

	public static int skill(long t) {
		return get(t, 32, 6);
	}

	public static int loyalty(long t) {
		return get(t, 38, 5);
	}

	public static int rank(long t) {
		return get(t, 43, 3);
	}

	public static int role(long t) {
		return Math.min(ROLES.length - 1, get(t, 46, 3));
	}

	/** 0 is fit; more than that is how long he is out of it. */
	public static int wound(long t) {
		return get(t, 49, 2);
	}

	public static int gear(long t) {
		return get(t, 51, 3);
	}

	public static long skill(long t, int v) {
		return put(t, 32, 6, v);
	}

	public static long loyalty(long t, int v) {
		return put(t, 38, 5, v);
	}

	public static long rank(long t, int v) {
		return put(t, 43, 3, v);
	}

	public static long role(long t, int v) {
		return put(t, 46, 3, v);
	}

	public static long wound(long t, int v) {
		return put(t, 49, 2, v);
	}

	public static long gear(long t, int v) {
		return put(t, 51, 3, v);
	}

	/** What he has been through makes him better at it, and in the end somebody notices. */
	public static long learn(long t, int more) {
		int was = xp(t), now = Math.min(255, was + more);
		t = put(t, 24, 8, now);
		if (now / 24 > was / 24) t = skill(t, skill(t) + 2);
		int due = now >= 200 ? 3 : now >= 110 ? 2 : now >= 30 ? 1 : 0;
		if (due > rank(t)) t = rank(t, due);
		if (role(t) == 0 && now >= 40) t = role(t, 1);
		if (role(t) == 1 && now >= 170) t = role(t, 2);
		return t;
	}

	/** How much he counts for in a fight that nobody sees. */
	public static double worth(long t) {
		return 0.6 + skill(t) / 80.0 + gear(t) * 0.07;
	}

	public static String name(long t) {
		int k = get(t, 54, 10) * 31 + id(t);
		return FIRST[Math.floorMod(k, FIRST.length)] + " " + LAST[Math.floorMod(k / 7 + id(t) * 13, LAST.length)];
	}

	public static String name(Random r) {
		return FIRST[r.nextInt(FIRST.length)] + " " + LAST[r.nextInt(LAST.length)];
	}
}
