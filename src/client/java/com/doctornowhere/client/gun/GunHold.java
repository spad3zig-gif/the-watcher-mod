package com.doctornowhere.client.gun;

import com.doctornowhere.item.GunItem;
import com.doctornowhere.item.Loading;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.MathHelper;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;

/**
 * How others see somebody with a gun: at the shoulder when he aims, low across the body when he does not, and the other
 * hand always on it. The arms are put where the gun is, and not the gun where the arms happen to be.
 */
public final class GunHold {
	/** Until when somebody is loading, and since when, in ticks of the world. */
	private static final Map<Integer, long[]> LOADING = new HashMap<>();
	private static final Map<Integer, float[]> EASE = new HashMap<>();

	/** Where the gun is, in the space of the body: the place of the hand, and which way it points. */
	private static final class Held {
		final Vector3f at = new Vector3f();
		final Quaternionf turn = new Quaternionf();
		GunModel model;
		GunItem.Kind kind;
		ItemStack stack = ItemStack.EMPTY;
		float load = -1;
	}

	private static final Map<Integer, Held> NOW = new HashMap<>();

	private GunHold() {}

	public static void loading(int id, int ticks) {
		var w = MinecraftClient.getInstance().world;
		if (w == null) return;
		if (ticks <= 0) LOADING.remove(id);
		else LOADING.put(id, new long[]{w.getTime(), w.getTime() + ticks});
	}

	public static void clear() {
		LOADING.clear();
		NOW.clear();
		EASE.clear();
	}

	private static Vector3f hand(ModelPart arm, float side) {
		return new Vector3f(side / 16F, 9.6F / 16F, -0.4F / 16F).rotate(new Quaternionf().rotationZYX(arm.roll, arm.yaw, arm.pitch)).add(arm.originX / 16F, arm.originY / 16F, arm.originZ / 16F);
	}

	/** Puts an arm so that its hand is there. */
	private static void reach(ModelPart arm, Vector3f to) {
		float x = to.x - arm.originX / 16F, y = to.y - arm.originY / 16F, z = to.z - arm.originZ / 16F;
		arm.roll = 0;
		arm.pitch = (float) -Math.atan2(Math.sqrt(x * x + z * z), y);
		arm.yaw = (float) Math.atan2(-x, -z);
	}

