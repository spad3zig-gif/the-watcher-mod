package com.doctornowhere.client.model;

/**
 * What a monster's body is doing at this moment, as far as it can be told from where it is and where it was: how fast it is
 * going, how hard it is turning, which foot is down. Worked out on every client from the movement alone, a little at a time,
 * so that nothing about it ever jumps. Knows nothing about the game, which makes it possible to try it out without one.
 */
public final class BeastMotion {
	/** What it is busy with. The numbers are sent over the network. */
	public static final int NONE = 0, WINDUP = 1, STRIKE = 2, STAGGER = 3, LISTEN = 4, SNIFF = 5, FEED = 6, EMERGE = 7, BURROW = 8, DEAD = 9, CALL = 10, POUND = 11, GRAB = 12, SWEEP = 13, STOMP = 14, KNEEL = 15;

	public interface Ground {
		/** @return how high the ground is at this place, near a height */
		double at(double x, double z, double y);
	}

	/** One cycle of all legs is one unit. */
	public float phase, moving, speed, forward, side, push, lean, spin, crouch, crawl, cling, over, hunting, breath, tired;
	public float headYaw, headPitch, hurt, time, scale = 1;
	public final float[] foot = new float[8];
	public int act, seed;
	/** Once it is dead: the body that falls, or nothing if that did not work out. */
	public Object doll;
	public boolean fell;
	/** Ticks since it began. */
	public float actAge;
	public boolean speaking, hunts;
	/** What kind of land it comes from. */
	public int land;

	private double x, y, z;
	private float yaw, last = -1, lastForward, look, nod, actStart;
	private int beat = -1, grounded = -1;
	private final float[] under = new float[8];

	private static float ease(float from, float to, float rate, float dt) {
		return from + (to - from) * (1 - (float) Math.exp(-rate * dt));
	}

	private static float wrap(float d) {
		d %= 360;
		return d >= 180 ? d - 360 : d < -180 ? d + 360 : d;
	}

	/** @param now in ticks; @param bodyYaw, targetYaw, targetPitch in degrees, the head's relative to the body */
	public void update(float now, double nx, double ny, double nz, float bodyYaw, float targetYaw, float targetPitch, float wantCrouch, float wantCrawl, float wantCling, float wantOver, int nowAct, int nowBeat, float stride, float run, double[][] feet, Ground ground) {
		float dt = now - last;
		boolean fresh = last < 0 || dt < 0 || dt > 12 || Math.abs(nx - x) + Math.abs(nz - z) > 8;
		if (fresh) {
			x = nx;
			y = ny;
			z = nz;
			yaw = bodyYaw;
			last = now;
			look = targetYaw;
			nod = targetPitch;
			crouch = wantCrouch;
			crawl = wantCrawl;
			cling = wantCling;
			over = wantOver;
			if (act != nowAct || beat != nowBeat) actStart = now;
			act = nowAct;
			beat = nowBeat;
			hunting = hunts ? 1 : 0;
			actAge = now - actStart;
			time = now;
			return;
		}
		if (dt < 1e-3F) return;
		last = now;
		time = now;
		double dx = nx - x, dy = ny - y, dz = nz - z;
		x = nx;
		y = ny;
		z = nz;
		float turned = wrap(bodyYaw - yaw);
		yaw = bodyYaw;
		double a = Math.toRadians(bodyYaw), fx = -Math.sin(a), fz = Math.cos(a);
		float f = (float) (dx * fx + dz * fz), s = (float) (dx * -fz + dz * fx); // s: to its left
		if (wantCling > 0.5F && dy > 0) f = Math.max(f, (float) dy); // straight up counts as straight on
		float vf = f / dt, vs = s / dt, v = (float) Math.sqrt(vf * vf + vs * vs);
		forward = ease(forward, vf, 0.35F, dt);
		side = ease(side, vs, 0.35F, dt);
		speed = ease(speed, v, 0.35F, dt);
		push = ease(push, (forward - lastForward) / dt, 0.18F, dt);
		lastForward = forward;
		spin = ease(spin, turned / dt, 0.25F, dt);
		lean = ease(lean, Math.max(-0.45F, Math.min(0.45F, spin * speed * 0.16F)), 0.16F, dt);
		float r = Math.min(1.2F, speed / run);
		// turning on the spot takes steps as well
		float walked = (float) Math.sqrt(f * f + s * s) + Math.abs(turned) * 0.012F * (r < 0.15F ? 1 : 0);
		moving = ease(moving, walked / dt > 0.012F ? 1 : 0, walked / dt > 0.012F ? 0.30F : 0.16F, dt);
		phase += walked / (stride * (0.75F + 1.1F * Math.min(1, r)));
		if (phase > 1000) phase -= 1000;
		crouch = ease(crouch, wantCrouch, 0.14F, dt);
		crawl = ease(crawl, wantCrawl, 0.20F, dt);
		cling = ease(cling, wantCling, 0.28F, dt);
		over = ease(over, wantOver, 0.30F, dt);
		tired = Math.max(0, Math.min(1, tired + (r > 0.7F ? 0.006F : -0.004F) * dt));
		breath += (0.055F + 0.20F * tired) * dt;
		// eyes first: small quick jumps, and the head comes after them
		float jump = (float) (Math.sin(Math.floor(now / 13 + seed) * 12.9898) * 43758.5453 % 1) * (act == LISTEN ? 26 : 5);
		look = ease(look, targetYaw + jump, act == LISTEN ? 0.5F : 0.22F, dt);
		nod = ease(nod, targetPitch, 0.22F, dt);
		headYaw = look;
		headPitch = nod;
		hurt = Math.max(0, hurt - dt / 9);
		hunting = ease(hunting, hunts ? 1 : 0, 0.12F, dt);
		if (act != nowAct || beat != nowBeat) {
			act = nowAct;
			beat = nowBeat;
			actStart = now;
		}
		actAge = now - actStart;
		boolean ask = ground != null && (int) now != grounded; // once a tick is enough
		grounded = (int) now;
		for (int i = 0; i < feet.length && i < foot.length; i++) {
			if (ask) {
				double px = nx + (-feet[i][0] * fz - feet[i][1] * fx) * scale, pz = nz + (feet[i][0] * fx - feet[i][1] * fz) * scale;
				under[i] = (float) (ground.at(px, pz, ny) - ny) / scale;
			} else if (ground == null) under[i] = 0;
			foot[i] = ease(foot[i], Math.max(-0.9F, Math.min(0.9F, under[i])), 0.35F, dt);
		}
	}
}
