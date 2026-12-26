package com.doctornowhere.war;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.dream.DreamWorld;
import com.doctornowhere.entity.CorpseEntity;
import com.doctornowhere.entity.ModEntities;
import com.doctornowhere.entity.ShellEntity;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.SoldierEntity.Role;
import com.doctornowhere.entity.VehicleEntity;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.item.Attach;
import com.doctornowhere.item.ModItems;
import com.doctornowhere.network.Net;
import com.doctornowhere.survival.Survival;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.WarMap.Site;
import com.doctornowhere.war.WarMap.Size;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.village.TradeOffer;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The war itself. Far from anybody it is only numbers; near a player the town fills with people, and its battles are fought
 * by them. One instance per running server.
 */
public final class War {
	private static War current;

	public final MinecraftServer server;
	public final ServerWorld world;
	public final WarMap map;
	public final WarSave save;
	private final Path file;
	private final Map<Integer, Garrison> garrisons = new HashMap<>();
	public final Map<Integer, Battle> battles = new HashMap<>();
	private final Map<UUID, Integer> inside = new HashMap<>();
	private final Map<Integer, Long> nextBattle = new HashMap<>();
	private static final Map<ServerWorld, List<LivingEntity>> NEAR = new HashMap<>();
	private static final Map<ServerWorld, List<LivingEntity>> PESTS = new HashMap<>();
	private static final Map<ServerWorld, Long> SPOKE = new HashMap<>();
	private long nextFar;
	public final Terrain land;

	/** Everybody the war has put in one town while somebody is there to see it. */
	private static final class Garrison {
		final List<UUID> people = new ArrayList<>();
		final Map<Role, Integer> want = new java.util.EnumMap<>(Role.class);
		int soldiers, idle, owner;
		boolean parked;
	}

	private War(MinecraftServer server) {
		this.server = server;
		world = server.getOverworld();
		map = WarMap.of(world.getSeed());
		land = new Terrain(world, server.getSavePath(WorldSavePath.ROOT).resolve("doctor_nowhere_land.txt"));
		file = server.getSavePath(WorldSavePath.ROOT).resolve("doctor_nowhere_war.json");
		save = WarSave.load(file);
		if (save.sides.length < Faction.EVERY.length) { // a new world, or one from before players could start their own
			WarSave.Side[] was = save.sides;
			save.sides = java.util.Arrays.copyOf(was, Faction.EVERY.length);
			for (Faction f : Faction.EVERY) {
				if (f.ordinal() < was.length && was[f.ordinal()] != null) continue;
				WarSave.Side s = save.sides[f.ordinal()] = new WarSave.Side();
				s.name = f.title;
				s.color = f.color;
			}
		}
		for (Site s : map.sites) save.towns.computeIfAbsent(s.id(), k -> {
			WarSave.Town t = new WarSave.Town();
			t.owner = s.home().ordinal();
			return t;
		});
		if (save.day < 0) {
			save.day = day();
			Random r = world.getRandom();
			save.truceDay = save.day + 8 + r.nextInt(5);
			save.winterDay = save.day + 25;
			save.moonDay = save.day + 3 + r.nextInt(5);
		}
		Nests.seed(this);
	}

	public static void start(MinecraftServer server) {
		current = new War(server);
		com.doctornowhere.campaign.Campaign.start(current);
	}

	public static void stop() {
		if (current == null) return;
		com.doctornowhere.campaign.Campaign.stop();
		for (Garrison g : current.garrisons.values()) current.dismiss(g);
		com.doctornowhere.mission.Missions.clear();
		com.doctornowhere.rail.Rails.clear();
		com.doctornowhere.sea.Sea.clear();
		com.doctornowhere.prison.Captivity.clear();
		Deep.clear();
		Blast.allDark();
		current.write();
		current.land.close();
		current = null;
		NEAR.clear();
		PESTS.clear();
		SPOKE.clear();
	}

	public static War get() {
		return current;
	}

	public void write() {
		save.write(file);
	}

	public long day() {
		return world.getTimeOfDay() / 24000;
	}

	public WarSave.Person person(ServerPlayerEntity p) {
		return save.person(p.getUuid());
	}

	public WarSave.Town town(Site s) {
		return save.towns.get(s.id());
	}

	public Faction owner(Site s) {
		return Faction.at(town(s).owner);
	}

	/** What a faction calls itself these days. */
	public static String title(Faction f) {
		return current == null ? f.title : current.save.sides[f.ordinal()].name;
	}

	public static int color(Faction f) {
		return current == null ? f.color : current.save.sides[f.ordinal()].color;
	}

	public boolean truce() {
		return day() == save.truceDay && world.isNight();
	}

	public boolean winter() {
		long d = day() - save.winterDay;
		return d >= 0 && d < 6;
	}

	public Site siteAt(ServerPlayerEntity p) {
		if (p.getEntityWorld() != world) return null;
		Site s = map.near(p.getX(), p.getZ(), 6);
		return s == null || p.getY() < map.height(world, s) - 24 ? null : s;
	}

	/** Five factions each one hates more than the rest. */
	public static boolean rivals(Faction a, Faction b) {
		if (a == b) return false;
		if (a.players() || b.players()) return a.hostileToStrangers() || b.hostileToStrangers();
		int d = Math.floorMod(a.ordinal() - b.ordinal(), 15);
		return d == 1 || d == 14 || d == 4 || d == 11 || a.hostileToStrangers() || b.hostileToStrangers();
	}

	// ---------------------------------------------------------------- sides

	public static boolean enemies(SoldierEntity a, SoldierEntity b) {
		if (a == b || com.doctornowhere.campaign.Campaign.peace(a.faction(), b.faction()) || current != null && current.truce() || a.site == -2 || b.site == -2) return false;
		if (neutral(a) || neutral(b)) return false;
		if (!a.role().fights && !b.role().fights) return false;
		if (!b.role().fights) return a.attacker && a.faction().hostileToStrangers();
		if (!a.role().fights) return b.attacker && b.faction().hostileToStrangers();
		return true;
	}

	private static boolean neutral(SoldierEntity s) {
		return switch (s.role()) {
			case PRISONER, WOUNDED, REFUGEE, HITCHHIKER, FAKE, DESERTER -> true;
			default -> s.stance() == SoldierEntity.SURRENDER;
		};
	}

	public static boolean sidesEnemies(Faction f, boolean attacker, int site, SoldierEntity s) {
		return !com.doctornowhere.campaign.Campaign.peace(s.faction(), f) && !neutral(s) && s.site != -2 && (current == null || !current.truce());
	}

