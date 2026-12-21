package com.doctornowhere.client.render;

import com.doctornowhere.DoctorNowhereMod;
import com.doctornowhere.client.DoctorNowhereClient;
import com.doctornowhere.client.model.CreatureModel;
import com.doctornowhere.entity.Creature;
import com.doctornowhere.entity.WatcherEntity;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

public class CreatureRenderer extends LivingEntityRenderer<WatcherEntity, CreatureRenderState, CreatureModel> {
	private final Creature creature;
	private final Identifier texture;

	public CreatureRenderer(EntityRendererFactory.Context ctx, Creature creature) {
		super(ctx, new CreatureModel(ctx.getPart(DoctorNowhereClient.LAYERS.get(creature)), creature), creature == Creature.DAYSTAR ? 0F : creature.width * 0.5F);
		this.creature = creature;
		this.texture = DoctorNowhereMod.id("textures/entity/" + creature.id + ".png");
	}

	@Override
	public CreatureRenderState createRenderState() {
		return new CreatureRenderState();
	}

	@Override
	public void updateRenderState(WatcherEntity entity, CreatureRenderState state, float tickProgress) {
		super.updateRenderState(entity, state, tickProgress);
		state.fade = entity.fade(tickProgress);
		state.leaving = entity.isVanishing();
		state.offset = entity.getId() * 37 % 200;
	}

	@Override
	public Identifier getTexture(CreatureRenderState state) {
		return texture;
	}

	@Override
	protected RenderLayer getRenderLayer(CreatureRenderState state, boolean showBody, boolean translucent, boolean showOutline) {
		return state.fade < 0.02F ? null : RenderLayers.entityTranslucent(texture);
	}

	@Override
	protected int getMixColor(CreatureRenderState state) {
		return (int) (255 * state.fade) << 24 | 0xFFFFFF;
	}

	@Override
	protected void scale(CreatureRenderState state, MatrixStack matrices) {
		float[] s = switch (creature) {
			case PALE_WITNESS -> new float[]{1.45F, 1.55F};
			case HOLLOW_SWARM -> new float[]{1.5F, 1.5F};
			case THE_REMNANT -> new float[]{1.12F, 1.16F};
			case SKYBOUND -> new float[]{2.3F, 2.55F};
			case DAYSTAR -> new float[]{1.35F, 1.5F};
		};
		// Leaving: pulled thin and tall, like a picture losing its hold.
		float pull = state.leaving ? 1 - state.fade : 0;
		matrices.scale(s[0] * (1 - pull * 0.7F), s[1] * (1 + pull * 0.45F), s[0] * (1 - pull * 0.7F));
	}

	@Override
	protected boolean hasLabel(WatcherEntity entity, double squaredDistanceToCamera) {
		return false;
	}

	/** The Daystar is lit from inside, so it stands out against anything. */
	@Override
	protected int getBlockLight(WatcherEntity entity, BlockPos pos) {
		return creature == Creature.DAYSTAR ? 15 : super.getBlockLight(entity, pos);
	}
}
