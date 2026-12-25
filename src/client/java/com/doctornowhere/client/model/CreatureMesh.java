package com.doctornowhere.client.model;

import com.doctornowhere.entity.Creature;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.Map;

/** A smooth sculpted body bent by a skeleton. Every vertex follows up to four bones. Written by tools/sculpt.py. */
public final class CreatureMesh {
	private final Map<String, Integer> names = new HashMap<>();
	private final int[] parent;
	private final float[] pivot;
	private final float[] vertices; // x y z nx ny nz u v
	private final byte[] boneOf;
	private final byte[] weightOf;
	private final Shape whole;
	/** The same body with fewer and fewer corners, for when it is so far away that nobody could tell. Made in the background. */
	private volatile Shape[] rough = {};
	private static final float[] ROUGH = {0.045F, 0.10F};
	/** Where every bone is, whatever the pose says: somebody else has worked it out. */
	private float[][] forced;
	private final float[] rotation;
	private final float[] offset;
	private final Matrix4f[] pose;
	/** Turned after everything else, for limbs that have to end up somewhere. */
	private final Quaternionf[] extra;
	private final float[] size;
	private final Map<String, float[]> tips = new HashMap<>();

	private CreatureMesh(DataInputStream in) throws IOException {
		int bones = in.readInt(), verts = in.readInt(), faces = in.readInt();
		parent = new int[bones];
		pivot = new float[bones * 3];
		rotation = new float[bones * 3];
		offset = new float[bones * 3];
		pose = new Matrix4f[bones];
		extra = new Quaternionf[bones];
		size = new float[bones];
		java.util.Arrays.fill(size, 1);
		for (int i = 0; i < bones; i++) {
			names.put(new String(in.readNBytes(in.readUnsignedShort()), java.nio.charset.StandardCharsets.UTF_8), i);
			parent[i] = in.readInt();
			for (int k = 0; k < 3; k++) pivot[i * 3 + k] = in.readFloat();
			pose[i] = new Matrix4f();
			extra[i] = new Quaternionf();
		}
		vertices = new float[verts * 8];
		for (int i = 0; i < vertices.length; i++) vertices[i] = in.readFloat();
		boneOf = in.readNBytes(verts * 4);
		weightOf = in.readNBytes(verts * 4);
		int[] all = new int[faces * 3];
		for (int i = 0; i < all.length; i++) all[i] = in.readInt();
		byte[] glows = in.readNBytes(faces);
		// a face that hangs on a left and a right limb at once would be drawn out like a thread between them
		String[] called = new String[bones];
		names.forEach((k, v) -> called[v] = k);
		int kept = 0;
		boolean[] keep = new boolean[faces];
		for (int i = 0; i < faces; i++) {
			boolean l = false, rr = false;
			for (int k = 0; k < 3; k++) {
				String b = called[boneOf[all[i * 3 + k] * 4] & 255];
				l |= b != null && b.endsWith("_l");
				rr |= b != null && b.endsWith("_r");
			}
			if (keep[i] = !(l && rr)) kept++;
		}
		int[] triangles = new int[kept * 3];
		byte[] glow = new byte[kept];
		for (int i = 0, k = 0; i < faces; i++) if (keep[i]) {
			System.arraycopy(all, i * 3, triangles, k * 3, 3);
			glow[k++] = glows[i];
		}
		whole = new Shape(triangles, glow, null, null);
		if (kept > 3000) net.minecraft.util.Util.getMainWorkerExecutor().execute(() -> {
			Shape[] made = new Shape[ROUGH.length];
			for (int i = 0; i < made.length; i++) made[i] = simpler(triangles, glow, ROUGH[i]);
			rough = made;
		});
	}

	// ---------------------------------------------------------------- what is drawn, and how much of it

	/**
	 * The faces of a body the way the graphics card gets them. It only takes squares, so two triangles that share an edge go
	 * as one: the same picture for half the corners. Loose pieces are sorted by size, so that the ones smaller than a pixel can be left out.
	 */
	public final class Shape {
		private final int[] use;
		private final int[][] quads = new int[3][];
		private final float[][] big = new float[3][];
		/** From far away every square has one color, taken from the middle of what used to be there. */
		private final float[][] tone = new float[3][];

