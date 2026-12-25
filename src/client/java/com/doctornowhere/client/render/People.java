package com.doctornowhere.client.render;

import com.doctornowhere.DoctorNowhereMod;
import com.doctornowhere.client.model.CreatureMesh;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.war.Faction;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;

/** Everybody's bodies and heads, made of blocks; only the monsters are sculpted. Which two make a person follows from their side, their job and the face they were born with. */
public final class People {
	private static final Map<String, Part> PARTS = new HashMap<>();
	private static final Identifier STUMP = DoctorNowhereMod.id("textures/entity/people/stump.png");
	/** On the model, _l is the side of the right hand: it is seen from the front. */
	public static final String RIGHT = "_l", LEFT = "_r";

	public static final class Part {
		final CreatureMesh mesh;
		final Identifier texture;
		private final String name;
		private final Map<String, Identifier> faces = new HashMap<>();

		Part(String name) {
			this.name = name;
			mesh = CreatureMesh.load("people/" + name);
			texture = DoctorNowhereMod.id("textures/entity/people/" + name + ".png");
		}

		/** The same head with something going on in it, or as it always is when nothing would show, as under a gas mask. */
		Identifier face(String what) {
			return what.isEmpty() ? texture : faces.computeIfAbsent(what, w -> {
				Identifier i = DoctorNowhereMod.id("textures/entity/people/" + name + "_" + w + ".png");
				return net.minecraft.client.MinecraftClient.getInstance().getResourceManager().getResource(i).isPresent() ? i : texture;
			});
		}
	}

	private static final String[] FEELINGS = {"", "happy", "angry", "scared", "hurt", "sad", "tired", ""};

	/** Which face to put on: how they feel, whether they are saying something, and now and then a blink. */
	static String face(int feel, boolean talk, float t) {
		int k = (int) t;
		boolean open = talk && (k * 7 / 16 * 5 + k / 11) % 3 != 0;
		if (feel != SoldierEntity.SCARED && feel != SoldierEntity.HURT && k % 93 < 3) return "blink";
		String f = FEELINGS[feel & 7];
		return open ? f.isEmpty() ? "open" : f + "_open" : f;
	}

	private People() {}

	static CreatureMesh meshOf(String name) {
		return part(name, false).mesh;
	}

	public static CreatureMesh bodyOf(SoldierRenderState s) {
		return meshOf(body(s.faction, s.role, s.look));
	}

	public static CreatureMesh headOf(SoldierRenderState s) {
		return meshOf(head(s.faction, s.role, s.look));
	}

	public static Part part(String name, boolean far) {
		return PARTS.computeIfAbsent(name, Part::new); // made of blocks: the same body does for near and far
	}

	public static String body(Faction f, SoldierEntity.Role r, int look) {
		boolean woman = look % 2 == 1;
		return "body_" + switch (r) {
			case CIVILIAN, REFUGEE, FAKE, HITCHHIKER -> f == Faction.FORSAKEN || f == Faction.HEARTHLESS && look % 3 == 0 ? f.look().id : woman ? look % 4 == 1 ? "civ_b" : "civ_d" : look % 6 == 0 ? "civ_c" : look % 6 == 2 ? "civ_d" : "civ_a";
			case TRADER -> f == Faction.FORSAKEN ? f.look().id : "civ_c";
			case OFFICIAL -> f == Faction.FORSAKEN ? f.look().id : "official";
			case DOCTOR -> "doctor";
			case PRISONER -> "prisoner";
			default -> f.look().id;
		};
	}

	public static String head(Faction f, SoldierEntity.Role r, int look) {
		String face = (look % 2 == 1 ? "f" : "m") + look / 2 % 4;
		return "head_" + switch (r) {
			case REGULAR, ELITE, MEDIC, SNIPER, GUNNER -> f.look().id;
			case OFFICER -> f == Faction.FORSAKEN || f == Faction.HOLLOW_CROWN || f == Faction.GLASS_EYE ? f.look().id : "officer";
			case MILITIA -> f == Faction.FORSAKEN || f == Faction.HEARTHLESS || f == Faction.COLLECTORS ? f.look().id : look % 3 == 0 ? f.look().id : face;
			case FAKE -> "wrong";
			case PRISONER -> look % 3 == 0 ? "sack" : face;
			case CIVILIAN, TRADER, OFFICIAL -> f == Faction.FORSAKEN || f == Faction.HEARTHLESS && look % 3 == 0 ? f.look().id : face;
			default -> face;
		};
	}

	/** What is missing, as bones of the body. The head is a mesh of its own. */
	static long hidden(CreatureMesh m, int limbs) {
		long h = 0;
		if ((limbs & SoldierEntity.RIGHT_ARM) != 0) h |= m.mask("arm" + RIGHT, "fore" + RIGHT, "hand" + RIGHT);
		if ((limbs & SoldierEntity.LEFT_ARM) != 0) h |= m.mask("arm" + LEFT, "fore" + LEFT, "hand" + LEFT);
		if ((limbs & SoldierEntity.RIGHT_LEG) != 0) h |= m.mask("leg" + RIGHT, "shin" + RIGHT);
		if ((limbs & SoldierEntity.LEFT_LEG) != 0) h |= m.mask("leg" + LEFT, "shin" + LEFT);
		return h;
	}