	/** Whether a soldier shoots at this player on sight. */
	public static boolean angry(SoldierEntity s, ServerPlayerEntity p) {
		if (current == null || s.site == -2) return false;
		if (s.role() == Role.DESERTER) return s.attacker;
		if (!s.role().fights || current.truce()) return false;
		if (com.doctornowhere.survival.Cult.lockedUp(p)) return false; // they put you in there
		return current.unwelcome(s.faction(), p, s.attacker, s.distanceTo(p) < 6 || s.role() == Role.OFFICER && s.distanceTo(p) < 16);
	}

	public static boolean angryVehicle(VehicleEntity v, ServerPlayerEntity p) {
		if (current == null || p.isCreative() || p.isSpectator() || current.truce() || Survival.untouchable(p)) return false;
		return current.unwelcome(v.faction(), p, v.attacker, false);
	}

	/** Whether this side would shoot somebody rather than let him in. */
	public boolean hostile(ServerPlayerEntity p, Faction f) {
		return f.hostileToStrangers() && !f.id.equals(person(p).faction) || unwelcome(f, p, false, true);
	}

	public boolean angryTo(Faction f, ServerPlayerEntity p) {
		return unwelcome(f, p, false, true);
	}

	boolean unwelcome(Faction f, ServerPlayerEntity p, boolean attacking, boolean close) {
		WarSave.Person w = person(p);
		Faction mine = w.faction == null ? null : Faction.byId(w.faction);
		if (w.wanted.getOrDefault(f.id, 0L) > world.getTime()) return true;
		if (mine == f) return false;
		if (disguise(p) == f && !close) return false;
		if (attacking) return map.near(p.getX(), p.getZ(), 30) != null;
		if (mine != null && com.doctornowhere.campaign.Campaign.peace(mine, f)) return w.standing.getOrDefault(f.id, 0) <= -50; // their people have shaken hands
		if (mine != null && rivals(mine, f)) return true;
		if (f.hostileToStrangers()) return true;
		return w.standing.getOrDefault(f.id, 0) <= -50;
	}

	/** Whose uniform somebody is walking about in, if it is not covered in blood. */
	public static Faction disguise(ServerPlayerEntity p) {
		ItemStack s = p.getEquippedStack(net.minecraft.entity.EquipmentSlot.CHEST);
		if (s.isOf(ModItems.UNIFORM) && Attach.number(s, "blood") < 3) return Faction.byId(Attach.text(s, "faction"));
		return null;
	}

	/** Hurting somebody who had nothing against you. */
	public static void crime(SoldierEntity s, ServerPlayerEntity p, boolean killed) {
		if (current == null || s.site == -2 || s.role() == Role.FAKE) return;
		boolean wanted = angry(s, p) || s.attacker;
		int cost = killed ? 25 : 4;
		if (wanted) cost = killed ? 2 : 0;
		current.standing(p, s.faction(), -cost);
		if (!wanted) current.outrage(p, s.faction(), 600);
		ItemStack u = p.getEquippedStack(net.minecraft.entity.EquipmentSlot.CHEST);
		if (killed && u.isOf(ModItems.UNIFORM)) Attach.put(u, "blood", Attach.number(u, "blood") + 1);
	}

	/** Whether there is a battle going on around here, in a town or in the open. */
	public boolean inBattle(double x, double z) {
		for (Battle b : battles.values()) if (b.site.distance(x, z) < b.site.size().radius + 110) return true; // and the trenches outside
		com.doctornowhere.campaign.Campaign c = com.doctornowhere.campaign.Campaign.get();
		if (c != null) for (var e : c.save.fights) if (!e.over && Math.hypot(e.x - x, e.z - z) < 140) return true;
		return false;
	}

	/** How much of a soldier's bullet a player feels. */
	static double softened(Entity p) {
		var cfg = com.doctornowhere.config.DnConfig.get().war;
		War war = current;
		return war != null && p.getEntityWorld() == war.world && war.inBattle(p.getX(), p.getZ()) ? Math.min(cfg.soldierDamage, cfg.battleDamage) : cfg.soldierDamage;
	}

	/** How likely one of their bullets is to do more to a player than hurt. */
	static double wounds(Entity p) {
		var cfg = com.doctornowhere.config.DnConfig.get().war;
		return cfg.soldierInjuries * (cfg.soldierDamage <= 0 ? 0 : softened(p) / cfg.soldierDamage);
	}

	public static void crimeVehicle(VehicleEntity v, ServerPlayerEntity p) {
		if (current == null || v.kind() == VehicleEntity.Kind.TRUCK) return;
		if (angryVehicle(v, p)) {
			current.shotAt(p, v.faction());
			return;
		}
		if (current.forgiven(v.faction(), v.attacker, v.getX(), v.getZ(), p)) return;
		current.outrage(p, v.faction(), 600);
		current.standing(p, v.faction(), -20);
	}

	/** Where a battle has just ended. The last few shots are part of it. */
	private record Ended(double x, double z, double wide, Faction attacker, long until) {}

	/** Whom somebody has been shooting at lately, by side. */
	private static final class Aim {
		final Map<Faction, Integer> hits = new java.util.EnumMap<>(Faction.class);
		long last, told;
	}

	private final List<Ended> ended = new ArrayList<>();
	private final Map<UUID, Aim> aims = new HashMap<>();

	void battleEnded(Site s, Faction attacker) {
		ended.add(new Ended(s.x(), s.z(), s.size().radius + 110, attacker, world.getTime() + 300));
	}

	private Aim shotAt(ServerPlayerEntity p, Faction f) {
		Aim a = aims.computeIfAbsent(p.getUuid(), k -> new Aim());
		if (world.getTime() - a.last > 6000) a.hits.clear();
		a.last = world.getTime();
		a.hits.merge(f, 1, Integer::sum);
		return a;
	}

	/** Somebody has been hit by a player who fights on the same side. In a battle nobody has the time to ask whose bullet it was. */
	public static boolean stray(SoldierEntity s, ServerPlayerEntity p) {
		if (current == null || s.site == -2 || s.role() == Role.FAKE || s.getEntityWorld() != current.world) return false;
		if (s.hates(p)) {
			current.shotAt(p, s.faction());
			return false;
		}
		return current.forgiven(s.faction(), s.attacker, s.getX(), s.getZ(), p);
	}

	private boolean forgiven(Faction f, boolean attacking, double x, double z, ServerPlayerEntity p) {
		if (!com.doctornowhere.config.DnConfig.get().war.forgiveInBattle || p.getEntityWorld() != world) return false;
		if (person(p).wanted.getOrDefault(f.id, 0L) > world.getTime()) return false;
		Aim aim = shotAt(p, f);
		if (!sameSide(f, attacking, x, z, p, aim)) return false;
		if (world.getTime() - aim.told > 60) {
			aim.told = world.getTime();
			p.sendMessage(Text.literal("That was one of yours.").formatted(Formatting.GRAY), true);
		}
		return true;
	}

