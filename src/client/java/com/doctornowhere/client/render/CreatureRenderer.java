package com.doctornowhere.client.render;

import com.doctornowhere.DoctorNowhereMod;
import com.doctornowhere.client.model.CreatureMesh;
import com.doctornowhere.client.model.CreaturePoser;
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

	public CreatureRenderer(EntityRendererFactory.Context ctx, Creature creature) {
		super(ctx, new EntityModel<CreatureRenderState>(new ModelPart(List.of(), Map.of())) { }, creature == Creature.DAYSTAR ? 0F : creature.width * 0.5F);
		this.creature = creature;
		this.mesh = CreatureMesh.load(creature);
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
	}

	@Override
	public void render(CreatureRenderState state, MatrixStack matrices, OrderedRenderCommandQueue queue, CameraRenderState camera) {
		if (state.fade < 0.02F) return;
		CreaturePoser.pose(mesh, creature, state);
		float[] bent = mesh.bend();
		int color = (int) (255 * state.fade) << 24 | 0xFFFFFF;
		int light = state.light;
		Identifier texture = getTexture(state);
		// Leaving: pulled thin and tall, like a picture losing its hold.
		float pull = state.leaving ? 1 - state.fade : 0;
		matrices.push();
		matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180 - state.bodyYaw));
		matrices.scale(1 - pull * 0.7F, 1 + pull * 0.45F, 1 - pull * 0.7F);
		queue.submitCustom(matrices, state.fade > 0.99F ? RenderLayers.entityCutoutNoCull(texture) : RenderLayers.entityTranslucent(texture), (entry, to) -> mesh.draw(bent, false, entry, to, color, light));
		if (mesh.glows()) queue.submitCustom(matrices, RenderLayers.eyes(glow), (entry, to) -> mesh.draw(bent, true, entry, to, color, FULL_BRIGHT));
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
