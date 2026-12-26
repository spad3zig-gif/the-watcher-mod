package com.doctornowhere.client.screen;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.Creature;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

/** Edits this computer's doctor_nowhere.json. Click a setting to step through its values; changes apply at once. */
public class DnConfigScreen extends Screen {
	private record Row(Supplier<String> label, Runnable click) {}

	/** A page always comes with its title, so one can't be added without the other. */
	private record Page(String title, List<Row> rows) {}

	private static final double[] SPEEDS = {0.25, 0.5, 1, 1.5, 2, 3, 5};
	private static final double[] RATES = {0, 0.5, 1, 1.5, 2, 3};
	private final Screen parent;
	private int page;

	public DnConfigScreen(Screen parent) {
		super(Text.translatable("screen.doctor_nowhere.config"));
		this.parent = parent;
	}

	private List<Page> pages() {
		DnConfig c = DnConfig.get();
		List<Page> pages = new ArrayList<>();
		pages.add(new Page("Pacing and events", List.of(
				number("Slow-burn speed", SPEEDS, "x", () -> c.progression.slowBurnSpeed, v -> c.progression.slowBurnSpeed = v),
				number("Corruption speed", RATES, "x", () -> c.progression.corruptionSpeed, v -> c.progression.corruptionSpeed = v),
				number("Shortest event gap", new double[]{30, 60, 150, 300, 600}, "s", () -> c.progression.minimumEventDelaySeconds, v -> {
					c.progression.minimumEventDelaySeconds = (int) v;
					c.progression.maximumEventDelaySeconds = Math.max((int) v, c.progression.maximumEventDelaySeconds);
				}),
				number("Longest event gap", new double[]{120, 300, 540, 900, 1800}, "s", () -> c.progression.maximumEventDelaySeconds, v -> c.progression.maximumEventDelaySeconds = Math.max((int) v, c.progression.minimumEventDelaySeconds)),
				number("Major events", RATES, "x", () -> c.progression.majorEventFrequency, v -> c.progression.majorEventFrequency = v),
				number("Creature sightings", RATES, "x", () -> c.progression.entitySpawnFrequency, v -> c.progression.entitySpawnFrequency = v),
				number("Environment events", RATES, "x", () -> c.environment.frequency, v -> c.environment.frequency = v),
				toggle("Random events", () -> c.progression.enableRandomEvents, v -> c.progression.enableRandomEvents = v),
				toggle("Story events", () -> c.progression.enableStoryEvents, v -> c.progression.enableStoryEvents = v),
				toggle("Environmental details", () -> c.environment.disturbingDetails, v -> c.environment.disturbingDetails = v),
				toggle("Blood in the world", () -> c.environment.bloodLikeEffects, v -> c.environment.bloodLikeEffects = v),
				toggle("Unexplained sounds", () -> c.environment.disturbingAudio, v -> c.environment.disturbingAudio = v),
				toggle("Strange messages", () -> c.chat.enableStrangeMessages, v -> c.chat.enableStrangeMessages = v),
				toggle("System-style messages", () -> c.chat.enableSystemStyleMessages, v -> c.chat.enableSystemStyleMessages = v))));
		for (Creature k : Creature.values()) {
			DnConfig.CreatureSettings s = c.creature(k);
			pages.add(new Page(k.displayName, List.of(
					toggle(k.displayName, () -> s.enabled, v -> s.enabled = v),
					number("Frequency", RATES, "x", () -> s.spawnFrequency, v -> s.spawnFrequency = v),
					number("Aggression", new double[]{0, 0.5, 1, 2, 3}, "x", () -> s.aggression, v -> s.aggression = v),
					number("Closest distance", new double[]{4, 6, 10, 16, 24}, " blocks", () -> s.minimumDistanceFromPlayer, v -> s.minimumDistanceFromPlayer = (int) v),
					number("Max per session", new double[]{0, 5, 10, 20, 40, 100}, "", () -> s.maxAppearancesPerSession, v -> s.maxAppearancesPerSession = (int) v),
					toggle("Talks in chat", () -> s.chatCommunication, v -> s.chatCommunication = v),
					toggle("Environmental events", () -> s.environmentalEvents, v -> s.environmentalEvents = v),
					toggle("Major events", () -> s.majorEvents, v -> s.majorEvents = v))));
		}
		pages.add(new Page("Your home", List.of(
				toggle("Learn where I live", () -> c.home.enabled, v -> c.home.enabled = v),
				number("Home events", RATES, "x", () -> c.home.frequency, v -> c.home.frequency = v),
				toggle("Interrupt my sleep", () -> c.home.interruptSleep, v -> c.home.interruptSleep = v))));
		pages.add(new Page("Outside the game", List.of(
				toggle("Scares outside the game", () -> c.outsideGame.enabled, v -> c.outsideGame.enabled = v),
				number("How often", RATES, "x", () -> c.outsideGame.frequency, v -> c.outsideGame.frequency = v),
				toggle("Figures on my desktop", () -> c.outsideGame.figures, v -> c.outsideGame.figures = v),
				toggle("Notes on my desktop", () -> c.outsideGame.notes, v -> c.outsideGame.notes = v),
				toggle("Faces on my desktop", () -> c.outsideGame.faces, v -> c.outsideGame.faces = v),
				toggle("Mess with the game window", () -> c.outsideGame.moveGameWindow, v -> c.outsideGame.moveGameWindow = v))));
		pages.add(new Page("Voices and friends", List.of(
				toggle("Spoken voices", () -> c.voice.enableVoices, v -> c.voice.enableVoices = v),
				toggle("Voice subtitles", () -> c.voice.subtitles, v -> c.voice.subtitles = v),
				toggle("Answer my chat", () -> c.voice.replyToChat, v -> c.voice.replyToChat = v),
				toggle("Say player names", () -> c.voice.sayPlayerNames, v -> c.voice.sayPlayerNames = v),
				toggle("Players see the same scares", () -> c.multiplayer.sharedScares, v -> c.multiplayer.sharedScares = v),
				number("Shared within", new double[]{16, 32, 48, 96, 256}, " blocks", () -> c.multiplayer.shareRadius, v -> c.multiplayer.shareRadius = (int) v),
				toggle("Follow friends who die", () -> c.multiplayer.followIntoDream, v -> c.multiplayer.followIntoDream = v),
				toggle("Worse when alone", () -> c.multiplayer.aloneIsWorse, v -> c.multiplayer.aloneIsWorse = v))));
		pages.add(new Page("The dream", List.of(
				toggle("Dream after death", () -> c.dream.enabled, v -> c.dream.enabled = v),
				number("Chance per death", new double[]{0.25, 0.5, 0.75, 1}, "", () -> c.dream.chance, v -> c.dream.chance = v),
				number("Wake up after", new double[]{3, 5, 10, 20, 60}, " min", () -> c.dream.maximumMinutes, v -> c.dream.maximumMinutes = (int) v),
				toggle("Creatures in the dream", () -> c.dream.creatures, v -> c.dream.creatures = v),
				toggle("Second death world", () -> c.dream.elsewhere, v -> c.dream.elsewhere = v),
				toggle("A friend who is not one", () -> c.dream.falseFriend, v -> c.dream.falseFriend = v),
				toggle("Rifts in the world", () -> c.dream.rifts, v -> c.dream.rifts = v),
				number("Rift frequency", RATES, "x", () -> c.dream.riftFrequency, v -> c.dream.riftFrequency = v),
				number("Darkness", new double[]{0, 0.5, 1, 1.5, 2}, "x", () -> c.environment.darkness, v -> c.environment.darkness = v))));
		pages.add(new Page("The war", List.of(
				toggle("The war", () -> c.war.enabled, v -> c.war.enabled = v),
				choice("Difficulty", new String[]{"story", "normal", "nightmare"}, () -> c.war.difficulty, v -> c.war.difficulty = v),
				number("Soldiers per side in towns", new double[]{8, 20, 30, 45, 60}, "", () -> c.war.armySize, v -> c.war.armySize = (int) v),
				toggle("Battles", () -> c.war.battles, v -> c.war.battles = v),
				number("How often", RATES, "x", () -> c.war.battleFrequency, v -> c.war.battleFrequency = v),
				toggle("Shells destroy blocks", () -> c.war.blockDamage, v -> c.war.blockDamage = v),
				toggle("Fire spreads", () -> c.war.fireSpreads, v -> c.war.fireSpreads = v),
				toggle("Monsters outside towns", () -> c.war.monstersOutsideTowns, v -> c.war.monstersOutsideTowns = v),
				toggle("Nests", () -> c.war.nests, v -> c.war.nests = v),
				toggle("Big old bunkers", () -> c.war.deepBunkers, v -> c.war.deepBunkers = v),
				number("Helicopters beside them", new double[]{0, 0.5, 1, 3, 9}, "x", () -> c.war.hangars, v -> c.war.hangars = v),
				toggle("Tracks and trails", () -> c.war.tracks, v -> c.war.tracks = v),
				toggle("Towns and roads (new chunks)", () -> c.structures.towns, v -> c.structures.towns = v))));
		pages.add(new Page("Bullets, wounds and looting", List.of(
				number("Players hurt each other", new double[]{0, 0.25, 0.5, 1}, "x", () -> c.war.playerDamage, v -> c.war.playerDamage = v),
				number("Soldiers' bullets hurt you", new double[]{0.05, 0.15, 0.3, 0.5, 1}, "x", () -> c.war.soldierDamage, v -> c.war.soldierDamage = v),
				number("And in a battle", new double[]{0.03, 0.06, 0.1, 0.15, 0.3, 1}, "x", () -> c.war.battleDamage, v -> c.war.battleDamage = v),
				number("Their bullets injure you", new double[]{0, 0.03, 0.08, 0.15, 0.3, 1}, "x", () -> c.war.soldierInjuries, v -> c.war.soldierInjuries = v),
				toggle("Your side forgives you in a battle", () -> c.war.forgiveInBattle, v -> c.war.forgiveInBattle = v),
				toggle("Looting makes towns angry", () -> c.war.lootingAngers, v -> c.war.lootingAngers = v))));
		pages.add(new Page("Monsters", List.of(
				toggle("Monsters act like animals", () -> c.monsters.realistic, v -> c.monsters.realistic = v),
				toggle("They hunt in packs", () -> c.monsters.packs, v -> c.monsters.packs = v),
				toggle("Different ones in each land", () -> c.monsters.byLand, v -> c.monsters.byLand = v),
				toggle("Old ones with names", () -> c.monsters.oldOnes, v -> c.monsters.oldOnes = v),
				toggle("Armies attack nests", () -> c.monsters.nestRaids, v -> c.monsters.nestRaids = v),
				toggle("They attack whole towns", () -> c.monsters.sieges, v -> c.monsters.sieges = v),
				number("How often", RATES, "x", () -> c.monsters.siegeFrequency, v -> c.monsters.siegeFrequency = v),
				number("How many come", new double[]{0.5, 0.75, 1, 1.5, 2, 3}, "x", () -> c.monsters.siegeSize, v -> c.monsters.siegeSize = v),
				toggle("Giants", () -> c.monsters.giants, v -> c.monsters.giants = v),
				toggle("Short films in a siege", () -> c.monsters.clips, v -> c.monsters.clips = v),
				number("Dead ones stay for", new double[]{20, 60, 180, 600}, " s", () -> c.monsters.bodiesStay, v -> c.monsters.bodiesStay = (int) v))));
		pages.add(new Page("Missions and squads", List.of(
				toggle("Missions in towns", () -> c.missions.enabled, v -> c.missions.enabled = v),
				number("What they pay", new double[]{0.25, 0.5, 1, 1.5, 2, 4}, "x", () -> c.missions.pay, v -> c.missions.pay = v),
				toggle("Soldiers come along when you are few", () -> c.missions.helpers, v -> c.missions.helpers = v),
				number("Missions at the same time", new double[]{1, 2, 4, 6, 10}, "", () -> c.missions.atOnce, v -> c.missions.atOnce = (int) v),
				toggle("Roles in a squad", () -> c.missions.roles, v -> c.missions.roles = v),
				toggle("Land for sale in towns", () -> c.missions.land, v -> c.missions.land = v),
				number("What land costs", new double[]{0, 0.5, 1, 2, 4}, "x", () -> c.missions.landPrice, v -> c.missions.landPrice = v),
				toggle("The war spares your land", () -> c.missions.landSafe, v -> c.missions.landSafe = v),
				number("Supply drops", new double[]{0, 0.5, 1, 2, 5}, "x", () -> c.missions.supplyDrops, v -> c.missions.supplyDrops = v),
				toggle("Locked armories", () -> c.missions.lockedArmories, v -> c.missions.lockedArmories = v),
				toggle("Wrecks can be repaired", () -> c.missions.repairs, v -> c.missions.repairs = v),
				toggle("Your squad in the corner", () -> c.missions.squadList, v -> c.missions.squadList = v),
				toggle("Skills that grow", () -> c.missions.skills, v -> c.missions.skills = v),
				number("How fast they grow", new double[]{0.25, 0.5, 1, 2, 5}, "x", () -> c.missions.skillSpeed, v -> c.missions.skillSpeed = v))));
		pages.add(new Page("Prisoners", List.of(
				toggle("Soldiers take prisoners", () -> c.prison.enabled, v -> c.prison.enabled = v),
				number("How often", new double[]{0.25, 0.5, 0.65, 0.8, 1}, "", () -> c.prison.chance, v -> c.prison.chance = v),
				number("Days until an exchange", new double[]{1, 2, 3, 5, 8}, "", () -> c.prison.exchangeDays, v -> c.prison.exchangeDays = (int) v),
				number("Seconds in the cell, at most", new double[]{30, 60, 150, 300, 600}, "", () -> c.prison.cellSeconds, v -> c.prison.cellSeconds = (int) v),
				number("Guards", new double[]{0.5, 1, 1.5, 2}, "x", () -> c.prison.guards, v -> c.prison.guards = v),
				toggle("Dogs", () -> c.prison.dogs, v -> c.prison.dogs = v),
				number("How long the tunnel takes", new double[]{0.5, 0.75, 1, 1.5, 2}, "x", () -> c.prison.tunnel, v -> c.prison.tunnel = v))));
		pages.add(new Page("Trains", List.of(
				toggle("Railways", () -> c.rail.enabled, v -> c.rail.enabled = v),
				number("Speed", new double[]{0.5, 0.75, 1, 1.5, 2}, "x", () -> c.rail.speed, v -> c.rail.speed = v),
				toggle("Armies take the train", () -> c.rail.armies, v -> c.rail.armies = v),
				toggle("Lines are cut by the other side", () -> c.rail.sabotage, v -> c.rail.sabotage = v),
				number("Time for repairs", new double[]{0.25, 0.5, 1, 2, 4}, "x", () -> c.rail.repairs, v -> c.rail.repairs = v))));
		pages.add(new Page("Ships", List.of(
				toggle("Harbors and ships", () -> c.sea.enabled, v -> c.sea.enabled = v),
				number("Steamers for each harbor", new double[]{0.2, 0.4, 0.6, 1}, "x", () -> c.sea.ships, v -> c.sea.ships = v),
				number("Speed", new double[]{0.5, 0.75, 1, 1.5, 2}, "x", () -> c.sea.speed, v -> c.sea.speed = v),
				toggle("Boats close harbors", () -> c.sea.blockades, v -> c.sea.blockades = v),
				toggle("Armies land on beaches", () -> c.sea.landings, v -> c.sea.landings = v))));
		pages.add(new Page("Guns", List.of(
				toggle("Show how much is in it", () -> c.guns.count, v -> c.guns.count = v),
				toggle("A small dot while you do not aim", () -> c.guns.dot, v -> c.guns.dot = v))));
		pages.add(new Page("How it ends", List.of(
				toggle("The war can end", () -> c.ending.enabled, v -> c.ending.enabled = v),
				toggle("What to do next, for new players", () -> c.ending.firstHour, v -> c.ending.firstHour = v),
				number("Missions before a capital is ripe", new double[]{1, 2, 3, 4, 6}, "", () -> c.ending.jobs, v -> c.ending.jobs = (int) v),
				number("Capitals to win", new double[]{1, 2, 3, 4}, "", () -> c.ending.capitals, v -> c.ending.capitals = (int) v),
				number("Sides at the table", new double[]{3, 5, 7, 9}, "", () -> c.ending.table, v -> c.ending.table = (int) v),
				number("Days of quiet after it", new double[]{0, 5, 10, 20, 50, 1000}, "", () -> c.ending.peaceDays, v -> c.ending.peaceDays = (int) v))));
		pages.add(new Page("Armies and battles", List.of(
				toggle("The campaign", () -> c.campaign.enabled, v -> c.campaign.enabled = v),
				number("Largest army", new double[]{50, 100, 200, 300, 500, 750, 1000}, "", () -> c.campaign.maxArmySize, v -> c.campaign.maxArmySize = (int) v),
				number("Soldiers on the ground", new double[]{24, 40, 70, 100, 150, 200, 300}, "", () -> c.campaign.maxActiveSoldiers, v -> c.campaign.maxActiveSoldiers = (int) v),
				number("Armies per faction", new double[]{0, 1, 2, 3, 5}, "", () -> c.campaign.armiesPerFaction, v -> c.campaign.armiesPerFaction = (int) v),
				number("Aggression", RATES, "x", () -> c.campaign.aggression, v -> c.campaign.aggression = v),
				number("Reinforcements", new double[]{0, 0.4, 0.8, 1}, "x", () -> c.campaign.reinforcements, v -> c.campaign.reinforcements = v),
				choice("Formations", new String[]{"auto", "line", "wedge", "flank", "encircle", "skirmish"}, () -> c.campaign.formations, v -> c.campaign.formations = v),
				choice("Announcements", new String[]{"all", "few", "off"}, () -> c.campaign.announcements, v -> c.campaign.announcements = v),
				toggle("Officers speak", () -> c.campaign.officerVoices, v -> c.campaign.officerVoices = v),
				toggle("Soldiers answer", () -> c.campaign.soldiersAnswer, v -> c.campaign.soldiersAnswer = v),
				number("Tanks and trucks a side", new double[]{0, 1, 2, 3, 5}, "", () -> c.campaign.vehiclesPerSide, v -> c.campaign.vehiclesPerSide = (int) v),
				toggle("Names of squad leaders", () -> c.campaign.showFormations, v -> c.campaign.showFormations = v),
				toggle("Numbers during a battle", () -> c.campaign.battleReport, v -> c.campaign.battleReport = v),
				number("Fought by people within", new double[]{64, 88, 112, 144, 192}, " blocks", () -> c.campaign.liveDistance, v -> c.campaign.liveDistance = (int) v),
				number("Squads decide every", new double[]{6, 10, 16, 24}, " ticks", () -> c.campaign.aiInterval, v -> c.campaign.aiInterval = (int) v),
				toggle("Less when it runs slowly", () -> c.campaign.adaptive, v -> c.campaign.adaptive = v))));
		pages.add(new Page("Land, walls and roads", List.of(
				toggle("Hills, woods and dark matter", () -> c.campaign.landMatters, v -> c.campaign.landMatters = v),
				toggle("Sides make plans from real wars", () -> c.campaign.warPlans, v -> c.campaign.warPlans = v),
				toggle("Officers know old tricks", () -> c.campaign.tactics, v -> c.campaign.tactics = v),
				toggle("Walls must be broken", () -> c.campaign.sieges, v -> c.campaign.sieges = v),
				number("Walls last", new double[]{0.25, 0.5, 1, 2, 4}, "x", () -> c.campaign.siegeLength, v -> c.campaign.siegeLength = v),
				toggle("Supply columns", () -> c.campaign.supplyLines, v -> c.campaign.supplyLines = v),
				toggle("Villagers hide from battles", () -> c.campaign.villagersHide, v -> c.campaign.villagersHide = v))));
		pages.add(new Page("Cities and players in charge", List.of(
				number("Cities grow", RATES, "x", () -> c.campaign.cityGrowth, v -> c.campaign.cityGrowth = v),
				number("Largest city", new double[]{10000, 30000, 60000, 100000}, "", () -> c.campaign.maxPopulation, v -> c.campaign.maxPopulation = (int) v),
				toggle("Towns put up new houses", () -> c.campaign.cityBuildings, v -> c.campaign.cityBuildings = v),
				number("How many houses", new double[]{0.5, 1, 1.5, 2}, "x", () -> c.campaign.buildingDensity, v -> c.campaign.buildingDensity = v),
				number("Builders work", new double[]{0.5, 1, 2, 5, 10}, "x", () -> c.campaign.buildingSpeed, v -> c.campaign.buildingSpeed = v),
				number("Treaties", RATES, "x", () -> c.campaign.diplomacy, v -> c.campaign.diplomacy = v),
				number("Recruits", RATES, "x", () -> c.campaign.recruitment, v -> c.campaign.recruitment = v),
				number("Research", RATES, "x", () -> c.campaign.researchSpeed, v -> c.campaign.researchSpeed = v),
				toggle("Players earn ranks", () -> c.campaign.playerRanks, v -> c.campaign.playerRanks = v),
				toggle("Players lead soldiers", () -> c.campaign.playerCommand, v -> c.campaign.playerCommand = v),
				toggle("Players start factions", () -> c.campaign.playerFactions, v -> c.campaign.playerFactions = v),
				toggle("Their bases get raided", () -> c.campaign.baseRaids, v -> c.campaign.baseRaids = v),
				toggle("Tents at their bases", () -> c.campaign.baseTents, v -> c.campaign.baseTents = v),
				number("Promotions", new double[]{0.5, 1, 2, 5}, "x", () -> c.campaign.promotionSpeed, v -> c.campaign.promotionSpeed = v))));
		pages.add(new Page("Surviving", List.of(
				toggle("Injuries", () -> c.survival.injuries, v -> c.survival.injuries = v),
				toggle("Sanity", () -> c.survival.sanity, v -> c.survival.sanity = v),
				toggle("The cult takes people", () -> c.survival.cultCaptures, v -> c.survival.cultCaptures = v),
				toggle("Taken from your own bed", () -> c.survival.takenFromBed, v -> c.survival.takenFromBed = v),
				toggle("Work for your town", () -> c.survival.townTasks, v -> c.survival.townTasks = v),
				toggle("The opening", () -> c.survival.opening, v -> c.survival.opening = v),
				toggle("Cutscenes", () -> c.survival.cutscenes, v -> c.survival.cutscenes = v),
				toggle("Map at dawn", () -> c.survival.dawnMap, v -> c.survival.dawnMap = v),
				toggle("Music", () -> c.survival.music, v -> c.survival.music = v))));
		pages.add(new Page("Graphics", List.of(
				choice("Preset", new String[]{"low", "medium", "high", "ultra"}, () -> c.graphics.preset, v -> c.graphics.apply(v)),
				choice("Turn effects down below (FPS)", new String[]{"off", "30", "45", "60", "90"}, () -> c.graphics.keepAbove, v -> c.graphics.keepAbove = v),
				number("Full detail up to", new double[]{16, 32, 64, 160}, " blocks", () -> c.graphics.detailDistance, v -> c.graphics.detailDistance = (int) v),
				toggle("Horror shader", () -> c.graphics.shader, v -> c.graphics.shader = v),
				toggle("Shadows in corners", () -> c.graphics.corners, v -> c.graphics.corners = v),
				toggle("Glow", () -> c.graphics.glow, v -> c.graphics.glow = v),
				toggle("Mist on the ground", () -> c.graphics.mist, v -> c.graphics.mist = v),
				toggle("Light shafts", () -> c.graphics.shafts, v -> c.graphics.shafts = v),
				toggle("Film grain", () -> c.graphics.grain, v -> c.graphics.grain = v),
				toggle("Eyes that adjust to the dark", () -> c.graphics.eyes, v -> c.graphics.eyes = v))));
		pages.add(new Page("Graphics, the small things", List.of(
				toggle("Bullet holes and dust", () -> c.graphics.holes, v -> c.graphics.holes = v),
				toggle("Bodies fall with weight (ragdolls)", () -> c.graphics.ragdolls, v -> c.graphics.ragdolls = v),
				toggle("Smoke over far battles", () -> c.graphics.columns, v -> c.graphics.columns = v),
				toggle("Backrooms look like found footage", () -> c.graphics.foundFootage, v -> c.graphics.foundFootage = v),
				toggle("Found footage: old square picture", () -> c.graphics.tapeSquare, v -> c.graphics.tapeSquare = v),
				toggle("Echo and muffled walls", () -> c.graphics.echo, v -> c.graphics.echo = v),
				number("Particles", new double[]{0.25, 0.7, 1, 1.6}, "x", () -> c.graphics.particles, v -> c.graphics.particles = v),
				toggle("Gun flashes light things up", () -> c.graphics.muzzleLight, v -> c.graphics.muzzleLight = v),
				toggle("Screen shake", () -> c.graphics.screenShake, v -> c.graphics.screenShake = v),
				toggle("Ash and snow in the air", () -> c.graphics.weather, v -> c.graphics.weather = v))));
		pages.add(new Page("Accessibility", List.of(
				toggle("Disable visual distortion", () -> c.accessibility.disableVisualDistortion, v -> c.accessibility.disableVisualDistortion = v),
				toggle("Disable flashing", () -> c.accessibility.disableFlashing, v -> c.accessibility.disableFlashing = v),
				toggle("Disable jumpscares", () -> c.accessibility.disableJumpscares, v -> c.accessibility.disableJumpscares = v),
				toggle("No extra darkness (just me)", () -> c.accessibility.noExtraDarkness, v -> c.accessibility.noExtraDarkness = v),
				toggle("Less gore (just me)", () -> c.accessibility.lessGore, v -> c.accessibility.lessGore = v),
				toggle("Quieter horror sounds", () -> c.accessibility.reduceDisturbingAudio, v -> c.accessibility.reduceDisturbingAudio = v),
				toggle("Fewer particles", () -> c.accessibility.reduceParticles, v -> c.accessibility.reduceParticles = v))));
		pages.add(new Page("Kills, factions and places", List.of(
				toggle("Kill animations", () -> c.environment.killAnimations, v -> c.environment.killAnimations = v),
				toggle("Forsaken and survivors", () -> c.factions.enabled, v -> c.factions.enabled = v),
				toggle("Raids on villages and camps", () -> c.factions.raids, v -> c.factions.raids = v),
				toggle("Fights out in the open", () -> c.factions.skirmishes, v -> c.factions.skirmishes = v),
				toggle("Survivor camps (new chunks)", () -> c.structures.survivorCamps, v -> c.structures.survivorCamps = v),
				toggle("Abandoned villages (new chunks)", () -> c.structures.abandonedVillages, v -> c.structures.abandonedVillages = v),
				toggle("Abandoned cities (new chunks)", () -> c.structures.cities, v -> c.structures.cities = v),
				toggle("Low-end mode (laptops)", () -> c.performance.lowEnd, v -> c.performance.lowEnd = v))));
		pages.add(new Page("The Collectors", List.of(
				toggle("The Collectors", () -> c.factions.collectors, v -> c.factions.collectors = v),
				toggle("Collector outposts (new chunks)", () -> c.structures.collectorOutposts, v -> c.structures.collectorOutposts = v),
				toggle("The Intake (third death world)", () -> c.dream.intake, v -> c.dream.intake = v))));
		return pages;
	}

