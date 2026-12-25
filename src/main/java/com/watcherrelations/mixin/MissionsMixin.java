package com.watcherrelations.mixin;

import com.doctornowhere.mission.Missions;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import com.watcherrelations.Relations;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Whether there is work for somebody is a question of its own. */
@Mixin(value = Missions.class, remap = false)
public abstract class MissionsMixin {
	@Redirect(method = {"board", "act"}, at = @At(value = "INVOKE", target = "Lcom/doctornowhere/war/War;angryTo"), remap = false)
	private static boolean watcherRelations$work(War war, Faction f, ServerPlayerEntity p) {
		Boolean b = Relations.door(p.getUuid(), f, Relations.Door.MISSIONS);
		return b != null ? !b : war.angryTo(f, p);
	}
}
