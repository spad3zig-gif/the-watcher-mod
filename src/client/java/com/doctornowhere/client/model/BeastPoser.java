package com.doctornowhere.client.model;

import com.doctornowhere.entity.Creature;
import com.doctornowhere.entity.Grip;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;

/**
 * Bodies that carry their own weight. Feet are put down and stay where they are until it is their turn again, hips go down
 * when legs go wide, a body leans into its turns, throws itself into a run and has to stop itself again. The same skeleton
 * walks upright, creeps, folds itself through a door on hands and feet and goes up a wall that way.
 */
public final class BeastPoser {
	private static final float PI = (float) Math.PI;

	enum Build { TWO, FOUR, MANY, WAGON }

	/** @param legs upper, lower and when in the cycle, for every leg; @param arms the same for what it only walks on when it is down on the ground */
	record Shape(Build build, String[][] legs, float[] beat, float[] gallop, String[][] arms, float hip, float reach, float stride, float run, float duty, float lift, float wide, float tall) {}

	private static final Map<String, Shape> SHAPES = new HashMap<>();
	private static final String[][] LEGS = {{"leg_l", "shin_l"}, {"leg_r", "shin_r"}}, ARMS = {{"arm_l", "fore_l"}, {"arm_r", "fore_r"}};

	static {
		two(Creature.PALE_WITNESS, 1.84F, 0.38F, 0.30F, 1);
		two(Creature.THE_REMNANT, 0.98F, 0.15F, 0.22F, 1);
		two(Creature.SKYBOUND, 3.59F, 0.34F, 0.24F, 1);
		two(Creature.DAYSTAR, 1.57F, 0.30F, 0.26F, 1);
		two(Creature.THE_TENANT, 1.40F, 0.47F, 0.30F, 1);
		two(Creature.THE_STITCHER, 1.43F, 0.30F, 0.28F, 1.15F);
		two(Creature.THE_MOURNER, 1.10F, 0.42F, 0.30F, 1);
		two(Creature.THE_USHER, 1.45F, 0.24F, 0.22F, 1);
		two(Creature.THE_UNDERSTUDY, 0.92F, 0.35F, 0.28F, 1);
		two(Creature.THE_QUIET, 1.30F, 0.36F, 0.20F, 1);
		SHAPES.put(Creature.THE_MAW.id, new Shape(Build.FOUR, new String[][]{{"arm_l", "fore_l"}, {"arm_r", "fore_r"}, {"leg_l", "shin_l"}, {"leg_r", "shin_r"}}, new float[]{0, 0.5F, 0.55F, 0.05F}, new float[]{0, 0.14F, 0.50F, 0.62F}, new String[0][], 1.12F, 1.15F, 1.5F, 0.48F, 0.60F, 0.26F, 1, Creature.THE_MAW.height));
		SHAPES.put(Creature.THE_KENNEL.id, new Shape(Build.FOUR, new String[][]{{"arm_l", "fore_l"}, {"arm_r", "fore_r"}, {"leg_l", "shin_l"}, {"leg_r", "shin_r"}, {"mid_l", "midb_l"}, {"mid_r", "midb_r"}}, new float[]{0, 0.5F, 0.55F, 0.05F, 0.28F, 0.78F}, new float[]{0, 0.12F, 0.52F, 0.64F, 0.26F, 0.38F}, new String[0][], 1.12F, 1.1F, 1.4F, 0.50F, 0.58F, 0.24F, 1, Creature.THE_KENNEL.height));
		SHAPES.put(Creature.HOLLOW_SWARM.id, new Shape(Build.MANY, new String[][]{{"leg0_l", "leg0b_l"}, {"leg0_r", "leg0b_r"}, {"leg1_l", "leg1b_l"}, {"leg1_r", "leg1b_r"}, {"leg2_l", "leg2b_l"}, {"leg2_r", "leg2b_r"}}, new float[]{0, 0.5F, 0.5F, 0, 0, 0.5F}, null, new String[0][], 0.95F, 1.4F, 0.95F, 0.46F, 0.55F, 0.30F, 1, Creature.HOLLOW_SWARM.height));
		String[][] limbs = new String[7][];
		float[] beat = new float[7];
		for (int i = 0; i < 7; i++) {
			limbs[i] = new String[]{"limb" + i, "limb" + i + "b"};
			beat[i] = i * 3 % 7 / 7F;
		}
		SHAPES.put(Creature.THE_CHOIR.id, new Shape(Build.MANY, limbs, beat, null, new String[0][], 1.06F, 1.1F, 0.7F, 0.15F, 0.72F, 0.16F, 1, Creature.THE_CHOIR.height));
		SHAPES.put(Creature.THE_WIDOW_MACHINE.id, new Shape(Build.WAGON, new String[][]{{"arm_l", "fore_l"}, {"arm_r", "fore_r"}, {"leg_l", "shin_l"}, {"leg_r", "shin_r"}}, new float[]{0, 0.5F, 0.7F, 0.2F}, null, new String[0][], 1.03F, 1.6F, 1.6F, 0.26F, 0.66F, 0.42F, 1, Creature.THE_WIDOW_MACHINE.height));
	}

	private static void two(Creature c, float hip, float run, float lift, float wide) {
		boolean robe = c == Creature.PALE_WITNESS || c == Creature.THE_MOURNER || c == Creature.THE_QUIET;
		SHAPES.put(c.id, new Shape(Build.TWO, LEGS, new float[]{0, 0.5F}, null, ARMS, hip, robe ? hip * 0.36F : hip * 0.78F, hip * (robe ? 0.75F : 1.35F), run, 0.62F, hip * lift * (robe ? 0.6F : 1), wide, c.height));
	}

