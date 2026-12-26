package com.doctornowhere.war;

import com.doctornowhere.DoctorNowhereMod;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/** The state of the war in one world, next to level.dat as doctor_nowhere_war.json. */
public final class WarSave {
	private static final Gson GSON = new GsonBuilder().create();

	public static final class Town {
		public int owner;
		/** Who has been winning here, and how many times running. */
		public int streakBy = -1, streak;
		/** Soldiers left, out of 100, and food and ammunition. */
		public double strength = 100, supply = 100;
		public boolean overrun, sabotaged;
		public long fell = -100;
		/** Things players have done to it: the radio cut until this day, the food, the gate. */
		public long silentUntil = -1;
		public boolean poisoned, gate;
		/** Day of the last battle, and the day something was last knocked down, or {@link #NEVER}. */
		public static final long NEVER = -1000;
		public long fought = -100, wrecked = NEVER;
	}

	public static final class Side {
		public String name;
		public int color;
		public long returns = -1;
		public int rebirths;
		public int destroyedBy = -1;
	}

	public static final class Nest {
		public int id, x, y = Integer.MIN_VALUE, z, stage = 1, drawn;
		public double age;
		/** Day before which nothing grows here again. */
		public long quietUntil = -1;
		public boolean alive = true;
	}

	/** A monster people have a name for. */
	public static final class Old {
		public int id, x, z, kills, scars;
		public String creature = "the_maw", name = "";
		public boolean alive = true;
		/** Licking its wounds until this day. */
		public long rests = -1;
	}

	/** A square of ground that belongs to a player. */
	public static final class Estate {
		public int x, z, half, site, paid;
		public String owner = "", name = "";
		public List<String> friends = new ArrayList<>();
	}

	public static final class Task {
		public String kind, text;
		public int site, target = -1, need = 1, done;
		public int x, z;
		public long day;
	}

	public static final class Person {
		/** Faction id, or null. */
		public String faction;
		public long joined, deserterUntil;
		public Map<String, Integer> standing = new HashMap<>();
		public Map<String, Long> wanted = new HashMap<>();
		public Set<Integer> seen = new TreeSet<>(), heard = new TreeSet<>();
		/** Bunkers somebody has told him about. */
		public Set<String> deep = new TreeSet<>();
		public Set<String> scenes = new TreeSet<>();
		public Set<Integer> notes = new TreeSet<>();
		public int home = -1, warnings;
		public Task task;
		/** What he has done, and how often; whether he wants to be told what to do next, and whether he knows how it can end. */
		public Map<String, Integer> tally = new HashMap<>();
		public boolean hideGoals, told;
		public int sawEnd;
		public long taskDay = -1;
		public int pointAt = -1;
		/** What somebody has learned by doing it, and what they do in a squad. */
		public Map<String, Double> skills = new HashMap<>();
		public String job = "";
		public int missions;
		// body and mind
		public double sanity = 100;
		public double aloneSeconds;
		public boolean bleeding, deepWound, brokenLeg, brokenArm, ribs, splintLeg, splintArm;
		public int bullets, concussion, painkillers;
		public List<String> marks = new ArrayList<>();
		// the cult
		/** In a camp: whose city it belongs to, or -1; which side runs it, since when, nights still to be spent in the cell, how often he has tried, and how often he was not there when they counted. */
		public int jail = -1, jailSide, solitary, jailTries, jailMissed, jailAir;
		public long jailDay, jailDug = -1;
		/** What they have taken from him. */
		public List<String> jailed = new ArrayList<>();
		public boolean captive;
		public int captiveNights, doorMarks, bars, barsNight, caught;
		public long captiveSince;
		/** When somebody last let him go, the camp or the cult. */
		public long letGo = -1;
		public List<String> kept = new ArrayList<>();
		public boolean opened;
		public String look = "";
		/** Distance from home of the thing with no label. */
		public double markDistance = 4800, markAngle = -1;
		/** Habits the monsters have noticed: hiding, sniping, height, doors, light, running. */
		public double[] habits = new double[6];
		/** Squares of ground this person has walked over, one bit each. */
		public long[] walked = new long[Terrain.WALKS * Terrain.WALKS / 64];
	}

