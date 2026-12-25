package com.doctornowhere.client.model;

/**
 * A body that nobody is in any more. Every bone keeps its shape, hangs on the one it grew from, turns only as far as a joint
 * like that can, and lies on whatever is there. Plain numbers and nothing from the game, so that it can be tried out alone.
 */
public final class Ragdoll {
	/** What is solid close by. Six numbers for each box: the smaller corner, then the larger. */
	public interface Ground {
		/** @return how many boxes were written */
		int near(double x0, double y0, double z0, double x1, double y1, double z1, double[] into);

		/** How high water stands here, or a very low number. */
		double water(double x, double y, double z);
	}

	private static final int STEPS = 2, ROUNDS = 5;
	private static final float GRAVITY = 0.048F / (STEPS * STEPS), AIR = 0.992F;

	/** Where the numbers below are counted from. */
	public double ox, oy, oz;
	public final int bones, points;
	private final int[] parent, group, groupParent, pivotOf;
	private final int groups;
	/** The points of each group, and where they are on a body at rest, from their middle. */
	private final int[][] with;
	private final float[][] rest;
	private final float[][] low, high, startRel;
	private final float[] restBone, scale, pivot;
	/** x, y, z of every point: now, a moment ago, and as they were at the last whole tick. */
	public final float[] x, was, old;
	private final float[] mass, radius;
	/** Four numbers for the way each group is turned. */
	private final float[] q, qOld;
	private final double[] boxes = new double[6 * 160];
	private final float[] a = new float[9], t4 = new float[4], u4 = new float[4], v3 = new float[3];
	/** How much of the life is still in the muscles. It is gone in half a second. */
	private float tone = 1;
	private int calm, age;
	public boolean asleep;
	/** How hard it hit the ground in this tick, for the sound of it. */
	public float thud;
	/** Held by somebody: which point, and where the hand is. */
	private int held = -1;
	private float hx, hy, hz;
	private final int middle;

