package com.doctornowhere.client.model;

import net.minecraft.util.math.MathHelper;

/** The weight in somebody's walk: what they carry over from one moment to the next. One for each person, on this computer only. */
public final class Gait {
	private static final String R = "_l", L = "_r";
	private float time = Float.NaN, lastYaw;
	/** Blocks a tick, forwards and to the right, and how fast that is changing. */
	private float ahead, side, push, turn, puff, aim;
	/** Two springs that a blow sets off: how far over, and how fast it is going. */
	private float backX, backV, overX, overV, kickX, kickV;
	private int hurt;
	/** How they were drawn last, for when they fall. */
	public Object last;
	/** Red in the face for a moment after being hit, 0 to 1. */
	public float sting;

	/** @param t age in ticks; @param vx, vz how it moves through the world; @param yaw the way the body faces; @param hurtTime the game's own count since the last blow */
	public void update(float t, double vx, double vz, float yaw, int hurtTime, int id, boolean aiming) {
		float dt = Float.isNaN(time) ? 99 : t - time;
		time = t;
		if (dt < 0 || dt > 12) { // seen for the first time, or not for a while
			ahead = side = push = turn = puff = backX = backV = overX = overV = kickX = kickV = sting = 0;
			aim = aiming ? 1 : 0;
			lastYaw = yaw;
			hurt = hurtTime;
			return;
		}
		if (dt == 0) return;
		float a = yaw * MathHelper.RADIANS_PER_DEGREE, s = MathHelper.sin(a), c = MathHelper.cos(a);
		float f = (float) (-vx * s + vz * c), r = (float) (-vx * c - vz * s), k = 1 - (float) Math.exp(-dt / 2.5F);
		push += ((f - ahead) / Math.max(1, dt) - push) * k;
		ahead += (f - ahead) * k;
		side += (r - side) * k;
		turn += (MathHelper.clamp(MathHelper.wrapDegrees(yaw - lastYaw) / dt, -30, 30) - turn) * k;
		lastYaw = yaw;
		float speed = (float) Math.sqrt(vx * vx + vz * vz);
		puff += ((speed > 0.16F ? 1 : 0) - puff) * (1 - (float) Math.exp(-dt / (speed > 0.16F ? 120F : 90F)));
		aim += ((aiming ? 1 : 0) - aim) * (1 - (float) Math.exp(-dt / 2.2F));
		if (hurtTime > hurt) { // a new one. It turns them the way it came in, as far as anybody could tell
			int h = id * 31 + (int) t * 17;
			backV -= 0.17F + (h & 3) * 0.03F;
			overV += ((h >> 2 & 1) == 0 ? 1 : -1) * (0.08F + (h >> 3 & 3) * 0.03F);
			sting = 1;
		}
		hurt = hurtTime;
		sting = Math.max(0, sting - dt / 9);
		for (float left = Math.min(dt, 6); left > 0; left -= 0.5F) {
			float d = Math.min(0.5F, left);
			backV += (-0.10F * backX - 0.36F * backV) * d;
			backX += backV * d;
			overV += (-0.10F * overX - 0.34F * overV) * d;
			overX += overV * d;
			kickV += (-0.42F * kickX - 0.85F * kickV) * d;
			kickX += kickV * d;
		}
	}

	/** The gun goes off. */
	public void fired() {
		kickV = Math.min(0.26F, kickV + 0.15F);
	}

	/** 0 to 1: how much of the gun is at the shoulder. */
	public float aim() {
		return aim;
	}

