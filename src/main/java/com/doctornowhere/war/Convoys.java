package com.doctornowhere.war;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.Creature;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.SoldierEntity.Role;
import com.doctornowhere.entity.VehicleEntity;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.network.Net;
import com.doctornowhere.survival.Scenes;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.WarMap.Road;
import com.doctornowhere.war.WarMap.Site;
import net.minecraft.entity.Entity;
import net.minecraft.item.Items;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import net.minecraft.world.TeleportTarget;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/** A seat in the back of a truck to somewhere you have already been. Most of them get there. */
public final class Convoys {
	private static final double SPEED = 0.52;
	private static final List<Ride> RIDES = new ArrayList<>();

	private Convoys() {}

	public static void clear() {
		RIDES.clear();
	}

	public static int running() {
		return RIDES.size();
	}

	public static final class Ride {
		final War war;
		final Site from, to;
		final List<double[]> path;
		VehicleEntity truck;
		int at, wait = 20 * 9, held, empty;
		double part;
		/** How many blocks before the end something happens, or 0, and what: 0 to 99, or -1 to leave it to chance. */
		public double trouble;
		public int plan = -1;
		boolean skipped, jumping, ambushed;
		List<SoldierEntity> raiders = new ArrayList<>();

		Ride(War war, Site from, Site to, List<double[]> path) {
			this.war = war;
			this.from = from;
			this.to = to;
			this.path = path;
		}

		public VehicleEntity truck() {
			return truck;
		}

		/** One tick of the truck, which runs along the road and nowhere else. @return false when it is over */
		boolean tick() {
			if (jumping) return true;
			ServerWorld w = war.world;
			if (truck == null || truck.isRemoved()) return false;
			List<ServerPlayerEntity> aboard = new ArrayList<>();
			for (Entity e : truck.getPassengerList()) if (e instanceof ServerPlayerEntity p) aboard.add(p);
			if (truck.kind().dead()) return false;
			if (wait > 0) {
				if (--wait % 20 == 0 && wait > 0 && wait <= 100) for (ServerPlayerEntity p : w.getPlayers()) if (p.squaredDistanceTo(truck) < 400) p.sendMessage(Text.literal(wait / 20 + (aboard.contains(p) ? "" : ". Right click the truck to get on.")), true);
				if (wait == 0 && aboard.isEmpty()) wait = 200;
				if (wait == 0) for (ServerPlayerEntity p : aboard) p.sendMessage(Text.literal("\"Hold on to something.\"").formatted(Formatting.GRAY, Formatting.ITALIC), false);
				return truck.age < 20 * 90;
			}
			if (aboard.isEmpty()) return ++empty < 20 * 20;
			empty = 0;
			if (held > 0) {
				raiders.removeIf(e -> !e.isAlive() || e.squaredDistanceTo(truck) > 60 * 60 || e.stance() == SoldierEntity.SURRENDER);
				if (--held == 0 || raiders.isEmpty() && held < 20 * 50) {
					held = 0;
					for (ServerPlayerEntity p : aboard) p.sendMessage(Text.literal("\"Drive! Drive!\"").formatted(Formatting.GRAY, Formatting.ITALIC), false);
				}
				return true;
			}
			int left = path.size() - 1 - at;
			if (!skipped && left > 130 && at > 45) { // the long middle of it goes by in the dark
				jump(aboard);
				return true;
			}
			if (!ambushed && trouble > 0 && left * 4 < trouble) ambush(aboard);
			part += SPEED / 4;
			while (part >= 1 && at < path.size() - 2) {
				part--;
				at++;
			}
			place(1);
			if (at >= path.size() - 2) {
				arrive(aboard);
				return false;
			}
			return true;
		}

		private void place(double ease) {
			double[] a = path.get(at), b = path.get(Math.min(path.size() - 1, at + 1));
			double x = MathHelper.lerp(part, a[0], b[0]), z = MathHelper.lerp(part, a[1], b[1]);
			double ground = 0;
			for (int i = -1; i <= 1; i++) { // the nose and the tail as well, so it does not hop
				double[] q = path.get(Math.max(0, Math.min(path.size() - 1, at + i)));
				ground += war.world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(q[0]), (int) Math.floor(q[1])) / 3.0;
			}
			double y = truck.age < 3 || Math.abs(truck.getY() - ground) > 8 ? ground : MathHelper.lerp(0.18, truck.getY(), ground);
			float yaw = (float) Math.toDegrees(Math.atan2(-(b[0] - a[0]), b[1] - a[1]));
			truck.setYaw(MathHelper.lerpAngleDegrees(ease >= 1 ? 0.2F : 1F, truck.getYaw(), yaw));
			truck.setPosition(x, y, z);
		}

