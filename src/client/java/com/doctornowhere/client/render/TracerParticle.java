package com.doctornowhere.client.render;

import net.minecraft.client.particle.BillboardParticle;
import net.minecraft.client.particle.BillboardParticleSubmittable;
import net.minecraft.client.render.Camera;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.Vec3d;

/** A bullet you can see go by: a short bright line that starts with a flash and stops where the bullet did. */
public class TracerParticle extends BillboardParticle {
	private static final double SPEED = 6.5;
	private final double sx, sy, sz, px, py, pz, step, length;
	private final int pellets;
	private boolean arrived;

	/** The velocity is the whole way from the gun to where it lands. */
	public TracerParticle(ClientWorld w, double x, double y, double z, double wx, double wy, double wz, Sprite sprite) {
		super(w, x, y, z, sprite);
		double len = Math.max(0.1, Math.sqrt(wx * wx + wy * wy + wz * wz));
		px = wx / len;
		py = wy / len;
		pz = wz / len;
		sx = x;
		sy = y;
		sz = z;
		step = Math.min(SPEED, len);
		maxAge = Math.max(2, (int) Math.ceil(len / SPEED) + 1);
		collidesWithWorld = false;
		velocityX = velocityY = velocityZ = 0;
		scale = 0.05F;
		length = len;
		var kind = com.doctornowhere.client.world.Holes.fired(w, x, y, z);
		pellets = kind == null ? 1 : kind.pellets;
		com.doctornowhere.client.world.Dolls.shot(w, new Vec3d(sx + px * len, sy + py * len, sz + pz * len), new Vec3d(px, py, pz), kind);
	}

	@Override
	public void tick() {
		lastX = x;
		lastY = y;
		lastZ = z;
		if (!arrived && (age + 1) * step >= length) {
			arrived = true;
			com.doctornowhere.client.world.Holes.hit(world, new Vec3d(sx + px * length, sy + py * length, sz + pz * length), new Vec3d(px, py, pz), length, pellets);
			com.doctornowhere.client.world.Dolls.arrived(new Vec3d(sx + px * length, sy + py * length, sz + pz * length), new Vec3d(px, py, pz));
		}
		if (++age >= maxAge) {
			markDead();
			return;
		}
		setPos(x + px * step, y + py * step, z + pz * step);
	}

	@Override
	public void render(BillboardParticleSubmittable to, Camera camera, float tick) {
		Vec3d c = camera.getCameraPos();
		var q = new org.joml.Quaternionf(camera.getRotation());
		double d = (age + tick) * step;
		float was = scale;
		if (age == 0) { // the flash itself
			scale = 0.24F * (1 - tick * 0.5F);
			alpha = 0.95F;
			renderVertex(to, q, (float) (sx - c.x), (float) (sy - c.y), (float) (sz - c.z), tick);
		}
		scale = was;
		double far = Math.min(1, Math.max(0, new Vec3d(sx + px * d, sy + py * d, sz + pz * d).distanceTo(c) / 40));
		for (int i = 0; i < 9; i++) {
			double at = d - i * (0.16 + far * 0.2);
			if (at < 0) break;
			alpha = 0.95F * (1 - i / 9F);
			scale = was * (float) (1 + far * 1.4) * (1 - i * 0.07F);
			renderVertex(to, q, (float) (sx + px * at - c.x), (float) (sy + py * at - c.y), (float) (sz + pz * at - c.z), tick);
		}
		scale = was;
		alpha = 1;
	}

	@Override
	protected int getBrightness(float tint) {
		return 15728880;
	}

	@Override
	protected RenderType getRenderType() {
		return RenderType.PARTICLE_ATLAS_TRANSLUCENT;
	}
}