	private static net.minecraft.client.render.RenderLayer layer(Identifier texture, int color) {
		return color >>> 24 == 255 ? RenderLayers.entityCutoutNoCull(texture) : RenderLayers.entityTranslucent(texture);
	}

	/** Something over what they have on, bent the way they are. */
	static void wear(Part what, Part body, int limbs, float small, MatrixStack matrices, OrderedRenderCommandQueue queue, int light, int overlay, int color) {
		what.mesh.copy(body.mesh);
		CreatureMesh.Shape s = what.mesh.shape(small);
		if (s.count(0, small) == 0) return;
		float[] b = what.mesh.bend(s);
		long hidden = hidden(what.mesh, limbs);
		queue.submitCustom(matrices, layer(what.texture, color), (entry, to) -> what.mesh.draw(s, b, 0, hidden, small, entry, to, color, light, overlay));
	}

	/** Both halves of somebody, already posed (the pose is on the body). Returns where the right hand ended up. */
	static Matrix4f draw(Part body, Part head, String face, int limbs, float small, MatrixStack matrices, OrderedRenderCommandQueue queue, int light, int overlay, int color) {
		head.mesh.copy(body.mesh);
		CreatureMesh.Shape s = body.mesh.shape(small);
		float[] b = body.mesh.bend(s);
		long hidden = hidden(body.mesh, limbs);
		queue.submitCustom(matrices, layer(body.texture, color), (entry, to) -> body.mesh.draw(s, b, 0, hidden, small, entry, to, color, light, overlay));
		if ((limbs & SoldierEntity.HEAD) == 0) {
			CreatureMesh.Shape o = head.mesh.shape(small);
			float[] h = head.mesh.bend(o);
			queue.submitCustom(matrices, layer(head.face(small > 0.06F ? "" : face), color), (entry, to) -> head.mesh.draw(o, h, 0, 0, small, entry, to, color, light, overlay));
		}
		if (limbs != 0) {
			Matrix4f chest = body.mesh.at("chest"), hip = body.mesh.at("body"), neck = body.mesh.at("neck");
			boolean soft = DnConfig.get().accessibility.lessGore;
			int red = soft ? 0xFF3A2A28 : 0xFFFFFFFF;
			queue.submitCustom(matrices, RenderLayers.entityCutoutNoCull(STUMP), (entry, to) -> {
				if ((limbs & SoldierEntity.HEAD) != 0) block(entry, to, neck, 0, 1.36F, 0, 0.10F, 0.045F, 0.09F, light, red);
				if ((limbs & SoldierEntity.RIGHT_ARM) != 0) block(entry, to, chest, 0.25F, 1.25F, 0, 0.045F, 0.085F, 0.085F, light, red);
				if ((limbs & SoldierEntity.LEFT_ARM) != 0) block(entry, to, chest, -0.25F, 1.25F, 0, 0.045F, 0.085F, 0.085F, light, red);
				if ((limbs & SoldierEntity.RIGHT_LEG) != 0) block(entry, to, hip, 0.1125F, 0.65F, 0, 0.09F, 0.05F, 0.09F, light, red);
				if ((limbs & SoldierEntity.LEFT_LEG) != 0) block(entry, to, hip, -0.1125F, 0.65F, 0, 0.09F, 0.05F, 0.09F, light, red);
			});
		}
		return body.mesh.at("hand" + RIGHT);
	}

	private static final int[][] SIDES = {{0, 0, -1}, {0, 0, 1}, {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}};

	/** A red block where something used to go on. */
	static void block(MatrixStack.Entry entry, VertexConsumer to, Matrix4f at, float x, float y, float z, float w, float h, float d, int light, int color) {
		Vector3f p = new Vector3f();
		for (int[] n : SIDES) for (int k = 0; k < 4; k++) {
			float a = k == 0 || k == 3 ? -1 : 1, b = k < 2 ? 1 : -1, px = n[0] != 0 ? n[0] : a, py = n[1] != 0 ? n[1] : b, pz = n[2] != 0 ? n[2] : n[0] != 0 ? a : b;
			at.transformPosition(p.set(x + px * w, y + py * h, z + pz * d));
			to.vertex(entry, p.x, p.y, p.z).color(color).texture((a + 1) / 2, (1 - b) / 2).overlay(net.minecraft.client.render.OverlayTexture.DEFAULT_UV).light(light).normal(entry, n[0], n[1], n[2]);
		}
	}

	static boolean far(double squaredDistance) {
		double d = DnConfig.get().graphics.detailDistance;
		return squaredDistance > d * d;
	}
}
