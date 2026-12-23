package com.doctornowhere.client.render;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Draws the war map's ground the way an army surveyor would have: washed colors for what grows there, light from the north
 * west on the hills, inked coasts, faint contours, and small drawings of trees, dunes and peaks. Knows nothing about the
 * game, takes numbers and gives back pixels, so it can run on a thread of its own.
 */
public final class LandPainter {
	/** Tiles each way, kinds of ground each way in a tile, blocks to one, and the shape of the ground that has been walked. */
	public static final int SIDE = 16, N = 64, STEP = 10, ALL = SIDE * N, WALKS = 80, WALK = 128, HALF = 5120;
	/** Heights arrive counted from here, so the sea is always at the same number whatever world it is. */
	public static final float SEA = 32.5F;
	private static final int[] GROUND = {0xB7AC7A, 0x8E9462, 0x5E6744, 0xA6AA70, 0x77866A, 0xBCC2BA, 0xD8D8D0, 0x72843F, 0x7B7A50, 0xD8BF85,
			0xBCA35E, 0xB5714A, 0x989184, 0xDDDCD6, 0xA8B47C, 0x9D8693, 0xC79C9E, 0xDCCB9C, 0xA9A67E, 0xC9CCC6, 0xAFAFA4};

	public static final class In {
		public final boolean[] have = new boolean[SIDE * SIDE];
		/** Heights are half as fine as the kinds of ground. */
		public final byte[] high = new byte[ALL * ALL / 4], kind = new byte[ALL * ALL];
		public long[] walked;
		/** x, z and how far around it the land is known. */
		public final List<double[]> known = new ArrayList<>();
		/** x, z and the radius nothing is drawn in, because a town is. */
		public final List<double[]> towns = new ArrayList<>();
		/** The ones between cities, and the rest, which are only drawn on the close view. */
		public final List<int[]> main = new ArrayList<>(), roads = new ArrayList<>();
		public int pixels = 2048;
	}

	public static final class Out {
		public int w, h;
		/** The north west corner, and blocks to a pixel. */
		public double x0, z0, scale;
		public int[] pixels;
		/** Fewer pixels and only the main roads, for when the whole war is on the sheet. */
		public int[] small;
		public int smallW, smallH;
	}

	private final In in;
	private int w, h;
	private double x0, z0, s;
	private int[] px;
	private float[] hi;

	private LandPainter(In in) {
		this.in = in;
	}

	/** @return null when nothing is known yet */
	public static Out paint(In in) {
		return new LandPainter(in).all();
	}

	private static float noise(double x, double y, int seed) {
		int xi = (int) Math.floor(x), yi = (int) Math.floor(y);
		float fx = (float) (x - xi), fy = (float) (y - yi);
		fx = fx * fx * (3 - 2 * fx);
		fy = fy * fy * (3 - 2 * fy);
		float a = hash(xi, yi, seed), b = hash(xi + 1, yi, seed), c = hash(xi, yi + 1, seed), d = hash(xi + 1, yi + 1, seed);
		return a + (b - a) * fx + (c - a + (a - b - c + d) * fx) * fy;
	}

	private static float hash(int x, int y, int seed) {
		int n = x * 374761393 + y * 668265263 + seed * 1274126177;
		n = (n ^ n >>> 13) * 1103515245;
		return ((n ^ n >>> 16) & 0xFFFF) / 65535F;
	}

	private static float clamp(float v) {
		return v < 0 ? 0 : v > 1 ? 1 : v;
	}

