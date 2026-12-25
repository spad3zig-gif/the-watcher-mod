package com.doctornowhere.client.render;

import com.doctornowhere.client.model.CreatureMesh;
import com.doctornowhere.config.DnConfig;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.InactivityFpsLimiter;
import org.joml.Matrix4fc;

/**
 * Keeps the game smooth. When there are too few pictures a second, the parts of the look that cost the most go first and come
 * back once there is room for them again. Only ever this computer's own picture, and never what is written in the settings.
 */
public final class Pace {
	/** 1 light shafts, 2 corner shadows, 3 small things and half the bits in the air, 4 mist, 5 glow. */
	public static final int MOST = 5;
	private static int step, slow, good, wait = 25, since = 999, pictures;
	private static long from;
	/** How big one pixel is on something a block away. Through a scope it is a lot smaller. */
	private static float pixel = 0.0013F;
	/** For the tests: pretend that it runs this fast. */
	public static int pretend;

	private Pace() {}

	public static int step() {
		return step;
	}

	public static void reset() {
		step = slow = good = pictures = 0;
		wait = 25;
		since = 999;
		from = 0;
	}

	private static DnConfig.Graphics g() {
		return DnConfig.get().graphics;
	}

	public static boolean shafts() {
		return g().shafts && step < 1;
	}

	public static boolean corners() {
		return g().corners && step < 2;
	}

	public static boolean mist() {
		return g().mist && step < 4;
	}

	public static boolean glow() {
		return g().glow && step < 5;
	}

	public static int samples() {
		return g().preset.equals("ultra") && step < 1 ? 22 : 12;
	}

	/** Dust, ash and everything else that floats about. */
	public static double bits() {
		return g().particles * (DnConfig.get().accessibility.reduceParticles ? 0.3 : 1) * (step >= 5 ? 0.3 : step >= 3 ? 0.5 : 1);
	}

	/** How big something has to be, in blocks, to be seen at all at this distance: about a pixel, two when it has to be fast. */
	public static float small(double squaredDistance) {
		String p = g().preset;
		float k = p.equals("low") ? 2.2F : p.equals("medium") ? 1.5F : 1;
		return (float) Math.sqrt(squaredDistance) * pixel * (step >= 5 ? Math.max(k, 2.4F) : step >= 3 ? Math.max(k, 1.8F) : k);
	}

	/** Once for every picture of the world. */
	public static void picture(Matrix4fc projection) {
		MinecraftClient mc = MinecraftClient.getInstance();
		CreatureMesh.frame++;
		float zoom = Math.abs(projection.m11());
		if (zoom > 0.01F) pixel = 2 / (zoom * Math.max(240, mc.getFramebuffer().textureHeight));
		pictures++;
		long now = System.nanoTime();
		if (from == 0) from = now;
		if (now - from < 1_000_000_000L) return;
		int fps = (int) (pictures * 1_000_000_000L / (now - from));
		boolean paused = now - from > 3_000_000_000L; // it stood still, which is not the same as being slow
		from = now;
		pictures = 0;
		if (paused || mc.player == null || mc.player.age < 200 || mc.isPaused()) return;
		if (pretend == 0 && (!mc.isWindowFocused() || mc.getInactivityFpsLimiter().getLimitReason() != InactivityFpsLimiter.LimitReason.NONE)) return;
		second(pretend > 0 ? pretend : fps, Math.min(mc.options.getMaxFps().getValue(), mc.options.getEnableVsync().getValue() && mc.getWindow().getRefreshRate() > 20 ? mc.getWindow().getRefreshRate() : 1000));
	}

	/** Another second has gone by. @param most how many pictures there could be at best */
	public static void second(int fps, int most) {
		int want = want();
		if (want == 0) {
			step = 0;
			return;
		}
		want = Math.min(want, most);
		since++;
		if (fps < want * 0.85F) {
			good = 0;
			slow += fps < want * 0.55F ? 2 : 1;
			if (slow < 4 || step == MOST) return;
			if (since < 15) wait = Math.min(300, wait * 2); // that was one too many, so take longer before trying it again
			step++;
			slow = 0;
			since = 999;
			return;
		}
		slow = Math.max(0, slow - 1);
		if (step == 0 || fps < Math.min(want * 1.15F, most * 0.95F)) {
			good = 0;
			return;
		}
		if (++good < wait) return;
		step--;
		good = 0;
		since = 0;
	}

	private static int want() {
		try {
			return Math.max(0, Integer.parseInt(g().keepAbove));
		} catch (NumberFormatException e) {
			return 0; // off
		}
	}
}
