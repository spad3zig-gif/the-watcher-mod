package com.doctornowhere.entity;

import com.doctornowhere.DoctorNowhereMod;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.network.Net;
import com.doctornowhere.util.Mc;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.Vec3d;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;

/** Recorded lines. voices.json, written by tools/gen_voices.py, holds each line's words and length. */
public final class Voices {
	private record Line(String text, int ticks) {}

	private static final Map<String, Line> LINES = load();

	private Voices() {}

	private static Map<String, Line> load() {
		try (InputStream in = Voices.class.getResourceAsStream("/assets/doctor_nowhere/voices.json")) {
			if (in == null) throw new IOException("voices.json is missing from the jar");
			return new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), new TypeToken<Map<String, Line>>() {}.getType());
		} catch (IOException e) {
			DoctorNowhereMod.LOGGER.error("No voices", e);
			return Map.of();
		}
	}

	public static boolean exists(String key) {
		return LINES.containsKey(key);
	}

	public static int ticks(String key) {
		Line l = LINES.get(key);
		return l == null ? 0 : l.ticks;
	}

	public static String words(String key) {
		Line l = LINES.get(key);
		return l == null ? "" : l.text;
	}

	/** Every line of a kind, such as "radio.news" or, with an ending for the speaker's voice, "people_glass_eye.hi". */
	private static final Map<String, java.util.List<String>> KINDS = new java.util.HashMap<>();
	private static final Map<String, java.util.Deque<String>> WAITING = new java.util.HashMap<>();

	public static java.util.List<String> all(String kind, String ending) {
		return KINDS.computeIfAbsent(kind + "|" + ending, k -> {
			java.util.List<String> l = new java.util.ArrayList<>();
			for (int i = 1; LINES.containsKey(kind + i + ending); i++) l.add(kind + i + ending);
			return l;
		});
	}

	/** The next one of a kind. None comes round again until all the others have been heard. */
	public static String next(String kind, String ending, net.minecraft.util.math.random.Random r) {
		java.util.List<String> l = all(kind, ending);
		if (l.isEmpty()) return null;
		java.util.Deque<String> q = WAITING.computeIfAbsent(kind + "|" + ending, k -> new java.util.ArrayDeque<>());
		if (q.isEmpty()) {
			java.util.List<String> m = new java.util.ArrayList<>(l);
			java.util.Collections.shuffle(m, new java.util.Random(r.nextLong()));
			q.addAll(m);
		}
		return q.poll();
	}

	/** One player hears a line from a point in the world. */
	public static void play(ServerPlayerEntity p, String key, Vec3d at, float volume) {
		play(p, key, at, volume, true);
	}

	/** @param written whether it is worth putting in words on the screen as well */
	public static void play(ServerPlayerEntity p, String key, Vec3d at, float volume, boolean written) {
		Line l = LINES.get(key);
		if (l == null) return;
		DnConfig.Voice cfg = DnConfig.get().voice;
		if (cfg.enableVoices) Net.sound(p, "voice." + key, at, volume, 1F);
		if (written && (cfg.subtitles || !cfg.enableVoices) && !key.startsWith("spell.")) p.sendMessage(subtitle(key, l.text));
	}

	private static MutableText subtitle(String key, String text) {
		if (key.startsWith("forsaken.")) return Text.literal("\"" + text + "\"").formatted(Formatting.DARK_RED, Formatting.ITALIC);
		if (key.startsWith("collector.")) return Text.literal("[" + text + "]").formatted(Formatting.RED);
		if (key.startsWith("radio.") || key.startsWith("phone.") || key.startsWith("tape.")) return Text.literal("[" + text + "]").formatted(Formatting.GOLD);
		if (key.startsWith("people_")) return Text.literal("\"" + text + "\"").formatted(Formatting.WHITE, Formatting.ITALIC);
		if (key.startsWith("broadcast.")) return Text.literal(text.toUpperCase(Locale.ROOT)).formatted(Formatting.YELLOW);
		return Text.literal("\"" + text + "\"").formatted(Formatting.GRAY, Formatting.ITALIC);
	}

	/** A creature says one of its own lines to everybody who can see it. */
	public static void speak(WatcherEntity w, ServerPlayerEntity target, String line) {
		String key = w.creature.id + "." + line;
		if (!exists(key) || !DnConfig.get().creature(w.creature).chatCommunication) return;
		w.beginSpeaking(ticks(key));
		if (w.onlyVisibleTo() != null) {
			play(target, key, w.getEyePos(), 1F);
			return;
		}
		for (ServerPlayerEntity p : Mc.world(target).getPlayers()) if (p.squaredDistanceTo(w) < 48 * 48 && !p.getUuid().equals(w.hiddenFrom())) play(p, key, w.getEyePos(), 1F);
	}

	/** Picks an answer from a few plain words. No text leaves the server and none of it is kept. */
	public static String replyTo(String message) {
		String m = " " + message.toLowerCase(Locale.ROOT).replaceAll("[^a-z ]", " ") + " ";
		if (has(m, "leave", "go away", "stop", "get out", "get away", "no")) return "leave";
		if (has(m, "who", "name", "what are you")) return "who";
		if (has(m, "why", "what do you want")) return "why";
		if (has(m, "where")) return "where";
		if (has(m, "hello", "hi", "hey", "yo", "sup")) return "hello";
		return "other";
	}

	private static boolean has(String padded, String... words) {
		for (String w : words) if (padded.contains(" " + w + " ")) return true;
		return false;
	}
}