	/**
	 * On top of the usual walk.
	 * @param walk how far through the step, in radians; @param amount how much they are walking at all; @param limp 0 to 1; @param free nothing in the hands
	 */
	public void add(CreatureMesh m, float t, float walk, float amount, float limp, int id, boolean free) {
		float run = MathHelper.clamp((ahead - 0.10F) * 7, 0, 1), still = 1 - Math.min(1, amount * 3), sway = t + id * 53 % 400;
		// into the run, back when stopping, and over into the turn
		m.turn("chest", -0.17F * run - MathHelper.clamp(push * 5, -0.16F, 0.14F), 0, -MathHelper.clamp(turn * 0.012F * (0.3F + run), -0.13F, 0.13F) - MathHelper.clamp(side * 0.5F, -0.08F, 0.08F));
		m.turn("neck", 0.12F * run, 0, 0);
		// shoulders go against the hips
		float twist = MathHelper.cos(walk) * amount * (1 - aim);
		m.turn("body", 0, twist * 0.07F, 0);
		m.turn("chest", 0, -twist * 0.17F, 0);
		m.turn("neck", 0, twist * 0.09F, 0);
		// higher knees and bent arms
		for (int i = 0; i < 2; i++) {
			String n = i == 0 ? R : L;
			float p = walk + i * MathHelper.PI, up = Math.max(0, -MathHelper.sin(p));
			m.turn("leg" + n, 0.22F * run * up, 0, 0);
			m.turn("shin" + n, -0.75F * run * Math.max(0, -MathHelper.sin(p + 0.4F)) * amount, 0, 0);
			if (free) m.turn("fore" + n, 1.15F * run, 0, 0);
		}
		// nobody stands like a post: the weight goes from one leg to the other, and they look about
		if (still > 0) {
			float w = MathHelper.clamp(1.6F * MathHelper.sin(sway * 0.013F) + 0.5F * MathHelper.sin(sway * 0.031F + 1), -1, 1) * still;
			m.move("body", 0.030F * w, -0.008F * Math.abs(w), 0);
			m.turn("body", 0, 0, -0.035F * w);
			m.turn("chest", 0, 0, 0.055F * w);
			m.turn("leg" + R, w < 0 ? 0.06F * -w : 0, 0, -0.012F * w + 0.02F);
			m.turn("leg" + L, w > 0 ? 0.06F * w : 0, 0, -0.012F * w - 0.02F);
			m.turn("shin" + R, w < 0 ? -0.12F * -w : 0, 0, 0);
			m.turn("shin" + L, w > 0 ? -0.12F * w : 0, 0, 0);
			float g = glance(sway, id) * still * (1 - aim);
			m.turn("neck", 0.05F * glance(sway + 777, id), g * 0.30F, 0);
			m.turn("head", 0, g * 0.32F, 0);
			m.turn("chest", 0, g * 0.10F, 0);
		}
		// out of breath
		float breath = MathHelper.sin(t * (0.09F + 0.28F * puff) + id);
		m.turn("chest", (0.010F + 0.055F * puff * still) * breath, 0, 0);
		m.turn("arm" + R, 0.02F * puff * breath, 0, 0);
		m.turn("arm" + L, 0.02F * puff * breath, 0, 0);
		if (limp > 0) { // one leg takes as little as it can
			int bad = (id & 1) == 0 ? 1 : -1;
			String n = bad == 1 ? R : L;
			float on = Math.max(0, bad * MathHelper.cos(walk)) * amount * limp;
			m.turn("leg" + n, -MathHelper.cos(walk + (bad == 1 ? 0 : MathHelper.PI)) * amount * 0.45F * limp, 0, 0);
			m.turn("shin" + n, -0.16F * limp, 0, 0);
			m.move("body", 0, -0.045F * on, 0);
			m.turn("body", 0, 0, -bad * 0.12F * on);
			m.turn("chest", -0.10F * limp, 0, bad * 0.10F * on);
		}
	}

	/** What a blow and a shot do, whatever else is going on. */
	public void jolt(CreatureMesh m) {
		if (Math.abs(backX) + Math.abs(overX) > 0.002F) {
			m.turn("body", -backX * 0.18F, 0, overX * 0.25F);
			m.turn("chest", -backX * 0.75F, overX * 0.8F, overX * 0.55F);
			m.turn("neck", backX * 0.65F, 0, -overX * 0.6F);
			m.turn("arm" + R, backX * -0.5F, 0, Math.abs(overX) * 0.5F);
			m.turn("arm" + L, backX * -0.5F, 0, -Math.abs(overX) * 0.5F);
			m.turn("shin" + R, -Math.abs(backX) * 0.35F, 0, 0);
			m.turn("shin" + L, -Math.abs(backX) * 0.35F, 0, 0);
		}
		if (kickX > 0.002F) {
			m.turn("chest", kickX * 0.28F, 0, 0);
			m.turn("arm" + R, kickX * 0.35F, 0, 0);
			m.turn("arm" + L, kickX * 0.35F, 0, 0);
			m.turn("fore" + R, kickX * 0.55F, 0, 0);
			m.turn("neck", -kickX * 0.10F, 0, 0);
		}
	}

	/** Looks one way for a while, then another, the way eyes do: quickly, and then not at all. */
	private static float glance(float t, int id) {
		float n = t / 57 + id * 0.37F, i = MathHelper.floor(n), f = Math.min(1, (n - i) * 7);
		return MathHelper.lerp(f * f * (3 - 2 * f), pick(i - 1, id), pick(i, id));
	}

	private static float pick(float i, int id) {
		int h = (int) i * 374761393 + id * 668265263;
		h = (h ^ h >>> 13) * 1274126177;
		h ^= h >>> 16;
		return (h & 7) < 3 ? 0 : ((h >> 4 & 255) / 127.5F - 1) * 0.95F;
	}
}
