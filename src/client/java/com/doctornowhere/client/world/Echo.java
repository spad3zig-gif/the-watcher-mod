package com.doctornowhere.client.world;

import com.doctornowhere.DoctorNowhereMod;
import com.doctornowhere.config.DnConfig;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.RaycastContext;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.EXTEfx;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What the place does to a sound. The game's own thread looks around and decides; the sound thread only applies it, with
 * the effects every OpenAL has had for twenty years. If any of it is missing or fails, sounds simply play as they always did.
 */
public final class Echo {
	private record Later(long at, String sound, double x, double y, double z, float volume, float pitch) {}

	/** For one sound: how loud, how much of the high end is left, and how much of it goes to the room. */
	private record Through(float gain, float high, float room, long at) {}

	private static final Map<Long, Through> THROUGH = new ConcurrentHashMap<>();
	private static final List<Later> LATER = new ArrayList<>();
	private static final boolean OTHER = FabricLoader.getInstance().isModLoaded("sound_physics_remastered") || FabricLoader.getInstance().isModLoaded("sound_physics");
	// the place, as the sound thread should make it
	private static volatile float wet, decay = 1, bright = 0.6F, late = 0.02F;
	private static volatile int version;
	private static float nowWet, nowDecay = 1, nowBright = 0.6F, open = 1;
	private static long clock, lastTail;
	// only touched on the sound thread
	private static long context;
	private static boolean works, dead;
	private static int slot, effect, direct, send, applied, seen = -1, errors;

	private Echo() {}

	/** For the tests. */
	public static String state() {
		return "works " + works + ", other mod " + OTHER + ", applied " + applied + ", errors " + errors + ", room " + Math.round(nowWet * 100) + "%, decay " + Math.round(nowDecay * 10) / 10F + " s, open sky " + Math.round(open * 100) + "%";
	}

	public static float room() {
		return nowWet;
	}

	private static boolean on() {
		return DnConfig.get().graphics.echo;
	}

	private static long key(double x, double y, double z) {
		return Double.doubleToLongBits(x) * 31 + Double.doubleToLongBits(y) * 17 + Double.doubleToLongBits(z);
	}

	public static void clear() {
		LATER.clear();
		THROUGH.clear();
		nowWet = 0;
	}

	// ---------------------------------------------------------------- the game's thread

	public static void tick(MinecraftClient mc) {
		clock++;
		if (mc.player == null || mc.world == null) return;
		if (!LATER.isEmpty()) {
			List<Later> due = new ArrayList<>();
			LATER.removeIf(l -> l.at <= clock && due.add(l));
			for (Later l : due) start(l.sound, l.x, l.y, l.z, l.volume, l.pitch);
		}
		if (clock % 100 == 0) THROUGH.values().removeIf(t -> clock - t.at > 60);
		if (clock % 8 != 0) return;
		Vec3d eye = mc.player.getEyePos();
		int hits = 0, hard = 0, up = 0, all = 0;
		double far = 0;
		for (int i = 0; i < 17; i++) {
			double pitch = i == 0 ? 90 : i < 9 ? 38 : 4, yaw = i * 45 + (i >= 9 ? 22 : 0);
			Vec3d d = Vec3d.fromPolar((float) -pitch, (float) yaw).multiply(44);
			var hit = mc.world.raycast(new RaycastContext(eye, eye.add(d), RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, mc.player));
			all++;
			if (hit.getType() == HitResult.Type.MISS) {
				if (i < 9) up++;
				continue;
			}
			hits++;
			far += hit.getPos().distanceTo(eye);
			BlockState s = mc.world.getBlockState(hit.getBlockPos());
			if (!s.isIn(BlockTags.PLANKS) && !s.isIn(BlockTags.WOOL) && !s.isIn(BlockTags.LEAVES) && !s.isIn(BlockTags.LOGS) && !s.isIn(BlockTags.DIRT)) hard++;
		}
		open = up / 9F;
		float closed = hits / (float) all, size = hits == 0 ? 20 : (float) (far / hits), stone = hits == 0 ? 0 : hard / (float) hits;
		float wantWet = closed < 0.45F ? 0 : (closed - 0.45F) / 0.55F * (0.16F + 0.5F * stone) * MathHelper.clamp(0.35F + size / 14F, 0.35F, 1.2F);
		float wantDecay = MathHelper.clamp(0.35F + size * (0.10F + 0.22F * stone), 0.4F, 6F);
		nowWet += (wantWet - nowWet) * 0.35F;
		nowDecay += (wantDecay - nowDecay) * 0.35F;
		nowBright += (0.25F + 0.55F * stone - nowBright) * 0.35F;
		wet = on() ? MathHelper.clamp(nowWet, 0, 0.8F) : 0;
		decay = nowDecay;
		bright = nowBright;
		late = MathHelper.clamp(size / 340F, 0.005F, 0.09F);
		version++;
	}

