package com.doctornowhere.entity;

public enum Creature {
	PALE_WITNESS("pale_witness", "Pale Witness", 0.8F, 3.8F, 0.30, "sting"),
	HOLLOW_SWARM("hollow_swarm", "Hollow Swarm", 1.8F, 1.6F, 0.42, "swarm"),
	THE_REMNANT("the_remnant", "Remnant", 0.7F, 2.0F, 0.20, "whisper"),
	SKYBOUND("skybound", "Skybound", 1.2F, 7.4F, 0.28, "skybound"),
	DAYSTAR("daystar", "Daystar", 0.6F, 3.2F, 0.22, "daystar");

	public final String id;
	public final String displayName;
	public final float width;
	public final float height;
	public final double speed;
	/** Key in sounds.json. */
	public final String sound;

	Creature(String id, String displayName, float width, float height, double speed, String sound) {
		this.id = id;
		this.displayName = displayName;
		this.width = width;
		this.height = height;
		this.speed = speed;
		this.sound = sound;
	}

	public static Creature byId(String id) {
		for (Creature c : values()) if (c.id.equals(id)) return c;
		return null;
	}
}
