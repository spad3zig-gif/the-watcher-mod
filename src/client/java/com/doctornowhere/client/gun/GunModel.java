package com.doctornowhere.client.gun;

import com.doctornowhere.DoctorNowhereMod;
import com.doctornowhere.client.model.CreatureMesh;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** A gun, a hand or something to fit to a gun, as tools/guns.py has shaped it: metres, the barrel along -z, 0,0,0 in the hand. */
public final class GunModel {
	private static final Map<String, GunModel> ALL = new HashMap<>();
	private static final GunModel NONE = new GunModel();

	public final CreatureMesh mesh;
	/** The same with a tenth of the faces, for in the hands of others. */
	public final CreatureMesh far;
	/** Hands and what is fitted never bend. */
	private float[] still;
	public final Identifier texture;
	/** Where the line of sight is, how far the eye is from the rear sight, and how much the bolt travels. */
	public final float sight, sightX, rear, eye, back;
	public final Vector3f muzzle, port, left, right;
	public final String hold;
	public final boolean leftGrip, scope, stock;

	private GunModel() {
		mesh = far = null;
		texture = null;
		sight = sightX = rear = eye = back = 0;
		muzzle = port = left = right = new Vector3f();
		hold = "";
		leftGrip = scope = stock = false;
	}

	private GunModel(String name, JsonObject o) {
		mesh = CreatureMesh.load("guns/" + name);
		far = GunModel.class.getResource("/assets/doctor_nowhere/meshes/guns/far/" + name + ".bin") == null ? mesh : CreatureMesh.load("guns/far/" + name);
		texture = DoctorNowhereMod.id("textures/entity/guns/" + name + ".png");
		sight = number(o, "sight", 8) / 100;
		sightX = number(o, "sightx", 0) / 100;
		rear = number(o, "rear", 2) / 100;
		eye = number(o, "eye", 20) / 100;
		back = number(o, "back", 2) / 100;
		muzzle = point(o, "muzzle");
		port = point(o, "port");
		left = point(o, "left");
		right = point(o, "right");
		hold = o.has("hold") ? o.get("hold").getAsString() : "";
		leftGrip = o.has("leftgrip");
		scope = o.has("scope");
		stock = o.has("right") && !leftGrip;
	}

	private static float number(JsonObject o, String k, float or) {
		return o.has(k) ? o.get(k).getAsFloat() : or;
	}

	private static Vector3f point(JsonObject o, String k) {
		if (!o.has(k)) return new Vector3f();
		JsonArray a = o.getAsJsonArray(k);
		return new Vector3f(a.get(0).getAsFloat() / 100, a.get(1).getAsFloat() / 100, a.get(2).getAsFloat() / 100);
	}

	/** @return null when there is no such model, and then the game draws the item the way it always has */
	@Nullable
	public static GunModel of(String name) {
		GunModel m = ALL.computeIfAbsent(name, n -> {
			try (var in = GunModel.class.getResourceAsStream("/assets/doctor_nowhere/meshes/guns/" + n + ".json")) {
				return in == null ? NONE : new GunModel(n, JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject());
			} catch (Exception e) {
				DoctorNowhereMod.LOGGER.error("The gun {} could not be read", n, e);
				return NONE;
			}
		});
		return m == NONE ? null : m;
	}

	public void draw(MatrixStack matrices, OrderedRenderCommandQueue queue, int light, long hidden, int color) {
		float[] bent = mesh.bend();
		queue.submitCustom(matrices, RenderLayers.entityCutoutNoCull(texture), (entry, to) -> mesh.draw(bent, 0, hidden, entry, to, color, light, OverlayTexture.DEFAULT_UV));
	}

	/** What never changes its shape. */
	public void drawStill(MatrixStack matrices, OrderedRenderCommandQueue queue, int light) {
		float[] bent = still();
		queue.submitCustom(matrices, RenderLayers.entityCutoutNoCull(texture), (entry, to) -> mesh.draw(bent, 0, 0, entry, to, 0xFFFFFFFF, light, OverlayTexture.DEFAULT_UV));
	}

	/** In somebody else's hands. */
	public void drawFar(MatrixStack matrices, OrderedRenderCommandQueue queue, int light, boolean magazine) {
		far.rest();
		float[] bent = far.bend(far.shape(0));
		long hidden = magazine ? 0 : far.mask("mag");
		queue.submitCustom(matrices, RenderLayers.entityCutoutNoCull(texture), (entry, to) -> far.draw(bent, 0, hidden, entry, to, 0xFFFFFFFF, light, OverlayTexture.DEFAULT_UV));
	}

	private float[] still() {
		if (still == null) {
			mesh.rest();
			still = mesh.bend();
		}
		return still;
	}

	/** A hand, with the sleeve in the colour of whatever its owner wears. */
	public void drawHand(MatrixStack matrices, OrderedRenderCommandQueue queue, int light, int sleeve) {
		float[] bent = still();
		long s = mesh.mask("sleeve");
		queue.submitCustom(matrices, RenderLayers.entityCutoutNoCull(texture), (entry, to) -> {
			mesh.draw(bent, 0, s, entry, to, 0xFFFFFFFF, light, OverlayTexture.DEFAULT_UV);
			mesh.draw(bent, 0, ~s, entry, to, sleeve, light, OverlayTexture.DEFAULT_UV);
		});
	}
}
