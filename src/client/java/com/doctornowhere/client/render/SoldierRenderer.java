package com.doctornowhere.client.render;

import com.doctornowhere.client.model.CreatureMesh;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.item.GunItem;
import net.minecraft.client.item.ItemModelManager;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.entity.model.EntityModel;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemDisplayContext;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import org.joml.Matrix4f;

import java.util.List;
import java.util.Map;

/** Soldiers and townspeople: a body and a head made of blocks, bent the way whatever they are doing would bend them. */
public class SoldierRenderer extends LivingEntityRenderer<SoldierEntity, SoldierRenderState, EntityModel<SoldierRenderState>> {
	private static final String R = People.RIGHT, L = People.LEFT;
	private final ItemModelManager items;

	public SoldierRenderer(EntityRendererFactory.Context ctx) {
		super(ctx, new EntityModel<SoldierRenderState>(new ModelPart(List.of(), Map.of())) { }, 0.45F);
		items = ctx.getItemModelManager();
	}

	@Override
	public SoldierRenderState createRenderState() {
		return new SoldierRenderState();
	}

	@Override
	public void updateRenderState(SoldierEntity e, SoldierRenderState s, float tick) {
		super.updateRenderState(e, s, tick);
		s.faction = e.faction();
		s.role = e.role();
		s.look = e.look() & 63;
		s.shade = e.isShade();
		s.kit = e.role().fights ? e.kit() : 0;
		s.veteran = e.veteran();
		s.limbs = e.limbs();
		s.stance = e.stance();
		s.feel = e.feeling();
		s.talk = e.talking();
		s.offset = e.getId() * 37 % 200;
		s.swing = e.getHandSwingProgress(tick);
		if (!(e.motion instanceof com.doctornowhere.client.model.Gait)) e.motion = new com.doctornowhere.client.model.Gait();
		s.gait = (com.doctornowhere.client.model.Gait) e.motion;
		s.gait.last = s;
		s.gait.update(e.age + tick, e.getX() - e.lastX, e.getZ() - e.lastZ, s.bodyYaw, e.hurtTime, e.getId(), s.stance == SoldierEntity.AIMING);
		s.limp = s.role == SoldierEntity.Role.FAKE || s.stance != SoldierEntity.NORMAL && s.stance != SoldierEntity.AIMING ? 0 : MathHelper.clamp(1.3F - 2.4F * e.getHealth() / Math.max(1, e.getMaxHealth()), 0, 1);
		ItemStack hand = e.getMainHandStack();
		s.armed = !hand.isEmpty();
		s.gun = hand.getItem() instanceof GunItem;
		items.updateForLivingEntity(s.held, hand, s.gun ? ItemDisplayContext.NONE : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, e);
	}

