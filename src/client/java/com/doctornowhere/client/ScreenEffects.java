package com.doctornowhere.client;

import com.doctornowhere.config.DnConfig;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/** Temporary overlays. Each fades in and out and cleans itself up; none of them strobe. */
public final class ScreenEffects {
	private static final class Effect {
		int age;
		final int length;

		Effect(int length) {
			this.length = length;
		}

		float strength() {
			return Math.max(0, Math.min(1, Math.min(age / 10F, (length - age) / 15F)));
		}
	}

	private static final Map<String, Effect> ACTIVE = new HashMap<>();
	private static final net.minecraft.util.Identifier BLOOD = com.doctornowhere.DoctorNowhereMod.id("textures/gui/blood.png");
	private static final Random NOISE = new Random();
	private static long noiseSeed;
	private static int ticks;
	private static float gloom, gloomWant;

	private ScreenEffects() {}

	public static void start(String id, int length) {
		if (id.equals("gloom")) {
			gloomWant = Math.max(0, Math.min(100, length)) / 100F;
			return;
		}
		if (id.startsWith("desk_")) {
			Desktop.start(id);
			return;
		}
		if (id.startsWith("scare_")) {
			if (DnConfig.get().accessibility.disableJumpscares) return;
			ACTIVE.keySet().removeIf(k -> k.startsWith("scare_"));
			ACTIVE.put(id, new Effect(Math.min(40, Math.max(4, length))));
			MinecraftClient.getInstance().getSoundManager().play(net.minecraft.client.sound.PositionedSoundInstance.ui(net.minecraft.sound.SoundEvent.of(com.doctornowhere.DoctorNowhereMod.id("scare")), 1F, DnConfig.get().accessibility.reduceDisturbingAudio ? 0.3F : 0.9F));
			return;
		}
		switch (id) {
			case "clear" -> {
				clear();
				Desktop.clear();
			}
			case "silence" -> MinecraftClient.getInstance().getSoundManager().stopAll();
			case "blood" -> {
				if (!DnConfig.get().accessibility.lessGore) ACTIVE.put(id, new Effect(Math.min(400, Math.max(1, length))));
			}
			case "wake", "dark" -> ACTIVE.put(id, new Effect(Math.min(200, Math.max(1, length))));
			case "static", "vignette", "near", "burn" -> {
				if (!DnConfig.get().accessibility.disableVisualDistortion) {
					Effect old = ACTIVE.get(id);
					Effect fresh = new Effect(Math.min(400, Math.max(1, length)));
					if (old != null) fresh.age = Math.min(10, old.age); // renewing must not make it blink
					ACTIVE.put(id, fresh);
				}
			}
			default -> { }
		}
	}

	public static void clear() {
		ACTIVE.clear();
	}

	public static boolean isActive(String id) {
		return ACTIVE.containsKey(id);
	}

	/** Leaving a world: no darkness carried over. */
	public static void reset() {
		clear();
		gloom = gloomWant = 0;
	}

	public static void tick() {
		ticks++;
		gloom += ((DnConfig.get().accessibility.noExtraDarkness ? 0 : gloomWant) - gloom) * 0.03F;
		// Static refreshes about 5 times a second, or holds one frozen pattern with flashing disabled.
		if (ticks % 4 == 0 && !DnConfig.get().accessibility.disableFlashing) noiseSeed = NOISE.nextLong();
		ACTIVE.values().removeIf(e -> ++e.age >= e.length);
	}

