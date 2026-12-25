package com.doctornowhere.sea;

import com.doctornowhere.campaign.Army;
import com.doctornowhere.campaign.Campaign;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.VehicleEntity;
import com.doctornowhere.entity.VehicleEntity.Kind;
import com.doctornowhere.mission.Missions;
import com.doctornowhere.network.Net;
import com.doctornowhere.survival.Life;
import com.doctornowhere.util.Guard;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.Loot;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.vehicle.VehicleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Harbors, steamers, and the war at sea. A city on the coast lives on what comes over the water: that is why the Royal Navy
 * lay off Germany from 1914 to 1919 without firing much, and why armies have gone around a front by sea since Marathon.
 */
public final class Sea {
	private static final Random R = new Random();
	private static final double FAST = 0.36, DRAFT = Waters.LEVEL - 0.12;
	private static final int SEEN = 210, GONE = 260;
	/** Harbors that have been built, and how far, are kept with the war. */
	private static final Map<Integer, Quay> QUAYS = new java.util.HashMap<>();
	private static long clock;
	private static double slowest;

	private Sea() {}

	public static boolean on() {
		return DnConfig.get().sea.enabled;
	}

	public static void clear() {
		QUAYS.clear();
		Waters.clear();
	}

	// ---------------------------------------------------------------- the harbors

	private static WarMap.Site site(War war, int id) {
		return war.map.byId(id);
	}

	private static Quay quay(War war, Waters.Harbor h) {
		return QUAYS.computeIfAbsent(h.site(), i -> new Quay(war, h));
	}

	/** Whether ships of this side may come in there. */
	private static boolean open(War war, Faction f, int harbor) {
		WarMap.Site s = site(war, harbor);
		return s != null && !war.town(s).overrun && !war.save.sea.shut.contains(harbor) && Campaign.friends(f, war.owner(s));
	}

	/** Whether a merchant of this side is welcome there: trade goes on between all who are not at each other's throats. */
	private static boolean trades(War war, Faction f, int harbor) {
		WarMap.Site s = site(war, harbor);
		if (s == null || war.town(s).overrun || war.save.sea.shut.contains(harbor)) return false;
		Faction o = war.owner(s);
		return Campaign.friends(f, o) || o != Faction.FORSAKEN && f != Faction.FORSAKEN && (!War.rivals(f, o) || Campaign.peace(f, o));
	}

	/** Lets a harbor grow while somebody walks towards it, a piece at a time. */
	private static void build(War war, Waters chart) {
		for (ServerPlayerEntity p : war.world.getPlayers()) for (Waters.Harbor h : chart.harbors.values()) {
			if (Math.abs(h.x() - p.getX()) > 200 || Math.abs(h.z() - p.getZ()) > 200) continue;
			int part = war.save.sea.built.getOrDefault(h.site(), 0);
			if (part >= Quay.PARTS || war.save.sea.shut.contains(h.site())) continue;
			Quay q = quay(war, h);
			if (!q.ready()) continue;
			if (part == 0 && q.taken()) {
				war.save.sea.shut.add(h.site()); // somebody has a house there
				return;
			}
			long began = System.nanoTime();
			q.build(part);
			slowest = Math.max(slowest, (System.nanoTime() - began) / 1e6);
			war.save.sea.built.put(h.site(), part + 1);
			return;
		}
	}

	/** The harbor somebody is standing in, or null. */
	public static Waters.Harbor here(War war, ServerPlayerEntity p, double reach) {
		Waters chart = on() ? Waters.get(war) : null;
		if (chart == null) return null;
		for (Waters.Harbor h : chart.harbors.values()) {
			if (war.save.sea.built.getOrDefault(h.site(), 0) < Quay.PARTS) continue;
			double u = (p.getX() - h.x()) * h.dx() + (p.getZ() - h.z()) * h.dz(), v = Math.abs((p.getX() - h.x()) * h.dz() - (p.getZ() - h.z()) * h.dx());
			if (u > -reach && u < h.length() + 6 && v < reach * 0.8) return h;
		}
		return null;
	}

	// ---------------------------------------------------------------- time

	public static void tick(War war) {
		if (!on() || war.save.day < 0) return;
		clock = war.world.getTime();
		Waters chart = Waters.get(war);
		if (chart == null) return;
		for (Ship x : List.copyOf(war.save.sea.ships)) if (x.seen != null) Guard.run("a ship", () -> sail(war, chart, x, 1));
		for (Ship.Blockade b : List.copyOf(war.save.sea.blockades)) if (b.seen != null) Guard.run("patrol boats", () -> cruise(war, chart, b));
		if (clock % 3 == 0) Guard.run("a harbor", () -> build(war, chart));
	}

	/** While nobody is there, and while somebody lets time pass. */
	public static void pass(War war) {
		Waters chart = on() ? Waters.get(war) : null;
		if (chart != null) for (Ship x : List.copyOf(war.save.sea.ships)) if (x.seen == null) sail(war, chart, x, 20);
	}

	public static void second(War war) {
		if (!war.save.sea.open.isEmpty()) Guard.run("a bridge", () -> {
			List<Vec3d> all = new ArrayList<>();
			for (Ship x : war.save.sea.ships) if (x.seen != null && x.state == Ship.State.SAILING) all.add(Mc.pos(x.seen));
			for (ServerPlayerEntity p : war.world.getPlayers()) if (p.getVehicle() instanceof VehicleEntity v && v.kind() == Kind.PATROL) all.add(Mc.pos(v));
			Bridges.close(war, all);
		});
		if (!on()) return;
		Waters chart = Waters.get(war);
		if (chart == null) return;
		if (clock % 200 < 20) Guard.run("shipping", () -> fleet(war, chart));
		for (Ship x : List.copyOf(war.save.sea.ships)) Guard.run("a ship", () -> {
			show(war, chart, x);
			if (x.seen == null) sail(war, chart, x, 20);
		});
		for (Ship.Blockade b : List.copyOf(war.save.sea.blockades)) Guard.run("a blockade", () -> blockade(war, chart, b));
		if (clock % 1200 < 20) Guard.run("the war at sea", () -> strategy(war, chart));
	}

