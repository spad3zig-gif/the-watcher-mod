package com.doctornowhere.campaign;

import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Faction;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Some squads of one side, standing on the ground. Each person here is on loan from the records and goes back into them. */
public final class Detachment {
	/** One squad: where it is, which way it faces, and who of it is here. */
	static final class Body {
		final Army army;
		final Squad squad;
		final Map<Integer, SoldierEntity> men = new LinkedHashMap<>();
		double x, z, face;
		Formation formation;
		/** Every man for himself, for as long as somebody is right on top of them. */
		int loose, running, late;
		/** Who has found something to be behind, and where. */
		final Map<Integer, Vec3d> behind = new java.util.HashMap<>();
		long looked = -1000;

		Body(Army army, Squad squad) {
			this.army = army;
			this.squad = squad;
			formation = squad.formation;
		}

		boolean fighting() {
			for (SoldierEntity s : men.values()) if (s.getTarget() != null) return true;
			return false;
		}
	}

	final Campaign c;
	final List<Body> bodies = new ArrayList<>();
	private final ServerWorld w;
	/** The army on the road, or null when this is one side of a battle. */
	private final Army marching;
	private int age;

	Detachment(Campaign c, Army marching) {
		this.c = c;
		this.marching = marching;
		w = c.world;
	}

	public int alive() {
		int n = 0;
		for (Body b : bodies) n += b.men.size();
		return n;
	}

	// ---------------------------------------------------------------- out of the records, and back

	/** @return how many of them there was room for on the ground, or 0 when nobody could stand there */
	int show(Army a, Squad q, double x, double z, double face, int most) {
		if (q.shown || q.men.fit() == 0 || q.men.fit() > most) return 0;
		int y = c.ground(x, z);
		if (y == Integer.MIN_VALUE) return 0;
		Body b = new Body(a, q);
		b.x = x;
		b.z = z;
		b.face = face;
		int n = q.men.fit(), k = 0;
		long lead = q.leader();
		for (int i = 0; i < q.size(); i++) {
			long t = q.men.get(i);
			if (Trooper.wound(t) != 0) continue;
			int slot = t == lead ? 0 : ++k;
			SoldierEntity s = stand(b, t, place(b, Math.min(slot, n - 1), n), t == lead);
			if (s != null) b.men.put(Trooper.id(t), s);
		}
		if (b.men.isEmpty()) return 0;
		q.shown = true;
		bodies.add(b);
		return b.men.size();
	}

	private SoldierEntity stand(Body b, long t, Vec3d at, boolean leads) {
		if (at == null) return null;
		Vec3d spot = Mc.standNear(w, at, 2F).filter(v -> Math.abs(v.y - at.y) <= 5).orElse(null);
		if (spot == null) { // something is in the way just there: beside the others, then
			int y = c.ground(b.x, b.z);
			spot = y == Integer.MIN_VALUE ? null : Mc.standNear(w, new Vec3d(b.x, y, b.z), 5F).orElse(null);
		}
		if (spot == null) return null;
		SoldierEntity s = SoldierEntity.spawn(w, spot, Faction.at(b.army.faction), Trooper.ROLES[Trooper.role(t)], SoldierEntity.CAMPAIGN);
		if (s == null) return null;
		s.army = b.army.id;
		s.trooper = Trooper.id(t);
		s.look((int) (t >>> 54) & 63); // the same face every time
		Veterans.Known known = c.people.of(Trooper.id(t));
		int g = Trooper.gear(t);
		s.outfit(g < 2 ? 0 : g < 4 ? 1 : g < 6 ? 2 : 3, known != null || Trooper.rank(t) == 3 && Trooper.xp(t) >= 240);
		s.setYaw((float) Math.toDegrees(b.face) - 90);
		if (leads) name(b, s, t);
		else if (known != null && c.settings().showFormations) {
			s.setCustomName(Text.literal(known.title()).styled(x -> x.withColor(0xD8C48A)));
			s.setCustomNameVisible(false); // only for whoever looks at them
		}
		return s;
	}