	static {
		SHAPES.put("the_steeple", new Shape(Build.TWO, LEGS, new float[]{0, 0.5F}, null, ARMS, 6.74F, 4.0F, 9.0F, 0.24F, 0.64F, 1.9F, 1.1F, 15.6F));
		SHAPES.put("the_ditcher", new Shape(Build.WAGON, new String[][]{{"arm_l", "fore_l"}, {"arm_r", "fore_r"}, {"leg_l", "shin_l"}, {"leg_r", "shin_r"}}, new float[]{0, 0.5F, 0.6F, 0.1F}, null, new String[0][], 5.1F, 7.5F, 7.0F, 0.22F, 0.62F, 2.4F, 1, 7));
	}

	private BeastPoser() {}

	public static float stride(Creature c) {
		return SHAPES.get(c.id).stride;
	}

	public static float run(Creature c) {
		return SHAPES.get(c.id).run;
	}

	public static float stride(String id) {
		return SHAPES.get(id).stride;
	}

	public static float run(String id) {
		return SHAPES.get(id).run;
	}

	/** Where its feet are when it does nothing, for finding the ground under them. */
	public static double[][] feet(CreatureMesh m, Creature c) {
		return feet(m, c.id);
	}

	public static double[][] feet(CreatureMesh m, String id) {
		Shape s = SHAPES.get(id);
		double[][] out = new double[s.legs.length][];
		for (int i = 0; i < out.length; i++) {
			float[] t = m.tip(s.legs[i][1], true);
			out[i] = new double[]{t[0], t[2]};
		}
		return out;
	}

	private static float sin(float v) {
		return (float) Math.sin(v);
	}

	private static float cos(float v) {
		return (float) Math.cos(v);
	}

	private static float frac(float v) {
		return v - (float) Math.floor(v);
	}

	private static float lerp(float t, float a, float b) {
		return a + (b - a) * t;
	}

	/** 0 to 1, slow at both ends. */
	private static float smooth(float t) {
		t = Math.max(0, Math.min(1, t));
		return t * t * (3 - 2 * t);
	}

	/** Up quickly, down slowly. */
	private static float swell(float t, float up, float hold, float down) {
		return t < up ? smooth(t / up) : t < up + hold ? 1 : 1 - smooth((t - up - hold) / down);
	}

	/** Where a foot is: how far ahead of its place, and how high. */
	private static void foot(float beat, float duty, float half, float lift, float[] out) {
		if (beat < duty) {
			out[0] = half - 2 * half * beat / duty;
			out[1] = 0;
		} else {
			float w = (beat - duty) / (1 - duty);
			out[0] = -half + 2 * half * smooth(w);
			out[1] = lift * sin(PI * (float) Math.pow(w, 0.8));
		}
	}

	/** What the whole of it does, after the turn to where it is facing: x, y, z moved, turned forward and sideways, and how much it has to lie on the ground. */
	/** Whether it stands on two legs, with knees and elbows like ours. */
	public static boolean upright(Creature c) {
		return SHAPES.get(c.id).build == Build.TWO;
	}

	public static float[] pose(CreatureMesh m, Creature c, BeastMotion s) {
		return pose(m, c, SHAPES.get(c.id), s);
	}

	public static float[] pose(CreatureMesh m, String id, BeastMotion s) {
		return pose(m, null, SHAPES.get(id), s);
	}

	private static float[] pose(CreatureMesh m, Creature c, Shape b, BeastMotion s) {
		m.rest();
		if (c != Creature.THE_WIDOW_MACHINE) switch (s.land) { // built for where it lives
			case 1 -> m.grow("chest", 1.10F);
			case 2 -> m.grow("head", 1.08F);
			case 4 -> {
				m.grow("chest", 0.93F);
				m.grow("arm_l", 1.12F);
				m.grow("arm_r", 1.12F);
			}
			default -> { }
		}
		float[] root = new float[6];
		float run = Math.min(1, s.speed / b.run), t = s.time + s.seed * 17;
		if (s.act == BeastMotion.DEAD) {
			dead(m, c, b, s, root);
			return root;
		}
		switch (b.build) {
			case TWO -> two(m, c, b, s, run, t, root);
			case FOUR -> four(m, c, b, s, run, t, root);
			default -> many(m, c, b, s, run, t, root);
		}
		if (c != null) accents(m, c, s, run, t);
		else colossal(m, b, s, run, t);
		if (s.act == BeastMotion.EMERGE) {
			float k = 1 - smooth(s.actAge / 38);
			root[1] -= k * b.tall * 1.02F;
			root[0] += k * 0.05F * sin(t * 1.4F);
		} else if (s.act == BeastMotion.BURROW) {
			float k = smooth(s.actAge / 30);
			root[1] -= k * b.tall * 1.05F;
			root[0] += 0.05F * sin(t * 1.7F) * k;
		}
		return root;
	}

	// ---------------------------------------------------------------- on two legs, or on all fours

