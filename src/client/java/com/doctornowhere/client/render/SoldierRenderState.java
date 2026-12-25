package com.doctornowhere.client.render;

import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.war.Faction;
import net.minecraft.client.render.entity.state.LivingEntityRenderState;
import net.minecraft.client.render.item.ItemRenderState;

public class SoldierRenderState extends LivingEntityRenderState {
	public Faction faction = Faction.FREE_CAMPS;
	public SoldierEntity.Role role = SoldierEntity.Role.REGULAR;
	public int kit;
	public boolean veteran;
	public int look, limbs, stance, offset, feel;
	public boolean gun, armed, shade, talk;
	public float swing, limp;
	public com.doctornowhere.client.model.Gait gait = new com.doctornowhere.client.model.Gait();
	public final ItemRenderState held = new ItemRenderState();
}
