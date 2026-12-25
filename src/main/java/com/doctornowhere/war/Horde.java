package com.doctornowhere.war;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.Creature;
import com.doctornowhere.entity.GiantEntity;
import com.doctornowhere.entity.Instinct;
import com.doctornowhere.entity.ModEntities;
import com.doctornowhere.entity.Pack;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.SoldierEntity.Role;
import com.doctornowhere.entity.VehicleEntity;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.network.Net;
import com.doctornowhere.survival.Life;
import com.doctornowhere.survival.Scenes;
import com.doctornowhere.util.Guard;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.WarMap.Site;
import com.doctornowhere.war.WarMap.Size;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.Heightmap;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The night they come for a town. First the signs, then the wall, and if the wall goes, one street after the other. Every
 * kind has something it does: some break stone, some climb, some come up through the floor, some only scream.
 */
public final class Horde {
	public enum Stage { SIGNS, WALL, STREETS, OVER }

	/** What one of them has come to do. */
	private enum Job { BREAK, CLIMB, DIG, SCREAM, RUN, TAKE }

	/** People behind a door that will hold for a while. */
	public static final class Shelter {
		public final Vec3d at, door;
		final String where;
		final List<SoldierEntity> people = new ArrayList<>();
		int besieged;
		boolean broken, empty;

		Shelter(Vec3d at, Vec3d door, String where) {
			this.at = at;
			this.door = door;
			this.where = where;
		}

		public int people() {
			return people.size();
		}
	}

	private static Horde current;
	private static long next;

	private final War war;
	private final ServerWorld w;
	public final Site site;
	public final double angle;
	private final int y;
	private final Siegeworks works;
	private final List<WatcherEntity> beasts = new ArrayList<>();
	private final Map<UUID, Job> jobs = new HashMap<>();
	public final List<GiantEntity> giants = new ArrayList<>();
	public final List<Shelter> shelters = new ArrayList<>();
	private final Map<SoldierEntity, ServerPlayerEntity> led = new LinkedHashMap<>();
	private final Map<UUID, Integer> saved = new HashMap<>();
	private final List<VehicleEntity> tanks = new ArrayList<>();
	private final Vec3d hall;
	private Stage stage = Stage.SIGNS;
	private int seconds, age, pool, sent, people, lost, safe, fallen, lonely;
	/** Signs go by this much faster when somebody is only trying it out. */
	private final int hurry;
	private boolean won, coming;

	private Horde(War war, Site site, double angle, int hurry) {
		this.war = war;
		this.w = war.world;
		this.site = site;
		this.angle = angle;
		this.hurry = hurry;
		y = war.map.height(w, site);
		works = site.size() == Size.VILLAGE ? null : Siegeworks.of(war, site, angle, 100);
		TownPlan.Lot h = TownPlan.of(site).first(TownPlan.Kind.HALL);
		hall = h == null ? new Vec3d(site.x() + 0.5, y, site.z() + 8.5) : new Vec3d(h.cx() + 0.5, y, h.cz() + 0.5);
		double much = DnConfig.get().monsters.siegeSize * (1 + 0.25 * Math.max(0, audience().size() - 1));
		pool = (int) ((switch (site.size()) {
			case VILLAGE -> 12;
			case CITY -> 26;
			case BIG -> 40;
		}) * much);
	}

	// ---------------------------------------------------------------- when

	public static Horde of(Site s) {
		return current != null && s != null && current.site.id() == s.id() && current.stage != Stage.OVER ? current : null;
	}

	public static Horde current() {
		return current;
	}

	public Stage stage() {
		return stage;
	}

	public static void clear() {
		current = null;
		next = 0;
	}

	/** @param hurry 1 for the real thing @return whether they are coming */
	public static boolean start(War war, Site s, int hurry) {
		if (com.doctornowhere.story.Ending.asleep()) return false;
		if (current != null || s == null || war.town(s).overrun || war.battles.containsKey(s.id()) || war.truce() || !DnConfig.get().monsters.sieges || !DnConfig.get().monsters.realistic) return false;
		// from the side a nest is on, if there is ground there
		WarSave.Nest n = Nests.near(war, s.x(), s.z(), 1200);
		double want = n == null ? war.world.getRandom().nextDouble() * Math.PI * 2 : Math.atan2(n.z - s.z(), n.x - s.x()), a = want;
		for (int i = 0; i < 24; i++) {
			a = want + (i % 2 == 0 ? 1 : -1) * ((i + 1) / 2) * Math.PI / 12;
			boolean dry = true;
			for (int d = s.size().radius + 10; d < s.size().radius + 46 && dry; d += 9) {
				int g = war.map.surface(war.world, (int) (s.x() + Math.cos(a) * d), (int) (s.z() + Math.sin(a) * d));
				dry = g >= 63 && Math.abs(g - war.map.height(war.world, s)) < 14;
			}
			if (dry) break;
		}
		current = new Horde(war, s, a, Math.max(1, hurry));
		next = war.world.getTime() + 20L * 60 * (50 + war.world.getRandom().nextInt(40));
		war.news("The animals around " + s.name() + " have gone.");
		return true;
	}