	private boolean sameSide(Faction f, boolean attacking, double x, double z, ServerPlayerEntity p, Aim aim) {
		Faction mine = person(p).faction == null ? null : Faction.byId(person(p).faction);
		boolean kin = mine == f || mine != null && com.doctornowhere.campaign.Campaign.friends(mine, f);
		// in a town everybody who has not said otherwise is with those who live there
		for (Battle b : battles.values()) if (b.site.distance(x, z) < b.site.size().radius + 110) return kin || !attacking && f != b.attacker;
		ended.removeIf(e -> world.getTime() > e.until);
		for (Ended e : ended) if (Math.hypot(e.x - x, e.z - z) < e.wide) return kin || !attacking && f != e.attacker;
		com.doctornowhere.campaign.Campaign c = com.doctornowhere.campaign.Campaign.get();
		if (c != null) for (var e : c.save.fights) if (!e.over && Math.hypot(e.x - x, e.z - z) < 140) {
			if (kin) return true;
			Faction a = Faction.at(e.a.faction), b = Faction.at(e.b.faction);
			if (f != a && f != b) continue;
			// in the open a stranger is with whoever he shoots at less
			return aim.hits.getOrDefault(f == a ? b : a, 0) >= aim.hits.getOrDefault(f, 0);
		}
		return false;
	}

	public void outrage(ServerPlayerEntity p, Faction f, int seconds) {
		WarSave.Person w = person(p);
		if (w.wanted.getOrDefault(f.id, 0L) < world.getTime()) p.sendMessage(Text.literal(title(f) + " will shoot you on sight.").formatted(Formatting.RED), false);
		w.wanted.put(f.id, world.getTime() + seconds * 20L);
	}

	public void standing(ServerPlayerEntity p, Faction f, int by) {
		if (by != 0) person(p).standing.merge(f.id, by, (a, b) -> Math.max(-100, Math.min(100, a + b)));
	}

	// ---------------------------------------------------------------- shared lists

	/** Everybody worth shooting at, refreshed once a second. */
	public static List<LivingEntity> combatants(ServerWorld w) {
		return NEAR.getOrDefault(w, List.of());
	}

	/** Zombies, skeletons, spiders and whatever else other mods let out at night. Refreshed once a second. */
	public static List<LivingEntity> pests(ServerWorld w) {
		return PESTS.getOrDefault(w, List.of());
	}

	private static boolean pest(net.minecraft.entity.mob.MobEntity e) {
		if (!e.isAlive() || !(e instanceof net.minecraft.entity.mob.Monster) || e.isAiDisabled() || e.isInvulnerable()) return false;
		if (e instanceof WatcherEntity || e instanceof com.doctornowhere.entity.GuardEntity) return false;
		return e.getTarget() != null || !(e instanceof net.minecraft.entity.mob.EndermanEntity) && !(e instanceof net.minecraft.entity.mob.ZombifiedPiglinEntity); // those two only if they start it
	}

	public static boolean voiceFree(ServerWorld w, SoldierEntity s) {
		long now = w.getTime();
		if (Math.abs(now - SPOKE.getOrDefault(w, 0L)) < (s.getTarget() != null || s.feeling() == SoldierEntity.SCARED ? 34 : 110)) return false;
		SPOKE.put(w, now);
		return true;
	}

	private static SoldierEntity ghost;

	/** Bullets need somebody to have fired them; a vehicle's crew is never seen. */
	public static SoldierEntity gunner(ServerWorld w, Faction f, VehicleEntity v) {
		if (ghost == null || ghost.getEntityWorld() != w) ghost = ModEntities.SOLDIER.create(w, net.minecraft.entity.SpawnReason.EVENT);
		if (ghost == null) return null;
		ghost.enlist(f, Role.GUNNER, v.site);
		ghost.attacker = v.attacker;
		ghost.setPosition(v.getX(), v.getY() - 60, v.getZ());
		return ghost;
	}

	// ---------------------------------------------------------------- ticking

	public static void tick(MinecraftServer server) {
		if (current == null || current.server != server) return;
		War w = current;
		int t = server.getTicks();
		if (t % 20 == 0) {
			for (ServerWorld sw : server.getWorlds()) {
				List<LivingEntity> all = new ArrayList<>();
				for (ServerPlayerEntity p : sw.getPlayers()) if (p.isAlive() && !p.isSpectator()) all.add(p);
				if (!all.isEmpty()) {
					all.addAll(sw.getEntitiesByType(net.minecraft.util.TypeFilter.instanceOf(SoldierEntity.class), LivingEntity::isAlive));
					all.addAll(sw.getEntitiesByType(net.minecraft.util.TypeFilter.instanceOf(WatcherEntity.class), LivingEntity::isAlive));
					all.addAll(sw.getEntitiesByType(net.minecraft.util.TypeFilter.instanceOf(com.doctornowhere.entity.GiantEntity.class), LivingEntity::isAlive));
				}
				NEAR.put(sw, all);
				PESTS.put(sw, all.isEmpty() ? List.of() : new ArrayList<>(sw.getEntitiesByType(net.minecraft.util.TypeFilter.instanceOf(net.minecraft.entity.mob.MobEntity.class), War::pest)));
			}
			if (!w.save.waiting) w.second();
			Noise.fade();
		}
		Wilds.tick(w);
		com.doctornowhere.util.Guard.run("tracks", () -> Tracks.tick(w));
		Convoys.tick(w);
		com.doctornowhere.util.Guard.run("a siege of monsters", () -> Horde.tick(w));
		if (!w.save.waiting) com.doctornowhere.util.Guard.run("camps", () -> com.doctornowhere.prison.Captivity.tick(w));
		if (!w.save.waiting) {
			com.doctornowhere.util.Guard.run("railways", () -> com.doctornowhere.rail.Rails.tick(w));
			com.doctornowhere.util.Guard.run("the sea", () -> com.doctornowhere.sea.Sea.tick(w));
		}
		if (t % 20 == 9) com.doctornowhere.util.Guard.run("ruins", () -> Ruins.second(w));
		if (!w.save.waiting) {
			for (Battle b : List.copyOf(w.battles.values())) b.tick();
			com.doctornowhere.util.Guard.run("masons", () -> {
				Siegeworks.tick(w, t);
				if (t % 20 == 13) Siegeworks.second(w);
			});
			com.doctornowhere.campaign.Campaign.tick();
		}
	}