	/** Called as the game starts any sound: how much wall is in between. */
	public static void starting(SoundInstance s) {
		if (OTHER || !on() || s.isRelative() || s.getAttenuationType() == SoundInstance.AttenuationType.NONE || s.getCategory() == SoundCategory.MUSIC || s.getCategory() == SoundCategory.MASTER || s.getCategory() == SoundCategory.UI) return;
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null || mc.player == null || !mc.isOnThread()) return;
		long k = key(s.getX(), s.getY(), s.getZ());
		Through had = THROUGH.get(k);
		if (had != null && had.at == Long.MAX_VALUE) return; // an echo, already decided
		Vec3d eye = mc.player.getEyePos(), at = new Vec3d(s.getX(), s.getY(), s.getZ());
		double d = eye.distanceTo(at);
		int walls = 0;
		if (d > 1.6 && d < 90) {
			BlockPos last = null;
			Vec3d step = at.subtract(eye).multiply(0.45 / d);
			for (double t = 0.9; t < d - 0.8 && walls < 5; t += 0.45) {
				BlockPos p = BlockPos.ofFloored(eye.add(step.multiply(t / 0.45)));
				if (p.equals(last)) continue;
				last = p;
				if (mc.world.getBlockState(p).isOpaqueFullCube()) walls++;
			}
		}
		float high = walls == 0 ? 1 : walls == 1 ? 0.42F : walls == 2 ? 0.24F : 0.12F, gain = 1 - Math.min(0.5F, walls * 0.13F);
		if (d > 40) high *= (float) MathHelper.clamp(1 - (d - 40) / 170, 0.3, 1); // far off, only the low part arrives
		THROUGH.put(k, new Through(gain, high, 1, clock));
	}

	private static boolean loud(String s) {
		return s.startsWith("gun_") && !s.equals("gun_quiet") && !s.equals("gun_flame") || s.equals("blast") || s.equals("cannon");
	}

	/** A sound from the server. Gunfire takes its time to arrive, and then comes back off the hills. @return whether it was dealt with here */
	public static boolean heard(String sound, double x, double y, double z, float volume, float pitch) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (!on() || mc.player == null || mc.world == null || !loud(sound)) return false;
		Vec3d eye = mc.player.getEyePos();
		double d = eye.distanceTo(new Vec3d(x, y, z));
		int travel = d < 34 ? 0 : (int) Math.min(12, d / 17); // seventeen blocks a tick is the speed of sound
		if (open > 0.45F && clock - lastTail > (DnConfig.get().performance.lowEnd ? 14 : 5) && volume >= 1) {
			lastTail = clock;
			Random r = mc.world.getRandom();
			double away = Math.atan2(z - eye.z, x - eye.x);
			for (int i = 0, n = DnConfig.get().performance.lowEnd ? 1 : 3; i < n; i++) {
				double a = away + Math.PI * (0.55 + 0.45 * i) * (r.nextBoolean() ? 1 : -1) + r.nextGaussian() * 0.3, far = 13 + i * 5;
				double ex = eye.x + Math.cos(a) * far, ey = eye.y + 5 + i, ez = eye.z + Math.sin(a) * far;
				THROUGH.put(key(ex, ey, ez), new Through(1, 0.16F - i * 0.04F, 1, Long.MAX_VALUE));
				LATER.add(new Later(clock + travel + 7 + i * 9 + r.nextInt(4), sound, ex, ey, ez, Math.min(1F, volume * 0.35F) * (0.34F - i * 0.1F), pitch * (0.9F - i * 0.07F)));
			}
			if (THROUGH.size() > 600) THROUGH.clear();
		}
		if (travel == 0) return false;
		LATER.add(new Later(clock + travel, sound, x, y, z, volume, pitch));
		return true;
	}

	private static void start(String sound, double x, double y, double z, float volume, float pitch) {
		Identifier id = DoctorNowhereMod.id(sound);
		MinecraftClient.getInstance().getSoundManager().play(new PositionedSoundInstance(SoundEvent.of(id), SoundCategory.HOSTILE, volume * (DnConfig.get().accessibility.reduceDisturbingAudio ? 0.35F : 1F), pitch, Random.create(), x, y, z));
	}

	// ---------------------------------------------------------------- the sound thread

	/** Just before a source starts. Every source is set, because the game uses them again. */
	public static void apply(int source, Vec3d at) {
		if (dead || OTHER) return;
		try {
			long c = ALC10.alcGetCurrentContext();
			if (c == 0) return;
			if (c != context) setup(c);
			if (!works) return;
			AL10.alGetError();
			if (seen != version) {
				seen = version;
				EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_GAIN, Math.max(0, Math.min(1, wet)));
				EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_DECAY_TIME, Math.max(0.1F, Math.min(20, decay)));
				EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_GAINHF, Math.max(0, Math.min(1, bright)));
				EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_DECAY_HFRATIO, Math.max(0.1F, Math.min(2, 0.35F + bright * 0.6F)));
				EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_LATE_REVERB_DELAY, Math.max(0, Math.min(0.1F, late)));
				EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_REFLECTIONS_DELAY, Math.max(0, Math.min(0.3F, late * 0.6F)));
				EXTEfx.alAuxiliaryEffectSloti(slot, EXTEfx.AL_EFFECTSLOT_EFFECT, effect);
			}
			Through t = at == null ? null : THROUGH.get(key(at.x, at.y, at.z));
			if (t == null || !on()) {
				AL10.alSourcei(source, EXTEfx.AL_DIRECT_FILTER, EXTEfx.AL_FILTER_NULL);
				AL11.alSource3i(source, EXTEfx.AL_AUXILIARY_SEND_FILTER, EXTEfx.AL_EFFECTSLOT_NULL, 0, EXTEfx.AL_FILTER_NULL);
			} else {
				EXTEfx.alFilterf(direct, EXTEfx.AL_LOWPASS_GAIN, t.gain);
				EXTEfx.alFilterf(direct, EXTEfx.AL_LOWPASS_GAINHF, t.high);
				AL10.alSourcei(source, EXTEfx.AL_DIRECT_FILTER, direct);
				EXTEfx.alFilterf(send, EXTEfx.AL_LOWPASS_GAIN, t.room);
				EXTEfx.alFilterf(send, EXTEfx.AL_LOWPASS_GAINHF, Math.min(1, t.high * 1.6F));
				AL11.alSource3i(source, EXTEfx.AL_AUXILIARY_SEND_FILTER, slot, 0, send);
				applied++;
			}
			if (AL10.alGetError() != AL10.AL_NO_ERROR && ++errors > 40) {
				dead = true;
				DoctorNowhereMod.LOGGER.warn("This PC's sound driver does not get on with echoes; they are off until the game is started again");
			}
		} catch (Throwable e) { // never worth a crash
			dead = true;
			DoctorNowhereMod.LOGGER.warn("Echoes are off", e);
		}
	}

	private static void setup(long c) {
		context = c;
		works = false;
		seen = -1;
		if (!ALC10.alcIsExtensionPresent(ALC10.alcGetContextsDevice(c), "ALC_EXT_EFX")) return;
		AL10.alGetError();
		effect = EXTEfx.alGenEffects();
		slot = EXTEfx.alGenAuxiliaryEffectSlots();
		direct = EXTEfx.alGenFilters();
		send = EXTEfx.alGenFilters();
		EXTEfx.alEffecti(effect, EXTEfx.AL_EFFECT_TYPE, EXTEfx.AL_EFFECT_REVERB);
		EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_DIFFUSION, 0.85F);
		EXTEfx.alFilteri(direct, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_LOWPASS);
		EXTEfx.alFilteri(send, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_LOWPASS);
		works = AL10.alGetError() == AL10.AL_NO_ERROR;
	}
}