		private Shape(int[] tri, byte[] glow, int[] use, float[] uv) {
			this.use = use;
			int n = tri.length / 3;
			float[] size = pieces(tri);
			int[] partner = pair(tri, glow);
			java.util.List<int[]> made = new java.util.ArrayList<>();
			for (int i = 0; i < n; i++) if (partner[i] < 0) made.add(new int[]{i, tri[i * 3], tri[i * 3 + 1], tri[i * 3 + 2], tri[i * 3 + 2]});
			else if (partner[i] > i) made.add(square(tri, i, partner[i]));
			made.sort((p, q) -> Float.compare(size[q[0]], size[p[0]]));
			for (int part = 0; part < 3; part++) {
				int want = part;
				java.util.List<int[]> some = made.stream().filter(q -> want == 0 || (glow[q[0]] != 0) == (want == 2)).toList();
				quads[part] = new int[some.size() * 4];
				big[part] = new float[some.size()];
				if (uv != null) tone[part] = new float[some.size() * 2];
				for (int i = 0; i < some.size(); i++) {
					System.arraycopy(some.get(i), 1, quads[part], i * 4, 4);
					big[part][i] = size[some.get(i)[0]];
					if (uv != null) System.arraycopy(uv, some.get(i)[0] * 2, tone[part], i * 2, 2);
				}
			}
		}

		/** How many of them are worth drawing when anything under this size, in blocks, cannot be seen. */
		public int count(int part, float small) {
			float[] b = big[part];
			if (small <= 0 || b.length == 0 || b[b.length - 1] >= small) return b.length;
			int from = 0, to = b.length;
			while (from < to) {
				int m = from + to >>> 1;
				if (b[m] >= small) from = m + 1;
				else to = m;
			}
			return from;
		}
	}

	private static int root(int[] up, int i) {
		while (up[i] != i) i = up[i] = up[up[i]];
		return i;
	}

	private record Spot(int x, int y, int z) {}

	/** For every triangle, how big the loose piece is that it belongs to: the middle one of its three sides, since a thin stick is lost first. */
	private float[] pieces(int[] tri) {
		int n = vertices.length / 8;
		int[] up = new int[n];
		Map<Spot, Integer> at = new HashMap<>();
		for (int i = 0; i < n; i++) {
			Integer same = at.putIfAbsent(new Spot(Math.round(vertices[i * 8] * 4096), Math.round(vertices[i * 8 + 1] * 4096), Math.round(vertices[i * 8 + 2] * 4096)), i);
			up[i] = same == null ? i : same;
		}
		for (int i = 0; i < tri.length; i += 3) {
			int a = root(up, tri[i]);
			up[root(up, tri[i + 1])] = a;
			up[root(up, tri[i + 2])] = a;
		}
		float[] lo = new float[n * 3], hi = new float[n * 3];
		java.util.Arrays.fill(lo, 1e9F);
		java.util.Arrays.fill(hi, -1e9F);
		for (int v : tri) {
			int o = root(up, v);
			for (int k = 0; k < 3; k++) {
				lo[o * 3 + k] = Math.min(lo[o * 3 + k], vertices[v * 8 + k]);
				hi[o * 3 + k] = Math.max(hi[o * 3 + k], vertices[v * 8 + k]);
			}
		}
		float[] size = new float[tri.length / 3];
		for (int i = 0; i < size.length; i++) {
			int o = root(up, tri[i * 3]);
			float a = hi[o * 3] - lo[o * 3], b = hi[o * 3 + 1] - lo[o * 3 + 1], c = hi[o * 3 + 2] - lo[o * 3 + 2];
			size[i] = Math.max(Math.min(a, b), Math.min(Math.max(a, b), c));
		}
		return size;
	}

