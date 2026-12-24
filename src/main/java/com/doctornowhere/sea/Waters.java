package com.doctornowhere.sea;

import com.doctornowhere.DoctorNowhereMod;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import net.minecraft.registry.tag.BiomeTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.Heightmap;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/** Where the water is deep enough, which cities are close to it, and how a ship gets from one to the other. */
public final class Waters {
	static final int CELL = 32, N = WarMap.HALF * 2 / CELL, LEVEL = 63;

	/**
	 * The place where a city meets the sea. x, z: the last ground at the foot of the pier; dx, dz: out to sea; side: on which
	 * side of the pier the ships lie; body: which sea it is on; beach: flat sand not far away, or 0, 0.
	 */
	public record Harbor(int site, int x, int z, int dx, int dz, int side, int length, int body, int beachX, int beachZ) {
		/** u: out along the pier, v: across it, towards the ships. */
		public double px(double u, double v) {
			return x + 0.5 + dx * u - dz * v * side;
		}

		public double pz(double u, double v) {
			return z + 0.5 + dz * u + dx * v * side;
		}

		public boolean beach() {
			return beachX != 0 || beachZ != 0;
		}
	}

	/** A way over the water, smooth enough for something that takes a hundred blocks to turn round. */
	public static final class Course {
		final double[] x, z, arc;
		final double length, out, in;

		Course(List<double[]> p, double out, double in) {
			x = new double[p.size()];
			z = new double[p.size()];
			arc = new double[p.size()];
			for (int i = 0; i < x.length; i++) {
				x[i] = p.get(i)[0];
				z[i] = p.get(i)[1];
				arc[i] = i == 0 ? 0 : arc[i - 1] + Math.hypot(x[i] - x[i - 1], z[i] - z[i - 1]);
			}
			length = arc[arc.length - 1];
			this.out = out;
			this.in = in;
		}

		public double length() {
			return length;
		}

		public double[] at(double s) {
			s = Math.max(0, Math.min(length, s));
			int i = Arrays.binarySearch(arc, s);
			if (i < 0) i = -i - 2;
			i = Math.max(0, Math.min(x.length - 2, i));
			double f = (s - arc[i]) / Math.max(1e-6, arc[i + 1] - arc[i]);
			return new double[]{x[i] + (x[i + 1] - x[i]) * f, z[i] + (z[i + 1] - z[i]) * f};
		}

		/** Which way it looks there, in degrees. It leaves the pier backwards, and turns round outside. */
		public float yaw(double s, boolean backs) {
			double[] a = at(s - 14), b = at(s + 14);
			float way = (float) Math.toDegrees(Math.atan2(-(b[0] - a[0]), b[1] - a[1]));
			if (!backs || s > out + 90) return way;
			double t = Math.max(0, Math.min(1, (s - out * 0.8) / (90 + out * 0.2)));
			return way + 180F * (float) (1 - t * t * (3 - 2 * t));
		}
	}

	private final boolean[] deep = new boolean[N * N];
	private final int[] body = new int[N * N];
	private final List<Integer> sizes = new ArrayList<>(List.of(0));
	public final Map<Integer, Harbor> harbors = new TreeMap<>();
	private final Map<Long, Course> courses = new ConcurrentHashMap<>();
	private final WarMap map;
	private final ServerWorld w;
	/** How long it took to find all that out, in milliseconds. */
	public long took;

	private static CompletableFuture<Waters> now;
	private static WarMap of;

	/** What is known about the sea, or null while somebody is still finding out. */
	public static Waters get(War war) {
		if (now == null || of != war.map) {
			of = war.map;
			now = CompletableFuture.supplyAsync(() -> {
				Waters s = new Waters(war.world, war.map);
				try {
					s.survey();
				} catch (RuntimeException e) {
					DoctorNowhereMod.LOGGER.error("Nobody could make a chart of the sea", e);
					s.harbors.clear();
				}
				return s;
			});
		}
		return now.getNow(null);
	}

	public static Waters wait(War war) {
		get(war);
		return now.join();
	}

	static void clear() {
		now = null;
		of = null;
	}

