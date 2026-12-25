package com.doctornowhere.event;

import com.doctornowhere.DoctorNowhereMod;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.Creature;
import com.doctornowhere.entity.ModEntities;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.network.Net;
import com.doctornowhere.util.Mc;
import com.doctornowhere.world.Homes;
import com.doctornowhere.world.HorrorSave;
import com.doctornowhere.world.Illusions;
import net.minecraft.entity.SpawnReason;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Decides what happens, to whom, and when. Server side only. */
public final class HorrorDirector {
	/** Multiplies the wait between events: long silences early on, tighter later. */
	static final double[] STAGE_PACING = {2.2, 1.35, 0.95, 0.75, 0.55};
	private static final double CORRUPTION_PER_SECOND = 0.15 / 60; // about an hour of ordinary play before stage 1
	private static HorrorDirector instance = new HorrorDirector();

	private record Task(UUID player, int runAt, Runnable action) {}

	private HorrorSave save = new HorrorSave();
	private Path file;
	private MinecraftServer server;
	private final Illusions illusions = new Illusions();
	private final com.doctornowhere.world.Rifts rifts = new com.doctornowhere.world.Rifts();
	private final Map<UUID, Integer> gloomSent = new HashMap<>();
	private final List<Task> tasks = new ArrayList<>();
	private final List<WatcherEntity> watchers = new ArrayList<>();
	private final Map<UUID, Map<Creature, Integer>> appearances = new HashMap<>();
	private final Map<UUID, Integer> indoors = new HashMap<>();
	private final Map<UUID, Integer> quiet = new HashMap<>();

	private HorrorDirector() {}

	public static HorrorDirector get() {
		return instance;
	}

	public static void start(MinecraftServer server) {
		HorrorDirector d = new HorrorDirector();
		d.server = server;
		d.file = server.getSavePath(WorldSavePath.ROOT).resolve("doctor_nowhere.json");
		d.save = HorrorSave.load(d.file);
		instance = d;
	}

	public void save() {
		if (file != null) save.write(file);
	}

	public void shutdown() {
		watchers.forEach(WatcherEntity::discard);
		watchers.clear();
		tasks.clear();
		save();
	}

	public void onDisconnect(ServerPlayerEntity p) {
		UUID id = p.getUuid();
		tasks.removeIf(t -> t.player.equals(id));
		illusions.forget(id);
		watchers.removeIf(w -> {
			if (id.equals(w.onlyVisibleTo())) w.discard();
			return w.isRemoved();
		});
		appearances.remove(id);
		indoors.remove(id);
		quiet.remove(id);
		rifts.clear(id);
		gloomSent.remove(id);
	}

	public com.doctornowhere.world.Rifts rifts() {
		return rifts;
	}

	public Illusions illusions() {
		return illusions;
	}

	/** Everybody who has ever played here. */
	public java.util.Collection<HorrorSave.PlayerData> everybody() {
		return save.players.values();
	}

	public HorrorSave data() {
		return save;
	}

	public HorrorSave.PlayerData data(ServerPlayerEntity p) {
		HorrorSave.PlayerData d = save.player(p.getUuid());
		d.name = p.getGameProfile().name();
		return d;
	}

	public List<WatcherEntity> watchers() {
		watchers.removeIf(w -> w.isRemoved() || w.isDead());
		return watchers;
	}

	public int pendingTasks() {
		return tasks.size();
	}

	public void later(UUID player, int ticks, Runnable action) {
		tasks.add(new Task(player, server.getTicks() + ticks, action));
	}

	// ---- ticking -------------------------------------------------------------------------------------------------

