package com.doctornowhere.campaign;

/** The seven ways a squad can stand. Places are (to the right, forward) of whoever leads it, in blocks. */
public enum Formation {
	/** Shoulder to shoulder, two deep, and nobody gives ground. */
	LINE("defensive line", 0.85, 1.35, 0.75, 1.25),
	/** One point, and everybody behind it. */
	WEDGE("wedge", 1.25, 0.9, 1.05, 1.1),
	/** Some of them hold the front while the rest go round. */
	FLANK("flanking formation", 1.2, 0.85, 1.0, 0.95),
	/** Every side at once. It takes more people than the enemy has. */
	ENCIRCLE("encirclement", 1.35, 0.7, 0.95, 0.85),
	/** Far apart and hard to hit. */
	SKIRMISH("skirmish line", 0.95, 1.1, 1.15, 0.6),
	/** Out of the way, getting their breath back. */
	RESERVE("reserve", 0.15, 1.0, 1.0, 0.7),
	/** Two by two along a road. The worst way to be shot at. */
	COLUMN("marching column", 0.45, 0.6, 1.35, 1.6);

	public final String title;
	/** Against the numbers of another side: how hard it hits, how well it stands, how fast it goes, and how much shells hurt it. */
	public final double attack, defence, speed, shells;

	Formation(String title, double attack, double defence, double speed, double shells) {
		this.title = title;
		this.attack = attack;
		this.defence = defence;
		this.speed = speed;
		this.shells = shells;
	}

	/** Where number i of n stands. */
	public double[] place(int i, int n) {
		switch (this) {
			case LINE -> {
				int front = (n + 1) / 2, k = i < front ? i : i - front, w = i < front ? front : n - front;
				return new double[]{(k - (w - 1) / 2.0) * 1.35, i < front ? 0 : -1.5};
			}
			case WEDGE -> {
				int rank = (i + 1) / 2;
				return new double[]{(i % 2 == 0 ? 1 : -1) * rank * 1.8, -rank * 1.7};
			}
			case FLANK -> {
				int hold = Math.max(1, (int) Math.ceil(n * 0.55));
				if (i < hold) return new double[]{(i - (hold - 1) / 2.0) * 1.9, 0};
				int k = i - hold; // the ones going round, in a hook on the right
				return new double[]{hold * 0.95 + 5 + k * 1.2, 2 + k * 2.1};
			}
			case ENCIRCLE -> {
				double a = n < 2 ? 0 : (i / (double) (n - 1) - 0.5) * Math.PI * 1.15; // two horns, reaching forward
				return new double[]{Math.sin(a) * (4 + n * 0.75), (1 - Math.cos(a)) * (3 + n * 0.75)};
			}
			case SKIRMISH -> {
				return new double[]{(i - (n - 1) / 2.0) * 3.6, i % 2 == 0 ? 0 : -3.4 - i % 3};
			}
			case RESERVE -> {
				int w = Math.max(2, (int) Math.ceil(Math.sqrt(n)));
				return new double[]{(i % w - (w - 1) / 2.0) * 1.7, -(i / w) * 1.7};
			}
			default -> {
				return new double[]{i % 2 == 0 ? 0.9 : -0.9, -(i / 2) * 2.0};
			}
		}
	}

	/** How much room a squad needs beside the next one. */
	public double width(int n) {
		return switch (this) {
			case LINE -> (n + 1) / 2 * 1.35 + 2.5;
			case WEDGE -> n * 1.8 + 1.5;
			case FLANK -> n * 1.9 + 6;
			case ENCIRCLE -> 12 + n * 1.5;
			case SKIRMISH -> n * 3.6 + 2;
			case RESERVE -> Math.ceil(Math.sqrt(n)) * 1.7 + 3;
			case COLUMN -> 5;
		};
	}

	public static Formation of(String s) {
		for (Formation f : values()) if (f.name().equalsIgnoreCase(s)) return f;
		return null;
	}
}
