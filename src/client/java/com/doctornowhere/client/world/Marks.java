package com.doctornowhere.client.world;

import com.doctornowhere.DoctorNowhereMod;
import com.doctornowhere.config.DnConfig;
import com.google.gson.JsonArray;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** Footprints and everything else left on the ground, drawn flat on top of it. */
public final class Marks {
	private static final Identifier TEXTURE = DoctorNowhereMod.id("textures/entity/tracks.png");
	/** Half of how wide and how long each kind is, in the order the server counts them. */
	private static final float[] WIDE = {0.17F, 0.42F, 0.30F, 0.22F, 0.32F, 0.26F, 0.34F, 0.36F}, LONG = {0.17F, 0.42F, 0.30F, 0.46F, 0.46F, 0.26F, 0.36F, 0.36F};
	private static final int MAX = 2600;

	private static final class One {
		float x, y, z, sin, cos;
		int kind, strength, light = -1;
		long born;
	}

	private static final List<One> ALL = new ArrayList<>();

	private Marks() {}

	public static void clear() {
		ALL.clear();
	}

	public static int count() {
		return ALL.size();
	}

	public static void add(JsonArray a) {
		var w = MinecraftClient.getInstance().world;
		if (w == null) return;
		for (int i = 0; i + 5 < a.size(); i += 6) {
			One m = new One();
			m.x = a.get(i).getAsInt() / 32F;
			m.y = a.get(i + 1).getAsInt() / 64F;
			m.z = a.get(i + 2).getAsInt() / 32F;
			float yaw = a.get(i + 3).getAsInt() * MathHelper.RADIANS_PER_DEGREE;
			m.sin = MathHelper.sin(yaw);
			m.cos = MathHelper.cos(yaw);
			int k = a.get(i + 4).getAsInt();
			m.kind = k & 7;
			m.strength = k >> 4;
			m.born = w.getTime() - a.get(i + 5).getAsInt();
			ALL.add(m);
		}
		while (ALL.size() > MAX) ALL.remove(0);
	}

	/** Twice a second: what has faded or been left behind goes, and light is looked up again. */
	public static void tick(MinecraftClient mc) {
		if (mc.world == null || mc.player == null || mc.player.age % 10 != 0) return;
		if (mc.world.getRegistryKey() != World.OVERWORLD) return;
		long now = mc.world.getTime();
		boolean rain = mc.world.isRaining();
		for (Iterator<One> it = ALL.iterator(); it.hasNext(); ) {
			One m = it.next();
			if (rain) m.born -= 20; // washed away three times as fast
			double dx = m.x - mc.player.getX(), dz = m.z - mc.player.getZ();
			if (now - m.born > com.doctornowhere.war.Tracks.LIFE || dx * dx + dz * dz > 110 * 110) it.remove();
			else if (m.light < 0 || (m.hashCode() & 7) == (mc.player.age / 10 & 7)) m.light = WorldRenderer.getLightmapCoordinates(mc.world, BlockPos.ofFloored(m.x, m.y + 0.3, m.z));
		}
	}

	public static void draw(WorldRenderContext c) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (ALL.isEmpty() || mc.world == null || mc.world.getRegistryKey() != World.OVERWORLD || !DnConfig.get().war.tracks) return;
		Vec3d eye = c.worldState().cameraRenderState.pos;
		long now = mc.world.getTime();
		double reach = DnConfig.get().graphics.preset.equals("low") ? 24 : 52;
		List<One> near = new ArrayList<>();
		for (One m : ALL) if (m.light >= 0 && (m.x - eye.x) * (m.x - eye.x) + (m.z - eye.z) * (m.z - eye.z) < reach * reach && Math.abs(m.y - eye.y) < 40) near.add(m);
		if (near.isEmpty()) return;
		c.commandQueue().submitCustom(c.matrices(), RenderLayers.entityTranslucent(TEXTURE), (entry, to) -> {
			for (One m : near) one(m, entry, to, eye, now, reach);
		});
	}

	private static void one(One m, MatrixStack.Entry e, VertexConsumer to, Vec3d eye, long now, double reach) {
		float x = (float) (m.x - eye.x), y = (float) (m.y - eye.y), z = (float) (m.z - eye.z), d = MathHelper.sqrt(x * x + z * z);
		float left = 1 - (float) (now - m.born) / com.doctornowhere.war.Tracks.LIFE, a = Math.min(1, left * 2.2F) * Math.min(1, (float) (reach - d) / 10F) * (0.25F + m.strength / 135F);
		int c = (int) (255 * MathHelper.clamp(a, 0, 1)) << 24 | (m.kind == 5 || m.kind == 6 ? 0xFFFFFF : m.strength == 90 ? 0x8E8478 : 0x18120E); // mud is dark, so prints in it shine a little
		if (c >>> 24 < 6) return;
		y += 0.012F + d * 0.0011F; // clear of the ground, more so from far away
		float w = WIDE[m.kind], l = LONG[m.kind], u = m.kind / 8F;
		corner(e, to, x, y, z, m, -w, -l, c, u, 1);
		corner(e, to, x, y, z, m, w, -l, c, u + 0.125F, 1);
		corner(e, to, x, y, z, m, w, l, c, u + 0.125F, 0);
		corner(e, to, x, y, z, m, -w, l, c, u, 0);
	}

	/** Forward is the way whatever made it was going. */
	private static void corner(MatrixStack.Entry e, VertexConsumer to, float x, float y, float z, One m, float side, float front, int c, float u, float v) {
		to.vertex(e, x - m.sin * front - m.cos * side, y, z + m.cos * front - m.sin * side).color(c).texture(u, v).overlay(OverlayTexture.DEFAULT_UV).light(m.light).normal(e, 0, 1, 0);
	}
}