	/** At dusk, in a town with people in it. */
	static void tick(War war) {
		if (current != null) {
			Horde h = current;
			if (war.world.getServer().getTicks() % 20 == 6 && !Guard.run("a siege of monsters", h::second)) h.over(false, false);
			if (h.stage == Stage.OVER && h.seconds > 90) current = null;
			return;
		}
		if (war.world.getServer().getTicks() % 20 != 6 || !DnConfig.get().monsters.sieges || war.truce() || !DnConfig.get().war.monstersOutsideTowns) return;
		long now = war.world.getTime();
		if (next == 0) next = now + 20L * 60 * 35;
		long hour = war.world.getTimeOfDay() % 24000;
		if (now < next || hour < 12200 || hour > 16000) return;
		for (ServerPlayerEntity p : war.world.getPlayers()) {
			Site s = war.siteAt(p);
			if (s == null || p.isCreative() || p.isSpectator() || HorrorDirector.get().data(p).safe || HorrorDirector.get().data(p).secondsPlayed < 60 * 60 || war.battles.containsKey(s.id()) || war.unwelcome(war.owner(s), p, false, false)) continue;
			if (p.getRandom().nextInt(Math.max(30, (int) (420 / Math.max(0.05, DnConfig.get().monsters.siegeFrequency)))) == 0 && start(war, s, 1)) return;
		}
	}

	private List<ServerPlayerEntity> audience() {
		return w.getPlayers(p -> !p.isSpectator() && site.distance(p.getX(), p.getZ()) < site.size().radius + 90);
	}

	private void tell(String s, Formatting... f) {
		for (ServerPlayerEntity p : audience()) p.sendMessage(Text.literal(s).formatted(f), false);
	}

	private void sound(String id, Vec3d at, float volume, float pitch) {
		for (ServerPlayerEntity p : audience()) Net.sound(p, id, at, volume, pitch);
	}

	private void to(Stage s) {
		stage = s;
		seconds = 0;
	}

