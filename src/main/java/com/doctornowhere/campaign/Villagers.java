package com.doctornowhere.campaign;

import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.war.War;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.entity.passive.IronGolemEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The villages that were here before any of this. They belong to nobody and want no part in it: they ring the bell and go inside. */
public final class Villagers {
	private final Campaign c;
	private final Map<UUID, Long> rung = new HashMap<>();
	/** How often somebody has rung a bell. */
	public int bells;

	Villagers(Campaign c) {
		this.c = c;
	}

	/** Every few seconds, wherever somebody is. */
	void second() {
		if (c.save.clock % 4 != 1 || !c.settings().villagersHide) return;
		for (ServerPlayerEntity p : c.world.getPlayers()) {
			List<VillagerEntity> people = c.world.getEntitiesByClass(VillagerEntity.class, p.getBoundingBox().expand(64, 30, 64), v -> v.isAlive() && !v.isBaby());
			if (people.isEmpty()) continue;
			VillagerEntity one = people.get(0);
			boolean loud = false;
			for (Engagement e : c.save.fights) loud |= e.field != null && !e.over && Math.hypot(e.x - one.getX(), e.z - one.getZ()) < 130;
			List<SoldierEntity> near = c.world.getEntitiesByClass(SoldierEntity.class, one.getBoundingBox().expand(58, 30, 58), s -> s.isAlive() && s.role().fights);
			for (SoldierEntity s : near) loud |= s.getTarget() != null || s.faction().hostileToStrangers() && s.squaredDistanceTo(one) < 44 * 44;
			if (!loud) continue;
			long now = c.world.getTime();
			for (VillagerEntity v : people) v.getBrain().remember(MemoryModuleType.HEARD_BELL_TIME, now); // the game itself does the rest
			if (now - rung.getOrDefault(p.getUuid(), -9999L) > 1200) {
				bells++;
				for (int i = 0; i < 3; i++) com.doctornowhere.war.Roads.later(1 + i * 14, () -> c.world.playSound(null, one.getBlockPos(), SoundEvents.BLOCK_BELL_USE, SoundCategory.NEUTRAL, 2.4F, 1F));
			}
			rung.put(p.getUuid(), now);
			for (IronGolemEntity g : c.world.getEntitiesByClass(IronGolemEntity.class, one.getBoundingBox().expand(48, 20, 48), g -> g.isAlive() && g.getTarget() == null)) {
				SoldierEntity worst = null;
				for (SoldierEntity s : near) if (s.faction().hostileToStrangers() && s.stance() != SoldierEntity.DOWN && s.squaredDistanceTo(g) < 24 * 24 && (worst == null || s.squaredDistanceTo(g) < worst.squaredDistanceTo(g))) worst = s;
				if (worst != null) g.setTarget(worst);
			}
		}
	}
}
