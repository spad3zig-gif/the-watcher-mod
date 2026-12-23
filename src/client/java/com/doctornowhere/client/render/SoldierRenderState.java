package com.doctornowhere.client.render;

import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.war.Faction;
import net.minecraft.client.render.entity.state.LivingEntityRenderState;
import net.minecraft.client.render.item.ItemRenderState;

public class SoldierRenderState extends LivingEntityRenderState {
	public Faction faction = Faction.FREE_CAMPS;
	public SoldierEntity.Role role = SoldierEntity.Role.REGULAR;
	public int look, limbs, stance, offset;
	public boolean gun, armed, shade;
	public float swing;
	public final ItemRenderState held = new ItemRenderState();
}