	/**
	 * @param parent for every bone, or -1; parents come first
	 * @param pivot where every bone is hinged, on a body at rest
	 * @param size how much bigger every bone is than it was sculpted, with everything on it
	 * @param tip the far end of every bone that nothing hangs on, or null
	 * @param thick how thick every bone is, from its middle
	 * @param whole how much bigger the whole body is
	 * @param at where every bone is as it dies: sixteen numbers, column by column, from the origin
	 */
	public Ragdoll(String[] name, int[] parent, float[] pivot, float[] size, float[][] tip, float[] thick, float whole, float[][] at, boolean twoLegs) {
		bones = parent.length;
		this.parent = parent;
		this.pivot = pivot;
		scale = new float[bones];
		restBone = new float[bones * 3];
		group = new int[bones];
		int[] top = new int[bones];
		int g = 0;
		float tall = 0.3F;
		for (int b = 0; b < bones; b++) tall = Math.max(tall, pivot[b * 3 + 1]);
		for (int b = 0; b < bones; b++) {
			int p = parent[b];
			scale[b] = (p < 0 ? whole : scale[p]) * size[b];
			for (int k = 0; k < 3; k++) restBone[b * 3 + k] = p < 0 ? pivot[b * 3 + k] * whole : restBone[p * 3 + k] + scale[p] * (pivot[b * 3 + k] - pivot[p * 3 + k]);
			boolean same = p >= 0 && far(pivot, b, pivot, p) < 0.045F * tall;
			if (same) group[b] = group[p];
			else {
				group[b] = g;
				top[g++] = b;
			}
		}
		groups = g;
		groupParent = new int[g];
		pivotOf = new int[g];
		int n = g;
		boolean[] parentOfSome = new boolean[g];
		for (int i = 0; i < g; i++) {
			int p = parent[top[i]];
			groupParent[i] = p < 0 ? -1 : group[p];
			if (p >= 0) parentOfSome[group[p]] = true;
			pivotOf[i] = i;
		}
		float[][] ends = new float[g][];
		int[] endBone = new int[g];
		for (int b = 0; b < bones; b++) if (tip[b] != null && !parentOfSome[group[b]]) {
			float[] e = ends[group[b]];
			if (e == null || dist(tip[b], pivot, top[group[b]]) > dist(e, pivot, top[group[b]])) {
				ends[group[b]] = tip[b];
				endBone[group[b]] = b;
			}
		}
		for (int i = 0; i < g; i++) if (ends[i] != null) n++;
		points = n;
		x = new float[n * 3];
		was = new float[n * 3];
		old = new float[n * 3];
		mass = new float[n];
		radius = new float[n];
		q = new float[g * 4];
		qOld = new float[g * 4];
		with = new int[g][];
		rest = new float[g][];
		low = new float[g][];
		high = new float[g][];
		startRel = new float[g][];
		float[] thin = new float[g];
		for (int b = 0; b < bones; b++) thin[group[b]] = Math.max(thin[group[b]], thick[b] * scale[b]);
		float[] restPoint = new float[n * 3];
		int e = g;
		int[] endOf = new int[g];
		for (int i = 0; i < g; i++) {
			int b = top[i];
			for (int k = 0; k < 3; k++) {
				restPoint[i * 3 + k] = restBone[b * 3 + k];
				x[i * 3 + k] = at[b][k] * pivot[b * 3] + at[b][4 + k] * pivot[b * 3 + 1] + at[b][8 + k] * pivot[b * 3 + 2] + at[b][12 + k];
			}
			radius[i] = groupParent[i] < 0 ? thin[i] : Math.min(thin[i], thin[groupParent[i]]);
			endOf[i] = -1;
			if (ends[i] == null) continue;
			int o = endBone[i];
			float[] s = ends[i].clone();
			// the end of a limb is as round as the limb is thick, so its middle is a little further in
			float dx = s[0] - pivot[b * 3], dy = s[1] - pivot[b * 3 + 1], dz = s[2] - pivot[b * 3 + 2], l = len(dx, dy, dz), in = l < 1e-4F ? 0 : Math.max(0.15F, 1 - thin[i] / scale[o] / l);
			s[0] = pivot[b * 3] + dx * in;
			s[1] = pivot[b * 3 + 1] + dy * in;
			s[2] = pivot[b * 3 + 2] + dz * in;
			for (int k = 0; k < 3; k++) {
				restPoint[e * 3 + k] = restBone[o * 3 + k] + scale[o] * (s[k] - pivot[o * 3 + k]);
				x[e * 3 + k] = at[o][k] * s[0] + at[o][4 + k] * s[1] + at[o][8 + k] * s[2] + at[o][12 + k];
			}
			radius[e] = thin[i];
			endOf[i] = e++;
		}
		int heavy = 0;
		for (int i = 0; i < g; i++) {
			java.util.List<Integer> mine = new java.util.ArrayList<>(java.util.List.of(i));
			for (int j = 0; j < g; j++) if (groupParent[j] == i) mine.add(j);
			if (endOf[i] >= 0) mine.add(endOf[i]);
			with[i] = mine.stream().mapToInt(v -> v).toArray();
			if (with[i].length > with[heavy].length) heavy = i;
			String called = name[top[i]];
			boolean limb = called.startsWith("fore") || called.startsWith("shin") || called.startsWith("hand") || called.matches(".*b(_[lr])?");
			for (int p : with[i]) mass[p] = Math.max(mass[p], limb ? 0.6F : with[i].length > 3 ? 2.6F : 1);
			limits(i, called, twoLegs);
			turned(at[top[i]], q, i);
		}
		middle = heavy;
		for (int i = 0; i < g; i++) {
			float m = 0, cx = 0, cy = 0, cz = 0;
			for (int p : with[i]) {
				m += mass[p];
				cx += mass[p] * restPoint[p * 3];
				cy += mass[p] * restPoint[p * 3 + 1];
				cz += mass[p] * restPoint[p * 3 + 2];
			}
			rest[i] = new float[with[i].length * 3 + 3];
			for (int j = 0; j < with[i].length; j++) {
				rest[i][j * 3] = restPoint[with[i][j] * 3] - cx / m;
				rest[i][j * 3 + 1] = restPoint[with[i][j] * 3 + 1] - cy / m;
				rest[i][j * 3 + 2] = restPoint[with[i][j] * 3 + 2] - cz / m;
			}
			int w = with[i].length * 3;
			rest[i][w] = restPoint[i * 3];
			rest[i][w + 1] = restPoint[i * 3 + 1];
			rest[i][w + 2] = restPoint[i * 3 + 2];
			if (groupParent[i] >= 0) {
				relative(q, groupParent[i], q, i, t4);
				startRel[i] = t4.clone();
			}
		}
		System.arraycopy(x, 0, was, 0, x.length);
		System.arraycopy(x, 0, old, 0, x.length);
		System.arraycopy(q, 0, qOld, 0, q.length);
		if (twoLegs) for (int i = 0; i < g; i++) if (name[top[i]].startsWith("shin")) { // the knees go first, and never both alike
			float[] m = at[0];
			float l = -(name[top[i]].endsWith("_l") ? 0.030F : 0.045F) / len(m[8], m[9], m[10]);
			push(i, m[8] * l, m[9] * l, m[10] * l);
		}
	}

