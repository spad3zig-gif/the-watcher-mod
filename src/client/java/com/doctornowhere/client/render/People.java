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
import net.minecraft.util.math.MathHelper;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;

/** Everybody's bodies and heads. Which two make a person follows from their side, their job and the face they were born with. */
public final class People {
	private static final Map<String, Part> PARTS = new HashMap<>();
	private static final Identifier STUMP = DoctorNowhereMod.id("textures/entity/people/stump.png");
	/** On the model, _l is the side of the right hand: it is seen from the front. */
	public static final String RIGHT = "_l", LEFT = "_r";

	public static final class Part {
		final CreatureMesh mesh;
		final Identifier texture;

		Part(String name) {
			mesh = CreatureMesh.load("people/" + name);
			texture = DoctorNowhereMod.id("textures/entity/people/" + name + ".png");
		}
	}

	private People() {}

	public static Part part(String name, boolean far) {
		return PARTS.computeIfAbsent(far ? name + "_far" : name, Part::new);
	}

	public static String body(Faction f, SoldierEntity.Role r, int look) {
		boolean woman = look % 2 == 1;
		return "body_" + switch (r) {
			case CIVILIAN, REFUGEE, FAKE, HITCHHIKER -> f == Faction.FORSAKEN || f == Faction.HEARTHLESS && look % 3 == 0 ? f.id : woman ? look % 4 == 1 ? "civ_b" : "civ_d" : look % 6 == 0 ? "civ_c" : look % 6 == 2 ? "civ_d" : "civ_a";
			case TRADER -> f == Faction.FORSAKEN ? f.id : "civ_c";
			case OFFICIAL -> f == Faction.FORSAKEN ? f.id : "official";
			case DOCTOR -> "doctor";
			case PRISONER -> "prisoner";
			default -> f.id;
		};
	}

	public static String head(Faction f, SoldierEntity.Role r, int look) {
		String face = (look % 2 == 1 ? "f" : "m") + look / 2 % 4;
		return "head_" + switch (r) {
			case REGULAR, ELITE, MEDIC, SNIPER, GUNNER -> f.id;
			case OFFICER -> f == Faction.FORSAKEN || f == Faction.HOLLOW_CROWN || f == Faction.GLASS_EYE ? f.id : "officer";
			case MILITIA -> f == Faction.FORSAKEN || f == Faction.HEARTHLESS || f == Faction.COLLECTORS ? f.id : look % 3 == 0 ? f.id : face;
			case FAKE -> "wrong";
			case PRISONER -> look % 3 == 0 ? "sack" : face;
			case CIVILIAN, TRADER, OFFICIAL -> f == Faction.FORSAKEN || f == Faction.HEARTHLESS && look % 3 == 0 ? f.id : face;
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

	/** Both halves of somebody, already posed (the pose is on the body). Returns where the right hand ended up. */
	static Matrix4f draw(Part body, Part head, int limbs, MatrixStack matrices, OrderedRenderCommandQueue queue, int light, int overlay, int color) {
		head.mesh.copy(body.mesh);
		float[] b = body.mesh.bend();
		long hidden = hidden(body.mesh, limbs);
		queue.submitCustom(matrices, layer(body.texture, color), (entry, to) -> body.mesh.draw(b, 0, hidden, entry, to, color, light, overlay));
		if ((limbs & SoldierEntity.HEAD) == 0) {
			float[] h = head.mesh.bend();
			queue.submitCustom(matrices, layer(head.texture, color), (entry, to) -> head.mesh.draw(h, 0, 0, entry, to, color, light, overlay));
		}
		if (limbs != 0) {
			Matrix4f chest = body.mesh.at("chest"), hip = body.mesh.at("body"), neck = body.mesh.at("neck");
			boolean soft = DnConfig.get().accessibility.lessGore;
			int red = soft ? 0xFF3A2A28 : 0xFFFFFFFF;
			queue.submitCustom(matrices, RenderLayers.entityCutoutNoCull(STUMP), (entry, to) -> {
				if ((limbs & SoldierEntity.HEAD) != 0) blob(entry, to, neck, 0, 1.51F, 0, 0.062F, light, red);
				if ((limbs & SoldierEntity.RIGHT_ARM) != 0) blob(entry, to, chest, 0.17F, 1.40F, 0, 0.072F, light, red);
				if ((limbs & SoldierEntity.LEFT_ARM) != 0) blob(entry, to, chest, -0.17F, 1.40F, 0, 0.072F, light, red);
				if ((limbs & SoldierEntity.RIGHT_LEG) != 0) blob(entry, to, hip, 0.085F, 0.86F, 0, 0.082F, light, red);
				if ((limbs & SoldierEntity.LEFT_LEG) != 0) blob(entry, to, hip, -0.085F, 0.86F, 0, 0.082F, light, red);
			});
		}
		return body.mesh.at("hand" + RIGHT);
	}

	/** A small ragged lump where something used to go on. */
	static void blob(MatrixStack.Entry entry, VertexConsumer to, Matrix4f at, float x, float y, float z, float r, int light, int color) {
		int n = 6;
		Vector3f p = new Vector3f();
		for (int i = 0; i < n; i++) for (int j = 0; j < 3; j++) for (int k = 0; k < 4; k++) {
			int a = i + (k == 1 || k == 2 ? 1 : 0), b = j + (k >= 2 ? 1 : 0);
			float u = a / (float) n, v = b / 3F, s = MathHelper.sin(v * MathHelper.PI), ang = u * MathHelper.TAU, ragged = r * (1 + 0.16F * MathHelper.sin(a % n * 2.4F + b * 1.7F));
			float nx = s * MathHelper.cos(ang), ny = MathHelper.cos(v * MathHelper.PI), nz = s * MathHelper.sin(ang);
			at.transformPosition(p.set(x + nx * ragged, y + ny * ragged, z + nz * ragged));
			to.vertex(entry, p.x, p.y, p.z).color(color).texture(u, v).overlay(net.minecraft.client.render.OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, ny, nz);
		}
	}

	static boolean far(double squaredDistance) {
		double d = DnConfig.get().graphics.detailDistance;
		return squaredDistance > d * d;
	}
}
