package com.watcherbattles;

import com.doctornowhere.block.ModBlocks;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Faction;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;

/** Eight or so people who move as one: in a shape, at the pace of the slowest, and half of them keeping heads down while the rest run. */
final class Squad {
	enum Shape { COLUMN, LINE, WEDGE, LOOSE, MOB }

	enum State { WAITING, CROSSING, STORMING, STREETS, DONE }

	final List<SoldierEntity> men = new ArrayList<>();
	final double lane;
	final int number;
	Shape shape;
	State state = State.WAITING;
	/** How far out the middle of them is. */
	double d;
	private int late, since, loose;
	private boolean covering;
	private Vec3d goal;
	private java.util.function.Predicate<SoldierEntity> busy = s -> false;

	Squad(int number, double lane, double d, Shape shape) {
		this.number = number;
		this.lane = lane;
		this.d = d;
		this.shape = shape;
	}

	/** How each side fights in the open. */
	static Shape shape(Faction f) {
		return switch (f) {
			case FORSAKEN, HEARTHLESS -> Shape.MOB;
			case ALDER_RANGERS, GLASS_EYE, PALE_ROAD, FREE_CAMPS -> Shape.LOOSE;
			case SALT_REPUBLIC, IRONMOUTH_UNION, DROWNED_FLEET, BLACK_ORCHARD -> Shape.WEDGE;
			default -> Shape.LINE;
		};
	}

	static Drilled drill(SoldierEntity s) {
		return (Drilled) s;
	}

	static void free(SoldierEntity s) {
		drill(s).battles$station(null, 1);
		if (s.isSneaking()) s.setSneaking(false);
	}

	/** Sends somebody to their place, a street at a time. */
	static void order(SoldierEntity s, Vec3d to, double pace) {
		drill(s).battles$station(to, pace);
		if (s.stance() == SoldierEntity.SITTING || s.stance() == SoldierEntity.SALUTE || s.stance() == SoldierEntity.LYING) s.stance(SoldierEntity.NORMAL);
		s.post = to;
		s.orders = null;
		if (s.stance() != SoldierEntity.DOWN && s.stance() != SoldierEntity.SURRENDER) s.getNavigation().startMovingTo(to.x, to.y, to.z, pace); // the line decides where
	}

	static boolean there(SoldierEntity s, Vec3d at, double close) {
		double x = s.getX() - at.x, z = s.getZ() - at.z;
		return x * x + z * z < close * close;
	}

	boolean count() {
		men.removeIf(s -> !s.isAlive() || s.isRemoved() || s.stance() == SoldierEntity.SURRENDER);
		return !men.isEmpty();
	}

	private boolean fit(SoldierEntity s) {
		return s.stance() != SoldierEntity.DOWN && !busy.test(s);
	}

	/** Where number i stands, as sideways and backwards from the middle of the front. */
	private double[] slot(int i, int n) {
		int rank = (i + 1) / 2, side = i % 2 == 0 ? 1 : -1;
		return switch (shape) {
			case COLUMN -> new double[]{i % 2 == 0 ? 1.1 : -1.1, i / 2 * 2.2};
			case LINE -> new double[]{(i - (n - 1) / 2.0) * 2.3, i == 0 ? 2.5 : 0}; // the officer walks behind
			case WEDGE -> new double[]{side * rank * 2.1, rank * 1.8};
			case LOOSE -> new double[]{(i - (n - 1) / 2.0) * 3.6, (i * 7 % 5) * 1.3};
			case MOB -> new double[]{(i * 5 % 9 - 4) * 1.3, (i * 7 % 6) * 1.5};
		};
	}

	private boolean contact() {
		for (SoldierEntity s : men) if (s.getTarget() != null) return true;
		return false;
	}