	public static void pose(BipedEntityModel<?> m, PlayerEntityRenderState s) {
		var w = MinecraftClient.getInstance().world;
		if (w == null) return;
		var grip = com.doctornowhere.client.world.Dolls.grip(s.id);
		if (grip != null && w.getEntityById(s.id) instanceof PlayerEntity p) { // one hand is for the body
			float b = s.bodyYaw * net.minecraft.util.math.MathHelper.RADIANS_PER_DEGREE, sin = net.minecraft.util.math.MathHelper.sin(b), cos = net.minecraft.util.math.MathHelper.cos(b);
			double dx = grip.x - p.getX(), dz = grip.z - p.getZ();
			double front = -sin * dx + cos * dz, right = -cos * dx - sin * dz - 0.31, down = p.getY() + (p.isSneaking() ? 1.15 : 1.32) - grip.y;
			double l = Math.max(0.05, Math.sqrt(front * front + right * right + down * down));
			m.rightArm.pitch = (float) Math.acos(net.minecraft.util.math.MathHelper.clamp(down / l, -1, 1));
			m.rightArm.yaw = (float) Math.atan2(-right, -front);
			m.rightArm.roll = 0;
			m.body.pitch += 0.12F;
			NOW.remove(s.id);
			return;
		}
		if (!(w.getEntityById(s.id) instanceof PlayerEntity p) || !(p.getMainHandStack().getItem() instanceof GunItem g)) {
			NOW.remove(s.id);
			return;
		}
		GunModel model = GunModel.of(g.kind.id);
		if (model == null || p.isSleeping() || s.isInPose(net.minecraft.entity.EntityPose.SWIMMING) && !p.isTouchingWater() && false) {
			NOW.remove(s.id);
			return;
		}
		if (NOW.size() > 200) clear();
		Held h = NOW.computeIfAbsent(s.id, k -> new Held());
		h.model = model;
		h.kind = g.kind;
		h.stack = p.getMainHandStack();
		long[] l = LOADING.get(s.id);
		float time = w.getTime() + MinecraftClient.getInstance().getRenderTickCounter().getTickProgress(false);
		h.load = l == null || time > l[1] ? -1 : (time - l[0]) / Math.max(1, l[1] - l[0]);
		// half a second after a shot it is still up
		boolean up = GunItem.aiming(p) || GunItem.resting(p, g.kind);
		float[] e = EASE.computeIfAbsent(s.id, k -> new float[]{0, 0, time});
		float dt = MathHelper.clamp(time - e[2], 0, 4);
		e[2] = time;
		if (up) e[1] = time + 14;
		e[0] += ((up || time < e[1] && !p.isSprinting() ? 1 : 0) - e[0]) * (1 - (float) Math.pow(0.68, dt));
		float a = h.load >= 0 ? Math.min(e[0], 0.25F) : e[0], hy = m.head.yaw, hp = m.head.pitch;
		boolean pistol = model.hold.equals("pistol"), shoulder = model.hold.equals("shoulder");
		float swing = MathHelper.cos(s.limbSwingAnimationProgress * 0.6662F) * Math.min(1, s.limbSwingAmplitude) * (1 - a), breath = MathHelper.sin(s.age * 0.067F) * 0.02F;
		// the hand on the grip
		Vector3f aim = pistol ? new Vector3f(-1.2F, 3.4F, -9.6F) : shoulder ? new Vector3f(-5.4F, 1.2F, -6.4F) : new Vector3f(-3.4F, 2.6F, -6.2F);
		aim.mul(1 / 16F);
		new Quaternionf().rotationYXZ(hy, hp * 0.9F, 0).transform(aim.sub(0, 1 / 16F, 0)).add(0, 1 / 16F, 0);
		Vector3f rest = pistol ? new Vector3f(-2.4F, 8.6F, -6.0F) : shoulder ? new Vector3f(-5.6F, 3.0F, -5.0F) : new Vector3f(-5.6F, 9.2F, -4.4F);
		rest.mul(1 / 16F).add(0.02F * swing, breath * 0.5F + 0.015F * Math.abs(swing), 0);
		h.at.set(rest).lerp(aim, a);
		// which way it points: where he looks, or down and to the left
		Quaternionf there = new Quaternionf().rotationYXZ(hy, hp, 0), low = pistol ? new Quaternionf().rotationYXZ(-0.25F + swing * 0.1F, 0.85F, 0) : shoulder ? new Quaternionf().rotationYXZ(-0.05F, -0.12F, 0) : new Quaternionf().rotationYXZ(-0.78F + swing * 0.12F, 0.42F + breath, 0.10F);
		if (h.load >= 0) low = new Quaternionf().rotationYXZ(-0.40F, 0.05F, -0.25F);
		h.turn.set(low).slerp(there, a);
		reach(m.rightArm, h.at);
		h.at.set(hand(m.rightArm, -1F)); // an arm is only so long
		Vector3f left = pistol ? new Vector3f(-0.02F, -0.05F, 0.01F) : new Vector3f(model.left).add(0, -0.02F, 0);
		if (h.load >= 0) { // down to the pouch and up again
			float d = MathHelper.sin(MathHelper.clamp((h.load - 0.1F) / 0.55F, 0, 1) * MathHelper.PI);
			Vector3f mag = model.mesh.has("mag") ? new Vector3f(0, -0.10F, model.mesh.pivot("mag")[2]) : new Vector3f(0, 0, -0.08F);
			left.lerp(mag, MathHelper.clamp(h.load / 0.1F, 0, 1)).add(0.05F * d, -0.38F * d, 0.05F * d);
		}
		Vector3f to = left.mul(-1.12F, -1.12F, 1.12F).rotate(h.turn).add(h.at);
		if (!pistol || p.getOffHandStack().isEmpty()) reach(m.leftArm, to);
		if (a > 0.5F && !pistol && !shoulder) m.head.roll += 0.10F * (a - 0.5F) * 2; // the cheek on the stock
	}

	/** @return false when it is not somebody we have put a gun in the hands of */
	public static boolean draw(PlayerEntityRenderState s, BipedEntityModel<?> body, MatrixStack matrices, OrderedRenderCommandQueue queue, int light) {
		Held h = NOW.get(s.id);
		if (h == null || h.model == null) return false;
		matrices.push();
		body.getRootPart().applyTransform(matrices);
		matrices.translate(h.at.x, h.at.y, h.at.z);
		matrices.multiply(new Quaternionf(h.turn));
		matrices.multiply(new Quaternionf().rotationZ(MathHelper.PI)); // bodies are drawn upside down
		matrices.scale(1.12F, 1.12F, 1.12F);
		matrices.translate(-h.model.right.x, 0.045F - h.model.right.y, -h.model.right.z);
		boolean out = h.load > 0.22F && h.load < 0.5F && h.kind.way() == Loading.Way.MAGAZINE;
		h.model.drawFar(matrices, queue, light, !out);
		GunView.fittings(h.stack, h.model, matrices, queue, light);
		matrices.pop();
		return true;
	}
}
