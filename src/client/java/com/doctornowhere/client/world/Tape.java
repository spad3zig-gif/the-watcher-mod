package com.doctornowhere.client.world;

import com.doctornowhere.DoctorNowhereMod;
import com.doctornowhere.client.ScreenEffects;
import com.doctornowhere.client.render.Lens;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.WatcherEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.sound.MovingSoundInstance;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.random.Random;

import java.util.Locale;

/**
 * Found footage. In the places people wake up in, everything is seen through an old camcorder that somebody carries: the
 * picture is soft and yellow and tears, the hand shakes, the focus hunts, and the closer something is, the worse it plays.
 */
public final class Tape {
	private static final java.util.Random R = new java.util.Random();
	private static boolean in;
	private static int since, spike, wait = 200, hunt, focusWait = 160, left = 5400;
	private static float bad, lastBad, blur, walk, lastWalk, yaw, pitch;
	private static long length;
	private static String date = "";
	private static Hiss hiss;

	private Tape() {}

	private static final class Hiss extends MovingSoundInstance {
		Hiss() {
			super(SoundEvent.of(DoctorNowhereMod.id("tape_hiss")), SoundCategory.AMBIENT, Random.create());
			repeat = true;
			repeatDelay = 0;
			volume = 0.05F;
			relative = true;
			attenuationType = SoundInstance.AttenuationType.NONE;
		}

		@Override
		public void tick() {
			float want = !in ? 0 : (0.20F + 0.35F * bad) * (DnConfig.get().accessibility.reduceDisturbingAudio ? 0.4F : 1);
			volume += (want - volume) * 0.12F;
			if (!in && volume < 0.01F) setDone();
		}
	}

	/** Whether what you see is on a tape. */
	public static boolean on() {
		return in;
	}

	public static float amount() {
		return in ? 1 : 0;
	}

	public static float glitch() {
		return DnConfig.get().accessibility.disableFlashing || DnConfig.get().accessibility.disableVisualDistortion ? Math.min(0.12F, bad) : bad;
	}

	public static float blur() {
		return blur;
	}

	private static boolean here(MinecraftClient mc) {
		if (mc.world == null || mc.player == null || !DnConfig.get().graphics.foundFootage) return false;
		var id = mc.world.getRegistryKey().getValue();
		return id.getNamespace().equals(DoctorNowhereMod.MOD_ID) && (id.getPath().equals("dream") || id.getPath().equals("elsewhere") || id.getPath().equals("intake"));
	}

	public static void tick(MinecraftClient mc) {
		boolean now = here(mc);
		if (now != in) {
			in = now;
			since = 0;
			bad = now ? 1 : 0;
			if (now) {
				String[] months = {"JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC"};
				date = months[R.nextInt(12)] + ". " + (1 + R.nextInt(28)) + " " + (1989 + R.nextInt(9));
				length = (60 * (1 + R.nextInt(4)) + R.nextInt(60)) * 60L * 20; // it is always the middle of the night
				left = 4200 + R.nextInt(2400);
				if (hiss == null || hiss.isDone()) mc.getSoundManager().play(hiss = new Hiss());
				click(mc, 0.9F);
			}
		}
		if (!in || mc.isPaused()) return;
		since++;
		length++;
		if (left > 260) left--;
		if (hiss == null || since % 100 == 0 && !mc.getSoundManager().isPlaying(hiss)) mc.getSoundManager().play(hiss = new Hiss());
		// something in here is not good for tapes
		double near = 99;
		boolean after = false;
		for (WatcherEntity w : mc.world.getEntitiesByClass(WatcherEntity.class, mc.player.getBoundingBox().expand(30), e -> !e.isInvisible())) {
			double d = w.distanceTo(mc.player);
			if (d < near) {
				near = d;
				after = w.isHunting();
			}
		}
		for (var m : mc.world.getEntitiesByClass(net.minecraft.entity.decoration.MannequinEntity.class, mc.player.getBoundingBox().expand(16), e -> e.isCustomNameVisible())) near = Math.min(near, 12 + m.distanceTo(mc.player)); // a face it knows, and still
		float want = near > 28 ? 0 : (float) (1 - near / 28) * (after ? 0.78F : 0.5F);
		if (--wait <= 0) { // and sometimes it is only old
			spike = 4 + R.nextInt(near < 28 ? 16 : 9);
			wait = (near < 28 ? 40 : 170) + R.nextInt(near < 28 ? 90 : 420);
			if (R.nextInt(2) == 0) click(mc, 0.35F);
		}
		if (spike > 0) {
			spike--;
			want = Math.max(want, 0.45F + 0.4F * R.nextFloat());
		}
		if (since < 26) want = 1 - since / 40F;
		if (mc.player.hurtTime > 5) want = Math.max(want, 0.7F);
		lastBad = bad;
		bad = MathHelper.lerp(want > bad ? 0.6F : 0.22F, bad, want);
		// the focus is lost when the picture changes quickly, and it takes its time to find it again
		float turned = Math.abs(MathHelper.wrapDegrees(mc.player.getYaw() - yaw)) + Math.abs(mc.player.getPitch() - pitch);
		yaw = mc.player.getYaw();
		pitch = mc.player.getPitch();
		if (hunt == 0 && --focusWait <= 0 && (turned > 24 || R.nextInt(90) == 0)) {
			hunt = 24;
			focusWait = 150 + R.nextInt(260);
		}
		if (hunt > 0) hunt--;
		blur = hunt == 0 ? 0 : (float) (Math.sin((24 - hunt) / 24F * Math.PI) * (0.65 + 0.35 * Math.cos(hunt * 0.9)));
		if (DnConfig.get().accessibility.disableVisualDistortion) blur = 0;
		lastWalk = walk;
		var v = mc.player.getVelocity();
		walk = MathHelper.lerp(0.2F, walk, mc.player.isOnGround() ? (float) Math.min(1.6, v.horizontalLength() * 9) : 0.4F);
	}