	public void tick(MinecraftServer s) {
		if (server != s) return;
		int now = s.getTicks();
		if (!tasks.isEmpty()) {
			List<Task> due = new ArrayList<>();
			tasks.removeIf(t -> t.runAt <= now && due.add(t));
			for (Task t : due) {
				try {
					t.action.run();
				} catch (RuntimeException e) {
					DoctorNowhereMod.LOGGER.error("A scheduled horror step failed and was skipped", e);
				}
			}
		}
		rifts.tick(s);
		if (now % 20 != 0) return;
		illusions.tick(s);
		watchers.removeIf(w -> w.isRemoved() || w.isDead());
		for (ServerPlayerEntity p : List.copyOf(s.getPlayerManager().getPlayerList())) {
			if (p.isAlive() && !p.isSpectator()) second(p, now);
		}
	}

	private void second(ServerPlayerEntity p, int now) {
		HorrorSave.PlayerData d = data(p);
		gloom(p, d, now);
		if (com.doctornowhere.dream.DreamWorld.isIn(p)) {
			com.doctornowhere.dream.DreamWorld.second(p, d);
			return;
		}
		if (d.safe) return;
		DnConfig cfg = DnConfig.get();
		double speed = cfg.progression.slowBurnSpeed;
		d.secondsPlayed++;
		d.addCorruption(corruptionPerSecond(cfg, Mc.world(p).isNight(), p.getY() < 0));
		explore(p, d, cfg);
		if (cfg.home.enabled && now % 100 == 0 && Homes.roofed(p.getEntityWorld(), p.getBlockPos())) learnHome(p, 5);
		dread(p, d, cfg);
		d.cooldowns.replaceAll((k, v) -> v - speed);
		d.cooldowns.values().removeIf(v -> v <= 0);

		if (d.chain != null) {
			if (cfg.progression.enableStoryEvents) advanceChain(p, d, speed);
			return; // a story in progress keeps the stage to itself
		}
		if (!cfg.progression.enableRandomEvents || com.doctornowhere.story.Ending.asleep()) return;
		// Things outside the game window run on a clock of their own: every few minutes, on top of everything else.
		if (cfg.outsideGame.enabled && cfg.outsideGame.frequency > 0) {
			if (d.nextOutsideSeconds < 0) d.nextOutsideSeconds = (80 + p.getRandom().nextInt(160)) * STAGE_PACING[d.stage()];
			d.nextOutsideSeconds -= speed * cfg.outsideGame.frequency;
			if (d.nextOutsideSeconds <= 0) {
				d.nextOutsideSeconds = -1;
				List<HorrorEvent> pool = new ArrayList<>();
				for (HorrorEvent e : HorrorEvents.ALL.values()) if (e.id().startsWith("outside_") && weight(e, cfg, d.stage()) > 0) pool.add(e);
				if (!pool.isEmpty()) run(p, pool.get(p.getRandom().nextInt(pool.size())));
			}
		}
		// Being at home after dark has a clock of its own, on top of everything else.
		if (cfg.home.enabled && cfg.home.frequency > 0 && Mc.world(p).isNight() && !p.isSleeping() && HomeEvents.home(new HorrorContext(this, p, d)) != null) {
			if (d.nextHomeSeconds < 0) d.nextHomeSeconds = (100 + p.getRandom().nextInt(200)) * STAGE_PACING[d.stage()];
			d.nextHomeSeconds -= speed * cfg.home.frequency;
			if (d.nextHomeSeconds <= 0) {
				d.nextHomeSeconds = -1;
				runRandom(p, d, true);
				return;
			}
		}
		if (d.nextEventSeconds < 0) d.nextEventSeconds = nextDelay(cfg, d.stage(), p.getRandom().nextDouble());
		// Whoever has wandered off on their own gets it worse.
		d.nextEventSeconds -= speed * (cfg.multiplayer.aloneIsWorse && HorrorEvents.alone(p) ? 1.7 : 1);
		if (d.nextEventSeconds <= 0) {
			boolean ran = runRandom(p, d, false);
			d.nextEventSeconds = ran ? nextDelay(cfg, d.stage(), p.getRandom().nextDouble()) : 30;
		}
	}

