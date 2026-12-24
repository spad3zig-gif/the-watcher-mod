package com.doctornowhere.rail;

import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.VehicleEntity;
import com.doctornowhere.network.Net;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;

/** Five people and a handcar, when somebody can see them. Without them a line that has been cut stays cut. */
final class RepairCrew {
	private final War war;
	private final Rail rail;
	private final Faction side;
	private final boolean fromEnd;
	private double s, v;
	private VehicleEntity car;
	final List<SoldierEntity> people = new ArrayList<>();
	private boolean off;
	private int laid;

	RepairCrew(War war, Rail rail, Faction side, boolean fromEnd, double s) {
		this.war = war;
		this.rail = rail;
		this.side = side;
		this.fromEnd = fromEnd;
		this.s = s;
	}

	/** @return whether they are still at it */
	boolean tick(Rail.Break b) {
		people.removeIf(p -> !p.isAlive() || p.isRemoved());
		if (car == null || car.isRemoved()) {
			if (off) return false;
			double[] at = rail.line.at(s);
			car = VehicleEntity.spawn(war.world, new Vec3d(at[0], at[1], at[2]), VehicleEntity.Kind.HANDCAR, side, 0);
			if (car == null) return false;
			car.onRails = true;
			for (int i = 0; i < 5; i++) {
				SoldierEntity m = SoldierEntity.spawn(war.world, new Vec3d(at[0], at[1] + 1, at[2]), side, i < 2 ? SoldierEntity.Role.REGULAR : SoldierEntity.Role.MILITIA, -3);
				if (m == null) continue;
				people.add(m);
				if (i < 4) m.startRiding(car);
			}
		}
		if (people.isEmpty()) {
			car.discard();
			return false;
		}
		int c = rail.cell(b.at) + (fromEnd ? b.rails - 1 : 0);
		double stop = rail.line.arc(c) + (fromEnd ? 5 : -5), left = Math.abs(stop - s);
		if (!off) {
			v = Math.min(0.26, Math.min(v + 0.004, 0.02 + left * 0.03));
			s += Math.signum(stop - s) * Math.min(v, left);
			place(stop > s ? 1 : -1);
			if (left > 0.6) return true;
			off = true;
			for (SoldierEntity p : people) p.stopRiding();
		}
		place(fromEnd ? -1 : 1);
		if (car.age % 20 != 0) return true;
		// two stand guard and look outwards, the others work
		BlockPos at = rail.line.rail(c);
		int[] t = rail.line.step(c);
		int hands = 0;
		for (int i = 0; i < people.size(); i++) {
			SoldierEntity p = people.get(i);
			boolean guard = p.role() == SoldierEntity.Role.REGULAR;
			Vec3d to = Vec3d.ofBottomCenter(at).add(guard ? -t[1] * (i == 0 ? 5 : -5) : (i % 2 == 0 ? -1.4 : 1.4) * -t[1], 0, guard ? t[0] * (i == 0 ? 5 : -5) : (i % 2 == 0 ? -1.4 : 1.4) * t[0]);
			p.station(to, 1);
			if (guard || p.squaredDistanceTo(to) > 16 || p.getTarget() != null) continue;
			hands++;
			p.getLookControl().lookAt(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
			p.swingHand(Hand.MAIN_HAND);
		}
		if (hands > 0) for (ServerPlayerEntity p : war.world.getPlayers()) if (p.squaredDistanceTo(Vec3d.ofCenter(at)) < 40 * 40) Net.sound(p, "minecraft:block.anvil.place", Vec3d.ofCenter(at), 0.5F, 1.2F + war.world.getRandom().nextFloat() * 0.3F);
		rail.crew -= hands * 0.5;
		laid++;
		return true;
	}

	private void place(int way) {
		Rails.put(rail.line, car, s, 0.55, way);
	}

	void go() {
		if (car != null) car.discard();
		for (SoldierEntity p : people) {
			p.stopRiding();
			WarMap.Site t = war.map.nearest(p.getX(), p.getZ());
			if (Mc.watched(war.world, Mc.pos(p)) && t != null) {
				p.station(null, 1);
				p.orders = new Vec3d(t.x(), p.getY(), t.z());
				com.doctornowhere.war.Roads.later(20 * 40, p::discard);
			} else p.discard();
		}
		people.clear();
	}
}