	private void name(Body b, SoldierEntity s, long t) {
		if (!c.settings().showFormations) return;
		s.setCustomName(Text.literal(Trooper.RANKS[Math.max(3, Trooper.rank(t))] + " " + Trooper.name(t) + ", " + b.formation.title).styled(x -> x.withColor(Campaign.bright(com.doctornowhere.war.War.color(Faction.at(b.army.faction))))));
		s.setCustomNameVisible(true);
	}

	/** Back into the records, as they are now. */
	void hide(Body b) {
		for (Map.Entry<Integer, SoldierEntity> e : b.men.entrySet()) {
			SoldierEntity s = e.getValue();
			if (s.isRemoved() || !s.isAlive()) continue;
			Squad q = b.army.with(e.getKey());
			if (q != null) {
				int i = q.men.find(e.getKey());
				if (s.stance() == SoldierEntity.SURRENDER) { // they have him now
					q.men.remove(i);
					b.army.lost++;
					Engagement e2 = c.fight(b.army.engagement);
					if (e2 != null) (e2.a.armies.contains(b.army.id) ? e2.a : e2.b).captured++;
				} else q.men.set(i, Trooper.wound(q.men.get(i), s.stance() == SoldierEntity.DOWN ? 3 : s.getHealth() < s.getMaxHealth() * 0.35F ? 2 : 0));
			}
			s.army = -1; // so that nothing that happens to it now counts
			s.stopRiding();
			s.discard();
		}
		b.men.clear();
		b.squad.shown = false;
		bodies.remove(b);
	}

	void leave() {
		for (Body b : List.copyOf(bodies)) hide(b);
		if (ride != null) {
			wheels();
			if (ride != null) ride.discard();
			ride = null;
		}
	}

	/** Forgets whoever has fallen, and squads with nobody left in them. */
	void count() {
		for (Body b : List.copyOf(bodies)) {
			b.men.values().removeIf(s -> !s.isAlive() || s.isRemoved());
			if (b.men.isEmpty()) {
				b.squad.shown = false;
				bodies.remove(b);
			}
		}
	}

	// ---------------------------------------------------------------- where everybody stands

	private Vec3d place(Body b, int i, int n) {
		double[] o = b.formation.place(i, n);
		double fx = Math.cos(b.face), fz = Math.sin(b.face), x = b.x - fz * o[0] + fx * o[1], z = b.z + fx * o[0] + fz * o[1];
		int y = c.ground(x, z);
		return y == Integer.MIN_VALUE ? null : new Vec3d(Math.floor(x) + 0.5, y, Math.floor(z) + 0.5);
	}

	/** Sends everybody to their place. @return the share of them who are already there */
	double form(Body b, double pace, boolean low) {
		if (b.formation != b.squad.formation && b.running == 0) {
			b.formation = b.squad.formation;
			for (Map.Entry<Integer, SoldierEntity> e : b.men.entrySet()) if (e.getValue().hasCustomName()) {
				int i = b.squad.men.find(e.getKey());
				if (i >= 0) name(b, e.getValue(), b.squad.men.get(i));
			}
		}
		int n = b.men.size(), i = 0, there = 0, able = 0;
		boolean hide = low && c.settings().landMatters && c.load.level() < 3;
		if (!hide) b.behind.clear();
		else if (w.getTime() - b.looked > 120) { // now and then, and not all of them in the same tick
			b.looked = w.getTime() + w.getRandom().nextInt(20);
			b.behind.clear();
			int k = 0;
			for (Integer id : b.men.keySet()) {
				Vec3d slot = place(b, k++, n), v = slot == null ? null : Land.cover(c, slot, b.face);
				if (v != null && b.behind.values().stream().noneMatch(o -> o.squaredDistanceTo(v) < 0.9)) b.behind.put(id, v);
			}
		}
		if (b.loose > 0) b.loose--;
		for (Map.Entry<Integer, SoldierEntity> e : b.men.entrySet()) {
			SoldierEntity s = e.getValue();
			Vec3d at = place(b, i++, n);
			if (b.behind.containsKey(e.getKey())) at = b.behind.get(e.getKey());
			if (at == null || s.stance() == SoldierEntity.DOWN || s.stance() == SoldierEntity.SURRENDER) continue;
			able++;
			double d = Math.hypot(s.getX() - at.x, s.getZ() - at.z);
			if (d < 3) there++;
			if (b.loose > 0) {
				s.station(null, 1);
				s.setSneaking(false);
				continue;
			}
			s.setSneaking(low && d < 3);
			s.station(at, d > 9 ? pace * 1.25 : pace);
		}
		return able == 0 ? 1 : there / (double) able;
	}