	private static void click(MinecraftClient mc, float volume) {
		mc.getSoundManager().play(PositionedSoundInstance.ui(SoundEvent.of(DoctorNowhereMod.id("tape_glitch")), 0.9F + R.nextFloat() * 0.2F, volume * (DnConfig.get().accessibility.reduceDisturbingAudio ? 0.4F : 1)));
	}

	/** How much the hand that holds it is off, in degrees: it breathes, and it runs with you. */
	public static float[] hand(float tick) {
		if (!in || ScreenEffects.held() || !DnConfig.get().graphics.screenShake || DnConfig.get().accessibility.disableVisualDistortion) return null;
		float t = (since + tick) * 0.05F, w = MathHelper.lerp(tick, lastWalk, walk), b = MathHelper.lerp(tick, lastBad, bad), a = 0.42F + 0.75F * w + 0.8F * b;
		return new float[]{a * (MathHelper.sin(t * 1.7F) * 0.5F + MathHelper.sin(t * 4.1F + 1) * 0.28F + MathHelper.sin(t * 9.3F) * 0.12F * (1 + w)),
				a * (MathHelper.sin(t * 1.3F + 2) * 0.45F + MathHelper.sin(t * 5.2F) * 0.25F * (1 + w) + MathHelper.sin(t * 11.0F + 1) * 0.12F * (1 + w))};
	}

	// ---------------------------------------------------------------- what the camera writes on it

	private static void text(DrawContext g, TextRenderer font, String s, int x, int y, int color) {
		int jump = bad > 0.4F && R.nextInt(5) == 0 ? R.nextInt(5) - 2 : 0;
		g.drawText(font, s, x + 1 + jump, y + 1, 0x90000000, false);
		if (bad > 0.25F) g.drawText(font, s, x + jump - 1, y, 0x50FF3020, false);
		g.drawText(font, s, x + jump, y, color, false);
	}

	public static void draw(DrawContext g, TextRenderer font, int w, int h) {
		if (!in) return;
		if (!Lens.works()) { // without the shader: the little that can be done with rectangles
			for (int y = since % 3; y < h; y += 3) g.fill(0, y, w, y + 1, 0x1E000000);
			g.fill(0, 0, w, h, 0x1498A050);
			ScreenEffects.edges(g, w, h, 0x000000, 120);
			int band = (int) ((since * 2L) % (h + 60)) - 30;
			g.fill(0, band, w, band + 7, 0x14FFFFFF);
			if (bad > 0.5F) for (int i = 0; i < 12; i++) g.fill(R.nextInt(w), R.nextInt(h), R.nextInt(w), R.nextInt(h) + 1, 0x30FFFFFF);
		}
		int white = 0xE6F2F2E6, side = DnConfig.get().graphics.tapeSquare ? Math.max(0, (w - h * 4 / 3) / 2) : 0, l = side + 14, r = w - side - 14;
		if (since < 50) {
			text(g, font, "PLAY", l + 10, 14, white);
			for (int i = 0; i < 6; i++) g.fill(l + 1 + i, 14 + i / 2 + i % 2, l + 2 + i, 21 - i / 2, white);
		} else {
			if (since % 30 < 19) {
				g.fill(l + 1, 14, l + 6, 21, 0xFFE02018);
				g.fill(l, 15, l + 7, 20, 0xFFE02018);
			}
			text(g, font, "REC", l + 11, 14, white);
		}
		long s = length / 20;
		String clock = String.format(Locale.ROOT, "AM %d:%02d:%02d", Math.max(1, s / 3600 % 12), s / 60 % 60, s % 60);
		text(g, font, "SP  " + String.format(Locale.ROOT, "%d:%02d:%02d", since / 72000, since / 1200 % 60, since / 20 % 60), r - 70, 14, white);
		int y = h - 74;
		text(g, font, clock, r - font.getWidth(clock), y, white); // the talking is on the left
		text(g, font, date, r - font.getWidth(date), y + 11, white);
		y = 18;
		// four bars, then three, and never quite none
		int bars = Math.max(0, Math.min(4, left / 1300 + (left > 600 ? 1 : 0))), bx = r - 26;
		int c = bars == 0 && since % 20 < 10 ? 0x60E03020 : bars == 0 ? 0xFFE03020 : white;
		g.fill(bx, y + 9, bx + 22, y + 10, c);
		g.fill(bx, y + 19, bx + 22, y + 20, c);
		g.fill(bx, y + 9, bx + 1, y + 20, c);
		g.fill(bx + 21, y + 9, bx + 22, y + 20, c);
		g.fill(bx + 22, y + 12, bx + 24, y + 17, c);
		for (int i = 0; i < bars; i++) g.fill(bx + 2 + i * 5, y + 11, bx + 6 + i * 5, y + 18, c);
	}
}