	/** Finds every triangle a neighbor to go with. Those with the fewest to choose from go first, so that few are left over. */
	private int[] pair(int[] tri, byte[] glow) {
		int n = tri.length / 3;
		Map<Long, Integer> edge = new HashMap<>();
		for (int i = 0; i < n; i++) for (int k = 0; k < 3; k++) edge.putIfAbsent((long) tri[i * 3 + k] << 32 | tri[i * 3 + (k + 1) % 3], i);
		int[] next = new int[n * 3], partner = new int[n], free = new int[n];
		java.util.Arrays.fill(partner, -1);
		for (int i = 0; i < n; i++) for (int k = 0; k < 3; k++) {
			Integer o = edge.get((long) tri[i * 3 + (k + 1) % 3] << 32 | tri[i * 3 + k]);
			boolean fits = o != null && o != i && glow[o] == glow[i] && boneOf[tri[o * 3] * 4] == boneOf[tri[i * 3] * 4];
			next[i * 3 + k] = fits ? o : -1;
			if (fits) free[i]++;
		}
		java.util.ArrayDeque<Integer> last = new java.util.ArrayDeque<>();
		for (int i = 0; i < n; i++) if (free[i] == 1) last.add(i);
		for (int at = 0; at < n || !last.isEmpty(); ) {
			int i = last.isEmpty() ? at++ : last.poll();
			if (partner[i] >= 0) continue;
			int best = -1;
			for (int k = 0; k < 3; k++) {
				int o = next[i * 3 + k];
				if (o >= 0 && partner[o] < 0 && back(next, o, i) && (best < 0 || free[o] < free[best])) best = o;
			}
			if (best < 0) continue;
			partner[i] = best;
			partner[best] = i;
			for (int t : new int[]{i, best}) for (int k = 0; k < 3; k++) {
				int o = next[t * 3 + k];
				if (o >= 0 && partner[o] < 0 && --free[o] == 1) last.add(o);
			}
		}
		return partner;
	}

	private static boolean back(int[] next, int from, int to) {
		return next[from * 3] == to || next[from * 3 + 1] == to || next[from * 3 + 2] == to;
	}

	/** The four corners of two triangles, in the order that gives the same two triangles back. */
	private static int[] square(int[] tri, int i, int o) {
		for (int k = 0; k < 3; k++) {
			int a = tri[i * 3 + k], b = tri[i * 3 + (k + 1) % 3], c = tri[i * 3 + (k + 2) % 3];
			for (int j = 0; j < 3; j++) if (tri[o * 3 + j] == b && tri[o * 3 + (j + 1) % 3] == a) return new int[]{i, b, c, a, tri[o * 3 + (j + 2) % 3]};
		}
		throw new IllegalStateException("these two do not touch");
	}

	private record Corner(int x, int y, int z, int bone) {}

	/** Everything within one little box becomes one corner, as long as it hangs on the same bone. */
	private Shape simpler(int[] tri, byte[] glow, float cell) {
		int n = vertices.length / 8;
		Map<Corner, Integer> best = new HashMap<>();
		Map<Corner, Float> near = new HashMap<>();
		Corner[] of = new Corner[n];
		for (int v = 0; v < n; v++) {
			float x = vertices[v * 8] / cell, y = vertices[v * 8 + 1] / cell, z = vertices[v * 8 + 2] / cell;
			Corner c = of[v] = new Corner((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z), boneOf[v * 4]);
			float dx = x - c.x - 0.5F, dy = y - c.y - 0.5F, dz = z - c.z - 0.5F, d = dx * dx + dy * dy + dz * dz;
			if (d < near.getOrDefault(c, 9F)) {
				near.put(c, d);
				best.put(c, v);
			}
		}
		java.util.Set<Spot> seen = new java.util.HashSet<>();
		int[] left = new int[tri.length];
		byte[] lit = new byte[glow.length];
		float[] uv = new float[glow.length * 2];
		int k = 0;
		for (int i = 0; i < tri.length; i += 3) {
			int a = best.get(of[tri[i]]), b = best.get(of[tri[i + 1]]), c = best.get(of[tri[i + 2]]);
			if (a == b || b == c || a == c) continue;
			int lo = Math.min(a, Math.min(b, c)), hi = Math.max(a, Math.max(b, c));
			if (!seen.add(new Spot(lo, a + b + c - lo - hi, hi))) continue;
			left[k * 3] = a;
			left[k * 3 + 1] = b;
			left[k * 3 + 2] = c;
			for (int j = 0; j < 2; j++) uv[k * 2 + j] = (vertices[tri[i] * 8 + 6 + j] + vertices[tri[i + 1] * 8 + 6 + j] + vertices[tri[i + 2] * 8 + 6 + j]) / 3;
			lit[k++] = glow[i / 3];
		}
		left = java.util.Arrays.copyOf(left, k * 3);
		return new Shape(left, java.util.Arrays.copyOf(lit, k), java.util.Arrays.stream(left).distinct().sorted().toArray(), uv);
	}