	/** How many of them are behind something just now. */
	int hidden() {
		int n = 0;
		for (Body b : bodies) for (Map.Entry<Integer, Vec3d> e : b.behind.entrySet()) if (b.men.get(e.getKey()) != null && b.men.get(e.getKey()).squaredDistanceTo(e.getValue()) < 2.5) n++;
		return n;
	}

	// ---------------------------------------------------------------- on the road

	/** The part of an army that a player beside the road can see. */
	static Detachment onTheRoad(Campaign c, Army a) {
		Detachment d = new Detachment(c, a);
		if (a.order == Army.Order.REST) d.pitch();
		else d.up();
		return d.bodies.isEmpty() ? null : d;
	}

	/** The tank or truck at the end of the column. */
	private com.doctornowhere.entity.VehicleEntity ride;

	private void wheels() {
		if (ride == null || !ride.isRemoved()) return;
		var burnt = ride;
		ride = null;
		if (burnt.health() <= 0) {
			Wheels.lost(c, marching, burnt.kind() == com.doctornowhere.entity.VehicleEntity.Kind.TANK);
			if (marching.cargo != null) com.doctornowhere.war.Roads.later(1, () -> Supply.spilled(c, marching, Mc.pos(burnt), true));
		}
	}

	/** As many squads as there is room for, one behind the other. Those whose bit of road is not there yet come later. */
	private void up() {
		int room = Math.min(c.room() - c.active() + (marching.seen == this ? alive() : 0), Math.max(10, c.room() / 2)) - alive();
		for (Squad q : marching.squads) {
			if (room < 8 || bodies.size() >= 6) return;
			if (q.shown) continue;
			double[] p = c.at(marching, marching.travelled - 5 - bodies.size() * 13);
			q.formation = Formation.COLUMN;
			int k = show(marching, q, p[0], p[1], p[2], room);
			if (k == 0) return;
			room -= k;
		}
	}

	/** Round their fires, wherever they have stopped for the night. */
	private void pitch() {
		int room = Math.min(c.room() - c.active() + (marching.seen == this ? alive() : 0), Math.max(10, c.room() / 2)) - alive();
		for (Squad q : marching.squads) {
			if (room < 8 || bodies.size() >= 6) return;
			if (q.shown) continue;
			int i = bodies.size();
			double a = i * 1.05 + marching.id, far = 9 + i % 2 * 5;
			q.formation = Formation.RESERVE;
			int k = show(marching, q, marching.x + Math.cos(a) * far, marching.z + Math.sin(a) * far, a + Math.PI, room);
			if (k == 0) return;
			room -= k;
		}
	}

	private void follow() {
		wheels();
		double[] p = c.at(marching, marching.travelled - 12 - bodies.size() * 13);
		if (ride == null && !bodies.isEmpty() && marching.tanks + marching.trucks > 0 && (marching.cargo != null || c.settings().vehiclesPerSide > 0 && c.load.level() < 3)) {
			Vec3d at = Wheels.room(c, p[0], p[1]);
			if (at != null) ride = Wheels.spawn(c, marching, marching.tanks > 0, at, p[2], false);
		}
		if (ride == null) return;
		int y = c.ground(p[0], p[1]);
		ride.orders = y == Integer.MIN_VALUE || Math.hypot(ride.getX() - p[0], ride.getZ() - p[1]) < 7 ? null : new Vec3d(p[0], y, p[1]);
	}

	// ---------------------------------------------------------------- beside a player

	private String told = "follow";
	private double tx, tz, facing;

