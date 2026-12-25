package com.doctornowhere.rail;

import com.doctornowhere.war.WarMap;
import com.doctornowhere.war.WarMap.Site;
import com.doctornowhere.war.WarMap.Size;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * One railway from a city to the next. Where it runs is worked out from the seed and the shape of the land, the way
 * engineers did it: straight where that is possible, two easy bends where it is not, never steeper than one in nine,
 * earth thrown up over hollows, timber over water and rock cut away.
 */
public final class Line {
	/** From the bottom of a rail's block to where the wheels touch it, without the rise. */
	public static final double TOP = 5.5 / 16;
	/** Cells of straight track in front of each station, and where a train stands in it. */
	public static final int YARD = 34, STOP = 17;
	/** How far outside the wall a station is: past everything a town ever builds. */
	private static final int AWAY = 74, ASIDE = 36;

	public record Link(int id, Site a, Site b, boolean along) {
		/** As the crow flies, for everybody who only needs to know roughly. */
		public double length() {
			return Math.hypot(b.x() - a.x(), b.z() - a.z());
		}

		public boolean touches(Site s) {
			return s.id() == a.id() || s.id() == b.id();
		}

		public Site other(Site s) {
			return s.id() == a.id() ? b : a;
		}

		/** How far a place is from the straight line between the two. */
		public double off(double x, double z) {
			double dx = b.x() - a.x(), dz = b.z() - a.z(), t = Math.max(0, Math.min(1, ((x - a.x()) * dx + (z - a.z()) * dz) / (dx * dx + dz * dz)));
			return Math.hypot(a.x() + dx * t - x, a.z() + dz * t - z);
		}
	}

	private static final Map<Long, List<Link>> LINKS = new ConcurrentHashMap<>();
	private static final Map<Long, CompletableFuture<Line>> DONE = new ConcurrentHashMap<>();

	public final Link link;
	/** Every rail: the block it lies in, and by how many eighths of a block the bed under it is raised. */
	public final int[] xs, ys, zs, rise;
	/** Where it stands on legs: high up, or over water. */
	public final boolean[] timber;
	public final int n;
	/** Where the middle of a wagon goes: the same line without the corners, and how far along it each rail is. */
	private final double[] px, py, pz, arc;
	public final double length;

	/** City to city, east and south. */
	public static List<Link> links(WarMap map) {
		return LINKS.computeIfAbsent(map.seed, k -> {
			List<Link> out = new ArrayList<>();
			for (int i = 1; i < WarMap.SIDE; i += 2) for (int j = 1; j < WarMap.SIDE; j += 2) {
				Site s = map.cell(i, j);
				if (s == null || s.size() == Size.VILLAGE) continue;
				Site e = map.cell(i + 2, j), d = map.cell(i, j + 2);
				if (e != null && e.size() != Size.VILLAGE) out.add(new Link(s.id() * 2, s, e, true));
				if (d != null && d.size() != Size.VILLAGE) out.add(new Link(s.id() * 2 + 1, s, d, false));
			}
			return List.copyOf(out);
		});
	}

	public static Link link(WarMap map, int id) {
		for (Link l : links(map)) if (l.id == id) return l;
		return null;
	}

	/** @return null as long as the surveyors are still out */
	public static Line get(ServerWorld w, WarMap map, Link l) {
		CompletableFuture<Line> f = DONE.computeIfAbsent(map.seed * 31 + l.id, k -> CompletableFuture.supplyAsync(() -> new Line(w, map, l)));
		return f.isCompletedExceptionally() ? null : f.getNow(null);
	}

	/** The same, waiting for them. */
	public static Line now(ServerWorld w, WarMap map, Link l) {
		get(w, map, l);
		return DONE.get(map.seed * 31 + l.id).join();
	}

	public static void clear() {
		DONE.clear();
	}