	/** @return true if this is the moment it became clear that the player lives here */
	public boolean learnHome(ServerPlayerEntity p, int seconds) {
		HorrorSave.PlayerData d = data(p);
		if (Homes.notice(d, p, seconds) == null) return false;
		if (!d.safe) later(p.getUuid(), 20 * 12, () -> run(p, HorrorEvents.ALL.get("home_found")));
		return true;
	}

	public void onSleep(ServerPlayerEntity p) {
		if (com.doctornowhere.dream.DreamWorld.isIn(p) || com.doctornowhere.survival.Cult.isIn(p)) return; // the cult has its own ideas
		learnHome(p, Homes.SETTLED);
		HomeEvents.asleep(new HorrorContext(this, p, data(p)));
	}

	public void wounded(ServerPlayerEntity p) {
		Gore.bleed(new HorrorContext(this, p, data(p)));
	}

	/** The part you feel before anything happens: far-off sounds after dark, and a pulse when something is close. */
	private void dread(ServerPlayerEntity p, HorrorSave.PlayerData d, DnConfig cfg) {
		if (!cfg.environment.disturbingAudio) return;
		double nearest = 99;
		for (WatcherEntity w : watchers) {
			if (w.getEntityWorld() != p.getEntityWorld() || w.isVanishing() || w.onlyVisibleTo() != null && !w.onlyVisibleTo().equals(p.getUuid())) continue;
			nearest = Math.min(nearest, w.distanceTo(p));
		}
		if (nearest < 20) {
			int beats = nearest < 7 ? 2 : 1;
			for (int i = 0; i < beats; i++) later(p.getUuid(), 1 + i * 10, () -> Net.sound(p, "beat", p.getEyePos(), 0.55F, 1F));
			if (nearest < 10) Net.effect(p, "near", 45);
		}
		if (d.stage() == 0 && d.secondsPlayed < 600) return;
		if (!Mc.world(p).isNight() && p.getY() > 40) return;
		int left = quiet.merge(p.getUuid(), -1, Integer::sum);
		if (left > 0) return;
		if (left < -1 || nearest > 90) Net.sound(p, "dread", Mc.around(p, p.getRandom().nextDouble() * 360, 12).add(0, 4, 0), 0.35F + 0.12F * d.stage(), 0.9F + p.getRandom().nextFloat() * 0.15F);
		quiet.put(p.getUuid(), (int) ((70 + p.getRandom().nextInt(130)) * STAGE_PACING[d.stage()]));
	}

	/** Tells the player's screen how dark to be. Their own client then darkens it further wherever there is little light. */
	private void gloom(ServerPlayerEntity p, HorrorSave.PlayerData d, int now) {
		DnConfig cfg = DnConfig.get();
		int level = 0;
		if (!d.safe && cfg.environment.darkness > 0) {
			boolean dream = com.doctornowhere.dream.DreamWorld.isIn(p);
			int base = dream ? 72 : new int[]{20, 30, 42, 54, 66}[d.stage()];
			if (!dream && Mc.world(p).isNight()) base += 12;
			if (!dream && !Mc.isOutside(p) && p.getY() < 50) base += 10;
			level = (int) Math.min(95, base * cfg.environment.darkness);
		}
		Integer last = gloomSent.get(p.getUuid());
		if (last == null || last != level || now % 400 == 0) {
			gloomSent.put(p.getUuid(), level);
			Net.effect(p, "gloom", level);
		}
	}

	public static double corruptionPerSecond(DnConfig cfg, boolean night, boolean deep) {
		return CORRUPTION_PER_SECOND * cfg.progression.slowBurnSpeed * cfg.progression.corruptionSpeed * (night ? 1.3 : 1) * (deep ? 1.2 : 1);
	}

	/** Seconds until the next event at 1x speed; the countdown itself runs faster or slower with the speed setting. */
	public static double nextDelay(DnConfig cfg, int stage, double roll) {
		int lo = cfg.progression.minimumEventDelaySeconds;
		int hi = cfg.progression.maximumEventDelaySeconds;
		return (lo + roll * (hi - lo)) * STAGE_PACING[stage];
	}