	/** The far end of every bone that nothing hangs on. @param vertices eight numbers each, the first three are the place; @param boneOf four to a vertex, the first is the one it follows most */
	public static float[][] ends(int[] parent, float[] pivot, float[] vertices, byte[] boneOf) {
		int n = parent.length;
		boolean[] more = new boolean[n];
		for (int p : parent) if (p >= 0) more[p] = true;
		float[][] out = new float[n][];
		for (int b = 0; b < n; b++) {
			if (more[b]) continue;
			java.util.List<float[]> all = new java.util.ArrayList<>();
			for (int v = 0; v < vertices.length / 8; v++) if ((boneOf[v * 4] & 255) == b) {
				float x = vertices[v * 8], y = vertices[v * 8 + 1], z = vertices[v * 8 + 2];
				all.add(new float[]{x, y, z, len(x - pivot[b * 3], y - pivot[b * 3 + 1], z - pivot[b * 3 + 2])});
			}
			if (all.isEmpty()) continue;
			all.sort((p, q) -> Float.compare(q[3], p[3]));
			int k = Math.max(1, all.size() / 12);
			float[] t = new float[3];
			for (int i = 0; i < k; i++) for (int c = 0; c < 3; c++) t[c] += all.get(i)[c] / k;
			out[b] = t;
		}
		return out;
	}

	/** How thick every bone is: from its middle to the skin, the thin way through. */
	public static float[] thickness(int[] parent, float[] pivot, float[] vertices, byte[] boneOf, float[][] ends) {
		int n = parent.length;
		float[] out = new float[n];
		for (int b = 0; b < n; b++) {
			float ax = 0, ay = 0, az = 0;
			int kids = 0;
			for (int c = 0; c < n; c++) if (parent[c] == b && far(pivot, c, pivot, b) > 0.04F) {
				ax += pivot[c * 3] - pivot[b * 3];
				ay += pivot[c * 3 + 1] - pivot[b * 3 + 1];
				az += pivot[c * 3 + 2] - pivot[b * 3 + 2];
				kids++;
			}
			if (kids == 0 && ends[b] != null) {
				ax = ends[b][0] - pivot[b * 3];
				ay = ends[b][1] - pivot[b * 3 + 1];
				az = ends[b][2] - pivot[b * 3 + 2];
			}
			float l = len(ax, ay, az);
			if (l < 1e-3F) {
				ay = l = 1;
				ax = az = 0;
			}
			ax /= l;
			ay /= l;
			az /= l;
			// one direction across it and the other
			boolean flat = Math.abs(az) > 0.8F;
			float ux = flat ? az : ay, uy = flat ? 0 : -ax, uz = flat ? -ax : 0, k = Math.max(1e-4F, len(ux, uy, uz));
			ux /= k;
			uy /= k;
			uz /= k;
			float wx = ay * uz - az * uy, wy = az * ux - ax * uz, wz = ax * uy - ay * ux;
			java.util.List<Float> one = new java.util.ArrayList<>(), two = new java.util.ArrayList<>();
			for (int v = 0; v < vertices.length / 8; v++) if ((boneOf[v * 4] & 255) == b) {
				float x = vertices[v * 8] - pivot[b * 3], y = vertices[v * 8 + 1] - pivot[b * 3 + 1], z = vertices[v * 8 + 2] - pivot[b * 3 + 2];
				one.add(Math.abs(x * ux + y * uy + z * uz));
				two.add(Math.abs(x * wx + y * wy + z * wz));
			}
			if (one.isEmpty()) continue;
			java.util.Collections.sort(one);
			java.util.Collections.sort(two);
			out[b] = Math.max(0.02F, Math.min(one.get(one.size() * 7 / 10), two.get(two.size() * 7 / 10)));
		}
		return out;
	}

	private static float len(float x, float y, float z) {
		return (float) Math.sqrt(x * x + y * y + z * z);
	}

	private static float far(float[] a, int i, float[] b, int j) {
		return len(a[i * 3] - b[j * 3], a[i * 3 + 1] - b[j * 3 + 1], a[i * 3 + 2] - b[j * 3 + 2]);
	}

	private static float dist(float[] p, float[] b, int j) {
		return len(p[0] - b[j * 3], p[1] - b[j * 3 + 1], p[2] - b[j * 3 + 2]);
	}