	private void second() {
		if (!DnConfig.get().war.enabled) return;
		long now = world.getTime();
		for (ServerPlayerEntity p : world.getPlayers()) {
			if (p.isSpectator()) continue;
			visit(p);
			land.second(p, save.person(p.getUuid()), map);
		}
		// fill the towns people are in, empty the ones they left
		for (ServerPlayerEntity p : world.getPlayers()) {
			Site s = map.near(p.getX(), p.getZ(), 80);
			if (s != null) garrisons.computeIfAbsent(s.id(), k -> new Garrison()).idle = 0;
		}
		for (var it = garrisons.entrySet().iterator(); it.hasNext(); ) {
			var e = it.next();
			Garrison g = e.getValue();
			if (g.idle++ > 25 && !battles.containsKey(e.getKey())) {
				dismiss(g);
				it.remove();
			} else if (g.idle < 5) fill(map.byId(e.getKey()), g);
		}
		if (now % 2400 < 20) for (WarSave.Town t : save.towns.values()) {
			t.strength = Math.min(100, t.strength + 5);
			t.supply = Math.min(100, t.supply + 3);
		}
		localBattles(now);
		if (now > nextFar && com.doctornowhere.campaign.Campaign.get() == null) { // otherwise real armies see to it
			nextFar = now + 20L * (150 + world.getRandom().nextInt(180));
			farBattle();
		}
		if (day() != save.day) newDay();
		Roads.second(this);
		Nests.second(this);
		Legends.second(this);
		NestRaid.second(this);
		com.doctornowhere.mission.Missions.second(this);
		com.doctornowhere.rail.Rails.second(this);
		com.doctornowhere.sea.Sea.second(this);
		com.doctornowhere.prison.Captivity.second(this);
		com.doctornowhere.util.Guard.run("deep", () -> Deep.second(this));
		Wilds.second(this);
		Fires.second(this);
		com.doctornowhere.survival.Deeds.second(this);
		com.doctornowhere.story.Story.second(this);
		if (now % 1200 < 20) write();
	}

	private void visit(ServerPlayerEntity p) {
		Site s = siteAt(p);
		Integer was = inside.get(p.getUuid());
		WarSave.Person w = person(p);
		if (s == null) {
			if (inside.remove(p.getUuid()) != null && was != null) com.doctornowhere.survival.Deeds.left(p, this, map.byId(was));
			// towns seen from a distance are towns heard of
			Site far = map.near(p.getX(), p.getZ(), 90);
			if (far != null && !w.seen.contains(far.id()) && w.heard.add(far.id())) p.sendMessage(Text.literal(town(far).overrun ? "Dark roofs ahead. No lights." : world.isNight() ? "Lights ahead." : "Smoke ahead.").formatted(Formatting.GRAY), true);
			return;
		}
		if (was != null && was == s.id()) return;
		inside.put(p.getUuid(), s.id());
		boolean first = w.seen.add(s.id());
		w.heard.add(s.id());
		Faction o = owner(s);
		com.doctornowhere.survival.Scenes.text(p, s.name(), town(s).overrun ? "Nobody is left" : title(o) + ", " + s.size().title, 90, town(s).overrun ? 0x8A1010 : color(o) | 0x505050);
		if (town(s).overrun) return;
		if (first && s.size() == Size.BIG && w.scenes.add("bigcity")) com.doctornowhere.survival.Scenes.bigCity(p, s, map.height(world, s));
		if (unwelcome(o, p, false, false)) p.sendMessage(Text.literal(w.faction != null && !w.faction.equals(o.id) && !o.hostileToStrangers() ? "They are at war with the side you joined." : "You are not welcome here.").formatted(Formatting.RED), false);
		else if (o == Faction.LANTERN_GUARD && world.isNight() && !o.id.equals(w.faction)) p.sendMessage(Text.literal("The Lantern Guard do not open after dark. Stay under the lamps.").formatted(Formatting.GOLD), false);
	}

	private void newDay() {
		long d = day();
		if (d < save.day) save.day = d;
		Random r = world.getRandom();
		save.day = d;
		if (d > save.truceDay) save.truceDay = d + 8 + r.nextInt(5);
		if (d > save.winterDay + 6) save.winterDay = d + 19 + r.nextInt(6);
		if (d > save.moonDay) save.moonDay = d + 3 + r.nextInt(6);
		for (Faction f : Faction.ALL) if (save.sides[f.ordinal()].returns == d) comeBack(f);
		com.doctornowhere.survival.Life.newDay(this);
		Legends.newDay(this);
		Dawn.show(this);
		save.yesterday.clear();
		save.towns.forEach((k, t) -> save.yesterday.put(k, t.overrun ? -2 : t.owner));
		if (save.news.size() > 30) save.news.subList(0, save.news.size() - 30).clear();
		write();
	}

	public void news(String s) {
		save.news.add(s);
	}

	// ---------------------------------------------------------------- garrisons

	private void dismiss(Garrison g) {
		for (UUID u : g.people) {
			Entity e = world.getEntity(u);
			if (e != null) e.discard();
		}
		g.people.clear();
	}

	private static double crowdScale() {
		return DnConfig.get().war.armySize / 30.0;
	}

	int soldiersFor(Site s) {
		int army = DnConfig.get().war.armySize;
		double k = Math.max(0.35, town(s).strength / 100);
		return (int) Math.round(k * switch (s.size()) {
			case VILLAGE -> Math.min(6, Math.max(3, army / 4));
			case CITY -> Math.max(5, army * 0.7);
			case BIG -> army;
		});
	}

	/** Holes in the walls are filled in again after a couple of days. Nothing anybody has put there is touched. */
	private void mend(Site s, WarSave.Town t) {
		com.doctornowhere.campaign.Campaign k = com.doctornowhere.campaign.Campaign.get();
		if (k != null && !k.city(s.id()).breaches.isEmpty()) return; // the wall first, and that is being seen to stone by stone
		if (t.wrecked == WarSave.Town.NEVER || day() < t.wrecked + 2 || battles.containsKey(s.id()) || Fires.burning() > 0) return;
		t.wrecked = WarSave.Town.NEVER;
		int r = s.size().radius, y = map.height(world, s), i = 0;
		for (int cx = s.x() - r >> 4; cx <= s.x() + r >> 4; cx++) for (int cz = s.z() - r >> 4; cz <= s.z() + r >> 4; cz++) {
			int x0 = cx << 4, z0 = cz << 4;
			Roads.later(20 + 2 * i++, () -> {
				if (!world.isChunkLoaded(x0 >> 4, z0 >> 4) || battles.containsKey(s.id())) {
					t.wrecked = day() - 2;
					return;
				}
				Paint p = new Paint(world, x0, z0, x0 + 15, z0 + 15, true);
				TownBuilder.draw(p, s, y, x0, z0, x0 + 15, z0 + 15);
				p.finish();
			});
		}
		com.doctornowhere.campaign.Campaign c = com.doctornowhere.campaign.Campaign.get();
		if (c != null) c.growth.mend(s);
	}

