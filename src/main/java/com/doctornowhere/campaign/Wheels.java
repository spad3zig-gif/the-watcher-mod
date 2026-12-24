package com.doctornowhere.campaign;

import com.doctornowhere.entity.VehicleEntity;
import com.doctornowhere.war.Faction;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.Random;

/** Tanks and gun trucks: who has them, how many, and where they can stand. */
final class Wheels {
	private Wheels() {}

	private static boolean armored(Faction f) {
		return switch (f.look()) {
			case COLLECTORS, NINTH_DIVISION, IRONMOUTH_UNION, HOLLOW_CROWN, VESPER_INSTITUTE, SALT_REPUBLIC, GLASS_EYE -> true;
			default -> false;
		};
	}

	static boolean motored(Faction f) {
		return switch (f.look()) {
			case FORSAKEN, HEARTHLESS, ALDER_RANGERS -> false;
			default -> true;
		};
	}

	/** As many as an army of this size would like to have. */
	static int tanks(Campaign c, Army a) {
		int n = a.size();
		return !armored(Faction.at(a.faction)) || n < 80 ? 0 : Math.min(8, Math.max(1, n / 140 + c.realm(a.faction).level(Realm.Tech.INDUSTRY) / 3));
	}

	static int trucks(Campaign c, Army a) {
		int n = a.size();
		return !motored(Faction.at(a.faction)) || n < 40 ? 0 : Math.min(8, Math.max(1, n / 90));
	}

	static int choppers(Campaign c, Army a) {
		boolean fly = switch (Faction.at(a.faction).look()) {
			case COLLECTORS, NINTH_DIVISION, FREE_CAMPS, GLASS_EYE, VESPER_INSTITUTE, SALT_REPUBLIC -> true;
			default -> false;
		};
		int k = c.realm(a.faction).level(Realm.Tech.INDUSTRY);
		return !fly || a.size() < 110 || k < 1 ? 0 : k < 4 ? 1 : 2;
	}

	/** New ones come from the towns, and cost what they cost. */
	static void replace(Campaign c, Army a, Realm r, Random random) {
		if (random.nextInt(3) > 0) return;
		if (a.tanks < tanks(c, a) && r.treasury > 40) {
			a.tanks++;
			r.treasury -= 24;
		} else if (a.trucks < trucks(c, a) && r.treasury > 15) {
			a.trucks++;
			r.treasury -= 9;
		} else if (a.choppers < choppers(c, a) && r.treasury > 70) {
			a.choppers++;
			r.treasury -= 45;
		}
	}

	static double worth(int tanks, int trucks) {
		return tanks * 9 + trucks * 4;
	}

	/** @return where one could stand near here, level and dry, or null */
	static Vec3d room(Campaign c, double x, double z) {
		ServerWorld w = c.world;
		for (int k = 0; k < 9; k++) {
			double px = x + (k % 3 - 1) * (k > 0 ? 5 : 0), pz = z + (k / 3 - 1) * (k > 0 ? 5 : 0);
			int lo = 999, hi = -999;
			boolean dry = true;
			for (int a = -2; a <= 2 && dry; a += 2) for (int b = -2; b <= 2; b += 2) {
				int y = c.ground(px + a, pz + b);
				if (y == Integer.MIN_VALUE || !w.getFluidState(BlockPos.ofFloored(px + a, y - 1, pz + b)).isEmpty() || !w.getFluidState(BlockPos.ofFloored(px + a, y, pz + b)).isEmpty()) {
					dry = false;
					break;
				}
				lo = Math.min(lo, y);
				hi = Math.max(hi, y);
			}
			if (dry && hi - lo <= 2) return new Vec3d(px, hi + 0.1, pz);
		}
		return null;
	}

	static VehicleEntity spawn(Campaign c, Army a, boolean tank, Vec3d at, double face, boolean attacker) {
		VehicleEntity v = VehicleEntity.spawn(c.world, at, tank ? VehicleEntity.Kind.TANK : VehicleEntity.Kind.GUN_TRUCK, Faction.at(a.faction), (float) Math.toDegrees(face) - 90);
		if (v == null) return null;
		v.site = com.doctornowhere.entity.SoldierEntity.CAMPAIGN;
		v.attacker = attacker;
		return v;
	}

	/** One of them is burning. */
	static void lost(Campaign c, Army a, boolean tank) {
		if (tank) a.tanks = Math.max(0, a.tanks - 1);
		else a.trucks = Math.max(0, a.trucks - 1);
		Engagement e = c.fight(a.engagement);
		if (e == null) return;
		Engagement.Side s = e.a.armies.contains(a.id) ? e.a : e.b;
		s.wrecked++;
		for (Squad q : a.squads) q.morale = Math.max(0, q.morale - (tank ? 3 : 1.5F));
		if (tank) c.say(e, s, "One of their tanks is burning.", false);
	}
}
