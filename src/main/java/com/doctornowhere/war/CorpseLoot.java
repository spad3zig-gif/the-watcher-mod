package com.doctornowhere.war;

import com.doctornowhere.entity.SoldierEntity;
import net.minecraft.item.ItemStack;

import java.util.List;

/** What somebody has on them while they are still alive to miss it. */
public final class CorpseLoot {
	private CorpseLoot() {}

	public static List<ItemStack> of(SoldierEntity s) {
		return s.getCommandTags().contains("robbed") ? List.of() : Loot.pockets(s, s.getRandom());
	}
}