	static Detachment beside(Campaign c, Army a, ServerPlayerEntity p) {
		Detachment d = new Detachment(c, a);
		int room = Math.max(4, c.room() - c.active());
		double yaw = Math.toRadians(p.getYaw() + 90);
		for (int i = 0; i < a.squads.size() && room > 0; i++) {
			Squad q = a.squads.get(i);
			q.formation = Formation.SKIRMISH;
			room -= d.show(a, q, p.getX() - Math.cos(yaw) * (6 + i * 5), p.getZ() - Math.sin(yaw) * (6 + i * 5), yaw, room);
		}
		return d.bodies.isEmpty() ? null : d;
	}

	/** follow, hold here, attack where the player is looking, or back away from there. */
	void order(String what, ServerPlayerEntity p) {
		told = what;
		facing = Math.toRadians(p.getYaw() + 90);
		double far = what.equals("attack") ? 42 : what.equals("back") ? -30 : 0;
		Vec3d at = Mc.pos(p);
		if (what.equals("attack")) {
			var hit = p.raycast(90, 1F, false);
			double d = Math.hypot(hit.getPos().x - at.x, hit.getPos().z - at.z);
			if (hit.getType() != net.minecraft.util.hit.HitResult.Type.MISS && d > 8) far = d;
		}
		tx = at.x + Math.cos(facing) * far;
		tz = at.z + Math.sin(facing) * far;
		for (Body b : bodies) b.loose = 0;
	}

	private void serve() {
		ServerPlayerEntity p = w.getPlayerByUuid(java.util.UUID.fromString(marching.player)) instanceof ServerPlayerEntity o && o.isAlive() ? o : null;
		if (p != null) {
			marching.x = p.getX();
			marching.z = p.getZ();
		}
		if (told.equals("follow") && p != null) {
			tx = p.getX();
			tz = p.getZ();
			facing = Math.toRadians(p.getYaw() + 90);
		}
		int every = c.load.every(c.settings().aiInterval);
		double fx = Math.cos(facing), fz = Math.sin(facing);
		for (int i = 0; i < bodies.size(); i++) {
			if ((age + i * 3) % every != 0) continue;
			Body b = bodies.get(i);
			boolean fighting = b.fighting();
			if (fighting && !told.equals("back") && b.formation != Formation.LINE) b.loose = Math.max(b.loose, told.equals("attack") ? 6 : 2);
			double right = (i % 2 == 0 ? 1 : -1) * ((i + 1) / 2) * Math.max(8, b.formation.width(b.men.size())), back = told.equals("follow") ? 4.5 : 0;
			b.x = tx - fx * back - fz * right;
			b.z = tz - fz * back + fx * right;
			b.face = facing;
			form(b, told.equals("hold") ? 1.1 : 1.4, told.equals("hold") && fighting);
		}
	}

	public void tick() {
		if (marching == null) return;
		if (marching.order == Army.Order.SERVE) {
			if (++age % 20 == 0) count();
			serve();
			return;
		}
		age++;
		int every = c.load.every(c.settings().aiInterval);
		if (marching.order == Army.Order.REST) {
			if (age % 20 == 0) count();
			if (age % 60 == 0) pitch();
			for (int i = 0; i < bodies.size(); i++) if ((age + i * 7) % (every * 4) == 0) {
				Body b = bodies.get(i);
				if (b.fighting()) b.loose = Math.max(b.loose, 3);
				form(b, 0.9, false);
			}
			if (age % 30 == 0) {
				int y = c.ground(marching.x, marching.z);
				if (y != Integer.MIN_VALUE) w.spawnParticles(net.minecraft.particle.ParticleTypes.CAMPFIRE_COSY_SMOKE, marching.x, y + 0.3, marching.z, 2, 0.2, 0.1, 0.2, 0.01);
			}
			return;
		}
		if (age % 20 == 0) count();
		if (age % 40 == 0) up();
		if (age % 20 == 11) follow();
		for (int i = 0; i < bodies.size(); i++) {
			if ((age + i * 3) % every != 0) continue;
			Body b = bodies.get(i);
			if (b.fighting()) b.loose = Math.max(b.loose, 5);
			double[] p = c.at(marching, marching.travelled + c.pace(marching) * (age % 20) / 20.0 - 5 - i * 13);
			b.x = p[0];
			b.z = p[1];
			b.face = p[2];
			form(b, 1.05 * c.settings().marchSpeed, false);
		}
	}
}
