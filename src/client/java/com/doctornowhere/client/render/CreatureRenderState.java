package com.doctornowhere.client.render;

import net.minecraft.client.render.entity.state.LivingEntityRenderState;

public class CreatureRenderState extends LivingEntityRenderState {
	/** 0 = not there, 1 = fully there. */
	public float fade = 1;
	public boolean leaving;
	public boolean speaking;
	public boolean hunting;
	/** Different per entity so a group never moves in step. */
	public float offset;
}
