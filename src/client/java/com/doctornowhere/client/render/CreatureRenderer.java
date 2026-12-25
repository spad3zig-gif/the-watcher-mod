package com.doctornowhere.client.render;

import com.doctornowhere.DoctorNowhereMod;
import com.doctornowhere.client.model.CreatureMesh;
import com.doctornowhere.client.model.BeastMotion;
import com.doctornowhere.client.model.BeastPoser;
import com.doctornowhere.entity.Creature;
import com.doctornowhere.entity.WatcherEntity;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.entity.model.EntityModel;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;

import java.util.List;
import java.util.Map;

/** Uses the vanilla living-entity bookkeeping (turning, walking) but draws a skinned mesh instead of a cube model. */
public class CreatureRenderer extends LivingEntityRenderer<WatcherEntity, CreatureRenderState, EntityModel<CreatureRenderState>> {
	private static final int FULL_BRIGHT = 15728880;
	private final Creature creature;
	private final CreatureMesh mesh;
	private final Identifier texture;
	private final Identifier clean;
	private final Identifier glow;
	private final double[][] feet;

	public CreatureRenderer(EntityRendererFactory.Context ctx, Creature creature) {
		super(ctx, new EntityModel<CreatureRenderState>(new ModelPart(List.of(), Map.of())) { }, creature == Creature.DAYSTAR ? 0F : creature.width * 0.5F);
		this.creature = creature;
		this.mesh = CreatureMesh.load(creature);
		this.feet = BeastPoser.feet(mesh, creature);
		this.texture = DoctorNowhereMod.id("textures/entity/" + creature.id + ".png");
		this.clean = DoctorNowhereMod.id("textures/entity/" + creature.id + "_clean.png");
		this.glow = DoctorNowhereMod.id("textures/entity/" + creature.id + "_glow.png");
	}

	@Override
	public CreatureRenderState createRenderState() {
		return new CreatureRenderState();
	}

	@Override
	public void updateRenderState(WatcherEntity entity, CreatureRenderState state, float tickProgress) {
		super.updateRenderState(entity, state, tickProgress);
		if (entity.isPeering()) state.light = net.minecraft.client.render.LightmapTextureManager.pack(Math.max(11, net.minecraft.client.render.LightmapTextureManager.getBlockLightCoordinates(state.light)), net.minecraft.client.render.LightmapTextureManager.getSkyLightCoordinates(state.light));
		state.fade = entity.fade(tickProgress);
		state.leaving = entity.isVanishing();
		state.speaking = entity.isSpeaking();
		state.hunting = entity.isHunting();
		state.offset = entity.getId() * 37 % 200;
		if (!(entity.motion instanceof BeastMotion)) entity.motion = new BeastMotion();
		BeastMotion b = (BeastMotion) entity.motion;
		b.seed = entity.getId();
		b.scale = Math.max(0.1F, state.baseScale);
		b.land = state.land = entity.land();
		b.speaking = state.speaking;
		b.hunts = state.hunting;
		String name = entity.named();
		state.scars = name.isEmpty() ? 0 : Math.max(1, Math.min(9, name.charAt(name.length() - 1) - '0'));
		state.over = entity.over();
		state.motion = b;
		boolean flat = entity.low() && !entity.over() && !entity.clinging();
		int act = entity.isDead() ? BeastMotion.DEAD : entity.busyWith();
		if (!entity.isDead()) {
			b.fell = false;
			b.doll = null;
		} else if (!b.fell) { // the last pose it had while it was alive
			b.fell = true;
			if (b.time > 0 && b.act != BeastMotion.DEAD && state.fade > 0.9F) {
				float[] root = BeastPoser.pose(mesh, creature, b);
				b.doll = com.doctornowhere.client.world.Dolls.monster(entity, mesh, creature, b, stand(state, b, root), state.x, state.y, state.z);
			}
		}
		if (b.doll instanceof com.doctornowhere.client.world.Dolls.Doll d && !d.over) d.body.pose(tickProgress, d.pose);
		b.update(entity.age + tickProgress, state.x, state.y, state.z, state.bodyYaw, state.relativeHeadYaw, state.pitch, entity.crouching() || entity.isSneaking() ? 1 : 0, flat ? 1 : 0, entity.clinging() ? 1 : 0, entity.over() ? 1 : 0, act, entity.beat(), BeastPoser.stride(creature), BeastPoser.run(creature), feet,
				entity.isPeering() || entity.over() || entity.clinging() || state.squaredDistanceToCamera > 48 * 48 ? null : (x, z, y) -> ground(entity, x, z, y));
	}

	/** The top of whatever is there to stand on, close to the height it is standing at. */
	private static double ground(WatcherEntity e, double x, double z, double y) {
		net.minecraft.world.World w = e.getEntityWorld();
		for (int i = 1; i >= -1; i--) {
			net.minecraft.util.math.BlockPos p = net.minecraft.util.math.BlockPos.ofFloored(x, y + i - 0.01, z);
			var shape = w.getBlockState(p).getCollisionShape(w, p);
			if (shape.isEmpty()) continue;
			double top = p.getY() + shape.getMax(net.minecraft.util.math.Direction.Axis.Y);
			if (top <= y + 0.95) return top;
		}
		return y;
	}

