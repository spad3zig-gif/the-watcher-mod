package com.doctornowhere.event;

import com.doctornowhere.entity.Creature;

/**
 * @param minStage earliest stage it can be picked at random (commands ignore this)
 * @param creature the creature it belongs to, or null
 */
public record HorrorEvent(String id, Category category, int minStage, double weight, int cooldownSeconds, Creature creature, Action action) {
	public enum Category { ENVIRONMENT, AUDIO, ENTITY, CHAT, MAJOR, CHAIN }

	@FunctionalInterface
	public interface Action {
		/** @return false if the surroundings do not suit it; the director then tries another event. */
		boolean run(HorrorContext ctx);
	}
}
