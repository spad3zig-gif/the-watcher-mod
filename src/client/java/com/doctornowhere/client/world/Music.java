package com.doctornowhere.client.world;

import com.doctornowhere.DoctorNowhereMod;
import com.doctornowhere.config.DnConfig;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.MovingSoundInstance;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.math.random.Random;

/** Quiet music while you are safe, on the road, in a battle or below ground. It fades a few seconds before anything happens. */
public final class Music {
	private static Piece now;
	private static int rest = 200;

	private Music() {}

	private static final class Piece extends MovingSoundInstance {
		final String mood;
		boolean ending;

		Piece(String mood) {
			super(SoundEvent.of(DoctorNowhereMod.id("music_" + mood)), SoundCategory.MUSIC, Random.create());
			this.mood = mood;
			repeat = true;
			repeatDelay = 0;
			volume = 0.02F;
			relative = true;
			attenuationType = SoundInstance.AttenuationType.NONE;
		}

		float volumeNow() {
			return volume;
		}

		@Override
		public void tick() {
			float want = ending ? 0 : mood.equals("battle") ? 0.5F : 0.34F;
			volume += Math.max(-0.006F, Math.min(0.004F, want - volume));
			if (ending && volume < 0.012F) setDone();
		}
	}

	static void tick(MinecraftClient mc) {
		String want = DnConfig.get().survival.music && mc.world != null ? ClientWar.mood : "";
		if (now != null && (now.isDone() || !mc.getSoundManager().isPlaying(now) && now.volumeNow() > 0.05F)) now = null;
		if (now != null && !now.mood.equals(want)) now.ending = true;
		if (now != null) {
			mc.getMusicTracker().stop();
			return;
		}
		if (want.isEmpty() || --rest > 0) return;
		rest = 20 * (want.equals("travel") ? 90 : 12); // silence is part of it
		now = new Piece(want);
		mc.getSoundManager().play(now);
	}

	static void stop() {
		if (now != null) now.ending = true;
		now = null;
		rest = 200;
	}
}
