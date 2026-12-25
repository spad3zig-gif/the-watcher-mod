package com.doctornowhere.story;

/**
 * Everything worth a line on the advancements page. tools/gen_feats.py reads this list and writes the files Minecraft
 * wants, so there is one place to change them. The first ten are what a new player is led through.
 */
public enum Feat {
	ROOT("", "The Watcher", "The war is eleven years old", "doctor_nowhere:war_map", "task", "began", 1),

	BANDAGE("ROOT", "Still here", "Stop your own bleeding", "doctor_nowhere:bandage", "task", "bandaged", 1),
	LIGHTS("BANDAGE", "Lights down the road", "Get to a town", "minecraft:lantern", "task", "town", 1),
	WORK("LIGHTS", "Something to do", "Finish some work from a notice board", "minecraft:bread", "task", "work", 1),
	CHEST("LIGHTS", "Nobody minds", "Take something out of a chest in a town", "minecraft:chest", "task", "chest", 1),
	ARMED("CHEST", "Not with a pistol", "Get hold of a bigger gun", "doctor_nowhere:rifle", "task", "armed", 1),
	NIGHT("LIGHTS", "Somebody else's roof", "Be inside a town from dark to morning", "minecraft:red_bed", "task", "night", 1),
	NAMES("LIGHTS", "More names on the map", "Find three towns", "doctor_nowhere:war_map", "task", "names", 3),
	MISSION("WORK", "They pay better for this", "Finish a mission", "minecraft:emerald", "task", "mission", 1),
	SIDE("WORK", "Us and them", "Join a side, or have one that trusts you", "minecraft:white_banner", "task", "side", 1),
	BATTLE("NIGHT", "What it is like", "Be at a battle until it is over", "doctor_nowhere:rounds", "task", "battle", 1),

	HELD("BATTLE", "It held", "Help a town stay what it was", "minecraft:stone_bricks", "task", "held", 1),
	TAKEN("BATTLE", "It fell", "Help take a town", "minecraft:ladder", "task", "taken", 1),
	BATTLES("HELD", "The same faces, fewer of them", "Be at ten battles", "minecraft:iron_chestplate", "goal", "battle", 10),
	MISSIONS("MISSION", "They ask for you by name", "Finish ten missions", "minecraft:emerald_block", "goal", "mission", 10),
	SQUAD("MISSION", "Not alone", "Be in a squad with somebody", "minecraft:leather_boots", "task", "squad", 1),
	SKILL("MISSIONS", "Good at something", "Bring a skill to level ten", "minecraft:target", "goal", "skill", 1),
	LAND("WORK", "A square of mud", "Buy a piece of land", "minecraft:iron_shovel", "task", "land", 1),
	JAIL("SIDE", "Behind the wire", "Be taken to a prison camp", "minecraft:iron_bars", "task", "jailed", 1),
	ESCAPE("JAIL", "Out", "Get out of a camp without anybody's leave", "minecraft:wooden_shovel", "challenge", "escaped", 1),
	TRAIN("NAMES", "All aboard", "Ride a train", "minecraft:rail", "task", "train", 1),
	WRECK("TRAIN", "Off the rails", "Be there when a train leaves the line", "minecraft:coal", "task", "wreck", 1),
	SHIP("NAMES", "A passage", "Sail from one harbor to another", "minecraft:oak_boat", "task", "sailed", 1),
	SUNK("SHIP", "She went down", "Watch a ship sink", "minecraft:nautilus_shell", "task", "sunk", 1),
	BLOCKADE("SHIP", "They eat again", "Break a blockade", "minecraft:cod", "goal", "blockade", 1),
	VAULT("NAMES", "Whoever closed this", "Stand in the vault of a deep bunker", "minecraft:iron_door", "goal", "vault", 1),
	FLIGHT("VAULT", "Ten seconds for the blades", "Fly a helicopter", "minecraft:feather", "challenge", "flew", 1),

	MONSTER("ROOT", "It can be killed", "Kill one of them", "minecraft:bone", "task", "monster", 1),
	MONSTERS("MONSTER", "They step around you now", "Kill twenty-five of them", "minecraft:skeleton_skull", "goal", "monster", 25),
	OLD("MONSTERS", "It had a name", "Kill an old one", "minecraft:wither_rose", "challenge", "old", 1),
	NEST("MONSTER", "Something died in the ground", "Destroy a nest", "minecraft:sculk", "goal", "nest", 1),
	SIEGE("MONSTER", "Until it got light", "Hold a town against all of them", "minecraft:campfire", "goal", "siege", 1),
	HALLS("ROOT", "You have been here before", "Find the way out of the halls", "minecraft:yellow_wool", "task", "halls", 1),
	FRIEND("HALLS", "That was not him", "Follow a friend", "minecraft:oak_sign", "task", "friend", 1),
	NOTES("ROOT", "Somebody wrote it down", "Find ten pieces of the truth", "doctor_nowhere:note", "goal", "notes", 10),
	TRUTH("NOTES", "All forty", "Find every one of them", "doctor_nowhere:tape", "challenge", "notes", 40),

	CAPITAL("SIDE", "One crown less", "Take the capital of an enemy with your side", "minecraft:golden_helmet", "goal", "capital", 1),
	WON("CAPITAL", "Bells", "Your side has won the war", "minecraft:bell", "challenge", "won", 1),
	PEACE("SIDE", "Paper", "Bring them to one table", "minecraft:writable_book", "challenge", "peace", 1),
	QUIET("TRUTH", "It lay down", "You asked it to", "minecraft:white_candle", "challenge", "quiet", 1),
	RISE("TRUTH", "It stood up", "You asked it to", "minecraft:black_candle", "challenge", "rise", 1),
	LOST("SIDE", "The last town", "See your side end", "minecraft:black_banner", "goal", "lost", 1);

	/** What a new player is led through, in this order. */
	static final Feat[] FIRST = {BANDAGE, LIGHTS, WORK, CHEST, ARMED, NIGHT, NAMES, MISSION, SIDE, BATTLE};

	public final String parent, title, text, icon, frame, key;
	public final int need;

	Feat(String parent, String title, String text, String icon, String frame, String key, int need) {
		this.parent = parent;
		this.title = title;
		this.text = text;
		this.icon = icon;
		this.frame = frame;
		this.key = key;
		this.need = need;
	}

	String id() {
		return "war/" + name().toLowerCase(java.util.Locale.ROOT);
	}
}
