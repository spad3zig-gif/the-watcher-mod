package com.watcherbattles;

import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.VehicleEntity;
import com.doctornowhere.item.GunItem;
import com.doctornowhere.item.ModItems;
import com.doctornowhere.survival.Scenes;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.Roads;
import com.doctornowhere.war.War;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;

/** Players being taken to the line with everybody else: in the back of a truck, with soldiers running beside it. */
final class Convoy {
	private static final int DRIVE = 150, LENGTH = 196;

	private final Fight fight;
	private final Fight.Side side;
	private final Faction army;
	private final List<ServerPlayerEntity> aboard;
	private final List<VehicleEntity> trucks = new ArrayList<>();
	private final List<SoldierEntity> escort = new ArrayList<>();
	private final Trench t;
	/** Which way the field is, how far out the track is, and where along it they start and stop. */
	private double toward, track, start, stop;
	private boolean done;

	Convoy(Fight fight, Fight.Side side, List<ServerPlayerEntity> aboard) {
		this.fight = fight;
		this.side = side;
		this.aboard = aboard;
		army = side == Fight.Side.ATTACK ? fight.them : fight.us;
		t = fight.plan != null && fight.plan.leads() ? fight.plan.trench() : null;
	}

	private double along(double tick) {
		double f = MathHelper.clamp(tick / DRIVE, 0, 1);
		return start + (stop - start) * (f < 0.85 ? f : 0.85 + (f - 0.85) * (1 - (f - 0.85) / 0.3)); // brakes at the end
	}

	private Vec3d p(double s, double d, double h) {
		return t.at(s, d).add(0, h, 0);
	}

	/** @param n ticks since they set off @return whether they are still on their way */
	boolean tick(int n) {
		if (done) return false;
		if (n == 1) leave();
		if (t != null) {
			for (int i = 0; i < trucks.size(); i++) move(trucks.get(i), n, i);
			if (n % 5 == 0) for (int i = 0; i < escort.size(); i++) if (escort.get(i).isAlive()) Squad.order(escort.get(i), beside(i, n + 8), 1.4);
		}
		if (n < LENGTH - 14) return true;
		if (n == LENGTH - 14) { // while it is dark
			for (int i = 0; i < aboard.size(); i++) if (aboard.get(i).isAlive() && t != null) fight.toLine(aboard.get(i), i);
			drop();
			return true;
		}
		done = n >= LENGTH;
		return !done;
	}

	private Vec3d beside(int i, double n) {
		double dir = Math.signum(stop - start);
		return t.at(along(n) - dir * (1 + i / 2 * 2.6), track + (i % 2 == 0 ? 3 : -3));
	}

	/** How bumpy the track is on that side. */
	private double rough(double from, double to) {
		double sum = 0, last = t.at(from, track).y;
		for (int i = 1; i <= 26; i++) {
			Vec3d v = t.at(MathHelper.lerp(i / 26.0, from, to), track);
			sum += Math.abs(v.y - last) > 1.1 ? 5 : Math.abs(v.y - last);
			if (!fight.w.getFluidState(net.minecraft.util.math.BlockPos.ofFloored(v).down()).isEmpty()) sum += 8;
			last = v.y;
		}
		return sum;
	}

	private void leave() {
		for (ServerPlayerEntity p : aboard) equip(p);
		if (t == null) {
			for (ServerPlayerEntity p : aboard) onFoot(p);
			return;
		}
		toward = side == Fight.Side.ATTACK ? -1 : 1;
		track = side == Fight.Side.ATTACK ? fight.plan.home() + Trench.TRACK : -Trench.TRACK;
		double way = rough(32, 6) <= rough(-32, -6) ? 1 : -1;
		start = way * 32;
		stop = way * 6;
		int n = (aboard.size() + 4) / 5 + 1; // the last one only has a driver
		for (int i = 0; i < n; i++) {
			VehicleEntity v = VehicleEntity.spawn(fight.w, t.at(start + way * 9 * i, track), VehicleEntity.Kind.TRUCK, army, 0);
			if (v == null) continue;
			v.convoy = true;
			v.addCommandTag("dn_convoy"); // so that The Watcher clears it away if the world is closed now
			trucks.add(v);
			move(v, 0, i);
			SoldierEntity d = SoldierEntity.spawn(fight.w, Mc.pos(v), army, SoldierEntity.Role.REGULAR, -1);
			if (d != null) {
				d.addCommandTag("dn_convoy");
				d.startRiding(v, true, false);
			}
		}
		escort.addAll(fight.plan.escort(side == Fight.Side.ATTACK));
		for (int i = 0; i < escort.size(); i++) {
			SoldierEntity s = escort.get(i);
			Vec3d at = beside(i, 0);
			s.stopRiding();
			s.setSneaking(false);
			s.getNavigation().stop();
			s.refreshPositionAndAngles(at.x, at.y, at.z, s.getYaw(), 0);
		}
		for (int i = 0; i < aboard.size(); i++) {
			ServerPlayerEntity p = aboard.get(i);
			p.stopRiding();
			if (trucks.isEmpty()) continue;
			VehicleEntity v = trucks.get(Math.min(trucks.size() - 1, i / 5));
			p.networkHandler.requestTeleport(v.getX(), v.getY() + 1, v.getZ(), v.getYaw(), 0);
			p.startRiding(v, true, false);
			film(p);
		}
	}