	private static void two(CreatureMesh m, Creature c, Shape b, BeastMotion s, float run, float t, float[] root) {
		float L = b.hip, go = s.moving, down = Math.max(s.crawl, Math.max(s.cling, s.over)), up = 1 - down;
		float duty = lerp(run, b.duty, 0.40F), stride = b.stride * (0.75F + 1.1F * run), half = Math.min(stride * duty / 2, b.reach) * go;
		float cycle = s.phase * 2 * PI;
		// what the arms and the back are doing besides walking
		float wind = s.act == BeastMotion.WINDUP ? smooth(s.actAge / 7) : s.act == BeastMotion.STRIKE ? 1 - smooth(s.actAge / 2.5F) : 0;
		float hit = s.act == BeastMotion.STRIKE ? swell(s.actAge, 3, 1.5F, 7) : 0;
		float reel = s.act == BeastMotion.STAGGER ? swell(s.actAge, 2, 2, 12) : 0;
		float feed = s.act == BeastMotion.FEED ? smooth(s.actAge / 14) : 0;
		float sniff = s.act == BeastMotion.SNIFF ? swell(s.actAge, 8, 26, 10) : 0;
		float listen = s.act == BeastMotion.LISTEN ? swell(s.actAge, 5, 40, 12) : 0;
		float rise = s.act == BeastMotion.EMERGE ? 1 - smooth((s.actAge - 12) / 26) : s.act == BeastMotion.BURROW ? smooth(s.actAge / 16) : 0;
		float call = s.act == BeastMotion.CALL ? swell(s.actAge, 7, 22, 10) : 0;
		float pound = s.act == BeastMotion.POUND ? Math.max(0, sin(s.actAge * 0.42F)) : 0;
		float kneel = s.act == BeastMotion.KNEEL ? swell(s.actAge, 26, 110, 34) : 0, sweep = s.act == BeastMotion.SWEEP ? swell(s.actAge, 14, 14, 16) : 0, stomp = s.act == BeastMotion.STOMP ? s.actAge : -1;
		float grab = s.act == BeastMotion.GRAB ? swell(s.actAge, 10, Grip.OVER - 26, 16) : 0, bend = s.act == BeastMotion.GRAB ? swell(s.actAge, Grip.CLOSES, 2, Grip.UP - Grip.CLOSES) : 0;
		float crouch = Math.max(s.crouch, feed) * up + hit * 0.25F * up + reel * 0.2F + bend * 1.05F + kneel * 1.35F;

		float stretch = L - (float) Math.sqrt(Math.max(0.01F, L * L - half * half)), drop = stretch * 0.92F + L * (0.012F + 0.05F * run * go + 0.33F * crouch);
		float bob = go * L * (0.014F + 0.035F * run) * cos(cycle * 2 + (run > 0.6F ? 0.6F : 0)), sway = go * (1 - 0.6F * run) * 0.045F * L * cos(cycle) + s.lean * 0.12F * L;
		float breathe = sin(s.breath * 2 * PI) * (0.018F + 0.035F * s.tired);
		float hips = lerp(down, L - drop + bob, L * 0.44F + bob * 0.5F);
		float forward = -(0.05F + 0.30F * run * go + Math.max(-0.25F, Math.min(0.35F, s.push * 3.2F)) + 0.55F * crouch - 0.16F * wind + 0.42F * hit - 0.45F * reel + 0.25F * sniff - 0.22F * call + 0.10F * pound + 0.38F * sweep + 0.45F * bend - 0.20F * kneel);
		float pitch = lerp(down, forward, -1.22F - 0.06F * hit), roll = s.lean * 0.9F * up + reel * 0.15F * (s.seed % 2 == 0 ? 1 : -1);

		float lower = hips - L;
		m.move("body", sway * up, lower, down * L * 0.30F);
		m.turn("body", pitch * (down > 0.5F ? 1 : 0.62F), 0.10F * go * sin(cycle) * up, roll);
		m.turn("chest", pitch * (down > 0.5F ? 0 : 0.38F) + breathe, -0.20F * go * sin(cycle) * up + down * 0.12F * go * sin(cycle), roll * 0.4F);

		float[] at = new float[2];
		float fwd = s.speed < 1e-3F ? 1 : Math.max(-1, Math.min(1, s.forward / s.speed)), across = s.speed < 1e-3F ? 0 : Math.max(-1, Math.min(1, s.side / s.speed));
		for (int i = 0; i < 2; i++) {
			int d = i == 0 ? 1 : -1;
			float[] tip = m.tip(LEGS[i][1], true);
			foot(frac(s.phase + b.beat[i]), duty, half, b.lift * (0.35F + 0.65F * run) * go, at);
			float x = tip[0] * lerp(go * run, b.wide, 0.55F) + crouch * d * 0.10F * L, y = tip[1] + at[1] + s.foot[i] * up, z = tip[2];
			x += -across * at[0] + s.lean * 0.10F * L;
			z += -fwd * at[0] + crouch * (d > 0 ? -0.10F : 0.16F) * L * (1 - go);
			if (down > 0) { // knees out, feet under it
				float cx = d * 0.40F * L, cz = L * 0.30F - at[0] * 0.8F + L * 0.05F;
				x = lerp(down, x, cx);
				y = lerp(down, y, tip[1] + at[1] * 0.6F);
				z = lerp(down, z, cz);
			}
			if (rise > 0) z = lerp(rise, z, tip[2]);
			if (kneel > 0) { // one knee on the ground, the other foot in front
				z = lerp(kneel, z, d > 0 ? -0.34F * L : 0.62F * L);
				x = lerp(kneel, x, d * 0.17F * L);
			}
			if (stomp >= 0 && d > 0) { // up, and down
				float k2 = stomp < 14 ? smooth(stomp / 14) : stomp < 18 ? 1 - (stomp - 14) / 4 : 0;
				y += k2 * 0.42F * L;
				z -= k2 * 0.36F * L + (stomp >= 14 ? 0.30F * L * (1 - smooth((stomp - 26) / 12)) : 0);
			}
			m.move(LEGS[i][0], sway * up, lower, down * L * 0.30F);
			m.reach(LEGS[i][0], LEGS[i][1], tip, x, y, z, -1, 0, d * (0.12F + 0.75F * down));
		}
		for (int i = 0; i < 2; i++) {
			int d = i == 0 ? 1 : -1;
			String u = ARMS[i][0], f = ARMS[i][1];
			if (!m.has(u)) continue;
			float a = cycle + (i == 0 ? PI : 0), swing = go * (0.24F + 0.50F * run) * (c == Creature.THE_QUIET ? 0.2F : 1);
			if (down < 0.5F) {
				// loose arms: they follow the shoulders and drag behind when it runs at somebody
				float hunt = s.hunting * run;
				m.turn(u, sin(a) * swing * (1 - 0.5F * hunt) - 0.15F * run * go + crouch * 0.62F + 1.15F * hunt * 0.35F + feed * 0.55F + reel * 0.5F, 0, d * (0.05F + 0.10F * run + 0.12F * wind + 0.5F * reel + 0.10F * crouch));
				m.turn(f, 0.12F + run * go * (0.55F + 0.25F * sin(a)) + crouch * 0.35F + feed * (0.7F + 0.25F * sin(t * 0.45F + i * 2)), 0, 0);
				m.turn(i == 0 ? "hand_l" : "hand_r", 0.15F * run + 0.06F * sin(t * 0.07F + i), 0, 0);
			}
			if (wind + hit + rise + pound + call + feed + sweep + grab + kneel > 0.02F || down >= 0.02F) {
				float[] tip = m.tip(f, false);
				Vector3f sh = m.place("chest", tip[0] * 0.8F, m.pivot(u)[1], 0), now = m.place(f, tip[0], tip[1], tip[2]);
				float len = Math.abs(m.pivot(u)[1] - tip[1]);
				float x = now.x, y = now.y, z = now.z, w;
				boolean lead = (s.seed + (int) (s.phase * 2)) % 2 == 0 == (i == 0);
				w = Math.min(1, wind) * (lead ? 1 : 0.55F); // back and up
				x = lerp(w, x, sh.x + d * len * 0.35F);
				y = lerp(w, y, sh.y + len * 0.62F);
				z = lerp(w, z, sh.z + len * 0.25F);
				if (hit > 0 || s.act == BeastMotion.STRIKE) { // and through
					float k = smooth(s.actAge / 5);
					w = hit * (lead ? 1 : 0.7F);
					x = lerp(w, x, sh.x + d * len * lerp(k, 0.45F, -0.30F));
					y = lerp(w, y, sh.y + len * lerp(k, 0.55F, -0.62F));
					z = lerp(w, z, sh.z - len * (0.30F + 0.62F * sin(PI * Math.min(1, k + 0.1F))));
				}
				w = rise; // out of the ground, hands first
				x = lerp(w, x, sh.x + d * len * (0.25F + 0.10F * sin(t * 0.3F + i * 3)));
				y = lerp(w, y, sh.y + len * (0.85F + 0.10F * sin(t * 0.37F + i * 2)));
				z = lerp(w, z, sh.z - len * 0.35F);
				w = pound > 0 || s.act == BeastMotion.POUND ? 0.9F : 0; // against whatever is in the way
				x = lerp(w, x, sh.x + d * 0.10F * len);
				y = lerp(w, y, sh.y + len * lerp(pound, 0.55F, 0.10F));
				z = lerp(w, z, sh.z - len * lerp(pound, 0.35F, 0.75F));
				if (feed > 0) {
					float up2 = smooth(0.5F + 0.9F * sin(t * 0.13F + i * 2.4F));
					Vector3f mouth = m.place("head", d * 0.06F, m.pivot("head")[1] + 0.08F, -0.30F);
					x = lerp(feed, x, lerp(up2, d * 0.16F, mouth.x));
					y = lerp(feed, y, lerp(up2, 0.10F, mouth.y));
					z = lerp(feed, z, lerp(up2, sh.z - len * 0.45F, mouth.z));
				}
				if (sweep > 0) { // from far out on one side to the other
					float k2 = smooth((s.actAge - 12) / 16), wide = d < 0 ? lerp(k2, -1.05F, 0.75F) : lerp(k2, -0.6F, 0.9F);
					x = lerp(sweep, x, sh.x + wide * len);
					y = lerp(sweep, y, sh.y - len * (d < 0 ? 0.42F : 0.30F));
					z = lerp(sweep, z, sh.z - len * (0.85F - 0.35F * Math.abs(wide)));
				}
				if (grab > 0 && d < 0) {
					float[] g = Grip.at(false, s.actAge);
					x = lerp(grab, x, -g[0]);
					y = lerp(grab, y, g[1]);
					z = lerp(grab, z, -g[2]);
				}
				if (kneel > 0) { // holding itself up
					x = lerp(kneel, x, d * 0.42F * L);
					y = lerp(kneel, y, d > 0 ? 0.55F * L : 0.05F);
					z = lerp(kneel, z, d > 0 ? -0.36F * L : -0.52F * L);
				}
				w = call * 0.8F;
				x = lerp(w, x, sh.x + d * len * 0.55F);
				y = lerp(w, y, sh.y - len * 0.55F);
				z = lerp(w, z, sh.z + len * 0.30F);
				if (down > 0) { // hands are feet now
					foot(frac(s.phase + b.beat[1 - i] + 0.08F), 0.62F, Math.min(stride * 0.30F, len * 0.42F) * go, b.lift * 0.55F * go, at);
					float hold = 1 - Math.max(wind, hit) * (lead ? 0.9F : 0);
					x = lerp(down * hold, x, sh.x * 0.6F + d * len * 0.34F);
					y = lerp(down * hold, y, 0.05F + at[1]);
					z = lerp(down * hold, z, sh.z - len * 0.34F - at[0]);
				}
				m.reach(u, f, tip, x, y, z, 1, 0, d * (0.25F + 0.9F * down));
			}
		}
		// the head stays level and looks where it wants to
		float back = -(pitch + breathe) * lerp(down, 0.72F, 0.92F), ny = -s.headYaw * PI / 180 * (1 - 0.4F * feed), np = -s.headPitch * PI / 180;
		float tilt = listen * 0.38F * (Math.sin(Math.floor(t / 19)) > 0 ? 1 : -1) + sniff * 0.10F * sin(t * 1.1F);
		m.turn("neck", back * 0.45F + np * 0.4F - feed * 0.35F + reel * 0.35F + call * 0.30F, ny * 0.45F, -roll * 0.5F + tilt * 0.3F);
		m.turn("head", back * 0.55F + np * 0.6F - feed * 0.35F - sniff * 0.12F * Math.abs(sin(t * 0.9F)) + call * 0.45F + wind * 0.12F, ny * 0.55F, -roll * 0.5F + tilt);
	}