	private Line(ServerWorld w, WarMap map, Link l) {
		link = l;
		boolean along = l.along;
		// u runs from a to b, v to the side
		int u0 = (along ? l.a.x() : l.a.z()) + l.a.size().radius + AWAY, u1 = (along ? l.b.x() : l.b.z()) - l.b.size().radius - AWAY;
		int v0 = (along ? l.a.z() : l.a.x()) + ASIDE, v1 = (along ? l.b.z() : l.b.x()) + ASIDE;
		// which way round the villages and the water
		int[] tries = {(v0 + v1) / 2, v0, v1, (v0 + v1) / 2 + 90, (v0 + v1) / 2 - 90, (v0 + v1) / 2 + 180, (v0 + v1) / 2 - 180, (v0 + v1) / 2 + 270, (v0 + v1) / 2 - 270};
		int vm = tries[0];
		double best = 1e18;
		for (int t : tries) {
			if (Math.abs(t - v0) + Math.abs(v1 - t) + YARD * 2 + 20 > u1 - u0) continue;
			double cost = (Math.abs(t - v0) + Math.abs(v1 - t)) * 0.6;
			for (Site s : map.sites) {
				double du = (along ? s.x() : s.z()), dv = (along ? s.z() : s.x()) - t;
				if (du > u0 - 60 && du < u1 + 60 && Math.abs(dv) < s.size().radius + 74 && s.id() != l.a.id() && s.id() != l.b.id()) cost += 4000 + (s.size().radius + 74 - Math.abs(dv)) * 40;
			}
			int last = 0;
			for (int i = 1; i < 10; i++) {
				int u = u0 + (u1 - u0) * i / 10, g = along ? map.surface(w, u, t) : map.surface(w, t, u);
				if (g <= 63) cost += 45;
				if (i > 1) cost += Math.abs(g - last) * 5;
				last = g;
			}
			if (cost < best) {
				best = cost;
				vm = t;
			}
		}
		List<int[]> cells = new ArrayList<>();
		int u = u0, v = v0, free = Math.max(0, u1 - u0 - YARD * 2 - Math.abs(vm - v0) - Math.abs(v1 - vm)), first = u0 + YARD + free / 4;
		for (; u < first; u++) cells.add(new int[]{u, v});
		while (v != vm) { // one along, one across
			cells.add(new int[]{u++, v});
			cells.add(new int[]{u, v});
			v += Integer.signum(vm - v);
		}
		int second = u1 - YARD - Math.abs(v1 - vm) - free / 4;
		for (; u < second; u++) cells.add(new int[]{u, v});
		while (v != v1) {
			cells.add(new int[]{u++, v});
			cells.add(new int[]{u, v});
			v += Integer.signum(v1 - v);
		}
		for (; u <= u1; u++) cells.add(new int[]{u, v});
		// no cell twice: a corner is one rail
		List<int[]> clean = new ArrayList<>();
		for (int[] c : cells) if (clean.isEmpty() || clean.get(clean.size() - 1)[0] != c[0] || clean.get(clean.size() - 1)[1] != c[1]) clean.add(c);
		n = clean.size();
		xs = new int[n];
		ys = new int[n];
		zs = new int[n];
		rise = new int[n];
		for (int i = 0; i < n; i++) {
			xs[i] = along ? clean.get(i)[0] : clean.get(i)[1];
			zs[i] = along ? clean.get(i)[1] : clean.get(i)[0];
		}
		// the land, every eight blocks
		double[] g = new double[n];
		boolean[] wet = new boolean[n / 8 + 1];
		for (int i = 0; i < n; i += 8) {
			int k = map.surface(w, xs[i], zs[i]);
			wet[i / 8] = k <= 62;
			g[i] = k <= 63 ? 67 : k; // over water, and clear of it
		}
		int whole = (n - 1) / 8 * 8, end = map.surface(w, xs[n - 1], zs[n - 1]);
		for (int i = 0; i < n; i++) if (i % 8 != 0) {
			int p = i / 8 * 8;
			double to = p < whole ? g[p + 8] : end <= 63 ? 67 : end;
			g[i] = g[p] + (to - g[p]) * (i - p) / 8.0;
		}
		double[] land = g.clone();
		// level at both stations
		for (int e : new int[]{0, 1}) {
			double[] q = new double[YARD];
			for (int i = 0; i < YARD; i++) q[i] = g[e == 0 ? i : n - 1 - i];
			Arrays.sort(q);
			for (int i = 0; i < YARD; i++) g[e == 0 ? i : n - 1 - i] = q[YARD / 2];
		}
		double[] up = g.clone(), low = g.clone(), h = new double[n];
		double grade = 1 / 9.0;
		for (int i = 1; i < n; i++) {
			up[i] = Math.max(up[i], up[i - 1] - grade);
			low[i] = Math.min(low[i], low[i - 1] + grade);
		}
		for (int i = n - 2; i >= 0; i--) {
			up[i] = Math.max(up[i], up[i + 1] - grade);
			low[i] = Math.min(low[i], low[i + 1] + grade);
		}
		// a little more digging than filling: that is what the spare earth is for
		for (int i = 0; i < n; i++) h[i] = Math.max(65, up[i] * 0.45 + low[i] * 0.55);
		for (int e : new int[]{0, 1}) { // the yards are flat to the block, and the rest gets there in time
			double y = Math.round(h[e == 0 ? 0 : n - 1]);
			for (int i = 0; i < n; i++) {
				int k = e == 0 ? i : n - 1 - i;
				if (i < YARD) h[k] = y;
				else {
					double far = (i - YARD + 1) * grade;
					if (h[k] >= y - far && h[k] <= y + far) break;
					h[k] = Math.max(y - far, Math.min(y + far, h[k]));
				}
			}
		}
		for (int i = 0; i < n; i++) {
			int eighths = (int) Math.round(h[i] * 8);
			ys[i] = Math.floorDiv(eighths, 8);
			rise[i] = Math.floorMod(eighths, 8);
		}
		timber = new boolean[n];
		for (int i = YARD; i < n - YARD; i++) if (wet[Math.min(wet.length - 1, (i + 4) / 8)] || ys[i] - 1 - land[i] > 5) for (int k = Math.max(YARD, i - 3); k < Math.min(n - YARD, i + 4); k++) timber[k] = true;
		px = new double[n];
		py = new double[n];
		pz = new double[n];
		arc = new double[n];
		for (int i = 0; i < n; i++) {
			int a = Math.max(0, i - 6), b = Math.min(n - 1, i + 6), k = Math.min(i - a, b - i);
			double sx = 0, sy = 0, sz = 0;
			for (int j = i - k; j <= i + k; j++) {
				sx += xs[j];
				sy += ys[j] + rise[j] / 8.0;
				sz += zs[j];
			}
			px[i] = sx / (2 * k + 1) + 0.5;
			py[i] = sy / (2 * k + 1) + TOP;
			pz[i] = sz / (2 * k + 1) + 0.5;
			arc[i] = i == 0 ? 0 : arc[i - 1] + Math.sqrt((px[i] - px[i - 1]) * (px[i] - px[i - 1]) + (py[i] - py[i - 1]) * (py[i] - py[i - 1]) + (pz[i] - pz[i - 1]) * (pz[i] - pz[i - 1]));
		}
		length = arc[n - 1];
	}

