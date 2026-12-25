package com.watcherrelations;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.Set;

/** Everything this mod remembers, in one file beside the world. */
public final class Data {
	public int version = 2;
	/** Player, faction: what The Watcher's own rules cannot say. */
	public Map<String, Map<String, Relations.Rule>> rules = new HashMap<>();
	/** Player, faction, door: yes or no. What is not in here is left to the faction. */
	public Map<String, Map<String, Map<String, Boolean>>> doors = new HashMap<>();
	public List<Timed> timed = new ArrayList<>();
	public Map<String, Setup> setups = new TreeMap<>();
	public Map<String, String> names = new HashMap<>(), leaders = new HashMap<>();
	/** Those who do not want to be told why somebody thinks better or worse of them. */
	public Set<String> quiet = new TreeSet<>();
	/** Whether players are told when an admin changes something about them. */
	public boolean tell;
	/** Two factions, and what an admin wants to stay between them. */
	public Map<String, String> held = new HashMap<>();
	public List<Entry> history = new ArrayList<>();
	/** The last things everybody has done, newest first. */
	public Map<String, List<Deed>> deeds = new HashMap<>();

	/** One player and one faction, as it was. */
	public static final class Pair {
		public String who, faction;
		public Integer standing;
		public long wanted;
		public boolean member;
		public Relations.Rule rule;
		public Map<String, Boolean> doors;
	}

	/** Who somebody belonged to. */
	public static final class Belonged {
		public String who, faction;
		public long joined, deserterUntil;
	}

	/** Two factions, as they were. */
	public static final class Pact {
		public String a, b, held;
		public boolean ally;
		public long truce, trade;
		public int ab, ba;
	}

	public static final class Town {
		public int id;
		public String was, now;
	}

	/** Something that ends by itself. */
	public static final class Timed {
		public List<Pair> before = new ArrayList<>();
		public long until;
		public String text;
	}

	/** One player and all of the factions, to be used again on somebody else. */
	public static final class Setup {
		public Map<String, Integer> standing = new HashMap<>();
		public Map<String, Relations.Rule> rules = new HashMap<>();
		public Map<String, Map<String, Boolean>> doors = new HashMap<>();
		public String from = "";
	}

	public static final class Deed {
		public long at;
		public String faction, why;
		public int by;
	}

	public static final class Entry {
		public long at;
		public int number;
		public String by, text;
		public List<Pair> pairs = new ArrayList<>();
		public List<Belonged> people = new ArrayList<>();
		public List<Pact> pacts = new ArrayList<>();
		public List<Town> towns = new ArrayList<>();
		public Map<String, String> leaders = new HashMap<>();
		/** Has been taken back, cannot be, or took back something itself. */
		public boolean undone, never, back;
	}
}