	// ---------------------------------------------------------------- on four, or six

	private static void four(CreatureMesh m, Creature c, Shape b, BeastMotion s, float run, float t, float[] root) {
		float L = b.hip, go = s.moving, gallop = smooth((run - 0.45F) / 0.35F);
		float wind = s.act == BeastMotion.WINDUP ? smooth(s.actAge / 7) : 0, hit = s.act == BeastMotion.STRIKE ? swell(s.actAge, 2.5F, 1.5F, 7) : 0;
		float reel = s.act == BeastMotion.STAGGER ? swell(s.actAge, 2, 2, 12) : 0, feed = s.act == BeastMotion.FEED ? smooth(s.actAge / 14) : 0;
		float sniff = s.act == BeastMotion.SNIFF ? swell(s.actAge, 8, 26, 10) : 0, listen = s.act == BeastMotion.LISTEN ? swell(s.actAge, 4, 40, 12) : 0, call = s.act == BeastMotion.CALL ? swell(s.actAge, 7, 22, 10) : 0;
		float rise = s.act == BeastMotion.EMERGE ? 1 - smooth((s.actAge - 12) / 26) : 0, pound = s.act == BeastMotion.POUND ? Math.max(0, sin(s.actAge * 0.42F)) : 0;
		float duty = lerp(run, b.duty, 0.34F), stride = b.stride * (0.75F + 1.1F * run), half = Math.min(stride * duty / 2, b.reach * 0.62F) * go, cycle = s.phase * 2 * PI;
		float crouch = Math.max(Math.max(s.crouch, feed * 0.6F), wind);
		float flex = gallop * go * sin(cycle + 0.9F), bob = go * L * lerp(gallop, 0.020F * cos(cycle * 2), 0.085F * sin(cycle + 2.3F));
		float drop = L * (0.05F + 0.06F * run * go + 0.30F * crouch), breathe = sin(s.breath * 2 * PI) * (0.012F + 0.03F * s.tired);
		float slope = (s.foot[0] + s.foot[1] - s.foot[2] - s.foot[3]) * 0.5F, nose = slope * 0.8F + 0.10F * flex + 0.16F * wind - 0.20F * hit - reel * 0.25F + rise * 0.9F + pound * 0.35F + call * 0.10F;
		m.move("body", s.lean * 0.10F * L, bob - drop + (s.foot[0] + s.foot[1] + s.foot[2] + s.foot[3]) * 0.25F, wind * 0.22F * L - hit * 0.30F * L);
		m.turn("body", nose, 0.06F * go * sin(cycle) * (1 - gallop) - s.spin * 0.012F, s.lean * 0.8F + reel * 0.3F);
		m.turn("chest", -0.20F * flex + breathe - 0.10F * crouch, -0.09F * go * sin(cycle) * (1 - gallop) + s.spin * 0.022F, s.lean * 0.3F);
		float[] at = new float[2];
		float fwd = s.speed < 1e-3F ? 1 : Math.max(-1, Math.min(1, s.forward / s.speed)), across = s.speed < 1e-3F ? 0 : Math.max(-1, Math.min(1, s.side / s.speed));
		for (int i = 0; i < b.legs.length; i++) {
			float[] tip = m.tip(b.legs[i][1], true);
			int d = tip[0] >= 0 ? 1 : -1;
			float beat = b.beat[i] + (b.gallop[i] - b.beat[i]) * gallop;
			foot(frac(s.phase + beat), duty, half, b.lift * (0.35F + 0.65F * run) * go, at);
			float x = tip[0] * lerp(run * go, 1, 0.72F) - across * at[0] + s.lean * 0.10F * L + crouch * d * 0.08F, y = tip[1] + at[1] + s.foot[Math.min(i, 7)], z = tip[2] - fwd * at[0];
			boolean front = i < 2;
			if (front) {
				float claw = i == (s.seed + (int) (s.phase * 2)) % 2 ? 1 : 0.35F;
				y += (hit * 0.75F * claw + pound * 0.9F + rise * 1.1F) * L;
				z -= (hit * 0.85F * claw + pound * 0.45F + rise * 0.25F) * L - wind * 0.12F * L;
			}
			m.reach(b.legs[i][0], b.legs[i][1], tip, x, y, z, front ? 1 : -1, 0, 0);
		}
		float ny = -s.headYaw * PI / 180, np = -s.headPitch * PI / 180, tilt = listen * 0.4F * (Math.sin(Math.floor(t / 19)) > 0 ? 1 : -1);
		m.turn("neck", -nose * 0.5F + np * 0.4F - (feed * 0.75F + sniff * 0.45F + crouch * 0.12F) + hit * 0.25F + call * 0.55F, ny * 0.45F + s.spin * 0.02F, tilt * 0.3F - s.lean * 0.4F);
		m.turn("head", -nose * 0.5F + np * 0.6F - (feed * 0.35F + 0.12F * feed * sin(t * 0.5F)) + 0.10F * flex - sniff * 0.10F * Math.abs(sin(t * 0.9F)) + call * 0.35F, ny * 0.55F, tilt - s.lean * 0.4F);
	}

