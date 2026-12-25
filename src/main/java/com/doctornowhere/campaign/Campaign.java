package com.doctornowhere.campaign;

import com.doctornowhere.DoctorNowhereMod;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.util.Guard;
import com.doctornowhere.war.Battle;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.doctornowhere.war.WarSave;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.entity.Entity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.Heightmap;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Every army on the map, where it is going and why. One per running server, beside {@link War}. */
public final class Campaign {
	private static final int STEP = 40;
	private static Campaign current;

	public final War war;
	public final ServerWorld world;
	public final CampaignSave save;
	public final Load load = new Load();
	private final Path file;
	private final ExecutorService writer = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "The Watcher campaign writer");
		t.setDaemon(true);
		return t;
	});
	private final Random random = new Random();
	private final Map<Integer, Army> byId = new HashMap<>();
	private final Map<Integer, List<Integer>> roads = new HashMap<>();
	private final ArrayDeque<Engagement> due = new ArrayDeque<>();
	/** Commanders who have just been killed. */
	private final ArrayDeque<Integer> fallen = new ArrayDeque<>();
	private int nextCity, nextFaction, age;
	private long ticks;
	public final Growth growth;
	public final Diplomacy talks;
	public final Veterans people;
	public final Villagers villages;
	public final Camp camp;

	private Campaign(War war) {
		this.war = war;
		world = war.world;
		file = war.server.getSavePath(WorldSavePath.ROOT).resolve("doctor_nowhere_campaign.json");
		save = CampaignSave.load(file);
		if (save.realms.length < Faction.EVERY.length) {
			Realm[] all = new Realm[Faction.EVERY.length];
			for (int i = 0; i < all.length; i++) all[i] = i < save.realms.length && save.realms[i] != null ? save.realms[i] : new Realm();
			save.realms = all;
		}
		ticks = save.steps;
		for (Realm r : save.realms) {
			r.room(Faction.EVERY.length);
			if (r.lastRaised > ticks) r.lastRaised = ticks - 2400; // from before the clock was kept
		}
		for (Army a : save.armies) if (a.idleSince > ticks) a.idleSince = ticks;
		growth = new Growth(this);
		talks = new Diplomacy(this);
		people = new Veterans(this);
		villages = new Villagers(this);
		camp = new Camp(this);
		for (WarMap.Site s : war.map.sites) {
			City c = save.cities.computeIfAbsent(s.id(), k -> City.found(s));
			if (c.districts == null || c.districts.length < City.District.values().length) c.districts = java.util.Arrays.copyOf(c.districts == null ? new int[0] : c.districts, City.District.values().length);
		}
		for (WarMap.Road r : war.map.roads) {
			roads.computeIfAbsent(r.a().id(), k -> new ArrayList<>()).add(r.b().id());
			roads.computeIfAbsent(r.b().id(), k -> new ArrayList<>()).add(r.a().id());
		}
		for (Army a : save.armies) byId.put(a.id, a);
		for (Army a : save.armies) if (a.engagement >= 0 && save.fights.stream().noneMatch(f -> f.id == a.engagement)) release(a); // half a file is not a reason to stand still for ever
	}

	// ---------------------------------------------------------------- from outside

	public static void start(War war) {
		current = null;
		Guard.run("the campaign", () -> current = new Campaign(war));
	}

	/** @return null when there is none, or when it has been switched off */
	public static Campaign get() {
		return current != null && DnConfig.get().campaign.enabled ? current : null;
	}

	public static void stop() {
		if (current == null) return;
		Campaign c = current;
		current = null;
		Plans.clear();
		for (Engagement e : c.save.fights) if (e.field != null) e.field.leave();
		for (Army a : c.save.armies) if (a.seen != null) a.seen.leave();
		Guard.run("building sites", c.growth::stop);
		Guard.run("tents", c.camp::stop);
		c.save.steps = c.ticks;
		String json = c.save.toJson();
		c.writer.shutdown();
		try {
			c.writer.awaitTermination(10, TimeUnit.SECONDS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
		CampaignSave.write(c.file, json);
	}

	public void write() {
		save.steps = ticks;
		String json = save.toJson();
		writer.execute(() -> CampaignSave.write(file, json));
	}

	public DnConfig.Campaign settings() {
		return DnConfig.get().campaign;
	}

	public Army army(int id) {
		return byId.get(id);
	}

	public Officer officer(int id) {
		return save.officers.get(id);
	}

	public Realm realm(int faction) {
		return save.realms[Math.floorMod(faction, save.realms.length)];
	}

	public City city(int site) {
		return save.cities.get(site);
	}

	public Random random() {
		return random;
	}

	public Collection<Army> armies() {
		return save.armies;
	}

	public Engagement fight(int id) {
		for (Engagement e : save.fights) if (e.id == id) return e;
		return null;
	}

	/** Whether two sides are not shooting at each other just now, for whatever reason. */
	/** Somebody wants these two to fight, so whatever they had agreed on is off. Two sides with a truce would only look at each other. */
	public static void off(Faction a, Faction b) {
		if (a != b && current != null && peace(a, b)) current.talks.end(a, b, false);
	}

	/** One side has given up before another, and that is for good. */
	public static void surrender(Faction f, Faction to) {
		if (current == null) return;
		current.realm(f.ordinal()).truce[to.ordinal()] = current.realm(to.ordinal()).truce[f.ordinal()] = Long.MAX_VALUE / 4;
		current.realm(f.ordinal()).feeling[to.ordinal()] = current.realm(to.ordinal()).feeling[f.ordinal()] = 10;
		for (Army a : current.save.armies) if (!a.garrison && a.engagement < 0 && a.order == Army.Order.MARCH && (a.faction == f.ordinal() || a.faction == to.ordinal())) {
			WarMap.Site s = current.war.map.byId(a.target);
			if (s != null && current.war.owner(s).ordinal() == (a.faction == f.ordinal() ? to : f).ordinal()) current.release(a);
		}
	}

	/** Everybody who is on his way to fight somebody turns round. */
	public static void home() {
		if (current != null) for (Army a : List.copyOf(current.save.armies)) if (!a.garrison && a.fights() && a.engagement < 0 && a.order == Army.Order.MARCH) current.release(a);
	}

	public static boolean peace(Faction a, Faction b) {
		if (a == b) return true;
		Campaign c = current;
		if (com.doctornowhere.story.Ending.quiet(a, b)) return true;
		if (c == null || !DnConfig.get().campaign.enabled) return false;
		Realm r = c.save.realms[a.ordinal()];
		int i = b.ordinal();
		return r.ally[i] || r.truce[i] > c.save.clock || r.trade[i] > c.save.clock;
	}

	/** Whether one side lets the other's armies through. */
	private boolean passes(Faction a, Faction b) {
		return friends(a, b) || realm(a.ordinal()).trade[b.ordinal()] > save.clock;
	}

	/** Whether two sides fight for each other. */
	public static boolean friends(Faction a, Faction b) {
		if (a == b) return true;
		Campaign c = current;
		return c != null && DnConfig.get().campaign.enabled && c.save.realms[a.ordinal()].ally[b.ordinal()];
	}

	public void ally(Faction a, Faction b, boolean yes) {
		realm(a.ordinal()).ally[b.ordinal()] = realm(b.ordinal()).ally[a.ordinal()] = yes;
		int k = yes ? 60 : -40;
		realm(a.ordinal()).feeling[b.ordinal()] = realm(b.ordinal()).feeling[a.ordinal()] = k;
		record("treaty", War.title(a) + (yes ? " and " + War.title(b) + " are allies." : " are at war with " + War.title(b) + " again."));
	}

	/** Who really leads an army in a fight: the best commander there. */
	List<Army> armies(Engagement.Side s) {
		List<Army> out = new ArrayList<>();
		for (int id : s.armies) if (army(id) != null) out.add(army(id));
		return out;
	}

	Officer commander(Engagement.Side s) {
		Officer best = null;
		int most = -1;
		for (int id : s.armies) {
			Army a = army(id);
			Officer o = a == null ? null : officer(a.commander);
			if (o == null) continue;
			int k = a.size() + o.experience * 2 + (a.player != null ? 100000 : 0);
			if (k > most) {
				most = k;
				best = o;
			}
		}
		return best;
	}

	/** Whether a player has taken charge of this side. */
	boolean commanded(Engagement.Side s) {
		for (int id : s.armies) if (army(id) != null && army(id).player != null) return true;
		return false;
	}

	int temper(int faction) {
		Faction f = Faction.at(faction);
		return switch (f.attitude) {
			case SHOOT, HUNT, KIDNAP -> 16;
			case TOLERATE -> 5;
			case WELCOME -> -6;
		};
	}

	// ---------------------------------------------------------------- telling people

	public void record(String kind, String text) {
		save.history.add(new CampaignSave.Event(war.day(), kind, text));
		if (save.history.size() > 400) save.history.subList(0, save.history.size() - 400).clear();
	}

	/** To everybody who could hear it. @param big worth it even for people who want to be left alone */
	void say(Engagement e, Engagement.Side s, String text, boolean big) {
		String how = settings().announcements;
		if (how.equals("off") || how.equals("few") && !big) return;
		if (!big) { // not every thought anybody has
			if (ticks - e.told < 170) return;
			e.told = ticks;
		}
		for (ServerPlayerEntity p : world.getPlayers()) if (Math.hypot(p.getX() - e.x, p.getZ() - e.z) < (big ? 220 : 120)) p.sendMessage(Text.literal("[" + War.title(Faction.at(s.faction)).replaceFirst("^The ", "") + "] ").styled(t -> t.withColor(bright(War.color(Faction.at(s.faction))))).append(Text.literal(text).formatted(Formatting.GRAY)), false);
	}

	/**
	 * An officer says it out loud. @param radio heard by everybody near through whatever is listening, and not across the field
	 * @return the words, or null when nobody was there to hear them
	 */
	String speak(Engagement e, Engagement.Side s, String what, boolean radio) {
		if (e.over || !settings().officerVoices || ticks - e.spoke < 90 && !radio) return null;
		Faction f = Faction.at(s.faction).look();
		Officer o = commander(s);
		String key = com.doctornowhere.entity.Voices.next("people_" + f.id + ".order_" + what, o != null && o.id % 2 == 1 ? "f" : "m", world.getRandom());
		if (key == null) return null;
		net.minecraft.util.math.Vec3d from = null;
		boolean heard = false;
		for (ServerPlayerEntity p : world.getPlayers()) {
			double d = Math.hypot(p.getX() - e.x, p.getZ() - e.z);
			if (d > (radio ? 190 : 120)) continue;
			if (from == null && !radio) from = mouth(e, s, p);
			heard = true;
			com.doctornowhere.entity.Voices.play(p, key, radio || from == null ? p.getEyePos().add(0.6, 0.2, 0.6) : from, radio ? 0.7F : from == null ? 0.5F : 3.2F, false);
		}
		if (!heard) return null;
		e.spoke = ticks;
		String words = com.doctornowhere.entity.Voices.words(key);
		say(e, s, (o == null ? "Somebody" : o.name) + (radio ? " on the radio" : "") + ": \"" + words + "\"", radio);
		if (!radio && random.nextInt(10) < 7) com.doctornowhere.war.Roads.later(com.doctornowhere.entity.Voices.ticks(key) + 10 + random.nextInt(18), () -> {
			reply(e, s, s.grumble ? "no" : "yes");
			s.grumble = false;
		});
		return words;
	}

	/** How often anybody in the ranks has said anything. */
	public int replies;

	/** One of the people who are standing there says something back. @param what yes, no, down or seen */
	void reply(Engagement e, Engagement.Side s, String what) {
		if (e.over || !settings().officerVoices || !settings().soldiersAnswer) return;
		Faction f = Faction.at(s.faction).look();
		SoldierEntity who = null;
		for (ServerPlayerEntity p : world.getPlayers()) {
			if (who != null || p.isSpectator() || Math.hypot(p.getX() - e.x, p.getZ() - e.z) > 120) continue;
			double least = 60 * 60;
			for (var l : War.combatants(world)) if (l instanceof SoldierEntity q && q.isAlive() && q.role().fights && q.role() != SoldierEntity.Role.OFFICER && q.stance() != SoldierEntity.DOWN && q.stance() != SoldierEntity.SURRENDER && !q.hasCustomName() && q.faction().ordinal() == s.faction) {
				double d = q.squaredDistanceTo(p) * (0.5 + random.nextDouble());
				if (d < least) {
					least = d;
					who = q;
				}
			}
		}
		if (who == null) return;
		String key = com.doctornowhere.entity.Voices.next("people_" + f.id + ".order_" + what, who.look() % 2 == 1 ? "f" : "m", world.getRandom());
		if (key == null) return;
		replies++;
		Army a = army(who.army);
		Squad q = a == null ? null : a.with(who.trooper);
		String name = q == null ? "Somebody" : Trooper.name(q.men.get(q.men.find(who.trooper)));
		for (ServerPlayerEntity p : world.getPlayers()) if (p.squaredDistanceTo(who) < 75 * 75) {
			com.doctornowhere.entity.Voices.play(p, key, who.getEyePos(), 2.2F, false);
			p.sendMessage(Text.literal(name + ": \"" + com.doctornowhere.entity.Voices.words(key) + "\"").styled(t -> t.withColor(bright(War.color(Faction.at(s.faction))))), false);
		}
	}

	/** The officer of that side who is nearest to whoever is listening. */
	private net.minecraft.util.math.Vec3d mouth(Engagement e, Engagement.Side s, ServerPlayerEntity p) {
		SoldierEntity best = null;
		double least = 1e9;
		for (var l : War.combatants(world)) if (l instanceof SoldierEntity q && q.isAlive() && q.role().fights && q.faction().ordinal() == s.faction && Math.hypot(q.getX() - e.x, q.getZ() - e.z) < 130) {
			double d = q.squaredDistanceTo(p) * (q.hasCustomName() || q.role() == SoldierEntity.Role.OFFICER ? 0.2 : 1);
			if (d < least) {
				least = d;
				best = q;
			}
		}
		return best == null ? null : best.getEyePos();
	}

	static int bright(int c) {
		int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255, most = Math.max(r, Math.max(g, b));
		double k = most >= 160 ? 1 : 160.0 / Math.max(1, most);
		return (int) Math.min(255, r * k) << 16 | (int) Math.min(255, g * k) << 8 | (int) Math.min(255, b * k);
	}

	// ---------------------------------------------------------------- ticking

	public static void tick() {
		Campaign c = get();
		if (c == null) return;
		long t = System.nanoTime();
		Guard.run("the campaign", c::run);
		c.load.took(System.nanoTime() - t);
	}

	private void run() {
		ticks++;
		load.tick(war.server, settings().adaptive);
		if (++age < 40) return;
		// what somebody is looking at comes first
		for (Engagement e : List.copyOf(save.fights)) if (e.field != null) e.field.tick();
		for (Army a : save.armies) if (a.seen != null) a.seen.tick();
		mourn();
		Guard.run("building sites", () -> growth.tick(ticks));
		Guard.run("tents", () -> camp.tick(ticks));
		if (ticks % 20 == 0) second();
		if (ticks % STEP == 0) due.addAll(save.fights);
		long until = System.nanoTime() + (long) (settings().backgroundMicros * 1000L / Math.max(1, load.level()));
		while (!due.isEmpty() && System.nanoTime() < until) {
			Engagement e = due.poll();
			if (!e.over) e.step(this, random);
			if (due.size() > 400) due.clear(); // it cannot keep up; the battles go on more slowly
		}
		if (ticks % 4 == 0 && load.level() < 3) cities();
		if (ticks % 200 == 0 && !war.truce()) strategy();
		if (ticks % 1200 == 0) write();
	}

	private void cities() {
		List<WarMap.Site> all = war.map.sites;
		if (all.isEmpty()) return;
		WarMap.Site s = all.get(nextCity++ % all.size());
		WarSave.Town t = war.town(s);
		City c = city(s.id());
		int was = c.level;
		Economy.turn(c, s, t, realm(t.owner), settings(), besieged(s.id()));
		if (c.level != was && c.last >= 0) growth.owe(c, City.District.values()[c.last]);
		if (c.level != was && c.level % 25 == 0) record("growth", s.name() + " has grown to " + (int) c.people + " people.");
	}

	public boolean besieged(int site) {
		if (war.battles.containsKey(site)) return true;
		for (Engagement e : save.fights) if (e.site == site) return true;
		return false;
	}

	/** Once a second: who is on the road, who has met whom, and who is being watched. */
	private void second() {
		save.clock++;
		if (save.clock % 2 == 0) Guard.run("building sites", growth::second);
		PlayerFactions.second(this);
		Guard.run("people who are remembered", people::second);
		Guard.run("villages", villages::second);
		Guard.run("tents", camp::second);
		if (save.clock % 3 == 0) Guard.run("an army that is not there", () -> Plans.look(this));
		for (Army a : List.copyOf(save.armies)) {
			if (a.engagement < 0 && (a.order == Army.Order.MARCH || a.order == Army.Order.RETREAT)) march(a);
			watch(a);
			if (a.raids >= 0 && a.engagement < 0 && a.order == Army.Order.REST && save.clock % 5 == 0) raided(a);
			if (a.carriers && a.cargo == null && a.engagement < 0 && a.seen == null) {
				disband(a);
				continue;
			}
			if (a.order == Army.Order.SERVE) {
				ServerPlayerEntity p = a.player == null ? null : war.server.getPlayerManager().getPlayer(java.util.UUID.fromString(a.player));
				if (a.fit() == 0 && a.size() == 0) disband(a);
				else if (p == null || a.seen == null) ArmyCommand.dismiss(this, a);
			}
		}
		contacts();
		for (Engagement e : List.copyOf(save.fights)) {
			if (e.over) {
				if (e.field == null) save.fights.remove(e);
				continue;
			}
			reinforce(e);
			if (settings().supplyLines) for (Engagement.Side s : new Engagement.Side[]{e.a, e.b}) for (int id : s.armies) if (army(id) != null && !army(id).garrison) army(id).supplies = Math.max(0, army(id).supplies - 0.03F * (1 - 0.08F * realm(s.faction).level(Realm.Tech.SUPPLY)));
			if (e.site >= 0) siege(e);
			else field(e);
		}
	}

	// ---------------------------------------------------------------- raising and moving

	private Army create(int faction, int home, String name) {
		Army a = new Army();
		a.id = save.nextArmy++;
		a.faction = faction;
		a.home = home;
		a.name = name;
		a.idleSince = ticks;
		WarMap.Site s = war.map.byId(home);
		if (s != null) {
			a.x = s.x();
			a.z = s.z();
		}
		save.armies.add(a);
		byId.put(a.id, a);
		return a;
	}

	private static String nth(int n) {
		return n + (n % 100 / 10 == 1 ? "th" : n % 10 == 1 ? "st" : n % 10 == 2 ? "nd" : n % 10 == 3 ? "rd" : "th");
	}

	/** @param n how many, whatever the town can spare; the ones who are not there yet are the ones who have just been called up */
	public Army raise(Faction f, WarMap.Site home, int n) {
		return raise(f, home, n, false);
	}

	/** @param asked whether somebody has asked for exactly so many, whatever an army may usually be */
	public Army raise(Faction f, WarMap.Site home, int n, boolean asked) {
		n = Math.max(4, Math.min(asked ? 1000 : settings().maxArmySize, n));
		int count = 1;
		for (Army a : save.armies) if (a.faction == f.ordinal() && !a.garrison) count = Math.max(count, number(a.name) + 1);
		Army a = create(f.ordinal(), home.id(), nth(count) + " " + War.title(f).replaceFirst("^The ", "") + " Army");
		fill(a, n);
		record("army", "The " + a.name + " was raised at " + home.name() + ", " + a.size() + " strong.");
		return a;
	}

	/** A handful of people and whatever they are told to carry. */
	Army column(Faction f, WarMap.Site from, int n) {
		Army a = create(f.ordinal(), from.id(), War.title(f).replaceFirst("^The ", "") + " supply column");
		fill(a, n);
		a.tanks = 0;
		a.trucks = Wheels.motored(f) ? 1 : 0;
		a.carriers = true;
		return a;
	}

	/** A few people who have decided to follow somebody. */
	Army volunteers(Faction f, double x, double z, int n) {
		int count = 1;
		for (Army o : save.armies) if (o.faction == f.ordinal() && o.fights()) count = Math.max(count, number(o.name) + 1);
		Army a = create(f.ordinal(), -1, nth(count) + " " + War.title(f).replaceFirst("^The ", "") + " Army");
		a.x = x;
		a.z = z;
		fill(a, n);
		return a;
	}

	/** Takes so many out of an army, whole squads as far as it goes, and makes them one of their own. */
	Army split(Army from, int n) {
		Army a = create(from.faction, from.home, "Detachment of the " + from.name);
		a.x = from.x;
		a.z = from.z;
		a.supplies = from.supplies;
		unsee(from);
		List<Long> men = new ArrayList<>();
		for (Squad q : List.copyOf(from.squads)) {
			for (int i = q.size() - 1; i >= 0 && men.size() < n; i--) if (Trooper.wound(q.men.get(i)) == 0) men.add(q.men.remove(i));
			if (men.size() >= n) break;
		}
		Organizer.enlist(a, men, save);
		sort(a);
		sort(from);
		return a;
	}

	/** Puts an army at a player's side. */
	void serve(Army a, ServerPlayerEntity p) {
		a.player = p.getUuidAsString();
		a.order = Army.Order.SERVE;
		a.route = new ArrayList<>();
		a.x = p.getX();
		a.z = p.getZ();
		a.seen = Detachment.beside(this, a, p);
	}

	/** A player has gone. Whoever was with them goes home. */
	public static void left(ServerPlayerEntity p) {
		Campaign c = get();
		if (c == null) return;
		for (Army a : List.copyOf(c.save.armies)) if (p.getUuidAsString().equals(a.player)) {
			if (a.order == Army.Order.SERVE) ArmyCommand.dismiss(c, a);
			else a.player = null;
		}
	}

	private static int number(String s) {
		int n = 0;
		for (int i = 0; i < s.length() && Character.isDigit(s.charAt(i)); i++) n = n * 10 + s.charAt(i) - '0';
		return n;
	}

	/** New people, trained as well as the side can train them. */
	void fill(Army a, int n) {
		Realm r = realm(a.faction);
		List<Long> men = new ArrayList<>(n);
		int training = Math.min(3, r.level(Realm.Tech.ARMS) / 2 + (Faction.at(a.faction).attitude == Faction.Attitude.SHOOT ? 1 : 0));
		for (int i = 0; i < n; i++) men.add(Trooper.gear(Trooper.recruit(save.nextTrooper++, training, random), Math.min(7, r.level(Realm.Tech.ARMOR) + training)));
		boolean fresh = a.size() == 0;
		Organizer.enlist(a, men, save);
		if (fresh && !a.garrison) {
			a.tanks = (int) Math.round(Wheels.tanks(this, a) * (0.5 + random.nextDouble() * 0.5));
			a.trucks = (int) Math.round(Wheels.trucks(this, a) * (0.5 + random.nextDouble() * 0.5));
			a.choppers = random.nextInt(2) == 0 ? 0 : Wheels.choppers(this, a);
		}
		sort(a);
	}

	public void sort(Army a) {
		Organizer.sort(a, save, temper(a.faction), random);
	}

	public void disband(Army a) {
		unsee(a);
		save.armies.remove(a);
		byId.remove(a.id);
		save.officers.remove(a.commander);
		save.officers.remove(a.second);
		for (Group g : a.groups) save.officers.remove(g.officer);
	}

	/** The way from one town to another through land that will let them pass. */
	private List<Integer> route(int from, int to, Faction f) {
		Map<Integer, Integer> came = new HashMap<>();
		ArrayDeque<Integer> open = new ArrayDeque<>();
		came.put(from, from);
		open.add(from);
		while (!open.isEmpty()) {
			int k = open.poll();
			if (k == to) {
				List<Integer> out = new ArrayList<>();
				for (int i = to; ; i = came.get(i)) {
					out.add(0, i);
					if (i == from) return out;
				}
			}
			for (int n : roads.getOrDefault(k, List.of())) {
				if (came.containsKey(n)) continue;
				WarMap.Site s = war.map.byId(n);
				if (n != to && !war.town(s).overrun && !passes(f, war.owner(s))) continue;
				came.put(n, k);
				open.add(n);
			}
		}
		return null;
	}

	/** @return what is in the way, or null when they have set off */
	public String send(Army a, WarMap.Site to, Army.Order how) {
		if (a.order == Army.Order.SERVE) return "They are with their leader.";
		WarMap.Site from = war.map.nearest(a.x, a.z);
		if (from == null || to == null) return "There is no road.";
		if (a.engagement >= 0 && how != Army.Order.RETREAT) return "They are fighting.";
		if (from == to) {
			a.route = new ArrayList<>(List.of(to.id()));
			a.target = to.id();
			a.order = how;
			a.path = null;
			a.travelled = 0;
			return null;
		}
		List<Integer> r = route(from.id(), to.id(), Faction.at(a.faction));
		if (r == null) return "Every road there is held by somebody else.";
		a.route = r;
		a.target = to.id();
		a.order = how;
		a.path = null;
		a.travelled = 0;
		unsee(a);
		return null;
	}

	/** The road as points, from where they stand. */
	private void path(Army a) {
		List<double[]> out = new ArrayList<>();
		out.add(new double[]{a.x, a.z});
		for (int i = 0; i + 1 < a.route.size(); i++) {
			WarMap.Site s = war.map.byId(a.route.get(i)), t = war.map.byId(a.route.get(i + 1));
			WarMap.Road road = null;
			for (WarMap.Road r : war.map.roads) if (r.a().id() == s.id() && r.b().id() == t.id() || r.a().id() == t.id() && r.b().id() == s.id()) road = r;
			if (road == null) continue;
			boolean on = road.a().id() == s.id();
			for (int k = 0; k <= 24; k++) out.add(road.at(on ? k / 24.0 : 1 - k / 24.0));
		}
		WarMap.Site to = war.map.byId(a.target);
		if (out.size() == 1) out.add(new double[]{to.x(), to.z()});
		CampaignSave.Own flag = a.raids < 0 ? null : PlayerFactions.by(this, Faction.at(a.raids));
		if (flag != null) { // and from the last bend of the road straight at it
			int k = 0;
			for (int i = 0; i < out.size(); i++) if (Math.hypot(out.get(i)[0] - flag.x, out.get(i)[1] - flag.z) < Math.hypot(out.get(k)[0] - flag.x, out.get(k)[1] - flag.z)) k = i;
			while (out.size() > k + 1) out.remove(out.size() - 1);
			out.add(new double[]{flag.x, flag.z});
		}
		// they do not walk back to the middle of the town they are standing beside
		int best = 1;
		for (int i = 1; i < Math.min(26, out.size()); i++) if (Math.hypot(out.get(i)[0] - a.x, out.get(i)[1] - a.z) < Math.hypot(out.get(best)[0] - a.x, out.get(best)[1] - a.z)) best = i;
		List<double[]> way = new ArrayList<>();
		way.add(out.get(0));
		way.addAll(out.subList(Math.min(best, out.size() - 1), out.size()));
		a.path = way.toArray(new double[0][]);
		a.length = 0;
		for (int i = 1; i < a.path.length; i++) a.length += Math.hypot(a.path[i][0] - a.path[i - 1][0], a.path[i][1] - a.path[i - 1][1]);
		a.travelled = 0;
	}

	/** @return x, z and which way the road goes there */
	public double[] at(Army a, double far) {
		if (a.path == null) path(a);
		double left = Math.max(0, far);
		for (int i = 1; i < a.path.length; i++) {
			double dx = a.path[i][0] - a.path[i - 1][0], dz = a.path[i][1] - a.path[i - 1][1], d = Math.hypot(dx, dz);
			if (left <= d || i == a.path.length - 1) {
				double f = d < 0.01 ? 0 : Math.min(1, left / d);
				return new double[]{a.path[i - 1][0] + dx * f, a.path[i - 1][1] + dz * f, Math.atan2(dz, dx)};
			}
			left -= d;
		}
		return new double[]{a.x, a.z, 0};
	}

	/** Blocks in a second. */
	double pace(Army a) {
		return (a.order == Army.Order.RETREAT ? 3.2 : a.cargo != null && a.escort == null ? 3 : 2.6) * settings().marchSpeed * (0.7 + a.supplies * 0.003);
	}

	private void march(Army a) {
		WarMap.Site to = war.map.byId(a.target);
		if (to == null) {
			release(a);
			return;
		}
		if (com.doctornowhere.rail.Rails.carries(this, a) || com.doctornowhere.sea.Sea.carries(this, a)) return;
		if (a.path == null) path(a);
		a.travelled += pace(a);
		double[] q = at(a, a.travelled);
		a.x = q[0];
		a.z = q[1];
		a.supplies = Math.max(0, a.supplies - 0.05F * (1 - 0.08F * realm(a.faction).level(Realm.Tech.SUPPLY)));
		if (a.cargo != null) {
			if (a.travelled >= a.length - 1 || to.distance(a.x, a.z) < to.size().radius + (a.feeds >= 0 ? 74 : 8)) Supply.arrived(this, a);
			else Supply.ambush(this, a);
			return;
		}
		if (a.raids >= 0) {
			if (a.travelled >= a.length - 34) raided(a);
			return;
		}
		boolean hostile = !peace(Faction.at(a.faction), war.owner(to)) || war.town(to).overrun;
		double left = to.distance(a.x, a.z);
		if (a.rings == to.id() && left < to.size().radius + 150) { // and here they sit down
			release(a);
			return;
		}
		if (a.order == Army.Order.MARCH && hostile && left < to.size().radius + 62) {
			if (war.town(to).overrun) { // nobody to fight but what is in there, and they have brought enough
				war.resolve(to, Faction.at(a.faction), true, false);
				release(a);
			} else if (!war.truce()) attack(a, to);
			return;
		}
		if (a.travelled >= a.length - 1 || left < 10) release(a);
	}

	public void release(Army a) {
		a.engagement = -1;
		a.order = Army.Order.REST;
		a.route = new ArrayList<>();
		a.path = null;
		a.travelled = 0;
		a.idleSince = ticks;
		unsee(a);
	}

	// ---------------------------------------------------------------- battles

	private Engagement open(double x, double z, int site, String name) {
		Engagement e = new Engagement();
		e.id = save.nextFight++;
		e.x = x;
		e.z = z;
		e.site = site;
		e.name = name;
		save.fights.add(e);
		return e;
	}

	private void enter(Engagement e, Engagement.Side s, Army a) {
		if (s.armies.contains(a.id)) return;
		unsee(a);
		s.armies.add(a.id);
		int n = a.fit();
		if (s.started == 0 || e.steps == 0) s.started += n;
		else s.arrived += n;
		a.engagement = e.id;
		a.order = Army.Order.FIGHT;
	}

	/** Two armies that have run into each other in the open. */
	public Engagement meet(Army a, Army b) {
		Engagement e = open((a.x + b.x) / 2, (a.z + b.z) / 2, -1, "");
		WarMap.Site s = war.map.nearest(e.x, e.z);
		e.name = "the fields near " + (s == null ? "nowhere" : s.name());
		e.heading = Math.atan2(b.z - a.z, b.x - a.x);
		e.a.faction = a.faction;
		e.b.faction = b.faction;
		enter(e, e.a, a);
		enter(e, e.b, b);
		say(e, e.a, "The " + a.name + " and the " + b.name + " have found each other.", true);
		return e;
	}

	public Engagement attack(Army a, WarMap.Site s) {
		for (Engagement e : save.fights) if (e.site == s.id() && !e.over) {
			if (e.a.faction == a.faction) enter(e, e.a, a);
			return e;
		}
		Engagement e = open(s.x(), s.z(), s.id(), s.name());
		if (a.quiet) {
			a.quiet = false;
			if (dark()) {
				e.surprise = 24;
				war.news("They came to " + s.name() + " in the dark, when nobody would, and half of the garrison was still looking for its boots.");
			}
		}
		e.heading = Math.atan2(s.z() - a.z, s.x() - a.x);
		e.a.faction = a.faction;
		e.b.faction = war.town(s).owner;
		enter(e, e.a, a);
		enter(e, e.b, garrison(s));
		if (walled(s)) e.wall = city(s.id()).wall;
		for (Army o : save.armies) if (o.fights() && o.engagement < 0 && o.faction == e.b.faction && o.order == Army.Order.REST && s.distance(o.x, o.z) < s.size().radius + 40) enter(e, e.b, o);
		say(e, e.a, "The " + a.name + ", " + a.fit() + " strong, has reached " + s.name() + ".", true);
		return e;
	}

	/** Whether there is a wall round it that somebody would have to get through first. */
	public boolean walled(WarMap.Site s) {
		return settings().sieges && s.size() != WarMap.Size.VILLAGE;
	}

	/** Something solid to be behind, near here. */
	public net.minecraft.util.math.Vec3d cover(net.minecraft.util.math.Vec3d at, double face) {
		return Land.cover(this, at, face);
	}

	/** Night, for whoever is out in it. */
	boolean dark() {
		return world.isNight();
	}

	/** Has a look at the ground, somewhere else than on the main thread. */
	void survey(Engagement e) {
		if (!settings().landMatters) return;
		try {
			writer.execute(() -> {
				Land l = Land.survey(world, e.x, e.z, e.heading);
				war.server.execute(() -> e.land = l);
			});
		} catch (java.util.concurrent.RejectedExecutionException ignored) { } // the world is being closed
	}

	/** There is a hole in the wall. */
	void breached(Engagement e, Random r) {
		breach(war.map.byId(e.site), e.heading + Math.PI + (r.nextDouble() - 0.5) * 0.5, false);
		e.wall = 0;
		for (Engagement.Side s : new Engagement.Side[]{e.a, e.b}) for (int id : s.armies) if (army(id) != null) for (Squad q : army(id).squads) q.morale = Math.max(0, Math.min(90, q.morale + (s == e.a ? 9 : -7)));
		speak(e, e.a, "breach", false);
		say(e, e.a, "The wall of " + e.name + " is open.", true);
	}

	/** The same, in front of somebody. */
	public void stormed(Engagement e) {
		e.wall = 0;
		speak(e, e.a, "breach", false);
	}

	/** @param seen whether it has already happened in the world, or still has to */
	public void breach(WarMap.Site s, double angle, boolean seen) {
		City k = city(s.id());
		k.wall = 0;
		City.Breach b = new City.Breach();
		b.angle = angle;
		b.open = seen;
		k.breaches.removeIf(o -> Math.abs(net.minecraft.util.math.MathHelper.wrapDegrees(Math.toDegrees(o.angle - angle))) < 12);
		k.breaches.add(b);
		while (k.breaches.size() > 4) k.breaches.remove(0);
		record("siege", "The wall of " + s.name() + " was broken open.");
	}

	/** The people behind the walls: as many as the town can feed and has not lost lately. */
	private Army garrison(WarMap.Site s) {
		WarSave.Town t = war.town(s);
		Army g = create(t.owner, s.id(), s.name() + " garrison");
		g.garrison = true;
		int n = (int) Math.round(standing(s) * Math.max(0.15, t.strength / 100));
		fill(g, Math.max(4, Math.min(settings().maxArmySize, n)));
		for (Squad q : g.squads) q.morale = 76;
		return g;
	}

	int standing(WarMap.Site s) {
		double k = switch (s.size()) {
			case VILLAGE -> 22;
			case CITY -> 85;
			case BIG -> 190;
		};
		return (int) Math.min(settings().maxArmySize, (k + city(s.id()).people * 0.004) * (1 + realm(war.town(s).owner).level(Realm.Tech.WALLS) * 0.04));
	}

	private void contacts() {
		if (war.truce()) return;
		List<Army> out = new ArrayList<>();
		for (Army a : save.armies) if (!a.garrison && a.engagement < 0 && a.order != Army.Order.REST && a.order != Army.Order.SERVE && a.fit() > 0) out.add(a);
		for (int i = 0; i < out.size(); i++) for (int j = i + 1; j < out.size(); j++) {
			Army a = out.get(i), b = out.get(j);
			if (a.engagement >= 0 || b.engagement >= 0 || !a.fights() && !b.fights() || a.order == Army.Order.RETREAT && b.order == Army.Order.RETREAT || peace(Faction.at(a.faction), Faction.at(b.faction))) continue;
			if (Math.abs(a.x - b.x) < 72 && Math.abs(a.z - b.z) < 72 && war.map.near(a.x, a.z, 30) == null) meet(a, b);
		}
	}

	/** Friends who have got there. */
	private void reinforce(Engagement e) {
		for (Army a : save.armies) {
			if (!a.fights() || a.engagement >= 0 || a.order == Army.Order.RETREAT || a.order == Army.Order.SERVE || a.fit() == 0) continue;
			Engagement.Side s = with(a, e, true) ? e.a : with(a, e, false) ? e.b : null;
			if (s == null || Math.hypot(a.x - e.x, a.z - e.z) > (e.site >= 0 ? war.map.byId(e.site).size().radius + 66 : 80) || a.order == Army.Order.REST) continue;
			enter(e, s, a);
			s.morale = Math.min(90, s.morale + 8);
			for (int id : s.armies) if (army(id) != null) for (Squad q : army(id).squads) q.morale = Math.min(90, q.morale + 6);
			say(e, s, "The " + a.name + (a.faction == s.faction ? "" : " of " + War.title(Faction.at(a.faction))) + " is here: " + a.fit() + " more.", true);
		}
	}

	/** Whether an army would fight on this side of a battle: its own, or its allies' as long as it has no peace with the others. */
	private static boolean with(Army a, Engagement e, boolean first) {
		int us = e.side(first).faction, them = e.side(!first).faction;
		return a.faction == us || a.faction != them && friends(Faction.at(a.faction), Faction.at(us)) && !peace(Faction.at(a.faction), Faction.at(them));
	}

	/** Somebody has asked for help. The nearest army that has nothing better to do sets off. */
	void help(Engagement e, boolean first) {
		Engagement.Side s = e.side(first);
		Army best = null;
		double least = 2600;
		for (Army a : save.armies) {
			if (!a.fights() || !with(a, e, first) || a.engagement >= 0 || a.order != Army.Order.REST || a.player != null || a.fit() < 12) continue;
			double d = Math.hypot(a.x - e.x, a.z - e.z) * (a.faction == s.faction ? 1 : 1.5);
			if (d < least) {
				least = d;
				best = a;
			}
		}
		Officer o = commander(s);
		WarMap.Site to = e.site >= 0 ? war.map.byId(e.site) : war.map.nearest(e.x, e.z);
		speak(e, s, "help", true);
		if (best == null || to == null || random.nextDouble() > settings().reinforcements) {
			say(e, s, (o == null ? "Somebody" : o.name) + " has asked for help. Nobody can be spared.", false);
			return;
		}
		if (send(best, to, Army.Order.MARCH) == null) {
			Engagement.Side who = s;
			com.doctornowhere.war.Roads.later(130, () -> speak(e, who, "come", true));
			say(e, s, (o == null ? "Somebody" : o.name) + " has asked for help. The " + best.name + " is on its way.", true);
		}
	}

	void kill(Engagement.Side s, Random r) {
		for (int id : s.armies) {
			Army a = army(id);
			if (a == null || a.squads.isEmpty()) continue;
			a.kills++;
			Squad q = a.squads.get(r.nextInt(a.squads.size()));
			if (q.size() == 0) return;
			int i = r.nextInt(q.size());
			q.men.set(i, Trooper.learn(q.men.get(i), 9));
			return;
		}
	}

	void lost(Engagement.Side s, long t) {
		realm(s.faction).soldiersLost++;
		for (int id : s.armies) if (army(id) != null) {
			army(id).lost++;
			break;
		}
		Officer o = commander(s);
		if (o == null || o.player != null || random.nextInt(900) != 0) return; // it happens to them as well
		fallen.add(o.id); // somebody else takes over in a moment, and not while his people are being counted
	}

	private void mourn() {
		for (int id; !fallen.isEmpty(); ) {
			id = fallen.poll();
			Officer o = officer(id);
			if (o == null) continue;
			for (Army a : List.copyOf(save.armies)) if (a.commander == id) {
				Engagement e = fight(a.engagement);
				fell(a, o, e == null ? null : e.a.armies.contains(a.id) ? e.a : e.b);
			}
		}
	}

	private void fell(Army a, Officer o, Engagement.Side s) {
		save.officers.remove(o.id);
		sort(a);
		Officer next = officer(a.commander);
		for (Squad q : a.squads) q.morale = Math.max(0, q.morale - 11);
		String who = o.name + ", who led the " + a.name + ", is dead. " + (next == null ? "Nobody has taken over." : next.name + " has taken over.");
		record("command", who);
		Engagement e = fight(a.engagement);
		if (e != null && s != null) say(e, s, who, true);
	}

	/** Somebody has won. The survivors remember it, and the losers go home if they can. */
	void ended(Engagement e, boolean first) {
		Engagement.Side win = e.side(first), lose = e.side(!first);
		WarMap.Site s = e.site >= 0 ? war.map.byId(e.site) : null;
		if (s == null || !e.town) say(e, win, s == null ? War.title(Faction.at(win.faction)) + " have the field." : first ? War.title(Faction.at(win.faction)) + " have taken " + s.name() + "." : s.name() + " has held.", true); // in front of players the battle says so itself
		record("battle", War.title(Faction.at(win.faction)) + " beat " + War.title(Faction.at(lose.faction)) + " at " + e.name + ". " + (e.a.dead + e.b.dead) + " dead, " + (e.a.hurt + e.b.hurt) + " wounded.");
		Ranks.battle(this, e, first);
		realm(win.faction).battlesWon++;
		realm(lose.faction).battlesLost++;
		talks.fought(win.faction, lose.faction, e.a.dead + e.b.dead);
		Guard.run("people who are remembered", () -> people.after(e, first));
		for (boolean w : new boolean[]{true, false}) for (int id : List.copyOf((w ? win : lose).armies)) {
			Army a = army(id);
			if (a == null) continue;
			Officer o = officer(a.commander);
			if (o != null) o.fought(w);
			for (Group g : a.groups) {
				g.defiant = false;
				if (officer(g.officer) != null) officer(g.officer).fought(w);
			}
			for (Squad q : a.squads) {
				q.shown = false;
				q.broken = 0;
				q.reserve = false;
				q.morale = Math.max(35, Math.min(90, q.morale + (w ? 14 : -8)));
				for (int i = 0; i < q.size(); i++) q.men.set(i, Trooper.learn(q.men.get(i), 3 + Math.min(14, e.steps / 20)));
			}
			a.tier = -1;
			sort(a);
			a.engagement = -1;
			a.player = null;
			if (e.field != null) a.shy = ticks + 270;
			if (a.garrison) continue;
			if (a.cargo != null) {
				if (w && a.size() > 2) { // shaken, and still on the road
					WarMap.Site to = war.map.byId(a.target);
					a.order = Army.Order.REST;
					if (to != null && send(a, to, Army.Order.MARCH) == null) continue;
				}
				Army by = null;
				if (!w) for (int k : win.armies) if (army(k) != null && army(k).fights()) by = army(k);
				Supply.taken(this, a, by);
				a.cargo = null;
				a.escort = null;
				release(a); // whoever is left of them walks home on their own, once nobody is looking
				continue;
			}
			if (w || a.size() == 0) release(a);
			else home(a);
			if (a.size() < 5) disband(a);
		}
		if (s != null) {
			Army g = null;
			for (int id : e.b.armies) if (army(id) != null && army(id).garrison) g = army(id);
			WarSave.Town t = war.town(s);
			City c = city(s.id());
			c.damage = Math.min(100, c.damage + 8 + e.steps * 0.04);
			c.people *= 0.97;
			if (!e.town) {
				if (g != null) t.strength = Math.max(8, Math.min(100, 100.0 * g.fit() / Math.max(1, standing(s))));
				if (first) { // a siege that has been won is won
					t.streakBy = win.faction;
					t.streak = Math.max(0, s.size().winsNeeded - 1);
				}
				if (war.owner(s).ordinal() == lose.faction || !first) war.resolve(s, Faction.at(e.a.faction), first, false);
			}
			if (g != null) disband(g);
			if (walled(s)) c.wall = Math.max(0, Math.min(100, e.wall));
			if (first) c.taken = war.day();
		}
	}

	void home(Army a) {
		WarMap.Site best = null;
		for (WarMap.Site s : war.map.sites) if (war.owner(s).ordinal() == a.faction && !war.town(s).overrun && !besieged(s.id()) && (best == null || s.distance(a.x, a.z) < best.distance(a.x, a.z))) best = s;
		release(a);
		if (best == null) return; // nowhere to go: they camp where they are
		a.home = best.id();
		if (send(a, best, Army.Order.RETREAT) != null) {
			a.x = best.x();
			a.z = best.z();
		}
	}

	// ---------------------------------------------------------------- near and far

	double nearest(double x, double z) {
		double d = 1e9;
		for (ServerPlayerEntity p : world.getPlayers()) if (!p.isSpectator() && p.isAlive()) d = Math.min(d, Math.hypot(p.getX() - x, p.getZ() - z));
		return d;
	}

	/** A battle in the open turns into people, or back again. Never twice within ten seconds. */
	private void field(Engagement e) {
		double d = nearest(e.x, e.z);
		int near = settings().liveDistance;
		if (e.field == null) {
			if (d < near && ticks - e.moved > 200) {
				e.moved = ticks;
				e.field = new Field(this, e);
			}
		} else if (d > near * 1.45 && ticks - e.moved > 200) {
			e.moved = ticks;
			e.field.leave();
			e.field = null;
		}
	}

	/** A town under siege becomes a battle like any other once somebody is there to see it. */
	private void siege(Engagement e) {
		WarMap.Site s = war.map.byId(e.site);
		if (e.town || war.battles.containsKey(e.site) || !DnConfig.get().war.battles || ticks - e.moved < 200) return;
		double d = nearest(e.x, e.z);
		if (d > s.size().radius + 60) return;
		e.moved = ticks;
		Battle b = war.siege(s, Faction.at(e.a.faction), e);
		e.town = b != null;
	}

	/** A battle in front of players has been decided by them and not by the numbers. */
	public void finish(Engagement e, boolean attackers) {
		e.town = true;
		e.end(this, attackers);
	}

	/** Everybody has walked away from it, so it goes on without them. */
	public void suspended(Engagement e, double how) {
		e.town = false;
		e.ground = Math.max(0, Math.min(0.95, how));
		e.moved = ticks;
	}

	/** Whoever of it is standing somewhere goes back into the records. */
	private static void unsee(Army a) {
		if (a.seen == null) return;
		a.seen.leave();
		a.seen = null;
	}

	/** An army on the road, or in camp. */
	private void watch(Army a) {
		boolean camp = a.order == Army.Order.REST && !a.garrison && war.map.near(a.x, a.z, 46) == null, on = !a.garrison && a.engagement < 0 && (a.order == Army.Order.MARCH || a.order == Army.Order.RETREAT || a.order == Army.Order.SERVE || camp);
		double d = on ? nearest(a.x, a.z) : 1e9;
		if (a.seen == null) {
			if (on && ticks > a.shy && d < settings().liveDistance * 0.85 && a.order != Army.Order.SERVE) a.seen = Detachment.onTheRoad(this, a);
		} else if (!on || d > settings().liveDistance * 1.4 && a.order != Army.Order.SERVE) {
			unsee(a);
		}
	}

	/** How many people there may be on the ground just now, and how many there are. */
	public int room() {
		return load.active(settings().maxActiveSoldiers);
	}

	public int active() {
		int n = 0;
		for (Engagement e : save.fights) if (e.field != null) n += e.field.alive();
		for (Army a : save.armies) if (a.seen != null) n += a.seen.alive();
		return n;
	}

	/** A vehicle has burnt out in a town: the army that brought it has one less. */
	public static void wrecked(com.doctornowhere.entity.VehicleEntity v) {
		Campaign c = get();
		if (c == null || v.site == SoldierEntity.CAMPAIGN) return; // those are counted where they fight
		Battle b = c.war.battles.get(v.site);
		if (b == null || b.campaign == null || !v.attacker) return;
		boolean tank = v.kind() == com.doctornowhere.entity.VehicleEntity.Kind.TANK;
		for (int id : b.campaign.a.armies) if (c.army(id) != null && (tank ? c.army(id).tanks : c.army(id).trucks) > 0) {
			Wheels.lost(c, c.army(id), tank);
			return;
		}
	}

	/** Called for every soldier who dies, whoever he belonged to. */
	public static void died(SoldierEntity s, Entity by) {
		Campaign c = get();
		if (c != null) Guard.run("a soldier of the campaign", () -> c.gone(s, by));
	}

	private void gone(SoldierEntity s, Entity by) {
		Campaign c = this;
		if (by instanceof ServerPlayerEntity p) Ranks.killed(c, p, s);
		if (by instanceof SoldierEntity k && k.army >= 0) { // and whoever did it has learned something
			Army a = c.army(k.army);
			Squad q = a == null ? null : a.with(k.trooper);
			if (q != null) {
				int i = q.men.find(k.trooper);
				q.men.set(i, Trooper.learn(q.men.get(i), 12));
				a.kills++;
				c.people.killed(k.trooper);
			}
		}
		if (s.army >= 0) {
			Army a = c.army(s.army);
			Squad q = a == null ? null : a.with(s.trooper);
			if (q == null) return;
			Engagement e = c.fight(a.engagement);
			int i = q.men.find(s.trooper);
			if (e != null) e.fall(c, e.a.armies.contains(a.id) ? e.a : e.b, q, i, false);
			else {
				c.people.fell(q.men.remove(i), a.cargo != null ? "the road" : "nowhere in particular");
				a.lost++;
			}
			s.army = -1;
			if (a.cargo != null && a.fit() == 0) Supply.spilled(c, a, com.doctornowhere.util.Mc.pos(s), false);
			return;
		}
		Battle b = c.war.battles.get(s.site);
		if (b == null || b.campaign == null) return;
		// one of the many in a town: somebody from the right side is not there any more
		Engagement e = b.campaign;
		Engagement.Side side = s.attacker ? e.a : s.role().fights && s.faction().ordinal() == e.b.faction ? e.b : null;
		if (side == null) return;
		double w = b.weight(side == e.a);
		int n = (int) w + (c.random.nextDouble() < w - (int) w ? 1 : 0), least = Math.max(3, (side.started + side.arrived) / 12), have = e.count(c, side == e.a);
		for (int id : side.armies) {
			Army a = c.army(id);
			if (a == null) continue;
			for (Squad q : List.copyOf(a.squads)) for (int i = q.size() - 1; i >= 0 && n > 0 && have > least; i--) if (Trooper.wound(q.men.get(i)) == 0) {
				e.fall(c, side, q, i, c.random.nextInt(3) == 0);
				n--;
				have--;
			}
		}
	}

	/** A town has changed hands, however it happened. */
	public static void taken(WarMap.Site s, Faction by, Faction from) {
		Campaign c = get();
		if (c == null) return;
		City k = c.city(s.id());
		k.people *= 0.93;
		k.recruits *= 0.3;
		k.damage = Math.min(100, k.damage + 6);
		k.taken = c.war.day();
		c.record("town", s.name() + " went from " + War.title(from) + " to " + War.title(by) + ".");
		int f = from.ordinal(), g = by.ordinal();
		Realm r = c.realm(f);
		r.feeling[g] = Math.max(-100, r.feeling[g] - 20);
		if (r.ally[g]) c.ally(from, by, false);
		for (Army a : c.save.armies) if (a.home == s.id() && a.faction != g) a.home = -1;
	}

	// ---------------------------------------------------------------- deciding things

	/** One side at a time looks at the map. */
	private void strategy() {
		Faction f = Faction.EVERY[nextFaction++ % Faction.EVERY.length];
		if (f.players() || war.save.sides[f.ordinal()].returns >= 0) {
			if (f.players()) keep(f);
			return;
		}
		keep(f);
		Guard.run("diplomacy", () -> talks.turn(f, random));
		List<WarMap.Site> mine = new ArrayList<>();
		for (WarMap.Site s : war.map.sites) if (war.owner(s) == f && !war.town(s).overrun) mine.add(s);
		if (mine.isEmpty()) return;
		Realm r = realm(f.ordinal());
		int armies = 0;
		for (Army a : save.armies) if (a.faction == f.ordinal() && a.fights()) armies++;
		// enough people waiting in one place are an army
		if (armies < settings().armiesPerFaction && ticks - r.lastRaised > 2400) {
			WarMap.Site best = null;
			for (WarMap.Site s : mine) if (!besieged(s.id()) && (best == null || city(s.id()).recruits > city(best.id()).recruits)) best = s;
			double have = best == null ? 0 : city(best.id()).recruits;
			if (have >= 30) {
				int n = (int) Math.min(settings().maxArmySize, have * 0.9);
				city(best.id()).recruits -= n;
				raise(f, best, n);
				r.lastRaised = ticks;
			}
		}
		Guard.run("a plan", () -> Plans.turn(this, f, mine, random));
		for (Army a : List.copyOf(save.armies)) if (a.faction == f.ordinal() && a.fights() && a.player == null && a.engagement < 0 && a.order == Army.Order.REST && !Plans.busy(this, a)) orders(a, f, mine);
		Guard.run("supply columns", () -> Supply.turn(this, f, mine, random));
		raid(f);
	}

	/** Somebody has noticed a flag that is not on anybody's map. */
	private void raid(Faction f) {
		if (!settings().playerFactions || !settings().baseRaids) return;
		for (CampaignSave.Own o : save.own) {
			if (!o.base || peace(f, Faction.at(o.slot)) || realm(f.ordinal()).feeling[o.slot] > (f.hostileToStrangers() ? 5 : -25) || war.day() - o.founded < 2 || random.nextDouble() > 0.1 * settings().aggression) continue;
			if (save.armies.stream().anyMatch(a -> a.raids == o.slot)) continue;
			Army best = null;
			for (Army a : save.armies) if (a.faction == f.ordinal() && a.fights() && a.player == null && a.engagement < 0 && a.order == Army.Order.REST && a.fit() >= 14 && a.supplies > 50 && Math.hypot(a.x - o.x, a.z - o.z) < 2600 && (best == null || Math.hypot(a.x - o.x, a.z - o.z) < Math.hypot(best.x - o.x, best.z - o.z))) best = a;
			if (best == null) continue;
			Army party = best.fit() > 60 ? split(best, 30 + random.nextInt(20)) : best; // it is only a flag
			if (raid(party, o)) return;
		}
	}

	/** Sends them there: along the roads for as long as there are any, and then across the fields. */
	public boolean raid(Army a, CampaignSave.Own o) {
		WarMap.Site near = war.map.nearest(o.x, o.z);
		a.raids = o.slot;
		if (near == null || send(a, near, Army.Order.MARCH) != null) {
			a.raids = -1;
			return false;
		}
		record("raid", "The " + a.name + " is on its way to the base of " + o.name + ".");
		for (ServerPlayerEntity p : world.getPlayers()) if (o.members.containsKey(p.getUuidAsString())) p.sendMessage(Text.literal("People on the road say that " + a.fit() + " of " + War.title(Faction.at(a.faction)) + " are asking the way to your base.").formatted(Formatting.RED), false);
		return true;
	}

	/** They can see the flag. */
	private void raided(Army a) {
		CampaignSave.Own o = PlayerFactions.by(this, Faction.at(a.raids));
		if (o == null || !o.base || peace(Faction.at(a.faction), Faction.at(o.slot))) {
			a.raids = -1;
			home(a);
			return;
		}
		Army there = null;
		for (Army d : save.armies) if (d.faction == o.slot && d.fights() && d.engagement < 0 && d.fit() > 0 && Math.hypot(d.x - o.x, d.z - o.z) < 90 && (there == null || d.fit() > there.fit())) there = d;
		if (there != null) {
			if (there.order == Army.Order.SERVE) ArmyCommand.dismiss(this, there);
			there.order = Army.Order.REST;
			a.raids = -1;
			meet(a, there);
			return;
		}
		boolean somebody = false;
		for (ServerPlayerEntity p : world.getPlayers()) somebody |= !p.isSpectator() && p.isAlive() && o.members.containsKey(p.getUuidAsString()) && Math.hypot(p.getX() - o.x, p.getZ() - o.z) < 100;
		if (a.order != Army.Order.REST) {
			int was = a.raids;
			release(a);
			a.raids = was;
			a.x = o.x + 14;
			a.z = o.z + 14;
		}
		if (somebody && ticks - a.idleSince < 3600) return; // they will have to get past them first
		o.folk /= 2;
		camp.tear(o, false);
		o.food *= 0.4;
		a.supplies = Math.min(100, a.supplies + 40);
		a.raids = -1;
		record("raid", War.title(Faction.at(a.faction)) + " plundered the base of " + o.name + ".");
		for (ServerPlayerEntity p : world.getPlayers()) if (o.members.containsKey(p.getUuidAsString())) p.sendMessage(Text.literal("Your base has been plundered. Half of the people there have gone, and most of the food.").formatted(Formatting.DARK_RED), false);
		home(a);
	}

	/** Research, wounds and pay: what goes on whoever is in charge. */
	private void keep(Faction f) {
		Realm r = realm(f.ordinal());
		Economy.study(r, f);
		for (Army a : save.armies) if (a.faction == f.ordinal() && a.engagement < 0 && a.cargo == null) {
			WarMap.Site s = war.map.near(a.x, a.z, 40);
			boolean safe = s != null && friends(f, war.owner(s)) && !war.town(s).overrun || f.players() && PlayerFactions.home(PlayerFactions.by(this, f), a.x, a.z);
			for (Squad q : a.squads) {
				q.morale = Math.min(84, q.morale + (safe ? 6 : 2));
				for (int i = 0; i < q.size(); i++) {
					int w = Trooper.wound(q.men.get(i));
					if (w > 0 && random.nextInt(safe ? 2 : 6) == 0) q.men.set(i, Trooper.wound(q.men.get(i), w - 1));
				}
			}
			if (safe) {
				a.supplies = Math.min(100, a.supplies + 25);
				if (s == null) continue;
				Wheels.replace(this, a, r, random);
				int taught = 24 + r.level(Realm.Tech.ARMS) * 8; // whoever is at home is drilled, up to a point
				for (Squad q : a.squads) for (int i = 0; i < q.size(); i++) if (Trooper.xp(q.men.get(i)) < taught && random.nextInt(3) == 0) q.men.set(i, Trooper.learn(q.men.get(i), 2));
				int best = Math.min(7, r.level(Realm.Tech.ARMOR) + 1);
				for (Squad q : a.squads) for (int i = 0; i < q.size() && r.treasury > 5; i++) if (Trooper.gear(q.men.get(i)) < best && random.nextInt(5) == 0) {
					q.men.set(i, Trooper.gear(q.men.get(i), Trooper.gear(q.men.get(i)) + 1));
					r.treasury -= 0.15;
				}
				City c = city(s.id());
				int room = Math.min(settings().maxArmySize, Math.max(a.most, 60)) - a.size(), n = (int) Math.min(room, Math.min(c.recruits, 40 * settings().recruitment));
				if (n > 3 && a.order == Army.Order.REST) {
					c.recruits -= n;
					fill(a, n);
				}
			} else {
				// near a station of their own they are fed out of the cars; far from one every loaf comes on somebody's back
				double railhead = com.doctornowhere.rail.Rails.on() ? com.doctornowhere.rail.Rails.railhead(war, f, a.x, a.z) : 700;
				float need = railhead < 520 ? 0.5F : railhead < 1100 ? 1 : 1.35F;
				if (settings().supplyLines) a.supplies = Math.max(0, a.supplies - 5 * need * (1 - 0.08F * r.level(Realm.Tech.SUPPLY)));
				if (a.supplies < 10) for (Squad q : a.squads) q.morale = Math.max(10, q.morale - 6);
			}
		}
	}

	private void orders(Army a, Faction f, List<WarMap.Site> mine) {
		if (a.raids >= 0) return;
		if (a.fit() < Math.max(12, a.most * 0.45) || ticks - a.idleSince < 600 || a.supplies < 24) {
			if (a.home < 0) a.home = mine.get(random.nextInt(mine.size())).id();
			WarMap.Site h = war.map.byId(a.home);
			if (h != null && h.distance(a.x, a.z) > h.size().radius + 30) send(a, h, Army.Order.MARCH);
			return;
		}
		Officer o = officer(a.commander);
		double bold = settings().aggression * (0.55 + (o == null ? 50 : o.aggression) / 110.0) * (f.hostileToStrangers() ? 1.25 : 1);
		if (random.nextDouble() > 0.42 * bold) return;
		WarMap.Site best = null;
		double most = 0;
		for (WarMap.Site s : mine) for (int id : roads.getOrDefault(s.id(), List.of())) {
			WarMap.Site t = war.map.byId(id);
			Faction them = war.owner(t);
			if (peace(f, them) || war.battles.containsKey(id)) continue;
			boolean already = false;
			for (Army k : save.armies) already |= k.faction == a.faction && k != a && k.target == id;
			double there = war.town(t).overrun ? 10 : standing(t) * Math.max(0.15, war.town(t).strength / 100), odds = a.fit() / Math.max(1, there);
			double v = (1 + t.size().ordinal() * 0.8) * Math.min(2.2, odds) * (War.rivals(f, them) ? 1.5 : 1) * (1 - realm(a.faction).feeling[them.ordinal()] / 160.0) / (1 + t.distance(a.x, a.z) / 1800) * (already ? 0.4 : 1) * (0.7 + random.nextDouble() * 0.6);
			if (odds > 0.85 && v > most) {
				most = v;
				best = t;
			}
		}
		if (best != null && send(a, best, Army.Order.MARCH) == null) record("march", "The " + a.name + " left for " + best.name() + ".");
	}

	/** Whoever is about to attack a town a player is standing in: the nearest army that could, or one got together for it. */
	public Engagement strike(WarMap.Site s, Faction by) {
		for (Engagement e : save.fights) if (e.site == s.id() && !e.over) return e;
		Faction f = by != null ? by : war.aggressor(s);
		Army best = null;
		for (Army a : save.armies) if (a.fights() && a.faction == f.ordinal() && a.engagement < 0 && a.player == null && a.order != Army.Order.RETREAT && a.fit() >= 20 && s.distance(a.x, a.z) < 900 && (best == null || s.distance(a.x, a.z) < s.distance(best.x, best.z))) best = a;
		if (best == null) {
			WarMap.Site from = s;
			for (WarMap.Site n : war.map.neighbors(s)) if (war.owner(n) == f) from = n;
			best = raise(f, from, Math.max(16, (int) (standing(s) * (0.8 + random.nextDouble() * 0.5))));
			best.x = s.x() + MathHelper.clamp(from.x() - s.x(), -s.size().radius - 60, s.size().radius + 60);
			best.z = s.z() + MathHelper.clamp(from.z() - s.z(), -s.size().radius - 60, s.size().radius + 60);
		}
		best.path = null;
		return attack(best, s);
	}

	// ---------------------------------------------------------------- for the map

	/** What this player could know about: near towns they have seen, and everything of their own side. */
	public void map(ServerPlayerEntity p, JsonObject o) {
		WarSave.Person w = war.person(p);
		JsonArray armies = new JsonArray(), fights = new JsonArray();
		boolean all = p.isCreative();
		for (Army a : save.armies) {
			if (a.garrison || a.engagement >= 0) continue;
			WarMap.Site s = war.map.nearest(a.x, a.z);
			boolean own = Faction.at(a.faction).id.equals(w.faction);
			if (!all && !own && (s == null || !w.seen.contains(s.id()) || s.distance(a.x, a.z) > s.size().radius + 420)) continue;
			JsonObject k = new JsonObject();
			k.addProperty("x", (int) a.x);
			k.addProperty("z", (int) a.z);
			k.addProperty("side", a.faction);
			if (a.cargo != null) k.addProperty("cargo", a.cargo);
			k.addProperty("n", all || own ? a.size() : Math.max(10, Math.round(a.size() / 25F) * 25));
			k.addProperty("name", a.name);
			Officer c = officer(a.commander);
			if (a.tanks + a.trucks > 0) k.addProperty("wheels", a.wheels());
			k.addProperty("led", c == null ? "" : c.name + ", " + c.known());
			WarMap.Site to = war.map.byId(a.target);
			k.addProperty("doing", a.order == Army.Order.MARCH && to != null ? "marching to " + to.name() : a.order == Army.Order.RETREAT ? "falling back" : a.order == Army.Order.SERVE ? "with their leader" : "in camp");
			armies.add(k);
		}
		for (Engagement e : save.fights) {
			if (e.over) continue;
			WarMap.Site s = war.map.nearest(e.x, e.z);
			if (!all && (s == null || !w.seen.contains(s.id()) && !Faction.at(e.a.faction).id.equals(w.faction) && !Faction.at(e.b.faction).id.equals(w.faction))) continue;
			JsonObject k = new JsonObject();
			k.addProperty("x", (int) e.x);
			k.addProperty("z", (int) e.z);
			k.addProperty("a", e.a.faction);
			k.addProperty("b", e.b.faction);
			k.addProperty("an", e.count(this, true));
			k.addProperty("bn", e.count(this, false));
			k.addProperty("af", e.a.formation.title);
			k.addProperty("bf", e.b.formation.title);
			k.addProperty("name", e.name);
			fights.add(k);
		}
		o.add("armies", armies);
		o.add("fights", fights);
		for (var t : o.getAsJsonArray("towns")) {
			JsonObject k = t.getAsJsonObject();
			City c = city(k.get("id").getAsInt());
			if (c == null || !k.get("seen").getAsBoolean()) continue;
			k.addProperty("people", (int) c.people);
			k.addProperty("kind", c.kind());
			k.addProperty("prosperity", (int) c.prosperity);
			if (c.damage > 8) k.addProperty("damage", (int) c.damage);
		}
	}

	int ground(double x, double z) {
		int bx = MathHelper.floor(x), bz = MathHelper.floor(z);
		return world.isChunkLoaded(bx >> 4, bz >> 4) ? world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, bx, bz) : Integer.MIN_VALUE;
	}

	/** Lets time pass for everybody who is not being looked at. */
	public String skip(int minutes) {
		long t = System.nanoTime();
		int battles = save.fights.size(), turns = 0;
		for (int i = 0; i < minutes * 60; i++) {
			ticks += 20;
			save.clock++;
			mourn();
			for (Army a : List.copyOf(save.armies)) if (a.engagement < 0 && a.seen == null && (a.order == Army.Order.MARCH || a.order == Army.Order.RETREAT)) march(a);
			contacts();
			for (Engagement e : List.copyOf(save.fights)) {
				if (e.over && e.field == null) save.fights.remove(e);
				if (e.over) continue;
				reinforce(e);
				if (i % 2 == 0 && e.field == null && !e.town) e.step(this, random);
			}
			for (int k = 0; k < 5; k++) cities();
			com.doctornowhere.rail.Rails.pass(war);
			com.doctornowhere.sea.Sea.pass(war);
			if (i % 10 == 0 && !war.truce()) strategy();
			turns++;
		}
		return minutes + " minutes went by in " + (System.nanoTime() - t) / 1_000_000 + " ms. " + battles + " battles before, " + save.fights.size() + " now. " + describe();
	}

	/** What /campaign status says. */
	public String describe() {
		int people = 0, men = 0, n = 0;
		for (City c : save.cities.values()) people += (int) c.people;
		for (Army a : save.armies) if (a.fights()) {
			men += a.size();
			n++;
		}
		return n + " armies with " + men + " soldiers, " + save.fights.size() + " battles, " + people + " people in " + save.cities.size() + " towns. On the ground here: " + active() + " of at most " + room() + ". Detail " + (5 - load.level()) + " of 5, " + String.format("%.1f", load.milliseconds()) + " ms a tick, of which the campaign " + load.microsPerTick() + " microseconds (at worst " + load.worstMicros() + ").";
	}

	static void log(String s) {
		DoctorNowhereMod.LOGGER.info(s);
	}
}
