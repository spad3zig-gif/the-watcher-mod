package com.watcherrelations.mixin;

import com.doctornowhere.mission.Armories;
import com.doctornowhere.war.Faction;
import com.watcherrelations.Relations;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Map;

/** Asking at the iron door. The key, the pick and the charge work as they always have. */
@Mixin(value = Armories.class, remap = false)
public abstract class ArmoriesMixin {
	@Redirect(method = "act", at = @At(value = "INVOKE", target = "Ljava/util/Map;getOrDefault(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;", ordinal = 0), remap = false)
	private static Object watcherRelations$ask(Map<Object, Object> standing, Object faction, Object or, ServerPlayerEntity p, String what) {
		Boolean b = Relations.door(p.getUuid(), Faction.byId(String.valueOf(faction)), Relations.Door.ARMORY);
		return b == null ? standing.getOrDefault(faction, or) : (Object) (b ? 100 : -100);
	}
}