	// ---------------------------------------------------------------- on as many as it has

	private static void many(CreatureMesh m, Creature c, Shape b, BeastMotion s, float run, float t, float[] root) {
		boolean wagon = b.build == Build.WAGON;
		float L = b.hip, go = s.moving, duty = b.duty, stride = b.stride * (0.75F + 1.1F * run), half = Math.min(stride * duty / 2, b.reach * 0.45F) * go;
		float wind = s.act == BeastMotion.WINDUP ? smooth(s.actAge / 7) : 0, hit = s.act == BeastMotion.STRIKE ? swell(s.actAge, 2.5F, 1.5F, 7) : 0, reel = s.act == BeastMotion.STAGGER ? swell(s.actAge, 2, 2, 12) : 0;
		float feed = s.act == BeastMotion.FEED ? smooth(s.actAge / 14) : 0, listen = s.act == BeastMotion.LISTEN ? swell(s.actAge, 4, 40, 12) : 0, rise = s.act == BeastMotion.EMERGE ? 1 - smooth((s.actAge - 12) / 26) : 0;
		float breathe = sin(s.breath * 2 * PI) * (0.015F + 0.03F * s.tired), cycle = s.phase * 2 * PI;
		boolean giant = wagon && b.tall > 6;
		float pound = giant && s.act == BeastMotion.POUND ? Math.max(0, sin(s.actAge * 0.20F)) : 0, sweep = giant && s.act == BeastMotion.SWEEP ? swell(s.actAge, 14, 14, 16) : 0, kneel = giant && s.act == BeastMotion.KNEEL ? swell(s.actAge, 20, 116, 34) : 0, grab = giant && s.act == BeastMotion.GRAB ? swell(s.actAge, 10, Grip.OVER - 26, 16) : 0, slam = giant && s.act == BeastMotion.STOMP ? (s.actAge < 16 ? smooth(s.actAge / 16) : s.actAge < 20 ? 1 - (s.actAge - 16) / 4 : 0) : 0;
		float drop = giant ? L * (0.05F + 0.42F * kneel) : wagon ? 0 : L * (0.04F + 0.30F * Math.max(s.crouch, Math.max(wind, feed * 0.5F)));
		float mean = 0;
		for (int i = 0; i < Math.min(4, b.legs.length); i++) mean += s.foot[i] / Math.min(4, b.legs.length);
		// a wagon is dragged: it lurches whenever an arm pulls
		float pull = wagon ? go * Math.max(0, sin(cycle * 2)) : 0;
		m.move("body", go * 0.02F * sin(cycle), mean - drop + go * 0.02F * cos(cycle * 2), hit * -0.25F * L + pull * -0.05F);
		m.turn("body", 0.18F * wind - 0.16F * hit - 0.2F * reel + pull * (giant ? 0.07F : 0.035F) + rise * 0.6F + 0.22F * pound + 0.30F * slam + 0.10F * sweep - 0.10F * kneel, wagon ? 0.03F * go * sin(cycle) : 0, s.lean * 0.6F + reel * 0.2F + (wagon ? 0.02F * go * sin(cycle) : 0));
		m.turn("chest", breathe - 0.10F * hit, wagon ? -s.headYaw * PI / 180 * 0.6F : 0, 0);
		float[] at = new float[2];
		float fwd = s.speed < 1e-3F ? 1 : Math.max(-1, Math.min(1, s.forward / s.speed)), across = s.speed < 1e-3F ? 0 : Math.max(-1, Math.min(1, s.side / s.speed));
		for (int i = 0; i < b.legs.length; i++) {
			float[] tip = m.tip(b.legs[i][1], true);
			int d = tip[0] >= 0 ? 1 : -1;
			foot(frac(s.phase + b.beat[i]), duty, half * (wagon && i > 1 ? 0.5F : 1), b.lift * (0.4F + 0.6F * run) * go, at);
			float twitch = c == Creature.HOLLOW_SWARM && go < 0.3F && (int) (t / 7 + i * 5) % 23 == 0 ? 0.10F * Math.abs(sin(t * 2.6F)) : 0;
			float x = tip[0] * (1 + 0.10F * s.crouch) - across * at[0], y = tip[1] + at[1] + twitch + s.foot[Math.min(i, 7)], z = tip[2] - fwd * at[0];
			if (i < 2) {
				y += (wind * 0.55F + hit * 0.25F + rise * 1.0F) * L;
				z -= (hit * 0.75F + rise * 0.3F) * L;
				if (giant) {
					y += (pound * 0.55F + slam * 1.0F) * L * (i == 0 ? 1 : 0.8F);
					z -= (pound * 0.35F + slam * 0.10F) * L;
					if (sweep > 0 && d < 0) {
						float k2 = smooth((s.actAge - 12) / 16);
						x = lerp(sweep, x, lerp(k2, -1.5F, 0.7F) * L);
						y += sweep * 0.30F * L;
						z = lerp(sweep, z, -(1.15F - 0.25F * Math.abs(lerp(k2, -1, 1))) * L);
					}
					if (grab > 0 && d < 0) {
						float[] g = Grip.at(true, s.actAge);
						x = lerp(grab, x, -g[0]);
						y = lerp(grab, y, g[1]);
						z = lerp(grab, z, -g[2]);
					}
					if (kneel > 0) x = lerp(kneel, x, tip[0] * 1.25F);
				}
			}
			m.reach(b.legs[i][0], b.legs[i][1], tip, x, y, z, 0, 0, d);
		}
		float ny = -s.headYaw * PI / 180, np = -s.headPitch * PI / 180, tilt = listen * 0.4F * (Math.sin(Math.floor(t / 19)) > 0 ? 1 : -1);
		m.turn("neck", np * 0.4F - feed * 0.5F, wagon ? ny * 0.2F : ny * 0.45F, tilt * 0.3F);
		m.turn("head", np * 0.6F - feed * 0.35F, wagon ? ny * 0.2F : ny * 0.55F, tilt);
	}