	/** How far a joint like that goes. x: a hanging limb swings forward. y: turns left. z: to the left side. */
	private void limits(int g, String n, boolean two) {
		float side = n.endsWith("_l") ? 1 : n.endsWith("_r") ? -1 : 0;
		String s = side == 0 ? n : n.substring(0, n.length() - 2);
		float x0 = -1.0F, x1 = 1.0F, y = 0.7F, in = -0.9F, out = 0.9F;
		if (s.startsWith("jaw") || s.equals("bell") || s.equals("gun")) {
			x0 = -0.25F;
			x1 = 0.25F;
			y = 0.15F;
			in = -0.15F;
			out = 0.15F;
		} else if (s.equals("chest") || s.equals("abdomen")) {
			x0 = two ? -0.85F : -0.5F;
			x1 = 0.35F;
			y = 0.45F;
			in = -0.4F;
			out = 0.4F;
		} else if (s.startsWith("neck") || s.startsWith("head")) {
			x0 = -0.75F;
			x1 = 0.60F;
			y = 0.95F;
			in = -0.6F;
			out = 0.6F;
		} else if (s.startsWith("hand") || s.startsWith("foot")) {
			x0 = -0.7F;
			x1 = 0.7F;
			y = 0.4F;
			in = -0.4F;
			out = 0.4F;
		} else if (two && s.startsWith("arm")) {
			x0 = -0.9F;
			x1 = 2.6F;
			y = 1.0F;
			in = -0.35F;
			out = 2.0F;
		} else if (two && s.startsWith("fore")) {
			x0 = 0;
			x1 = 2.2F;
			y = 0.6F;
			in = -0.25F;
			out = 0.25F;
		} else if (two && s.equals("leg")) {
			x0 = -0.45F;
			x1 = 1.7F;
			y = 0.5F;
			in = -0.2F;
			out = 0.75F;
		} else if (two && s.equals("shin")) {
			x0 = -2.2F;
			x1 = 0;
			y = 0.25F;
			in = -0.12F;
			out = 0.12F;
		}
		low[g] = new float[]{x0, -y, side < 0 ? -out : in};
		high[g] = new float[]{x1, y, side < 0 ? -in : out};
	}

	// ---------------------------------------------------------------- pushing it about

	/** Everything moves with this, in blocks a tick. */
	public void push(float vx, float vy, float vz) {
		for (int p = 0; p < points; p++) push(p, vx, vy, vz);
		wake();
	}

	private void push(int p, float vx, float vy, float vz) {
		was[p * 3] -= vx / STEPS;
		was[p * 3 + 1] -= vy / STEPS;
		was[p * 3 + 2] -= vz / STEPS;
	}

	/** Something hits it here. What is close to the place gets most of it. */
	public void hit(double px, double py, double pz, float vx, float vy, float vz, float reach) {
		float ax = (float) (px - ox), ay = (float) (py - oy), az = (float) (pz - oz);
		for (int p = 0; p < points; p++) {
			float d = len(x[p * 3] - ax, x[p * 3 + 1] - ay, x[p * 3 + 2] - az), k = Math.max(0.16F, 1 - d / reach) / Math.max(0.7F, mass[p] * 0.6F);
			push(p, vx * k, vy * k, vz * k);
		}
		wake();
	}

	/** Away from the middle of an explosion, and up. */
	public void blast(double px, double py, double pz, float power) {
		float ax = (float) (px - ox), ay = (float) (py - oy), az = (float) (pz - oz), reach = power * 2.6F;
		boolean felt = false;
		for (int p = 0; p < points; p++) {
			float dx = x[p * 3] - ax, dy = x[p * 3 + 1] - ay + 0.5F, dz = x[p * 3 + 2] - az, d = Math.max(0.4F, len(dx, dy, dz));
			if (d > reach) continue;
			float k = Math.min(1.5F, power * 0.24F * (1 - d / reach)) / d;
			push(p, dx * k, dy * k + 0.10F * power * (1 - d / reach), dz * k);
			felt = true;
		}
		if (felt) wake();
	}

	public void wake() {
		calm = 0;
		asleep = false;
	}

	/** Takes hold of whatever is closest to here. A trunk is hard to get a hand round, so rather a wrist or an ankle. */
	public void grab(double px, double py, double pz) {
		float best = 1e9F, ax = (float) (px - ox), ay = (float) (py - oy), az = (float) (pz - oz);
		held = -1;
		for (int p = groups; p < points; p++) {
			float d = len(x[p * 3] - ax, x[p * 3 + 1] - ay, x[p * 3 + 2] - az) * (mass[p] > 0.6F ? 2.6F : 1); // by a hand or a foot, if there is one anywhere near
			if (d < best) {
				best = d;
				held = p;
			}
		}
		if (held < 0) held = middle;
		wake();
	}

	public double heldX() {
		return ox + x[held * 3];
	}

	public double heldY() {
		return oy + x[held * 3 + 1];
	}

	public double heldZ() {
		return oz + x[held * 3 + 2];
	}

	public boolean isHeld() {
		return held >= 0;
	}

	public void hand(double px, double py, double pz) {
		hx = (float) (px - ox);
		hy = (float) (py - oy);
		hz = (float) (pz - oz);
		wake();
	}

	public void drop() {
		held = -1;
		wake();
	}

