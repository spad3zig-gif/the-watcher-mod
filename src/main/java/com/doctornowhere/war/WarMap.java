package com.doctornowhere.war;

import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.Heightmap;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Where every town and road is. Worked out from the world seed alone, so a chunk being generated on any thread, the war
 * and the map all agree without anything having to be stored.
 */
public final class WarMap {
	public static final int CELL = 512, SIDE = 20, HALF = SIDE / 2 * CELL;

	public enum Size {
		VILLAGE("village", 38, 1), CITY("city", 62, 2), BIG("big city", 94, 3);

		public final String title;
		public final int radius, winsNeeded;

		Size(String title, int radius, int winsNeeded) {
			this.title = title;
			this.radius = radius;
			this.winsNeeded = winsNeeded;
		}
	}

	public record Site(int id, int x, int z, Size size, Faction home, String name, long seed) {
		public double distance(double px, double pz) {
			return Math.hypot(px - x, pz - z);
		}

		public boolean inside(double px, double pz) {
			return distance(px, pz) <= size.radius;
		}
	}

	public record Road(Site a, Site b, double bend) {
		/** A gentle curve: t from 0 to 1. */
		public double[] at(double t) {
			double dx = b.x - a.x, dz = b.z - a.z, len = Math.hypot(dx, dz), off = Math.sin(t * Math.PI) * bend + Math.sin(t * Math.PI * 3) * bend * 0.25;
			return new double[]{a.x + dx * t - dz / len * off, a.z + dz * t + dx / len * off};
		}

		public double length() {
			return Math.hypot(b.x - a.x, b.z - a.z);
		}
	}

	private static final Map<Long, WarMap> CACHE = new ConcurrentHashMap<>();
	private final Map<Integer, Integer> heights = new ConcurrentHashMap<>();
	public final long seed;
	public final List<Site> sites = new ArrayList<>();
	private final Site[] grid = new Site[SIDE * SIDE];
	public final List<Road> roads = new ArrayList<>();
	/** Where the convoy lies, once somebody has asked. */
	public volatile List<double[]> column;

	public static WarMap of(long seed) {
		return CACHE.computeIfAbsent(seed, WarMap::new);
	}

	public static long mix(long seed, int a, int b) {
		long h = seed ^ (a * 0x9E3779B97F4A7C15L) ^ (b * 0xC2B2AE3D27D4EB4FL);
		h ^= h >>> 33;
		h *= 0xFF51AFD7ED558CCDL;
		h ^= h >>> 33;
		h *= 0xC4CEB9FE1A85EC53L;
		return h ^ (h >>> 33);
	}

	private WarMap(long seed) {
		this.seed = seed;
		java.util.Random r = new java.util.Random(mix(seed, 9, 41));
		// sixteen countries in a four by four, the friendlier ones in the middle where people start
		List<Faction> kind = new ArrayList<>(List.of(Faction.PALE_ROAD, Faction.LANTERN_GUARD, Faction.VESPER_INSTITUTE, Faction.SALT_REPUBLIC, Faction.GLASS_EYE));
		java.util.Collections.shuffle(kind, r);
		List<Faction> inner = new ArrayList<>(kind.subList(0, 3));
		inner.add(Faction.FREE_CAMPS);
		java.util.Collections.shuffle(inner, r);
		List<Faction> outer = new ArrayList<>(Arrays.asList(Faction.ALL));
		outer.removeAll(inner);
		outer.add(null);
		java.util.Collections.shuffle(outer, r);
		double[][] capital = new double[16][];
		Faction[] owner = new Faction[16];
		int o = 0, n = 0;
		for (int i = 0; i < 4; i++) for (int j = 0; j < 4; j++) {
			boolean in = i > 0 && i < 3 && j > 0 && j < 3;
			owner[i * 4 + j] = in ? inner.get(n++) : outer.get(o++);
			capital[i * 4 + j] = new double[]{(i + 0.5 + (r.nextDouble() - 0.5) * 0.5) * 5, (j + 0.5 + (r.nextDouble() - 0.5) * 0.5) * 5};
		}
		for (int i = 0; i < SIDE; i++) for (int j = 0; j < SIDE; j++) {
			long h = mix(seed, i + 100, j + 100);
			boolean spawn = (i == SIDE / 2 || i == SIDE / 2 - 1) && (j == SIDE / 2 || j == SIDE / 2 - 1);
			Size size = spawn ? Size.VILLAGE : i % 4 == 1 && j % 4 == 1 ? Size.BIG : i % 2 == 1 && j % 2 == 1 ? Size.CITY : Size.VILLAGE;
			if (size == Size.VILLAGE && !spawn && Math.floorMod(h, 100) < 14) continue; // nothing here but road
			Faction f = null;
			double best = Double.MAX_VALUE;
			for (int k = 0; k < 16; k++) {
				if (owner[k] == null) continue;
				double d = Math.hypot(i + 0.5 - capital[k][0], j + 0.5 - capital[k][1]) + Math.floorMod(mix(seed, i * 31 + k, j), 100) / 90.0;
				if (d < best) {
					best = d;
					f = owner[k];
				}
			}
			if (spawn && f.hostileToStrangers()) f = Faction.FREE_CAMPS;
			int pad = spawn ? 180 : size.radius + 50, free = CELL - pad * 2;
			int x = i * CELL - HALF + pad + (int) Math.floorMod(h >>> 8, free), z = j * CELL - HALF + pad + (int) Math.floorMod(h >>> 24, free);
			if (spawn) { // close enough to walk to
				x = (i == SIDE / 2 ? 1 : -1) * (150 + (int) Math.floorMod(h >>> 8, 90));
				z = (j == SIDE / 2 ? 1 : -1) * (150 + (int) Math.floorMod(h >>> 24, 90));
			}
			Site s = new Site(i * SIDE + j, x, z, size, f, f.townName(h >>> 5), h);
			grid[i * SIDE + j] = s;
			sites.add(s);
		}
		// two towns must never share a name
		java.util.Set<String> used = new java.util.HashSet<>();
		String[] more = {"New ", "Old ", "Upper ", "Lower ", "East ", "West ", "Far ", "Little "};
		for (int i = 0; i < sites.size(); i++) {
			Site s = sites.get(i);
			String name = s.name;
			String plain = s.name.startsWith("Old ") || s.name.startsWith("The ") || s.name.startsWith("Our ") || s.name.startsWith("New ") ? s.name.substring(4) : s.name;
			for (int k = 0; used.contains(name); k++) name = more[(int) Math.floorMod((s.seed >>> 7) + k, more.length)] + plain + (k >= more.length ? " " + (k / more.length + 1) : "");
			used.add(name);
			if (!name.equals(s.name)) {
				Site t = new Site(s.id, s.x, s.z, s.size, s.home, name, s.seed);
				sites.set(i, t);
				grid[s.id] = t;
			}
		}
		for (Site s : sites) {
			int i = s.id / SIDE, j = s.id % SIDE;
			link(s, i, j, 1, 0);
			link(s, i, j, 0, 1);
			if (s.size == Size.BIG) link(s, i, j, 1, 1);
		}
	}

