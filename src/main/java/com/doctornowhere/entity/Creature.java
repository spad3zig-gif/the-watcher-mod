package com.doctornowhere.entity;

public enum Creature {
	PALE_WITNESS("pale_witness", "Pale Witness", 0.8F, 3.8F, 0.30, "sting"),
	HOLLOW_SWARM("hollow_swarm", "Hollow Swarm", 1.8F, 1.6F, 0.42, "swarm"),
	THE_REMNANT("the_remnant", "Remnant", 0.7F, 2.0F, 0.20, "whisper"),
	SKYBOUND("skybound", "Skybound", 1.2F, 8.0F, 0.28, "skybound"),
	DAYSTAR("daystar", "Daystar", 0.6F, 3.3F, 0.22, "daystar"),
	/** Runs you down on all fours. */
	THE_MAW("the_maw", "Maw", 1.3F, 1.5F, 0.40, "maw"),
	/** Slow, loud, and does not stop. */
	THE_CHOIR("the_choir", "Choir", 1.5F, 2.9F, 0.21, "choir"),
	/** Moves only while you are not looking, and then very fast. */
	THE_TENANT("the_tenant", "Tenant", 0.8F, 2.6F, 0.46, "tenant"),
	/** Four arms, needles for fingers. Throws a thread and reels you in. */
	THE_STITCHER("the_stitcher", "Stitcher", 0.9F, 3.1F, 0.27, "stitcher"),
	/** Weeps with its face covered. Leave it alone. */
	THE_MOURNER("the_mourner", "Mourner", 0.8F, 2.3F, 0.36, "mourner"),
	/** Holds doors open. Where they go is up to him. */
	THE_USHER("the_usher", "Usher", 0.7F, 3.0F, 0.28, "usher"),
	/** Several dogs that have become one. Follows blood. */
	THE_KENNEL("the_kennel", "Kennel", 1.7F, 1.7F, 0.44, "kennel"),
	/** Copies you from a distance, a little better every time. */
	THE_UNDERSTUDY("the_understudy", "Understudy", 0.6F, 1.95F, 0.33, "tenant"),
	/** A burned-out tank with its crew still in it. */
	THE_WIDOW_MACHINE("the_widow_machine", "Widow Machine", 3.0F, 2.6F, 0.21, "widow"),
	/** Makes no sound, and takes yours. */
	THE_QUIET("the_quiet", "Quiet", 0.7F, 2.9F, 0.34, "beat");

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

	/** Height of the face above the feet, for looking through windows. */
	public float face() {
		return switch (this) {
			case PALE_WITNESS -> 3.4F;
			case HOLLOW_SWARM, THE_MAW -> 1.1F;
			case THE_REMNANT -> 1.8F;
			case SKYBOUND -> 7.2F;
			case DAYSTAR -> 3.0F;
			case THE_CHOIR -> 2.7F;
			case THE_TENANT -> 2.2F;
			case THE_STITCHER -> 2.9F;
			case THE_MOURNER -> 2.05F;
			case THE_USHER -> 2.7F;
			case THE_KENNEL -> 1.3F;
			case THE_UNDERSTUDY -> 1.72F;
			case THE_WIDOW_MACHINE -> 2.2F;
			case THE_QUIET -> 2.5F;
		};
	}

	/** A diamond sword does 7, so even the smallest takes a long fight; a gun does far better. */
	public float health() {
		return switch (this) {
			case HOLLOW_SWARM, THE_REMNANT -> 100;
			case THE_MOURNER -> 130;
			case PALE_WITNESS, DAYSTAR, THE_TENANT -> 150;
			case THE_STITCHER -> 210;
			case THE_MAW -> 180;
			case THE_CHOIR -> 270;
			case SKYBOUND -> 360;
			case THE_USHER -> 160;
			case THE_KENNEL -> 190;
			case THE_UNDERSTUDY -> 120;
			case THE_WIDOW_MACHINE -> 480;
			case THE_QUIET -> 140;
		};
	}

	public static Creature byId(String id) {
		for (Creature c : values()) if (c.id.equals(id)) return c;
		return null;
	}
}