	/** The shape to draw when anything under this size, in blocks, cannot be seen. */
	public Shape shape(float small) {
		Shape[] r = rough;
		for (int i = r.length - 1; i >= 0; i--) if (small >= ROUGH[i]) return r[i];
		return whole;
	}

	/** How many squares and how many corners, for the tests. */
	public int[] weight(float small) {
		Shape s = shape(small);
		return new int[]{s.count(0, small), s.use == null ? vertices.length / 8 : s.use.length};
	}

	private record Lent(float[] what, int frame) {}

	private final java.util.ArrayDeque<Lent> lent = new java.util.ArrayDeque<>();
	private final java.util.ArrayDeque<float[]> spare = new java.util.ArrayDeque<>();
	/** Counts the pictures that have been drawn. What was bent for one of them can be used again two later. */
	public static int frame;

	private float[] borrow() {
		while (!lent.isEmpty() && frame - lent.peekFirst().frame > 2) spare.addLast(lent.pollFirst().what);
		float[] b = spare.pollLast();
		if (b == null) b = new float[vertices.length / 8 * 6];
		if (lent.size() < 600) lent.addLast(new Lent(b, frame));
		return b;
	}

	static CreatureMesh read(DataInputStream in) throws IOException {
		return new CreatureMesh(in);
	}

	/** A body that falls, beginning as this one is posed now. @param stand the way it stands in the world; @param head what belongs to it and is a mesh of its own, or null */
	public Ragdoll ragdoll(Matrix4f stand, boolean two, CreatureMesh head) {
		int n = parent.length;
		String[] called = new String[n];
		names.forEach((k, v) -> called[v] = k);
		if (hang == null) {
			float[] v = vertices;
			byte[] b = boneOf;
			if (head != null) {
				v = java.util.Arrays.copyOf(vertices, vertices.length + head.vertices.length);
				System.arraycopy(head.vertices, 0, v, vertices.length, head.vertices.length);
				b = java.util.Arrays.copyOf(boneOf, boneOf.length + head.boneOf.length);
				System.arraycopy(head.boneOf, 0, b, boneOf.length, head.boneOf.length);
			}
			hang = Ragdoll.ends(parent, pivot, v, b);
			thick = Ragdoll.thickness(parent, pivot, v, b, hang);
		}
		float[][] at = new float[n][];
		for (int i = 0; i < n; i++) at[i] = new Matrix4f(stand).mul(chain(i)).get(new float[16]);
		float whole = (float) Math.cbrt(Math.abs(stand.determinant3x3()));
		return new Ragdoll(called, parent, pivot, size, hang, thick, whole, at, two);
	}

	private float[][] hang;
	private float[] thick;

	/** Until the next {@link #rest()}. Sixteen numbers for every bone. */
	public void force(float[][] pose) {
		forced = pose;
	}

	public static CreatureMesh load(Creature c) {
		return load(c.id);
	}