	/** Somebody walks through it: an upright pillar that pushes. */
	public void kick(double px, double py, double pz, float wide, float high, float vx, float vz) {
		float ax = (float) (px - ox), ay = (float) (py - oy), az = (float) (pz - oz);
		boolean felt = false;
		for (int p = 0; p < points; p++) {
			float dx = x[p * 3] - ax, dz = x[p * 3 + 2] - az, y = x[p * 3 + 1] - ay, d = (float) Math.sqrt(dx * dx + dz * dz), r = wide + radius[p];
			if (d >= r || y < -0.3F || y > high) continue;
			float k = d < 1e-3F ? 0 : (r - d) * 0.22F / d;
			push(p, dx * k + vx * 0.25F, 0.01F, dz * k + vz * 0.25F);
			felt = true;
		}
		if (felt) wake();
	}

	public double middleX() {
		return ox + x[middle * 3];
	}

	public double middleY() {
		return oy + x[middle * 3 + 1];
	}

	public double middleZ() {
		return oz + x[middle * 3 + 2];
	}

	/** Moves all of it, without giving it any speed. */
	public void shift(float dx, float dy, float dz) {
		for (int p = 0; p < points; p++) {
			x[p * 3] += dx;
			x[p * 3 + 1] += dy;
			x[p * 3 + 2] += dz;
			was[p * 3] += dx;
			was[p * 3 + 1] += dy;
			was[p * 3 + 2] += dz;
		}
	}

	// ---------------------------------------------------------------- a twentieth of a second

	public void tick(Ground ground) {
		System.arraycopy(x, 0, old, 0, x.length);
		System.arraycopy(q, 0, qOld, 0, q.length);
		thud = 0;
		if (asleep) return;
		age++;
		float x0 = 1e9F, y0 = 1e9F, z0 = 1e9F, x1 = -1e9F, y1 = -1e9F, z1 = -1e9F;
		for (int p = 0; p < points; p++) {
			float r = radius[p] + 0.35F, vx = Math.abs(x[p * 3] - was[p * 3]) * STEPS, vy = Math.abs(x[p * 3 + 1] - was[p * 3 + 1]) * STEPS, vz = Math.abs(x[p * 3 + 2] - was[p * 3 + 2]) * STEPS;
			x0 = Math.min(x0, x[p * 3] - r - vx);
			y0 = Math.min(y0, x[p * 3 + 1] - r - vy);
			z0 = Math.min(z0, x[p * 3 + 2] - r - vz);
			x1 = Math.max(x1, x[p * 3] + r + vx);
			y1 = Math.max(y1, x[p * 3 + 1] + r + vy);
			z1 = Math.max(z1, x[p * 3 + 2] + r + vz);
		}
		int n = Math.min(boxes.length / 6, ground.near(ox + x0, oy + y0, oz + z0, ox + x1, oy + y1, oz + z1, boxes));
		double water = ground.water(ox + x[middle * 3], oy + x[middle * 3 + 1], oz + x[middle * 3 + 2]);
		tone = age > 11 ? 0 : 1 - age / 11F;
		for (int s = 0; s < STEPS; s++) {
			for (int p = 0; p < points; p++) {
				int i = p * 3;
				boolean wet = oy + x[i + 1] < water;
				float drag = wet ? 0.86F : AIR;
				float vx = (x[i] - was[i]) * drag, vy = (x[i + 1] - was[i + 1]) * drag, vz = (x[i + 2] - was[i + 2]) * drag, v = len(vx, vy, vz);
				if (v > 0.9F / STEPS * 2) { // nothing falls faster than that in here
					float k = 1.8F / STEPS / v;
					vx *= k;
					vy *= k;
					vz *= k;
				}
				was[i] = x[i];
				was[i + 1] = x[i + 1];
				was[i + 2] = x[i + 2];
				x[i] += vx;
				x[i + 1] += vy - (wet ? -0.25F * GRAVITY : GRAVITY);
				x[i + 2] += vz;
			}
			for (int r = 0; r < ROUNDS; r++) {
				if (held >= 0) hold();
				for (int g = 0; g < groups; g++) shape(g);
				for (int p = 0; p < points; p++) solid(p, n);
			}
		}
		float most = 0;
		for (int p = 0; p < points; p++) most = Math.max(most, len(x[p * 3] - old[p * 3], x[p * 3 + 1] - old[p * 3 + 1], x[p * 3 + 2] - old[p * 3 + 2]));
		calm = most < 0.012F && held < 0 ? calm + 1 : 0;
		if (calm > 12 || age > 20 * 14 && most < 0.05F && held < 0) {
			asleep = true;
			System.arraycopy(x, 0, was, 0, x.length);
		} else if (calm > 4) for (int i = 0; i < x.length; i++) was[i] += (x[i] - was[i]) * 0.5F; // coming to rest
	}

