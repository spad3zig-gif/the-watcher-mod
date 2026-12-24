package com.doctornowhere.campaign;

import com.doctornowhere.DoctorNowhereMod;
import com.google.gson.Gson;
import com.google.gson.JsonParseException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Everything that has to be the same tomorrow. */
public final class CampaignSave {
	public static final int VERSION = 1;
	private static final Gson GSON = new Gson();

	/** What a player has done, and who they belong to when it is a side of their own. */
	public static final class Service {
		public int merit, rank, kills, battles;
		public String served;
	}

	/** A side that players started. It uses one of the free places among the factions. */
	public static final class Own {
		public int slot;
		public String name = "", leader = "";
		public int color, emblem;
		/** uuid to "officer" or "member". */
		public Map<String, String> members = new HashMap<>();
		public List<String> invited = new ArrayList<>();
		public double x, z;
		public int capital = -1;
		/** Whether they have a place of their own, what there is to eat in it, and how many people have come to live there. */
		public boolean base;
		public int y;
		public double food;
		public int folk;
		public long founded;
		/** Tents: x, y, z, which way they open, and whether they are up. */
		public List<int[]> tents = new ArrayList<>();
	}

	/** What whole sides are trying to do. */
	public List<Plans.Plan> plans = new ArrayList<>();

	public record Event(long day, String kind, String text) {}

	public int version = VERSION;
	public int nextArmy = 1, nextOfficer = 1, nextTrooper = 1, nextFight = 1, nextSquad = 1;
	public Map<Integer, City> cities = new HashMap<>();
	public Realm[] realms = new Realm[0];
	public List<Army> armies = new ArrayList<>();
	public Map<Integer, Officer> officers = new HashMap<>();
	public List<Engagement> fights = new ArrayList<>();
	public Map<String, Service> service = new HashMap<>();
	public List<Own> own = new ArrayList<>();
	/** What everybody was called when they were last seen. */
	public Map<String, String> names = new HashMap<>();
	public List<Event> history = new ArrayList<>();
	/** Soldiers with a name that somebody remembers. */
	public List<Veterans.Known> known = new ArrayList<>();
	/** Ticks and seconds this campaign has gone on for, in all. */
	public long steps, clock;

	static CampaignSave load(Path file) {
		if (Files.exists(file)) try {
			CampaignSave s = GSON.fromJson(Files.readString(file), CampaignSave.class);
			if (s != null && s.cities != null && s.armies != null && s.officers != null) return s.migrate();
		} catch (IOException | JsonParseException | IllegalStateException e) {
			DoctorNowhereMod.LOGGER.error("Could not read {}; the campaign starts over and the old file is kept as .broken", file, e);
			try {
				Files.move(file, file.resolveSibling(file.getFileName() + ".broken"), StandardCopyOption.REPLACE_EXISTING);
			} catch (IOException ignored) { }
		}
		return new CampaignSave();
	}

	/** Older files are brought up to date here, one version at a time. Whatever is missing or makes no sense is left out. */
	private CampaignSave migrate() {
		if (version > VERSION) DoctorNowhereMod.LOGGER.warn("This world's campaign was saved by a newer version of the mod ({}); anything new in it is lost", version);
		version = VERSION;
		if (realms == null) realms = new Realm[0];
		if (fights == null) fights = new ArrayList<>();
		if (service == null) service = new HashMap<>();
		if (own == null) own = new ArrayList<>();
		if (names == null) names = new HashMap<>();
		if (history == null) history = new ArrayList<>();
		if (known == null) known = new ArrayList<>();
		known.removeIf(k -> k == null || k.beside == null || k.name == null);
		armies.removeIf(a -> a == null || a.squads == null || a.groups == null);
		fights.removeIf(f -> f == null || f.a == null || f.b == null);
		for (Army a : armies) a.squads.removeIf(s -> s == null || s.men == null);
		officers.values().removeIf(java.util.Objects::isNull);
		return this;
	}

	String toJson() {
		return GSON.toJson(this);
	}

	static void write(Path file, String json) {
		try {
			Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
			Files.writeString(tmp, json);
			Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			DoctorNowhereMod.LOGGER.error("Could not save the campaign to {}", file, e);
		}
	}
}
