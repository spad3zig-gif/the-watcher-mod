package com.doctornowhere.client;

import com.doctornowhere.DoctorNowhereMod;
import com.doctornowhere.client.screen.SceneScreen;
import com.doctornowhere.client.world.ClientWar;
import com.doctornowhere.config.DnConfig;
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
		if (ClientWar.camera) camcorder(g, font, w, h, ticks, mc.world == null ? 0 : mc.world.getTimeOfDay());
		if (ClientWar.wordLength > 0) {
			float a = Math.min(1, Math.min(ClientWar.wordAge / 10F, (ClientWar.wordLength - ClientWar.wordAge) / 14F));
			if (a > 0.04F) SceneScreen.title(g, font, ClientWar.big, ClientWar.small, w / 2, h / 4, (int) (255 * a), ClientWar.wordColor);
		}
		if (ClientWar.pointName != null && mc.world != null && mc.world.getRegistryKey() == net.minecraft.world.World.OVERWORLD) point(g, font, mc, w);
		if (!mc.player.isSpectator()) body(g, w, h, ticks);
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
		if (any && x < w - 18) { // and what to press to find out more
			TextRenderer font = MinecraftClient.getInstance().textRenderer;
			String key = DoctorNowhereClient.bodyKey.getBoundKeyLocalizedText().getString();
			if (key.length() < 4) {
				g.fill(x + 1, y + 2, x + 7 + font.getWidth(key), y + 14, 0x90100C0A);
				g.drawText(font, key, x + 4, y + 4, 0xD0E8DCC4, false);
			}
		}
	}

	/** Which way, and how far. A thin line at the top that leans towards it. */
	private static void point(DrawContext g, TextRenderer font, MinecraftClient mc, int w) {
		double dx = ClientWar.pointX - mc.player.getX(), dz = ClientWar.pointZ - mc.player.getZ();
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