	/** People of this town who can come and help build. */
	public SoldierEntity[] hands(Site s, Vec3d at, int n) {
		Garrison g = garrisons.get(s.id());
		if (g == null) return new SoldierEntity[0];
		List<SoldierEntity> out = new ArrayList<>();
		for (UUID u : g.people) if (out.size() < n && world.getEntity(u) instanceof SoldierEntity e && e.isAlive() && e.role() == Role.CIVILIAN) out.add(e);
		for (SoldierEntity e : out) e.post = at;
		return out.toArray(new SoldierEntity[0]);
	}

	/** Somewhere to be when there is nothing to do. */
	public Vec3d home(Site s) {
		return new Vec3d(s.x() + world.getRandom().nextInt(17) - 7.5, map.height(world, s), s.z() + world.getRandom().nextInt(17) - 7.5);
	}

	/** Somebody who lives in one of the houses the town has added. */
	private static final String OUTSIDE = "lives_outside";

	private void fill(Site s, Garrison g) {
		WarSave.Town t = town(s);
		g.people.removeIf(u -> !(world.getEntity(u) instanceof LivingEntity e) || !e.isAlive());
		if (t.overrun) return;
		mend(s, t);
		if (g.owner != t.owner) {
			if (g.people.size() > 0 && !battles.containsKey(s.id())) dismiss(g);
			g.owner = t.owner;
		}
		Faction f = owner(s);
		Map<Role, Integer> have = new java.util.EnumMap<>(Role.class);
		Map<Role, Integer> outside = new java.util.EnumMap<>(Role.class);
		int soldiers = 0;
		for (UUID u : g.people) if (world.getEntity(u) instanceof SoldierEntity e) {
			if (e.role().fights) soldiers++;
			else if (e.getCommandTags().contains(OUTSIDE)) outside.merge(e.role(), 1, Integer::sum);
			else have.merge(e.role(), 1, Integer::sum);
		}
		com.doctornowhere.campaign.Campaign k = com.doctornowhere.campaign.Campaign.get();
		TownPlan plan = TownPlan.of(s);
		int made = 0;
		Battle now = battles.get(s.id());
		boolean early = now != null && now.early(), fighting = now != null && !early;
		// the people who are always there
		for (Role role : new Role[]{Role.TRADER, Role.OFFICIAL, Role.DOCTOR, Role.CIVILIAN}) {
			int want = switch (role) {
				case TRADER -> f.hostileToStrangers() ? 0 : plan.all(TownPlan.Kind.TRADER).size() + (s.size() == Size.VILLAGE ? 0 : 1);
				case OFFICIAL -> s.size() == Size.VILLAGE ? 0 : 1;
				case DOCTOR -> plan.all(TownPlan.Kind.CLINIC).size();
				default -> (int) Math.max(2, Math.round((s.size() == Size.VILLAGE ? 5 : s.size() == Size.CITY ? 12 : 18) * crowdScale()));
			};
			List<Vec3d> out = k == null || fighting ? List.of() : k.growth.rooms(s, switch (role) { // and whoever has moved into the new houses
				case DOCTOR -> new TownPlan.Kind[]{TownPlan.Kind.CLINIC};
				case TRADER -> f.hostileToStrangers() ? new TownPlan.Kind[0] : new TownPlan.Kind[]{TownPlan.Kind.MARKET};
				case OFFICIAL -> new TownPlan.Kind[0];
				default -> new TownPlan.Kind[]{TownPlan.Kind.HOUSE, TownPlan.Kind.TALL, TownPlan.Kind.WORKSHOP, TownPlan.Kind.GARDEN};
			});
			// the two are counted apart: when half of a city is not loaded, the other half still has its people
			int homes = Math.min(role == Role.CIVILIAN ? DnConfig.get().performance.lowEnd ? 4 : 10 : 1, out.size());
			for (int n = outside.getOrDefault(role, 0), tries = 0; n < homes && made < 4 && tries < homes; tries++) {
				if (!put(s, g, f, role, out.get((n + tries) % out.size()))) continue;
				if (world.getEntity(g.people.get(g.people.size() - 1)) instanceof SoldierEntity e) e.addCommandTag(OUTSIDE);
				made++;
				n++;
			}
			for (int n = have.getOrDefault(role, 0); n < want && made < 4; n++) {
				List<TownPlan.Lot> lots = plan.all(role == Role.TRADER ? (n >= plan.all(TownPlan.Kind.TRADER).size() ? new TownPlan.Kind[]{TownPlan.Kind.MARKET} : new TownPlan.Kind[]{TownPlan.Kind.TRADER}) : role == Role.OFFICIAL ? new TownPlan.Kind[]{TownPlan.Kind.HALL}
						: role == Role.DOCTOR ? new TownPlan.Kind[]{TownPlan.Kind.CLINIC} : new TownPlan.Kind[]{TownPlan.Kind.HOUSE, TownPlan.Kind.TALL, TownPlan.Kind.INN, TownPlan.Kind.WORKSHOP});
				if (lots.isEmpty()) break;
				TownPlan.Lot l = lots.get(n % lots.size());
				Vec3d at = new Vec3d(l.cx() + 0.5, map.height(world, s), role == Role.OFFICIAL ? l.z0() + 1.5 : l.cz() - 0.5);
				if (put(s, g, f, role, at)) made++;
				else break;
			}
		}
		int want = fighting ? 0 : soldiersFor(s);
		if (f == Faction.FORSAKEN) want = Math.max(3, want * 2 / 3);
		List<Role> roster = SoldierEntity.WarRoster.valueOf(s.size().name()).roles;
		for (int n = soldiers; n < want && made < (early ? 12 : 5); n++) {
			Role role = roster.get(n % roster.size());
			TownPlan.Lot l = plan.lots.get(world.getRandom().nextInt(plan.lots.size()));
			boolean up = role == Role.SNIPER && plan.first(TownPlan.Kind.TOWER) != null;
			Vec3d at = up ? towerTop(s, plan.first(TownPlan.Kind.TOWER)) : new Vec3d(l.cx() + 8.5, map.height(world, s), l.cz() + world.getRandom().nextInt(13) - 6);
			if (put(s, g, f, role, at)) made++;
		}
		if (!g.parked && s.size() == Size.BIG && !fighting) {
			g.parked = true;
			if (!t.sabotaged && world.getEntitiesByClass(VehicleEntity.class, new net.minecraft.util.math.Box(s.x() - 100, -64, s.z() - 100, s.x() + 100, 320, s.z() + 100), v -> v.kind() == VehicleEntity.Kind.PARKED).isEmpty()) for (TownPlan.Lot l : plan.all(TownPlan.Kind.YARD)) for (int i = -1; i <= 1; i += 2) {
				VehicleEntity v = VehicleEntity.spawn(world, new Vec3d(l.cx() + i * 3 + 0.5, map.height(world, s) + 0.2, l.cz() + 0.5), VehicleEntity.Kind.PARKED, f, i * 20);
				if (v != null) {
					v.site = s.id();
					g.people.add(v.getUuid());
				}
			}
		}
	}

