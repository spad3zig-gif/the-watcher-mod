package com.doctornowhere.client.world;

import com.doctornowhere.DoctorNowhereMod;
import com.doctornowhere.client.render.LandPainter;
import com.doctornowhere.client.render.LandPainter.In;
import com.doctornowhere.client.render.LandPainter.Out;
import com.doctornowhere.config.DnConfig;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;

import java.nio.ByteBuffer;
import java.util.Base64;
import java.util.concurrent.CompletableFuture;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/** What this player has been told about the ground, and the drawing of it. Drawn away from the game's own thread, and kept until something new is learned. */
public final class ClientLand {
	private ClientLand() {}

	private static final int N = LandPainter.N, ALL = LandPainter.ALL;
	public static final Identifier NEAR = DoctorNowhereMod.id("war_land"), FAR = DoctorNowhereMod.id("war_land_small"), NOW = DoctorNowhereMod.id("war_map_now"), BEFORE = DoctorNowhereMod.id("war_map_before");
	private static byte[] high = new byte[ALL * ALL / 4], kind = new byte[ALL * ALL];
	private static boolean[] have = new boolean[LandPainter.SIDE * LandPainter.SIDE];
	private static int version, wanted, drawn = -1;
	private static boolean busy;
	private static long began;
	/** The drawing as it is on the sheet: the corner, and how many blocks it covers. */
	public static double x0, z0, wide, tall;
	public static boolean ready;

	public static void clear() {
		high = new byte[ALL * ALL / 4];
		kind = new byte[ALL * ALL];
		have = new boolean[LandPainter.SIDE * LandPainter.SIDE];
		version++;
		wanted++;
		drawn = -1;
		if (ready) for (Identifier id : new Identifier[]{NEAR, FAR, NOW, BEFORE}) MinecraftClient.getInstance().getTextureManager().destroyTexture(id);
		ready = false;
	}

	public static int pieces() {
		int n = 0;
		for (boolean b : have) if (b) n++;
		return n;
	}

	/** One more piece of country, from the server. */
	public static void tile(JsonObject o) {
		int t = o.get("t").getAsInt();
		if (t < 0 || t >= have.length) return;
		byte[] d = new byte[N * N + N * N / 4];
		Inflater in = new Inflater();
		try {
			in.setInput(Base64.getDecoder().decode(o.get("d").getAsString()));
			int n = 0, r;
			while (n < d.length && (r = in.inflate(d, n, d.length - n)) > 0) n += r;
			if (n < d.length) return;
		} catch (DataFormatException | IllegalArgumentException e) {
			return;
		} finally {
			in.end();
		}
		int tx = t % LandPainter.SIDE * N, tz = t / LandPainter.SIDE * N, half = N / 2;
		for (int j = 0; j < half; j++) for (int i = 0, v = 0; i < half; i++) high[(tz / 2 + j) * ALL / 2 + tx / 2 + i] = (byte) (v += d[j * half + i]);
		for (int j = 0; j < N; j++) System.arraycopy(d, half * half + j * N, kind, (tz + j) * ALL + tx, N);
		have[t] = true;
		version++;
	}