	/** The rail at this many blocks from the first station. */
	public int cell(double s) {
		int i = Arrays.binarySearch(arc, s);
		return i >= 0 ? i : Math.max(0, Math.min(n - 1, -i - 2));
	}

	public double arc(int cell) {
		return arc[Math.max(0, Math.min(n - 1, cell))];
	}

	/** x, y, z of the middle of the track at this many blocks from the first station. */
	public double[] at(double s) {
		if (s <= 0) { // a little further than the last rail, for the wheels at the very end
			double l = Math.max(0.01, arc[1]);
			return new double[]{px[0] + (px[1] - px[0]) / l * s, py[0], pz[0] + (pz[1] - pz[0]) / l * s};
		}
		int i = Math.min(n - 2, cell(s));
		double f = (s - arc[i]) / Math.max(1e-6, arc[i + 1] - arc[i]);
		return new double[]{px[i] + (px[i + 1] - px[i]) * f, py[i] + (py[i + 1] - py[i]) * Math.min(1, f), pz[i] + (pz[i + 1] - pz[i]) * f};
	}

	public BlockPos rail(int i) {
		return new BlockPos(xs[i], ys[i], zs[i]);
	}

	/** The rail nearest to a place, or -1 when it is further than that. */
	public int near(double x, double z, double reach) {
		int best = -1;
		double least = reach * reach;
		for (int i = 0; i < n; i += 3) {
			double d = (xs[i] + 0.5 - x) * (xs[i] + 0.5 - x) + (zs[i] + 0.5 - z) * (zs[i] + 0.5 - z);
			if (d < least) {
				least = d;
				best = i;
			}
		}
		return best;
	}

	/** Which way it runs here: the step from this rail to the next. */
	public int[] step(int i) {
		int a = Math.max(0, i - 1), b = Math.min(n - 1, i + 1);
		return new int[]{Integer.signum(xs[b] - xs[a]), Integer.signum(zs[b] - zs[a])};
	}
}
