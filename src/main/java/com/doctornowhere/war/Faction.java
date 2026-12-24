package com.doctornowhere.war;

import net.minecraft.block.Block;
import net.minecraft.block.Blocks;

import java.util.Locale;

/** The fifteen sides of the war. Everything that makes one different from another starts here. */
public enum Faction {
	COLLECTORS("The Collectors", 0x8C1C1C, Attitude.SHOOT, "They no longer know who gives the orders",
			new Style(Blocks.GRAY_CONCRETE, Blocks.LIGHT_GRAY_CONCRETE, Blocks.POLISHED_DEEPSLATE, Blocks.SMOOTH_STONE, Blocks.POLISHED_DEEPSLATE_STAIRS, Blocks.POLISHED_DEEPSLATE_SLAB, Blocks.IRON_BARS, Blocks.IRON_DOOR, Blocks.REDSTONE_LAMP, Blocks.IRON_BARS, Blocks.GRAVEL, Blocks.GRAY_CONCRETE, Blocks.RED_WOOL, Roof.FLAT),
			new String[]{"Holding", "Compound", "Intake", "Station", "Processing"}, new String[]{"One", "Four", "Seven", "Nine", "Twelve", "Nineteen", "Thirty"}),
	FORSAKEN("The Forsaken", 0x4A3B4F, Attitude.KIDNAP, "They were villagers the war forgot",
			new Style(Blocks.DARK_OAK_PLANKS, Blocks.STRIPPED_DARK_OAK_LOG, Blocks.DARK_OAK_LOG, Blocks.SPRUCE_PLANKS, Blocks.DARK_OAK_STAIRS, Blocks.DARK_OAK_SLAB, Blocks.IRON_BARS, Blocks.DARK_OAK_DOOR, Blocks.SOUL_LANTERN, Blocks.DARK_OAK_FENCE, Blocks.ROOTED_DIRT, Blocks.PACKED_MUD, Blocks.BLACK_WOOL, Roof.GABLE),
			new String[]{"Mother's", "Pale", "Kneeling", "Quiet", "Hollow"}, new String[]{"Rest", "Fold", "Throat", "Supper", "Cradle", "Mercy"}),
	FREE_CAMPS("The Free Camps", 0x4F8A3C, Attitude.WELCOME, "One camp has not answered the radio in weeks",
			new Style(Blocks.SPRUCE_PLANKS, Blocks.OAK_PLANKS, Blocks.STRIPPED_SPRUCE_LOG, Blocks.OAK_PLANKS, Blocks.SPRUCE_STAIRS, Blocks.SPRUCE_SLAB, Blocks.GLASS_PANE, Blocks.SPRUCE_DOOR, Blocks.LANTERN, Blocks.SPRUCE_FENCE, Blocks.COARSE_DIRT, Blocks.DIRT_PATH, Blocks.GREEN_WOOL, Roof.TENT),
			new String[]{"Camp", "Fort", "Stop", "Shelter"}, new String[]{"Lucky", "Tomorrow", "Hadley", "Second Chance", "Birch", "Nowhere", "Marlow"}),
	NINTH_DIVISION("The Ninth Division", 0x6B6B2E, Attitude.TOLERATE, "Their orders arrive on a radio with no sender",
			new Style(Blocks.GREEN_TERRACOTTA, Blocks.GREEN_CONCRETE, Blocks.STONE_BRICKS, Blocks.POLISHED_ANDESITE, Blocks.STONE_BRICK_STAIRS, Blocks.STONE_BRICK_SLAB, Blocks.GLASS_PANE, Blocks.SPRUCE_DOOR, Blocks.LANTERN, Blocks.STONE_BRICK_WALL, Blocks.GRAVEL, Blocks.ANDESITE, Blocks.GREEN_WOOL, Roof.CRENEL),
			new String[]{"Firebase", "Post", "Garrison", "Depot"}, new String[]{"Ajax", "Bravo", "Cedar", "Delta", "Easy", "Foxglove", "Granite"}),
	LANTERN_GUARD("The Lantern Guard", 0xE8C14A, Attitude.WELCOME, "They count the lamps because something counts them too",
			new Style(Blocks.CALCITE, Blocks.SMOOTH_QUARTZ, Blocks.POLISHED_DIORITE, Blocks.BIRCH_PLANKS, Blocks.QUARTZ_STAIRS, Blocks.QUARTZ_SLAB, Blocks.YELLOW_STAINED_GLASS_PANE, Blocks.BIRCH_DOOR, Blocks.LANTERN, Blocks.DIORITE_WALL, Blocks.POLISHED_DIORITE, Blocks.CALCITE, Blocks.YELLOW_WOOL, Roof.PYRAMID),
			new String[]{"High", "Bright", "Last", "Long"}, new String[]{"Wick", "Beacon", "Candle", "Watch", "Vigil", "Lamp"}),
	SALT_REPUBLIC("The Salt Republic", 0x2FA8A0, Attitude.WELCOME, "They sell to both sides of every battle",
			new Style(Blocks.SMOOTH_SANDSTONE, Blocks.CUT_SANDSTONE, Blocks.CHISELED_SANDSTONE, Blocks.SMOOTH_RED_SANDSTONE, Blocks.SMOOTH_SANDSTONE_STAIRS, Blocks.SMOOTH_SANDSTONE_SLAB, Blocks.CYAN_STAINED_GLASS_PANE, Blocks.ACACIA_DOOR, Blocks.LANTERN, Blocks.SANDSTONE_WALL, Blocks.SMOOTH_SANDSTONE, Blocks.CUT_SANDSTONE, Blocks.CYAN_WOOL, Roof.DOME),
			new String[]{"Al-", "White", "Dry", "Bitter"}, new String[]{"Harrow", "Scale", "Market", "Pan", "Well", "Measure"}),
	HOLLOW_CROWN("The Hollow Crown", 0x7A1F3D, Attitude.TOLERATE, "The throne is empty and they talk to it",
			new Style(Blocks.STONE_BRICKS, Blocks.CRACKED_STONE_BRICKS, Blocks.CHISELED_STONE_BRICKS, Blocks.DARK_OAK_PLANKS, Blocks.STONE_BRICK_STAIRS, Blocks.STONE_BRICK_SLAB, Blocks.RED_STAINED_GLASS_PANE, Blocks.DARK_OAK_DOOR, Blocks.LANTERN, Blocks.STONE_BRICK_WALL, Blocks.COBBLESTONE, Blocks.STONE_BRICKS, Blocks.RED_WOOL, Roof.CRENEL),
			new String[]{"King's", "Queen's", "Saint", "Regent's"}, new String[]{"Absence", "Seat", "Oath", "Hollow", "Keep", "Garland"}),
	VESPER_INSTITUTE("The Vesper Institute", 0xDDE8F0, Attitude.WELCOME, "They made at least one of the monsters",
			new Style(Blocks.WHITE_CONCRETE, Blocks.QUARTZ_BLOCK, Blocks.LIGHT_GRAY_CONCRETE, Blocks.POLISHED_DIORITE, Blocks.SMOOTH_QUARTZ_STAIRS, Blocks.SMOOTH_QUARTZ_SLAB, Blocks.LIGHT_BLUE_STAINED_GLASS_PANE, Blocks.IRON_DOOR, Blocks.SEA_LANTERN, Blocks.IRON_BARS, Blocks.WHITE_CONCRETE, Blocks.LIGHT_GRAY_CONCRETE, Blocks.LIGHT_BLUE_WOOL, Roof.GLASS),
			new String[]{"Ward", "Annex", "Theatre", "Wing"}, new String[]{"Six", "Anneliese", "Cold", "Eleven", "Remedy", "Ash"}),
	IRONMOUTH_UNION("The Ironmouth Union", 0xB5651D, Attitude.TOLERATE, "They dug into something and sealed it again",
			new Style(Blocks.DEEPSLATE_BRICKS, Blocks.CUT_COPPER, Blocks.DEEPSLATE_TILES, Blocks.POLISHED_DEEPSLATE, Blocks.DEEPSLATE_TILE_STAIRS, Blocks.DEEPSLATE_TILE_SLAB, Blocks.ORANGE_STAINED_GLASS_PANE, Blocks.SPRUCE_DOOR, Blocks.LANTERN, Blocks.DEEPSLATE_BRICK_WALL, Blocks.COBBLED_DEEPSLATE, Blocks.TUFF, Blocks.ORANGE_WOOL, Roof.GABLE),
			new String[]{"Shaft", "Forge", "Lode", "Anvil"}, new String[]{"Thirteen", "Redwall", "Deep", "Hammer", "Cinder", "Black Lung"}),
	DROWNED_FLEET("The Drowned Fleet", 0x1F4E79, Attitude.TOLERATE, "They will not say what sank the ships",
			new Style(Blocks.PRISMARINE_BRICKS, Blocks.STRIPPED_OAK_LOG, Blocks.OAK_LOG, Blocks.OAK_PLANKS, Blocks.DARK_PRISMARINE_STAIRS, Blocks.DARK_PRISMARINE_SLAB, Blocks.BLUE_STAINED_GLASS_PANE, Blocks.OAK_DOOR, Blocks.LANTERN, Blocks.OAK_FENCE, Blocks.SAND, Blocks.OAK_PLANKS, Blocks.BLUE_WOOL, Roof.GABLE),
			new String[]{"Port", "Wreck of the", "Anchor", "Berth"}, new String[]{"Sorrow", "Meridian", "Constance", "Grey Mary", "Undertow", "Salvage"}),
	PALE_ROAD("The Pale Road", 0xC9B18A, Attitude.WELCOME, "They follow a route none of them chose",
			new Style(Blocks.STRIPPED_BIRCH_LOG, Blocks.BIRCH_PLANKS, Blocks.STRIPPED_OAK_LOG, Blocks.BIRCH_PLANKS, Blocks.BIRCH_STAIRS, Blocks.BIRCH_SLAB, Blocks.BROWN_STAINED_GLASS_PANE, Blocks.BIRCH_DOOR, Blocks.LANTERN, Blocks.BIRCH_FENCE, Blocks.DIRT_PATH, Blocks.GRAVEL, Blocks.BROWN_WOOL, Roof.TENT),
			new String[]{"Mile", "Halt", "Crossing", "Wagon"}, new String[]{"Forty", "Three Hundred", "Dust", "Tally", "Zero", "Ransom"}),
	HEARTHLESS("The Hearthless", 0x3A2A22, Attitude.HUNT, "They remember every person they ate",
			new Style(Blocks.BLACKSTONE, Blocks.STRIPPED_MANGROVE_LOG, Blocks.BASALT, Blocks.MUD_BRICKS, Blocks.BLACKSTONE_STAIRS, Blocks.BLACKSTONE_SLAB, Blocks.IRON_BARS, Blocks.MANGROVE_DOOR, Blocks.CAMPFIRE, Blocks.MANGROVE_FENCE, Blocks.MUD, Blocks.PACKED_MUD, Blocks.BROWN_WOOL, Roof.BROKEN),
			new String[]{"The", "Old", "Our"}, new String[]{"Larder", "Table", "Hearth", "Smokehouse", "Family", "Kitchen"}),
	BLACK_ORCHARD("The Black Orchard", 0x2E5E2E, Attitude.TOLERATE, "The best fruit grows over the graves",
			new Style(Blocks.OAK_PLANKS, Blocks.MOSSY_COBBLESTONE, Blocks.OAK_LOG, Blocks.OAK_PLANKS, Blocks.OAK_STAIRS, Blocks.OAK_SLAB, Blocks.GREEN_STAINED_GLASS_PANE, Blocks.OAK_DOOR, Blocks.LANTERN, Blocks.OAK_FENCE, Blocks.GRASS_BLOCK, Blocks.DIRT_PATH, Blocks.LIME_WOOL, Roof.GABLE),
			new String[]{"Sweet", "Low", "Widow's", "Good"}, new String[]{"Harvest", "Acre", "Root", "Bough", "Windfall", "Cellar"}),
	ALDER_RANGERS("The Alder Rangers", 0x3E6B4F, Attitude.TOLERATE, "They mark trees that were not there before",
			new Style(Blocks.STRIPPED_SPRUCE_WOOD, Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_LOG, Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_STAIRS, Blocks.SPRUCE_SLAB, Blocks.GLASS_PANE, Blocks.SPRUCE_DOOR, Blocks.LANTERN, Blocks.SPRUCE_FENCE, Blocks.PODZOL, Blocks.COARSE_DIRT, Blocks.GREEN_WOOL, Roof.LEAF),
			new String[]{"Tall", "Bone", "Deer", "Silent"}, new String[]{"Alder", "Stand", "Blind", "Trail", "Notch", "Crown"}),
	GLASS_EYE("The Glass Eye Bureau", 0x6E7B8B, Attitude.WELCOME, "They have a file on you from before you arrived",
			new Style(Blocks.LIGHT_GRAY_CONCRETE, Blocks.STONE, Blocks.SMOOTH_STONE, Blocks.POLISHED_ANDESITE, Blocks.POLISHED_ANDESITE_STAIRS, Blocks.SMOOTH_STONE_SLAB, Blocks.GRAY_STAINED_GLASS_PANE, Blocks.IRON_DOOR, Blocks.SEA_LANTERN, Blocks.IRON_BARS, Blocks.SMOOTH_STONE, Blocks.POLISHED_ANDESITE, Blocks.GRAY_WOOL, Roof.FLAT),
			new String[]{"Office", "Registry", "Bureau", "Annexe"}, new String[]{"North", "Forty-One", "Records", "Of Names", "Eyes", "B"}),
	/** Places kept for sides that players start. Nobody has them until then. */
	OWN_1("Free Company One", 0x4C86C6, Attitude.TOLERATE, "Somebody you know started it", FREE_CAMPS.style, new String[]{"Camp"}, new String[]{"One"}),
	OWN_2("Free Company Two", 0xC65B4C, Attitude.TOLERATE, "Somebody you know started it", FREE_CAMPS.style, new String[]{"Camp"}, new String[]{"Two"}),
	OWN_3("Free Company Three", 0x57B06A, Attitude.TOLERATE, "Somebody you know started it", FREE_CAMPS.style, new String[]{"Camp"}, new String[]{"Three"}),
	OWN_4("Free Company Four", 0xC6A24C, Attitude.TOLERATE, "Somebody you know started it", FREE_CAMPS.style, new String[]{"Camp"}, new String[]{"Four"}),
	OWN_5("Free Company Five", 0x9A62C6, Attitude.TOLERATE, "Somebody you know started it", FREE_CAMPS.style, new String[]{"Camp"}, new String[]{"Five"}),
	OWN_6("Free Company Six", 0x4CB8BC, Attitude.TOLERATE, "Somebody you know started it", FREE_CAMPS.style, new String[]{"Camp"}, new String[]{"Six"});

