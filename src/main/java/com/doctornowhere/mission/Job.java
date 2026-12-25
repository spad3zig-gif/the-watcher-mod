package com.doctornowhere.mission;

/** What somebody does in a squad. One of each. */
public enum Job {
	MEDIC("Medic", "Treats wounds in half the time, gets people up twice as fast, and sees how everybody in the squad is doing."),
	ENGINEER("Engineer", "Sets charges, opens locks and repairs in half the time. Sees mines and traps before stepping on them."),
	SCOUT("Scout", "Is noticed from two thirds of the distance. Whoever he looks at down a scope is marked for the squad."),
	GUNNER("Gunner", "Machine guns and submachine guns kick half as much, and reload faster."),
	BREACHER("Breacher", "Goes in first: a quarter less damage from bullets and claws within ten steps of an enemy."),
	LEADER("Leader", "Two soldiers come along on every mission and do what he says. People near him keep their nerve.");

	public final String title, does;

	Job(String title, String does) {
		this.title = title;
		this.does = does;
	}

	public static Job by(String s) {
		for (Job j : values()) if (j.name().equalsIgnoreCase(s)) return j;
		return null;
	}
}