	/** One steamer for each harbor that has somewhere to go, up to what the settings say. */
	private static void fleet(War war, Waters chart) {
		int most = (int) Math.round(chart.harbors.size() * DnConfig.get().sea.ships);
		if (war.save.sea.ships.size() >= most) return;
		for (Waters.Harbor h : chart.harbors.values()) {
			if (war.save.sea.ships.stream().anyMatch(x -> x.from == h.site() || x.to == h.site())) continue;
			Faction f = war.owner(site(war, h.site()));
			if (f == Faction.FORSAKEN || !open(war, f, h.site()) || blocked(war, h.site()) != null || next(war, chart, f, h.site(), -1) < 0) continue;
			commission(war, h.site(), f);
			return;
		}
	}

	static Ship commission(War war, int harbor, Faction f) {
		Ship x = new Ship();
		x.id = ++war.save.sea.last;
		x.from = harbor;
		x.faction = f.ordinal();
		x.load = R.nextInt(5) < 2 ? Ship.Load.GOODS : Ship.Load.PEOPLE;
		x.wait = 20 + R.nextInt(60);
		war.save.sea.ships.add(x);
		return x;
	}

	/** Where it goes next: a friendly harbor on the same water, rather a near one, not the one it has just left. */
	private static int next(War war, Waters chart, Faction f, int from, int not) {
		Waters.Harbor a = chart.harbors.get(from);
		if (a == null) return -1;
		int best = -1;
		double least = 1e9;
		for (Waters.Harbor b : chart.harbors.values()) {
			if (b.site() == from || b.body() != a.body() || !trades(war, f, b.site())) continue;
			double d = Math.hypot(b.x() - a.x(), b.z() - a.z()) * (0.6 + R.nextDouble()) + (b.site() == not ? 1500 : 0);
			if (d < least && d < 9000 && chart.course(from, b.site(), false) != null) {
				least = d;
				best = b.site();
			}
		}
		return best;
	}

	/** Whether anything ever leaves from there. */
	static boolean trade(War war, int harbor) {
		return next(war, Waters.wait(war), war.owner(site(war, harbor)), harbor, -1) >= 0;
	}

	// ---------------------------------------------------------------- one ship

	static Waters.Course way(Waters chart, Ship x) {
		return x.to < 0 ? null : chart.course(x.from, x.to, x.beach);
	}

	/** x, z, and which way it looks. */
	private static double[] at(Waters chart, Ship x) {
		Waters.Course c = way(chart, x);
		if (c != null) {
			double[] p = c.at(x.s);
			return new double[]{p[0], p[1], x.back ? c.yaw(x.s, false) + 180 : c.yaw(x.s, true)};
		}
		Waters.Harbor h = chart.harbors.get(x.from);
		if (h == null) return null;
		double u = h.length() - 11, v = 5.6; // where every way begins
		return new double[]{h.px(u, v), h.pz(u, v), (float) Math.toDegrees(Math.atan2(h.dx(), -h.dz()))};
	}

	private static boolean near(War war, double x, double z, double reach) {
		for (ServerPlayerEntity p : war.world.getPlayers()) if ((p.getX() - x) * (p.getX() - x) + (p.getZ() - z) * (p.getZ() - z) < reach * reach) return true;
		return false;
	}

	private static void show(War war, Waters chart, Ship x) {
		double[] a = at(chart, x);
		if (a == null) {
			remove(war, x);
			return;
		}
		if (x.seen != null && x.seen.isRemoved() && x.state != Ship.State.SINKING) hide(x);
		if (x.seen == null) {
			if (x.state == Ship.State.SINKING) {
				remove(war, x);
				return;
			}
			if (!near(war, a[0], a[1], SEEN) || !war.world.isChunkLoaded(MathHelper.floor(a[0]) >> 4, MathHelper.floor(a[1]) >> 4) || !war.world.shouldTickEntityAt(net.minecraft.util.math.BlockPos.ofFloored(a[0], 63, a[1]))) return;
			VehicleEntity v = VehicleEntity.spawn(war.world, new Vec3d(a[0], DRAFT, a[1]), Kind.STEAMER, Faction.at(x.faction), (float) a[2]);
			if (v == null) return;
			v.ship = x.id;
			x.seen = v;
			x.crew = new ArrayList<>();
			int n = x.load == Ship.Load.TROOPS ? 7 : 4;
			for (int i = 0; i < n; i++) {
				SoldierEntity s = SoldierEntity.spawn(war.world, new Vec3d(a[0], DRAFT + 2, a[1]), Faction.at(x.faction), i < 2 ? SoldierEntity.Role.CIVILIAN : x.load == Ship.Load.PEOPLE ? SoldierEntity.Role.CIVILIAN : SoldierEntity.Role.REGULAR, -3);
				if (s == null) continue;
				s.startRiding(v);
				x.crew.add(s);
			}
		} else if (!near(war, a[0], a[1], GONE)) hide(x);
	}

	static void hide(Ship x) {
		if (x.crew != null) x.crew.forEach(Entity::discard);
		if (x.seen != null) x.seen.discard();
		x.seen = null;
		x.crew = null;
	}

	private static void remove(War war, Ship x) {
		hide(x);
		war.save.sea.ships.remove(x);
		Campaign c = Campaign.get();
		for (int id : x.armies) if (c != null && c.army(id) != null) c.army(id).ship = -1;
	}