	private void explore(ServerPlayerEntity p, HorrorSave.PlayerData d, DnConfig cfg) {
		BlockPos at = p.getBlockPos();
		long region = BlockPos.asLong(at.getX() >> 6, 0, at.getZ() >> 6);
		if (!d.regions.contains(region)) {
			d.regions.add(region);
			if (d.regions.size() > 512) d.regions.remove(0);
			if (d.secondsPlayed > 60) d.addCorruption(0.05 * cfg.progression.slowBurnSpeed * cfg.progression.corruptionSpeed);
		}
		if (Mc.isOutside(p)) {
			indoors.remove(p.getUuid());
		} else if (indoors.merge(p.getUuid(), 1, Integer::sum) % 30 == 0) {
			String dim = p.getEntityWorld().getRegistryKey().getValue().toString();
			for (HorrorSave.Room r : d.rooms) {
				if (r.dimension().equals(dim) && at.getSquaredDistance(r.x(), r.y(), r.z()) < 100) return;
			}
			d.rooms.add(new HorrorSave.Room(dim, at.getX(), at.getY(), at.getZ()));
			if (d.rooms.size() > 24) d.rooms.remove(0);
		}
	}

	// ---- choosing ------------------------------------------------------------------------------------------------

	/** How likely an event is right now under the current config. Zero means it can't happen. */
	public static double weight(HorrorEvent e, DnConfig cfg, int stage) {
		if (stage < e.minStage()) return 0;
		double w = e.weight();
		switch (e.category()) {
			case ENVIRONMENT -> w *= cfg.environment.disturbingDetails ? cfg.environment.frequency : 0;
			case AUDIO -> w *= cfg.environment.disturbingAudio ? cfg.environment.frequency : 0;
			case ENTITY -> w *= cfg.progression.entitySpawnFrequency;
			case CHAT -> w *= cfg.chat.enableStrangeMessages ? 1 : 0;
			case MAJOR -> w *= cfg.progression.majorEventFrequency;
			case CHAIN -> w *= cfg.progression.enableStoryEvents ? cfg.progression.majorEventFrequency : 0;
		}
		if (e.id().equals("system_message") && !cfg.chat.enableSystemStyleMessages) return 0;
		if (HomeEvents.IDS.contains(e.id())) w *= cfg.home.enabled ? cfg.home.frequency : 0;
		if (HorrorEvents.GROUP.contains(e.id()) && instance.server != null && instance.server.getCurrentPlayerCount() < 2) return 0;
		if (e.id().equals("rift_opens")) w *= cfg.dream.enabled && cfg.dream.rifts ? cfg.dream.riftFrequency : 0;
		if (e.id().startsWith("outside_")) w *= cfg.outsideGame.enabled ? cfg.outsideGame.frequency : 0;
		if (HorrorEvents.BLOODY.contains(e.id()) && !cfg.environment.bloodLikeEffects) return 0;
		if (e.creature() != null) {
			DnConfig.CreatureSettings c = cfg.creature(e.creature());
			if (!c.enabled) return 0;
			switch (e.category()) {
				case ENTITY -> w *= c.spawnFrequency;
				case CHAT -> w *= c.chatCommunication ? 1 : 0;
				case ENVIRONMENT, AUDIO -> w *= c.environmentalEvents ? 1 : 0;
				case MAJOR, CHAIN -> w *= c.majorEvents ? 1 : 0;
			}
			if ((e.id().startsWith("hunt_") || e.id().equals("maw_ambush")) && c.aggression <= 0) return 0;
		}
		return w;
	}