	private Waters(ServerWorld w, WarMap map) {
		this.w = w;
		this.map = map;
	}

	private int floor(int x, int z) {
		var cm = w.getChunkManager();
		return cm.getChunkGenerator().getHeight(x, z, Heightmap.Type.OCEAN_FLOOR_WG, w, cm.getNoiseConfig());
	}

	private int top(int x, int z) {
		return map.surface(w, x, z);
	}

	private static int cell(double x) {
		return (int) Math.floor((x + WarMap.HALF) / CELL);
	}

	private static double mid(int i) {
		return (i + 0.5) * CELL - WarMap.HALF;
	}

	private boolean deep(int i, int j) {
		return i >= 0 && j >= 0 && i < N && j < N && deep[i * N + j];
	}

	private boolean open(int i, int j) {
		for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) if (!deep(i + a, j + b)) return false;
		return true;
	}

	private void survey() {
		long t = System.nanoTime();
		var cm = w.getChunkManager();
		var from = cm.getChunkGenerator().getBiomeSource();
		var sampler = cm.getNoiseConfig().getMultiNoiseSampler();
		for (int i = 0; i < N; i++) for (int j = 0; j < N; j++) {
			int x = (int) mid(i), z = (int) mid(j);
			if (from.getBiome(x >> 2, LEVEL >> 2, z >> 2, sampler).isIn(BiomeTags.IS_OCEAN)) deep[i * N + j] = floor(x, z) <= 55;
		}
		int n = 0;
		for (int i = 0; i < N; i++) for (int j = 0; j < N; j++) {
			if (body[i * N + j] > 0 || !open(i, j)) continue;
			n++;
			int size = 0;
			ArrayDeque<Integer> q = new ArrayDeque<>(List.of(i * N + j));
			body[i * N + j] = n;
			while (!q.isEmpty()) {
				int c = q.poll();
				size++;
				for (int k = 0; k < 4; k++) {
					int a = c / N + (k == 0 ? 1 : k == 1 ? -1 : 0), b = c % N + (k == 2 ? 1 : k == 3 ? -1 : 0);
					if (a < 0 || b < 0 || a >= N || b >= N || body[a * N + b] > 0 || !open(a, b)) continue;
					body[a * N + b] = n;
					q.add(a * N + b);
				}
			}
			sizes.add(size);
		}
		for (WarMap.Site s : map.sites) if (s.size() != WarMap.Size.VILLAGE) {
			Harbor h = harbor(s);
			if (h != null) harbors.put(s.id(), h);
		}
		took = (System.nanoTime() - t) / 1000000;
		DoctorNowhereMod.LOGGER.info("{} harbors on {} seas, found in {} ms", harbors.size(), sizes.size() - 1, took);
	}

	private Harbor harbor(WarMap.Site s) {
		int r = s.size().radius;
		List<int[]> all = new ArrayList<>();
		int reach = (r + 460) / CELL + 1, ci = cell(s.x()), cj = cell(s.z());
		for (int i = ci - reach; i <= ci + reach; i++) for (int j = cj - reach; j <= cj + reach; j++) {
			if (!deep(i, j)) continue;
			double d = s.distance(mid(i), mid(j));
			if (d < r + 46 || d > r + 460 || near(i, j) == 0) continue;
			all.add(new int[]{i, j, (int) d});
		}
		all.sort(java.util.Comparator.comparingInt(a -> a[2]));
		for (int k = 0; k < Math.min(16, all.size()); k++) for (int turn = 0; turn < 2; turn++) {
			Harbor h = quay(s, all.get(k)[0], all.get(k)[1], turn == 1);
			if (h != null) return h;
		}
		return null;
	}

	/** The sea a cell belongs to, or the one it is a bay of. */
	private int near(int i, int j) {
		int best = 0;
		for (int a = -3; a <= 3; a++) for (int b = -3; b <= 3; b++) if (i + a >= 0 && j + b >= 0 && i + a < N && j + b < N) {
			int q = body[(i + a) * N + j + b];
			if (q > 0 && sizes.get(q) >= 40 && (best == 0 || sizes.get(q) > sizes.get(best))) best = q;
		}
		return best;
	}

	private Harbor quay(WarMap.Site s, int i, int j, boolean other) {
		int cx = (int) mid(i), cz = (int) mid(j), sx = s.x() - cx, sz = s.z() - cz;
		boolean along = Math.abs(sx) > Math.abs(sz) != other;
		int dx = along ? -Integer.signum(sx) : 0, dz = along ? 0 : -Integer.signum(sz);
		if (dx == 0 && dz == 0) return null;
		int k = 0;
		while (k < 170 && !(top(cx - dx * k, cz - dz * k) > LEVEL && top(cx - dx * (k + 10), cz - dz * (k + 10)) > LEVEL)) k += 4;
		if (k >= 170) return null;
		while (k > 0 && top(cx - dx * (k - 1), cz - dz * (k - 1)) > LEVEL) k--;
		int x = cx - dx * k, z = cz - dz * k;
		if (s.distance(x, z) < s.size().radius + 34) return null;
		for (WarMap.Site o : map.sites) if (o.id() != s.id() && o.distance(x, z) < o.size().radius + 60) return null;
		// not at the foot of a cliff
		int high = 0;
		for (int u = -16; u <= 0; u += 8) for (int v = -12; v <= 12; v += 8) high = Math.max(high, top(x + dx * u - dz * v, z + dz * u + dx * v));
		if (high > LEVEL + 13) return null;
		if (com.doctornowhere.rail.Rails.on()) for (var l : com.doctornowhere.rail.Line.links(map)) if ((l.a().id() == s.id() || l.b().id() == s.id()) && l.off(x, z) < 60) return null;
		for (int length = 20; length <= 68; length += 6) {
			if (floor(x + dx * (length - 6), z + dz * (length - 6)) > 58 || floor(x + dx * (length + 10), z + dz * (length + 10)) > 57) continue;
			for (int side : new int[]{1, -1}) {
				boolean good = true;
				for (int u = length - 22; u <= length + 34 && good; u += 7) for (int v = 5; v <= 12 && good; v += 3) good = floor(x + dx * u - dz * v * side, z + dz * u + dx * v * side) <= 58;
				if (!good) continue;
				int[] b = beach(s, x, z, dx, dz);
				return new Harbor(s.id(), x, z, dx, dz, side, length, near(i, j), b[0], b[1]);
			}
		}
		return null;
	}

	private int[] beach(WarMap.Site s, int x, int z, int dx, int dz) {
		for (int far : new int[]{90, 120, 150, 190, 230, 270}) for (int e : new int[]{1, -1}) {
			int px = x - dz * far * e + dx * 70, pz = z + dx * far * e + dz * 70;
			if (top(px, pz) > LEVEL || floor(px, pz) > 56) continue;
			int k = 0;
			while (k < 170 && top(px - dx * k, pz - dz * k) <= LEVEL) k += 4;
			if (k >= 170) continue;
			px -= dx * (k + 4);
			pz -= dz * (k + 4);
			if (top(px, pz) > LEVEL + 5 || top(px - dx * 12, pz - dz * 12) > LEVEL + 9 || s.distance(px, pz) < s.size().radius + 60) continue;
			return new int[]{px, pz};
		}
		return new int[]{0, 0};
	}

	// ---------------------------------------------------------------- from one to the other

	/** @param beach to the sand beside the second one instead of its pier */
	public Course course(int a, int b, boolean beach) {
		Harbor from = harbors.get(a), to = harbors.get(b);
		if (from == null || to == null || from.body != to.body || beach && !to.beach()) return null;
		return courses.computeIfAbsent((long) a << 24 | (long) b << 1 | (beach ? 1 : 0), k -> {
			Course c = find(from, to, beach);
			return c == null ? new Course(List.of(new double[]{0, 0}, new double[]{0, 0}), 0, 0) : c;
		});
	}

	private Course find(Harbor from, Harbor to, boolean beach) {
		double[] a = {from.px(from.length - 11, 5.6), from.pz(from.length - 11, 5.6)}, am = {from.px(from.length + 34, 8), from.pz(from.length + 34, 8)};
		double[] b = beach ? new double[]{to.beachX + to.dx * 26, to.beachZ + to.dz * 26} : new double[]{to.px(to.length - 11, 5.6), to.pz(to.length - 11, 5.6)};
		double[] bm = beach ? new double[]{to.beachX + to.dx * 74, to.beachZ + to.dz * 74} : new double[]{to.px(to.length + 34, 8), to.pz(to.length + 34, 8)};
		int s = cell(am[0]) * N + cell(am[1]), g = cell(bm[0]) * N + cell(bm[1]);
		double[] best = new double[N * N];
		int[] by = new int[N * N];
		Arrays.fill(best, 1e18);
		Arrays.fill(by, -1);
		PriorityQueue<double[]> q = new PriorityQueue<>(java.util.Comparator.comparingDouble(o -> o[0]));
		best[s] = 0;
		q.add(new double[]{0, s});
		while (!q.isEmpty()) {
			double[] o = q.poll();
			int c = (int) o[1], ci = c / N, cj = c % N;
			if (c == g) break;
			for (int di = -1; di <= 1; di++) for (int dj = -1; dj <= 1; dj++) {
				int i = ci + di, j = cj + dj;
				if (di == 0 && dj == 0 || !deep(i, j) && i * N + j != g) continue;
				boolean close = Math.abs(i - s / N) + Math.abs(j - s % N) < 5 || Math.abs(i - g / N) + Math.abs(j - g % N) < 5;
				if (!open(i, j) && !close) continue;
				double d = best[c] + Math.hypot(di, dj) * (open(i, j) ? 1 : 3);
				if (d >= best[i * N + j]) continue;
				best[i * N + j] = d;
				by[i * N + j] = c;
				q.add(new double[]{d + Math.hypot(i - g / N, j - g % N), i * N + j});
			}
		}
		if (best[g] > 1e17) return null;
		List<double[]> p = new ArrayList<>();
		for (int c = g; c != s; c = by[c]) p.add(0, new double[]{mid(c / N), mid(c % N)});
		p.add(0, am);
		if (p.size() > 1) p.set(p.size() - 1, bm);
		else p.add(bm);
		// straight where it can be
		List<double[]> clean = new ArrayList<>(List.of(p.get(0)));
		for (int i = 0; i < p.size() - 1; ) {
			int k = p.size() - 1;
			while (k > i + 1 && !free(p.get(i), p.get(k))) k--;
			clean.add(p.get(k));
			i = k;
		}
		for (int round = 0; round < 4; round++) { // and round where it cannot
			List<double[]> n = new ArrayList<>(List.of(clean.get(0)));
			for (int i = 0; i + 1 < clean.size(); i++) {
				double[] u = clean.get(i), v = clean.get(i + 1);
				double f = round == 0 ? Math.min(0.25, 110 / Math.max(1, Math.hypot(v[0] - u[0], v[1] - u[1]))) : 0.25;
				if (i > 0) n.add(new double[]{u[0] + (v[0] - u[0]) * f, u[1] + (v[1] - u[1]) * f});
				if (i + 2 < clean.size()) n.add(new double[]{v[0] - (v[0] - u[0]) * f, v[1] - (v[1] - u[1]) * f});
			}
			n.add(clean.get(clean.size() - 1));
			clean = n;
		}
		clean.add(0, a);
		clean.add(b);
		return new Course(clean, Math.hypot(am[0] - a[0], am[1] - a[1]), Math.hypot(bm[0] - b[0], bm[1] - b[1]));
	}

	private boolean free(double[] a, double[] b) {
		double len = Math.hypot(b[0] - a[0], b[1] - a[1]);
		for (double d = 0; d <= len; d += 14) {
			double f = d / Math.max(1, len);
			int i = cell(a[0] + (b[0] - a[0]) * f), j = cell(a[1] + (b[1] - a[1]) * f);
			if (!open(i, j) && d > 100 && d < len - 100) return false;
			if (!deep(i, j) && d > 20 && d < len - 20) return false;
		}
		return true;
	}

	/** Whether there is deep water here. */
	public boolean wet(double x, double z) {
		return deep(cell(x), cell(z));
	}
}