	private void move(VehicleEntity v, double n, int place) {
		double way = Math.signum(start), s = along(n) + way * 9 * place;
		Vec3d at = t.at(s, track), a = t.at(s + way * 1.6, track), c = t.at(s - way * 1.6, track);
		double x = site(s, 0), z = site(s, 1), ground = (at.y + a.y + c.y) / 3; // the nose and the tail as well, so that it does not hop
		double y = n <= 1 || Math.abs(v.getY() - ground) > 6 ? ground : MathHelper.lerp(0.2, v.getY(), ground);
		float yaw = (float) Math.toDegrees(Math.atan2(-(site(s - way, 0) - x), site(s - way, 1) - z));
		v.setYaw(n <= 1 ? yaw : MathHelper.lerpAngleDegrees(0.3F, v.getYaw(), yaw));
		v.setPosition(x, y, z);
	}

	/** Not rounded to blocks: it has to roll, not to jump. */
	private double site(double s, int axis) {
		double a = t.from + s / t.front, q = t.front + track;
		return axis == 0 ? fight.site.x() + 0.5 + Math.cos(a) * q : fight.site.z() + 0.5 + Math.sin(a) * q;
	}

	private void film(ServerPlayerEntity p) {
		Scenes.Film f = new Scenes.Film();
		double dir = Math.signum(stop - start), line = side == Fight.Side.ATTACK ? fight.plan.home() : 0;
		// they come past
		double by = along(58);
		int[] when = {0, 30, 62};
		for (int k : when) shot(f, k, p(by + dir * 5, track + toward * 4.6, 1.7 + k * 0.006), p(along(k), track, 1.3));
		// over the driver's shoulder
		for (int k : new int[]{63, 96, 128}) shot(f, k, p(along(k) - dir * 7.5, track - toward * 3.2, 4.4), p(along(k) + dir * 7, track + toward * 2.5, 1));
		// and what is waiting for them
		shot(f, 129, p(stop * 0.6, line - toward * 8, 4), p(0, line + toward * 22, 1));
		shot(f, 160, p(stop * 0.4, line - toward * 6, 3.3), p(0, line + toward * 22, 1));
		shot(f, LENGTH, p(stop * 0.2, line - toward * 3.5, 2.7), p(0, line + toward * 20, 1.4));
		f.say(8, 60, War.title(army), "You are going in with them").say(68, 126, side == Fight.Side.ATTACK ? "Take " + fight.site.name() : "Hold " + fight.site.name(), "They patched you up and gave you what they had")
				.say(134, LENGTH - 6, side == Fight.Side.ATTACK ? "Wait for the whistle" : "Keep your head down", "The shelling starts first").sound(2, "engine_truck").sound(34, "engine_truck").sound(66, "engine_truck").sound(98, "engine_truck").sound(130, "blast_far").sound(158, "blast_far").play(p);
	}

	private void shot(Scenes.Film f, int tick, Vec3d at, Vec3d look) {
		at = Trench.eye(fight.w, at, look);
		f.at(tick, at.x, at.y, at.z, look.x, look.y, look.z);
	}

	/** Where the ground is no good for trenches: a turn round them and the people they are with. */
	private void onFoot(ServerPlayerEntity p) {
		fight.toLine(p, aboard.indexOf(p));
		Roads.later(3, () -> {
			double x = p.getX(), y = p.getY(), z = p.getZ();
			Scenes.Film f = new Scenes.Film();
			for (int i = 0; i <= 4; i++) shot(f, i * 45, new Vec3d(x + Math.cos(i * 0.4) * 5.5, y + 2.6 + i * 0.3, z + Math.sin(i * 0.4) * 5.5), new Vec3d(x, y + 1.4, z));
			f.say(10, 84, War.title(army), "You are going in with them").say(94, 174, "Hold " + fight.site.name(), "They patched you up and gave you what they had").sound(2, "drone").play(p);
		});
	}

	/** Enough to be of use. Nobody is sent up there with empty hands. */
	private void equip(ServerPlayerEntity p) {
		GunItem.Kind gun = null;
		for (int i = 0; i < p.getInventory().size() && gun == null; i++) for (GunItem.Kind k : GunItem.Kind.values()) if (p.getInventory().getStack(i).isOf(ModItems.gun(k))) gun = k;
		if (gun == null) give(p, new ItemStack(ModItems.gun(gun = GunItem.Kind.RIFLE)));
		if (gun.magazine() != null) give(p, new ItemStack(gun.magazine(), gun == GunItem.Kind.MACHINE_GUN ? 1 : 3)); // full ones
		else give(p, new ItemStack(gun.ammo(), Math.min(gun.ammo().getMaxCount(), 24)));
		give(p, new ItemStack(ModItems.BANDAGE, 2));
		give(p, Kit.stack(1));
	}

	static void give(ServerPlayerEntity p, ItemStack s) {
		if (!p.giveItemStack(s) && !s.isEmpty()) p.dropItem(s, false);
	}

	/** Everybody out. */
	void drop() {
		if (fight.plan != null) fight.plan.dismiss(escort);
		escort.clear();
		for (VehicleEntity v : trucks) {
			for (Entity e : List.copyOf(v.getPassengerList())) if (e instanceof ServerPlayerEntity) e.stopRiding();
			Roads.later(20 * 25, () -> {
				List.copyOf(v.getPassengerList()).forEach(e -> {
					if (!(e instanceof ServerPlayerEntity)) e.discard();
				});
				v.discard();
			});
		}
		trucks.clear();
	}
}