	private void hold() {
		int i = held * 3;
		float dx = hx - x[i], dy = hy - x[i + 1], dz = hz - x[i + 2], d = len(dx, dy, dz), k = d < 0.35F ? 1 : 0.35F / d;
		x[i] += dx * k;
		x[i + 1] += dy * k;
		x[i + 2] += dz * k;
	}

	/** Puts the points of one bone back into the shape it has. */
	private void shape(int g) {
		int[] w = with[g];
		float[] r = rest[g];
		float m = 0, cx = 0, cy = 0, cz = 0;
		for (int p : w) {
			float k = p == held ? mass[p] * 8 : mass[p];
			m += k;
			cx += k * x[p * 3];
			cy += k * x[p * 3 + 1];
			cz += k * x[p * 3 + 2];
		}
		cx /= m;
		cy /= m;
		cz /= m;
		java.util.Arrays.fill(a, 0);
		float rx = 0, ry = 0, rz = 0;
		if (held >= 0) for (int j = 0; j < w.length; j++) if (w[j] == held) { // the middle has moved towards the hand
			float k = mass[held] * 7 / m;
			rx = r[j * 3] * k;
			ry = r[j * 3 + 1] * k;
			rz = r[j * 3 + 2] * k;
		}
		for (int j = 0; j < w.length; j++) {
			int p = w[j];
			float k = p == held ? mass[p] * 8 : mass[p], dx = (x[p * 3] - cx) * k, dy = (x[p * 3 + 1] - cy) * k, dz = (x[p * 3 + 2] - cz) * k, sx = r[j * 3] - rx, sy = r[j * 3 + 1] - ry, sz = r[j * 3 + 2] - rz;
			a[0] += dx * sx;
			a[1] += dy * sx;
			a[2] += dz * sx;
			a[3] += dx * sy;
			a[4] += dy * sy;
			a[5] += dz * sy;
			a[6] += dx * sz;
			a[7] += dy * sz;
			a[8] += dz * sz;
		}
		turn(g);
		if (groupParent[g] >= 0) joint(g);
		int o = g * 4;
		for (int j = 0; j < w.length; j++) {
			int p = w[j] * 3;
			rotate(q, o, r[j * 3] - rx, r[j * 3 + 1] - ry, r[j * 3 + 2] - rz, v3);
			x[p] += cx + v3[0] - x[p];
			x[p + 1] += cy + v3[1] - x[p + 1];
			x[p + 2] += cz + v3[2] - x[p + 2];
		}
	}

	/** The turn that fits the points best, starting from the last one, so that a limb never spins about itself for no reason. */
	private void turn(int g) {
		int o = g * 4;
		for (int i = 0; i < 6; i++) {
			float qx = q[o], qy = q[o + 1], qz = q[o + 2], qw = q[o + 3];
			float r00 = 1 - 2 * (qy * qy + qz * qz), r10 = 2 * (qx * qy + qz * qw), r20 = 2 * (qx * qz - qy * qw);
			float r01 = 2 * (qx * qy - qz * qw), r11 = 1 - 2 * (qx * qx + qz * qz), r21 = 2 * (qy * qz + qx * qw);
			float r02 = 2 * (qx * qz + qy * qw), r12 = 2 * (qy * qz - qx * qw), r22 = 1 - 2 * (qx * qx + qy * qy);
			float wx = r10 * a[2] - r20 * a[1] + r11 * a[5] - r21 * a[4] + r12 * a[8] - r22 * a[7];
			float wy = r20 * a[0] - r00 * a[2] + r21 * a[3] - r01 * a[5] + r22 * a[6] - r02 * a[8];
			float wz = r00 * a[1] - r10 * a[0] + r01 * a[4] - r11 * a[3] + r02 * a[7] - r12 * a[6];
			float d = Math.abs(r00 * a[0] + r10 * a[1] + r20 * a[2] + r01 * a[3] + r11 * a[4] + r21 * a[5] + r02 * a[6] + r12 * a[7] + r22 * a[8]) + 1e-9F;
			wx /= d;
			wy /= d;
			wz /= d;
			float w = len(wx, wy, wz);
			if (w < 1e-5F) return;
			float half = Math.min(w, 1.2F) / 2, s = (float) Math.sin(half) / w;
			mul(wx * s, wy * s, wz * s, (float) Math.cos(half), qx, qy, qz, qw, q, o);
		}
	}