	private static void sail(War war, Waters chart, Ship x, int dt) {
		if (x.state == Ship.State.SINKING) {
			sink(war, x);
			return;
		}
		Faction f = Faction.at(x.faction);
		if (x.state != Ship.State.SAILING) {
			x.v = 0;
			x.wait -= dt / 20.0;
			if (x.seen != null) place(chart, x, 0);
			if (x.wait > 0) return;
			if (x.state == Ship.State.LANDING) { // the men are off
				x.state = Ship.State.SAILING;
				x.back = true;
				return;
			}
			if (x.armies.isEmpty() ? !trades(war, f, x.from) : !open(war, f, x.from)) { // the city has fallen, or changed sides
				Faction now = war.owner(site(war, x.from));
				if (Campaign.friends(f, now)) x.wait = 30;
				else {
					x.faction = now.ordinal();
					hide(x);
				}
				return;
			}
			if (x.armies.isEmpty() || x.to < 0) {
				if (blocked(war, x.from) != null && R.nextInt(3) > 0) {
					x.wait = 45;
					return;
				}
				x.to = next(war, chart, f, x.from, x.to);
				x.beach = false;
			}
			if (x.to < 0 || way(chart, x) == null) {
				x.to = -1;
				x.wait = 60;
				return;
			}
			Campaign c = Campaign.get();
			if (c != null && x.load == Ship.Load.GOODS) {
				var k = c.city(x.from);
				double much = Math.min(k.food * 0.3, 140);
				k.food -= much;
				x.cargo = much;
			}
			x.s = 0;
			x.state = Ship.State.SAILING;
			x.horn = false;
			horn(war, x, 2);
			tell(war, x, "To " + goal(war, x) + ".");
			return;
		}
		Waters.Course c = way(chart, x);
		if (c == null) {
			remove(war, x);
			return;
		}
		double left = x.back ? x.s : c.length - x.s, gone = c.length - left, top = FAST * DnConfig.get().sea.speed;
		if (gone < c.out && !x.back) top *= 0.38; // out of the harbor backwards, and slowly
		else if (left < Math.max(c.in, c.out) + 30) top *= MathHelper.clamp(left / 60, 0.10, 0.6);
		x.v += MathHelper.clamp(top - x.v, -0.004 * dt, 0.0022 * dt);
		x.s = MathHelper.clamp(x.s + x.v * dt * (x.back ? -1 : 1), 0, c.length);
		left = x.back ? x.s : c.length - x.s;
		if (x.seen != null) {
			place(chart, x, x.v);
			if (clock % 4 == 0) smoke(war, x);
			if (clock % 5 == 0 && x.v > 0.02 && gone > c.out && left > c.in + 20) {
				double[] h = c.at(x.s + (x.back ? -14 : 14)), t = c.at(x.s);
				Bridges.open(war, Mc.pos(x.seen), (float) Math.toDegrees(Math.atan2(-(h[0] - t[0]), h[1] - t[1])), -8, 26, 4);
			}
			if (!x.horn && left < 190) {
				x.horn = true;
				horn(war, x, 1);
			}
		}
		if (x.s > c.out + 40 && left > 90 && !x.beach && !x.back && clock % 100 < dt) {
			Ship.Blockade b = blocked(war, x.to);
			if (b != null && !Campaign.friends(f, Faction.at(b.by)) && left < 330) caught(war, chart, x, b);
		}
		if (left < 0.6) {
			if (x.back) home(war, x);
			else arrive(war, chart, x);
		}
	}

	private static void place(Waters chart, Ship x, double v) {
		double[] a = at(chart, x);
		if (a == null || x.seen == null) return;
		double t = (clock + x.id * 40L) * 0.05;
		x.seen.railTo(a[0], DRAFT + Math.sin(t) * 0.05, a[1], (float) a[2], (float) (Math.sin(t * 0.7) * 0.8 - v * 2));
	}

