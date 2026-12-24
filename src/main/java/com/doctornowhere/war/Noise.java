package com.doctornowhere.war;

import net.minecraft.entity.LivingEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** How loud each player has been lately. The monsters listen to this. */
public final class Noise {
	private static final Map<UUID, Double> LEVEL = new HashMap<>();

	private Noise() {}

	public static void make(ServerWorld w, Vec3d at, double loud, LivingEntity by) {
		com.doctornowhere.entity.Instinct.heard(w, at, loud, by);
		for (ServerPlayerEntity p : w.getPlayers()) {
			double d = Math.sqrt(p.squaredDistanceTo(at));
			if (d < loud) LEVEL.merge(p.getUuid(), (by == p ? 1.0 : 0.25) * (1 - d / loud) * loud / 60, (a, b) -> Math.min(12, a + b));
		}
	}

	/** 0 is silent, 12 is a battle. */
	public static double of(ServerPlayerEntity p) {
		return LEVEL.getOrDefault(p.getUuid(), 0.0);
	}

	/** Once a second. */
	public static void fade() {
		LEVEL.replaceAll((k, v) -> v * 0.985 - 0.01);
		LEVEL.values().removeIf(v -> v <= 0);
	}
}
