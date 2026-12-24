package com.watcherbattles;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.MathHelper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Every trench in this world, so that the next battle for the same town is fought from the same holes. */
final class Ground {
	private static final Gson GSON = new Gson();
	private static List<Trench.Saved> all = new ArrayList<>();
	private static Path file;

	private Ground() {}

	static void load(MinecraftServer s) {
		file = s.getSavePath(WorldSavePath.ROOT).resolve("watcher_trenches.json");
		all = new ArrayList<>();
		if (Files.exists(file)) try {
			List<Trench.Saved> l = GSON.fromJson(Files.readString(file), new TypeToken<List<Trench.Saved>>() {}.getType());
			if (l != null) all = new ArrayList<>(l);
		} catch (IOException | JsonParseException e) {
			BattlesMod.LOGGER.error("Could not read {}; new trenches will be dug", file, e);
		}
	}

	static Trench.Saved of(int site, double from) {
		for (Trench.Saved t : all) if (t.site == site && t.dug && Math.abs(MathHelper.wrapDegrees(Math.toDegrees(t.from - from))) < 22) return t;
		Trench.Saved t = new Trench.Saved();
		t.site = site;
		t.from = from;
		return t;
	}

	static void keep(Trench.Saved t) {
		if (!all.contains(t)) all.add(t);
		if (file == null) return;
		try {
			Files.writeString(file, GSON.toJson(all));
		} catch (IOException e) {
			BattlesMod.LOGGER.error("Could not save {}", file, e);
		}
	}
}
