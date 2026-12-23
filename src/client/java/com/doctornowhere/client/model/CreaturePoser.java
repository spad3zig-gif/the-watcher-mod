package com.doctornowhere.client.model;

import com.doctornowhere.client.render.CreatureRenderState;
import com.doctornowhere.entity.Creature;
import net.minecraft.util.math.MathHelper;

/** Procedural movement for every creature. */
public final class CreaturePoser {
	private CreaturePoser() {}

	private static float sin(float v) {
		return MathHelper.sin(v);
	}

	public static void pose(CreatureMesh m, Creature c, CreatureRenderState s) {
		m.rest();
		float t = s.age + s.offset, walk = s.limbSwingAnimationProgress, amount = Math.min(1, s.limbSwingAmplitude);
		float yaw = -s.relativeHeadYaw * MathHelper.RADIANS_PER_DEGREE, pitch = -s.pitch * MathHelper.RADIANS_PER_DEGREE, appear = 1 - s.fade;
		float talk = s.speaking ? 0.5F + 0.5F * sin(t * 1.9F) * sin(t * 0.83F + 1) : 0;
		float hunt = s.hunting ? 1 : 0;
		m.turn("neck", pitch * 0.4F, yaw * 0.4F, 0);
		m.turn("head", pitch * 0.6F - talk * 0.10F, yaw * 0.6F, talk * 0.07F * sin(t * 2.7F));
		switch (c) {
			case PALE_WITNESS -> {
				// The head tips a little further every few seconds, then snaps upright.
				float tip = (t % 170) / 170F;
				m.turn("head", 0, 0, tip < 0.95F ? tip * 0.55F : (1 - tip) * 11F);
				m.turn("chest", sin(t * 0.03F) * 0.02F, 0, 0);
				arms(m, hunt * 1.35F + appear, 0.06F + hunt * 0.15F, -hunt * 0.5F, t, 0.02F);
				fingers(m, t, 0.12F);
				stride(m, walk * 0.6F, amount * 0.35F, 0);
			}
			case HOLLOW_SWARM -> {
				m.move("body", 0, sin(t * 0.35F) * 0.02F - appear * 0.5F, 0);
				m.turn("jaw", 0.15F * sin(t * 0.7F) - talk * 0.5F, 0, 0);
				m.turn("abdomen", 0.10F * sin(t * 0.19F), 0.07F * sin(t * 0.13F), 0);
				for (int i = 0; i < 3; i++) {
					for (int side = -1; side <= 1; side += 2) {
						String n = side > 0 ? "_l" : "_r";
						float phase = walk * 1.7F + i * 2.1F + (side > 0 ? 0 : MathHelper.PI), lift = Math.max(0, MathHelper.cos(phase)) * amount;
						float twitch = (int) (t / 7 + i * 5 + side * 3) % 23 == 0 ? 0.13F * sin(t * 2.6F) : 0;
						m.turn("leg" + i + n, 0, side * sin(phase) * 0.45F * amount, side * (lift * 0.45F + twitch));
						m.turn("leg" + i + "b" + n, 0, 0, -side * lift * 0.4F);
					}
				}
			}
			case THE_REMNANT -> {
				m.move("body", 0, 0.03F * sin(t * 0.04F), 0);
				m.turn("body", -appear * 0.6F, 0, 0.03F * sin(t * 0.031F));
				m.turn("head", -0.22F, 0, 0.05F * sin(t * 0.05F));
				arms(m, 0.05F, 0.02F, 0.12F, t, 0.03F);
				stride(m, walk * 0.8F, amount * 0.6F, 0.1F);
			}
			case SKYBOUND -> {
				m.turn("body", 0.025F * sin(t * 0.021F), 0, 0.035F * sin(t * 0.028F));
				m.turn("neck", 0.05F * sin(t * 0.033F), 0, 0.09F * sin(t * 0.024F));
				arms(m, 0.05F + hunt * 0.6F, 0.05F, 0.10F, t, 0.05F);
				fingers(m, t, 0.2F);
				stride(m, walk * 0.34F, amount * 0.75F, 0.25F);
			}
			case DAYSTAR -> {
				float shiver = (int) (t / 9) % 11 == 0 ? sin(t * 2.4F) * 0.09F : 0;
				m.turn("head", 0, shiver, shiver);
				arms(m, appear * 1.2F, 0.10F + 0.08F * sin(t * 0.04F) + appear * 0.8F, 0, t, 0.02F);
				fingers(m, t, 0.1F);
				stride(m, walk * 0.7F, amount * 0.5F, 0.1F);
			}
			case THE_MAW -> {
				float open = 0.06F + 0.05F * sin(t * 0.2F) + talk * 0.75F + hunt * (0.42F + 0.2F * sin(t * 0.55F));
				m.turn("jaw_l", 0, -open, 0);
				m.turn("jaw_r", 0, open, 0);
				m.turn("body", 0, 0.08F * sin(walk * 1.1F) * amount, 0);
				m.move("body", 0, -0.06F * hunt + 0.07F * amount * Math.abs(sin(walk * 1.1F)), 0);
				m.turn("neck", 0.1F * sin(t * 0.11F), 0.1F * sin(t * 0.07F), 0);
				if ((int) (t / 6) % 17 == 0) m.turn("head", 0, 0, 0.35F * sin(t * 1.6F));
				for (int side = -1; side <= 1; side += 2) {
					String n = side > 0 ? "_l" : "_r";
					float a = walk * 1.15F + (side > 0 ? 0 : MathHelper.PI);
					m.turn("arm" + n, sin(a) * 0.75F * amount, 0, 0);
					m.turn("fore" + n, Math.max(0, MathHelper.cos(a)) * 0.55F * amount, 0, 0);
					m.turn("leg" + n, -sin(a) * 0.65F * amount, 0, 0);
					m.turn("shin" + n, -Math.max(0, -MathHelper.cos(a)) * 0.6F * amount, 0, 0);
				}
			}
			case THE_CHOIR -> {
				float breath = sin(t * 0.09F), scream = s.speaking ? sin(t * 1.7F) * 0.05F : 0;
				m.turn("chest", 0.03F * breath + scream, scream * 0.6F, 0.05F * sin(t * 0.05F) + scream);
				m.move("chest", 0, 0.02F * breath, 0);
				arms(m, 0.25F + 0.2F * sin(t * 0.06F) + talk * 0.5F, 0.08F + talk * 0.25F, 0.3F, t, 0.09F);
				for (int i = 0; i < 7; i++) {
					float a = walk * 1.5F + i * 2.4F, angle = MathHelper.TAU * (i + 0.5F) / 7;
					float lift = Math.max(0, sin(a)) * amount, sway = MathHelper.cos(a) * 0.3F * amount;
					m.turn("limb" + i, -MathHelper.cos(angle) * lift * 0.4F + sway, 0, sin(angle) * lift * 0.4F);
				}
			}
			case THE_STITCHER -> {
				float sew = sin(t * 0.32F), reach = hunt;
				m.turn("head", 0, 0, 0.14F * sin(t * 0.05F) + ((int) (t / 5) % 23 == 0 ? 0.35F * sin(t * 2.1F) : 0));
				m.turn("chest", -0.10F - 0.12F * hunt, 0, 0.03F * sin(t * 0.04F));
				arms(m, 0.35F + reach * 0.7F + talk * 0.3F, 0.05F, 0.35F, t, 0.05F);
				// the upper pair never stops sewing
				m.turn("armb_l", 0.45F + 0.22F * sew + reach * 0.5F, 0, -0.10F);
				m.turn("armb_r", 0.45F - 0.22F * sew + reach * 0.5F, 0, 0.10F);
				m.turn("foreb_l", 0.45F + 0.3F * sin(t * 0.32F + 1), 0, 0);
				m.turn("foreb_r", 0.45F - 0.3F * sin(t * 0.32F + 1), 0, 0);
				stride(m, walk * 0.8F, amount * 0.7F, 0.1F);
			}
			case THE_MOURNER -> {
				// hands over its face, shoulders shaking, until it is not
				float cry = (1 - hunt) * (0.05F * sin(t * 0.9F) * Math.max(0, sin(t * 0.08F)) + 0.02F * sin(t * 0.07F));
				m.turn("chest", (1 - hunt) * -0.22F + cry, 0, 0);
				m.turn("head", (1 - hunt) * -0.30F + hunt * 0.25F, 0, hunt * 0.25F * sin(t * 1.7F));
				m.turn("neck", -pitch * 0.4F * (1 - hunt), -yaw * 0.4F * (1 - hunt), 0); // it does not turn to you: the hands stay where they are
				m.turn("head", -(pitch * 0.6F - talk * 0.10F) * (1 - hunt), -yaw * 0.6F * (1 - hunt), 0);
				// {arm x, y, z, forearm x, y, z}: solved so that the palms land on the face, and so that the arms reach out
				float[] a = hunt > 0 ? new float[]{1.38F, 0.64F, 0.07F, 0.37F, -0.15F, -0.33F} : new float[]{-0.20F, 2.59F, 0.85F, 3.40F, -2.22F, -0.36F};
				float claw = hunt * 0.12F * sin(t * 0.9F);
				m.turn("arm_l", a[0] + claw, a[1], a[2]);
				m.turn("arm_r", a[0] - claw, -a[1], -a[2]);
				m.turn("fore_l", a[3], a[4], a[5]);
				m.turn("fore_r", a[3], -a[4], -a[5]);
				m.move("body", 0, hunt * 0.05F * sin(t * 0.8F), 0);
			}
			case THE_USHER -> { // one hand always out, showing you the way
				m.turn("body", 0, 0, 0.02F * sin(t * 0.03F));
				m.turn("head", 0, 0, 0.22F + 0.05F * sin(t * 0.05F));
				m.turn("chest", -0.06F - 0.05F * sin(t * 0.04F), 0, 0);
				m.turn("arm_l", 0.55F, 0, 0.75F + 0.04F * sin(t * 0.06F));
				m.turn("fore_l", 0.55F, 0, 0.35F);
				m.turn("arm_r", 0.12F + 0.02F * sin(t * 0.05F), 0, 0.04F);
				fingers(m, t, 0.06F);
				stride(m, walk * 0.5F, amount * 0.3F, 0);
			}
			case THE_KENNEL -> {
				float run = walk * 1.5F;
				m.move("body", 0, 0.05F * amount * Math.abs(sin(run)), 0);
				m.turn("body", 0.04F * sin(run) * amount, 0, 0.02F * sin(t * 0.09F));
				m.turn("neck", 0.12F * sin(t * 0.13F) + hunt * 0.1F, 0.12F * sin(t * 0.07F), 0);
				// none of the others agree with it
				for (int i = 2; i <= 4; i++) {
					float snap = (int) (t / 5 + i * 3) % 9 == 0 ? 0.35F * sin(t * 1.9F) : 0;
					m.turn("head" + i, 0.22F * sin(t * (0.11F + i * 0.02F) + i) + snap + talk * 0.3F, 0.25F * sin(t * 0.08F + i * 2), 0.15F * sin(t * 0.1F + i));
				}
				int k = 0;
				for (String leg : new String[]{"arm", "mid", "leg"}) for (int side = -1; side <= 1; side += 2, k++) {
					String n = side > 0 ? "_l" : "_r";
					float a = run + (k % 2 == 0 ? 0 : MathHelper.PI) + k * 0.35F;
					m.turn(leg + n, sin(a) * 0.7F * amount, 0, 0);
					m.turn((leg.equals("arm") ? "fore" : leg.equals("mid") ? "midb" : "shin") + n, Math.max(0, MathHelper.cos(a)) * (leg.equals("arm") ? 0.7F : -0.7F) * amount, 0, 0);
				}
			}
			case THE_UNDERSTUDY -> { // a person walking, as somebody would describe it
				float hitch = (int) (t / 4) % 27 == 0 ? 0.25F * sin(t * 2.4F) : 0;
				m.turn("head", 0, 0, 0.10F + hitch + hunt * 0.45F);
				m.turn("chest", -0.08F * hunt, 0, 0);
				arms(m, hunt * 1.35F + 0.05F, 0.03F + hunt * 0.12F, 0.05F, t, 0.01F);
				fingers(m, t, 0.04F + hunt * 0.3F);
				stride(m, walk * 0.75F, amount * 0.85F, 0.85F);
				if (s.sneaking) m.turn("body", -0.45F, 0, 0);
			}
			case THE_WIDOW_MACHINE -> {
				float shake = amount * 0.012F * sin(t * 2.3F);
				m.turn("body", shake, 0, shake * 0.7F);
				m.turn("chest", 0, yaw * 0.6F + 0.05F * sin(t * 0.03F), 0);
				m.turn("neck", -0.12F * hunt + 0.05F * sin(t * 0.06F), 0, 0.06F * sin(t * 0.05F));
				m.turn("head", talk * 0.25F, 0, 0.15F * sin(t * 0.045F) + ((int) (t / 6) % 21 == 0 ? 0.3F * sin(t * 2F) : 0));
				m.turn("gun", 0.10F * sin(t * 0.04F) + pitch * 0.5F, 0, 0);
				for (int side = -1; side <= 1; side += 2) { // they pull it along
					String n = side > 0 ? "_l" : "_r";
					float a = walk * 0.9F + (side > 0 ? 0 : MathHelper.PI);
					m.turn("arm" + n, sin(a) * 0.4F * amount + hunt * 0.25F, side * 0.15F * MathHelper.cos(a) * amount, side * (0.1F * Math.max(0, MathHelper.cos(a)) * amount + 0.03F * sin(t * 0.07F)));
					m.turn("fore" + n, -Math.max(0, MathHelper.cos(a)) * 0.35F * amount, 0, 0);
					m.turn("leg" + n, -sin(a) * 0.3F * amount, 0, 0);
				}
			}
			case THE_QUIET -> { // almost nothing about it moves
				m.turn("head", 0, 0, 0.05F * sin(t * 0.02F));
				arms(m, hunt * 1.25F, 0.03F + hunt * 0.1F, hunt * 0.25F, t, 0.008F);
				m.move("body", 0, 0.01F * sin(t * 0.04F), 0);
			}
			case THE_TENANT -> {
				float twitch = (int) (t / 5) % 19 == 0 ? 0.3F * sin(t * 2.2F) : 0;
				m.turn("head", 0, twitch * 0.5F, 0.12F * sin(t * 0.06F) + twitch);
				m.turn("body", -0.18F * hunt, 0, 0);
				arms(m, hunt * 1.5F + 0.04F * sin(t * 0.05F), 0.05F + hunt * 0.25F, -0.25F * hunt, t, 0.02F);
				fingers(m, t, 0.12F + hunt * 0.35F);
				stride(m, walk * 0.95F, amount * 0.95F, 0.35F);
			}
		}
	}

	private static void arms(CreatureMesh m, float forward, float out, float elbow, float t, float sway) {
		m.turn("arm_l", forward + sway * sin(t * 0.05F), 0, out);
		m.turn("arm_r", forward + sway * sin(t * 0.043F + 2), 0, -out);
		m.turn("fore_l", elbow, 0, 0);
		m.turn("fore_r", elbow, 0, 0);
	}

	private static void fingers(CreatureMesh m, float t, float amount) {
		m.turn("hand_l", amount * sin(t * 0.13F), 0, amount * 0.6F * sin(t * 0.09F));
		m.turn("hand_r", amount * sin(t * 0.11F + 1), 0, -amount * 0.6F * sin(t * 0.1F));
	}

	private static void stride(CreatureMesh m, float phase, float amount, float armSwing) {
		for (int side = 0; side < 2; side++) {
			String n = side == 0 ? "_l" : "_r";
			float p = phase + side * MathHelper.PI;
			m.turn("leg" + n, MathHelper.cos(p) * amount, 0, 0);
			m.turn("shin" + n, -Math.max(0, -sin(p)) * amount * 1.1F, 0, 0);
			m.turn("arm" + n, -MathHelper.cos(p) * amount * armSwing, 0, 0);
		}
	}
}
