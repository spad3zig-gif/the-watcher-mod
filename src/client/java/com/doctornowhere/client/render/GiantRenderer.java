package com.doctornowhere.client.render;

import com.doctornowhere.DoctorNowhereMod;
import com.doctornowhere.client.model.BeastMotion;
import com.doctornowhere.client.model.BeastPoser;
import com.doctornowhere.client.model.CreatureMesh;
import com.doctornowhere.entity.GiantEntity;
import com.doctornowhere.entity.ShellEntity;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.entity.model.EntityModel;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.RotationAxis;

import java.util.List;
import java.util.Map;

/** The same skeleton as the others, four times as tall. */
public class GiantRenderer extends LivingEntityRenderer<GiantEntity, CreatureRenderState, EntityModel<CreatureRenderState>> {
	private final CreatureMesh mesh;
	private final String id;
	private final Identifier texture, clean;
	private final double[][] feet;

	public GiantRenderer(EntityRendererFactory.Context ctx, GiantEntity.Kind kind) {
		super(ctx, new EntityModel<CreatureRenderState>(new ModelPart(List.of(), Map.of())) { }, kind.width * 0.6F);
		id = kind.id;
		mesh = CreatureMesh.load(id);
		texture = DoctorNowhereMod.id("textures/entity/" + id + ".png");
		clean = DoctorNowhereMod.id("textures/entity/" + id + "_clean.png");
		feet = BeastPoser.feet(mesh, id);
	}

	@Override
	public CreatureRenderState createRenderState() {
		return new CreatureRenderState();
	}

	@Override
	protected Box getBoundingBox(GiantEntity e) {
		return e.getBoundingBox().expand(9, 5, 9);
	}

	@Override
	public void updateRenderState(GiantEntity e, CreatureRenderState state, float delta) {
		super.updateRenderState(e, state, delta);
		if (!(e.motion instanceof BeastMotion)) e.motion = new BeastMotion();
		BeastMotion b = (BeastMotion) e.motion;
		b.seed = e.getId();
		b.hunts = false;
		state.motion = b;
		// a flare reaches further than a lamp does
		int block = LightmapTextureManager.getBlockLightCoordinates(state.light);
		for (ShellEntity f : e.getEntityWorld().getEntitiesByClass(ShellEntity.class, e.getBoundingBox().expand(44, 34, 44), x -> x.kind() == ShellEntity.Kind.FLARE)) block = Math.max(block, 14 - (int) (Math.max(0, f.distanceTo(e) - 14) / 3.4));
		state.light = LightmapTextureManager.pack(block, LightmapTextureManager.getSkyLightCoordinates(state.light));
		b.update(e.age + delta, state.x, state.y, state.z, state.bodyYaw, state.relativeHeadYaw, state.pitch, 0, 0, 0, 0, e.isDead() ? BeastMotion.DEAD : e.act(), e.beat(), BeastPoser.stride(id), BeastPoser.run(id), feet, null);
	}

	@Override
	public void render(CreatureRenderState state, MatrixStack m, OrderedRenderCommandQueue queue, CameraRenderState camera) {
		float[] root = BeastPoser.pose(mesh, id, state.motion);
		CreatureMesh.Shape shape = mesh.shape(Pace.small(state.squaredDistanceToCamera));
		float[] bent = mesh.bend(shape);
		if (root[5] > 0) root[1] -= (mesh.lowest(shape, bent, root[3], root[4]) + root[1] + 0.1F) * root[5];
		int light = state.light;
		m.push();
		m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180 - state.bodyYaw));
		m.translate(root[0], root[1], root[2]);
		if (root[4] != 0) m.multiply(RotationAxis.POSITIVE_Z.rotation(root[4]));
		if (root[3] != 0) m.multiply(RotationAxis.POSITIVE_X.rotation(root[3]));
		queue.submitCustom(m, RenderLayers.entityCutoutNoCull(getTexture(state)), (entry, to) -> mesh.draw(shape, bent, 0, 0, 0, entry, to, 0xFFFFFFFF, light, net.minecraft.client.render.OverlayTexture.DEFAULT_UV));
		m.pop();
	}

	@Override
	public Identifier getTexture(CreatureRenderState state) {
		return com.doctornowhere.config.DnConfig.get().accessibility.lessGore ? clean : texture;
	}

	@Override
	protected boolean hasLabel(GiantEntity e, double d) {
		return false;
	}
}