	private boolean runRandom(ServerPlayerEntity p, HorrorSave.PlayerData d, boolean onlyHome) {
		DnConfig cfg = DnConfig.get();
		List<HorrorEvent> pool = new ArrayList<>();
		for (HorrorEvent e : HorrorEvents.ALL.values()) {
			if (onlyHome && !HomeEvents.IDS.contains(e.id())) continue;
			if (weight(e, cfg, d.stage()) > 0 && !d.cooldowns.containsKey(e.id()) && !recent(d, e.id())) pool.add(e);
		}
		for (int attempt = 0; attempt < 8 && !pool.isEmpty(); attempt++) {
			double total = 0;
			for (HorrorEvent e : pool) total += weight(e, cfg, d.stage());
			double roll = p.getRandom().nextDouble() * total;
			HorrorEvent chosen = pool.get(pool.size() - 1);
			for (HorrorEvent e : pool) {
				roll -= weight(e, cfg, d.stage());
				if (roll <= 0) {
					chosen = e;
					break;
				}
			}
			pool.remove(chosen);
			if (run(p, chosen)) return true;
		}
		return false;
	}

	private static boolean recent(HorrorSave.PlayerData d, String id) {
		int n = d.history.size();
		return d.history.subList(Math.max(0, n - 4), n).contains(id);
	}

	/** Runs an event now. @return false if the surroundings do not suit it. */
	public boolean run(ServerPlayerEntity p, HorrorEvent e) {
		HorrorSave.PlayerData d = data(p);
		boolean ok;
		try {
			ok = e.action().run(new HorrorContext(this, p, d));
		} catch (RuntimeException ex) {
			DoctorNowhereMod.LOGGER.error("Horror event {} failed and was skipped", e.id(), ex);
			return false;
		}
		if (ok) {
			// friends nearby just saw it too, so their own next event waits a while
			if (DnConfig.get().multiplayer.sharedScares) {
				for (ServerPlayerEntity o : new HorrorContext(this, p, d).audience()) {
					if (o == p) continue;
					HorrorSave.PlayerData od = data(o);
					od.nextEventSeconds = Math.max(od.nextEventSeconds, 90);
				}
			}
			d.history.add(e.id());
			if (d.history.size() > 40) d.history.remove(0);
			d.cooldowns.put(e.id(), (double) e.cooldownSeconds());
			d.addCorruption(0.25 * DnConfig.get().progression.corruptionSpeed);
		}
		return ok;
	}

	// ---- story chains --------------------------------------------------------------------------------------------

	public boolean beginChain(ServerPlayerEntity p, String chain) {
		HorrorSave.PlayerData d = data(p);
		if (d.chain != null) return false;
		d.chain = chain;
		d.chainStep = 0;
		d.chainSeconds = 5;
		return true;
	}

	private void advanceChain(ServerPlayerEntity p, HorrorSave.PlayerData d, double speed) {
		List<String> steps = HorrorEvents.CHAINS.get(d.chain);
		if (steps == null || d.chainStep >= steps.size()) {
			d.chain = null;
			return;
		}
		d.chainSeconds -= speed;
		if (d.chainSeconds > 0) return;
		HorrorEvent step = HorrorEvents.ALL.get(steps.get(d.chainStep));
		// A step that does not fit here (no door, wrong time of day...) is skipped, so a story can never get stuck.
		boolean allowed = weight(step, DnConfig.get(), 4) > 0;
		boolean ran = allowed && run(p, step);
		d.chainStep++;
		d.chainSeconds = ran ? 45 + p.getRandom().nextInt(75) : 8;
		if (d.chainStep >= steps.size()) d.chain = null;
	}

	// ---- creatures -----------------------------------------------------------------------------------------------

	public boolean mayAppear(ServerPlayerEntity p, Creature c) {
		DnConfig.CreatureSettings s = DnConfig.get().creature(c);
		if (!s.enabled || data(p).safe) return false;
		int nearby = 0;
		for (WatcherEntity w : watchers()) if (w.squaredDistanceTo(p) < 160 * 160) nearby++;
		return nearby < 6 && appearances.getOrDefault(p.getUuid(), Map.of()).getOrDefault(c, 0) < s.maxAppearancesPerSession;
	}