	public static CreatureMesh load(String name) {
		String path = "/assets/doctor_nowhere/meshes/" + name + ".bin";
		try (InputStream raw = CreatureMesh.class.getResourceAsStream(path)) {
			if (raw == null) throw new IOException(path + " is missing from the jar");
			return new CreatureMesh(new DataInputStream(new BufferedInputStream(raw)));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** Only the Daystar's cracked skin does. Eyes are black on all of them. */
	public boolean glows() {
		return whole.big[2].length > 0;
	}

	/** Takes the pose of another mesh with the same skeleton: a head follows its body. */
	public void copy(CreatureMesh o) {
		System.arraycopy(o.rotation, 0, rotation, 0, rotation.length);
		System.arraycopy(o.offset, 0, offset, 0, offset.length);
		System.arraycopy(o.size, 0, size, 0, size.length);
		forced = o.forced;
		for (int i = 0; i < extra.length; i++) extra[i].set(o.extra[i]);
	}

	/** The place of a bone after {@link #bend()}, for whatever it is holding. */
	public Matrix4f at(String bone) {
		Integer i = names.get(bone);
		return i == null ? new Matrix4f() : new Matrix4f(pose[i]);
	}

	public float[] pivot(String bone) {
		Integer i = names.get(bone);
		return i == null ? new float[3] : new float[]{pivot[i * 3], pivot[i * 3 + 1], pivot[i * 3 + 2]};
	}

	/** Bits for {@link #draw(float[], int, long, MatrixStack.Entry, VertexConsumer, int, int, int)}. */
	public long mask(String... bones) {
		long m = 0;
		for (String b : bones) if (names.containsKey(b)) m |= 1L << names.get(b);
		return m;
	}

	public void rest() {
		forced = null;
		java.util.Arrays.fill(rotation, 0);
		java.util.Arrays.fill(offset, 0);
		java.util.Arrays.fill(size, 1);
		for (Quaternionf q : extra) q.identity();
	}

	/** Adds a rotation in radians. x: a hanging limb swings forward. y: turns left. z: leans left. */
	public void turn(String bone, float x, float y, float z) {
		Integer i = names.get(bone);
		if (i == null) return;
		rotation[i * 3] += x;
		rotation[i * 3 + 1] += y;
		rotation[i * 3 + 2] += z;
	}

	public void move(String bone, float x, float y, float z) {
		Integer i = names.get(bone);
		if (i == null) return;
		offset[i * 3] += x;
		offset[i * 3 + 1] += y;
		offset[i * 3 + 2] += z;
	}

	/** Longer or shorter, with everything that hangs on it. */
	public void grow(String bone, float by) {
		Integer i = names.get(bone);
		if (i != null) size[i] *= by;
	}

	public boolean has(String bone) {
		return names.containsKey(bone);
	}

	/** Where a limb ends, in the pose it was sculpted in. @param foot what it stands on, instead of what is furthest away */
	public float[] tip(String bone, boolean foot) {
		return tips.computeIfAbsent(bone + foot, k -> {
			Integer b = names.get(bone);
			if (b == null) return new float[3];
			java.util.List<float[]> all = new java.util.ArrayList<>();
			for (int v = 0; v < vertices.length / 8; v++) {
				int o = boneOf[v * 4] & 255;
				while (o >= 0 && o != b) o = parent[o];
				if (o != b) continue;
				float x = vertices[v * 8], y = vertices[v * 8 + 1], z = vertices[v * 8 + 2], dx = x - pivot[b * 3], dy = y - pivot[b * 3 + 1], dz = z - pivot[b * 3 + 2];
				all.add(new float[]{x, y, z, foot ? y : -(dx * dx + dy * dy + dz * dz)});
			}
			if (all.isEmpty()) return new float[]{pivot[b * 3], pivot[b * 3 + 1], pivot[b * 3 + 2]};
			all.sort((p, q) -> Float.compare(p[3], q[3]));
			int n = Math.max(1, all.size() / 14);
			float[] t = new float[3];
			for (int i = 0; i < n; i++) for (int c = 0; c < 3; c++) t[c] += all.get(i)[c] / n;
			return t;
		});
	}

	/** The place of a bone as things stand, without bending a single vertex. */
	private Matrix4f chain(int i) {
		Matrix4f m = parent[i] < 0 ? new Matrix4f() : chain(parent[i]);
		return joint(m, i);
	}

	private Matrix4f joint(Matrix4f m, int i) {
		float px = pivot[i * 3], py = pivot[i * 3 + 1], pz = pivot[i * 3 + 2];
		m.translate(px + offset[i * 3], py + offset[i * 3 + 1], pz + offset[i * 3 + 2]).rotate(extra[i]).rotateZYX(rotation[i * 3 + 2], rotation[i * 3 + 1], rotation[i * 3]);
		if (size[i] != 1) m.scale(size[i], size[i], size[i]);
		return m.translate(-px, -py, -pz);
	}

	/** Where something that is fixed to a bone is now. */
	public Vector3f place(String bone, float x, float y, float z) {
		Integer i = names.get(bone);
		Vector3f v = new Vector3f(x, y, z);
		return i == null ? v : chain(i).transformPosition(v);
	}

	/**
	 * Bends a limb of two parts so that its end is at a place, as far as it can get there. The parents have to be in their
	 * pose already. @param ax, ay, az the way it bends if it is nearly straight
	 */
	public void reach(String upper, String lower, float[] tip, float x, float y, float z, float ax, float ay, float az) {
		Integer i = names.get(upper), j = names.get(lower);
		if (i == null || j == null) return;
		Vector3f t = new Vector3f(x, y, z);
		if (parent[i] >= 0) chain(parent[i]).invertAffine().transformPosition(t);
		for (int k = 0; k < 3; k++) rotation[i * 3 + k] = rotation[j * 3 + k] = 0;
		Vector3f h = new Vector3f(pivot[i * 3], pivot[i * 3 + 1], pivot[i * 3 + 2]), kn = new Vector3f(pivot[j * 3], pivot[j * 3 + 1], pivot[j * 3 + 2]);
		Vector3f u = new Vector3f(kn).sub(h), v = new Vector3f(tip[0], tip[1], tip[2]).sub(kn);
		if (size[i] != 1) {
			u.mul(size[i]);
			v.mul(size[i]);
		}
		if (size[j] != 1) v.mul(size[j]);
		Vector3f d = t.sub(new Vector3f(h.x + offset[i * 3], h.y + offset[i * 3 + 1], h.z + offset[i * 3 + 2]));
		float a = u.length(), b = v.length(), far = Math.max(Math.abs(a - b) + 0.01F, Math.min((a + b) * 0.999F, d.length()));
		if (d.length() < 1e-4F || a < 1e-4F || b < 1e-4F) return;
		Vector3f n = new Vector3f(u).cross(v);
		if (n.length() < 0.30F * a * b) n = new Vector3f(ax, ay, az); // as good as straight: it bends the way a joint like that does
		n.normalize();
		float rest = (float) Math.atan2(new Vector3f(u).cross(v).dot(n), u.dot(v));
		float want = (float) (Math.PI - Math.acos(Math.max(-1, Math.min(1, (a * a + b * b - far * far) / (2 * a * b)))));
		extra[j].rotationAxis(want - rest, n.x, n.y, n.z);
		Vector3f e = extra[j].transform(new Vector3f(v)).add(u);
		extra[i].rotationTo(e, d);
	}

	/** How deep the body lies once the whole of it is tipped over. A hand or some hair may go into the ground a little; a back may not. */
	public float lowest(Shape s, float[] bent, float pitch, float roll) {
		float cp = (float) Math.cos(pitch), sp = (float) Math.sin(pitch), cr = (float) Math.cos(roll), sr = (float) Math.sin(roll);
		int all = s.use == null ? bent.length / 6 : s.use.length, step = Math.max(1, all / 600), n = 0;
		float[] y = new float[all / step + 1];
		for (int i = 0; i < all; i += step) {
			int v = (s.use == null ? i : s.use[i]) * 6;
			y[n++] = bent[v] * sr + (bent[v + 1] * cp - bent[v + 2] * sp) * cr;
		}
		java.util.Arrays.sort(y, 0, n);
		return y[n * 14 / 100];
	}

	/** Bends the body into its current pose, returning positions and normals that are safe to keep. */
	public float[] bend() {
		return bend(whole, new float[vertices.length / 8 * 6]);
	}

	/** The same for this picture only: what comes back is used again a moment later. */
	public float[] bend(Shape s) {
		return bend(s, borrow());
	}

	private float[] bend(Shape shape, float[] out) {
		float[] m = new float[pose.length * 12];
		for (int i = 0; i < pose.length; i++) { // parents always come first in the file
			if (forced != null) pose[i].set(forced[i]);
			else {
				if (parent[i] < 0) pose[i].identity();
				else pose[i].set(pose[parent[i]]);
				joint(pose[i], i);
			}
			Matrix4f p = pose[i];
			int o = i * 12;
			m[o] = p.m00(); m[o + 1] = p.m10(); m[o + 2] = p.m20(); m[o + 3] = p.m30();
			m[o + 4] = p.m01(); m[o + 5] = p.m11(); m[o + 6] = p.m21(); m[o + 7] = p.m31();
			m[o + 8] = p.m02(); m[o + 9] = p.m12(); m[o + 10] = p.m22(); m[o + 11] = p.m32();
		}
		int n = shape.use == null ? vertices.length / 8 : shape.use.length;
		for (int i = 0; i < n; i++) {
			int v = shape.use == null ? i : shape.use[i], s = v * 8, d = v * 6, w4 = v * 4;
			float x = vertices[s], y = vertices[s + 1], z = vertices[s + 2], a = vertices[s + 3], b = vertices[s + 4], c = vertices[s + 5];
			if (weightOf[w4] == -1) { // all of it on one bone
				int o = (boneOf[w4] & 255) * 12;
				out[d] = m[o] * x + m[o + 1] * y + m[o + 2] * z + m[o + 3];
				out[d + 1] = m[o + 4] * x + m[o + 5] * y + m[o + 6] * z + m[o + 7];
				out[d + 2] = m[o + 8] * x + m[o + 9] * y + m[o + 10] * z + m[o + 11];
				out[d + 3] = m[o] * a + m[o + 1] * b + m[o + 2] * c;
				out[d + 4] = m[o + 4] * a + m[o + 5] * b + m[o + 6] * c;
				out[d + 5] = m[o + 8] * a + m[o + 9] * b + m[o + 10] * c;
				continue;
			}
			float px = 0, py = 0, pz = 0, nx = 0, ny = 0, nz = 0;
			for (int k = 0; k < 4; k++) {
				float w = (weightOf[w4 + k] & 255) / 255F;
				if (w == 0) continue;
				int o = (boneOf[w4 + k] & 255) * 12;
				px += w * (m[o] * x + m[o + 1] * y + m[o + 2] * z + m[o + 3]);
				py += w * (m[o + 4] * x + m[o + 5] * y + m[o + 6] * z + m[o + 7]);
				pz += w * (m[o + 8] * x + m[o + 9] * y + m[o + 10] * z + m[o + 11]);
				nx += w * (m[o] * a + m[o + 1] * b + m[o + 2] * c);
				ny += w * (m[o + 4] * a + m[o + 5] * b + m[o + 6] * c);
				nz += w * (m[o + 8] * a + m[o + 9] * b + m[o + 10] * c);
			}
			out[d] = px;
			out[d + 1] = py;
			out[d + 2] = pz;
			out[d + 3] = nx;
			out[d + 4] = ny;
			out[d + 5] = nz;
		}
		return out;
	}

	/** @param part 0 everything, 1 what is not marked, 2 only what is marked; @param hidden bones that are not there any more */
	public void draw(float[] bent, int part, long hidden, MatrixStack.Entry entry, VertexConsumer to, int color, int light, int overlay) {
		draw(whole, bent, part, hidden, 0, entry, to, color, light, overlay);
	}

	/** @param small how big something has to be, in blocks, to be seen at all from here */
	public void draw(Shape s, float[] b, int part, long hidden, float small, MatrixStack.Entry entry, VertexConsumer to, int color, int light, int overlay) {
		int[] q = s.quads[part];
		float[] tone = s.tone[part];
		int n = s.count(part, small) * 4;
		Matrix4f p = entry.getPositionMatrix();
		org.joml.Matrix3f t = entry.getNormalMatrix();
		float a00 = p.m00(), a10 = p.m10(), a20 = p.m20(), a30 = p.m30(), a01 = p.m01(), a11 = p.m11(), a21 = p.m21(), a31 = p.m31(), a02 = p.m02(), a12 = p.m12(), a22 = p.m22(), a32 = p.m32();
		float n00 = t.m00(), n10 = t.m10(), n20 = t.m20(), n01 = t.m01(), n11 = t.m11(), n21 = t.m21(), n02 = t.m02(), n12 = t.m12(), n22 = t.m22();
		for (int i = 0; i < n; i++) {
			int v = q[i];
			if (hidden != 0 && (i & 3) == 0 && (hidden >> (boneOf[v * 4] & 63) & 1) != 0) {
				i += 3;
				continue;
			}
			int d = v * 6;
			float x = b[d], y = b[d + 1], z = b[d + 2], e = b[d + 3], f = b[d + 4], g = b[d + 5];
			to.vertex(a00 * x + a10 * y + a20 * z + a30, a01 * x + a11 * y + a21 * z + a31, a02 * x + a12 * y + a22 * z + a32, color, tone == null ? vertices[v * 8 + 6] : tone[i >> 2 << 1], tone == null ? vertices[v * 8 + 7] : tone[(i >> 2 << 1) + 1], overlay, light,
					n00 * e + n10 * f + n20 * g, n01 * e + n11 * f + n21 * g, n02 * e + n12 * f + n22 * g);
		}
	}

	/** What the weather and the ground have left on it, and what people have. @param land see WatcherEntity.land; @param scars 0 to 9 */
	public void drawCoat(Shape shape, float[] b, int land, int scars, float pitch, MatrixStack.Entry entry, VertexConsumer to, int alpha, int light) {
		float cp = (float) Math.cos(pitch), sp = (float) Math.sin(pitch);
		float[] tone = shape.tone[0];
		for (int i = 0; i < shape.quads[0].length; i++) {
			int v = shape.quads[0][i];
			int d = v * 6, s = v * 8;
			float x = vertices[s], y = vertices[s + 1], z = vertices[s + 2], up = b[d + 4] * cp - b[d + 5] * sp, high = b[d + 1];
			float n = 0.5F + 0.25F * (float) (Math.sin(x * 9.1 + y * 5.3) + Math.sin(z * 7.7 - y * 8.9 + 1.7)), fine = 0.5F + 0.5F * (float) Math.sin(x * 31 + z * 37 + y * 29);
			float red = 1, green = 1, blue = 1, white = 0;
			switch (land) {
				case 1 -> { // snow lies on whatever faces up, and there is frost in between
					white = Math.max(0, Math.min(1, (up - 0.15F + n * 0.5F) * 1.5F)) * 0.95F + 0.12F * fine;
					red = 0.86F;
					green = 0.92F;
				}
				case 2 -> { // mud up to where it has been standing, weed above it
					float mud = Math.max(0, Math.min(1, (1.1F + n * 0.7F - high) * 1.4F));
					red = 0.72F - 0.40F * mud;
					green = 0.80F - 0.44F * mud - 0.05F * fine;
					blue = 0.58F - 0.40F * mud;
				}
				case 3 -> { // moss and bark
					float moss = Math.max(0, Math.min(1, (up * 0.8F + n - 0.55F) * 1.8F));
					red = 0.70F - 0.28F * moss;
					green = 0.68F + 0.04F * moss;
					blue = 0.58F - 0.26F * moss;
				}
				case 4 -> { // sun and dust
					white = 0.10F + 0.26F * Math.max(0, up) * n + 0.08F * fine;
					green = 0.86F;
					blue = 0.64F;
				}
				default -> { }
			}
			if (scars > 0) { // long thin cuts that have closed badly
				float cut = (float) Math.sin(x * 3.1 + y * 6.7 + z * 2.3 + scars * 0.7), where = (float) Math.sin(x * 1.7 - z * 2.9 + y * 1.1 + scars);
				if (Math.abs(cut) < 0.035F + 0.012F * scars && where > 0.75F - 0.09F * scars) {
					red *= 0.42F;
					green *= 0.30F;
					blue *= 0.30F;
				}
				red *= 0.88F;
				green *= 0.86F;
				blue *= 0.86F;
			}
			int color = alpha << 24 | (int) (255 * red) << 16 | (int) (255 * green) << 8 | (int) (255 * blue);
			to.vertex(entry, b[d], b[d + 1], b[d + 2]).color(color).texture(tone == null ? vertices[s + 6] : tone[i >> 2 << 1], tone == null ? vertices[s + 7] : tone[(i >> 2 << 1) + 1]).overlay(OverlayTexture.packUv(OverlayTexture.getU(Math.max(0, Math.min(1, white))), 10)).light(light).normal(entry, b[d + 3], b[d + 4], b[d + 5]);
		}
	}
}
