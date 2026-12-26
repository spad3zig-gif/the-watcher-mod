package com.doctornowhere.config;

import com.doctornowhere.DoctorNowhereMod;
import com.doctornowhere.entity.Creature;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;

/** config/doctor_nowhere.json. Read live everywhere, so /dn reload and the in-game screen apply at once. */
public final class DnConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static DnConfig instance = new DnConfig().sanitize();

	public Progression progression = new Progression();
	public Map<String, CreatureSettings> creatures = new LinkedHashMap<>();
	public Environment environment = new Environment();
	public Monsters monsters = new Monsters();
	public Missions missions = new Missions();
	public Rail rail = new Rail();
	public Sea sea = new Sea();
	public Ending ending = new Ending();
	public Guns guns = new Guns();
	public Prison prison = new Prison();
	public Chat chat = new Chat();
	public Voice voice = new Voice();
	public Dream dream = new Dream();
	public Multiplayer multiplayer = new Multiplayer();
	public Home home = new Home();
	public OutsideGame outsideGame = new OutsideGame();
	public Accessibility accessibility = new Accessibility();
	public Factions factions = new Factions();
	public Structures structures = new Structures();
	public Performance performance = new Performance();
	public War war = new War();
	public Campaign campaign = new Campaign();
	public Survival survival = new Survival();
	public Graphics graphics = new Graphics();

	public static final class Progression {
		/** 0.25 extremely slow, 0.5 slow, 1 default, 1.5 faster, 2 aggressive, 3 very aggressive, 5 extremely fast. */
		public double slowBurnSpeed = 1.0;
		public int minimumEventDelaySeconds = 150;
		public int maximumEventDelaySeconds = 540;
		public double majorEventFrequency = 1.0;
		public double entitySpawnFrequency = 1.0;
		public double corruptionSpeed = 1.0;
		public boolean enableRandomEvents = true;
		public boolean enableStoryEvents = true;
	}

	public static final class CreatureSettings {
		public boolean enabled = true;
		public double spawnFrequency = 1.0;
		/** 0 = never attacks, 1 = default, 2 = double damage. */
		public double aggression = 1.0;
		public int maxAppearancesPerSession = 40;
		public int minimumDistanceFromPlayer = 6;
		public boolean chatCommunication = true;
		public boolean environmentalEvents = true;
		public boolean majorEvents = true;
	}

	/** Camps for prisoners of war. */
	public static final class Prison {
		/** Soldiers take you along instead of leaving you to die. */
		public boolean enabled = true;
		/** How often they do. */
		public double chance = 0.65;
		/** Days until your name is on a list. */
		public int exchangeDays = 3;
		/** The longest anybody sits in the cell, in seconds. The morning lets him out as well. */
		public int cellSeconds = 150;
		/** How many of them there are, and how close they are behind you. */
		public double guards = 1.0;
		public boolean dogs = true;
		/** Times how long the tunnel takes, and for how many seconds a night there is air in it. */
		public double tunnel = 1.0;
		public int nightDig = 110;
	}

	/** What you see of a gun in your own hands. */
	public static final class Guns {
		/** How much is in it, for a moment after a shot. */
		public boolean count = true;
		/** A small dot in the middle while you do not aim. */
		public boolean dot = true;
		/** Whether he has been told which button does what. */
		public boolean told = false;
	}

	/** How the war can end, and the first hours of it. */
	public static final class Ending {
		public boolean enabled = true;
		/** One line in the corner that says what to do next, until somebody knows his way about. */
		public boolean firstHour = true;
		/** Missions against a side before its capital can be attacked, and how many capitals it takes. */
		public int jobs = 3, capitals = 4;
		/** How many sides have to come to the table. */
		public int table = 7;
		/** How long it stays quiet afterwards. A thousand is for good. */
		public int peaceDays = 10;
	}

	/** Harbors, ships and boats. */
	public static final class Sea {
		public boolean enabled = true;
		/** Steamers for each harbor. */
		public double ships = 0.6;
		public double speed = 1.0;
		/** Boats lie off a harbor and let nobody in. */
		public boolean blockades = true;
		/** Armies go by ship, and land on beaches. */
		public boolean landings = true;
	}

	/** Trains between the cities, and the war about them. */
	public static final class Rail {
		/** Lines are laid, in new worlds and in old ones, but never through anything somebody has built. */
		public boolean enabled = true;
		/** How fast they go. 1 is what an engine of 1915 could do with six cars. */
		public double speed = 1.0;
		/** Armies take the train where there is one. */
		public boolean armies = true;
		/** The other side sends people with charges. */
		public boolean sabotage = true;
		/** Times how long a crew needs for one rail. */
		public double repairs = 1.0;
	}

	/** Work for a squad, and what people get better at. */
	public static final class Missions {
		public boolean enabled = true;
		/** Times what the board says. */
		public double pay = 1.0;
		/** How many can go on at the same time on one server. */
		public int atOnce = 4;
		/** Soldiers of theirs come along when there are only one or two of you. */
		public boolean helpers = true;
		public boolean roles = true;
		public boolean skills = true;
		public double skillSpeed = 1.0;
		/** Squares in and around towns that players can buy and build on. */
		public boolean land = true;
		public double landPrice = 1.0;
		public int landMost = 3;
		/** Other players cannot touch it, and the war does not break what stands on it. */
		public boolean landSafe = true;
		/** Planes that drop crates with good things in them. Rare at 1. */
		public double supplyDrops = 1.0;
		/** Doors of armories in big cities are locked. */
		public boolean lockedArmories = true;
		/** Burnt out trucks and tanks can be put together again. */
		public boolean repairs = true;
		/** The others in your squad in the corner of the screen. */
		public boolean squadList = true;
	}

	/** How the ones that are really there behave. */
	public static final class Monsters {
		/** They see, hear, smell, get tired, lose you, look for you and die. Off: they behave as they did before version 0.20. */
		public boolean realistic = true;
		public boolean packs = true;
		/** Different ones in snow, swamps, forests and deserts. */
		public boolean byLand = true;
		/** Old ones with a name and a price on their head. */
		public boolean oldOnes = true;
		/** Armies going into nests, and taking you along. */
		public boolean nestRaids = true;
		/** Nights when they come for a whole town. */
		public boolean sieges = true;
		public double siegeFrequency = 1.0;
		/** How many come, and how much the giants can take. */
		public double siegeSize = 1.0;
		public boolean giants = true;
		/** Short films when the wall falls and when a giant does. */
		public boolean clips = true;
		/** Seconds a dead one stays where it fell. */
		public int bodiesStay = 180;
	}

	public static final class Environment {
		public double frequency = 1.0;
		public boolean disturbingDetails = true;
		public boolean bloodLikeEffects = true;
		public boolean disturbingAudio = true;
		/** How much darker everything gets as it goes on. 0 is off. */
		public double darkness = 1.0;
		/** A creature that kills you takes its time about it: about two seconds. */
		public boolean killAnimations = true;
	}

	/** The Forsaken against the survivors, with the player in the middle. */
	public static final class Factions {
		public boolean enabled = true;
		/** The Forsaken come for the village or camp you are in. */
		public boolean raids = true;
		/** Fights you hear, or stumble on, out in the open. */
		public boolean skirmishes = true;
		public int minutesBetweenRaids = 15;
		public int maxRaiders = 8;
		/** The Collectors: armed, masked, hostile to everybody. */
		public boolean collectors = true;
	}

	/** New worlds only: what generates as you explore. */
	public static final class Structures {
		public boolean survivorCamps = true;
		public boolean abandonedVillages = true;
		public boolean cities = true;
		public boolean collectorOutposts = true;
		/** Faction towns, the roads between them and the tunnels underneath. */
		public boolean towns = true;
	}

	/** The fifteen factions. The host decides; towns only appear in land nobody has explored. */
	public static final class War {
		public boolean enabled = true;
		/** Towns are attacked while somebody is in them. */
		public boolean battles = true;
		public double battleFrequency = 1.0;
		/** Soldiers on each side: 8 for a laptop, 20 for an ordinary PC, 30 for a strong one. */
		public int armySize = 20;
		/** story, normal or nightmare. */
		public String difficulty = "normal";
		/** Shells, tanks and fire destroy blocks, your base included. */
		public boolean blockDamage = true;
		public boolean fireSpreads = true;
		/** How much players hurt each other. */
		public double playerDamage = 0.5;
		/** How much soldiers and their machine guns hurt players with bullets. 1 is as much as they hurt each other. */
		public double soldierDamage = 0.15;
		/** The same while a battle is going on around the player, where there are a hundred times as many of them. */
		public double battleDamage = 0.06;
		/** How many of the soldiers' bullets do more to a player than hurt: bleeding, bones, a bullet that stays in. Fewer in a battle, by as much as the damage. */
		public double soldierInjuries = 0.08;
		/** In a battle the side you fight on does not mind when you hit one of them, or one of their vehicles. */
		public boolean forgiveInBattle = true;
		/** Towns mind when somebody opens their chests. */
		public boolean lootingAngers = false;
		public boolean monstersOutsideTowns = true;
		/** Two floors and twenty rooms, a long way from everything. */
		public boolean deepBunkers = true;
		/** How many of them have a hangar beside them. At 1 it is one in nine, and there are not many bunkers. */
		public double hangars = 1.0;
		public boolean nests = true;
		/** Footprints, tire marks and trails, which people and monsters can follow. */
		public boolean tracks = true;
	}

	/** Armies, cities and the people who lead them. The host decides. */
	public static final class Campaign {
		public boolean enabled = true;
		// armies
		/** The most people in one army, 10 to 1000. Only some of them are ever on the ground at once. */
		public int maxArmySize = 300;
		/** The most soldiers on the ground at once in battles in the open and on the roads. Fewer when the computer cannot keep up. */
		public int maxActiveSoldiers = 70;
		public int armiesPerFaction = 2;
		/** How fast towns train people, and how willing others are to come and help. */
		public double recruitment = 1.0, reinforcements = 0.8;
		public double marchSpeed = 1.0;
		// battles
		public double aggression = 1.0, battlePace = 1.0;
		/** auto, or one of: line, wedge, flank, encircle, skirmish. */
		public String formations = "auto";
		/** all, few or off. */
		public String announcements = "all";
		/** Names and formations over the heads of squad leaders, and the numbers of both sides above the hotbar. */
		public boolean showFormations = true, battleReport = true;
		/** Officers say their orders out loud, and call for help on the radio. */
		public boolean officerVoices = true;
		/** Their people say something back. */
		public boolean soldiersAnswer = true;
		/** How many tanks and trucks each side may have on the ground in a battle in the open. 0 for none. */
		public int vehiclesPerSide = 2;
		// performance
		/** How near a player has to be before a battle is fought by people. */
		public int liveDistance = 112;
		/** Ticks between two decisions of a squad. */
		public int aiInterval = 10;
		/** The most time a tick that battles nobody can see may take. */
		public int backgroundMicros = 1500;
		public boolean adaptive = true;
		// cities
		public double cityGrowth = 1.0;
		public int maxPopulation = 60000;
		/** New houses outside the old towns, block by block, on wild ground only. */
		public boolean cityBuildings = true;
		/** How many of them there may be, and how fast one goes up. */
		public double buildingDensity = 1.0, buildingSpeed = 1.0;
		// the ground, walls and roads
		/** Hills, woods, rivers and the dark change how a battle goes and what officers do about it. */
		public boolean landMatters = true;
		/** Whole sides make plans, and officers in a battle remember things that have worked before. */
		public boolean warPlans = true, tactics = true;
		/** Walls have to be broken open first, holes stay until somebody has filled them in, and gates are shut. */
		public boolean sieges = true;
		/** How long a wall lasts. */
		public double siegeLength = 1.0;
		/** Armies away from home need supplies, and somebody has to bring them. */
		public boolean supplyLines = true;
		/** Villagers of the game itself ring their bell and go inside when there is shooting. */
		public boolean villagersHide = true;
		// diplomacy
		/** How much sides talk to each other. 0: nobody ever makes peace. */
		public double diplomacy = 1.0;
		public double researchSpeed = 1.0;
		// players, all of it off until somebody wants it
		/** Players earn ranks in the army they have joined. */
		public boolean playerRanks = false;
		/** Players take soldiers along and give orders: /army */
		public boolean playerCommand = false;
		/** Players start sides of their own: /faction */
		public boolean playerFactions = false;
		/** Whoever hates such a faction enough goes and looks for its base. */
		public boolean baseRaids = true;
		/** Tents and people at the bases of such factions. */
		public boolean baseTents = true;
		public double promotionSpeed = 1.0;
		public int playerFactionLimit = 6;

		public Campaign sanitize() {
			maxArmySize = (int) clamp(maxArmySize, 10, 1000);
			maxActiveSoldiers = (int) clamp(maxActiveSoldiers, 8, 400);
			armiesPerFaction = (int) clamp(armiesPerFaction, 0, 12);
			recruitment = clamp(recruitment, 0, 10);
			reinforcements = clamp(reinforcements, 0, 1);
			marchSpeed = clamp(marchSpeed, 0.2, 4);
			aggression = clamp(aggression, 0, 4);
			battlePace = clamp(battlePace, 0.1, 10);
			if (formations == null || !java.util.List.of("auto", "line", "wedge", "flank", "encircle", "skirmish").contains(formations)) formations = "auto";
			if (announcements == null || !java.util.List.of("all", "few", "off").contains(announcements)) announcements = "all";
			liveDistance = (int) clamp(liveDistance, 48, 256);
			aiInterval = (int) clamp(aiInterval, 4, 60);
			backgroundMicros = (int) clamp(backgroundMicros, 100, 20000);
			cityGrowth = clamp(cityGrowth, 0, 20);
			maxPopulation = (int) clamp(maxPopulation, 100, 500000);
			researchSpeed = clamp(researchSpeed, 0, 20);
			vehiclesPerSide = (int) clamp(vehiclesPerSide, 0, 8);
			buildingDensity = clamp(buildingDensity, 0, 2);
			buildingSpeed = clamp(buildingSpeed, 0.1, 20);
			diplomacy = clamp(diplomacy, 0, 5);
			siegeLength = clamp(siegeLength, 0.1, 10);
			promotionSpeed = clamp(promotionSpeed, 0.1, 50);
			playerFactionLimit = (int) clamp(playerFactionLimit, 1, 6);
			return this;
		}
	}

	/** What happens to a body and a mind out there. */
	public static final class Survival {
		public boolean injuries = true;
		public boolean sanity = true;
		/** The Forsaken take people instead of killing them. */
		public boolean cultCaptures = true;
		public boolean takenFromBed = true;
		public boolean townTasks = true;
		public boolean opening = true;
		public boolean cutscenes = true;
		public boolean dawnMap = true;
		/** Music that stops when something has found you. */
		public boolean music = true;
	}

	/** Applied on each player's own client. low, medium, high or ultra. */
	public static final class Graphics {
		public String preset = "medium";
		public boolean chosen = false;
		/** Full detail on people and monsters up to this far, in blocks. */
		public int detailDistance = 32;
		public boolean muzzleLight = true;
		public boolean screenShake = true;
		public boolean weather = true;
		public double particles = 1.0;
		/** The horror shader that is part of the mod, and its parts. The light itself is not a setting: the dark is the same for everybody. */
		public boolean shader = true;
		public boolean corners = false;
		public boolean glow = true;
		public boolean mist = true;
		public boolean shafts = false;
		public boolean grain = true;
		/** The places people wake up in look like a tape that somebody has found. */
		public boolean foundFootage = true;
		/** With black bars left and right, the way televisions used to be. */
		public boolean tapeSquare = false;
		/** Turns the costly parts of the look down by itself when there are fewer pictures a second than this. off, 30, 45, 60 or 90. */
		public String keepAbove = "60";
		/** Bullet holes, burnt ground and the dust that comes off them. */
		public boolean holes = true;
		/** Out of a cellar into the sun, and the other way round. */
		public boolean eyes = true;
		/** Bodies fall with weight, and hang from the arm somebody drags them by. */
		public boolean ragdolls = true;
		/** Smoke that stands over towns where there is fighting, far away. */
		public boolean columns = true;
		/** Gunshots roll over the hills, caves and halls echo, walls muffle. */
		public boolean echo = true;
		/** Which version of these settings this file knows about. */
		public int look = 0;

		public void apply(String p) {
			preset = p;
			chosen = true;
			look = 1;
			shader = grain = true;
			glow = mist = !p.equals("low");
			corners = shafts = p.equals("high") || p.equals("ultra");
			detailDistance = p.equals("low") ? 16 : p.equals("medium") ? 32 : p.equals("high") ? 64 : 160;
			muzzleLight = !p.equals("low");
			particles = p.equals("low") ? 0.25 : p.equals("medium") ? 0.7 : p.equals("high") ? 1.0 : 1.6;
		}
	}

	public static final class Performance {
		/** For laptops and older machines: fewer particles, lighter screen effects. */
		public boolean lowEnd = false;
	}

	public static final class Chat {
		public boolean enableStrangeMessages = true;
		public boolean enableSystemStyleMessages = true;
	}

	/** What happens after you die. */
	public static final class Dream {
		public boolean enabled = true;
		/** Chance per death, 0 to 1. */
		public double chance = 1.0;
		/** You wake up on your own after this long, found the way out or not. */
		public int maximumMinutes = 10;
		public boolean creatures = true;
		/** Dying can also send you to a second place, different every visit. */
		public boolean elsewhere = true;
		/** The Intake: where the Collectors take people. */
		public boolean intake = true;
		/** Tears that open in the world and take whoever walks in. */
		public boolean rifts = true;
		public double riftFrequency = 1.0;
		/** Alone in the halls while others are on the server: somebody comes who looks like one of them. */
		public boolean falseFriend = true;
	}

	/** With friends. */
	public static final class Multiplayer {
		/** Everybody near the person an event happens to sees and hears the same thing. */
		public boolean sharedScares = true;
		public int shareRadius = 48;
		/** When someone dies, the others near them can follow them in for a minute. */
		public boolean followIntoDream = true;
		/** Scares come faster for anybody far from everyone else. */
		public boolean aloneIsWorse = true;
	}

	/** What happens around the place you live, once it has been worked out. */
	public static final class Home {
		public boolean enabled = true;
		public double frequency = 1.0;
		public boolean interruptSleep = true;
	}

	/**
	 * Small windows and tricks on your own desktop, drawn by the game itself. Off until you turn it on, and decided on each
	 * player's own computer: a server can never switch it on for you. Never reads or changes files, settings or other programs.
	 */
	public static final class OutsideGame {
		public boolean enabled = false;
		public boolean figures = true;
		public boolean notes = true;
		public boolean faces = true;
		public boolean moveGameWindow = true;
		public double frequency = 1.0;
	}

	public static final class Voice {
		public boolean enableVoices = true;
		/** Also writes what was said in chat. */
		public boolean subtitles = true;
		/** Creatures answer when you type near them. Messages are only checked for a few words, never stored or sent anywhere. */
		public boolean replyToChat = true;
		/** Lets broadcasts spell out the name of the player hearing them. */
		public boolean sayPlayerNames = true;
	}

	/** Applied on each player's own client. */
	public static final class Accessibility {
		public boolean disableVisualDistortion = false;
		public boolean disableFlashing = false;
		/** Cleaner creature textures and no blood on the screen. Blood in the world is environment.bloodLikeEffects. */
		public boolean lessGore = false;
		/** No sudden full-screen faces, in the game or outside it. */
		public boolean disableJumpscares = false;
		/** Never darken the screen beyond what the game itself does. */
		public boolean noExtraDarkness = false;
		public boolean reduceDisturbingAudio = false;
		public boolean reduceParticles = false;
	}

	public static DnConfig get() {
		return instance;
	}

	public CreatureSettings creature(Creature c) {
		return creatures.computeIfAbsent(c.id, k -> new CreatureSettings());
	}

	private static Path path() {
		return FabricLoader.getInstance().getConfigDir().resolve("doctor_nowhere.json");
	}

	/** @return true if the file was read (or freshly created), false if it was unreadable and the old settings were kept. */
	public static boolean load() {
		Path p = path();
		if (Files.exists(p)) {
			try {
				instance = parse(Files.readString(p));
			} catch (IOException | JsonParseException e) {
				DoctorNowhereMod.LOGGER.error("Could not read {}; keeping the current settings", p, e);
				return false;
			}
		}
		save();
		return true;
	}

	public static DnConfig parse(String json) {
		DnConfig read = GSON.fromJson(json, DnConfig.class);
		return (read == null ? new DnConfig() : read).sanitize();
	}

	public String toJson() {
		return GSON.toJson(this);
	}

	public static void save() {
		Path p = path();
		try {
			Files.createDirectories(p.getParent());
			Path tmp = p.resolveSibling(p.getFileName() + ".tmp");
			Files.writeString(tmp, instance.toJson());
			Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			DoctorNowhereMod.LOGGER.error("Could not write {}", p, e);
		}
	}

	private DnConfig sanitize() {
		if (progression == null) progression = new Progression();
		if (environment == null) environment = new Environment();
		if (chat == null) chat = new Chat();
		if (voice == null) voice = new Voice();
		if (dream == null) dream = new Dream();
		dream.chance = clamp(dream.chance, 0, 1);
		dream.riftFrequency = clamp(dream.riftFrequency, 0, 10);
		environment.darkness = clamp(environment.darkness, 0, 3);
		dream.maximumMinutes = (int) clamp(dream.maximumMinutes, 1, 120);
		if (factions == null) factions = new Factions();
		if (structures == null) structures = new Structures();
		if (performance == null) performance = new Performance();
		if (war == null) war = new War();
		war.armySize = (int) clamp(war.armySize, 4, 60);
		war.battleFrequency = clamp(war.battleFrequency, 0.1, 10);
		war.playerDamage = clamp(war.playerDamage, 0, 1);
		war.soldierDamage = clamp(war.soldierDamage, 0, 2);
		war.battleDamage = clamp(war.battleDamage, 0, 2);
		war.soldierInjuries = clamp(war.soldierInjuries, 0, 1);
		if (war.difficulty == null || !java.util.List.of("story", "normal", "nightmare").contains(war.difficulty)) war.difficulty = "normal";
		if (campaign == null) campaign = new Campaign();
		if (monsters == null) monsters = new Monsters();
		if (missions == null) missions = new Missions();
		missions.pay = clamp(missions.pay, 0.1, 10);
		missions.landPrice = clamp(missions.landPrice, 0, 20);
		missions.landMost = (int) clamp(missions.landMost, 1, 20);
		missions.supplyDrops = clamp(missions.supplyDrops, 0, 20);
		missions.atOnce = (int) clamp(missions.atOnce, 1, 12);
		missions.skillSpeed = clamp(missions.skillSpeed, 0.1, 20);
		monsters.bodiesStay = (int) clamp(monsters.bodiesStay, 5, 1200);
		monsters.siegeFrequency = clamp(monsters.siegeFrequency, 0.05, 10);
		monsters.siegeSize = clamp(monsters.siegeSize, 0.25, 4);
		campaign.sanitize();
		if (survival == null) survival = new Survival();
		if (graphics == null) graphics = new Graphics();
		if (graphics.look < 1) { // settings from before the shader
			boolean asked = graphics.chosen;
			graphics.apply(graphics.preset);
			graphics.chosen = asked;
		}
		graphics.detailDistance = (int) clamp(graphics.detailDistance, 8, 256);
		graphics.particles = clamp(graphics.particles, 0, 3);
		factions.minutesBetweenRaids = (int) clamp(factions.minutesBetweenRaids, 1, 600);
		factions.maxRaiders = (int) clamp(factions.maxRaiders, 1, 24);
		if (multiplayer == null) multiplayer = new Multiplayer();
		multiplayer.shareRadius = (int) clamp(multiplayer.shareRadius, 4, 256);
		if (home == null) home = new Home();
		home.frequency = clamp(home.frequency, 0, 10);
		if (outsideGame == null) outsideGame = new OutsideGame();
		outsideGame.frequency = clamp(outsideGame.frequency, 0, 10);
		if (accessibility == null) accessibility = new Accessibility();
		if (creatures == null) creatures = new LinkedHashMap<>();
		creatures.values().removeIf(java.util.Objects::isNull);
		for (Creature c : Creature.values()) {
			CreatureSettings s = creature(c);
			s.spawnFrequency = clamp(s.spawnFrequency, 0, 10);
			s.aggression = clamp(s.aggression, 0, 5);
			s.maxAppearancesPerSession = Math.max(0, s.maxAppearancesPerSession);
			s.minimumDistanceFromPlayer = (int) clamp(s.minimumDistanceFromPlayer, 2, 64);
		}
		Progression g = progression;
		g.slowBurnSpeed = clamp(g.slowBurnSpeed, 0.05, 10);
		g.minimumEventDelaySeconds = Math.max(5, g.minimumEventDelaySeconds);
		g.maximumEventDelaySeconds = Math.max(g.minimumEventDelaySeconds, g.maximumEventDelaySeconds);
		g.majorEventFrequency = clamp(g.majorEventFrequency, 0, 10);
		g.entitySpawnFrequency = clamp(g.entitySpawnFrequency, 0, 10);
		g.corruptionSpeed = clamp(g.corruptionSpeed, 0, 20);
		environment.frequency = clamp(environment.frequency, 0, 10);
		return this;
	}

	private static double clamp(double v, double lo, double hi) {
		return Double.isNaN(v) ? lo : Math.max(lo, Math.min(hi, v));
	}
}