	private Vec3d towerTop(Site s, TownPlan.Lot l) {
		return new Vec3d(l.cx() + 1.5, map.height(world, s) + (s.size() == Size.VILLAGE ? 10 : 14), l.cz() + 1.5);
	}

	private boolean put(Site s, Garrison g, Faction f, Role role, Vec3d at) {
		if (!world.isChunkLoaded((int) Math.floor(at.x) >> 4, (int) Math.floor(at.z) >> 4)) return false;
		var spot = Mc.standNear(world, at, 2F);
		if (spot.isEmpty() || Math.abs(spot.get().y - at.y) > 6) return false;
		SoldierEntity e = SoldierEntity.spawn(world, spot.get(), f, role, s.id());
		if (e == null) return false;
		dress(e);
		g.people.add(e.getUuid());
		return true;
	}

	/** As well as their side can. */
	static void dress(SoldierEntity e) {
		com.doctornowhere.campaign.Campaign c = com.doctornowhere.campaign.Campaign.get();
		if (c != null && e.role().fights) e.outfit(c.realm(e.faction().ordinal()).level(com.doctornowhere.campaign.Realm.Tech.ARMOR) / 2, false);
	}

	public static void died(SoldierEntity s, Entity by) {
		if (current == null) return;
		com.doctornowhere.campaign.Campaign.died(s, by);
		com.doctornowhere.story.Story.killed(s, by);
		Site site = current.map.byId(s.site);
		if (site != null && !s.attacker && s.role().fights) {
			WarSave.Town t = current.town(site);
			t.strength = Math.max(0, t.strength - 100.0 / Math.max(6, current.soldiersFor(site) * 2.5));
		}
		Battle b = current.battles.get(s.site);
		if (b != null) b.died(s);
		Nests.feed(current, s.getX(), s.getZ());
		for (SoldierEntity o : current.world.getEntitiesByClass(SoldierEntity.class, s.getBoundingBox().expand(16), o -> o != s && o.faction() == s.faction())) o.lostFriend(s, by);
	}

	/** Somebody found a body. */
	public static void alarm(SoldierEntity finder, CorpseEntity body) {
		if (current == null) return;
		for (ServerPlayerEntity p : current.world.getPlayers()) if (p.squaredDistanceTo(body) < 60 * 60) {
			Net.sound(p, "minecraft:block.bell.use", Mc.pos(finder).add(0, 3, 0), 4F, 0.9F);
			if (p.squaredDistanceTo(body) < 30 * 30 && disguise(p) != finder.faction()) {
				finder.grudge(p, 40);
				p.sendMessage(Text.literal("They found the body.").formatted(Formatting.RED), true);
			}
		}
	}

	// ---------------------------------------------------------------- battles

	private void localBattles(long now) {
		if (com.doctornowhere.story.Ending.still()) return;
		HashSet<Integer> here = new HashSet<>(inside.values());
		nextBattle.keySet().removeIf(k -> !here.contains(k));
		for (int id : here) {
			Site s = map.byId(id);
			if (s == null || battles.containsKey(id) || town(s).overrun || Horde.of(s) != null) continue;
			Random r = world.getRandom();
			long at = nextBattle.computeIfAbsent(id, k -> now + 20L * 60 * 3 + (long) (r.nextInt(20 * 60 * 9) / Math.max(0.1, DnConfig.get().war.battleFrequency)));
			if (now < at || truce() || !DnConfig.get().war.battles) continue;
			boolean free = false;
			for (ServerPlayerEntity p : world.getPlayers()) if (inside.getOrDefault(p.getUuid(), -1) == id && !p.isCreative()) free = true;
			if (!free) continue;
			nextBattle.put(id, now + 20L * 60 * (8 + r.nextInt(7)));
			startBattle(s, null);
		}
	}

	public Faction aggressor(Site s) {
		List<Site> n = map.neighbors(s);
		java.util.Collections.shuffle(n, new java.util.Random(world.getRandom().nextLong()));
		for (Site o : n) if (!town(o).overrun && owner(o) != owner(s) && !owner(o).players() && !com.doctornowhere.campaign.Campaign.peace(owner(o), owner(s))) return owner(o);
		List<Faction> all = new ArrayList<>(List.of(Faction.ALL));
		all.removeIf(f -> f == owner(s) || save.sides[f.ordinal()].returns >= 0 || !rivals(f, owner(s)));
		return all.isEmpty() ? Faction.COLLECTORS : all.get(world.getRandom().nextInt(all.size()));
	}

	public Battle startBattle(Site s, Faction by) {
		if (battles.containsKey(s.id())) return battles.get(s.id());
		if (by != null) com.doctornowhere.campaign.Campaign.off(by, owner(s));
		com.doctornowhere.campaign.Campaign c = com.doctornowhere.campaign.Campaign.get();
		com.doctornowhere.campaign.Engagement e = null;
		if (c != null && !town(s).overrun) { // somebody's army, and not people out of the air
			e = c.strike(s, by);
			if (e != null) by = Faction.at(e.a.faction);
		}
		if (e != null) {
			Battle b = siege(s, by, e);
			e.town = true;
			return b;
		}
		if (by == null) by = aggressor(s);
		com.doctornowhere.campaign.Campaign.off(by, owner(s));
		Battle b = new Battle(this, s, by);
		battles.put(s.id(), b);
		return b;
	}

	/** The part of a siege that is fought in front of a player. */
	public Battle siege(Site s, Faction by, com.doctornowhere.campaign.Engagement e) {
		if (battles.containsKey(s.id())) return battles.get(s.id());
		Battle b = new Battle(this, s, by);
		b.take(e);
		battles.put(s.id(), b);
		return b;
	}

	/** One decided out of sight. */
	private void farBattle() {
		if (com.doctornowhere.story.Ending.still()) return;
		Random r = world.getRandom();
		for (int tries = 0; tries < 30; tries++) {
			Site s = map.sites.get(r.nextInt(map.sites.size()));
			if (town(s).overrun && r.nextInt(3) > 0 || battles.containsKey(s.id()) || garrisons.containsKey(s.id())) continue;
			Site from = null;
			for (Site o : map.neighbors(s)) if (!town(o).overrun && (town(s).overrun || owner(o) != owner(s))) from = o;
			if (from == null) continue;
			double a = town(from).strength * (0.5 + r.nextDouble()) * (from.size().ordinal() + 1.5), d = town(s).overrun ? 40 : town(s).strength * (0.6 + r.nextDouble()) * (s.size().ordinal() + 1.6) * (0.5 + town(s).supply / 200);
			resolve(s, owner(from), a > d, false);
			horizon(s);
			return;
		}
	}