	private static int mix(int a, int b, float t) {
		t = clamp(t);
		int r = (int) ((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * t), g = (int) ((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * t), l = (int) ((a & 255) + ((b & 255) - (a & 255)) * t);
		return r << 16 | g << 8 | l;
	}

	private static int lit(int c, float k) {
		return Math.min(255, (int) ((c >> 16 & 255) * k)) << 16 | Math.min(255, (int) ((c >> 8 & 255) * k)) << 8 | Math.min(255, (int) ((c & 255) * k));
	}

	private Out all() {
		int tx0 = SIDE, tz0 = SIDE, tx1 = -1, tz1 = -1;
		for (int t = 0; t < in.have.length; t++) if (in.have[t]) {
			tx0 = Math.min(tx0, t % SIDE);
			tx1 = Math.max(tx1, t % SIDE);
			tz0 = Math.min(tz0, t / SIDE);
			tz1 = Math.max(tz1, t / SIDE);
		}
		if (tx1 < 0) return null;
		int tile = N * STEP;
		x0 = tx0 * tile - HALF;
		z0 = tz0 * tile - HALF;
		double wide = (tx1 - tx0 + 1) * tile, tall = (tz1 - tz0 + 1) * tile;
		s = Math.max(1.6, Math.max(wide, tall) / in.pixels);
		w = (int) (wide / s);
		h = (int) (tall / s);
		px = new int[w * h];
		float[] grid = heights();
		byte[] kinds = ground();
		float[] mask = mask();
		hi = new float[w * h];
		smooth(grid);
		wash(kinds);
		coast();
		for (int[] r : in.main) road(r, 1);
		things(grid, kinds);
		int[] far = null;
		if (!in.roads.isEmpty()) {
			far = px.clone();
			for (int[] r : in.roads) road(r, 0.72);
		}
		int[] close = px;
		Out o = new Out();
		int part = s < 3 ? 2 : 1;
		if (far != null) {
			px = far;
			edges(mask);
			o.small = small(part);
			px = close;
			edges(mask);
		} else {
			edges(mask);
			o.small = small(part);
		}
		o.smallW = w / part;
		o.smallH = h / part;
		o.w = w;
		o.h = h;
		o.x0 = x0;
		o.z0 = z0;
		o.scale = s;
		o.pixels = px;
		return o;
	}

	/** The heights, with land nobody has surveyed filled in from the nearest edge so slopes do not end in a cliff. */
	private float[] heights() {
		int half = ALL / 2, m = N / 2;
		float[] c = new float[half * half];
		for (int j = 0; j < half; j++) for (int i = 0; i < half; i++) {
			int a = i, b = j;
			if (!in.have[j / m * SIDE + i / m]) {
				int best = Integer.MAX_VALUE;
				for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
					int tx = i / m + dx, tz = j / m + dz;
					if (tx < 0 || tz < 0 || tx >= SIDE || tz >= SIDE || !in.have[tz * SIDE + tx]) continue;
					int ni = Math.max(tx * m, Math.min(tx * m + m - 1, i)), nj = Math.max(tz * m, Math.min(tz * m + m - 1, j)), d = Math.abs(ni - i) + Math.abs(nj - j);
					if (d < best) {
						best = d;
						a = ni;
						b = nj;
					}
				}
			}
			c[j * half + i] = in.high[b * half + a] & 255;
		}
		float[] g = new float[ALL * ALL];
		for (int j = 0; j < ALL; j++) for (int i = 0; i < ALL; i++) {
			int a = Math.max(0, (i - 1) / 2), b = Math.max(0, (j - 1) / 2), a1 = Math.min(half - 1, a + 1), b1 = Math.min(half - 1, b + 1);
			float u = clamp((i + 0.5F) / 2 - 0.5F - a), v = clamp((j + 0.5F) / 2 - 0.5F - b);
			float h = (c[b * half + a] * (1 - u) + c[b * half + a1] * u) * (1 - v) + (c[b1 * half + a] * (1 - u) + c[b1 * half + a1] * u) * v;
			int k = in.kind[j * ALL + i];
			if ((k == 18 || k == 19) && h > SEA - 2.5F && h < SEA + 12 && in.have[j / N * SIDE + i / N]) h = SEA - 2.5F; // a river runs here even if no height fell on it
			g[j * ALL + i] = h;
		}
		return g;
	}

	/** What grows where, with the water's own kinds replaced by the nearest bank. */
	private byte[] ground() {
		int n = ALL;
		byte[] k = in.kind.clone();
		for (int pass = 0; pass < 9; pass++) {
			byte[] was = k.clone();
			for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) {
				byte v = was[j * n + i];
				if (v != 18 && v != 19) continue;
				for (int d = 0; d < 4; d++) {
					int a = i + (d == 0 ? 1 : d == 1 ? -1 : 0), b = j + (d == 2 ? 1 : d == 3 ? -1 : 0);
					if (a < 0 || b < 0 || a >= n || b >= n) continue;
					byte o = was[b * n + a];
					if (o != 18 && o != 19) {
						k[j * n + i] = o;
						break;
					}
				}
			}
		}
		return k;
	}