	public static void render(DrawContext g) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (gloom > 0.01F && mc.world != null && mc.player != null) {
			// darker the less light there is where you stand, but never quite clear
			float lit = mc.world.getLightLevel(net.minecraft.util.math.BlockPos.ofFloored(mc.player.getEyePos())) / 15F;
			float k = gloom * (0.3F + 0.7F * (1 - lit));
			int gw = g.getScaledWindowWidth(), gh = g.getScaledWindowHeight();
			g.fill(0, 0, gw, gh, (int) (165 * k) << 24);
			edges(g, gw, gh, 0x000000, (int) (235 * Math.min(1, k * 1.3F)));
		}
		if (ACTIVE.isEmpty()) return;
		int w = g.getScaledWindowWidth();
		int h = g.getScaledWindowHeight();
		Effect e = ACTIVE.get("vignette");
		if (e != null) edges(g, w, h, 0x000000, (int) (190 * e.strength()));
		e = ACTIVE.get("near");
		if (e != null) edges(g, w, h, 0x000000, (int) (75 * e.strength()));
		e = ACTIVE.get("burn");
		if (e != null) {
			edges(g, w, h, 0xFFE2A0, (int) (150 * e.strength()));
			g.fill(0, 0, w, h, (int) (46 * e.strength()) << 24 | 0xFFF2CC);
		}
		e = ACTIVE.get("blood");
		if (e != null) {
			// arrives at once, then slowly runs down and off
			float left = Math.min(1, (e.length - e.age) / 70F);
			g.drawTexture(net.minecraft.client.gl.RenderPipelines.GUI_TEXTURED, BLOOD, 0, (int) ((1 - left) * 22), 0F, 0F, w, h, w, h, (int) (235 * Math.max(0, left)) << 24 | 0xFFFFFF);
		}
		e = ACTIVE.get("dark"); // the lights are out, but your eyes adjust
		if (e != null) {
			g.fill(0, 0, w, h, (int) (150 * e.strength()) << 24);
			edges(g, w, h, 0x000000, (int) (235 * e.strength()));
		}
		for (Map.Entry<String, Effect> s : ACTIVE.entrySet()) {
			if (!s.getKey().startsWith("scare_")) continue;
			// One face, once. With flashing disabled it only fades in dimly.
			e = s.getValue();
			boolean soft = DnConfig.get().accessibility.disableFlashing;
			float a = Math.min(1, Math.min((e.age + 1) / (soft ? 8F : 2F), (e.length - e.age) / 5F)) * (soft ? 0.5F : 1F);
			float grow = 1.05F + e.age * 0.018F;
			int fw = (int) (w * grow), fh = (int) (h * grow), jx = soft ? 0 : NOISE.nextInt(7) - 3, jy = soft ? 0 : NOISE.nextInt(7) - 3;
			g.drawTexture(net.minecraft.client.gl.RenderPipelines.GUI_TEXTURED, com.doctornowhere.DoctorNowhereMod.id("textures/gui/" + s.getKey() + ".png"), (w - fw) / 2 + jx, (h - fh) / 2 + jy, 0F, 0F, fw, fh, fw, fh, (int) (255 * Math.max(0, a)) << 24 | 0xFFFFFF);
		}
		e = ACTIVE.get("wake"); // eyes opening: starts black, never flashes
		if (e != null) g.fill(0, 0, w, h, (int) (255 * Math.max(0, Math.min(1, (e.length - e.age) / (e.length * 0.6F)))) << 24);
		e = ACTIVE.get("static");
		if (e != null) {
			Random r = new Random(noiseSeed);
			float s = e.strength();
			for (int i = 0; i < 150; i++) {
				int x = r.nextInt(w), y = r.nextInt(h), grey = 60 + r.nextInt(130);
				g.fill(x, y, x + 2 + r.nextInt(22), y + 1 + r.nextInt(2), (int) (s * (30 + r.nextInt(70))) << 24 | grey << 16 | grey << 8 | grey);
			}
			int band = (int) ((ticks * 1.5) % (h + 30)) - 30;
			g.fill(0, band, w, band + 26, (int) (38 * s) << 24 | 0xC8C8D0);
		}
	}

	private static void edges(DrawContext g, int w, int h, int rgb, int alpha) {
		int solid = alpha << 24 | rgb;
		g.fillGradient(0, 0, w, h / 3, solid, rgb);
		g.fillGradient(0, h - h / 3, w, h, rgb, solid);
		int bands = 16;
		int reach = w / 5;
		for (int i = 0; i < bands; i++) {
			int c = (int) (alpha * 0.8F * (1 - i / (float) bands)) << 24 | rgb;
			g.fill(i * reach / bands, 0, (i + 1) * reach / bands, h, c);
			g.fill(w - (i + 1) * reach / bands, 0, w - i * reach / bands, h, c);
		}
	}
}
