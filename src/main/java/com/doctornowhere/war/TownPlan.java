package com.doctornowhere.war;

import net.minecraft.util.math.Direction;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;

/** What stands where in a town: a grid of lots around the government hall, with streets between them. */
public final class TownPlan {
	public static final int PITCH = 16, HALF_LOT = 6;

	public enum Kind {
		HALL, PLAZA, TRADER, MARKET, CLINIC, BARRACKS, ARMORY, INN, RADIO, LANDMARK, WORKSHOP, TOWER, YARD, TUNNEL, HOUSE, TALL, GARDEN, GRAVES;

		public boolean building() {
			return this != PLAZA && this != MARKET && this != YARD && this != GARDEN && this != GRAVES && this != TOWER && this != LANDMARK;
		}
	}

	/** Inclusive block bounds of the building itself. */
	public record Lot(int index, int cx, int cz, int x0, int z0, int x1, int z1, Kind kind, Direction face, int floors, long seed) {
		/** Where the door is, on the ground floor. */
		public int doorX() {
			return face == Direction.WEST ? x0 : face == Direction.EAST ? x1 : (x0 + x1) / 2;
		}

		public int doorZ() {
			return face == Direction.NORTH ? z0 : face == Direction.SOUTH ? z1 : (z0 + z1) / 2;
		}
	}

	private static final Map<Long, TownPlan> CACHE = new ConcurrentHashMap<>();
	public final WarMap.Site site;
	public final List<Lot> lots = new ArrayList<>();

	public static TownPlan of(WarMap.Site s) {
		return CACHE.computeIfAbsent(s.seed() * 31 + s.id() * 7L + s.x(), k -> new TownPlan(s));
	}

	private TownPlan(WarMap.Site s) {
		site = s;
		Random r = new Random(s.seed());
		List<int[]> cells = new ArrayList<>();
		for (int i = -6; i <= 6; i++) for (int j = -6; j <= 6; j++) {
			double far = Math.hypot(Math.abs(i * PITCH) + HALF_LOT, Math.abs(j * PITCH) + HALF_LOT);
			if (far <= s.size().radius - (s.size() == WarMap.Size.VILLAGE ? 2 : 5)) cells.add(new int[]{i, j, r.nextInt(100)});
		}
		cells.sort(Comparator.comparingInt(c -> (c[0] * c[0] + c[1] * c[1]) * 100 + c[2]));
		List<Kind> order = new ArrayList<>();
		switch (s.size()) {
			case VILLAGE -> {
				order.add(Kind.PLAZA);
				List<Kind> k = new ArrayList<>(List.of(Kind.TRADER, Kind.CLINIC, Kind.LANDMARK, Kind.TOWER, Kind.HOUSE, Kind.HOUSE, Kind.HOUSE, r.nextBoolean() ? Kind.GARDEN : Kind.WORKSHOP));
				java.util.Collections.shuffle(k, r);
				order.addAll(k);
			}
			case CITY -> {
				order.add(Kind.HALL);
				List<Kind> k = new ArrayList<>(List.of(Kind.PLAZA, Kind.MARKET, Kind.CLINIC, Kind.INN, Kind.TRADER, Kind.LANDMARK, Kind.BARRACKS, Kind.RADIO));
				java.util.Collections.shuffle(k, r);
				order.addAll(k);
				k = new ArrayList<>(List.of(Kind.ARMORY, Kind.BARRACKS, Kind.WORKSHOP, Kind.TRADER, Kind.HOUSE, Kind.HOUSE, Kind.HOUSE, Kind.HOUSE, Kind.TALL, Kind.TALL, Kind.GARDEN, Kind.GRAVES, Kind.HOUSE, Kind.WORKSHOP, Kind.TOWER, Kind.YARD));
				java.util.Collections.shuffle(k, r);
				order.addAll(k);
			}
			case BIG -> {
				order.add(Kind.HALL);
				List<Kind> k = new ArrayList<>(List.of(Kind.PLAZA, Kind.MARKET, Kind.CLINIC, Kind.INN, Kind.TRADER, Kind.LANDMARK, Kind.ARMORY, Kind.RADIO));
				java.util.Collections.shuffle(k, r);
				order.addAll(k);
				k = new ArrayList<>(List.of(Kind.TALL, Kind.TALL, Kind.TALL, Kind.TALL, Kind.MARKET, Kind.TRADER, Kind.WORKSHOP, Kind.TUNNEL, Kind.TALL, Kind.INN, Kind.BARRACKS, Kind.TALL));
				java.util.Collections.shuffle(k, r);
				order.addAll(k);
				k = new ArrayList<>(List.of(Kind.BARRACKS, Kind.BARRACKS, Kind.YARD, Kind.YARD, Kind.ARMORY, Kind.CLINIC, Kind.LANDMARK, Kind.GARDEN, Kind.GRAVES, Kind.WORKSHOP, Kind.TRADER, Kind.TOWER, Kind.TOWER, Kind.TOWER, Kind.TOWER));
				while (k.size() < 60) k.add(r.nextInt(4) == 0 ? Kind.TALL : Kind.HOUSE);
				java.util.Collections.shuffle(k.subList(0, 30), r);
				order.addAll(k);
			}
		}
		for (int n = 0; n < cells.size(); n++) {
			int[] c = cells.get(n);
			Kind k = n < order.size() ? order.get(n) : Kind.HOUSE;
			int cx = s.x() + c[0] * PITCH, cz = s.z() + c[1] * PITCH;
			boolean full = !k.building() || k == Kind.HALL || k == Kind.TALL || k == Kind.BARRACKS;
			int a = full ? 0 : r.nextInt(3), b = full ? 0 : r.nextInt(3), d = full ? 0 : r.nextInt(3), e = full ? 0 : r.nextInt(3);
			// doors look at the middle of town
			Direction face = c[0] == 0 && c[1] == 0 ? Direction.SOUTH : Math.abs(c[0]) > Math.abs(c[1]) ? (c[0] > 0 ? Direction.WEST : Direction.EAST) : (c[1] > 0 ? Direction.NORTH : Direction.SOUTH);
			int floors = switch (k) {
				case HALL -> s.size() == WarMap.Size.BIG ? 4 : 2;
				case TALL -> s.size() == WarMap.Size.BIG ? 4 + r.nextInt(5) : 3;
				case INN, BARRACKS -> 2;
				case HOUSE -> s.size() == WarMap.Size.VILLAGE ? 1 : 1 + r.nextInt(2);
				default -> 1;
			};
			lots.add(new Lot(n, cx, cz, cx - HALF_LOT + a, cz - HALF_LOT + b, cx + HALF_LOT - d, cz + HALF_LOT - e, k, face, floors, r.nextLong()));
		}
	}

	public Lot first(Kind k) {
		for (Lot l : lots) if (l.kind == k) return l;
		return null;
	}

	public List<Lot> all(Kind... kinds) {
		List<Kind> want = List.of(kinds);
		return lots.stream().filter(l -> want.contains(l.kind)).toList();
	}

	/** The lot a spot is in, building or not. */
	public Lot at(double x, double z) {
		for (Lot l : lots) if (x >= l.x0 && x < l.x1 + 1 && z >= l.z0 && z < l.z1 + 1) return l;
		return null;
	}
}
