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
	/** While this runs nothing around you makes a sound. */
	private static int hush;

	private ScreenEffects() {}

	public static void start(String id, int length) {
		if (id.equals("gloom")) {
			gloomWant = Math.max(0, Math.min(100, length)) / 100F;
			return;
		}
		if (id.startsWith("recoil_")) {
			var pl = MinecraftClient.getInstance().player;
			if (pl != null) {
				com.doctornowhere.client.gun.GunView.shot(id.substring(7), length <= 1);
				float kick = switch (id.substring(7)) {
					case "sniper", "long_glass" -> 9F;
					case "shotgun", "sawn_off", "lance_gun", "rocket_launcher", "gas_launcher" -> 7F;
					case "rifle", "marksman", "harpoon", "flare_rifle" -> 4F;
					case "machine_gun" -> 1.5F;
					case "smg", "whisper" -> 1.1F;
					case "flamethrower" -> 0.2F;
					default -> 3F;
				} * (length <= 1 ? 0.6F : 1F) * 0.7F; // the gun jumps as well now; a grip takes some of it
				pl.setPitch(Math.max(-90F, pl.getPitch() - kick));
				pl.setYaw(pl.getYaw() + (NOISE.nextFloat() - 0.5F) * kick * 0.4F);
			}
			return;
		}
		if (id.startsWith("reload_")) {
			com.doctornowhere.client.gun.GunView.load(id.substring(7), length);
			return;
		}
		if (id.startsWith("kill_")) {
			ACTIVE.keySet().removeIf(k -> k.startsWith("kill_"));
			ACTIVE.put(id, new Effect(Math.max(10, Math.min(80, length)) + 14));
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
			case "shake" -> {
				if (DnConfig.get().graphics.screenShake && !DnConfig.get().accessibility.disableVisualDistortion) ACTIVE.put(id, new Effect(Math.min(80, Math.max(4, length))));
			}
			case "shellshock" -> {
				ACTIVE.put(id, new Effect(Math.min(300, Math.max(30, length))));
				com.doctornowhere.client.world.ClientWar.sound("ringing", 1F, Math.min(0.8F, length / 260F));
			}
			case "down" -> ACTIVE.put(id, new Effect(Math.max(20, length)));
			case "up" -> ACTIVE.remove("down");
			case "lying", "held" -> {
				if (length > 0) ACTIVE.put(id, new Effect(length));
				else ACTIVE.remove(id);
			}
			case "taken", "blackout", "figure" -> ACTIVE.put(id, new Effect(Math.min(400, Math.max(4, length))));
			case "hush" -> hush = Math.max(hush, Math.min(60, length));
			case "surgery" -> {
				MinecraftClient mc = MinecraftClient.getInstance();
				if (length > 0) mc.setScreen(new com.doctornowhere.client.screen.SurgeryScreen());
				else if (mc.currentScreen instanceof com.doctornowhere.client.screen.SurgeryScreen) mc.setScreen(null);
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
		hush = 0;
	}

	/** How much darker than usual it is, 0 to 1. */
	public static float gloom() {
		return gloom;
	}

	public static boolean hushed() {
		return hush > 0;
	}

	public static void tick() {
		ticks++;
		if (hush > 0) hush--;
		Effect shake = ACTIVE.get("shake"), shock = ACTIVE.get("shellshock");
		var pl = MinecraftClient.getInstance().player;
		if (pl != null && (shake != null || shock != null) && DnConfig.get().graphics.screenShake) {
			float k = (shake == null ? 0 : 1.6F * (1 - shake.age / (float) shake.length)) + (shock == null ? 0 : 0.35F * (1 - shock.age / (float) shock.length));
			pl.setYaw(pl.getYaw() + (NOISE.nextFloat() - 0.5F) * k);
			pl.setPitch(Math.max(-90, Math.min(90, pl.getPitch() + (NOISE.nextFloat() - 0.5F) * k)));
		}
		gloom += ((DnConfig.get().accessibility.noExtraDarkness ? 0 : gloomWant) - gloom) * 0.03F;
		// Static refreshes about 5 times a second, or holds one frozen pattern with flashing disabled.
		if (ticks % 4 == 0 && !DnConfig.get().accessibility.disableFlashing) noiseSeed = NOISE.nextLong();
		ACTIVE.values().removeIf(e -> ++e.age >= e.length);
	}

	public static void render(DrawContext g) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player != null && mc.currentScreen == null && mc.options.getPerspective().isFirstPerson() && com.doctornowhere.item.GunItem.scoped(mc.player) && com.doctornowhere.client.gun.GunView.aim(1) > 0.93F) scope(g);
		com.doctornowhere.client.gun.GunView.hud(g);
		if (gloom > 0.01F && mc.world != null && mc.player != null) {
			// darker the less light there is where you stand, but never quite clear
			float lit = mc.world.getLightLevel(net.minecraft.util.math.BlockPos.ofFloored(mc.player.getEyePos())) / 15F;
			float k = gloom * (0.3F + 0.7F * (1 - lit));
			int gw = g.getScaledWindowWidth(), gh = g.getScaledWindowHeight();
			if (com.doctornowhere.client.render.Lens.darkens()) edges(g, gw, gh, 0x000000, (int) (70 * Math.min(1, k * 1.3F))); // the light itself is darker, so lamps stay bright
			else {
				g.fill(0, 0, gw, gh, (int) (165 * k) << 24);
				edges(g, gw, gh, 0x000000, (int) (235 * Math.min(1, k * 1.3F)));
			}
		}
		Hud.render(g, ticks);
		if (ACTIVE.isEmpty()) return;
		int w = g.getScaledWindowWidth();
		int h = g.getScaledWindowHeight();
		war(g, mc, w, h);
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
		for (Map.Entry<String, Effect> s : ACTIVE.entrySet()) if (s.getKey().startsWith("kill_")) kill(g, w, h, s.getKey().substring(5), s.getValue());
		e = ACTIVE.get("wake"); // eyes opening: starts black, never flashes
		if (e != null) g.fill(0, 0, w, h, (int) (255 * Math.max(0, Math.min(1, (e.length - e.age) / (e.length * 0.6F)))) << 24);
		e = ACTIVE.get("static");
		if (e != null) {
			Random r = new Random(noiseSeed);
			float s = e.strength();
			for (int i = 0, n = DnConfig.get().performance.lowEnd ? 40 : 150; i < n; i++) {
				int x = r.nextInt(w), y = r.nextInt(h), grey = 60 + r.nextInt(130);
				g.fill(x, y, x + 2 + r.nextInt(22), y + 1 + r.nextInt(2), (int) (s * (30 + r.nextInt(70))) << 24 | grey << 16 | grey << 8 | grey);
			}
			int band = (int) ((ticks * 1.5) % (h + 30)) - 30;
			g.fill(0, band, w, band + 26, (int) (38 * s) << 24 | 0xC8C8D0);
		}
	}

	/** Tied down or carried off: no walking, no hands and nothing to read off the screen. */
	public static boolean held() {
		return ACTIVE.containsKey("held") || ACTIVE.containsKey("taken");
	}

	/** On your back on a table, or down in the mud: 2, 1, or 0 for standing up. */
	public static int lying() {
		return ACTIVE.containsKey("lying") ? 2 : ACTIVE.containsKey("down") ? 1 : 0;
	}

	/** What a shell, a sack over the head and lying in the mud look like. */
	private static void war(DrawContext g, MinecraftClient mc, int w, int h) {
		Effect e = ACTIVE.get("shellshock");
		if (e != null) {
			float left = 1 - e.age / (float) e.length;
			g.fill(0, 0, w, h, (int) (120 * left * left) << 24 | 0xB8B0A4);
			edges(g, w, h, 0x141210, (int) (210 * left));
		}
		e = ACTIVE.get("down");
		if (e != null) {
			float gone = e.age / (float) e.length, beat = Math.max(0, sinI(ticks * (0.16F + 0.12F * gone)));
			edges(g, w, h, DnConfig.get().accessibility.lessGore ? 0x140C0C : 0x3A0000, (int) (150 + 80 * gone));
			g.fill(0, 0, w, h, (int) (60 + 120 * gone * gone + 26 * beat) << 24 | 0x0A0202);
			int len = 90;
			g.fill(w / 2 - len / 2, h / 2 + 26, w / 2 + len / 2, h / 2 + 28, 0x50FFFFFF);
			g.fill(w / 2 - len / 2, h / 2 + 26, w / 2 - len / 2 + (int) (len * (1 - gone)), h / 2 + 28, 0xD0A02018);
			g.drawCenteredTextWithShadow(mc.textRenderer, "You are down", w / 2, h / 2 + 12, 0xD0D8C8C0);
		}
		e = ACTIVE.get("taken");
		if (e != null) { // cloth over your eyes, and light moving past outside it
			float in = Math.min(1, e.age / 6F);
			float breath = sinI(ticks * 0.11F); // it moves in and out with your breath, and sways as they carry you
			int gx = 14 + (int) (4 * breath), gy = 10 + (int) (3 * breath), sx = (int) (6 * sinI(ticks * 0.16F)), sy = (int) (4 * sinI(ticks * 0.32F));
			g.fill(0, 0, w, h, (int) (255 * in) << 24 | 0x0A0705);
			g.drawTexture(net.minecraft.client.gl.RenderPipelines.GUI_TEXTURED, SACK, sx - gx, sy - gy, 0F, 0F, w + 2 * gx, h + 2 * gy, w + 2 * gx, h + 2 * gy, (int) (255 * in) << 24 | 0xFFFFFF);
			float pass = (ticks % 70) / 70F, glow = (float) Math.sin(pass * Math.PI); // a lamp goes by overhead, again and again
			int ly = (int) (h * (pass * 1.5F - 0.35F)), lh = h / 3;
			g.fillGradient(0, ly, w, ly + lh / 2, 0x00C88A40, (int) (54 * glow) << 24 | 0xC88A40);
			g.fillGradient(0, ly + lh / 2, w, ly + lh, (int) (54 * glow) << 24 | 0xC88A40, 0x00C88A40);
			float end = Math.max(0, 1 - (e.length - e.age) / 30F);
			g.fill(0, 0, w, h, (int) (255 * end) << 24);
		}
		e = ACTIVE.get("figure");
		if (e != null && !DnConfig.get().accessibility.disableJumpscares) { // at the edge of what you can see, and only there
			int fh = (int) (h * 0.62F), fw = fh / 2, x = e.length % 2 == 0 ? (int) (w * 0.04F) : (int) (w * 0.96F) - fw;
			g.drawTexture(net.minecraft.client.gl.RenderPipelines.GUI_TEXTURED, FIGURE, x, h - fh - (int) (h * 0.12F), 0F, 0F, fw, fh, fw, fh, (int) (170 * e.strength()) << 24 | 0xFFFFFF);
		}
		e = ACTIVE.get("blackout"); // at once, and back slowly
		if (e != null) g.fill(0, 0, w, h, (int) (255 * Math.min(1, (e.length - e.age) / (e.length * 0.5F))) << 24);
	}

	private static final net.minecraft.util.Identifier SACK = com.doctornowhere.DoctorNowhereMod.id("textures/gui/sack.png"), FIGURE = com.doctornowhere.DoctorNowhereMod.id("textures/gui/figure.png");

	/**
	 * Being killed. Nothing is shown of the body: only what it would look like from inside, as shapes. The screen shakes,
	 * goes red at the edges and ends in black, which the death screen then replaces.
	 */
	private static void kill(DrawContext g, int w, int h, String style, Effect e) {
		boolean soft = DnConfig.get().accessibility.disableFlashing || DnConfig.get().accessibility.disableJumpscares;
		boolean low = DnConfig.get().performance.lowEnd;
		int body = e.length - 14, a = e.age;
		float t = Math.min(1, a / (float) body);
		var mc = MinecraftClient.getInstance();
		if (!soft && mc.player != null && a < body && a % 2 == 0) {
			float shake = style.equals("slam") ? 2.4F : style.equals("eat") ? 1.2F : 0.8F;
			mc.player.setYaw(mc.player.getYaw() + (NOISE.nextFloat() - 0.5F) * shake);
			mc.player.setPitch(Math.max(-90, Math.min(90, mc.player.getPitch() + (NOISE.nextFloat() - 0.5F) * shake)));
		}
		int red = DnConfig.get().accessibility.lessGore ? 0x200000 : 0x6A0000;
		edges(g, w, h, red, (int) (120 + 110 * t));
		switch (style) {
			case "eat" -> jaws(g, w, h, Math.min(1F, (float) Math.pow(t, 1.6) * 1.08F), low);
			case "bite" -> {
				float snap = (float) Math.abs(Math.sin(a * Math.PI / 7)) * 0.55F + t * 0.45F;
				jaws(g, w, h, Math.min(1F, snap), low);
			}
			case "rip" -> {
				int cuts = Math.min(4, a / 9 + 1);
				for (int i = 0; i < cuts; i++) slash(g, w, h, 0.15F + 0.22F * i, i % 2 == 0, Math.min(1, (a - i * 9) / 4F));
			}
			case "stab" -> {
				int stabs = Math.min(4, a / 10 + 1);
				for (int i = 0; i < stabs; i++) {
					int cx = w / 2 + (int) ((i % 2 == 0 ? -1 : 1) * w * 0.06 * i), cy = h / 2 + (int) (h * 0.05 * i);
					int len = (int) (h * 0.22);
					for (int k = 0; k < len; k += 2) g.fill(cx - 2 + k / 12, cy - len / 2 + k, cx + 2 + k / 12, cy - len / 2 + k + 2, 0xE0100000);
				}
				if (!soft && a % 10 < 2) g.fill(0, 0, w, h, 0x55500000);
			}
			case "sew" -> { // thread after thread, pulled tight across your eyes
				int n = Math.min(14, a / 3 + 1);
				for (int i = 0; i < n; i++) {
					int x = w * (i * 5 % 14 + 1) / 15, lean = (i % 2 == 0 ? 1 : -1) * w / 22;
					for (int k = 0; k < h; k += low ? 8 : 4) {
						int sx = x + lean * (2 * k - h) / h;
						g.fill(sx - 1, k, sx + 2, k + (low ? 8 : 4), 0xF0100C0A);
					}
					g.fill(x - lean - 4, 0, x - lean + 5, 8, 0xE0500000);
					g.fill(x + lean - 4, h - 8, x + lean + 5, h, 0xE0500000);
				}
				int shut = (int) (h * 0.5F * Math.pow(t, 2.2));
				g.fill(0, 0, w, shut, 0xF0050303);
				g.fill(0, h - shut, w, h, 0xF0050303);
			}
			case "drag" -> { // pulled down into the ground, hands coming up past you
				int up = (int) (h * Math.pow(t, 1.4));
				g.fill(0, h - up, w, h, 0xF0080605);
				for (int i = 0; i < (low ? 5 : 9); i++) {
					int x = w * (2 * i + 1) / (low ? 10 : 18), tall = (int) (h * (0.10 + 0.05 * sinI(a * 0.3F + i * 1.7F))), y = h - up - tall;
					for (int f = -2; f <= 2; f++) g.fill(x + f * 5 - 1, y + Math.abs(f) * 5, x + f * 5 + 2, y + tall / 2 + 2, 0xF0080605);
					g.fill(x - 11, y + tall / 2, x + 12, y + tall + 2, 0xF0080605);
				}
			}
			case "slam" -> {
				if (!soft && (a == 15 || a == 16 || a == 27 || a == 28 || a == 39 || a == 40)) g.fill(0, 0, w, h, 0x80D8D8D8);
				int crack = Math.min(3, a / 13);
				for (int i = 0; i < crack; i++) slash(g, w, h, 0.25F + 0.25F * i, i == 1, 1);
			}
			default -> { }
		}
		// the end: dark, then black
		float out = Math.max(0, Math.min(1, (a - body * 0.7F) / (body * 0.3F + 14)));
		if (out > 0) g.fill(0, 0, w, h, (int) (255 * out) << 24);
	}

	private static float sinI(float v) {
		return (float) Math.sin(v);
	}

	/** Black round a circle, and a thin cross. */
	private static void scope(DrawContext g) {
		int w = g.getScaledWindowWidth(), h = g.getScaledWindowHeight(), r = h * 46 / 100, cx = w / 2, cy = h / 2, step = 2;
		for (int y = 0; y < h; y += step) {
			int dy = y + step / 2 - cy, half = Math.abs(dy) >= r ? 0 : (int) Math.sqrt(r * r - dy * dy);
			g.fill(0, y, cx - half, y + step, 0xFF000000);
			g.fill(cx + half, y, w, y + step, 0xFF000000);
		}
		g.fill(cx - r, cy, cx - 4, cy + 1, 0xC0000000);
		g.fill(cx + 5, cy, cx + r, cy + 1, 0xC0000000);
		g.fill(cx, cy - r, cx + 1, cy - 4, 0xC0000000);
		g.fill(cx, cy + 5, cx + 1, cy + r, 0xC0000000);
	}

	/** Two rows of teeth closing from above and below. 0 open, 1 shut. */
	private static void jaws(DrawContext g, int w, int h, float shut, boolean low) {
		int gap = (int) (h / 2F * shut);
		g.fill(0, 0, w, gap, 0xF0080303);
		g.fill(0, h - gap, w, h, 0xF0080303);
		int teeth = low ? 9 : 16, tw = w / teeth, th = (int) (h * 0.09F);
		for (int i = 0; i < teeth; i++) {
			int x = i * tw;
			for (int k = 0; k < th; k += low ? 4 : 2) {
				int inset = (int) (tw / 2F * k / th);
				g.fill(x + inset, gap + k, x + tw - inset, gap + k + (low ? 4 : 2), 0xF0C8C0B0);
				g.fill(x + tw / 2 + inset - tw / 2, h - gap - k - (low ? 4 : 2), x + tw - inset, h - gap - k, 0xF0C8C0B0);
			}
		}
	}

	/** A dark stroke across the screen. */
	private static void slash(DrawContext g, int w, int h, float where, boolean down, float grow) {
		int steps = (int) (60 * grow);
		for (int i = 0; i < steps; i++) {
			float f = i / 60F;
			int x = (int) (w * (0.1F + 0.8F * f)), y = (int) (h * (where + (down ? 0.35F : -0.35F) * (f - 0.5F)) + h * 0.2F);
			g.fill(x - 3, y - 3, x + w / 60 + 3, y + 3, 0xD0280000);
		}
	}

	public static void edges(DrawContext g, int w, int h, int rgb, int alpha) {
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