	// ---------------------------------------------------------------- what only one of them does

	private static void accents(CreatureMesh m, Creature c, BeastMotion s, float run, float t) {
		float talk = s.speaking ? 0.5F + 0.5F * sin(t * 1.9F) * sin(t * 0.83F + 1) : 0, hunt = s.hunting, bite = s.act == BeastMotion.STRIKE ? swell(s.actAge, 2, 1, 5) : 0, call = s.act == BeastMotion.CALL ? swell(s.actAge, 7, 22, 10) : 0;
		float calm = (1 - s.moving) * (1 - hunt), feed = s.act == BeastMotion.FEED ? 1 : 0;
		m.turn("head", -talk * 0.10F, 0, talk * 0.07F * sin(t * 2.7F));
		switch (c) {
			case PALE_WITNESS -> m.turn("head", 0, 0, calm * smooth(frac(t / 170) * 1.15F) * 0.5F);
			case HOLLOW_SWARM -> {
				m.turn("jaw", -(0.10F + 0.10F * Math.abs(sin(t * 0.35F)) + talk * 0.5F + bite * 0.6F + call * 0.5F + feed * 0.3F * Math.abs(sin(t * 0.5F))), 0, 0);
				m.turn("abdomen", 0.08F * sin(t * 0.19F) + 0.06F * run, 0.05F * sin(t * 0.13F) - s.spin * 0.02F, 0);
			}
			case THE_MAW -> {
				float open = 0.05F + 0.03F * sin(s.breath * 2 * PI) + talk * 0.6F + hunt * (0.16F + 0.14F * run) + bite * 0.8F + call * 0.7F + feed * 0.35F * Math.abs(sin(t * 0.45F)) + (s.act == BeastMotion.WINDUP ? 0.5F * smooth(s.actAge / 7) : 0);
				m.turn("jaw_l", 0, -open, 0);
				m.turn("jaw_r", 0, open, 0);
			}
			case THE_CHOIR -> {
				float scream = s.speaking ? sin(t * 1.7F) * 0.05F : 0;
				m.turn("chest", scream, scream * 0.6F, 0.04F * sin(t * 0.05F) + scream);
				for (int d = -1; d <= 1; d += 2) {
					String n = d > 0 ? "_l" : "_r";
					m.turn("arm" + n, 0.2F + 0.15F * sin(t * 0.06F + d) + talk * 0.5F + bite * 1.3F, 0, d * (0.08F + talk * 0.25F));
					m.turn("fore" + n, 0.3F + 0.4F * bite, 0, 0);
				}
			}
			case THE_STITCHER -> { // the other pair never stops sewing
				float sew = sin(t * 0.32F);
				m.turn("armb_l", 0.45F + 0.20F * sew + bite * 0.9F, 0, -0.10F);
				m.turn("armb_r", 0.45F - 0.20F * sew + bite * 0.9F, 0, 0.10F);
				m.turn("foreb_l", 0.45F + 0.3F * sin(t * 0.32F + 1), 0, 0);
				m.turn("foreb_r", 0.45F - 0.3F * sin(t * 0.32F + 1), 0, 0);
			}
			case THE_MOURNER -> {
				if (hunt < 0.5F && s.act == 0 && s.crawl < 0.1F) { // hands over its face
					float cry = 0.05F * sin(t * 0.9F) * Math.max(0, sin(t * 0.08F));
					m.turn("chest", -0.20F + cry, 0, 0);
					m.turn("head", -0.25F, 0, 0);
					float[] tl = m.tip("fore_l", false), tr = m.tip("fore_r", false);
					Vector3f f = m.place("head", 0.07F, 2.10F, -0.24F), g = m.place("head", -0.07F, 2.10F, -0.24F);
					m.reach("arm_l", "fore_l", tl, f.x, f.y, f.z, 1, 0, 0);
					m.reach("arm_r", "fore_r", tr, g.x, g.y, g.z, 1, 0, 0);
				}
			}
			case THE_USHER -> {
				if (s.act == 0 && s.crawl < 0.1F && run < 0.5F) { // one hand always out, showing the way
					float[] tl = m.tip("fore_l", false);
					Vector3f sh = m.place("chest", 0.23F, 2.3F, 0);
					m.reach("arm_l", "fore_l", tl, sh.x + 0.55F, sh.y - 0.35F + 0.02F * sin(t * 0.06F), sh.z - 0.45F, 1, 0, 0.3F);
				}
				m.turn("head", 0, 0, 0.18F * calm);
			}
			case THE_KENNEL -> { // none of the others agree with it
				for (int i = 2; i <= 4; i++) {
					float snap = (int) (t / 5 + i * 3) % 9 == 0 ? 0.28F * sin(t * 1.9F) * hunt : 0;
					m.turn("head" + i, 0.14F * sin(t * (0.09F + i * 0.02F) + i) + snap + talk * 0.3F + bite * 0.4F, 0.20F * sin(t * 0.06F + i * 2), 0.12F * sin(t * 0.08F + i));
				}
			}
			case THE_TENANT -> {
				m.turn("jaw", talk * 0.4F + bite * 0.6F, 0, 0);
				if ((int) (t / 5) % 23 == 0) m.turn("head", 0, 0.18F * sin(t * 2.2F), 0.2F * sin(t * 2.2F));
			}
			case THE_UNDERSTUDY -> m.turn("head", 0, 0, 0.10F + hunt * 0.35F);
			case THE_WIDOW_MACHINE -> m.turn("gun", 0.06F * sin(t * 0.04F) - s.headPitch * PI / 180 * 0.5F, 0, 0);
			default -> { }
		}
	}