	@Override
	public void render(SoldierRenderState s, MatrixStack matrices, OrderedRenderCommandQueue queue, CameraRenderState camera) {
		boolean far = People.far(s.squaredDistanceToCamera);
		float small = Pace.small(s.squaredDistanceToCamera);
		int overlay = net.minecraft.client.render.OverlayTexture.DEFAULT_UV, sting = (int) (s.gait.sting * 90), color = s.shade ? 0x78101216 : 0xFF000000 | 255 - sting / 3 << 16 | 255 - sting << 8 | 255 - sting;
		People.Part body = People.part(People.body(s.faction, s.role, s.look), far), head = People.part(People.head(s.faction, s.role, s.look), far);
		pose(body.mesh, s);
		matrices.push();
		matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180 - s.bodyYaw));
		float size = 0.96F + (s.look * 7 % 9) * 0.01F;
		matrices.scale(size, size, size);
		if (s.stance == SoldierEntity.DOWN) {
			matrices.translate(0, 0.13F, 0.9F);
			matrices.multiply(RotationAxis.NEGATIVE_X.rotationDegrees(90));
		} else if (s.stance == SoldierEntity.LYING) {
			matrices.translate(0, 0.14F, -0.9F);
			matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(90));
		}
		Matrix4f hand = People.draw(body, head, People.face(s.feel, s.talk, s.age + s.offset), s.limbs, small, matrices, queue, s.light, overlay, color);
		if (!s.shade && s.kit > 0) People.wear(People.part("kit_" + s.kit, far), body, s.limbs, small, matrices, queue, s.light, overlay, color);
		if (!s.shade && s.veteran) People.wear(People.part("kit_vet", far), body, s.limbs, small, matrices, queue, s.light, overlay, color);
		if (!s.shade && s.armed && !s.held.isEmpty() && (s.limbs & SoldierEntity.RIGHT_ARM) == 0 && s.stance != SoldierEntity.SURRENDER && s.stance != SoldierEntity.HELD && s.stance != SoldierEntity.REACH && s.stance != SoldierEntity.WORSHIP) hold(s, body.mesh, hand, matrices, queue);
		matrices.pop();
	}

	private static void hold(SoldierRenderState s, CreatureMesh m, Matrix4f hand, MatrixStack matrices, OrderedRenderCommandQueue queue) {
		float[] p = m.pivot("hand" + R);
		matrices.push();
		matrices.multiplyPositionMatrix(hand);
		matrices.translate(p[0], p[1] + 0.01F, p[2]);
		if (s.gun) {
			matrices.multiply(RotationAxis.NEGATIVE_X.rotationDegrees(90)); // the barrel follows the forearm
			matrices.translate(0, 0.055F, -0.03F);
			matrices.scale(0.64F, 0.64F, 0.64F);
		} else {
			matrices.multiply(RotationAxis.NEGATIVE_X.rotationDegrees(90));
			matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180));
			matrices.translate(0, 0.06F, 0.02F);
			matrices.scale(0.85F, 0.85F, 0.85F);
		}
		s.held.render(matrices, queue, s.light, net.minecraft.client.render.OverlayTexture.DEFAULT_UV, s.outlineColor);
		matrices.pop();
	}

	private static float sin(float v) {
		return MathHelper.sin(v);
	}

	/** How the whole of them stands or lies, without where. The same steps as in {@link #render}. */
	public static Matrix4f stand(SoldierRenderState s) {
		float size = 0.96F + (s.look * 7 % 9) * 0.01F, turn = MathHelper.RADIANS_PER_DEGREE;
		Matrix4f m = new Matrix4f().rotateY((180 - s.bodyYaw) * turn).scale(size);
		if (s.stance == SoldierEntity.DOWN) m.translate(0, 0.13F, 0.9F).rotateX(-90 * turn);
		else if (s.stance == SoldierEntity.LYING) m.translate(0, 0.14F, -0.9F).rotateX(90 * turn);
		return m;
	}

	public static void pose(CreatureMesh m, SoldierRenderState s) {
		m.rest();
		float t = s.age + s.offset, walk = s.limbSwingAnimationProgress * 0.9F, amount = Math.min(1, s.limbSwingAmplitude);
		float yaw = -s.relativeHeadYaw * MathHelper.RADIANS_PER_DEGREE, pitch = -s.pitch * MathHelper.RADIANS_PER_DEGREE;
		float breath = sin(t * 0.07F);
		m.turn("neck", pitch * 0.35F, yaw * 0.4F, 0);
		m.turn("head", pitch * 0.5F, yaw * 0.5F, 0.02F * sin(t * 0.031F));
		m.turn("chest", 0.012F * breath, 0, 0);
		switch (s.stance) {
			case SoldierEntity.DOWN -> { // on their front, dragging themselves along
				float a = t * 0.09F;
				m.turn("neck", 0.7F, 0, 0);
				m.turn("arm" + R, 2.4F + 0.35F * sin(a), 0, 0.35F);
				m.turn("arm" + L, 2.4F - 0.35F * sin(a), 0, -0.35F);
				m.turn("fore" + R, 0.35F + 0.3F * sin(a + 1), 0, -0.3F);
				m.turn("fore" + L, 0.35F - 0.3F * sin(a + 1), 0, 0.3F);
				m.turn("leg" + R, 0.10F * sin(a), 0, 0.12F);
				m.turn("leg" + L, -0.10F * sin(a), 0, -0.12F);
			}
			case SoldierEntity.LYING -> {
				m.turn("arm" + R, 0.35F, 0, 0.12F);
				m.turn("fore" + R, 1.25F, -0.5F, 0);
				m.turn("arm" + L, 0.1F, 0, -0.25F);
				m.turn("leg" + L, 0.12F, 0, -0.06F);
				m.turn("shin" + L, -0.2F, 0, 0);
				m.turn("chest", 0.03F * sin(t * 0.13F), 0, 0);
			}
			case SoldierEntity.SURRENDER -> { // on their knees, hands behind the head
				m.move("body", 0, -0.23F, 0);
				for (String n : new String[]{R, L}) {
					int k = n.equals(R) ? 1 : -1;
					m.turn("shin" + n, -1.55F, 0, 0);
					m.turn("arm" + n, 0.25F, 0, k * 2.15F);
					m.turn("fore" + n, 0.3F, 0, k * 1.9F);
				}
				m.turn("chest", -0.10F, 0, 0.03F * sin(t * 0.8F));
				m.turn("neck", -0.3F, 0, 0);
			}
			case SoldierEntity.SITTING -> {
				m.move("body", 0, -0.55F, 0);
				for (String n : new String[]{R, L}) {
					int k = n.equals(R) ? 1 : -1;
					m.turn("leg" + n, 1.75F, 0, k * 0.12F);
					m.turn("shin" + n, -1.0F, 0, 0);
					m.turn("arm" + n, 0.75F + 0.02F * breath, 0, k * 0.1F);
					m.turn("fore" + n, 0.75F, k * 0.4F, 0);
				}
				m.turn("chest", -0.28F, 0, 0);
			}
			case SoldierEntity.HELD -> { // two of them have your arms
				m.turn("arm" + R, -0.35F, 0, 0.7F);
				m.turn("arm" + L, -0.35F, 0, -0.7F);
				m.turn("chest", -0.25F + 0.05F * sin(t * 0.3F), 0, 0.06F * sin(t * 0.37F));
				m.turn("neck", -0.35F, 0, 0);
			}
			case SoldierEntity.REACH -> {
				float a = 0.10F * sin(t * 0.05F);
				m.turn("chest", -0.30F + 0.03F * breath, 0, 0);
				m.turn("neck", 0.05F, 0, 0.12F * sin(t * 0.023F));
				m.turn("arm" + R, 0.75F + a, 0.10F, 0.10F);
				m.turn("fore" + R, 0.55F, 0.15F, 0);
				m.turn("arm" + L, 0.75F - a, -0.10F, -0.10F);
				m.turn("fore" + L, 0.55F, -0.15F, 0);
			}
			case SoldierEntity.WORSHIP -> {
				float sway = 0.10F * sin(t * 0.045F);
				m.move("body", 0, -0.23F, 0);
				for (String n : new String[]{R, L}) {
					int k = n.equals(R) ? 1 : -1;
					m.turn("shin" + n, -1.55F, 0, 0);
					m.turn("arm" + n, 2.45F + sway, 0, k * 0.28F);
					m.turn("fore" + n, 0.25F, 0, 0);
				}
				m.turn("chest", 0.10F + sway * 0.5F, 0, 0);
				m.turn("neck", 0.20F, 0, 0);
			}
			case SoldierEntity.SALUTE -> {
				m.turn("arm" + R, 1.0F, 0, 0.95F);
				m.turn("fore" + R, 1.7F, 0.5F, 0);
			}
			default -> {
				if (s.sneaking) {
					m.move("body", 0, -0.13F, 0);
					m.turn("chest", -0.36F, 0, 0);
					for (String n : new String[]{R, L}) {
						m.turn("leg" + n, 0.85F, 0, 0);
						m.turn("shin" + n, -1.25F, 0, 0);
					}
				}
				boolean one = (s.limbs & (SoldierEntity.LEFT_LEG | SoldierEntity.RIGHT_LEG)) != 0;
				for (int side = 0; side < 2; side++) {
					String n = side == 0 ? R : L;
					float p = walk + side * MathHelper.PI;
					m.turn("leg" + n, MathHelper.cos(p) * amount * 0.95F, 0, (side == 0 ? 1 : -1) * 0.03F);
					m.turn("shin" + n, -Math.max(0, -sin(p)) * amount * 0.55F, 0, 0);
				}
				if (one) m.turn("body", 0, 0, 0.12F * sin(walk));
				m.move("body", 0, amount * 0.035F * Math.abs(sin(walk)) - amount * 0.02F, 0);
				m.turn("chest", -0.05F * amount, 0, 0);
				s.gait.add(m, t, walk, amount, s.limp, s.offset, !s.armed);
				float up = s.gun ? s.gait.aim() : 0;
				if (up > 0.98F) {
					m.turn("chest", 0, yaw * 0.4F, 0);
					m.turn("arm" + R, 1.36F + pitch * 0.9F, 0.10F, 0);
					m.turn("fore" + R, 0.20F, 0.10F, 0);
					m.turn("arm" + L, 1.38F + pitch * 0.9F, -0.62F, 0);
					m.turn("fore" + L, 0.16F, -0.22F, 0);
				} else if (up > 0.02F) { // on its way to the shoulder, or down from it
					float low = 1 - up;
					m.turn("chest", 0, yaw * 0.4F * up, 0);
					m.turn("arm" + R, (1.36F + pitch * 0.9F) * up + 0.50F * low, 0.10F * up + 0.22F * low, 0);
					m.turn("fore" + R, 0.20F * up + 0.52F * low, 0.10F * up + 0.28F * low, 0);
					m.turn("arm" + L, (1.38F + pitch * 0.9F) * up + 0.72F * low, -0.62F * up - 0.46F * low, 0);
					m.turn("fore" + L, 0.16F * up + 0.48F * low, -0.22F * up - 0.40F * low, 0);
				} else if (s.gun) { // carried low across the body
					m.turn("arm" + R, 0.50F + 0.03F * breath + MathHelper.cos(walk) * amount * 0.12F, 0.22F, 0);
					m.turn("fore" + R, 0.52F, 0.28F, 0);
					m.turn("arm" + L, 0.72F - MathHelper.cos(walk) * amount * 0.12F, -0.46F, 0);
					m.turn("fore" + L, 0.48F, -0.40F, 0);
				} else {
					m.turn("arm" + R, -MathHelper.cos(walk) * amount * 0.8F, 0, 0.04F + 0.015F * breath);
					m.turn("arm" + L, MathHelper.cos(walk) * amount * 0.8F, 0, -0.04F - 0.015F * breath);
					m.turn("fore" + R, 0.02F + amount * 0.12F, 0, 0);
					m.turn("fore" + L, 0.02F + amount * 0.12F, 0, 0);
					if (s.armed && s.stance == SoldierEntity.AIMING) {
						m.turn("arm" + R, 1.5F, 0, 0.1F);
						m.turn("arm" + L, 0.9F, 0, 0);
					}
				}
				if (s.stance == SoldierEntity.NORMAL && s.role != SoldierEntity.Role.FAKE) mood(m, s, t);
				if (s.role == SoldierEntity.Role.FAKE) { // nearly
					m.turn("head", 0, 0, 0.22F * Math.max(0, sin(t * 0.021F)));
					m.turn("arm" + L, 0, 0, -0.25F * Math.max(0, sin(t * 0.017F)));
				}
			}
		}
		if (s.stance != SoldierEntity.DOWN && s.stance != SoldierEntity.LYING) s.gait.jolt(m);
		if (s.swing > 0) {
			float a = sin(MathHelper.sqrt(s.swing) * MathHelper.PI);
			m.turn("arm" + R, 1.5F * a, 0.4F * a, 0);
			m.turn("chest", -0.15F * a, 0.3F * a, 0);
		}
	}

	/** What it does to the way they stand. Somebody with a gun in both hands only has the rest of them to show it with. */
	private static void mood(CreatureMesh m, SoldierRenderState s, float t) {
		boolean free = !s.armed;
		switch (s.feel) {
			case SoldierEntity.SCARED -> { // shaking, drawn in, looking everywhere
				m.move("body", 0.006F * sin(t * 2.3F), 0, 0.004F * sin(t * 2.9F));
				m.turn("chest", -0.16F, 0, 0.025F * sin(t * 1.9F));
				m.turn("neck", 0.10F, 0.30F * sin(t * 0.17F) * sin(t * 0.043F), 0);
				if (free) for (String n : new String[]{R, L}) {
					int k = n.equals(R) ? 1 : -1;
					m.turn("arm" + n, 0.62F + 0.03F * sin(t * 2.1F + k), k * 0.18F, 0);
					m.turn("fore" + n, 1.55F + 0.05F * sin(t * 2.6F + k), k * 0.45F, 0);
				}
			}
			case SoldierEntity.ANGRY -> {
				m.turn("chest", -0.11F, 0, 0);
				m.turn("neck", 0.04F, 0, 0);
				if (free && s.talk) { // a finger in your face
					m.turn("arm" + R, 1.25F + 0.16F * sin(t * 0.55F), 0.12F, 0);
					m.turn("fore" + R, 0.25F, 0, 0);
				} else if (free) for (String n : new String[]{R, L}) m.turn("fore" + n, 0.35F, 0, 0);
			}
			case SoldierEntity.SAD -> {
				m.turn("chest", -0.09F, 0, 0);
				m.turn("neck", -0.30F, 0, 0.02F * sin(t * 0.05F));
				m.turn("head", -0.14F, 0, 0);
				if (free && s.offset % 3 == 0) { // a hand over the eyes
					m.turn("arm" + R, 1.15F, 0.30F, 0);
					m.turn("fore" + R, 1.95F, 0.35F, 0);
				}
			}
			case SoldierEntity.HURT -> {
				m.turn("chest", -0.26F, 0, 0.05F);
				m.turn("neck", -0.12F, 0, 0);
				if (free) {
					m.turn("arm" + L, 0.42F, -0.25F, 0);
					m.turn("fore" + L, 1.25F, -0.75F, 0);
				}
			}
			case SoldierEntity.TIRED -> {
				m.turn("chest", -0.12F + 0.02F * sin(t * 0.045F), 0, 0.02F * sin(t * 0.03F));
				m.turn("neck", -0.18F + 0.05F * sin(t * 0.021F), 0, 0);
			}
			case SoldierEntity.HAPPY -> {
				m.turn("chest", 0.05F, 0, 0);
				m.turn("head", 0, 0, 0.06F * sin(t * 0.13F));
				if (free && s.talk) { // come in, come in
					m.turn("arm" + R, 0.85F + 0.20F * sin(t * 0.33F), 0, 0.35F);
					m.turn("fore" + R, 0.75F + 0.25F * sin(t * 0.33F + 0.8F), 0, 0);
				}
			}
			default -> {
				if (!s.talk) return;
				m.turn("head", 0.05F * sin(t * 0.42F), 0, 0);
				if (free) {
					m.turn("arm" + R, 0.25F, 0, 0.05F);
					m.turn("fore" + R, 0.75F + 0.25F * sin(t * 0.27F), 0.2F, 0);
				}
			}
		}
	}

	@Override
	public Identifier getTexture(SoldierRenderState s) {
		return People.part(People.body(s.faction, s.role, s.look), true).texture;
	}

	@Override
	protected boolean hasLabel(SoldierEntity entity, double squaredDistanceToCamera) {
		return false;
	}
}
