package com.doctornowhere.world;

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
import java.util.UUID;

/** Per-world progression, stored next to level.dat as doctor_nowhere.json. */
public final class HorrorSave {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public Map<String, PlayerData> players = new HashMap<>();
	/** Newest first, shared between players so one person's encounter can haunt another. */
	public List<Sighting> sightings = new ArrayList<>();

	public static final class PlayerData {
		public String name = "";
		public double corruption;
		public double nextEventSeconds = -1;
		public long secondsPlayed;
		public boolean safe;
		public String lastCreature;
		public int encounters;
		/** Seconds in the current dream. */
		public int dreamSeconds;
		public int dreamLoops;
		public int dreams;
		public String chain;
		public int chainStep;
		public double chainSeconds;
		public List<String> history = new ArrayList<>();
		public List<Room> rooms = new ArrayList<>();
		/** Places this player seems to live. */
		public List<Home> homes = new ArrayList<>();
		public double nextHomeSeconds = -1;
		public double nextOutsideSeconds = -1;
		/** Where to put somebody back after a rift. */
		public String returnDimension;
		public double returnX, returnY, returnZ;
		public List<Long> regions = new ArrayList<>();
		public Map<String, Double> cooldowns = new HashMap<>();

		public int stage() {
			return stageFor(corruption);
		}

		public void addCorruption(double amount) {
			corruption = Math.max(0, Math.min(100, corruption + amount));
		}
	}

	public record Room(String dimension, int x, int y, int z) {}

	public static final class Home {
		public String dimension;
		public int x, y, z;
		public long seconds;

		public Home(String dimension, int x, int y, int z) {
			this.dimension = dimension;
			this.x = x;
			this.y = y;
			this.z = z;
		}
	}

	public record Sighting(String playerId, String playerName, String creature) {}

	public static int stageFor(double corruption) {
		return corruption < 10 ? 0 : corruption < 30 ? 1 : corruption < 55 ? 2 : corruption < 80 ? 3 : 4;
	}

	public PlayerData player(UUID id) {
		return players.computeIfAbsent(id.toString(), k -> new PlayerData());
	}

	public static HorrorSave load(Path file) {
		if (Files.exists(file)) {
			try {
				HorrorSave s = GSON.fromJson(Files.readString(file), HorrorSave.class);
				if (s != null && s.players != null && s.sightings != null) return s;
			} catch (IOException | JsonParseException e) {
				DoctorNowhereMod.LOGGER.error("Could not read {}; progression starts fresh and the old file is kept as .broken", file, e);
				try {
					Files.move(file, file.resolveSibling(file.getFileName() + ".broken"), StandardCopyOption.REPLACE_EXISTING);
				} catch (IOException ignored) { }
			}
		}
		return new HorrorSave();
	}

	public void write(Path file) {
		try {
			Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
			Files.writeString(tmp, GSON.toJson(this));
			Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			DoctorNowhereMod.LOGGER.error("Could not save horror progression to {}", file, e);
		}
	}
}