	private Vec3d out(double a, double r) {
		double x = site.x() + 0.5 + Math.cos(a) * r, z = site.z() + 0.5 + Math.sin(a) * r;
		return new Vec3d(x, r < site.size().radius ? y : w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z)), z);
	}

	private List<SoldierEntity> soldiers() {
		List<SoldierEntity> out = new ArrayList<>();
		for (LivingEntity e : War.combatants(w)) if (e instanceof SoldierEntity s && s.isAlive() && s.site == site.id() && s.role().fights && s.stance() != SoldierEntity.DOWN) out.add(s);
		return out;
	}

	public String describe() {
		return stage + " after " + seconds + " s, " + alive() + " monsters here and " + pool + " to come, " + giants.stream().filter(g -> !g.isDead() && !g.isRemoved()).count() + " giants of " + giants.size() + ", " + soldiers().size() + " soldiers, wall " + (works == null ? "none" : works.open() ? "down" : (int) works.stands() + "%") + ", flares: " + w.getEntitiesByClass(com.doctornowhere.entity.ShellEntity.class, new Box(site.x() - 160, -64, site.z() - 160, site.x() + 160, 320, site.z() + 160), x -> x.kind() == com.doctornowhere.entity.ShellEntity.Kind.FLARE).size() + ", people: " + hidden() + " in shelters, " + led.size() + " on the way, " + safe + " safe, " + lost + " lost";
	}

	private int alive() {
		return (int) beasts.stream().filter(b -> b.isAlive() && !b.isRemoved()).count();
	}

	private int hidden() {
		return shelters.stream().mapToInt(Shelter::people).sum();
	}

	// ---------------------------------------------------------------- what comes before

	private static String side(double a) {
		String[] n = {"east", "south-east", "south", "south-west", "west", "north-west", "north", "north-east"};
		return n[Math.floorMod((int) Math.round(a / (Math.PI / 4)), 8)];
	}

	private boolean steeple() {
		return DnConfig.get().monsters.giants && site.size() != Size.VILLAGE;
	}

	private void signs() {
		Random r = w.getRandom();
		int t = seconds * hurry;
		if (every(t, 2)) { // the birds go first
			for (int i = 0; i < 7; i++) {
				Vec3d at = out(r.nextDouble() * Math.PI * 2, r.nextInt(site.size().radius)).add(0, 9, 0);
				Roads.later(i * 5, () -> sound(r.nextBoolean() ? "minecraft:entity.bat.takeoff" : "minecraft:entity.parrot.fly", at, 2.4F, 0.7F + r.nextFloat() * 0.4F));
			}
			tell("Every bird in " + site.name() + " leaves at the same moment.", Formatting.GRAY, Formatting.ITALIC);
		}
		if (every(t, 16)) {
			Vec3d from = out(angle, site.size().radius + 30);
			int n = 0;
			for (AnimalEntity a : w.getEntitiesByClass(AnimalEntity.class, new Box(site.x() - 110, y - 30, site.z() - 110, site.x() + 110, y + 40, site.z() + 110), LivingEntity::isAlive)) {
				Vec3d away = Mc.pos(a).subtract(from).multiply(1, 0, 1).normalize().multiply(26);
				a.getNavigation().startMovingTo(a.getX() + away.x, a.getY(), a.getZ() + away.z, 1.9);
				if (n++ % 3 == 0) a.playAmbientSound();
			}
			for (int i = 0; i < 4; i++) {
				Vec3d at = out(r.nextDouble() * Math.PI * 2, r.nextInt(site.size().radius));
				Roads.later(i * 14, () -> sound("minecraft:entity.wolf.growl", at, 2.2F, 0.8F + r.nextFloat() * 0.3F));
			}
			tell("The dogs have started. The cattle are pushing against the fence, all on one side.", Formatting.GRAY, Formatting.ITALIC);
		}
		if (every(t, 34)) {
			Tracks.circled(w, new Vec3d(site.x(), y, site.z()), site.size().radius + 5);
			tell("Somebody has found tracks. They go all the way around the wall, twice.", Formatting.GRAY, Formatting.ITALIC);
			for (SoldierEntity s : soldiers()) if (r.nextInt(5) == 0) s.say("scared", 1.4F);
		}
		if (every(t, 50)) {
			for (ServerPlayerEntity p : audience()) Net.effect(p, "dark", 26);
			sound("rumble", out(angle, site.size().radius + 60), 6F, 0.6F);
			tell("The lamps go out, and come back one after the other.", Formatting.GRAY, Formatting.ITALIC);
		}
		if (steeple()) for (int i = 0; i < 4; i++) if (every(t, 60 + i * 11)) { // it is still a long way off
			sound("bells", out(angle, site.size().radius + 90 - i * 14), 2.5F + i, 0.62F);
			if (i == 1) tell("A bell, out in the dark to the " + side(angle) + ". " + site.name() + " does not have one that deep.", Formatting.DARK_RED, Formatting.ITALIC);
		}
		if (every(t, 78)) alarm();
		if (t >= 104) come();
	}

	/** Whether the clock has just gone past this. */
	private boolean every(int t, int at) {
		return t >= at && t - hurry < at;
	}

	private void alarm() {
		sound("bells", new Vec3d(site.x(), y + 14, site.z()), 8F, 1.15F);
		if (works != null) works.shut();
		hide();
		tell(site.name() + (works != null ? " closes its gates. " : " puts out its lights. ") + hidden() + " people are behind " + (shelters.size() == 1 ? "one door" : shelters.size() + " doors") + ". They will come from the " + side(angle) + ".", Formatting.RED);
		tell((works != null ? "If the wall goes, bring whoever you can to " : "There is no wall. Bring whoever you can to ") + where() + ". Every one of them counts.", Formatting.GOLD);
		int i = 0;
		for (SoldierEntity s : soldiers()) { // to that side
			if (i++ % 4 == 3) continue;
			Vec3d at = out(angle + (i % 7 - 3) * 0.09, site.size().radius - 7 - i % 3 * 3);
			s.post = at;
			s.getNavigation().startMovingTo(at.x, at.y, at.z, 1.3);
		}
	}

	private String where() {
		return site.size() == Size.VILLAGE ? "the middle of the village" : "the hall in the middle of town";
	}

	/** Whoever cannot fight, in houses on every side of town. */
	private void hide() {
		Random r = w.getRandom();
		int many = site.size() == Size.VILLAGE ? 2 : site.size() == Size.CITY ? 3 : 4, each = DnConfig.get().performance.lowEnd ? 2 : 4;
		List<TownPlan.Lot> homes = new ArrayList<>(TownPlan.of(site).all(TownPlan.Kind.HOUSE, TownPlan.Kind.TALL, TownPlan.Kind.INN, TownPlan.Kind.WORKSHOP, TownPlan.Kind.CLINIC));
		homes.removeIf(l -> !w.isChunkLoaded(l.cx() >> 4, l.cz() >> 4));
		for (int i = 0; i < many && !homes.isEmpty(); i++) {
			double want = angle + (i + 0.5) * Math.PI * 2 / many;
			homes.sort(java.util.Comparator.comparingDouble(l -> Math.abs(Math.IEEEremainder(Math.atan2(l.cz() - site.z(), l.cx() - site.x()) - want, Math.PI * 2)) * 20 - Math.min(40, site.distance(l.cx(), l.cz())) * 0.3));
			TownPlan.Lot l = homes.remove(0);
			var in = Mc.standNear(w, new Vec3d(l.cx() + 0.5, y, l.cz() - 0.5), 2F);
			if (in.isEmpty()) continue;
			Shelter s = new Shelter(in.get(), new Vec3d(l.doorX() + 0.5, y, l.doorZ() + 0.5), "the " + (l.kind() == TownPlan.Kind.INN ? "inn" : l.kind() == TownPlan.Kind.CLINIC ? "clinic" : l.kind() == TownPlan.Kind.WORKSHOP ? "workshop" : "house") + " in the " + side(Math.atan2(l.cz() - site.z(), l.cx() - site.x())));
			for (int k = 0; k < each; k++) {
				var at = Mc.standNear(w, in.get().add(r.nextInt(3) - 1, 0, r.nextInt(3) - 1), 2F);
				SoldierEntity e = at.isEmpty() ? null : SoldierEntity.spawn(w, at.get(), war.owner(site), Role.CIVILIAN, site.id());
				if (e == null) continue;
				e.station(at.get(), 1);
				e.feel(SoldierEntity.SCARED, 20 * 900);
				s.people.add(e);
			}
			if (!s.people.isEmpty()) shelters.add(s);
		}
		people = hidden();
	}

	// ---------------------------------------------------------------- they are here

	private void come() {
		if (shelters.isEmpty()) alarm();
		giants();
		to(Stage.WALL);
		if (works == null) to(Stage.STREETS); // there is nothing to stop them
		flare(0);
		for (int i = 0; i < 3; i++) send();
		if (works != null && DnConfig.get().monsters.clips) {
			double r = site.size().radius;
			GiantEntity g = giants.isEmpty() ? null : giants.get(0);
			double up = 0;
			if (g != null) up = seat(g);
			Vec3d a = out(angle - 0.16, r - 11).add(0, 12 + up, 0), b = out(angle - 0.06, r - 3).add(0, 11 + up, 0), c = out(angle + 0.03, r + 5).multiply(1, 0, 1).add(0, y + 10 + up, 0);
			// it walks while the camera looks
			Vec3d one = g == null ? out(angle, r + 34).add(0, 2, 0) : Mc.pos(g).add(0, 8.5, 0), way = g == null ? Vec3d.ZERO : g.orders.subtract(Mc.pos(g)).multiply(1, 0, 1).normalize();
			Vec3d two = one.add(way.multiply(7)), three = one.add(way.multiply(12)).add(0, g == null ? 0 : 2, 0);
			if (g != null) Roads.later(64, () -> {
				if (!g.isDead()) g.act(GiantEntity.CALL);
			});
			Roads.later(84, () -> flare(1));
			for (ServerPlayerEntity p : audience()) new Scenes.Film().at(0, a.x, a.y, a.z, one.x, one.y - 3, one.z).at(62, b.x, b.y, b.z, two.x, two.y, two.z).at(150, c.x, c.y, c.z, three.x, three.y, three.z)
					.say(66, 142, "They are coming", "From the " + side(angle)).sound(2, "forsaken_horn").sound(30, "rumble").sound(66, "choir").play(p);
		} else for (ServerPlayerEntity p : audience()) Scenes.text(p, "They are coming", "From the " + side(angle), 90, 0x8A1010);
		if (works != null) works.man();
		if (site.size() != Size.VILLAGE && DnConfig.get().campaign.vehiclesPerSide > 0) { // what the garrison keeps for a day like this
			for (int i = 0; i < (site.size() == Size.BIG ? 2 : 1); i++) {
				var at = Mc.standNear(w, out(angle + (i == 0 ? 0.35 : -0.35), site.size().radius - 20), 3F);
				if (at.isEmpty()) continue;
				VehicleEntity v = VehicleEntity.spawn(w, at.get(), VehicleEntity.Kind.TANK, war.owner(site), (float) Math.toDegrees(angle) - 90);
				if (v == null) continue;
				v.site = site.id();
				v.orders = at.get();
				tanks.add(v);
			}
		}
	}

	/** Somebody on the wall fires a light up over the fields, or over the streets once they are in. */
	private void flare(int i) {
		boolean in = stage == Stage.STREETS;
		double a = in ? w.getRandom().nextDouble() * Math.PI * 2 : angle + (i % 3 - 1) * 0.16;
		Vec3d from = in ? hall.add(0, 9, 0) : out(angle - 0.2, site.size().radius - 6).add(0, 9, 0), to = in ? out(a, site.size().radius * 0.55).add(0, 24, 0) : out(a, site.size().radius + (i % 2 == 0 ? 30 : 17)).multiply(1, 0, 1).add(0, y + 27, 0);
		com.doctornowhere.entity.ShellEntity.lob(w, null, from, to, com.doctornowhere.entity.ShellEntity.Kind.FLARE, 17);
		sound("minecraft:entity.firework_rocket.launch", from, 3F, 0.7F);
	}

	private void giants() {
		if (!DnConfig.get().monsters.giants) return;
		int n = site.size() == Size.VILLAGE ? 0 : site.size() == Size.CITY ? 1 : 2;
		if (audience().size() > 3 && site.size() != Size.VILLAGE) n++;
		for (int i = 0; i < n; i++) giant(i % 2 == 0 ? GiantEntity.Kind.THE_STEEPLE : GiantEntity.Kind.THE_DITCHER, angle + (i == 0 ? 0 : i == 1 ? 0.22 : -0.22));
	}

	/** Puts it where it can be seen from the wall, not behind a hill. @return how much higher the camera has to be */
	private double seat(GiantEntity g) {
		double r = site.size().radius;
		for (double up = 0; up < 13; up += 6) for (double d = 30; d < 56; d += 5) {
			Vec3d at = out(angle, r + d), eye = out(angle - 0.06, r - 3).add(0, 11 + up, 0);
			if (!w.isChunkLoaded(BlockPos.ofFloored(at))) continue;
			boolean clear = true;
			for (double h : new double[]{5, 12}) {
				Vec3d to = new Vec3d(at.x, Math.max(at.y, y - 6) + h, at.z);
				clear &= w.raycast(new net.minecraft.world.RaycastContext(eye, to, net.minecraft.world.RaycastContext.ShapeType.COLLIDER, net.minecraft.world.RaycastContext.FluidHandling.NONE, net.minecraft.block.ShapeContext.absent())).getPos().squaredDistanceTo(to) < 9;
			}
			if (!clear) continue;
			g.refreshPositionAndAngles(at.x, at.y, at.z, g.getYaw(), 0);
			return up;
		}
		return 6;
	}

	public GiantEntity giant(GiantEntity.Kind k, double a) {
		double r = site.size().radius + (giants.isEmpty() ? 54 : 66);
		while (r > site.size().radius + 24 && !w.isChunkLoaded((int) (site.x() + Math.cos(a) * r) >> 4, (int) (site.z() + Math.sin(a) * r) >> 4)) r -= 8;
		GiantEntity g = ModEntities.giant(k).create(w, SpawnReason.EVENT);
		if (g == null) return null;
		Vec3d at = out(a, r);
		float yaw = (float) Math.toDegrees(a) + 90;
		g.refreshPositionAndAngles(at.x, at.y, at.z, yaw, 0);
		g.setBodyYaw(yaw);
		g.setHeadYaw(yaw);
		g.tough = (float) (k.health / 1024 * (0.75 + 0.25 * Math.max(1, audience().size())) * (site.size() == Size.BIG ? 1 : 0.8) * (0.6 + 0.4 * DnConfig.get().monsters.siegeSize));
		g.horde = this;
		g.orders = out(angle, site.size().radius + (k == GiantEntity.Kind.THE_STEEPLE ? 4.2 : 7.5));
		if (!w.spawnEntity(g)) return null;
		giants.add(g);
		return g;
	}

	/** The stone a giant is standing in front of, or null. */
	public Vec3d wall(GiantEntity g) {
		if (works == null || works.open() || stage != Stage.WALL) return null;
		Vec3d at = out(angle, site.size().radius - 1).multiply(1, 0, 1).add(0, y + 4, 0);
		return Math.hypot(at.x - g.getX(), at.z - g.getZ()) < (g.kind == GiantEntity.Kind.THE_STEEPLE ? 8.5 : 12) ? at : null;
	}

	/** Whether a giant can get at this place without going through stone that still stands. */
	public boolean outside(Vec3d at) {
		return works == null || works.open() || stage != Stage.WALL || site.distance(at.x, at.z) > site.size().radius + 1;
	}

	/** A blow against the wall. */
	public void struck(GiantEntity g, Vec3d at, double blow) {
		if (works != null && works.struck(blow)) breached();
	}

	public void fell(GiantEntity g, ServerPlayerEntity by) {
		fallen++;
		war.news(g.kind.title + " fell at " + site.name() + ".");
		for (ServerPlayerEntity p : audience()) {
			Life.reward(p, p == by ? 34 : 24);
			war.standing(p, war.owner(site), 10);
			boolean calm = DnConfig.get().monsters.clips && !near(p, 13) && p.squaredDistanceTo(g) > 12 * 12;
			if (!calm) {
				Scenes.text(p, g.kind.title + " is down", by == null ? "" : by.getGameProfile().name(), 90, 0x8A1010);
				continue;
			}
			double a = Math.toRadians(g.getBodyYaw()) + 0.7;
			Vec3d eye = Mc.pos(g).add(-Math.sin(a) * 17, 3.5, Math.cos(a) * 17), mid = Mc.pos(g).add(0, 6, 0);
			new Scenes.Film().at(0, eye.x, eye.y, eye.z, mid.x, mid.y + 4, mid.z).at(44, eye.x, eye.y - 1, eye.z, mid.x, mid.y - 3, mid.z).at(100, eye.x, eye.y + 1.5, eye.z, mid.x, mid.y - 5, mid.z)
					.say(46, 96, g.kind.title + " is down", by == null ? "" : by.getGameProfile().name()).play(p);
		}
		for (SoldierEntity s : soldiers()) {
			s.feel(SoldierEntity.HAPPY, 200);
			if (w.getRandom().nextInt(4) == 0) s.say("win", 1.8F);
		}
	}

	/** Somewhere to look at the wall from, inside it, with nothing in between. */
	private Vec3d sight(Vec3d at, double back, double up) {
		Vec3d first = null;
		for (int i = 0; i < 40; i++) {
			double a = angle + (i % 2 == 0 ? 1 : -1) * (0.05 + i / 2 % 7 * 0.05), h = up + i / 14 * 4;
			Vec3d v = out(a, site.size().radius - back - i % 3 * 3).add(0, h, 0);
			if (first == null) first = v.add(0, 8, 0);
			if (w.getBlockState(BlockPos.ofFloored(v)).isAir() && w.raycast(new net.minecraft.world.RaycastContext(v, at, net.minecraft.world.RaycastContext.ShapeType.COLLIDER, net.minecraft.world.RaycastContext.FluidHandling.NONE, net.minecraft.block.ShapeContext.absent())).getPos().squaredDistanceTo(at) < 16) return v;
		}
		return first;
	}

	private boolean near(ServerPlayerEntity p, double reach) {
		for (WatcherEntity b : beasts) if (b.isAlive() && b.squaredDistanceTo(p) < reach * reach) return true;
		return false;
	}

	private void breached() {
		if (stage != Stage.WALL) return;
		to(Stage.STREETS);
		tell("The wall is down in the " + side(angle) + ". They are in the streets.", Formatting.DARK_RED);
		Vec3d hole = out(angle, site.size().radius - 1.5).add(0, 3, 0), eye = sight(hole, 23, 6), low = eye.lerp(hole, 0.32);
		for (ServerPlayerEntity p : audience()) {
			if (DnConfig.get().monsters.clips && !near(p, 14) && p.squaredDistanceTo(hole) > 10 * 10 && !p.hasVehicle()) new Scenes.Film().at(0, eye.x, eye.y, eye.z, hole.x, hole.y, hole.z).at(84, low.x, low.y, low.z, hole.x, hole.y + 1, hole.z)
					.say(12, 78, "The wall is down", "Get them to the hall").sound(1, "blast").sound(26, "maw").play(p);
			else Scenes.text(p, "The wall is down", "Get them to the hall", 80, 0x8A1010);
		}
		for (GiantEntity g : giants) if (!g.isDead()) g.orders = new Vec3d(hall.x, y, hall.z);
		for (WatcherEntity b : beasts) if (b.isAlive() && b.instinct() != null) b.instinct().errand(goal(b, jobs.get(b.getUuid())));
		int i = 0;
		for (SoldierEntity s : soldiers()) s.post = i++ % 2 == 0 ? hall.add(w.getRandom().nextInt(13) - 6, 0, w.getRandom().nextInt(13) - 6) : street(angle, 0.45);
	}

	/** Somewhere on the way from the hole to the middle. */
	private Vec3d street(double a, double part) {
		return out(a + (w.getRandom().nextDouble() - 0.5) * 0.7, site.size().radius * part);
	}

	private Shelter worst(Vec3d from) {
		Shelter best = null;
		for (Shelter s : shelters) if (!s.people.isEmpty() && (best == null || s.at.squaredDistanceTo(from) < best.at.squaredDistanceTo(from))) best = s;
		return best;
	}

	private Vec3d goal(WatcherEntity b, Job j) {
		if (stage == Stage.WALL && works != null && j != Job.CLIMB && j != Job.DIG) return j == Job.SCREAM ? out(angle + (b.getId() % 5 - 2) * 0.12, site.size().radius + 27) : j == Job.BREAK ? out(angle + (b.getId() % 3 - 1) * 0.03, site.size().radius + 2.5) : out(angle + (b.getId() % 9 - 4) * 0.10, site.size().radius + 16 + b.getId() % 8);
		Shelter s = worst(Mc.pos(b));
		return s == null || j == Job.RUN && b.getId() % 2 == 0 ? hall : s.door;
	}

	/** Some more of them, each with something to do. */
	private void send() {
		Random r = w.getRandom();
		List<ServerPlayerEntity> all = audience();
		if (all.isEmpty() || pool <= 0) return;
		boolean open = stage == Stage.STREETS;
		int k = sent++ % 7;
		Job j = open ? new Job[]{Job.RUN, Job.TAKE, Job.CLIMB, Job.RUN, Job.DIG, Job.SCREAM, Job.TAKE}[k] : new Job[]{Job.CLIMB, Job.BREAK, Job.CLIMB, Job.SCREAM, Job.DIG, Job.RUN, Job.CLIMB}[k];
		if (site.size() == Size.VILLAGE && j == Job.BREAK) j = Job.RUN;
		Creature c = switch (j) {
			case BREAK -> r.nextInt(3) == 0 ? Creature.THE_WIDOW_MACHINE : Creature.THE_CHOIR;
			case CLIMB -> r.nextInt(3) == 0 ? Creature.THE_STITCHER : r.nextBoolean() ? Creature.HOLLOW_SWARM : Creature.THE_TENANT;
			case DIG -> r.nextInt(3) == 0 ? Creature.HOLLOW_SWARM : Creature.THE_MAW;
			case SCREAM -> Creature.THE_CHOIR;
			case RUN -> r.nextInt(3) == 0 ? Creature.THE_MAW : Creature.THE_KENNEL;
			case TAKE -> r.nextInt(3) == 0 ? Creature.PALE_WITNESS : r.nextBoolean() ? Creature.THE_QUIET : Creature.THE_MOURNER;
		};
		if (!DnConfig.get().creature(c).enabled) c = Creature.THE_MAW;
		int n = Math.min(pool, j == Job.RUN ? 3 : j == Job.CLIMB || j == Job.DIG ? 2 : 1);
		Pack pack = j == Job.RUN ? new Pack() : null;
		for (int i = 0; i < n; i++) {
			Vec3d want;
			if (j == Job.DIG) { // under a street, close to somebody
				Shelter s = shelters.isEmpty() ? null : shelters.get(r.nextInt(shelters.size()));
				want = s != null ? s.door.add(r.nextInt(17) - 8, 0, r.nextInt(17) - 8) : street(angle + Math.PI, 0.5);
			} else {
				double a = angle + (r.nextDouble() - 0.5) * (j == Job.CLIMB ? 1.5 : 0.7), d = site.size().radius + (open && works != null ? 14 : 26 + r.nextInt(14));
				if (!w.isChunkLoaded((int) (site.x() + Math.cos(a) * d) >> 4, (int) (site.z() + Math.sin(a) * d) >> 4)) d = site.size().radius + 12;
				want = out(a, d);
			}
			var at = Mc.standNear(w, want, c.height);
			if (at.isEmpty()) continue;
			ServerPlayerEntity p = all.get(r.nextInt(all.size()));
			WatcherEntity m = HorrorDirector.get().spawn(p, c, at.get(), WatcherEntity.Mode.HUNT, 20 * 420, true);
			if (m == null || m.instinct() == null) continue;
			pool--;
			m.setHealth(m.getMaxHealth() * 0.6F); // so many of them, and none of them old
			if (j == Job.DIG) m.rises();
			m.instinct().errand(goal(m, j));
			if (pack != null) pack.add(m);
			beasts.add(m);
			jobs.put(m.getUuid(), j);
		}
	}

	/** What the ones with a job do about it. */
	private void work() {
		Random r = w.getRandom();
		beasts.removeIf(b -> {
			boolean gone = b.isRemoved() || !b.isAlive() || b.instinct() == null;
			if (gone) jobs.remove(b.getUuid());
			return gone;
		});
		for (WatcherEntity b : beasts) {
			Job j = jobs.get(b.getUuid());
			if (j == null) continue;
			if (age % 6 == b.getId() % 6) b.instinct().errand(goal(b, j));
			if (j == Job.BREAK && works != null && !works.open() && b.instinct().state() != Instinct.State.CHARGE && site.distance(b.getX(), b.getZ()) > site.size().radius - 1 && site.distance(b.getX(), b.getZ()) < site.size().radius + 7 && age % 3 == 0) {
				b.act(WatcherEntity.POUND);
				if (works.struck(b.creature == Creature.THE_WIDOW_MACHINE ? 38 : 20)) {
					breached();
					return;
				}
			}
			if (j == Job.SCREAM && age % 17 == b.getId() % 17) {
				b.act(WatcherEntity.CALL);
				b.noise("choir", 3.2F, 0.85F + r.nextFloat() * 0.2F, 120);
				int hit = 0;
				for (SoldierEntity s : soldiers()) if (s.squaredDistanceTo(b) < 40 * 40) {
					s.feel(SoldierEntity.SCARED, 90);
					if (hit++ < 2 && r.nextInt(3) == 0) s.stun(50); // hands over their ears
				}
				for (ServerPlayerEntity p : audience()) if (p.squaredDistanceTo(b) < 26 * 26) Net.effect(p, "static", 30);
			}
		}
	}

	// ---------------------------------------------------------------- the people

	private void doors() {
		for (Shelter s : shelters) {
			s.people.removeIf(e -> {
				if (e.isAlive() && !e.isRemoved()) return false;
				lost++;
				return true;
			});
			if (s.people.isEmpty()) {
				s.empty = true;
				continue;
			}
			// somebody has come for them
			for (ServerPlayerEntity p : audience()) if (stage != Stage.SIGNS && p.isAlive() && p.squaredDistanceTo(s.at) < 5.5 * 5.5 && following(p) < 8) {
				int n = 0;
				for (SoldierEntity e : List.copyOf(s.people)) if (following(p) < 8) {
					s.people.remove(e);
					led.put(e, p);
					n++;
				}
				if (n > 0) p.sendMessage(Text.literal(n + (n == 1 ? " person gets up and follows you" : " people get up and follow you") + ". To " + where() + ".").formatted(Formatting.GREEN), false);
			}
			if (stage != Stage.STREETS && beasts.stream().noneMatch(b -> jobs.get(b.getUuid()) == Job.DIG) || s.people.isEmpty()) continue;
			boolean at = false, held = false;
			for (WatcherEntity b : beasts) if (b.isAlive() && b.squaredDistanceTo(s.door) < 8 * 8) at = true;
			for (GiantEntity g : giants) if (!g.isDead() && g.squaredDistanceTo(s.at) < 9 * 9) at = true;
			for (ServerPlayerEntity p : audience()) if (p.isAlive() && p.squaredDistanceTo(s.door) < 12 * 12) held = true;
			for (SoldierEntity e : soldiers()) if (e.squaredDistanceTo(s.door) < 9 * 9) held = true;
			if (!at) {
				s.besieged = Math.max(0, s.besieged - 1);
				continue;
			}
			// while the wall stands only a few of them are inside, and a door lasts much longer
			if (!held && (stage == Stage.STREETS || age % 3 == 0)) s.besieged++;
			else if (s.besieged == 3) continue;
			if (s.besieged == 3) tell("They are at the door of " + s.where + ". " + s.people.size() + " people are in there.", Formatting.RED);
			if (s.besieged > 2 && s.besieged < 20 && age % 2 == 0) sound("knock", s.door, 2.2F, 0.8F);
			if (s.besieged >= 20 && !held && age % (stage == Stage.STREETS ? 6 : 12) == 0) { // you only hear it
				if (!s.broken) {
					s.broken = true;
					sound("minecraft:entity.zombie.break_wooden_door", s.door, 3F, 0.7F);
				}
				SoldierEntity e = s.people.remove(s.people.size() - 1);
				sound(w.getRandom().nextBoolean() ? "cry" : "minecraft:entity.villager.hurt", s.at, 1.8F, 0.9F);
				e.discard();
				lost++;
				if (s.people.isEmpty()) tell("Nobody answers any more in " + s.where + ".", Formatting.DARK_RED);
			}
		}
		for (var it = led.entrySet().iterator(); it.hasNext(); ) {
			var x = it.next();
			SoldierEntity e = x.getKey();
			ServerPlayerEntity p = x.getValue();
			if (!e.isAlive() || e.isRemoved()) {
				it.remove();
				lost++;
				if (!p.isRemoved()) p.sendMessage(Text.literal("You have lost one of them.").formatted(Formatting.RED), true);
				continue;
			}
			if (Math.hypot(e.getX() - hall.x, e.getZ() - hall.z) < 9) {
				it.remove();
				safe++;
				saved.merge(p.getUuid(), 1, Integer::sum);
				e.station(hall.add(e.getId() % 7 - 3, 0, e.getId() % 5 - 2), 1.1);
				p.sendMessage(Text.literal("Safe. That makes " + saved.get(p.getUuid()) + ".").formatted(Formatting.GREEN), true);
				Net.sound(p, "minecraft:entity.experience_orb.pickup", p.getEyePos(), 0.4F, 0.8F);
				continue;
			}
			if (p.isRemoved() || !p.isAlive() || p.getEntityWorld() != w) {
				it.remove(); // back behind the nearest door
				Shelter s = worst(Mc.pos(e));
				if (s != null) {
					s.people.add(e);
					e.station(s.at, 1.3);
				}
				continue;
			}
			double back = 1.6 + e.getId() % 4 * 0.7, side = e.getId() % 3 - 1, a = Math.toRadians(p.getYaw());
			e.station(Mc.pos(p).add(Math.sin(a) * back - Math.cos(a) * side, 0, -Math.cos(a) * back - Math.sin(a) * side), 1.45);
		}
	}

	private int following(ServerPlayerEntity p) {
		int n = 0;
		for (ServerPlayerEntity o : led.values()) if (o == p) n++;
		return n;
	}

	// ---------------------------------------------------------------- once a second

	private void second() {
		seconds++;
		age++;
		if (stage == Stage.OVER) return;
		if (audience().isEmpty()) { // it goes on without anybody watching
			if (++lonely > 60) over(w.getRandom().nextInt(100) < 35 + war.town(site).strength * 0.4, false);
			return;
		}
		lonely = 0;
		if (stage == Stage.SIGNS) {
			signs();
			return;
		}
		work();
		if (stage == Stage.OVER) return;
		doors();
		int most = DnConfig.get().performance.lowEnd ? 7 : 13;
		if (pool > 0 && beasts.size() < most && (age % 9 == 0 || beasts.size() < 3 && age % 4 == 0)) send();
		if (works != null && age % 2 == 0) works.stand();
		if (age % 14 == 0 && w.getTimeOfDay() % 24000 > 12600) flare(age / 14);
		if (stage == Stage.WALL) {
			if (works.open()) breached();
			// a wall that nobody gets through: they start to leave
			if (seconds > 60 * 7 && giants.stream().allMatch(g -> g.isDead() || g.isRemoved())) pool = 0;
		}
		for (GiantEntity g : giants) if (!g.isDead() && !g.isRemoved() && stage == Stage.STREETS && age % 20 == 0) {
			Shelter s = worst(Mc.pos(g));
			g.orders = s != null && g.kind == GiantEntity.Kind.THE_DITCHER ? s.at : hall;
		}
		if (age % 30 == 0) for (ServerPlayerEntity p : audience()) p.sendMessage(Text.literal(status()).formatted(Formatting.GRAY), true);
		boolean giantsDown = giants.stream().allMatch(g -> g.isDead() || g.isRemoved());
		long hour = w.getTimeOfDay() % 24000;
		if (pool <= 0 && alive() <= 1 && giantsDown) over(true, true);
		else if (seconds > 60 * 3 && hour > 23200) over(true, true); // the sun does the rest
		else if (stage == Stage.STREETS && seconds > 40 && soldiers().isEmpty() && (hidden() + led.size() == 0 || giants.stream().anyMatch(g -> !g.isDead() && Math.hypot(g.getX() - hall.x, g.getZ() - hall.z) < 9)) && audience().stream().noneMatch(p -> p.isAlive() && Math.hypot(p.getX() - hall.x, p.getZ() - hall.z) < 24)) over(false, true);
	}

	private String status() {
		int left = pool + alive();
		String s = left > 20 ? "Many of them are left" : left > 8 ? "There are fewer of them" : "Only a few are left";
		long g = giants.stream().filter(x -> !x.isDead() && !x.isRemoved()).count();
		return s + (g > 0 ? ", and " + (g == 1 ? "a giant" : g + " giants") : "") + ". " + (hidden() > 0 ? hidden() + " people still behind doors, " : "") + safe + " safe.";
	}

	/** @param seen whether there was anybody to see it */
	private void over(boolean held, boolean seen) {
		if (stage == Stage.OVER) return;
		won = held;
		int alive = safe + hidden() + led.size();
		to(Stage.OVER);
		if (works != null) works.down();
		for (WatcherEntity b : beasts) if (b.isAlive() && b.instinct() != null) b.instinct().goHome();
		for (GiantEntity g : giants) if (!g.isDead() && !g.isRemoved()) {
			if (held) { // turned round, and gone before anybody understands why
				g.orders = out(angle, site.size().radius + 160);
				g.horde = null;
				Roads.later(20 * 60, g::discard);
			} else Roads.later(20 * 100, g::discard);
		}
		for (VehicleEntity v : tanks) Roads.later(20 * 60, v::discard);
		for (Shelter s : shelters) for (SoldierEntity e : s.people) e.station(null, 1);
		for (SoldierEntity e : led.keySet()) e.station(null, 1);
		WarSave.Town t = war.town(site);
		t.fought = war.day();
		if (!held) {
			tell(site.name() + " is gone. Whoever is left is running.", Formatting.DARK_RED);
			for (ServerPlayerEntity p : audience()) Net.sound(p, "battle_lost", p.getEyePos(), 1F, 0.8F);
			war.overrun(site);
			return;
		}
		t.strength = Math.max(20, t.strength - 20);
		if (!seen) {
			war.news(site.name() + " held through the night, with nobody to tell about it.");
			return;
		}
		war.news(site.name() + " held. " + alive + " of " + people + " people lived" + (fallen > 0 ? ", and " + (fallen == 1 ? "a giant lies" : fallen + " giants lie") + " in front of the wall" : "") + ".");
		for (ServerPlayerEntity p : audience()) {
			int own = saved.getOrDefault(p.getUuid(), 0), pay = 12 + own * 5 + alive * 2;
			com.doctornowhere.story.Story.did(p, "siege");
			Life.reward(p, pay);
			war.standing(p, war.owner(site), 15);
			Net.sound(p, "battle_won", p.getEyePos(), 1F, 1F);
			String small = alive + " of " + people + " people lived" + (own > 0 ? ". You brought " + own + " of them in." : "");
			if (DnConfig.get().monsters.clips && !near(p, 16)) {
				Vec3d a = out(angle + 2.2, site.size().radius - 12).add(0, 20, 0), b = out(angle + 1.6, site.size().radius - 4).add(0, 26, 0);
				new Scenes.Film().at(0, a.x, a.y, a.z, site.x(), y + 4, site.z()).at(150, b.x, b.y, b.z, site.x(), y + 4, site.z()).say(16, 142, site.name() + " held", small).sound(3, "bells").play(p);
			} else Scenes.text(p, site.name() + " held", small, 120);
			p.sendMessage(Text.literal("They pay you " + pay + " emeralds, and nobody haggles.").formatted(Formatting.GREEN), false);
		}
	}

	public boolean won() {
		return won;
	}

	public int safe() {
		return safe;
	}

	public Vec3d hall() {
		return hall;
	}

	/** For trying things out: ends it one way or the other. */
	public void finish(boolean held) {
		over(held, true);
	}
}