	private static void smoke(War war, Ship x) {
		Vec3d f = Vec3d.fromPolar(0, x.seen.getYaw()), at = Mc.pos(x.seen);
		war.world.spawnParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, at.x - f.x * 0.6, at.y + 7.4, at.z - f.z * 0.6, 1, 0.1, 0.1, 0.1, 0.01);
		if (x.v > 0.08) for (int k = -1; k <= 1; k += 2) war.world.spawnParticles(ParticleTypes.SPLASH, at.x + f.x * 9.5 - f.z * 1.6 * k, Waters.LEVEL, at.z + f.z * 9.5 + f.x * 1.6 * k, 5, 0.4, 0.1, 0.4, 0.05);
	}

	private static void horn(War war, Ship x, int times) {
		if (x.seen == null) return;
		VehicleEntity v = x.seen;
		for (int i = 0; i < times; i++) com.doctornowhere.war.Roads.later(1 + i * 46, () -> {
			if (!v.isRemoved()) for (ServerPlayerEntity p : war.world.getPlayers()) if (p.squaredDistanceTo(v) < 320 * 320) Net.sound(p, "ship_horn", Mc.pos(v).add(0, 5, 0), 14F, 1F);
		});
	}

	private static String goal(War war, Ship x) {
		WarMap.Site s = x.to < 0 ? null : site(war, x.to);
		return s == null ? "nowhere yet" : x.back ? site(war, x.from).name() : x.beach ? "the beach near " + s.name() : s.name();
	}

	/** To everybody on it, and on the pier. */
	private static void tell(War war, Ship x, String s) {
		if (x.seen != null) for (ServerPlayerEntity p : war.world.getPlayers()) if (p.squaredDistanceTo(x.seen) < 30 * 30) p.sendMessage(Text.literal(s).formatted(Formatting.GOLD), true);
	}

	private static void arrive(War war, Waters chart, Ship x) {
		Campaign c = Campaign.get();
		WarMap.Site s = site(war, x.to);
		x.v = 0;
		if (x.beach) {
			x.state = Ship.State.LANDING;
			x.wait = 40;
			Waters.Harbor h = chart.harbors.get(x.to);
			for (int id : List.copyOf(x.armies)) if (c != null && c.army(id) != null) ashore(c, c.army(id), h.beachX(), h.beachZ());
			x.armies.clear();
			x.load = Ship.Load.GOODS;
			war.news("Soldiers of " + War.title(Faction.at(x.faction)) + " have landed on the beach near " + s.name() + ".");
			tell(war, x, "Everybody out! Get off the sand!");
			return;
		}
		if (c != null) {
			if (x.cargo > 0) {
				c.city(s.id()).food += x.cargo;
				c.city(s.id()).prosperity = Math.min(100, c.city(s.id()).prosperity + 1.5);
				c.realm(x.faction).treasury += x.cargo * 0.05;
			}
			for (int id : List.copyOf(x.armies)) if (c.army(id) != null) ashore(c, c.army(id), s.x(), s.z());
		}
		if (x.seen != null) for (Entity o : x.seen.getPassengerList()) if (o instanceof ServerPlayerEntity p) com.doctornowhere.story.Story.did(p, "sailed");
		x.armies.clear();
		x.cargo = 0;
		x.from = x.to;
		x.state = Ship.State.LYING;
		x.wait = 60 + R.nextInt(60);
		if (x.seen == null) x.load = R.nextInt(5) < 2 ? Ship.Load.GOODS : Ship.Load.PEOPLE;
		tell(war, x, s.name() + ".");
	}

	/** Back where it started, without having been anywhere. */
	private static void home(War war, Ship x) {
		Campaign c = Campaign.get();
		WarMap.Site s = site(war, x.from);
		if (c != null) {
			c.city(s.id()).food += x.cargo;
			for (int id : List.copyOf(x.armies)) if (c.army(id) != null) ashore(c, c.army(id), s.x(), s.z());
		}
		x.armies.clear();
		x.cargo = 0;
		x.v = 0;
		x.to = -1;
		x.back = x.beach = false;
		x.state = Ship.State.LYING;
		x.wait = 90;
		tell(war, x, s.name() + ", again.");
	}

	/** Boats off a harbor stop whoever wants to go in. */
	private static void caught(War war, Waters chart, Ship x, Ship.Blockade b) {
		WarMap.Site s = site(war, b.site);
		if (R.nextInt(4) > 0) { // it turns round
			tell(war, x, "Boats ahead. We are turning round.");
			horn(war, x, 3);
			x.back = true;
			return;
		}
		Campaign c = Campaign.get();
		if (c != null) c.realm(b.by).treasury += 20;
		war.news("Boats of " + War.title(Faction.at(b.by)) + " have sunk a ship on its way to " + s.name() + ".");
		if (x.seen != null) hit(x.seen, 9999, null, true);
		else remove(war, x);
	}

	// ---------------------------------------------------------------- going down

	/** The boat of a player comes to a bridge. */
	public static void bridge(War war, VehicleEntity v) {
		if (on()) Bridges.open(war, Mc.pos(v), v.getYaw(), -3, 12, 2);
	}

	/** Somebody shoots at one. */
	public static void hit(VehicleEntity v, float amount, Entity by, boolean blast) {
		War war = War.get();
		Ship x = war == null ? null : war.save.sea.ships.stream().filter(q -> q.id == v.ship).findFirst().orElse(null);
		if (x == null || x.seen != v || x.state == Ship.State.SINKING) return;
		x.hull -= amount * (blast ? 0.62F : 0.012F);
		Faction f = Faction.at(x.faction);
		if (by instanceof ServerPlayerEntity p) {
			if (!war.angryTo(f, p)) war.standing(p, f, -10);
			war.outrage(p, f, 420);
		}
		if (x.crew != null && by instanceof LivingEntity e) for (SoldierEntity s : x.crew) if (s.isAlive() && s.role().fights && s.getTarget() == null && s.squaredDistanceTo(e) < 90 * 90) s.setTarget(e);
		if (x.hull > 0) return;
		x.state = Ship.State.SINKING;
		x.wait = 0;
		com.doctornowhere.war.Blast.at(war.world, null, Mc.pos(v).add(0, 1.5, 0), 3.5F, false, true);
		horn(war, x, 1);
		if (x.seen != null) com.doctornowhere.story.Story.saw(war, Mc.pos(x.seen), 130, "sunk");
		tell(war, x, "She is going down. Get off, and away from her.");
		Campaign c = Campaign.get();
		for (int id : x.armies) if (c != null && c.army(id) != null) { // some of them can swim
			Army a = c.army(id);
			for (var q : a.squads) for (int i = q.size() - 1; i >= 0; i--) if (R.nextInt(5) < 3) {
				q.men.remove(i);
				a.lost++;
			}
			a.ship = -1;
			WarMap.Site home = site(war, x.from);
			a.x = home.x();
			a.z = home.z();
			c.release(a);
		}
		x.armies.clear();
		war.news("A ship of " + War.title(f) + " has gone down" + (by instanceof ServerPlayerEntity p ? ". They say it was " + p.getGameProfile().name() : "") + ".");
		if (by instanceof ServerPlayerEntity p) for (Faction o : Faction.EVERY) if (War.rivals(o, f) && war.person(p).standing.getOrDefault(o.id, 0) > -30) war.standing(p, o, 6);
		int boats = x.load == Ship.Load.PEOPLE ? 1 : 3;
		for (int i = 0; i < boats; i++) {
			Entity b = EntityType.OAK_CHEST_BOAT.create(war.world, SpawnReason.EVENT);
			if (b == null) continue;
			double a = R.nextDouble() * Math.PI * 2;
			b.refreshPositionAndAngles(v.getX() + Math.cos(a) * 7, Waters.LEVEL + 0.3, v.getZ() + Math.sin(a) * 7, R.nextInt(360), 0);
			if (b instanceof VehicleInventory q) {
				List<ItemStack> all = Loot.town(x.load == Ship.Load.TROOPS || i == 1 ? Loot.Kind.ARMORY : Loot.Kind.CONVOY, new Random(R.nextLong()));
				for (int k = 0; k < Math.min(all.size(), 9); k++) q.setInventoryStack(R.nextInt(27), all.get(k));
			}
			b.setCustomName(Text.literal("Something that floated"));
			war.world.spawnEntity(b);
		}
	}

	private static void sink(War war, Ship x) {
		if (x.seen == null) {
			remove(war, x);
			return;
		}
		x.wait++;
		double k = x.wait / 420;
		VehicleEntity v = x.seen;
		if (x.wait == 30 || x.wait == 90) for (Entity e : List.copyOf(v.getPassengerList())) if (x.wait == 90 || !(e instanceof ServerPlayerEntity)) {
			e.stopRiding();
			e.setVelocity((R.nextDouble() - 0.5) * 0.7, 0.5, (R.nextDouble() - 0.5) * 0.7);
		}
		v.railTo(v.getX(), DRAFT - k * k * 15, v.getZ(), v.getYaw(), (float) (-26 * Math.min(1, k * 2.2)));
		if ((int) x.wait % 3 == 0) {
			war.world.spawnParticles(ParticleTypes.LARGE_SMOKE, v.getX(), Math.max(Waters.LEVEL + 0.4, v.getY() + 3), v.getZ(), 5, 1.6, 0.5, 1.6, 0.03);
			war.world.spawnParticles(ParticleTypes.BUBBLE_COLUMN_UP, v.getX(), Waters.LEVEL - 0.4, v.getZ(), 14, 3, 0.1, 3, 0.1);
		}
		if ((int) x.wait % 60 == 40) for (ServerPlayerEntity p : war.world.getPlayers()) if (p.squaredDistanceTo(v) < 160 * 160) Net.sound(p, "creak2", Mc.pos(v), 6F, 0.5F);
		if (k >= 1) remove(war, x);
	}

	// ---------------------------------------------------------------- boats that keep others out

	/** Whoever keeps ships away from this harbor, or null. */
	public static Ship.Blockade blocked(War war, int harbor) {
		for (Ship.Blockade b : war.save.sea.blockades) if (b.site == harbor) return b;
		return null;
	}

	/** Once a minute: whoever has a harbor on the same water as somebody he is at war with thinks about it. */
	private static void strategy(War war, Waters chart) {
		if (!DnConfig.get().sea.blockades) return;
		war.save.sea.blockades.removeIf(b -> {
			boolean over = !War.rivals(Faction.at(b.by), war.owner(site(war, b.site))) || R.nextInt(26) == 0;
			if (over) away(b);
			return over;
		});
		if (war.save.sea.blockades.size() >= Math.max(1, chart.harbors.size() / 5) || R.nextInt(4) > 0) return;
		List<int[]> can = new ArrayList<>();
		for (Waters.Harbor a : chart.harbors.values()) for (Waters.Harbor b : chart.harbors.values()) {
			Faction f = war.owner(site(war, a.site())), o = war.owner(site(war, b.site()));
			if (a.body() == b.body() && War.rivals(f, o) && f != Faction.FORSAKEN && blocked(war, b.site()) == null && blocked(war, a.site()) == null && Math.hypot(a.x() - b.x(), a.z() - b.z()) < 4200) can.add(new int[]{f.ordinal(), b.site()});
		}
		if (!can.isEmpty()) {
			int[] k = can.get(R.nextInt(can.size()));
			lay(war, k[1], Faction.at(k[0]));
		}
	}

	static Ship.Blockade lay(War war, int site, Faction by) {
		Ship.Blockade b = new Ship.Blockade();
		b.site = site;
		b.by = by.ordinal();
		b.since = war.world.getTime();
		war.save.sea.blockades.add(b);
		war.news("Boats of " + War.title(by) + " are lying off " + site(war, site).name() + ". Nothing comes in by sea.");
		return b;
	}

	private static void away(Ship.Blockade b) {
		if (b.seen != null) for (VehicleEntity v : b.seen) if (v != null) {
			v.getPassengerList().forEach(e -> { if (!(e instanceof ServerPlayerEntity)) e.discard(); });
			v.discard();
		}
		b.seen = null;
	}

	/** The place around which they go up and down. */
	private static double[] off(Waters chart, Ship.Blockade b) {
		Waters.Harbor h = chart.harbors.get(b.site);
		if (h == null) return null;
		for (int u = h.length() + 95; u > h.length() + 20; u -= 12) if (chart.wet(h.px(u, 0), h.pz(u, 0)) && chart.wet(h.px(u, 22), h.pz(u, 22)) && chart.wet(h.px(u, -22), h.pz(u, -22))) return new double[]{h.px(u, 0), h.pz(u, 0)};
		return new double[]{h.px(h.length() + 34, 6), h.pz(h.length() + 34, 6)};
	}

	private static void blockade(War war, Waters chart, Ship.Blockade b) {
		double[] o = off(chart, b);
		if (o == null) return;
		Campaign c = Campaign.get();
		if (c != null && clock % 600 < 20) c.city(b.site).food = Math.max(0, c.city(b.site).food - 6); // what does not arrive
		if (b.seen == null) {
			if (!near(war, o[0], o[1], SEEN) || !war.world.shouldTickEntityAt(net.minecraft.util.math.BlockPos.ofFloored(o[0], 63, o[1]))) return;
			b.seen = new VehicleEntity[b.boats];
			b.angle = new double[b.boats];
			for (int i = 0; i < b.boats; i++) {
				b.angle[i] = i * Math.PI;
				VehicleEntity v = VehicleEntity.spawn(war.world, new Vec3d(o[0] + Math.cos(b.angle[i]) * 20, DRAFT, o[1] + Math.sin(b.angle[i]) * 12), Kind.PATROL, Faction.at(b.by), 0);
				if (v == null) continue;
				v.ship = 0;
				b.seen[i] = v;
				for (int k = 0; k < 2; k++) {
					SoldierEntity s = SoldierEntity.spawn(war.world, Mc.pos(v).add(0, 1, 0), Faction.at(b.by), k == 0 ? SoldierEntity.Role.REGULAR : SoldierEntity.Role.GUNNER, -3);
					if (s != null) s.startRiding(v);
				}
			}
			return;
		}
		int left = 0;
		for (VehicleEntity v : b.seen) if (v != null && !v.isRemoved() && !v.falling() && !v.ours) left++;
		if (left < b.boats) b.boats = left;
		if (left == 0) {
			b.seen = null;
			war.save.sea.blockades.remove(b);
			broken(war, b, o);
		} else if (!near(war, o[0], o[1], GONE)) away(b);
	}

	/** The harbor can breathe again, and says so with money. */
	private static void broken(War war, Ship.Blockade b, double[] o) {
		WarMap.Site s = site(war, b.site);
		Faction f = war.owner(s);
		war.news("The boats off " + s.name() + " are gone. Ships are coming in again.");
		int pay = (int) (90 * DnConfig.get().missions.pay);
		for (ServerPlayerEntity p : war.world.getPlayers()) if ((p.getX() - o[0]) * (p.getX() - o[0]) + (p.getZ() - o[1]) * (p.getZ() - o[1]) < 170 * 170 && !war.angryTo(f, p)) {
			Life.reward(p, pay);
			war.standing(p, f, 20);
			war.standing(p, Faction.at(b.by), -20);
			com.doctornowhere.story.Story.did(p, "blockade");
			p.sendMessage(Text.literal(s.name() + " eats again. " + pay + " emeralds.").formatted(Formatting.GOLD), false);
		}
	}

	/** Up and down in a long loop, and closer when there is somebody to shoot at. */
	private static void cruise(War war, Waters chart, Ship.Blockade b) {
		double[] o = off(chart, b);
		if (o == null) return;
		for (int i = 0; i < b.seen.length; i++) {
			VehicleEntity v = b.seen[i];
			if (v == null || v.isRemoved() || v.falling() || v.ours) continue;
			if (v.getPassengerList().stream().noneMatch(e -> e instanceof SoldierEntity s && s.isAlive())) {
				v.adrift();
				continue;
			}
			double old = b.angle[i];
			b.angle[i] += 0.0052;
			double x = o[0] + Math.cos(b.angle[i]) * 34, z = o[1] + Math.sin(b.angle[i]) * 15, px = o[0] + Math.cos(old) * 34, pz = o[1] + Math.sin(old) * 15;
			if (!chart.wet(x, z)) {
				x = o[0] + Math.cos(b.angle[i]) * 12;
				z = o[1] + Math.sin(b.angle[i]) * 9;
				px = o[0] + Math.cos(old) * 12;
				pz = o[1] + Math.sin(old) * 9;
			}
			v.railTo(x, DRAFT + Math.sin(clock * 0.07 + i) * 0.06, z, (float) Math.toDegrees(Math.atan2(-(x - px), z - pz)), (float) Math.sin(clock * 0.06 + i) * 1.6F);
			v.patrol(war.world);
		}
	}

	// ---------------------------------------------------------------- armies on the water

	/**
	 * An army whose way leads along a coast goes by sea if there is a ship, and one that wants a city with a beach may land
	 * there instead of walking up to its walls from where everybody expects it.
	 * @return whether this army is not to walk just now
	 */
	public static boolean carries(Campaign c, Army a) {
		War war = c.war;
		if (!on() || !DnConfig.get().sea.landings) return false;
		Waters chart = Waters.get(war);
		if (chart == null) return false;
		Faction f = Faction.at(a.faction);
		if (a.ship >= 0) {
			Ship x = war.save.sea.ships.stream().filter(q -> q.id == a.ship).findFirst().orElse(null);
			if (x == null || x.state == Ship.State.SINKING || !x.armies.contains(a.id)) {
				if (x != null) x.armies.remove((Integer) a.id);
				a.ship = -1;
				return false;
			}
			if (x.state == Ship.State.LYING && x.wait < -30) {
				x.armies.remove((Integer) a.id);
				a.ship = -1;
				return false;
			}
			double[] p = at(chart, x);
			if (p != null) {
				a.x = p[0];
				a.z = p[1];
			}
			return true;
		}
		if (a.rail >= 0 || a.order != Army.Order.MARCH || a.raids >= 0 || a.escort != null || a.seen != null || a.travelled > 30 || a.route.size() < 2) return not("it is busy: rail " + a.rail + " " + a.order + " raids " + a.raids + " seen " + (a.seen != null) + " walked " + (int) a.travelled + " route " + a.route.size());
		WarMap.Site here = war.map.near(a.x, a.z, 100), goal = war.map.byId(a.target);
		Waters.Harbor from = here == null ? null : chart.harbors.get(here.id()), to = goal == null ? null : chart.harbors.get(goal.id());
		if (from == null || to == null || from.body() != to.body()) return not("there is no water between them");
		if (!open(war, f, here.id()) || blocked(war, here.id()) != null) return not("the harbor is shut");
		boolean foe = !Campaign.friends(f, war.owner(goal));
		if (foe && !to.beach() || Math.hypot(from.x() - to.x(), from.z() - to.z()) < 500 || chart.course(here.id(), goal.id(), foe) == null) return not("no beach, or no way");
		if (foe && a.id % 2 == 1 && war.save.day % 2 == 1) return not("they do not like boats"); // not everybody does
		Ship x = war.save.sea.ships.stream().filter(q -> q.from == here.id() && q.state == Ship.State.LYING && q.armies.isEmpty() && Campaign.friends(f, Faction.at(q.faction))).findFirst().orElse(null);
		if (x == null) return not("there is no ship");
		hide(x);
		x.load = Ship.Load.TROOPS;
		x.faction = f.ordinal();
		x.to = goal.id();
		x.beach = foe;
		x.s = 0;
		x.wait = 25;
		x.armies.add(a.id);
		a.ship = x.id;
		a.shipTo = goal.id();
		return true;
	}

	/** Why the last army that was asked did not go by sea. */
	static String why = "nobody has asked";

	private static boolean not(String reason) {
		why = reason;
		return false;
	}

	private static void ashore(Campaign c, Army a, double x, double z) {
		a.ship = -1;
		a.x = x;
		a.z = z;
		a.path = null;
		WarMap.Site to = c.war.map.byId(a.target);
		if (to != null && c.send(a, to, Army.Order.MARCH) != null) c.release(a);
	}

	// ---------------------------------------------------------------- people

	/** Somebody wants to get on. @return what he is told, or null when he is not let on */
	public static String climb(ServerPlayerEntity p, VehicleEntity v) {
		War war = War.get();
		Ship x = war == null ? null : war.save.sea.ships.stream().filter(q -> q.id == v.ship).findFirst().orElse(null);
		if (x == null || x.state == Ship.State.SINKING) return null;
		Faction f = Faction.at(x.faction);
		if (war.angryTo(f, p)) {
			p.sendMessage(Text.literal("\"Not you.\""), true);
			return null;
		}
		if (x.load == Ship.Load.TROOPS && !f.id.equals(war.person(p).faction)) {
			p.sendMessage(Text.literal("\"Soldiers only. You do not want to go where they are going.\""), true);
			return null;
		}
		if (!f.id.equals(war.person(p).faction) && !Life.pay(p, Items.EMERALD, 3)) {
			p.sendMessage(Text.literal("A passage is three emeralds."), true);
			return null;
		}
		return x.state == Ship.State.LYING ? "It leaves in about " + (int) Math.max(5, x.wait) + " seconds. Crouch to get off." : "To " + goal(war, x) + ". Crouch to jump off.";
	}

	/** The board in the harbor office. */
	public static boolean board(ServerPlayerEntity p) {
		War war = War.get();
		if (war == null || !on() || p.getEntityWorld() != war.world) return false;
		Waters.Harbor h = here(war, p, 26);
		if (h == null) return false;
		Waters chart = Waters.get(war);
		WarMap.Site s = site(war, h.site());
		Faction f = war.owner(s);
		List<Missions.Card> all = new ArrayList<>();
		for (Ship x : war.save.sea.ships) {
			if (x.from != h.site() && x.to != h.site()) continue;
			boolean lies = x.state == Ship.State.LYING && x.from == h.site();
			String what = switch (x.load) {
				case PEOPLE -> "Steamer";
				case GOODS -> "Freighter";
				case TROOPS -> "Troop ship";
			};
			Waters.Course c = way(chart, x);
			String when = lies ? "At the pier. It leaves in about " + (int) Math.max(5, x.wait) + " seconds." : c == null ? "Somewhere." : x.back != (x.to == h.site()) ? "On its way here, " + (int) ((x.back ? x.s : c.length - x.s) / (FAST * 20 * DnConfig.get().sea.speed) / 60 + 1) + " minutes." : "On its way to " + goal(war, x) + ".";
			all.add(new Missions.Card(what, when + " Three emeralds, free for its own people.", "", "", -1, false));
		}
		if (all.isEmpty()) all.add(new Missions.Card("No ship", "Nobody has anywhere to go from here just now.", "", "", -1, false));
		Ship.Blockade b = blocked(war, h.site());
		if (b != null) all.add(0, new Missions.Card("Nothing comes in", b.boats + (b.boats == 1 ? " boat" : " boats") + " of " + War.title(Faction.at(b.by)) + " out there. Whoever sinks them is paid " + (int) (90 * DnConfig.get().missions.pay) + " emeralds.", "", "", -1, false));
		Missions.cards(p, s.name() + ", the harbor", "Run by " + War.title(f) + ".", all, List.<String[]>of(new String[]{"A boat of your own, 70 emeralds", "dn act sea buy"}));
		return true;
	}

	public static void act(ServerPlayerEntity p, String what) {
		War war = War.get();
		Waters.Harbor h = war == null || !on() || !what.trim().equals("buy") ? null : here(war, p, 26);
		if (h == null) return;
		if (war.angryTo(war.owner(site(war, h.site())), p)) {
			p.sendMessage(Text.literal("\"Not to you.\""), true);
			return;
		}
		if (!war.world.shouldTickEntityAt(net.minecraft.util.math.BlockPos.ofFloored(berth(h)))) { // too far out for this machine just now, and nobody pays for nothing
			p.sendMessage(Text.literal("\"She is still being brought round. Go out on the pier and ask again.\""), true);
			return;
		}
		if (!Life.pay(p, Items.EMERALD, 70)) {
			p.sendMessage(Text.literal("\"Seventy emeralds. She is worth every one.\""), true);
			return;
		}
		launch(war, h, p);
		p.sendMessage(Text.literal("She lies at the pier. Fuel goes in with a can, holes are closed with scrap metal."), false);
	}

	/** Where a boat that has been bought lies. */
	private static Vec3d berth(Waters.Harbor h) {
		return new Vec3d(h.px(h.length() - 6, -4.4), DRAFT, h.pz(h.length() - 6, -4.4));
	}

	static VehicleEntity launch(War war, Waters.Harbor h, ServerPlayerEntity p) {
		VehicleEntity v = VehicleEntity.spawn(war.world, berth(h), Kind.PATROL, war.owner(site(war, h.site())), (float) Math.toDegrees(Math.atan2(-h.dx(), h.dz())));
		if (v != null) {
			v.ours = true;
			v.fuel(2400);
		}
		return v;
	}

	// ---------------------------------------------------------------- for the map, and for tests

	public static JsonArray map(War war, java.util.function.Predicate<WarMap.Site> knows) {
		JsonArray out = new JsonArray();
		Waters chart = on() ? Waters.get(war) : null;
		if (chart == null) return out;
		Set<Long> drawn = new HashSet<>();
		for (Ship x : war.save.sea.ships) {
			WarMap.Site a = site(war, x.from), b = x.to < 0 ? null : site(war, x.to);
			if (a == null || b == null || !knows.test(a) || !knows.test(b)) continue;
			Waters.Course c = way(chart, x);
			if (c == null) continue;
			JsonObject o = new JsonObject();
			if (drawn.add(Math.min(x.from, x.to) * 100000L + Math.max(x.from, x.to))) {
				JsonArray xy = new JsonArray();
				for (int i = 0; ; i = Math.min(c.x.length - 1, i + Math.max(1, c.x.length / 40))) {
					xy.add((int) c.x[i]);
					xy.add((int) c.z[i]);
					if (i == c.x.length - 1) break;
				}
				o.add("p", xy);
			}
			double[] at = at(chart, x);
			o.addProperty("sx", (int) at[0]);
			o.addProperty("sz", (int) at[1]);
			o.addProperty("t", x.load.name().toLowerCase(java.util.Locale.ROOT));
			out.add(o);
		}
		for (Ship.Blockade b : war.save.sea.blockades) if (knows.test(site(war, b.site)) && off(chart, b) != null) {
			JsonObject o = new JsonObject();
			o.addProperty("sx", (int) off(chart, b)[0]);
			o.addProperty("sz", (int) off(chart, b)[1]);
			o.addProperty("t", "blockade");
			out.add(o);
		}
		return out;
	}

	public static double slowest() {
		return slowest;
	}

	static Ship ship(War war, int id) {
		return war.save.sea.ships.stream().filter(q -> q.id == id).findFirst().orElse(null);
	}

	public static final List<String> WHAT = List.of("goto", "build", "ship", "go", "arrive", "sink", "blockade", "boat", "where");

	/** For whoever wants to see it now. */
	public static String run(War war, ServerPlayerEntity p, String what) {
		if (!on()) return "The sea is switched off in the settings.";
		Waters chart = Waters.wait(war);
		Waters.Harbor h = chart.harbors.values().stream().min(java.util.Comparator.comparingDouble(q -> Math.hypot(q.x() - p.getX(), q.z() - p.getZ()))).orElse(null);
		if (h == null) return "There is no city on a coast in this world.";
		Faction f = war.owner(site(war, h.site()));
		Ship mine = war.save.sea.ships.stream().filter(x -> x.from == h.site() || x.to == h.site()).min(java.util.Comparator.comparingInt(x -> x.seen != null ? 0 : x.from == h.site() ? 1 : 2)).orElse(null);
		switch (what) {
			case "where" -> {
				return chart.harbors.size() + " harbors, " + war.save.sea.ships.size() + " ships, " + war.save.sea.blockades.size() + " blockades. The nearest harbor is " + site(war, h.site()).name() + " at " + h.x() + ", " + h.z() + ".";
			}
			case "goto" -> {
				Waters.Harbor to = h;
				for (Waters.Harbor q : chart.harbors.values().stream().sorted(java.util.Comparator.comparingDouble(q -> Math.hypot(q.x() - p.getX(), q.z() - p.getZ()))).limit(12).toList()) if (next(war, chart, war.owner(site(war, q.site())), q.site(), -1) >= 0) {
					to = q;
					break;
				}
				p.networkHandler.requestTeleport(to.x() + 0.5, Waters.LEVEL + 2.2, to.z() + 0.5, Mc.yawTo(new Vec3d(0, 0, 0), new Vec3d(to.dx(), 0, to.dz())), 4);
				return "The harbor of " + site(war, to.site()).name() + ". It is being built around you.";
			}
			case "build" -> {
				Quay q = quay(war, h);
				if (!q.ready()) return "Not everything is loaded yet.";
				for (int i = war.save.sea.built.getOrDefault(h.site(), 0); i < Quay.PARTS; i++) q.build(i);
				war.save.sea.built.put(h.site(), Quay.PARTS);
				return "Built.";
			}
			case "ship" -> {
				for (Ship x : List.copyOf(war.save.sea.ships)) if (x.from == h.site() || x.to == h.site()) remove(war, x);
				Ship x = commission(war, h.site(), f);
				x.wait = 9999;
				show(war, chart, x);
				return "A ship lies at the pier.";
			}
			case "go" -> {
				if (mine == null || mine.state != Ship.State.LYING) return "There is no ship at the pier.";
				if (mine.to < 0) mine.to = next(war, chart, Faction.at(mine.faction), mine.from, -1);
				if (mine.to < 0) return "There is nowhere to go from here.";
				mine.wait = 0;
				return "It is leaving.";
			}
			case "arrive" -> {
				Waters.Course c = mine == null ? null : way(chart, mine);
				if (c == null || mine.state != Ship.State.SAILING) return "Nothing is on its way.";
				mine.s = Math.max(mine.s, c.length - 130);
				return "Almost there.";
			}
			case "sink" -> {
				if (mine == null || mine.seen == null) return "There is no ship to be seen.";
				hit(mine.seen, 9999, null, true);
				return "She is going down.";
			}
			case "blockade" -> {
				if (blocked(war, h.site()) != null) return "There is one already.";
				Faction by = f;
				for (Faction o : Faction.EVERY) if (War.rivals(o, f) && o != Faction.FORSAKEN) by = o;
				lay(war, h.site(), by);
				return "Boats of " + War.title(by) + " lie off " + site(war, h.site()).name() + ".";
			}
			case "boat" -> {
				launch(war, h, p);
				return "A boat lies at the pier.";
			}
			default -> {
				return "What? " + String.join(", ", WHAT);
			}
		}
	}
}