	/** Keeps a joint within what it can do. */
	private void joint(int g) {
		int up = groupParent[g];
		relative(q, up, q, g, t4);
		if (t4[3] < 0) for (int k = 0; k < 4; k++) t4[k] = -t4[k];
		float s = len(t4[0], t4[1], t4[2]), angle = 2 * (float) Math.atan2(s, t4[3]), k = s < 1e-6F ? 2 : angle / s;
		float vx = t4[0] * k, vy = t4[1] * k, vz = t4[2] * k;
		float nx = Math.max(low[g][0], Math.min(high[g][0], vx)), ny = Math.max(low[g][1], Math.min(high[g][1], vy)), nz = Math.max(low[g][2], Math.min(high[g][2], vz));
		boolean over = nx != vx || ny != vy || nz != vz;
		if (over) { // most of the way back at once, the rest over the next rounds, so that nothing snaps
			nx = vx + (nx - vx) * 0.7F;
			ny = vy + (ny - vy) * 0.7F;
			nz = vz + (nz - vz) * 0.7F;
			angle = len(nx, ny, nz);
			s = angle < 1e-6F ? 0.5F : (float) Math.sin(angle / 2) / angle;
			t4[0] = nx * s;
			t4[1] = ny * s;
			t4[2] = nz * s;
			t4[3] = (float) Math.cos(angle / 2);
		}
		if (tone > 0) { // the last of them goes out of it
			float[] f = startRel[g];
			float h = 0.16F * tone, sign = t4[0] * f[0] + t4[1] * f[1] + t4[2] * f[2] + t4[3] * f[3] < 0 ? -1 : 1, l = 0;
			for (int i = 0; i < 4; i++) {
				t4[i] += (f[i] * sign - t4[i]) * h;
				l += t4[i] * t4[i];
			}
			l = (float) Math.sqrt(l);
			for (int i = 0; i < 4; i++) t4[i] /= l;
			over = true;
		}
		if (over) mul(q[up * 4], q[up * 4 + 1], q[up * 4 + 2], q[up * 4 + 3], t4[0], t4[1], t4[2], t4[3], q, g * 4);
	}

	/** Out of whatever it is in, the shortest way, and slower along it. */
	private void solid(int p, int n) {
		int i = p * 3;
		float r = radius[p];
		for (int b = 0; b < n; b++) {
			int o = b * 6;
			float x0 = (float) (boxes[o] - ox) - r, y0 = (float) (boxes[o + 1] - oy) - r, z0 = (float) (boxes[o + 2] - oz) - r, x1 = (float) (boxes[o + 3] - ox) + r, y1 = (float) (boxes[o + 4] - oy) + r, z1 = (float) (boxes[o + 5] - oz) + r;
			if (x[i] <= x0 || x[i] >= x1 || x[i + 1] <= y0 || x[i + 1] >= y1 || x[i + 2] <= z0 || x[i + 2] >= z1) continue;
			// not to a side that the next block closes off: up first, if it came from there
			float up = y1 - x[i + 1], down = x[i + 1] - y0, west = x[i] - x0, east = x1 - x[i], north = x[i + 2] - z0, south = z1 - x[i + 2];
			float side = Math.min(Math.min(west, east), Math.min(north, south));
			boolean above = was[i + 1] >= y1 - 0.02F - r * 0.5F || up < side + 0.001F;
			float nx = 0, ny = 0, nz = 0;
			if (above && up < r + 0.62F || up <= Math.min(side, down)) {
				ny = 1;
				float v = (was[i + 1] - x[i + 1]) * STEPS;
				if (v > thud && mass[p] > 1) thud = v;
				x[i + 1] = y1;
			} else if (down < side) {
				ny = -1;
				x[i + 1] = y0;
			} else if (side == west) {
				nx = -1;
				x[i] = x0;
			} else if (side == east) {
				nx = 1;
				x[i] = x1;
			} else if (side == north) {
				nz = -1;
				x[i + 2] = z0;
			} else {
				nz = 1;
				x[i + 2] = z1;
			}
			float grip = held >= 0 ? 0.10F : 0.24F;
			if (nx == 0) was[i] += (x[i] - was[i]) * grip;
			else was[i] = x[i];
			if (ny == 0) was[i + 1] += (x[i + 1] - was[i + 1]) * grip * 0.5F;
			else was[i + 1] = x[i + 1];
			if (nz == 0) was[i + 2] += (x[i + 2] - was[i + 2]) * grip;
			else was[i + 2] = x[i + 2];
		}
	}

	// ---------------------------------------------------------------- what to draw