		private void jump(List<ServerPlayerEntity> aboard) {
			skipped = jumping = true;
			for (ServerPlayerEntity p : aboard) {
				Net.effect(p, "blackout", 70);
				Net.sound(p, "engine_truck", p.getEyePos(), 0.7F, 0.8F);
				Scenes.text(p, "", new String[]{"You sleep a little. Nobody else does.", "Hours of road.", "The driver has been humming the same four notes since you left."}[p.getRandom().nextInt(3)], 60);
			}
			Roads.later(26, () -> {
				at = path.size() - 70;
				part = 0;
				double[] q = path.get(at);
				VehicleEntity old = truck;
				war.world.getChunk((int) Math.floor(q[0]) >> 4, (int) Math.floor(q[1]) >> 4); // so there is ground to stand on
				int y = war.world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(q[0]), (int) Math.floor(q[1]));
				truck = spawn(war, war.owner(from), new Vec3d(q[0], y, q[1]));
				if (truck == null) {
					truck = old;
					jumping = false;
					return;
				}
				place(0);
				for (ServerPlayerEntity p : aboard) {
					if (!p.isAlive() || p.isDisconnected()) continue;
					p.stopRiding();
					p.teleportTo(new TeleportTarget(war.world, Mc.pos(truck).add(0, 1, 0), Vec3d.ZERO, truck.getYaw(), 0F, TeleportTarget.NO_OP));
				}
				for (Entity e : List.copyOf(old.getPassengerList())) if (!(e instanceof ServerPlayerEntity)) e.discard();
				old.discard();
				Roads.later(4, () -> {
					for (ServerPlayerEntity p : aboard) if (p.isAlive() && p.getEntityWorld() == war.world) p.startRiding(truck);
					jumping = false;
				});
			});
		}

		private void ambush(List<ServerPlayerEntity> aboard) {
			ambushed = true;
			ServerWorld w = war.world;
			double[] q = path.get(Math.min(path.size() - 1, at + 5));
			Vec3d ahead = new Vec3d(q[0], w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(q[0]), (int) Math.floor(q[1])), q[1]);
			int k = plan >= 0 ? plan : w.getRandom().nextInt(100);
			if (k < 25) { // under the front wheel
				Blast.at(w, truck, Mc.pos(truck).add(0, 0.3, 0), 1.6F, false, false);
				for (Entity e : List.copyOf(truck.getPassengerList())) e.stopRiding();
				for (ServerPlayerEntity p : aboard) p.sendMessage(Text.literal("A mine. " + to.name() + " is up the road. You will have to walk.").formatted(Formatting.GRAY), false);
				VehicleEntity.hulk(w, Mc.pos(truck), VehicleEntity.Kind.HULK, truck.faction(), truck.getYaw(), 12);
				truck.discard();
				return;
			}
			if (k < 50 && w.isNight() && DnConfig.get().war.monstersOutsideTowns) { // it has been running beside you for a while
				for (ServerPlayerEntity p : aboard) p.sendMessage(Text.literal("\"Do not look back. It likes it when you look back.\"").formatted(Formatting.GRAY, Formatting.ITALIC), false);
				var spot = Mc.standNear(w, Mc.around(aboard.get(0), 180, 22), 2F);
				if (spot.isPresent()) HorrorDirector.get().spawn(aboard.get(0), w.getRandom().nextBoolean() ? Creature.THE_KENNEL : Creature.THE_MAW, spot.get(), WatcherEntity.Mode.HUNT, 20 * 40, true);
				return;
			}
			held = 20 * 75;
			for (int i = 0, n = 3 + Math.min(3, aboard.size()); i < n; i++) {
				double side = i % 2 == 0 ? 1 : -1;
				var spot = Mc.standNear(w, ahead.add(side * (4 + i), 0, side * 3), 2F);
				if (spot.isEmpty()) continue;
				SoldierEntity e = SoldierEntity.spawn(w, spot.get(), Faction.ALL[w.getRandom().nextInt(15)], Role.DESERTER, -1);
				if (e == null) continue;
				e.attacker = true;
				e.setTarget(aboard.get(i % aboard.size()));
				raiders.add(e);
				Roads.later(20 * 200, e::discard);
			}
			for (ServerPlayerEntity p : aboard) {
				p.sendMessage(Text.literal("\"Road is blocked! Everybody down!\"").formatted(Formatting.RED, Formatting.ITALIC), false);
				Net.sound(p, "gun_rifle", ahead.add(0, 1.5, 0), 3F, 1F);
			}
		}

		private void arrive(List<ServerPlayerEntity> aboard) {
			for (Entity e : List.copyOf(truck.getPassengerList())) e.stopRiding();
			for (ServerPlayerEntity p : aboard) {
				war.person(p).seen.add(to.id());
				p.sendMessage(Text.literal("The truck will not go through the gate. This is as far as it takes you.").formatted(Formatting.GRAY), false);
			}
			VehicleEntity t = truck;
			Roads.later(20 * 25, () -> {
				for (Entity e : List.copyOf(t.getPassengerList())) if (!(e instanceof ServerPlayerEntity)) e.discard();
				t.discard();
			});
		}
	}

	private static VehicleEntity spawn(War war, Faction f, Vec3d at) {
		VehicleEntity v = VehicleEntity.spawn(war.world, at, VehicleEntity.Kind.TRUCK, f, 0);
		if (v == null) return null;
		v.addCommandTag("dn_convoy");
		v.convoy = true;
		SoldierEntity d = SoldierEntity.spawn(war.world, at, f, Role.REGULAR, -1);
		if (d != null) {
			d.addCommandTag("dn_convoy");
			d.startRiding(v, true, false);
		}
		return v;
	}

	/** What a seat costs, in emeralds. */
	public static int price(War war, ServerPlayerEntity p, Site from, Site to) {
		int n = 3 + (int) (from.distance(to.x(), to.z()) / 260);
		return war.owner(from).id.equals(war.person(p).faction) ? Math.max(2, n / 2) : n;
	}

	private static boolean open(War war, ServerPlayerEntity p, Site from, Site to) {
		return to != null && to.id() != from.id() && war.person(p).seen.contains(to.id()) && !war.town(to).overrun && !war.battles.containsKey(to.id()) && !war.hostile(p, war.owner(to));
	}

	/** Where a truck from here would take somebody. */
	public static void ask(War war, ServerPlayerEntity p, SoldierEntity s) {
		Site from = war.map.near(s.getX(), s.getZ(), 40);
		if (from == null) return;
		List<Site> l = new ArrayList<>();
		for (int id : war.person(p).seen) if (open(war, p, from, war.map.byId(id))) l.add(war.map.byId(id));
		l.sort(java.util.Comparator.comparingDouble(t -> from.distance(t.x(), t.z())));
		if (l.isEmpty()) {
			Talk.open(p, s, "\"The trucks only go where you have been. Walk somewhere first, then we will talk.\"", List.<String[]>of(new String[]{"Leave", ""}));
			return;
		}
		List<String[]> o = new ArrayList<>();
		for (Site t : l.subList(0, Math.min(6, l.size()))) o.add(new String[]{t.name() + ", " + Math.round(from.distance(t.x(), t.z()) / 100) * 100 + " blocks: " + price(war, p, from, t) + " emeralds", "dn act convoy_to " + s.getId() + " " + t.id()});
		o.add(new String[]{"Leave", ""});
		Talk.open(p, s, "\"A seat in the back. Most of them get there.\"", o);
	}

	/** @return what went wrong, or null */
	public static String start(War war, ServerPlayerEntity p, SoldierEntity s, int town, boolean free) {
		Site from = war.map.near(s != null ? s.getX() : p.getX(), s != null ? s.getZ() : p.getZ(), 40), to = war.map.byId(town);
		if (from == null || !free && !open(war, p, from, to) || to == null) return "Nobody is driving there today.";
		if (war.battles.containsKey(from.id())) return "Nothing leaves while the town is under attack.";
		for (Ride r : RIDES) if (r.from == from && r.wait > 0) return "There is already a truck waiting outside.";
		List<double[]> path = path(war, from, to);
		if (path == null || path.size() < 12) return "The road there is gone.";
		if (!free && !com.doctornowhere.survival.Life.pay(p, Items.EMERALD, price(war, p, from, to))) return "You need " + price(war, p, from, to) + " emeralds.";
		double[] q = path.get(0);
		Ride r = new Ride(war, from, to, path);
		r.truck = spawn(war, war.owner(from), new Vec3d(q[0], war.world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(q[0]), (int) Math.floor(q[1])), q[1]));
		if (r.truck == null) return "The engine will not start.";
		r.place(0);
		boolean night = war.world.isNight();
		if (!war.truce() && war.world.getRandom().nextInt(100) < (night ? 60 : 38)) r.trouble = 90 + war.world.getRandom().nextInt(120);
		RIDES.add(r);
		p.startRiding(r.truck);
		for (ServerPlayerEntity o : war.world.getPlayers()) if (o.squaredDistanceTo(p) < 40 * 40) o.sendMessage(Text.literal("A truck to " + to.name() + " is leaving. There is room in the back.").formatted(Formatting.GOLD), false);
		return null;
	}

	/** The one that left last. */
	public static Ride last() {
		return RIDES.isEmpty() ? null : RIDES.get(RIDES.size() - 1);
	}

	public static Ride ride(VehicleEntity v) {
		for (Ride r : RIDES) if (r.truck == v) return r;
		return null;
	}

	static void tick(War war) {
		RIDES.removeIf(r -> {
			boolean on;
			try {
				on = r.tick();
			} catch (RuntimeException e) {
				com.doctornowhere.DoctorNowhereMod.LOGGER.warn("A truck ride went wrong and was called off", e);
				on = false;
			}
			if (!on && r.truck != null && !r.truck.isRemoved() && r.at < r.path.size() - 2) {
				for (Entity e : List.copyOf(r.truck.getPassengerList())) if (!(e instanceof ServerPlayerEntity)) e.discard();
				r.truck.discard();
			}
			return !on;
		});
	}

	/** The shortest way by road, as points four blocks apart, from one gate to the other. */
	static List<double[]> path(War war, Site from, Site to) {
		Map<Integer, Double> best = new HashMap<>();
		Map<Integer, Road> by = new HashMap<>();
		PriorityQueue<double[]> q = new PriorityQueue<>((a, b) -> Double.compare(a[1], b[1]));
		best.put(from.id(), 0.0);
		q.add(new double[]{from.id(), 0});
		while (!q.isEmpty()) {
			double[] n = q.poll();
			int id = (int) n[0];
			if (id == to.id()) break;
			if (n[1] > best.get(id)) continue;
			for (Road r : war.map.roads) {
				Site o = r.a().id() == id ? r.b() : r.b().id() == id ? r.a() : null;
				if (o == null) continue;
				double d = n[1] + r.length();
				if (d >= best.getOrDefault(o.id(), Double.MAX_VALUE)) continue;
				best.put(o.id(), d);
				by.put(o.id(), r);
				q.add(new double[]{o.id(), d});
			}
		}
		if (!by.containsKey(to.id())) return null;
		List<Road> roads = new ArrayList<>();
		for (int id = to.id(); id != from.id(); ) {
			Road r = by.get(id);
			roads.add(r);
			id = r.a().id() == id ? r.b().id() : r.a().id();
		}
		Collections.reverse(roads);
		List<double[]> all = new ArrayList<>();
		Site here = from;
		for (Road r : roads) {
			boolean along = r.a().id() == here.id();
			int n = Math.max(2, (int) (r.length() / 4));
			for (int i = 0; i < n; i++) all.add(r.at(along ? i / (double) n : 1 - i / (double) n));
			here = along ? r.b() : r.a();
		}
		all.removeIf(d -> from.distance(d[0], d[1]) < from.size().radius + 12 || to.distance(d[0], d[1]) < to.size().radius + 10);
		return all;
	}
}