	public WatcherEntity spawn(ServerPlayerEntity target, Creature c, Vec3d at, WatcherEntity.Mode mode, int lifeTicks, boolean shared) {
		ServerWorld world = Mc.world(target);
		boolean real = shared && DnConfig.get().monsters.realistic && !com.doctornowhere.dream.DreamWorld.isIn(target) && (mode == WatcherEntity.Mode.WATCH || mode == WatcherEntity.Mode.STALK || mode == WatcherEntity.Mode.HUNT);
		if (DnConfig.get().multiplayer.sharedScares) shared = true;
		WatcherEntity w = ModEntities.type(c).create(world, SpawnReason.EVENT);
		if (w == null) return null;
		w.refreshPositionAndAngles(at.x, at.y, at.z, 0, 0);
		w.assign(target, shared ? null : target.getUuid(), mode, lifeTicks);
		if (real) w.awaken().arrives(target);
		if (!world.spawnEntity(w)) return null;
		watchers.add(w);
		appearances.computeIfAbsent(target.getUuid(), k -> new EnumMap<>(Creature.class)).merge(c, 1, Integer::sum);
		HorrorSave.PlayerData d = data(target);
		d.lastCreature = c.id;
		d.encounters++;
		save.sightings.add(0, new HorrorSave.Sighting(target.getUuidAsString(), d.name, c.id));
		// Keep a few per player, so one busy player can't push everybody else's encounters out.
		int mine = 0;
		for (var it = save.sightings.iterator(); it.hasNext(); ) if (it.next().playerId().equals(target.getUuidAsString()) && ++mine > 4) it.remove();
		if (save.sightings.size() > 80) save.sightings.remove(save.sightings.size() - 1);
		return w;
	}

	public void onEncounterEnd(ServerPlayerEntity p, WatcherEntity w) {
		data(p).addCorruption(0.4 * DnConfig.get().progression.corruptionSpeed);
	}

	/** Something a player typed. The nearest creature they can see may answer it out loud. */
	public void heard(ServerPlayerEntity p, String message) {
		if (server == null || !DnConfig.get().voice.replyToChat || data(p).safe) return;
		WatcherEntity nearest = null;
		for (WatcherEntity w : watchers()) {
			if (w.getEntityWorld() != p.getEntityWorld() || !w.canSpeak() || (w.onlyVisibleTo() != null && !w.onlyVisibleTo().equals(p.getUuid()))) continue;
			if (w.squaredDistanceTo(p) < 64 * 64 && (nearest == null || w.squaredDistanceTo(p) < nearest.squaredDistanceTo(p))) nearest = w;
		}
		if (nearest == null) return;
		WatcherEntity speaker = nearest;
		String line = com.doctornowhere.entity.Voices.replyTo(message);
		later(p.getUuid(), 25, () -> {
			if (!speaker.isRemoved() && speaker.canSpeak()) com.doctornowhere.entity.Voices.speak(speaker, p, line);
		});
	}

	// ---- operator controls --------------------------------------------------------------------------------------

	/** Stops everything currently happening to one player. Creatures shared with others are left to the others. */
	public void stop(ServerPlayerEntity p) {
		UUID id = p.getUuid();
		tasks.removeIf(t -> t.player.equals(id));
		illusions.clear(p);
		rifts.clear(id);
		data(p).chain = null;
		for (WatcherEntity w : watchers()) if (id.equals(w.onlyVisibleTo()) || id.equals(w.targetId())) w.vanish();
		Net.effect(p, "clear", 0);
	}

	public void stopAll() {
		for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) stop(p);
		watchers().forEach(WatcherEntity::vanish);
	}

	public void reset() {
		stopAll();
		Map<String, Boolean> safe = new HashMap<>();
		save.players.forEach((k, v) -> safe.put(k, v.safe));
		save = new HorrorSave();
		safe.forEach((k, v) -> save.players.computeIfAbsent(k, x -> new HorrorSave.PlayerData()).safe = v);
		appearances.clear();
		save();
	}
}
