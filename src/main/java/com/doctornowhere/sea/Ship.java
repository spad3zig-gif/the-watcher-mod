package com.doctornowhere.sea;

import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.VehicleEntity;

import java.util.ArrayList;
import java.util.List;

/** One ship: a line of numbers in a book for as long as nobody is near enough to see it. */
public final class Ship {
	/** What it carries. */
	public enum Load { PEOPLE, GOODS, TROOPS }

	/** LYING at a pier, SAILING, LANDING men on a beach, SINKING. */
	public enum State { LYING, SAILING, LANDING, SINKING }

	public int id, faction;
	/** The harbors: the one it left or lies in, and where it is going. */
	public int from, to = -1;
	public boolean beach;
	/** It has turned round and goes back to where it came from. */
	public boolean back;
	public Load load = Load.PEOPLE;
	public State state = State.LYING;
	/** How far along the way, in blocks, how fast, and how long until something happens, in seconds. */
	public double s, v, wait = 40;
	public float hull = 100;
	public double cargo;
	public List<Integer> armies = new ArrayList<>();

	transient VehicleEntity seen;
	transient List<SoldierEntity> crew;
	transient boolean horn;

	/** Boats that lie off a harbor and let nobody in or out. */
	public static final class Blockade {
		public int site, by, boats = 2, days;
		public long since;
		transient VehicleEntity[] seen;
		transient double[] angle;
	}
}