	/** Flashes and thunder in the true direction of a fight somewhere else. */
	private void horizon(Site s) {
		for (ServerPlayerEntity p : world.getPlayers()) {
			double d = s.distance(p.getX(), p.getZ());
			if (d > 1100 || d < 120) continue;
			Vec3d dir = new Vec3d(s.x() - p.getX(), 0, s.z() - p.getZ()).normalize();
			Net.data(p, "horizon", "{\"x\":" + dir.x + ",\"z\":" + dir.z + ",\"d\":" + d + ",\"n\":" + (12 + world.getRandom().nextInt(14)) + "}");
		}
	}

	/** Applies what a battle decided. */
	public boolean resolve(Site s, Faction attacker, boolean won, boolean seen) {
		WarSave.Town t = town(s);
		Faction old = owner(s);
		if (!won) {
			t.streak = 0;
			t.streakBy = -1;
			t.strength = Math.max(20, t.strength - 25);
			if (seen) news(s.name() + " held. " + title(attacker) + " fell back.");
			return false;
		}
		if (t.overrun) {
			t.overrun = false;
			take(s, attacker);
			news(title(attacker) + " drove the monsters out of " + s.name() + ".");
			return true;
		}
		t.streak = t.streakBy == attacker.ordinal() ? t.streak + 1 : 1;
		t.streakBy = attacker.ordinal();
		if (t.streak < s.size().winsNeeded) {
			t.strength = Math.max(15, t.strength - 45);
			news(title(attacker) + " won a battle at " + s.name() + ". One more and it is theirs.");
			return false;
		}
		take(s, attacker);
		news(s.name() + " has fallen. It belongs to " + title(attacker) + " now.");
		if (save.towns.values().stream().noneMatch(x -> x.owner == old.ordinal() && !x.overrun)) destroyed(old, attacker);
		return true;
	}

	private void take(Site s, Faction f) {
		WarSave.Town t = town(s);
		Faction from = Faction.at(t.owner);
		com.doctornowhere.campaign.Campaign.taken(s, f, from);
		t.owner = f.ordinal();
		t.streak = 0;
		t.streakBy = -1;
		t.strength = 60;
		t.supply = 60;
		t.sabotaged = false;
		t.poisoned = false;
		t.gate = false;
		t.fell = day();
		com.doctornowhere.util.Guard.run("a capital", () -> com.doctornowhere.story.Ending.taken(this, s, f, from));
	}

