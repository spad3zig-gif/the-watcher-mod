package com.doctornowhere.client.render;

import com.doctornowhere.client.model.CreatureMesh;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.CorpseEntity;
import com.doctornowhere.entity.GibEntity;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.war.Faction;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.state.EntityRenderState;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;

/** What is left of them. */
public final class RemainsRenderer {
	private RemainsRenderer() {}

	public static class State extends EntityRenderState {
		Faction faction = Faction.FREE_CAMPS;
		SoldierEntity.Role role = SoldierEntity.Role.REGULAR;
		int look, limbs;
		float yaw, spin;
		int kit;
		boolean skip;
		com.doctornowhere.client.world.Dolls.Doll doll;
	}

	public static class Corpse extends EntityRenderer<CorpseEntity, State> {
		public Corpse(EntityRendererFactory.Context ctx) {
			super(ctx);
		}

		@Override
		public State createRenderState() {
			return new State();
		}

		@Override
		public void updateRenderState(CorpseEntity e, State s, float tick) {
			super.updateRenderState(e, s, tick);
			s.faction = e.faction();
			s.role = e.role();
			s.look = e.look();
			s.limbs = e.limbs();
			s.kit = e.kit();
			s.yaw = e.getYaw(tick);
			s.doll = e.motion instanceof com.doctornowhere.client.world.Dolls.Doll d && !d.over ? d : null;
			if (s.doll != null) s.doll.body.pose(tick, s.doll.pose);
			s.skip = s.doll == null && e.age < 2 && DnConfig.get().graphics.ragdolls; // it is worked out in a moment
		}

		@Override
		protected net.minecraft.util.math.Box getBoundingBox(CorpseEntity e) {
			return e.getBoundingBox().expand(1.5, 1.2, 1.5);
		}