	public Map<Integer, Town> towns = new HashMap<>();
	public List<com.doctornowhere.prison.Compound.Data> jails = new ArrayList<>();
	/** The big old bunkers, by the square of the map they are in. */
	public Map<String, Deep.Data> deep = new java.util.HashMap<>();
	public Map<Integer, com.doctornowhere.rail.Rail> rails = new java.util.TreeMap<>();
	/** Ships, harbors that have been built, and boats that keep others out. */
	public Sea sea = new Sea();

	public static final class Sea {
		public int last;
		public java.util.List<com.doctornowhere.sea.Ship> ships = new java.util.ArrayList<>();
		public java.util.List<com.doctornowhere.sea.Ship.Blockade> blockades = new java.util.ArrayList<>();
		/** How many pieces of each harbor stand. */
		public Map<Integer, Integer> built = new java.util.TreeMap<>();
		/** Harbors that cannot be built, because somebody lives there. */
		public java.util.Set<Integer> shut = new java.util.TreeSet<>();
		/** Pieces of bridges that have been taken out for a ship, until it has gone through. */
		public Map<String, String> open = new java.util.TreeMap<>();
	}
	/** How the war stands, and how it has ended when it has. */
	public static final class Ending {
		/** Jobs done by one side against another, as "3>7", and whose capitals a side has taken. */
		public Map<String, Integer> ready = new java.util.TreeMap<>();
		public Map<Integer, Set<Integer>> beaten = new java.util.TreeMap<>();
		/** Those who would come to a table, and the city they come to. */
		public Set<Integer> table = new TreeSet<>();
		public int place = -1;
		/** The capital that is being marched on, by whom, and whether they are at it. */
		public int push = -1, pushBy = -1;
		public boolean fighting;
		/** won, peace, quiet, rise, or nothing while it goes on. */
		public String over = "", how = "";
		public int by = -1, ends;
		public long overDay = -1, quietUntil = -1;
		public boolean risen;
	}

	public Ending ending = new Ending();
	public Side[] sides = new Side[0];
	public List<Nest> nests = new ArrayList<>();
	public List<Old> old = new ArrayList<>();
	public List<Estate> estates = new ArrayList<>();
	/** Locked doors: the day somebody was let in, blew one open, or it was filled again. */
	public Map<String, Long> armories = new HashMap<>();
	public Map<String, Person> people = new HashMap<>();
	public List<String> news = new ArrayList<>();
	public Map<Integer, Integer> yesterday = new HashMap<>();
	public long day = -1, truceDay = -1, winterDay = -1, moonDay = -1, marketDay = -1;
	public int market = -1;
	/** Places that have already been walked into for the first time. */
	public Set<String> found = new TreeSet<>();
	/** What was there before a mission put something in its place: "x y z" and the block. */
	public Map<String, String> props = new java.util.LinkedHashMap<>();
	public boolean begun, waiting, column;

	public Person person(UUID id) {
		return people.computeIfAbsent(id.toString(), k -> new Person());
	}

	public static WarSave load(Path file) {
		if (Files.exists(file)) try {
			WarSave s = GSON.fromJson(Files.readString(file), WarSave.class);
			if (s != null && s.towns != null && s.people != null) return s;
		} catch (IOException | JsonParseException e) {
			DoctorNowhereMod.LOGGER.error("Could not read {}; the war starts over and the old file is kept as .broken", file, e);
			try {
				Files.move(file, file.resolveSibling(file.getFileName() + ".broken"), StandardCopyOption.REPLACE_EXISTING);
			} catch (IOException ignored) { }
		}
		return new WarSave();
	}

	public void write(Path file) {
		try {
			Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
			Files.writeString(tmp, GSON.toJson(this));
			Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			DoctorNowhereMod.LOGGER.error("Could not save the war to {}", file, e);
		}
	}
}
