package com.doctornowhere.rail;

import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.VehicleEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** What is written down about one line: how much of it stands, where it is cut, and what runs on it. */
public final class Rail {
	/** A gap. Where it is, as a part of the whole length, and how many rails are missing. */
	public static final class Break {
		public double at;
		public int rails;
		/** The bridge has gone with them. */
		public boolean bridge;
		/** Whether the people who run the line know about it. */
		public boolean known;
		public long since;
		public String by = "";
		/** Bent round a tree, so that nobody can lay them again. New ones have to come from the works. */
		public boolean ruined;

		public Break() { }

		Break(double at, int rails, boolean bridge, String by, long now) {
			this.at = at;
			this.rails = rails;
			this.bridge = bridge;
			this.by = by;
			since = now;
		}
	}

	public enum Load {
		LOCAL(0.60), GOODS(0.50), TROOPS(0.50), ARMORED(0.42);

		public final double speed;

		Load(double speed) {
			this.speed = speed;
		}
	}

	public enum State { WAITING, RUNNING, HELD, WRECKED }

	/** One train. */
	public static final class Train {
		public Load load = Load.LOCAL;
		public State state = State.WAITING;
		public int faction;
		/** Where the front end of the engine is, in blocks from the first station; which way it faces, and which way it is going. */
		public double s;
		public int face = 1, way = 1;
		public double v;
		/** Seconds until it leaves, or since it stopped. */
		public double wait = 60;
		public List<Integer> armies = new ArrayList<>();
		/** Bread and rounds, for the town it is going to. */
		public double cargo;
		public float boiler = 100;
		/** The player who has taken it. */
		public String taken;
		/** What it consists of, front to back. */
		public List<VehicleEntity.Kind> cars = new ArrayList<>();
		/** How many of the first cars have been blown off it. */
		public int gone;

		transient List<VehicleEntity> seen;
		transient List<SoldierEntity> crew;
		transient boolean noticed, whistled;
		transient int still, quiet, lastGun;
		transient double want = 1;
	}

	public int id;
	/** Nobody will ever finish it: there is a house in the way. */
	public boolean closed;
	public Set<Integer> built = new TreeSet<>();
	public List<Break> breaks = new ArrayList<>();
	public Train train;
	/** How long the line is thought to be. */
	public double length;
	/** When there will be another engine. */
	public long next;
	/** The repair crew: seconds of work left at the first gap, or -1 when nobody has been sent. */
	public double crew = -1;

	transient Line.Link link;
	transient Line line;
	transient Works works;
	transient RepairCrew gang;

	/** From blocks to rails. */
	int cell(double at) {
		return line == null ? -1 : Math.max(0, Math.min(line.n - 1, (int) Math.round(at * (line.n - 1))));
	}

	boolean broken(int cell) {
		for (Break b : breaks) {
			int c = cell(b.at);
			if (cell >= c && cell < c + b.rails) return true;
		}
		return false;
	}

	/** Who is at the gap just now, or null. */
	String describeGang() {
		return gang == null ? null : gang.people.size() + " people";
	}

	boolean cut() {
		return closed || !breaks.isEmpty();
	}
}
