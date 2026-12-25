package com.doctornowhere.client.world;

import com.doctornowhere.DoctorNowhereMod;
import com.doctornowhere.client.render.Lens;
import com.doctornowhere.config.DnConfig;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;

/** Smoke that stands over a town where there is fighting, in the true direction, however far away it is. */
public final class Smokes {
	private static final Identifier TEXTURE = DoctorNowhereMod.id("textures/entity/smoke_column.png");
	private static final int LIFE = 20 * 200, RISE = 20 * 14, PARTS = 14;

	private static final class One {
		double x, z;
		float base = 62;
		long born, last;
		int seed;
	}

	private static final List<One> ALL = new ArrayList<>();
	private static float flash, flashX, flashZ;

	private Smokes() {}

	public static void clear() {
		ALL.clear();
		flash = 0;
	}

	public static int count() {
		return ALL.size();
	}

	/** Fighting over there. More of it keeps the smoke going. */
	public static void over(double x, double z) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null) return;
		long now = mc.world.getTime();
		for (One o : ALL) if (Math.hypot(o.x - x, o.z - z) < 90) {
			o.last = now;
			return;
		}
		One o = new One();
		o.x = x;
		o.z = z;
		o.born = o.last = now;
		o.seed = (int) x * 31 + (int) z;
		ALL.add(o);
		if (ALL.size() > 6) ALL.remove(0);
	}

	/** Light on the sky from something that has just gone off that way. */
	public static void flash(double dx, double dz) {
		double l = Math.max(1e-3, Math.hypot(dx, dz));
		flashX = (float) (dx / l);
		flashZ = (float) (dz / l);
		flash = Math.min(1.3F, flash + 0.8F);
	}

	/** Which way there is light on the horizon, how much of it is a flash and how much is fire. For the shader. */
	public static float[] light(float tick) {
		if (flash > 0.02F) return new float[]{flashX, flashZ, flash * (1 - 0.3F * tick), 0.4F};
		MinecraftClient mc = MinecraftClient.getInstance();
		One o = ALL.isEmpty() ? null : ALL.get(ALL.size() - 1);
		if (o == null || mc.world == null || mc.player == null || !DnConfig.get().graphics.columns) return new float[4];
		double dx = o.x - mc.player.getX(), dz = o.z - mc.player.getZ(), l = Math.max(1, Math.hypot(dx, dz));
		return new float[]{(float) (dx / l), (float) (dz / l), 0, strength(o, mc.world.getTime()) * (0.75F + 0.15F * MathHelper.sin(mc.player.age * 0.31F) + 0.1F * MathHelper.sin(mc.player.age * 0.77F))};
	}

	private static float strength(One o, long now) {
		return MathHelper.clamp((now - o.born) / (float) RISE, 0, 1) * MathHelper.clamp((LIFE - (now - o.last)) / (LIFE * 0.35F), 0, 1);
	}

	public static void tick(MinecraftClient mc) {
		flash = flash < 0.02F ? 0 : flash * 0.7F;
		if (mc.world == null || mc.player == null || ALL.isEmpty() || mc.player.age % 20 != 0) return;
		long now = mc.world.getTime();
		ALL.removeIf(o -> now - o.last > LIFE || now < o.born);
		for (One o : ALL) if (mc.world.isChunkLoaded((int) o.x >> 4, (int) o.z >> 4)) o.base = mc.world.getTopY(Heightmap.Type.MOTION_BLOCKING, (int) o.x, (int) o.z);
	}

	public static void draw(WorldRenderContext c) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (ALL.isEmpty() || mc.world == null || mc.world.getRegistryKey() != World.OVERWORLD || !DnConfig.get().graphics.columns || ClientWar.sight() < 120) return;
		Vec3d eye = c.worldState().cameraRenderState.pos;
		long now = mc.world.getTime();
		float tick = mc.getRenderTickCounter().getTickProgress(false), day = Lens.day(mc.world);
		double edge = mc.options.getClampedViewDistance() * 16 * 0.86;
		c.commandQueue().submitCustom(c.matrices(), RenderLayers.beaconBeam(TEXTURE, true), (entry, to) -> {
			for (One o : ALL) column(o, entry, to, eye, now + tick, strength(o, now), day, edge);
		});
	}

	/** Beyond the edge of what is loaded it is drawn at the edge and smaller, which looks the same from here. */
	private static void column(One o, MatrixStack.Entry e, VertexConsumer to, Vec3d eye, float t, float strong, float day, double edge) {
		double dx = o.x - eye.x, dz = o.z - eye.z, far = Math.hypot(dx, dz);
		if (far < 70 || strong < 0.02F) return;
		float k = (float) Math.min(1, edge / far), sx = (float) (-dz / far), sz = (float) (dx / far), x0 = (float) dx * k, z0 = (float) dz * k, y0 = (float) (o.base - 6 - eye.y) * k;
		float grown = MathHelper.clamp((t - o.born) / (RISE * 1.6F), 0.15F, 1), tall = (188 + Math.floorMod(o.seed, 40)) * grown, blow = 74 * grown, drift = MathHelper.sin(t * 0.0009F + o.seed) * 7;
		float near = MathHelper.clamp(((float) far - 70) / 60, 0, 1);
		for (int i = 0; i < PARTS; i++) {
			float a = i / (float) PARTS, b = (i + 1) / (float) PARTS;
			for (int s = 0; s < 4; s++) {
				float h = s < 2 ? a : b, side = s == 0 || s == 3 ? -1 : 1;
				float wide = (8 + 46 * (float) Math.pow(h, 1.25) + 2.4F * MathHelper.sin(h * 9 + t * 0.006F + o.seed)) * k, over = ((float) Math.pow(h, 1.7) * blow + drift * h) * k;
				// lit from below by what is burning, from above by whatever sky there is
				float sky = 0.045F + 0.40F * day + 0.10F * day * h, fire = (float) Math.exp(-h * 9) * (0.55F - 0.35F * day) * (0.85F + 0.15F * MathHelper.sin(t * 0.23F + h * 5));
				int red = channel(sky * 0.93F + fire), green = channel(sky * 0.88F + fire * 0.42F), blue = channel(sky * 0.85F + fire * 0.12F);
				float alpha = strong * near * 0.80F * Math.min(1, h * 7 + 0.35F) * (float) Math.pow(1 - h, 0.75);
				float x = x0 + sx * side * wide + 0.8F * over, y = y0 + h * tall * k, z = z0 + sz * side * wide + 0.6F * over;
				to.vertex(e, x, y, z).color((int) (255 * MathHelper.clamp(alpha, 0, 1)) << 24 | red << 16 | green << 8 | blue).texture((side + 1) / 2, -h * 1.6F + t * 0.0016F + Math.floorMod(o.seed, 7) * 0.13F)
						.overlay(OverlayTexture.DEFAULT_UV).light(15728880).normal(e, 0, 1, 0);
			}
		}
	}

	private static int channel(float v) {
		return (int) (255 * MathHelper.clamp(v, 0, 1));
	}
}