	/** How well each patch of land is known, before the edge is torn. */
	private float[] mask() {
		int n = ALL / 4, c = STEP * 4;
		float[] m = new float[n * n];
		for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) {
			if (!in.have[j / (N / 4) * SIDE + i / (N / 4)]) continue;
			double x = (i + 0.5) * c - HALF, z = (j + 0.5) * c - HALF;
			float v = 0;
			if (in.walked != null) {
				int a = Math.min(WALKS - 1, (i * c + c / 2) / WALK), b = Math.min(WALKS - 1, (j * c + c / 2) / WALK), q = b * WALKS + a;
				if ((in.walked[q >> 6] >> (q & 63) & 1) != 0) v = 1;
			}
			for (double[] t : in.known) {
				if (v >= 1) break;
				double d = Math.hypot(t[0] - x, t[1] - z);
				if (d < t[2]) v = Math.max(v, (float) Math.min(1, (t[2] - d) / 90));
			}
			m[j * n + i] = v;
		}
		int q = N / 4; // land that is known but not surveyed yet ends softly, not along a ruler
		float[] sure = m.clone();
		for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) if (sure[j * n + i] > 0) for (int d = 1; d <= 3; d++) for (int e = 0; e < 8; e++) {
			int a = i + (e < 3 ? -d : e < 5 ? 0 : d), b = j + (e == 0 || e == 3 || e == 5 ? -d : e == 1 || e == 6 ? 0 : d);
			if (a >= 0 && b >= 0 && a < n && b < n && !in.have[b / q * SIDE + a / q]) m[j * n + i] = Math.min(m[j * n + i], (d - 1) / 3F + 0.1F);
		}
		for (int pass = 0; pass < 2; pass++) {
			float[] o = m.clone();
			for (int j = 1; j < n - 1; j++) for (int i = 1; i < n - 1; i++) m[j * n + i] = (o[j * n + i] * 2 + o[j * n + i - 1] + o[j * n + i + 1] + o[(j - 1) * n + i] + o[(j + 1) * n + i]) / 6;
		}
		return m;
	}

	/** A soft curve through the heights, for every pixel. */
	private void smooth(float[] g) {
		int[] cx = new int[w];
		float[][] wx = new float[w][];
		for (int i = 0; i < w; i++) {
			double u = (x0 + (i + 0.5) * s + HALF) / STEP - 0.5;
			cx[i] = (int) Math.floor(u);
			wx[i] = spline((float) (u - cx[i]));
		}
		float[] row = new float[ALL];
		for (int j = 0; j < h; j++) {
			double v = (z0 + (j + 0.5) * s + HALF) / STEP - 0.5;
			int cz = (int) Math.floor(v);
			float[] wz = spline((float) (v - cz));
			int from = Math.max(0, cx[0] - 1), to = Math.min(ALL - 1, cx[w - 1] + 2);
			for (int i = from; i <= to; i++) {
				float t = 0;
				for (int k = 0; k < 4; k++) t += wz[k] * g[Math.max(0, Math.min(ALL - 1, cz - 1 + k)) * ALL + i];
				row[i] = t;
			}
			for (int i = 0; i < w; i++) {
				float t = 0;
				for (int k = 0; k < 4; k++) t += wx[i][k] * row[Math.max(0, Math.min(ALL - 1, cx[i] - 1 + k))];
				hi[j * w + i] = t;
			}
		}
	}

	private static float[] spline(float t) {
		float a = 1 - t;
		return new float[]{a * a * a / 6, (3 * t * t * t - 6 * t * t + 4) / 6, (-3 * t * t * t + 3 * t * t + 3 * t + 1) / 6, t * t * t / 6};
	}

	private void wash(byte[] kinds) {
		int n = ALL;
		float step = (float) s;
		for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) {
			int p = j * w + i;
			float v = hi[p];
			double x = x0 + (i + 0.5) * s, z = z0 + (j + 0.5) * s;
			float grain = noise(x / 5, z / 5, 1) * 0.6F + noise(x / 17, z / 17, 2) * 0.9F + noise(x / 90, z / 90, 3) * 1.5F; // 0 to 3
			if (v < SEA) {
				float deep = clamp((SEA - v) / 24);
				int c = mix(0x8FA39C, 0x46605F, (float) Math.sqrt(deep));
				px[p] = lit(c, 0.94F + 0.05F * grain);
				continue;
			}
			// blend the four nearest kinds of ground, with the border between them wandering
			double jx = (noise(x / 26, z / 26, 5) - 0.5) * 46 + (noise(x / 9, z / 9, 7) - 0.5) * 16, jz = (noise(x / 26, z / 26, 6) - 0.5) * 46 + (noise(x / 9, z / 9, 8) - 0.5) * 16;
			double u = (x + jx + HALF) / STEP - 0.5, t = (z + jz + HALF) / STEP - 0.5;
			int a = (int) Math.floor(u), b = (int) Math.floor(t);
			float fu = (float) (u - a), ft = (float) (t - b);
			int c = mix(mix(paint(kinds, n, a, b), paint(kinds, n, a + 1, b), fu), mix(paint(kinds, n, a, b + 1), paint(kinds, n, a + 1, b + 1), fu), ft);
			float up = v - SEA;
			c = mix(c, 0xCFC6B2, clamp((up - 45) / 110) * 0.75F); // the higher, the barer
			c = mix(c, 0xF1EFE9, clamp((up - 105 + grain * 8) / 16) * 0.85F); // and snow on what is highest
			float l = hi[i > 0 ? p - 1 : p], r = hi[i < w - 1 ? p + 1 : p], o = hi[j > 0 ? p - w : p], q = hi[j < h - 1 ? p + w : p];
			float gx = (r - l) / (2 * step), gz = (q - o) / (2 * step);
			float rough = clamp((Math.abs(gx) + Math.abs(gz)) * 2.2F);
			gx += (noise(x / 7, z / 7, 11) - 0.5F) * 0.36F * rough;
			gz += (noise(x / 7, z / 7, 12) - 0.5F) * 0.36F * rough;
			float len = (float) Math.sqrt(gx * gx * 4 + gz * gz * 4 + 1);
			float light = (gx * 2 * 0.62F + gz * 2 * 0.62F + 0.72F) / len; // sun low in the north west
			float shade = 0.62F + 0.52F * clamp(light);
			c = lit(c, shade * (0.93F + 0.05F * grain));
			if (light < 0.3F) c = mix(c, 0x3A3436, (0.3F - light) * 0.55F);
			// faint lines around the hills, every thirty-second block of height
			int here = (int) Math.floor(up / 32);
			if (up > 0 && (Math.floor((r - SEA) / 32) != here || Math.floor((q - SEA) / 32) != here)) c = mix(c, 0x4A3322, 0.2F);
			px[p] = c;
		}
	}

	private static int paint(byte[] k, int n, int i, int j) {
		int v = k[Math.max(0, Math.min(n - 1, j)) * n + Math.max(0, Math.min(n - 1, i))];
		return GROUND[v < 0 || v >= GROUND.length ? 0 : v];
	}

	/** Ink along the shore, and lines in the water that follow it out. */
	private void coast() {
		int[] near = new int[w * h];
		int far = 60;
		Arrays.fill(near, far);
		for (int p = 0; p < near.length; p++) if (hi[p] >= SEA) near[p] = 0;
		for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) {
			int p = j * w + i, v = near[p];
			if (i > 0) v = Math.min(v, near[p - 1] + 3);
			if (j > 0) v = Math.min(v, near[p - w] + 3);
			if (i > 0 && j > 0) v = Math.min(v, near[p - w - 1] + 4);
			if (i < w - 1 && j > 0) v = Math.min(v, near[p - w + 1] + 4);
			near[p] = v;
		}
		for (int j = h - 1; j >= 0; j--) for (int i = w - 1; i >= 0; i--) {
			int p = j * w + i, v = near[p];
			if (i < w - 1) v = Math.min(v, near[p + 1] + 3);
			if (j < h - 1) v = Math.min(v, near[p + w] + 3);
			if (i < w - 1 && j < h - 1) v = Math.min(v, near[p + w + 1] + 4);
			if (i > 0 && j < h - 1) v = Math.min(v, near[p + w - 1] + 4);
			near[p] = v;
		}
		for (int p = 0; p < near.length; p++) {
			int d = near[p];
			if (d == 0) {
				int i = p % w, j = p / w;
				if (i > 0 && near[p - 1] > 0 || i < w - 1 && near[p + 1] > 0 || j > 0 && near[p - w] > 0 || j < h - 1 && near[p + w] > 0) px[p] = mix(px[p], 0x2A2420, 0.72F);
			} else if (d <= 4) px[p] = mix(px[p], 0x26302F, 0.5F);
			else if (d >= 13 && d < 16) px[p] = mix(px[p], 0x24383A, 0.34F);
			else if (d >= 26 && d < 29) px[p] = mix(px[p], 0x24383A, 0.22F);
			else if (d >= 42 && d < 45) px[p] = mix(px[p], 0x24383A, 0.12F);
		}
	}

	private void road(int[] r, double big) {
		double wide = Math.max(3.2, 10 / s) * big, in = Math.max(1.7, 6 / s) * big;
		for (int pass = 0; pass < 2; pass++) for (int k = 0; k + 3 < r.length; k += 2) {
			line((r[k] - x0) / s, (r[k + 1] - z0) / s, (r[k + 2] - x0) / s, (r[k + 3] - z0) / s, pass == 0 ? wide : in, pass == 0 ? 0x3A2A1C : 0x94744A, pass == 0 ? 0.7F : 0.95F);
		}
	}

	private void line(double ax, double ay, double bx, double by, double wide, int color, float a) {
		double r = wide / 2, dx = bx - ax, dy = by - ay, len = dx * dx + dy * dy;
		int i0 = (int) Math.max(0, Math.floor(Math.min(ax, bx) - r - 1)), i1 = (int) Math.min(w - 1, Math.ceil(Math.max(ax, bx) + r + 1));
		int j0 = (int) Math.max(0, Math.floor(Math.min(ay, by) - r - 1)), j1 = (int) Math.min(h - 1, Math.ceil(Math.max(ay, by) + r + 1));
		for (int j = j0; j <= j1; j++) for (int i = i0; i <= i1; i++) {
			double x = i + 0.5, y = j + 0.5, t = len == 0 ? 0 : Math.max(0, Math.min(1, ((x - ax) * dx + (y - ay) * dy) / len));
			float c = clamp((float) (r + 0.5 - Math.hypot(x - ax - dx * t, y - ay - dy * t)));
			if (c > 0) px[j * w + i] = mix(px[j * w + i], color, c * a);
		}
	}

	private void blob(double x, double y, double rx, double ry, int color, float a) {
		for (int j = (int) Math.max(0, y - ry - 1); j <= Math.min(h - 1, y + ry + 1); j++) for (int i = (int) Math.max(0, x - rx - 1); i <= Math.min(w - 1, x + rx + 1); i++) {
			double d = Math.hypot((i + 0.5 - x) / rx, (j + 0.5 - y) / ry);
			float c = clamp((float) ((1 - d) * Math.min(rx, ry) + 0.5));
			if (c > 0) px[j * w + i] = mix(px[j * w + i], color, c * a);
		}
	}

	/** A filled shape, its points going round. */
	private void shape(int color, float a, double... q) {
		double x1 = 1e9, y1 = 1e9, x2 = -1e9, y2 = -1e9;
		for (int k = 0; k < q.length; k += 2) {
			x1 = Math.min(x1, q[k]);
			x2 = Math.max(x2, q[k]);
			y1 = Math.min(y1, q[k + 1]);
			y2 = Math.max(y2, q[k + 1]);
		}
		for (int j = (int) Math.max(0, y1); j <= Math.min(h - 1, y2); j++) for (int i = (int) Math.max(0, x1); i <= Math.min(w - 1, x2); i++) {
			int in = 0;
			for (int k = 0; k < 9; k++) {
				double x = i + (k % 3 + 0.5) / 3, y = j + (k / 3 + 0.5) / 3;
				boolean c = false;
				for (int m = 0, l = q.length - 2; m < q.length; l = m, m += 2) if (q[m + 1] > y != q[l + 1] > y && x < (q[l] - q[m]) * (y - q[m + 1]) / (q[l + 1] - q[m + 1]) + q[m]) c = !c;
				if (c) in++;
			}
			if (in > 0) px[j * w + i] = mix(px[j * w + i], color, a * in / 9F);
		}
	}

	private record Thing(double x, double y, double size, int what, float r) {}

	/** Trees, dunes, reeds and peaks, from the far side of the sheet to the near one. */
	private void things(float[] g, byte[] kinds) {
		List<Thing> all = new ArrayList<>();
		int cell = 9, n = ALL;
		boolean[] taken = new boolean[ALL * ALL];
		// peaks stand where nothing around them is higher
		int gx0 = (int) ((x0 + HALF) / STEP), gz0 = (int) ((z0 + HALF) / STEP), gx1 = gx0 + (int) (w * s / STEP), gz1 = gz0 + (int) (h * s / STEP);
		for (int j = Math.max(gz0, cell); j < Math.min(gz1, ALL - cell); j++) for (int i = Math.max(gx0, cell); i < Math.min(gx1, ALL - cell); i++) {
			float v = g[j * ALL + i];
			if (v - SEA < 34) continue;
			boolean top = true;
			float low = v;
			for (int b = -cell; b <= cell && top; b += 1) for (int a = -cell; a <= cell; a += 1) {
				float o = g[(j + b) * ALL + i + a];
				if (o > v || o == v && (b < 0 || b == 0 && a < 0)) {
					top = false;
					break;
				}
				low = Math.min(low, o);
			}
			if (!top || v - low < 22) continue;
			double x = i * STEP + STEP / 2.0 - HALF, z = j * STEP + STEP / 2.0 - HALF;
			if (busy(x, z, 40)) continue;
			double size = Math.min(150, 46 + (v - SEA) * 0.62);
			int ground = kinds[j * n + i];
			all.add(new Thing(x, z + size * 0.35, size, ground == 9 || ground == 11 || ground == 10 ? 101 : v - SEA > 82 || ground == 5 || ground == 6 || ground == 13 || ground == 19 ? 102 : 100, hash(i, j, 21)));
			for (int b = -4; b <= 4; b++) for (int a = -5; a <= 5; a++) taken[Math.max(0, Math.min(ALL - 1, j + b)) * ALL + Math.max(0, Math.min(ALL - 1, i + a))] = true;
		}
		double gap = Math.max(26, 8.5 * s);
		for (int j = (int) Math.floor(z0 / gap); j * gap < z0 + h * s; j++) for (int i = (int) Math.floor(x0 / gap); i * gap < x0 + w * s; i++) {
			float r = hash(i, j, 31);
			double x = (i + 0.15 + 0.7 * hash(i, j, 32) + (j & 1) * 0.5) * gap, z = (j + 0.2 + 0.6 * hash(i, j, 33)) * gap;
			int a = (int) ((x + HALF) / STEP), b = (int) ((z + HALF) / STEP);
			if (a < 1 || b < 1 || a >= ALL - 1 || b >= ALL - 1 || g[b * ALL + a] < SEA + 0.6F || taken[b * ALL + a]) continue;
			int k = kinds[b * n + a];
			float chance = switch (k) {
				case 1, 3, 4, 5, 7, 16, 20 -> 0.86F;
				case 2 -> 1F;
				case 8 -> 0.55F;
				case 9, 10 -> 0.2F;
				case 11 -> 0.22F;
				case 12 -> 0.3F;
				case 0, 14 -> 0.09F;
				case 15 -> 0.4F;
				default -> 0F;
			};
			if (k != 2 && chance > 0.5F) chance *= clamp(noise(x / 150, z / 150, 40) * 2.6F - 0.25F); // clearings
			if (r > chance || busy(x, z, 14)) continue;
			if (g[b * ALL + a] - SEA > 88) continue;
			all.add(new Thing(x, z, gap * (0.92 + 0.3 * hash(i, j, 34)), k, hash(i, j, 35)));
		}
		all.sort(java.util.Comparator.comparingDouble(Thing::y));
		for (Thing t : all) draw(t);
	}

	private boolean busy(double x, double z, double more) {
		for (double[] t : in.towns) if (Math.hypot(t[0] - x, t[1] - z) < t[2] + more) return true;
		for (int m = 0, all = in.main.size() + in.roads.size(); m < all; m++) {
			int[] r = m < in.main.size() ? in.main.get(m) : in.roads.get(m - in.main.size());
			if (x < Math.min(r[0], r[r.length - 2]) - 260 || x > Math.max(r[0], r[r.length - 2]) + 260 || z < Math.min(r[1], r[r.length - 1]) - 260 || z > Math.max(r[1], r[r.length - 1]) + 260) continue;
			for (int k = 0; k + 3 < r.length; k += 2) {
				double dx = r[k + 2] - r[k], dz = r[k + 3] - r[k + 1], t = Math.max(0, Math.min(1, ((x - r[k]) * dx + (z - r[k + 1]) * dz) / Math.max(1, dx * dx + dz * dz)));
				if (Math.hypot(x - r[k] - dx * t, z - r[k + 1] - dz * t) < more) return true;
			}
		}
		return false;
	}

	private void draw(Thing t) {
		double x = (t.x - x0) / s, y = (t.y - z0) / s, k = t.size / s;
		int ink = 0x2C241C;
		switch (t.what) {
			case 1, 3, 7, 16, 20, 2, 0, 14 -> { // round trees
				int leaf = switch (t.what) {
					case 2 -> 0x3F4A30;
					case 3 -> 0x8F9A5A;
					case 7 -> 0x4F6A2C;
					case 16 -> 0xBE8288;
					case 20 -> 0x8E8F86;
					case 14 -> 0x7F9054;
					default -> 0x6A7544;
				};
				if (t.r > 0.6F) leaf = lit(leaf, 0.9F);
				double r = k * 0.36;
				blob(x + r * 0.5, y + r * 0.25, r * 1.15, r * 0.5, 0x2A2418, 0.35F);
				line(x, y, x, y - r * 0.8, Math.max(1, k * 0.1), t.what == 3 ? 0xCFC8B8 : 0x3C2C1E, 0.95F);
				blob(x, y - r * 1.35, r + 0.7, r + 0.7, ink, 0.85F);
				blob(x, y - r * 1.35, r, r, leaf, 1);
				blob(x - r * 0.3, y - r * 1.65, r * 0.5, r * 0.45, lit(leaf, 1.28F), 0.8F);
			}
			case 4, 5 -> { // firs
				int leaf = t.what == 5 ? 0x5C6E64 : t.r > 0.5F ? 0x4C5E45 : 0x55684B;
				double r = k * 0.3, top = y - k * 0.95;
				blob(x + r * 0.7, y, r * 1.2, r * 0.45, 0x2A2418, 0.35F);
				shape(ink, 0.85F, x - r - 0.9, y + 0.5, x, top - 1.4, x + r + 0.9, y + 0.5);
				shape(leaf, 1, x - r, y, x, top, x + r, y);
				shape(lit(leaf, 0.74F), 0.9F, x + r * 0.1, y, x, top, x + r, y);
				if (t.what == 5) shape(0xE8E8E2, 0.9F, x - r * 0.5, top + k * 0.45, x, top, x + r * 0.42, top + k * 0.42, x, top + k * 0.32);
			}
			case 8 -> { // reeds, and a dead tree now and then
				if (t.r > 0.7F) dead(x, y, k);
				else {
					line(x - k * 0.35, y, x + k * 0.35, y, 1, 0x3A4030, 0.5F);
					for (int i = -1; i <= 1; i++) line(x + i * k * 0.16, y, x + i * k * 0.24, y - k * 0.38, 1, 0x3E4426, 0.85F);
				}
			}
			case 9 -> { // dunes
				double r = k * 0.55;
				for (int i = 0; i < 5; i++) line(x - r + i * r * 0.4, y - Math.sin(i / 5.0 * Math.PI) * k * 0.22, x - r + (i + 1) * r * 0.4, y - Math.sin((i + 1) / 5.0 * Math.PI) * k * 0.22, 1, 0x7A5C30, 0.7F);
				line(x - r * 0.2, y - k * 0.1, x + r * 0.7, y + k * 0.04, 1, 0x7A5C30, 0.35F);
			}
			case 10 -> { // flat trees
				line(x, y, x + k * 0.05, y - k * 0.5, 1.1, 0x3C2C1E, 0.95F);
				blob(x, y - k * 0.55, k * 0.4 + 0.6, k * 0.13 + 0.6, ink, 0.8F);
				blob(x, y - k * 0.55, k * 0.4, k * 0.13, 0x7F7A3A, 1);
			}
			case 11 -> { // tables of rock
				double r = k * 0.55, u = k * 0.5;
				shape(ink, 0.8F, x - r - 0.8, y + 0.6, x - r * 0.65 - 0.8, y - u - 0.8, x + r * 0.55 + 0.8, y - u - 0.8, x + r + 0.8, y + 0.6);
				shape(0xBE7448, 1, x - r, y, x - r * 0.65, y - u, x + r * 0.55, y - u, x + r, y);
				shape(0x8A4A2C, 0.9F, x + r * 0.15, y, x + r * 0.1, y - u, x + r * 0.55, y - u, x + r, y);
				line(x - r * 0.85, y - u * 0.4, x + r * 0.85, y - u * 0.4, 1, 0x6A3420, 0.5F);
			}
			case 12 -> { // loose rock
				blob(x, y, k * 0.2 + 0.6, k * 0.14 + 0.6, ink, 0.7F);
				blob(x, y, k * 0.2, k * 0.14, 0xA49C8E, 1);
				blob(x + k * 0.3, y + k * 0.08, k * 0.12, k * 0.09, 0x7C7468, 0.9F);
			}
			case 15 -> { // mushrooms
				line(x, y, x, y - k * 0.3, Math.max(1, k * 0.12), 0xD8CCBC, 0.95F);
				blob(x, y - k * 0.35, k * 0.27, k * 0.17, 0x8C3A34, 1);
			}
			case 100, 101, 102 -> peak(t, x, y, k);
			default -> { }
		}
	}

	private void dead(double x, double y, double k) {
		line(x, y, x, y - k * 0.75, Math.max(1, k * 0.08), 0x2E2620, 0.9F);
		line(x, y - k * 0.4, x + k * 0.26, y - k * 0.68, 1, 0x2E2620, 0.85F);
		line(x, y - k * 0.5, x - k * 0.22, y - k * 0.74, 1, 0x2E2620, 0.85F);
	}

	private void peak(Thing t, double x, double y, double k) {
		double u = k * 0.86, l = k * 0.62, r = k * 0.58, tip = x + (t.r - 0.5) * k * 0.14;
		int sun = t.what == 101 ? 0xC79A66 : 0xB0A794, dark = t.what == 101 ? 0x7C4E32 : 0x5E574F, ink = 0x241D18;
		blob(x + r * 0.35, y, r * 1.25, k * 0.14, 0x2A2418, 0.28F);
		// a shoulder behind it
		double sx = x + (t.r > 0.5F ? 1 : -1) * k * 0.44, sh = u * 0.58;
		shape(ink, 0.8F, sx - l * 0.6 - 0.8, y + 0.4, sx, y - sh - 1.2, sx + r * 0.6 + 0.8, y + 0.4);
		shape(lit(sun, 0.94F), 1, sx - l * 0.6, y, sx, y - sh, sx + r * 0.6, y);
		shape(dark, 0.85F, sx + r * 0.05, y, sx, y - sh, sx + r * 0.6, y);
		shape(ink, 0.9F, x - l - 1, y + 0.8, x - l * 0.45, y - u * 0.52 - 1, tip, y - u - 1.6, x + r * 0.42 + 1, y - u * 0.5 - 0.8, x + r + 1, y + 0.8);
		shape(sun, 1, x - l, y, x - l * 0.45, y - u * 0.52, tip, y - u, x + r * 0.42, y - u * 0.5, x + r, y);
		shape(dark, 0.92F, x + r * 0.12, y, x - l * 0.02, y - u * 0.34, x + r * 0.12, y - u * 0.6, tip, y - u, x + r * 0.42, y - u * 0.5, x + r, y);
		if (t.what == 102) {
			shape(0xF4F2EC, 1, x - l * 0.33, y - u * 0.62, tip, y - u, x + r * 0.26, y - u * 0.68, x + r * 0.13, y - u * 0.6, x + r * 0.03, y - u * 0.72, x - l * 0.12, y - u * 0.56);
			shape(0xB9BCC0, 0.9F, x + r * 0.06, y - u * 0.72, tip, y - u, x + r * 0.26, y - u * 0.68, x + r * 0.13, y - u * 0.6);
		}
		for (int i = 0; i < 4; i++) { // hatching down the dark side
			double f = 0.2 + i * 0.2;
			line(tip + (x + r * 0.5 - tip) * f + r * 0.05, y - u + u * f * 0.98, tip + (x + r * 0.5 - tip) * f + r * 0.16, y - u + u * (f + 0.17), 1, ink, 0.42F);
			if (i < 3) line(x - l * (0.3 + i * 0.16), y - u * (0.5 - i * 0.14), x - l * (0.36 + i * 0.16), y - u * (0.34 - i * 0.13), 1, ink, 0.22F);
		}
	}

	/** Where knowledge ends the paper shows, and the wash stops in a torn, darker line. */
	private void edges(float[] m) {
		int n = ALL / 4, c = STEP * 4;
		for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) {
			double x = x0 + (i + 0.5) * s, z = z0 + (j + 0.5) * s, u = (x + HALF) / c - 0.5, v = (z + HALF) / c - 0.5;
			int a = Math.max(0, Math.min(n - 2, (int) Math.floor(u))), b = Math.max(0, Math.min(n - 2, (int) Math.floor(v)));
			float fu = clamp((float) (u - a)), fv = clamp((float) (v - b));
			float k = (m[b * n + a] * (1 - fu) + m[b * n + a + 1] * fu) * (1 - fv) + (m[(b + 1) * n + a] * (1 - fu) + m[(b + 1) * n + a + 1] * fu) * fv;
			int p = j * w + i;
			if (k >= 0.999F) {
				px[p] |= 0xFF000000;
				continue;
			}
			k += (noise(x / 70, z / 70, 51) - 0.5F) * 0.42F + (noise(x / 19, z / 19, 52) - 0.5F) * 0.2F;
			float e = (k - 0.42F) / 0.3F; // 0 at the edge, 1 where it is certain
			if (e <= 0) {
				px[p] = 0;
				continue;
			}
			int d = mix(px[p], 0x4A3826, (1 - clamp(e * 2.4F)) * 0.6F);
			px[p] = (int) (255 * clamp(e * 1.6F + 0.12F)) << 24 | d;
		}
	}

	private int[] small(int part) {
		if (part == 1) return px.clone();
		int a = w / part, b = h / part;
		int[] o = new int[a * b];
		for (int j = 0; j < b; j++) for (int i = 0; i < a; i++) {
			int r = 0, g = 0, l = 0, k = 0;
			for (int q = 0; q < part * part; q++) {
				int c = px[(j * part + q / part) * w + i * part + q % part], f = c >>> 24;
				r += (c >> 16 & 255) * f;
				g += (c >> 8 & 255) * f;
				l += (c & 255) * f;
				k += f;
			}
			o[j * a + i] = k == 0 ? 0 : k / (part * part) << 24 | r / k << 16 | g / k << 8 | l / k;
		}
		return o;
	}

	/**
	 * Fewer borders: a town on its own in somebody else's country keeps its flag and gets no border, so the lines on the map are
	 * the ones that matter.
	 * @param keep towns whose color has to be seen whatever is around them
	 */
	public static int[] calm(double[] x, double[] z, int[] who, boolean[] keep) {
		int n = x.length;
		int[] out = who.clone();
		for (int pass = 0; pass < 2; pass++) {
			int[] was = out.clone();
			for (int i = 0; i < n; i++) {
				if (keep[i]) continue;
				int friends = 0, others = 0, around = Integer.MIN_VALUE, votes = 0;
				for (int j = 0; j < n; j++) {
					if (j == i || Math.hypot(x[i] - x[j], z[i] - z[j]) > 800) continue;
					if (was[j] == was[i]) friends++;
					else {
						others++;
						if (votes == 0) around = was[j];
						votes += was[j] == around ? 1 : -1;
					}
				}
				if (friends == 0 && others > 1) out[i] = around;
			}
		}
		return out;
	}

	/**
	 * Whose land it is: a thin wash in each side's color that gets strong toward the border, and ink where two of them meet.
	 * @param step blocks to a pixel
	 * @param who the owner at each town; below zero is nobody
	 */
	public static int[] sides(Out land, int w, int h, double x0, double z0, double step, double[] x, double[] z, int[] who, int[] colors) {
		int[] out = new int[w * h];
		int part = 32;
		int[] near = new int[x.length];
		double reach = 1500 + part * step;
		for (int pj = 0; pj < h; pj += part) for (int pi = 0; pi < w; pi += part) {
			int n = 0;
			double mx = x0 + (pi + part / 2.0) * step, mz = z0 + (pj + part / 2.0) * step;
			for (int k = 0; k < x.length; k++) if (Math.abs(x[k] - mx) < reach && Math.abs(z[k] - mz) < reach) near[n++] = k;
			if (n == 0) continue;
			for (int j = pj; j < Math.min(h, pj + part); j++) for (int i = pi; i < Math.min(w, pi + part); i++) {
				double wx = x0 + (i + 0.5) * step, wz = z0 + (j + 0.5) * step;
				double ax = wx + 80 * Math.sin(wz * 0.006) + 34 * Math.sin(wz * 0.019 + 2) + (noise(wx / 40, wz / 40, 61) - 0.5F) * 34, az = wz + 80 * Math.sin(wx * 0.0055 + 1) + 34 * Math.sin(wx * 0.021) + (noise(wx / 40, wz / 40, 62) - 0.5F) * 34;
				double best = Double.MAX_VALUE, other = Double.MAX_VALUE;
				int b = -1;
				for (int m = 0; m < n; m++) {
					int k = near[m];
					double d = (ax - x[k]) * (ax - x[k]) + (az - z[k]) * (az - z[k]);
					if (d < best) {
						if (b >= 0 && who[k] != who[b]) other = best;
						best = d;
						b = k;
					} else if (d < other && who[k] != who[b]) other = d;
				}
				double d1 = Math.sqrt(best), gap = other == Double.MAX_VALUE ? 1e6 : (Math.sqrt(other) - d1) / 2;
				float fade = clamp((float) (1.2 - d1 / 640));
				int o = who[b];
				if (fade <= 0 || o == -1 && gap > 10) continue;
				int c = o == -2 ? 0x120C0C : o < 0 || o >= colors.length ? 0x2A2A2A : colors[o];
				fade *= (land.pixels[Math.min(land.h - 1, (int) ((wz - land.z0) / land.scale)) * land.w + Math.min(land.w - 1, (int) ((wx - land.x0) / land.scale))] >>> 24) / 255F; // only as far as the drawing goes
				float wash = o == -1 ? 0 : (float) ((o == -2 ? 105 : 46) + 135 * Math.exp(-gap / 34)), line = clamp((float) ((Math.max(5, step * 1.3) - gap) / Math.max(2.5, step) + 0.5));
				out[j * w + i] = (int) ((wash + (228 - wash) * line) * fade) << 24 | mix(c, lit(c, 0.3F), line);
			}
		}
		return out;
	}
}