	private void destroyed(Faction f, Faction by) {
		if (f.players()) { // it is over when they say it is
			news(title(f) + " have lost their last town. They have not given up.");
			return;
		}
		WarSave.Side s = save.sides[f.ordinal()];
		s.returns = day() + 5 + world.getRandom().nextInt(6);
		s.destroyedBy = by.ordinal();
		news(s.name + " is gone. Not one town left.");
		for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
			WarSave.Person w = person(p);
			if (f.id.equals(w.faction)) {
				w.faction = null;
				p.sendMessage(Text.literal(s.name + " has been destroyed. You belong to nobody now.").formatted(Formatting.DARK_RED), false);
				com.doctornowhere.story.Ending.lost(this, p, f, s.name, by);
			}
		}
	}

	private void comeBack(Faction f) {
		WarSave.Side s = save.sides[f.ordinal()];
		String old = s.name;
		s.returns = -1;
		s.rebirths++;
		String[] a = {"The New ", "The Risen ", "The Last ", "The Ashen ", "The Red "}, b = {"Remnant", "Covenant", "Hand", "Hundred", "Return", "Wake"};
		Random r = world.getRandom();
		s.name = a[r.nextInt(a.length)] + b[r.nextInt(b.length)];
		int c = f.color, k = 40 + r.nextInt(40);
		s.color = Math.min(255, (c >> 16 & 255) + k) << 16 | Math.max(0, (c >> 8 & 255) - k / 2) << 8 | Math.min(255, (c & 255) + k / 3);
		List<Site> from = new ArrayList<>(map.sites);
		int revenge = s.destroyedBy;
		from.removeIf(x -> x.size() != Size.VILLAGE || garrisons.containsKey(x.id()));
		java.util.Collections.shuffle(from, new java.util.Random(r.nextLong()));
		from.sort(java.util.Comparator.comparingInt(x -> town(x).owner == revenge ? 0 : x.home() == f ? 1 : 2));
		for (int i = 0; i < 3 && i < from.size(); i++) {
			town(from.get(i)).overrun = false;
			take(from.get(i), f);
		}
		news("Three towns woke under a flag nobody knows: " + s.name + ".");
		for (ServerPlayerEntity p : world.getPlayers()) com.doctornowhere.survival.Scenes.text(p, s.name, "Someone has come back with a grudge", 200);
	}

	/** Monsters take a town. */
	public void overrun(Site s) {
		WarSave.Town t = town(s);
		if (t.overrun) return;
		Faction old = owner(s);
		t.overrun = true;
		Garrison g = garrisons.remove(s.id());
		if (g != null) dismiss(g);
		news("No word from " + s.name() + ". The lights are out.");
		if (save.towns.values().stream().noneMatch(x -> x.owner == old.ordinal() && !x.overrun)) destroyed(old, old);
	}

	public void garrisonAdd(Site s, Entity e) {
		Garrison g = garrisons.get(s.id());
		if (g != null) g.people.add(e.getUuid());
	}

	// ---------------------------------------------------------------- vehicles and what is left of them

	public static void reinforce(ServerWorld w, Vec3d at, VehicleEntity from) {
		if (current == null) return;
		SoldierEntity s = SoldierEntity.spawn(w, at, from.faction(), Role.ELITE, from.site);
		if (s == null) return;
		s.attacker = from.attacker;
		Site site = current.map.byId(from.site);
		if (site != null) s.orders = new Vec3d(site.x(), at.y, site.z());
		Battle b = current.battles.get(from.site);
		if (b != null) b.joined(s);
	}

	public static void wreck(ServerWorld w, Vec3d at, VehicleEntity.Kind k, Faction f) {
		if (current == null) return;
		if (k == VehicleEntity.Kind.GUN_TRUCK) {
			cargo(w, at, Loot.Kind.CONVOY);
			Site s = current.map.nearest(at.x, at.z);
			if (s != null) current.town(s).supply = Math.max(0, current.town(s).supply - 30);
		} else if (k == VehicleEntity.Kind.PARKED || k == VehicleEntity.Kind.TANK) {
			for (int i = 0; i < 4; i++) net.minecraft.block.Block.dropStack(w, BlockPos.ofFloored(at), new ItemStack(ModItems.SCRAP_METAL, 2 + w.getRandom().nextInt(4)));
			if (k == VehicleEntity.Kind.PARKED) {
				Site s = current.map.near(at.x, at.z, 0);
				if (s != null) current.town(s).sabotaged = true;
			}
		}
	}

	/** What a supply column was carrying, when there was no truck to burn. */
	public static void spill(ServerWorld w, Vec3d at) {
		if (current != null) cargo(w, at, Loot.Kind.CONVOY);
	}

	private static void cargo(ServerWorld w, Vec3d at, Loot.Kind kind) {
		BlockPos p = null;
		for (int i = 0; i < 25 && p == null; i++) { // beside it, if there is something just here
			int k = i == 0 ? 12 : i <= 12 ? i - 1 : i;
			p = Mc.standNear(w, at.add(k % 5 - 2, 0, k / 5 - 2), 1F).map(BlockPos::ofFloored).filter(o -> Math.abs(o.getY() - at.y) < 6 && w.getBlockState(o).isReplaceable()).orElse(null);
		}
		for (int i = 0; i < 9 && p == null; i++) { // on top of whatever is there, then
			int x = (int) Math.floor(at.x) + i % 3 * 2 - 2, z = (int) Math.floor(at.z) + i / 3 * 2 - 2;
			BlockPos o = new BlockPos(x, w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z), z);
			if (Math.abs(o.getY() - at.y) < 6 && w.getBlockState(o).isReplaceable()) p = o;
		}
		if (p == null) return;
		w.setBlockState(p, Blocks.BARREL.getDefaultState());
		if (w.getBlockEntity(p) instanceof net.minecraft.block.entity.BarrelBlockEntity c) {
			java.util.Random r = new java.util.Random(w.getRandom().nextLong());
			int slot = 0;
			for (ItemStack s : Loot.town(kind, r)) if (slot < 27) c.setStack(slot++, s);
		}
	}

	public static void crashSite(ServerWorld w, Vec3d at, VehicleEntity.Kind k, Faction f) {
		if (current == null) return;
		cargo(w, at.add(3, 0, 1), Loot.Kind.CRASH);
		if (DnConfig.get().war.blockDamage) {
			Random r = w.getRandom();
			for (int i = 0; i < 26; i++) {
				BlockPos p = BlockPos.ofFloored(at.add(r.nextGaussian() * 3, 0, r.nextGaussian() * 3));
				p = new BlockPos(p.getX(), w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, p.getX(), p.getZ()), p.getZ());
				BlockState s = (r.nextInt(3) == 0 ? Blocks.IRON_BLOCK : r.nextBoolean() ? Blocks.GRAY_CONCRETE : Blocks.IRON_BARS).getDefaultState();
				if (w.getBlockState(p).isReplaceable()) w.setBlockState(p, s);
			}
		}
		for (ServerPlayerEntity p : w.getPlayers()) if (p.squaredDistanceTo(at) < 400 * 400) p.sendMessage(Text.literal("It came down. Somebody will come for what was inside.").formatted(Formatting.GRAY), true);
		Roads.later(20 * 100, () -> {
			for (int i = 0; i < 5; i++) {
				var s = Mc.standNear(w, at.add(26 + i, 0, 20), 2F);
				if (s.isEmpty()) continue;
				SoldierEntity e = SoldierEntity.spawn(w, s.get(), f, i == 0 ? Role.OFFICER : Role.REGULAR, -1);
				if (e != null) e.orders = at;
			}
		});
	}

	/** A charge stuck to something parked. */
	public static boolean plant(VehicleEntity v, ServerPlayerEntity p, ItemStack s) {
		if (current == null) return false;
		s.decrementUnlessCreative(1, p);
		p.sendMessage(Text.literal("Eight seconds."), true);
		for (SoldierEntity e : current.world.getEntitiesByClass(SoldierEntity.class, v.getBoundingBox().expand(14), e -> e.role().fights && e.canSee(p) && disguise(p) != e.faction())) e.grudge(p, 60);
		for (int i = 0; i < 8; i++) {
			int n = i;
			Roads.later(20 * i, () -> {
				if (!v.isRemoved()) for (ServerPlayerEntity o : current.world.getPlayers()) if (o.squaredDistanceTo(v) < 900) Net.sound(o, "minecraft:block.note_block.hat", Mc.pos(v), 1.5F, 1F + n * 0.1F);
			});
		}
		Roads.later(160, () -> {
			if (!v.isRemoved()) v.hurt(2000, p);
		});
		return true;
	}

	public static void trainTick(VehicleEntity v) {
		Roads.train(v);
	}

	public static void reveal(SoldierEntity s, ServerPlayerEntity p) {
		com.doctornowhere.survival.Life.reveal(s, p);
	}

	public static void traded(SoldierEntity s, ServerPlayerEntity p, TradeOffer o) {
		if (current != null) current.standing(p, s.faction(), 1);
	}

	public Collection<Integer> occupied() {
		return inside.values();
	}

	public boolean isInside(ServerPlayerEntity p) {
		return inside.containsKey(p.getUuid());
	}

	/** Puts a shell on a random part of town. */
	public void bombard(Site s, Entity by) {
		Random r = world.getRandom();
		double a = r.nextDouble() * Math.PI * 2, d = r.nextDouble() * s.size().radius * 0.8;
		Vec3d at = new Vec3d(s.x() + Math.cos(a) * d, map.height(world, s) + 2, s.z() + Math.sin(a) * d);
		if (world.isChunkLoaded((int) at.x >> 4, (int) at.z >> 4)) ShellEntity.launch(world, by, at.add(0, 70, 0), new Vec3d(0, -1.4, 0), ShellEntity.Kind.MORTAR);
	}

	static boolean overworld(ServerPlayerEntity p) {
		return p.getEntityWorld().getRegistryKey() == World.OVERWORLD && !DreamWorld.isIn(p);
	}

	/** Used by the chest rule: somebody opened what belongs to the town. */
	public void theft(ServerPlayerEntity p, BlockPos at) {
		if (world.getBlockEntity(at) instanceof ChestBlockEntity && siteAt(p) != null) com.doctornowhere.story.Story.did(p, "chest");
		if (!com.doctornowhere.config.DnConfig.get().war.lootingAngers) return; // it is how people get on in this world
		Site s = siteAt(p);
		if (s == null || town(s).overrun || p.isCreative()) return;
		if (person(p).home == s.id() && person(p).standing.getOrDefault(owner(s).id, 0) >= 60) return;
		if (world.getBlockEntity(at) instanceof ChestBlockEntity) caught(p);
	}

	/** Doing something they would mind, if anybody is there to see it. */
	public void caught(ServerPlayerEntity p) {
		Site s = siteAt(p);
		if (s == null || p.isCreative()) return;
		for (SoldierEntity e : world.getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(16, 6, 16), e -> e.role().fights && e.stance() != SoldierEntity.LYING && e.canSee(p))) {
			if (disguise(p) == e.faction() && e.distanceTo(p) > 4) continue;
			e.say("warn", 1.4F);
			outrage(p, owner(s), 600);
			standing(p, owner(s), -10);
			return;
		}
	}
}