	public enum Attitude { WELCOME, TOLERATE, SHOOT, KIDNAP, HUNT }

	public enum Roof { FLAT, GABLE, TENT, CRENEL, PYRAMID, DOME, GLASS, BROKEN, LEAF }

	public record Style(Block wall, Block wall2, Block trim, Block floor, Block stairs, Block slab, Block window, Block door, Block light, Block fence, Block ground, Block path, Block cloth, Roof roof) {}

	public final String title;
	/** Map color, no alpha. */
	public final int color;
	public final Attitude attitude;
	public final String secret;
	public final Style style;
	public final String id;
	private final String[] first, second;

	Faction(String title, int color, Attitude attitude, String secret, Style style, String[] first, String[] second) {
		this.title = title;
		this.color = color;
		this.attitude = attitude;
		this.secret = secret;
		this.style = style;
		this.first = first;
		this.second = second;
		this.id = name().toLowerCase(Locale.ROOT);
	}

	public boolean hostileToStrangers() {
		return attitude == Attitude.SHOOT || attitude == Attitude.KIDNAP || attitude == Attitude.HUNT;
	}

	public String townName(long h) {
		String a = first[(int) Math.floorMod(h, first.length)], b = second[(int) Math.floorMod(h >>> 13, second.length)];
		return a.endsWith("-") ? a + b : a + " " + b;
	}

	/** Every place there is, and the fifteen that have always been there. */
	public static final Faction[] EVERY = values(), ALL = java.util.Arrays.copyOf(EVERY, 15);

	public static Faction at(int ordinal) {
		return EVERY[Math.floorMod(ordinal, EVERY.length)];
	}

	/** Whether it is one that players started. */
	public boolean players() {
		return ordinal() >= ALL.length;
	}

	/** Whose uniforms, voices and habits they have. */
	public Faction look() {
		return players() ? FREE_CAMPS : this;
	}

	public static Faction byId(String id) {
		for (Faction f : EVERY) if (f.id.equals(id)) return f;
		return null;
	}
}