	/** How all of it stands, hangs or clings, the same steps as below. */
	private org.joml.Matrix4f stand(CreatureRenderState state, BeastMotion motion, float[] root) {
		float r = net.minecraft.util.math.MathHelper.RADIANS_PER_DEGREE;
		org.joml.Matrix4f m = new org.joml.Matrix4f().rotateY((180 - state.bodyYaw) * r).scale(state.baseScale);
		if (motion.over > 0.01F) m.translate(0, 0.95F * motion.over, 0).rotateZ(180 * motion.over * r);
		if (motion.cling > 0.01F) m.translate(0, 0.35F * motion.cling, -creature.width * 0.42F * motion.cling).rotateX(90 * motion.cling * r);
		return m.translate(root[0], root[1], root[2]).rotateZ(root[4]).rotateX(root[3]);
	}

	@Override
	protected net.minecraft.util.math.Box getBoundingBox(WatcherEntity e) {
		return e.isDead() ? super.getBoundingBox(e).expand(3, 2, 3) : super.getBoundingBox(e);
	}

	@Override
	public void render(CreatureRenderState state, MatrixStack matrices, OrderedRenderCommandQueue queue, CameraRenderState camera) {
		if (state.fade < 0.02F) return;
		BeastMotion motion = state.motion;
		if (motion.doll instanceof com.doctornowhere.client.world.Dolls.Doll d && !d.over) {
			CreatureMesh.Shape shape = mesh.shape(Pace.small(state.squaredDistanceToCamera) / Math.max(0.1F, state.baseScale));
			mesh.rest();
			mesh.force(d.pose);
			float[] bent = mesh.bend(shape);
			mesh.rest();
			int color = (int) (255 * state.fade) << 24 | 0xFFFFFF, light = state.light;
			matrices.push();
			matrices.translate(d.body.ox - state.x, d.body.oy - state.y, d.body.oz - state.z);
			queue.submitCustom(matrices, state.fade > 0.99F ? RenderLayers.entityCutoutNoCull(getTexture(state)) : RenderLayers.entityTranslucent(getTexture(state)), (entry, to) -> {
				if (state.land == 0 && state.scars == 0) mesh.draw(shape, bent, 0, 0, 0, entry, to, color, light, net.minecraft.client.render.OverlayTexture.DEFAULT_UV);
				else mesh.drawCoat(shape, bent, state.land, state.scars, 0, entry, to, color >>> 24, light);
			});
			matrices.pop();
			return;
		}
		float[] root = BeastPoser.pose(mesh, creature, motion);
		float small = Pace.small(state.squaredDistanceToCamera) / Math.max(0.1F, state.baseScale);
		CreatureMesh.Shape shape = mesh.shape(small);
		float[] bent = mesh.bend(shape);
		if (root[5] > 0) root[1] -= (mesh.lowest(shape, bent, root[3], root[4]) + root[1] + 0.04F) * root[5];
		int color = (int) (255 * state.fade) << 24 | 0xFFFFFF;
		int light = state.light;
		Identifier texture = getTexture(state);
		// Leaving: pulled thin and tall, like a picture losing its hold.
		float pull = state.leaving ? 1 - state.fade : 0;
		matrices.push();
		matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180 - state.bodyYaw));
		matrices.scale((1 - pull * 0.7F) * state.baseScale, (1 + pull * 0.45F) * state.baseScale, (1 - pull * 0.7F) * state.baseScale);
		if (motion.over > 0.01F) { // hanging from the ceiling, back down
			matrices.translate(0, 0.95F * motion.over, 0);
			matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(180 * motion.over));
		}
		if (motion.cling > 0.01F) { // up a wall, belly against it
			matrices.translate(0, 0.35F * motion.cling, -creature.width * 0.42F * motion.cling);
			matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(90 * motion.cling));
		}
		matrices.translate(root[0], root[1], root[2]);
		if (root[4] != 0) matrices.multiply(RotationAxis.POSITIVE_Z.rotation(root[4]));
		if (root[3] != 0) matrices.multiply(RotationAxis.POSITIVE_X.rotation(root[3]));
		queue.submitCustom(matrices, state.fade > 0.99F ? RenderLayers.entityCutoutNoCull(texture) : RenderLayers.entityTranslucent(texture), (entry, to) -> {
			if (state.land == 0 && state.scars == 0) mesh.draw(shape, bent, 0, 0, 0, entry, to, color, light, net.minecraft.client.render.OverlayTexture.DEFAULT_UV);
			else mesh.drawCoat(shape, bent, state.land, state.scars, root[3], entry, to, color >>> 24, light);
		});
		if (mesh.glows()) queue.submitCustom(matrices, RenderLayers.eyes(glow), (entry, to) -> mesh.draw(shape, bent, 2, 0, 0, entry, to, color, FULL_BRIGHT, net.minecraft.client.render.OverlayTexture.DEFAULT_UV));
		matrices.pop();
	}

	@Override
	public Identifier getTexture(CreatureRenderState state) {
		return com.doctornowhere.config.DnConfig.get().accessibility.lessGore ? clean : texture;
	}

	@Override
	protected boolean hasLabel(WatcherEntity entity, double squaredDistanceToCamera) {
		return false;
	}
}
