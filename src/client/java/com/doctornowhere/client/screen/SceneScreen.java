package com.doctornowhere.client.screen;

import com.doctornowhere.client.world.ClientWar;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

/** A short film shot in the world you are standing in. Any time you like, a key ends it. */
public class SceneScreen extends Screen {
	private static double[][] keys;
	private static Object[][] words, sounds;
	private static int time, length;
	private static boolean hidden;

	private SceneScreen() {
		super(Text.empty());
	}

	public static void play(JsonObject o) {
		MinecraftClient mc = MinecraftClient.getInstance();
		JsonArray k = o.getAsJsonArray("keys"), w = o.getAsJsonArray("words"), s = o.getAsJsonArray("sounds");
		if (k.isEmpty()) return;
		double[][] path = new double[k.size()][6];
		for (int i = 0; i < k.size(); i++) {
			for (int j = 0; j < 6; j++) path[i][j] = k.get(i).getAsJsonArray().get(j).getAsDouble();
			if (i > 0) path[i][4] = path[i - 1][4] + MathHelper.wrapDegrees(path[i][4] - path[i - 1][4]);
		}
		words = new Object[w.size()][];
		for (int i = 0; i < w.size(); i++) {
			JsonArray a = w.get(i).getAsJsonArray();
			words[i] = new Object[]{a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsString(), a.get(3).getAsString()};
		}
		sounds = new Object[s.size()][];
		for (int i = 0; i < s.size(); i++) sounds[i] = new Object[]{s.get(i).getAsJsonArray().get(0).getAsInt(), s.get(i).getAsJsonArray().get(1).getAsString()};
		if (keys == null) hidden = mc.options.hudHidden;
		time = 0;
		length = o.get("length").getAsInt();
		keys = path;
		mc.options.hudHidden = true;
		mc.setScreen(new SceneScreen());
	}

	public static boolean playing() {
		return keys != null;
	}

	public static void stop() {
		if (keys == null) return;
		keys = null;
		MinecraftClient mc = MinecraftClient.getInstance();
		mc.options.hudHidden = hidden;
		if (mc.currentScreen instanceof SceneScreen) mc.setScreen(null);
	}

	public static void advance() {
		if (keys == null) return;
		for (Object[] s : sounds) if ((int) s[0] == time) ClientWar.sound((String) s[1], 1F, 0.9F);
		if (++time > length || !(MinecraftClient.getInstance().currentScreen instanceof SceneScreen)) stop();
	}

	/** @return x y z yaw pitch, or null when nothing is being shown */
	public static double[] camera(float delta) {
		double[][] k = keys;
		if (k == null) return null;
		double t = time + delta;
		int i = 0;
		while (i < k.length - 1 && k[i + 1][0] <= t) i++;
		if (i == k.length - 1) return new double[]{k[i][1], k[i][2], k[i][3], k[i][4], k[i][5]};
		double[] a = k[Math.max(0, i - 1)], b = k[i], c = k[i + 1], d = k[Math.min(k.length - 1, i + 2)];
		if (c[0] - b[0] <= 1) return new double[]{b[1], b[2], b[3], b[4], b[5]}; // a cut
		if (b[0] - a[0] <= 1) a = b;
		if (d[0] - c[0] <= 1) d = c;
		double f = (t - b[0]) / Math.max(1, c[0] - b[0]);
		if (k.length == 2) f = f * f * (3 - 2 * f);
		double[] out = new double[5];
		for (int j = 0; j < 5; j++) { // through every point, without stopping at any
			double p0 = a[j + 1], p1 = b[j + 1], p2 = c[j + 1], p3 = d[j + 1];
			out[j] = 0.5 * (2 * p1 + (p2 - p0) * f + (2 * p0 - 5 * p1 + 4 * p2 - p3) * f * f + (3 * p1 - p0 - 3 * p2 + p3) * f * f * f);
		}
		out[4] = MathHelper.clamp(out[4], -89, 89);
		return out;
	}

	@Override
	public void renderBackground(DrawContext g, int mouseX, int mouseY, float delta) { }

	@Override
	public void render(DrawContext g, int mouseX, int mouseY, float delta) {
		if (keys == null) return;
		float t = time + delta, open = Math.min(1, Math.min(t / 14F, (length - t) / 10F)), black = Math.max(0, Math.max(1 - t / 16F, 1 - (length - t) / 14F));
		int bar = (int) (height * 0.13F * Math.max(0, open));
		if (black > 0) g.fill(0, 0, width, height, (int) (255 * Math.min(1, black)) << 24);
		g.fill(0, 0, width, bar, 0xFF000000);
		g.fill(0, height - bar, width, height, 0xFF000000);
		for (Object[] w : words) {
			int from = (int) w[0], to = (int) w[1];
			if (t < from || t > to) continue;
			float a = Math.min(1, Math.min((t - from) / 12F, (to - t) / 12F));
			int alpha = (int) (255 * Math.max(0, a));
			if (alpha < 8) continue;
			title(g, textRenderer, (String) w[2], (String) w[3], width / 2, (int) (height * 0.70F), alpha);
		}
		g.drawTextWithShadow(textRenderer, "Space to skip", width - textRenderer.getWidth("Space to skip") - 8, height - 13, 0x70FFFFFF);
	}

	/** Large plain words with smaller ones under them. */
	public static void title(DrawContext g, net.minecraft.client.font.TextRenderer font, String big, String small, int cx, int y, int alpha) {
		title(g, font, big, small, cx, y, alpha, 0xA89E90);
	}

	public static void title(DrawContext g, net.minecraft.client.font.TextRenderer font, String big, String small, int cx, int y, int alpha, int under) {
		var m = g.getMatrices();
		float s = Math.min(2F, (g.getScaledWindowWidth() - 30F) / Math.max(1, font.getWidth(big)));
		m.pushMatrix();
		m.translate(cx, y);
		m.scale(s, s);
		g.drawText(font, big, -font.getWidth(big) / 2, 0, alpha << 24 | 0xE8E2D6, true);
		m.popMatrix();
		if (!small.isEmpty()) g.drawText(font, small, cx - font.getWidth(small) / 2, y + (int) (12 * s), alpha << 24 | under, true);
	}

	@Override
	public boolean keyPressed(KeyInput key) {
		if (time > 8 && (key.isEnterOrSpace() || key.isEscape())) stop();
		return true;
	}

	@Override
	public void close() {
		stop();
	}

	@Override
	public boolean shouldPause() {
		return false;
	}
}
