package com.watcherbattles;

import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** What the plan may know about the battle it is for. */
public interface BattleView {
	War battles$war();

	ServerWorld battles$world();

	WarMap.Site battles$site();

	Faction battles$attacker();

	Faction battles$defender();

	/** The direction they come from, seen from the middle of town. */
	double battles$from();

	/** They come round to the side where the ground is better. */
	void battles$from(double angle);

	int battles$age();

	/** Attackers who have not been sent in yet. */
	int battles$left();

	Set<UUID> battles$mine();

	List<Vec3d> battles$points();

	/** How far gone each of them is, from 0 to 1. */
	double[] battles$held();

	int battles$size();

	void battles$enlist(SoldierEntity s);

	/** More of them, for later. */
	void battles$draft(int n);

	/** Whether there is a side of town that an army could come up to on foot. */
	boolean battles$dry();
}
