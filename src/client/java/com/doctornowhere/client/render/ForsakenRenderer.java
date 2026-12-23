package com.doctornowhere.client.render;

import com.doctornowhere.DoctorNowhereMod;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.ZombieEntityRenderer;
import net.minecraft.client.render.entity.state.ZombieEntityRenderState;
import net.minecraft.util.Identifier;

/** The zombie's body with the Forsaken's own skin: pale, hooded, black-eyed. */
public class ForsakenRenderer extends ZombieEntityRenderer {
	private static final Identifier TEXTURE = DoctorNowhereMod.id("textures/entity/forsaken.png");

	public ForsakenRenderer(EntityRendererFactory.Context ctx) {
		super(ctx);
	}

	@Override
	public Identifier getTexture(ZombieEntityRenderState state) {
		return TEXTURE;
	}
}
