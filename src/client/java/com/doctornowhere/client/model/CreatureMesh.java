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
	private final int[] triangles;
	private final int[] glowing;
	private final int[] plain;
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
		triangles = new int[kept * 3];
		byte[] glow = new byte[kept];
		for (int i = 0, k = 0; i < faces; i++) if (keep[i]) {
			System.arraycopy(all, i * 3, triangles, k * 3, 3);
			glow[k++] = glows[i];
		}
		faces = kept;
		int n = 0;
		for (byte b : glow) n += b;
		glowing = new int[n * 3];
		plain = new int[triangles.length - glowing.length];
		n = 0;
		int m = 0;
		for (int i = 0; i < faces; i++) for (int k = 0; k < 3; k++) if (glow[i] != 0) glowing[n++] = triangles[i * 3 + k];
		else plain[m++] = triangles[i * 3 + k];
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
		return glowing.length > 0;
	}

	/** Takes the pose of another mesh with the same skeleton: a head follows its body. */
	public void copy(CreatureMesh o) {
		System.arraycopy(o.rotation, 0, rotation, 0, rotation.length);
		System.arraycopy(o.offset, 0, offset, 0, offset.length);
		System.arraycopy(o.size, 0, size, 0, size.length);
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
	public float lowest(float[] bent, float pitch, float roll) {
		float cp = (float) Math.cos(pitch), sp = (float) Math.sin(pitch), cr = (float) Math.cos(roll), sr = (float) Math.sin(roll);
		int step = 6 * Math.max(1, bent.length / 6 / 600), n = 0;
		float[] y = new float[bent.length / step + 1];
		for (int v = 0; v < bent.length; v += step) y[n++] = bent[v] * sr + (bent[v + 1] * cp - bent[v + 2] * sp) * cr;
		java.util.Arrays.sort(y, 0, n);
		return y[n * 14 / 100];
	}

	/** Bends the body into its current pose, returning positions and normals that are safe to draw later. */
	public float[] bend() {
		float[] m = new float[pose.length * 12];
		for (int i = 0; i < pose.length; i++) { // parents always come first in the file
			if (parent[i] < 0) pose[i].identity();
			else pose[i].set(pose[parent[i]]);
			joint(pose[i], i);
			Matrix4f p = pose[i];
			int o = i * 12;
			m[o] = p.m00(); m[o + 1] = p.m10(); m[o + 2] = p.m20(); m[o + 3] = p.m30();
			m[o + 4] = p.m01(); m[o + 5] = p.m11(); m[o + 6] = p.m21(); m[o + 7] = p.m31();
			m[o + 8] = p.m02(); m[o + 9] = p.m12(); m[o + 10] = p.m22(); m[o + 11] = p.m32();
		}
		int n = vertices.length / 8;
		float[] out = new float[n * 6];
		for (int v = 0; v < n; v++) {
			int s = v * 8, d = v * 6;
			float x = vertices[s], y = vertices[s + 1], z = vertices[s + 2], a = vertices[s + 3], b = vertices[s + 4], c = vertices[s + 5];
			for (int k = 0; k < 4; k++) {
				float w = (weightOf[v * 4 + k] & 255) / 255F;
				if (w == 0) continue;
				int o = (boneOf[v * 4 + k] & 255) * 12;
				for (int r = 0; r < 3; r++, o += 4) {
					out[d + r] += w * (m[o] * x + m[o + 1] * y + m[o + 2] * z + m[o + 3]);
					out[d + 3 + r] += w * (m[o] * a + m[o + 1] * b + m[o + 2] * c);
				}
			}
		}
		return out;
	}

	public void draw(float[] bent, boolean glowOnly, MatrixStack.Entry entry, VertexConsumer to, int color, int light) {
		draw(bent, glowOnly ? 2 : 0, 0, entry, to, color, light, OverlayTexture.DEFAULT_UV);
	}

	/** @param part 0 everything, 1 what is not marked, 2 only what is marked; @param hidden bones that are not there any more */
	public void draw(float[] bent, int part, long hidden, MatrixStack.Entry entry, VertexConsumer to, int color, int light, int overlay) {
		int[] t = part == 2 ? glowing : part == 1 ? plain : triangles;
		for (int i = 0; i < t.length; i += 3) {
			if (hidden != 0 && (hidden >> (boneOf[t[i] * 4] & 63) & 1) != 0) continue;
			vertex(bent, t[i], entry, to, color, light, overlay);
			vertex(bent, t[i + 1], entry, to, color, light, overlay);
			vertex(bent, t[i + 2], entry, to, color, light, overlay);
			vertex(bent, t[i + 2], entry, to, color, light, overlay); // the entity format draws quads, so close the triangle
		}
	}

	/** What the weather and the ground have left on it, and what people have. @param land see WatcherEntity.land; @param scars 0 to 9 */
	public void drawCoat(float[] b, int land, int scars, float pitch, MatrixStack.Entry entry, VertexConsumer to, int alpha, int light) {
		float cp = (float) Math.cos(pitch), sp = (float) Math.sin(pitch);
		for (int i = 0; i < triangles.length; i += 3) for (int k = 0; k < 4; k++) {
			int v = triangles[i + Math.min(k, 2)], d = v * 6, s = v * 8;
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
			to.vertex(entry, b[d], b[d + 1], b[d + 2]).color(color).texture(vertices[s + 6], vertices[s + 7]).overlay(OverlayTexture.packUv(OverlayTexture.getU(Math.max(0, Math.min(1, white))), 10)).light(light).normal(entry, b[d + 3], b[d + 4], b[d + 5]);
		}
	}

	private void vertex(float[] b, int v, MatrixStack.Entry entry, VertexConsumer to, int color, int light, int overlay) {
		int d = v * 6;
		to.vertex(entry, b[d], b[d + 1], b[d + 2]).color(color).texture(vertices[v * 8 + 6], vertices[v * 8 + 7])
				.overlay(overlay).light(light).normal(entry, b[d + 3], b[d + 4], b[d + 5]);
	}
}