	/** Has the map drawn again if anything on it is new. Called while it is open; the old drawing stays up until the new one is dry. */
	public static void draw(JsonObject map) {
		JsonArray towns = map.getAsJsonArray("towns");
		int key = version * 31 + towns.hashCode() * 17 + map.get("walked").hashCode() + quality();
		if (busy || key == drawn || ready && System.currentTimeMillis() - began < 1500 || pieces() == 0) return;
		busy = true;
		began = System.currentTimeMillis();
		In in = new In();
		System.arraycopy(high, 0, in.high, 0, high.length);
		System.arraycopy(kind, 0, in.kind, 0, kind.length);
		System.arraycopy(have, 0, in.have, 0, have.length);
		in.pixels = quality();
		int n = towns.size();
		double[] x = new double[n], z = new double[n];
		int[] who = new int[n], was = new int[n];
		int[] radius = {38, 62, 94};
		for (int i = 0; i < n; i++) {
			JsonObject t = towns.get(i).getAsJsonObject();
			x[i] = t.get("x").getAsDouble();
			z[i] = t.get("z").getAsDouble();
			who[i] = t.get("owner").getAsInt();
			was[i] = t.has("was") ? t.get("was").getAsInt() : who[i];
			if (t.get("id").getAsInt() < 0) continue;
			in.known.add(new double[]{x[i], z[i], t.get("seen").getAsBoolean() ? com.doctornowhere.war.Terrain.SEEN : com.doctornowhere.war.Terrain.HEARD});
			in.towns.add(new double[]{x[i], z[i], radius[MathHelper.clamp(t.get("size").getAsInt(), 0, 2)]});
		}
		for (JsonElement r : map.getAsJsonArray("roads")) {
			JsonArray a = r.getAsJsonArray();
			int[] q = new int[a.size() & ~1]; // the odd one at the end says whether it matters
			for (int i = 0; i < q.length; i++) q[i] = a.get(i).getAsInt();
			if (q.length >= 4) (a.size() % 2 == 1 && a.get(a.size() - 1).getAsInt() == 1 ? in.main : in.roads).add(q);
		}
		ByteBuffer b = ByteBuffer.wrap(Base64.getDecoder().decode(map.get("walked").getAsString()));
		in.walked = new long[LandPainter.WALKS * LandPainter.WALKS / 64];
		for (int i = 0; i < in.walked.length && b.remaining() >= 8; i++) in.walked[i] = b.getLong();
		JsonArray sides = map.getAsJsonArray("sides");
		int[] colors = new int[sides.size()];
		for (int i = 0; i < colors.length; i++) colors[i] = sides.get(i).getAsJsonObject().get("color").getAsInt();
		boolean[] keep = new boolean[n];
		int me = -9;
		for (com.doctornowhere.war.Faction f : com.doctornowhere.war.Faction.EVERY) if (f.id.equals(map.get("mine").getAsString())) me = f.ordinal();
		for (int i = 0; i < n; i++) keep[i] = who[i] != was[i] || who[i] == me || who[i] == -2;
		int[] now = LandPainter.calm(x, z, who, keep), before = LandPainter.calm(x, z, was, keep);
		int mine = ++wanted;
		CompletableFuture.supplyAsync(() -> {
			Out o = LandPainter.paint(in);
			if (o == null) return null;
			double step = Math.max(4, Math.max(o.w, o.h) * o.scale / 1024);
			int w = (int) Math.ceil(o.w * o.scale / step), h = (int) Math.ceil(o.h * o.scale / step);
			return new Object[]{o, image(o.pixels, o.w, o.h), image(o.small, o.smallW, o.smallH), image(LandPainter.sides(o, w, h, o.x0, o.z0, step, x, z, now, colors), w, h), image(LandPainter.sides(o, w, h, o.x0, o.z0, step, x, z, before, colors), w, h)};
		}).whenComplete((r, e) -> MinecraftClient.getInstance().execute(() -> {
			busy = false;
			drawn = key;
			if (e != null) DoctorNowhereMod.LOGGER.warn("The map could not be drawn", e);
			if (r == null) return;
			if (mine != wanted) { // it belongs to a world that is gone
				for (int i = 1; i < r.length; i++) ((NativeImage) r[i]).close();
				return;
			}
			Out o = (Out) r[0];
			x0 = o.x0;
			z0 = o.z0;
			wide = o.w * o.scale;
			tall = o.h * o.scale;
			Identifier[] ids = {null, NEAR, FAR, NOW, BEFORE};
			for (int i = 1; i < r.length; i++) MinecraftClient.getInstance().getTextureManager().registerTexture(ids[i], new Sheet(ids[i], (NativeImage) r[i], i > 1));
			ready = true;
			DoctorNowhereMod.LOGGER.debug("The map was drawn in {} ms", System.currentTimeMillis() - began);
		}));
	}

	private static int quality() {
		return switch (DnConfig.get().graphics.preset) {
			case "low" -> 1024;
			case "medium" -> 1536;
			case "ultra" -> 3072;
			default -> 2048;
		};
	}

	private static NativeImage image(int[] p, int w, int h) {
		NativeImage img = new NativeImage(w, h, false);
		for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) img.setColorArgb(i, j, p[j * w + i]);
		return img;
	}

	/** Painted things blend when they are stretched; only the ground up close keeps its pixels. */
	private static final class Sheet extends NativeImageBackedTexture {
		Sheet(Identifier id, NativeImage img, boolean soft) {
			super(id::toString, img);
			if (soft) sampler = RenderSystem.getSamplerCache().get(FilterMode.LINEAR);
		}
	}
}