	private String heading = "";

	/** How many pages there are, and the title of the one showing. */
	public int pageCount() {
		return pages().size();
	}

	public String heading() {
		return heading;
	}

	/** Turns to a page by number; anything out of range wraps round. */
	public void open(int number) {
		page = Math.floorMod(number, pageCount());
		clearAndInit();
	}

	private static Row toggle(String name, BooleanSupplier get, Consumer<Boolean> set) {
		return new Row(() -> name + ": " + (get.getAsBoolean() ? "On" : "Off"), () -> set.accept(!get.getAsBoolean()));
	}

	private static Row choice(String name, String[] all, Supplier<String> get, Consumer<String> set) {
		return new Row(() -> name + ": " + get.get().substring(0, 1).toUpperCase(Locale.ROOT) + get.get().substring(1), () -> set.accept(all[(java.util.Arrays.asList(all).indexOf(get.get()) + 1) % all.length]));
	}

	private static Row number(String name, double[] steps, String unit, DoubleSupplier get, DoubleConsumer set) {
		return new Row(() -> {
			double v = get.getAsDouble();
			return name + ": " + (v == Math.rint(v) ? String.valueOf((long) v) : String.format(Locale.ROOT, "%.2f", v)) + unit;
		}, () -> {
			for (double s : steps) {
				if (s > get.getAsDouble() + 1e-6) {
					set.accept(s);
					return;
				}
			}
			set.accept(steps[0]);
		});
	}