	/** Twice a second. @param clock counts up all through the battle */
	void step(Trench t, ServerWorld w, int clock, boolean fallen, List<Vec3d> points, java.util.function.Predicate<SoldierEntity> elsewhere) {
		busy = elsewhere;
		since++;
		switch (state) {
			case WAITING -> { }
			case CROSSING -> cross(t, w, clock);
			case STORMING -> {
				for (SoldierEntity s : men) if (since % 6 == 1 && fit(s) && s.getTarget() == null) {
					Squad.free(s);
					Vec3d in = t.at(lane + (s.getId() % 13 - 6), 1.2);
					s.post = in;
					s.getNavigation().startMovingTo(in.x, in.y, in.z, 1.25);
				}
				if (fallen || since > 60) {
					state = State.STREETS;
					shape = Shape.COLUMN;
					since = 0;
				}
			}
			case STREETS -> streets(points);
			case DONE -> { }
		}
	}

	private void cross(Trench t, ServerWorld w, int clock) {
		int n = men.size(), near = 0, able = 0;
		boolean fire = contact(), mob = shape == Shape.MOB;
		boolean was = covering;
		covering = fire && !mob && (clock / 7 + number) % 2 == 0; // every other squad stays down and shoots while its neighbours run
		if (was != covering && !covering && !men.isEmpty() && w.getRandom().nextInt(3) == 0) men.get(0).say("fight", 1.8F);
		for (int i = 0; i < n; i++) {
			SoldierEntity s = men.get(i);
			if (!fit(s)) continue;
			able++;
			double[] o = slot(i, n);
			Vec3d at = t.at(lane + o[0], d + o[1]);
			if (there(s, at, 3.4)) near++;
			if (mob && s.getTarget() != null && s.distanceTo(s.getTarget()) < 12) {
				free(s); // no holding them now
				continue;
			}
			s.setSneaking(covering);
			order(s, at, mob ? 1.45 : fire ? 1.35 : 1.1);
			cut(w, s);
		}
		if (able == 0) return;
		if (near >= able * 0.6 || ++late > 9) {
			late = 0;
			if (!covering) d -= mob ? 2.6 : fire ? 2.2 : 1.7;
		}
		if (d < 5) {
			state = State.STORMING;
			since = 0;
			for (SoldierEntity s : men) free(s);
		}
	}

	/** Through the wire, for everybody who comes after. */
	private static void cut(ServerWorld w, SoldierEntity s) {
		if (s.getRandom().nextInt(3) > 0) return;
		for (BlockPos p : BlockPos.iterate(BlockPos.ofFloored(s.getX() - 0.8, s.getY(), s.getZ() - 0.8), BlockPos.ofFloored(s.getX() + 0.8, s.getY(), s.getZ() + 0.8))) if (w.getBlockState(p).isOf(ModBlocks.BARBED_WIRE)) {
			w.breakBlock(p, false);
			w.playSound(null, p, SoundEvents.BLOCK_CHAIN_BREAK, SoundCategory.BLOCKS, 0.8F, 1.2F);
			return;
		}
	}

	/** Two files behind whoever is in front, until somebody shoots at them. */
	private void streets(List<Vec3d> points) {
		SoldierEntity head = null;
		for (SoldierEntity s : men) if (fit(s)) {
			head = s;
			break;
		}
		if (head == null) return;
		if (contact()) loose = 10;
		if (loose > 0) loose--;
		if (goal == null) goal = points.get(number % 3 == 0 ? points.size() - 1 : 0);
		free(head);
		if (head.orders == null && head.getTarget() == null) {
			if (there(head, goal, 9)) goal = points.get(Math.min(points.size() - 1, points.indexOf(goal) + 1));
			head.orders = goal;
		}
		Vec3d v = new Vec3d(-MathHelper.sin(head.getYaw() * MathHelper.RADIANS_PER_DEGREE), 0, MathHelper.cos(head.getYaw() * MathHelper.RADIANS_PER_DEGREE));
		int i = 0;
		for (SoldierEntity s : men) {
			if (s == head || !fit(s)) continue;
			i++;
			if (loose > 0 || s.distanceTo(head) > 26) {
				free(s);
				if (s.orders == null && s.getTarget() == null) s.orders = goal;
				continue;
			}
			double back = (i + 1) / 2 * 2.0, side = i % 2 == 0 ? 0.9 : -0.9;
			Vec3d at = Mc.pos(head).add(-v.x * back - v.z * side, 0, -v.z * back + v.x * side);
			order(s, at, 1.2);
		}
	}

	void release() {
		for (SoldierEntity s : men) free(s);
		state = State.DONE;
	}
}