	/** Where every bone is, sixteen numbers each, column by column, from the origin. @param part how far between the last tick and this one */
	public void pose(float part, float[][] into) {
		for (int b = 0; b < bones; b++) {
			int g = group[b], o = g * 4, w = with[g].length * 3;
			float sign = q[o] * qOld[o] + q[o + 1] * qOld[o + 1] + q[o + 2] * qOld[o + 2] + q[o + 3] * qOld[o + 3] < 0 ? -1 : 1, l = 0;
			for (int k = 0; k < 4; k++) {
				u4[k] = qOld[o + k] * sign + (q[o + k] - qOld[o + k] * sign) * part;
				l += u4[k] * u4[k];
			}
			l = (float) Math.sqrt(l);
			float qx = u4[0] / l, qy = u4[1] / l, qz = u4[2] / l, qw = u4[3] / l, s = scale[b];
			float[] m = into[b];
			m[0] = (1 - 2 * (qy * qy + qz * qz)) * s;
			m[1] = 2 * (qx * qy + qz * qw) * s;
			m[2] = 2 * (qx * qz - qy * qw) * s;
			m[4] = 2 * (qx * qy - qz * qw) * s;
			m[5] = (1 - 2 * (qx * qx + qz * qz)) * s;
			m[6] = 2 * (qy * qz + qx * qw) * s;
			m[8] = 2 * (qx * qz + qy * qw) * s;
			m[9] = 2 * (qy * qz - qx * qw) * s;
			m[10] = (1 - 2 * (qx * qx + qy * qy)) * s;
			m[3] = m[7] = m[11] = 0;
			m[15] = 1;
			// the hinge is where the point is; the bone's own hinge may be a little further along
			float dx = (restBone[b * 3] - rest[g][w]) / s - pivot[b * 3], dy = (restBone[b * 3 + 1] - rest[g][w + 1]) / s - pivot[b * 3 + 1], dz = (restBone[b * 3 + 2] - rest[g][w + 2]) / s - pivot[b * 3 + 2];
			for (int k = 0; k < 3; k++) m[12 + k] = old[g * 3 + k] + (x[g * 3 + k] - old[g * 3 + k]) * part + m[k] * dx + m[4 + k] * dy + m[8 + k] * dz;
		}
	}

	// ---------------------------------------------------------------- turning things

	private static void mul(float ax, float ay, float az, float aw, float bx, float by, float bz, float bw, float[] to, int o) {
		float x = aw * bx + ax * bw + ay * bz - az * by, y = aw * by - ax * bz + ay * bw + az * bx, z = aw * bz + ax * by - ay * bx + az * bw, w = aw * bw - ax * bx - ay * by - az * bz;
		float l = 1 / (float) Math.sqrt(x * x + y * y + z * z + w * w);
		to[o] = x * l;
		to[o + 1] = y * l;
		to[o + 2] = z * l;
		to[o + 3] = w * l;
	}

	/** How the second is turned, seen from the first. */
	private static void relative(float[] a, int i, float[] b, int j, float[] to) {
		mul(-a[i * 4], -a[i * 4 + 1], -a[i * 4 + 2], a[i * 4 + 3], b[j * 4], b[j * 4 + 1], b[j * 4 + 2], b[j * 4 + 3], to, 0);
	}

	private static void rotate(float[] q, int o, float x, float y, float z, float[] to) {
		float a = q[o], b = q[o + 1], c = q[o + 2], w = q[o + 3], tx = 2 * (b * z - c * y), ty = 2 * (c * x - a * z), tz = 2 * (a * y - b * x);
		to[0] = x + w * tx + b * tz - c * ty;
		to[1] = y + w * ty + c * tx - a * tz;
		to[2] = z + w * tz + a * ty - b * tx;
	}

	/** The turn in a matrix, whatever its size. */
	private static void turned(float[] m, float[] to, int g) {
		float s = len(m[0], m[1], m[2]), a = m[0] / s, b = m[1] / s, c = m[2] / s, d = m[4] / s, e = m[5] / s, f = m[6] / s, h = m[8] / s, i = m[9] / s, j = m[10] / s, x, y, z, w, t = a + e + j;
		if (t > 0) {
			float r = (float) Math.sqrt(t + 1) * 2;
			w = r / 4;
			x = (f - i) / r;
			y = (h - c) / r;
			z = (b - d) / r;
		} else if (a > e && a > j) {
			float r = (float) Math.sqrt(1 + a - e - j) * 2;
			w = (f - i) / r;
			x = r / 4;
			y = (d + b) / r;
			z = (h + c) / r;
		} else if (e > j) {
			float r = (float) Math.sqrt(1 + e - a - j) * 2;
			w = (h - c) / r;
			x = (d + b) / r;
			y = r / 4;
			z = (i + f) / r;
		} else {
			float r = (float) Math.sqrt(1 + j - a - e) * 2;
			w = (b - d) / r;
			x = (h + c) / r;
			y = (i + f) / r;
			z = r / 4;
		}
		mul(0, 0, 0, 1, x, y, z, w, to, g * 4);
	}
}