	@Override
	protected void init() {
		List<Page> pages = pages();
		page = Math.floorMod(page, pages.size());
		List<Row> rows = pages.get(page).rows;
		heading = pages.get(page).title;
		int w = Math.min(180, width / 2 - 12);
		for (int i = 0; i < rows.size(); i++) {
			Row r = rows.get(i);
			int x = i % 2 == 0 ? width / 2 - w - 4 : width / 2 + 4;
			addDrawableChild(ButtonWidget.builder(Text.literal(r.label.get()), b -> {
				r.click.run();
				clearAndInit(); // some settings push others along, so relabel everything
			}).dimensions(x, 42 + (i / 2) * 22, w, 20).build());
		}
		int y = height - 26;
		addDrawableChild(ButtonWidget.builder(Text.literal("<"), b -> open(page - 1)).dimensions(width / 2 - 104, y, 40, 20).build());
		addDrawableChild(ButtonWidget.builder(Text.translatable("gui.done"), b -> close()).dimensions(width / 2 - 60, y, 120, 20).build());
		addDrawableChild(ButtonWidget.builder(Text.literal(">"), b -> open(page + 1)).dimensions(width / 2 + 64, y, 40, 20).build());
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float deltaTicks) {
		super.render(context, mouseX, mouseY, deltaTicks);
		context.drawCenteredTextWithShadow(textRenderer, title.getString() + " - " + heading, width / 2, 10, 0xFFFFFFFF);
		if (heading.equals("Outside the game")) context.drawCenteredTextWithShadow(textRenderer, "Never touches your files or other programs. Press End in game to stop it all.", width / 2, height - 42, 0xFFBBBBBB);
		boolean remote = client != null && client.world != null && !client.isInSingleplayer();
		if (remote) context.drawCenteredTextWithShadow(textRenderer, "On this server only the Outside the game, Graphics and Accessibility pages affect you.", width / 2, 24, 0xFFFFAA55);
	}

	@Override
	public void close() {
		DnConfig.save();
		if (client != null) client.setScreen(parent);
	}
}
