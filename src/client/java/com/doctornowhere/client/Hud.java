package com.doctornowhere.client;

import com.doctornowhere.DoctorNowhereMod;
import com.doctornowhere.client.screen.SceneScreen;
import com.doctornowhere.client.world.ClientWar;
import com.doctornowhere.config.DnConfig;
import com.google.gson.JsonObject;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;

import java.util.Locale;

/** What you know about yourself without being told: what is broken, what is leaking, and which way you were going. */
public final class Hud {
	private static final Identifier ICONS = DoctorNowhereMod.id("textures/gui/body.png");

	private Hud() {}

	static void render(DrawContext g, int ticks) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player == null || mc.options.hudHidden) return;
		int w = g.getScaledWindowWidth(), h = g.getScaledWindowHeight();
		TextRenderer font = mc.textRenderer;
		mind(g, w, h, ticks);
		com.doctornowhere.client.world.Tape.draw(g, font, w, h);
		if (ClientWar.camera && !com.doctornowhere.client.world.Tape.on()) camcorder(g, font, w, h, ticks, mc.world == null ? 0 : mc.world.getTimeOfDay());
		if (ClientWar.wordLength > 0) {
			float a = Math.min(1, Math.min(ClientWar.wordAge / 10F, (ClientWar.wordLength - ClientWar.wordAge) / 14F));
			if (a > 0.04F) SceneScreen.title(g, font, ClientWar.big, ClientWar.small, w / 2, h / 4, (int) (255 * a), ClientWar.wordColor);
		}
		if (ClientWar.pointName != null && mc.world != null && mc.world.getRegistryKey() == net.minecraft.world.World.OVERWORLD) point(g, font, mc, w);
		if (!mc.player.isSpectator()) body(g, w, h, ticks);
		marks(g, mc, w, h);
		int y = mission(g, font, mc);
		squad(g, font, y);
	}

	/** The piece of paper: what to do, how far, how much of it is done. @return where the next thing can go */
	private static int mission(DrawContext g, TextRenderer font, MinecraftClient mc) {
		JsonObject m = ClientWar.mission;
		if (m == null || System.currentTimeMillis() - ClientWar.missionAt > 6000) return 24;
		int x = 8, y = 24, wide = 158;
		var lines = font.wrapLines(net.minecraft.text.Text.literal(m.get("g").getAsString()), wide - 12);
		int need = m.has("n") ? m.get("n").getAsInt() : 0, tall = 18 + lines.size() * 10 + (m.has("x") || m.has("s") ? 11 : 0) + (need > 0 ? 8 : 0);
		g.fill(x, y, x + wide, y + tall, 0x8C100E0C);
		int alarm = m.get("a").getAsInt();
		g.fill(x, y, x + 2, y + tall, alarm == 3 ? 0xFFD03020 : alarm == 2 ? 0xFFE09030 : alarm == 1 ? 0xFFD8C860 : 0xFFC8B070);
		g.drawText(font, m.get("t").getAsString(), x + 8, y + 5, 0xFFE8D8A8, false);
		if (alarm > 0 && alarm < 3) {
			String s = alarm == 1 ? "?" : "?!";
			g.drawText(font, s, x + wide - 6 - font.getWidth(s), y + 5, 0xFFE0A040, false);
		}
		int at = y + 17;
		for (var l : lines) {
			g.drawText(font, l, x + 8, at, 0xFFD8CFC0, false);
			at += 10;
		}
		String small = "";
		if (m.has("x") && mc.player != null) {
			double dx = m.get("x").getAsDouble() - mc.player.getX(), dz = m.get("z").getAsDouble() - mc.player.getZ(), up = m.get("y").getAsDouble() - mc.player.getY();
			float turn = MathHelper.wrapDegrees((float) Math.toDegrees(Math.atan2(-dx, dz)) - mc.player.getYaw());
			small = (int) Math.hypot(dx, dz) + " blocks" + (Math.abs(up) > 6 ? up > 0 ? ", higher" : ", lower" : "");
			needle(g, x + 13, at + 4, turn);
			g.drawText(font, small, x + 24, at + 1, 0xFFA89E90, false);
		}
		if (m.has("s")) {
			int s = m.get("s").getAsInt();
			String c = s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60;
			g.drawText(font, c, x + wide - 6 - font.getWidth(c), at + 1, s < 20 ? 0xFFE05040 : 0xFFD8C890, false);
		}
		if (m.has("x") || m.has("s")) at += 11;
		if (need > 0) {
			int full = wide - 16, part = Math.min(full, full * m.get("d").getAsInt() / need);
			g.fill(x + 8, at + 1, x + 8 + full, at + 4, 0x60FFFFFF);
			g.fill(x + 8, at + 1, x + 8 + part, at + 4, 0xFFC8B070);
		}
		return y + tall + 5;
	}

	/** A few dots in a row, pointing the way. */
	private static void needle(DrawContext g, int x, int y, float turn) {
		double a = Math.toRadians(turn - 90), c = Math.cos(a), s = Math.sin(a);
		for (int i = -4; i <= 4; i++) {
			int px = (int) Math.round(x + c * i), py = (int) Math.round(y + s * i);
			g.fill(px, py, px + 1, py + 1, i > 1 ? 0xFFF0C060 : 0xFF908070);
		}
		for (int k = -1; k <= 1; k += 2) for (int i = 1; i < 3; i++) {
			int px = (int) Math.round(x + c * (4 - i) - s * i * k), py = (int) Math.round(y + s * (4 - i) + c * i * k);
			g.fill(px, py, px + 1, py + 1, 0xFFF0C060);
		}
	}

	private static void squad(DrawContext g, TextRenderer font, int y) {
		var all = ClientWar.squad;
		if (all == null) return;
		for (var e : all) {
			JsonObject o = e.getAsJsonObject();
			String state = o.get("s").getAsString(), name = o.get("n").getAsString(), job = o.get("j").getAsString();
			int d = o.get("d").getAsInt(), h = o.get("h").getAsInt();
			boolean down = state.equals("down");
			g.drawText(font, name, 10, y, down ? 0xFFE05040 : 0xFFE8DCC4, true);
			String s = (job.isEmpty() ? "" : job + "  ") + (d < 0 ? "somewhere else" : d + "") + (state.isEmpty() ? "" : "  " + state);
			g.drawText(font, s, 14 + font.getWidth(name), y, down ? 0xFFE05040 : 0xA0B8AE9E, true);
			g.fill(10, y + 9, 70, y + 11, 0x70000000);
			g.fill(10, y + 9, 10 + 60 * h / 100, y + 11, h < 30 ? 0xFFD03020 : h < 60 ? 0xFFD8A040 : 0xFF88A860);
			y += 15;
		}
	}

	/** What a scout has had in his glass, for a quarter of a minute. */
	private static void marks(DrawContext g, MinecraftClient mc, int w, int h) {
		if (ClientWar.MARKED.isEmpty() || mc.world == null) return;
		var cam = mc.gameRenderer.getCamera();
		var eye = cam.getCameraPos();
		double f = h / 2.0 / Math.tan(Math.toRadians(mc.options.getFov().getValue()) / 2);
		for (var it = ClientWar.MARKED.entrySet().iterator(); it.hasNext(); ) {
			var e = it.next();
			double[] q = e.getValue();
			var who = mc.world.getEntityById(e.getKey());
			if (q[3] < mc.player.age || who != null && !who.isAlive()) {
				it.remove();
				continue;
			}
			if (who != null) {
				q[0] = who.getX();
				q[1] = who.getY() + who.getHeight() + 0.5;
				q[2] = who.getZ();
			}
			var v = new org.joml.Vector3f((float) (q[0] - eye.x), (float) (q[1] - eye.y), (float) (q[2] - eye.z)).rotate(new org.joml.Quaternionf(cam.getRotation()).conjugate());
			if (v.z > -0.5F) continue; // behind you
			int x = (int) (w / 2.0 + v.x / -v.z * f), y = (int) (h / 2.0 - v.y / -v.z * f);
			if (x < 4 || y < 4 || x > w - 4 || y > h - 4) continue;
			for (int i = 0; i < 4; i++) g.fill(x - 3 + i, y - 6 + i, x + 4 - i, y - 5 + i, 0xF0E06030);
		}
	}

	private static void body(DrawContext g, int w, int h, int ticks) {
		if (ScreenEffects.held()) return;
		boolean any = false;
		int x = w / 2 + 98, y = h - 20;
		boolean[] has = {ClientWar.bleeding, ClientWar.wound, ClientWar.leg, ClientWar.arm, ClientWar.ribs, ClientWar.bullets > 0, ClientWar.concussion, ClientWar.sanity < 40, ClientWar.marks > 0};
		for (int i = 0; i < has.length; i++) {
			if (!has[i] || x > w - 18) continue;
			int bob = i == 0 || i == 5 ? (int) (1.5 * Math.sin(ticks * 0.3)) : 0;
			g.drawTexture(RenderPipelines.GUI_TEXTURED, ICONS, x, y + bob, i * 16F, 0F, 16, 16, 144, 16, 0xFFFFFFFF);
			x += 17;
			any = true;
		}
		if (any) { // and what to press to find out more
			TextRenderer font = MinecraftClient.getInstance().textRenderer;
			String key = "[" + DoctorNowhereClient.bodyKey.getBoundKeyLocalizedText().getString() + "] injuries";
			if (font.getWidth(key) < w / 2 - 100) g.drawText(font, key, w / 2 + 99, y - 11, 0xB0E8DCC4, true);
		}
	}

	/** Which way, and how far. A thin line at the top that leans towards it. */
	private static void point(DrawContext g, TextRenderer font, MinecraftClient mc, int w) {
		double dx = ClientWar.pointX - mc.player.getX(), dz = ClientWar.pointZ - mc.player.getZ();
		if (dx * dx + dz * dz < 9) { // there
			ClientWar.pointName = null;
			return;
		}
		float turn = MathHelper.wrapDegrees((float) Math.toDegrees(Math.atan2(-dx, dz)) - mc.player.getYaw());
		int cx = w / 2, y = 6, x = cx + (int) (MathHelper.clamp(turn / 90F, -1, 1) * 60);
		g.fill(cx - 60, y + 3, cx + 61, y + 4, 0x50E8DCC4);
		for (int i = 0; i < 4; i++) g.fill(x - i, y - 1 + i, x + i + 1, y + i, 0xE0F0C890);
		String s = ClientWar.pointName + ", " + (int) Math.hypot(dx, dz);
		g.drawText(font, s, cx - font.getWidth(s) / 2, y + 7, 0xB0E8DCC4, true);
	}

	/** Losing your grip: it closes in from the edges, and now and then somebody is standing there. */
	private static void mind(DrawContext g, int w, int h, int ticks) {
		if (ClientWar.sanity < 60 && !DnConfig.get().accessibility.disableVisualDistortion) {
			float k = (60 - ClientWar.sanity) / 60F, breath = 0.75F + 0.25F * MathHelper.sin(ticks * 0.05F);
			ScreenEffects.edges(g, w, h, 0x000000, (int) (170 * k * breath));
		}
		if (ClientWar.bleeding) ScreenEffects.edges(g, w, h, DnConfig.get().accessibility.lessGore ? 0x281010 : 0x5A0000, (int) (52 + 34 * Math.max(0, MathHelper.sin(ticks * 0.22F))));
		if (ClientWar.concussion && !DnConfig.get().accessibility.disableVisualDistortion) g.fill(0, 0, w, h, (int) (34 + 26 * MathHelper.sin(ticks * 0.08F)) << 24 | 0x181410);
	}

	private static void camcorder(DrawContext g, TextRenderer font, int w, int h, int ticks, long time) {
		boolean low = DnConfig.get().performance.lowEnd;
		for (int y = ticks % 3; y < h; y += low ? 6 : 3) g.fill(0, y, w, y + 1, 0x1A000000);
		g.fill(0, 0, w, h, 0x0C80A078);
		ScreenEffects.edges(g, w, h, 0x000000, 90);
		int c = 0xC0E8E8E0, m = 16;
		for (int i = 0; i < 4; i++) {
			int x = i % 2 == 0 ? m : w - m, y = i < 2 ? m : h - m - 26, dx = i % 2 == 0 ? 1 : -1, dy = i < 2 ? 1 : -1;
			g.fill(Math.min(x, x + 14 * dx), y, Math.max(x, x + 14 * dx), y + 1, c);
			g.fill(x, Math.min(y, y + 14 * dy), x + 1, Math.max(y, y + 14 * dy), c);
		}
		if (ticks % 30 < 18) g.fill(m + 6, m + 7, m + 12, m + 13, 0xFFD02018);
		g.drawText(font, "REC", m + 16, m + 6, c, false);
		long day = time / 24000 + 1, minutes = (time % 24000 + 6000) % 24000 * 60 / 1000;
		String clock = String.format(Locale.ROOT, "DAY %d  %02d:%02d:%02d", day, minutes / 60, minutes % 60, ticks / 20 % 60);
		g.drawText(font, clock, m + 6, m + 18, c, false);
		int left = MathHelper.clamp(ClientWar.battery * 100 / 180, 0, 100);
		String b = left + "%";
		g.drawText(font, b, w - m - 32 - font.getWidth(b), m + 6, left < 15 ? 0xFFD04030 : c, false);
		g.fill(w - m - 28, m + 5, w - m - 8, m + 14, c);
		g.fill(w - m - 27, m + 6, w - m - 9, m + 13, 0xFF101010);
		g.fill(w - m - 26, m + 7, w - m - 26 + 16 * left / 100, m + 12, left < 15 ? 0xFFD04030 : c);
	}
}