	/** What the giants carry around with them. */
	private static void colossal(CreatureMesh m, Shape b, BeastMotion s, float run, float t) {
		float blow = s.act == BeastMotion.STAGGER || s.act == BeastMotion.KNEEL ? (float) Math.exp(-s.actAge * 0.03F) : 0;
		m.turn("bell", (0.10F * s.moving + 0.03F + 0.6F * blow) * sin(s.moving > 0.2F ? s.phase * 4 * PI : t * 0.11F), 0, (0.06F * s.moving + 0.5F * blow) * sin(t * 0.13F + 1));
		float open = 0.05F + 0.04F * sin(s.breath * 2 * PI) + (s.act == BeastMotion.CALL ? 0.55F * swell(s.actAge, 10, 34, 14) : 0) + (s.act == BeastMotion.GRAB ? 0.35F * swell(s.actAge, Grip.UP, 20, 14) : 0) + (s.speaking ? 0.2F : 0);
		m.turn("jaw", -open, 0, 0);
		if (s.act == BeastMotion.GRAB) m.turn("head", s.actAge > Grip.UP - 6 ? 0.12F : -0.18F, 0.22F, 0);
	}

	// ---------------------------------------------------------------- the end of it

	/** It goes down the way something that heavy goes down: knees first, then the rest of it, and it does not stop at once. */
	private static void dead(CreatureMesh m, Creature c, Shape b, BeastMotion s, float[] root) {
		float a = b.tall > 6 ? s.actAge / 2.3F : s.actAge, knees = smooth(a / 9), over = Math.min(1, Math.max(0, a - 5) / 13), fall = over * over;
		float bounce = a > 18 ? 0.05F * (float) Math.exp(-(a - 18) * 0.22F) * Math.abs(sin((a - 18) * 0.5F)) : 0, limp = smooth((a - 8) / 14), twitch = a > 24 && a < 110 ? 0.05F * sin(a * 1.9F) * (float) Math.exp(-(a - 24) * 0.05F) : 0;
		int d = s.seed % 2 == 0 ? 1 : -1;
		boolean back = s.seed % 3 == 0;
		if (b.build == Build.TWO) {
			float L = b.hip, sink = knees * (1 - fall) * 0.42F * L;
			m.move("body", 0, -sink, 0);
			m.turn("body", (back ? 0.25F : -0.45F) * knees * (1 - fall * 0.7F), 0, 0);
			m.turn("chest", (back ? 0.10F : -0.22F) * limp, 0.18F * d * limp, 0.10F * d * limp);
			for (int i = 0; i < 2; i++) {
				int e = i == 0 ? 1 : -1;
				float[] tip = m.tip(LEGS[i][1], true);
				m.move(LEGS[i][0], 0, -sink, 0);
				m.reach(LEGS[i][0], LEGS[i][1], tip, tip[0] * (1 + 0.9F * limp) + e * 0.12F * limp, tip[1] + limp * (i == 0 ? 0.30F : 0.05F) * L, tip[2] + (back ? -0.10F : 0.22F) * knees * L * (1 - fall) + limp * (i == 0 ? -0.24F : 0.02F) * L, -1, 0, e * 0.5F * limp);
				boolean sleeve = c == Creature.THE_QUIET; // sewn to the rest of it
				m.turn(ARMS[i][0], limp * (back ? -0.06F : 0.06F) + twitch, 0, e * limp * (sleeve ? 0.10F : (i == 0) == (d > 0) ? 2.2F : 0.65F));
				m.turn(ARMS[i][1], 0, 0, e * limp * (sleeve ? 0 : 0.5F));
			}
			m.turn("neck", limp * (back ? 0.20F : -0.05F), 0, 0.25F * d * limp);
			m.turn("head", limp * (back ? 0.25F : 0.10F) + twitch, 0.55F * d * limp, 0.20F * d * limp);
			root[3] = (back ? 1 : -1) * (fall * PI / 2 - bounce);
			root[5] = smooth((a - 6) / 10);
			root[2] = (back ? -1 : 1) * fall * L * 0.55F;
		} else {
			float L = b.hip;
			root[4] = d * (fall * (b.build == Build.FOUR ? 1.38F : 0.35F) - bounce);
			root[1] = -knees * L * (b.build == Build.FOUR ? 0.10F : 0.62F);
			root[5] = smooth((a - 6) / 10);
			root[0] = b.build == Build.FOUR ? d * fall * L * 0.55F : 0;
			for (String[] l : b.legs) {
				float[] tip = m.tip(l[1], true);
				int e = tip[0] >= 0 ? 1 : -1;
				float up = b.build == Build.FOUR ? 0 : knees * 0.62F * L;
				m.reach(l[0], l[1], tip, tip[0] * (1 + 0.25F * limp) + e * 0.08F * limp, tip[1] + up + limp * 0.16F * L + twitch, tip[2] * (1 + 0.18F * limp) - limp * 0.10F * L, 0, 0, e);
			}
			m.turn("neck", -0.30F * limp, 0.2F * d * limp, 0);
			m.turn("head", -0.35F * limp + twitch, 0.25F * d * limp, 0.3F * d * limp);
			if (c == Creature.THE_MAW) {
				m.turn("jaw_l", 0, -0.35F * limp, 0);
				m.turn("jaw_r", 0, 0.30F * limp, 0);
			}
		}
	}
}