		@Override
		public void render(State s, MatrixStack matrices, OrderedRenderCommandQueue queue, CameraRenderState camera) {
			if (s.skip) return;
			if (s.doll != null) {
				float small = Pace.small(s.squaredDistanceToCamera);
				People.Part body = People.part(People.body(s.faction, s.role, s.look), false), head = People.part(People.head(s.faction, s.role, s.look), false);
				body.mesh.rest();
				body.mesh.force(s.doll.pose);
				matrices.push();
				matrices.translate(s.doll.body.ox - s.x, s.doll.body.oy - s.y, s.doll.body.oz - s.z);
				People.draw(body, head, "blink", s.limbs, small, matrices, queue, s.light, OverlayTexture.DEFAULT_UV, 0xFFD8D0CC);
				if ((s.kit & 15) > 0) People.wear(People.part("kit_" + (s.kit & 15), false), body, s.limbs, small, matrices, queue, s.light, OverlayTexture.DEFAULT_UV, 0xFFD8D0CC);
				if ((s.kit & 16) != 0) People.wear(People.part("kit_vet", false), body, s.limbs, small, matrices, queue, s.light, OverlayTexture.DEFAULT_UV, 0xFFD8D0CC);
				matrices.pop();
				body.mesh.rest();
				super.render(s, matrices, queue, camera);
				return;
			}
			boolean far = People.far(s.squaredDistanceToCamera), back = s.look % 5 < 3;
			People.Part body = People.part(People.body(s.faction, s.role, s.look), far), head = People.part(People.head(s.faction, s.role, s.look), far);
			CreatureMesh m = body.mesh;
			m.rest();
			float a = s.look * 0.7F, b = s.look * 1.3F, c = s.look * 2.1F;
			m.turn("arm" + People.RIGHT, 0.25F * MathHelper.sin(a), 0, 0.5F + 0.45F * MathHelper.sin(b));
			m.turn("arm" + People.LEFT, 0.25F * MathHelper.sin(b), 0, -0.6F - 0.5F * MathHelper.sin(c));
			m.turn("fore" + People.RIGHT, 0.3F + 0.3F * MathHelper.sin(c), 0, 0.5F * MathHelper.sin(a));
			m.turn("fore" + People.LEFT, 0.3F + 0.3F * MathHelper.sin(a), 0, -0.5F * MathHelper.sin(b));
			m.turn("leg" + People.RIGHT, 0.12F * MathHelper.sin(c), 0, 0.14F + 0.1F * MathHelper.sin(a));
			m.turn("leg" + People.LEFT, 0.12F * MathHelper.sin(a), 0, -0.14F - 0.1F * MathHelper.sin(c));
			m.turn("shin" + People.LEFT, -0.5F * Math.max(0, MathHelper.sin(b)), 0, 0);
			m.turn("neck", 0, 0.7F * MathHelper.sin(c), 0.25F * MathHelper.sin(a));
			m.turn("chest", 0, 0, 0.12F * MathHelper.sin(b));
			matrices.push();
			matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180 - s.yaw));
			matrices.translate(0, 0.12F, back ? -0.9F : 0.9F);
			matrices.multiply((back ? RotationAxis.POSITIVE_X : RotationAxis.NEGATIVE_X).rotationDegrees(90));
			People.draw(body, head, "blink", s.limbs, Pace.small(s.squaredDistanceToCamera), matrices, queue, s.light, OverlayTexture.DEFAULT_UV, 0xFFD8D0CC);
			matrices.pop();
			super.render(s, matrices, queue, camera);
		}
	}

	/** One limb, still in its sleeve. */
	public static class Gib extends EntityRenderer<GibEntity, State> {
		public Gib(EntityRendererFactory.Context ctx) {
			super(ctx);
		}

		@Override
		public State createRenderState() {
			return new State();
		}

		@Override
		public void updateRenderState(GibEntity e, State s, float tick) {
			super.updateRenderState(e, s, tick);
			s.faction = Faction.at(e.faction());
			s.role = SoldierEntity.Role.values()[Math.floorMod(e.role(), SoldierEntity.Role.values().length)];
			s.look = e.look();
			s.limbs = e.limb();
			s.yaw = e.getYaw(tick);
			s.spin = MathHelper.lerp(tick, e.lastSpin, e.spin);
		}

		@Override
		public void render(State s, MatrixStack matrices, OrderedRenderCommandQueue queue, CameraRenderState camera) {
			boolean far = People.far(s.squaredDistanceToCamera), skull = s.limbs == SoldierEntity.HEAD;
			People.Part part = People.part(skull ? People.head(s.faction, s.role, s.look) : People.body(s.faction, s.role, s.look), far);
			CreatureMesh m = part.mesh;
			m.rest();
			boolean arm = s.limbs == SoldierEntity.RIGHT_ARM || s.limbs == SoldierEntity.LEFT_ARM;
			String n = s.limbs == SoldierEntity.RIGHT_ARM || s.limbs == SoldierEntity.RIGHT_LEG ? People.RIGHT : People.LEFT;
			if (arm) m.turn("fore" + n, 0.7F, 0, 0);
			else if (!skull) m.turn("shin" + n, -0.6F, 0, 0);
			long keep = skull ? m.mask("head", "neck") : arm ? m.mask("arm" + n, "fore" + n, "hand" + n) : m.mask("leg" + n, "shin" + n);
			float[] bent = m.bend(), p = m.pivot(skull ? "head" : arm ? "fore" + n : "shin" + n), top = m.pivot(skull ? "neck" : arm ? "arm" + n : "leg" + n);
			matrices.push();
			matrices.translate(0, skull ? 0.225F : 0.11F, 0);
			matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(s.yaw));
			matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(90 + s.spin));
			matrices.translate(-p[0], -p[1] - (skull ? 0.225F : 0), -p[2]);
			queue.submitCustom(matrices, RenderLayers.entityCutoutNoCull(part.texture), (entry, to) -> m.draw(bent, 0, ~keep, entry, to, 0xFFD8D0CC, s.light, OverlayTexture.DEFAULT_UV));
			org.joml.Matrix4f same = new org.joml.Matrix4f();
			queue.submitCustom(matrices, RenderLayers.entityCutoutNoCull(com.doctornowhere.DoctorNowhereMod.id("textures/entity/people/stump.png")), (entry, to) -> People.block(entry, to, same, top[0], skull ? 1.345F : arm ? 1.345F : 0.675F, top[2], skull ? 0.10F : 0.085F, 0.03F, skull ? 0.10F : 0.085F, s.light, 0xFFFFFFFF));
			matrices.pop();
			super.render(s, matrices, queue, camera);
		}
	}
}