	private void link(Site s, int i, int j, int di, int dj) {
		for (int k = 1; k <= 2; k++) {
			Site t = cell(i + di * k, j + dj * k);
			if (t == null) continue;
			roads.add(new Road(s, t, (Math.floorMod(mix(seed, s.id, t.id), 100) - 50) * 0.9));
			return;
		}
	}

	/** The roads that run from city to city; the rest only join up villages. */
	public boolean main(Road r) {
		int ai = r.a.id / SIDE, aj = r.a.id % SIDE, bi = r.b.id / SIDE, bj = r.b.id % SIDE;
		return ai == bi && ai % 2 == 1 || aj == bj && aj % 2 == 1;
	}

	public Site cell(int i, int j) {
		return i < 0 || j < 0 || i >= SIDE || j >= SIDE ? null : grid[i * SIDE + j];
	}

	public Site byId(int id) {
		return id < 0 || id >= grid.length ? null : grid[id];
	}

	/** The nearest town's edge, if it is within reach. */
	public Site near(double x, double z, double margin) {
		int ci = Math.floorDiv((int) Math.floor(x) + HALF, CELL), cj = Math.floorDiv((int) Math.floor(z) + HALF, CELL);
		Site best = null;
		double least = margin;
		for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) {
			Site s = cell(ci + i, cj + j);
			if (s == null) continue;
			double d = s.distance(x, z) - s.size.radius;
			if (d <= least) {
				least = d;
				best = s;
			}
		}
		return best;
	}

	public Site nearest(double x, double z) {
		Site best = null;
		for (Site s : sites) if (best == null || s.distance(x, z) < best.distance(x, z)) best = s;
		return best;
	}

	/** Towns joined to this one by road. */
	public List<Site> neighbors(Site s) {
		List<Site> out = new ArrayList<>();
		for (Road r : roads) {
			if (r.a.id == s.id) out.add(r.b);
			else if (r.b.id == s.id) out.add(r.a);
		}
		return out;
	}

	public static boolean wild(double x, double z) {
		return Math.abs(x) > HALF || Math.abs(z) > HALF;
	}

	/** The level a town stands on: the middle of the ground around it, never under water. */
	/** The ground at one spot as the generator made it, whether or not anybody has been there. */
	public int surface(ServerWorld w, int x, int z) {
		var cm = w.getChunkManager();
		return cm.getChunkGenerator().getHeight(x, z, Heightmap.Type.WORLD_SURFACE_WG, w, cm.getNoiseConfig());
	}

	public int height(ServerWorld w, Site s) {
		return heights.computeIfAbsent(s.id, k -> {
			var cm = w.getChunkManager();
			int[] all = new int[9];
			int n = 0;
			for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++)
				all[n++] = cm.getChunkGenerator().getHeight(s.x + i * s.size.radius * 6 / 10, s.z + j * s.size.radius * 6 / 10, Heightmap.Type.WORLD_SURFACE_WG, w, cm.getNoiseConfig());
			Arrays.sort(all);
			return Math.max(w.getChunkManager().getChunkGenerator().getSeaLevel() + 1, Math.min(150, all[4]));
		});
	}
}
