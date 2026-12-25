package com.doctornowhere.client.model;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

/** An ordinary player's body with elbows and knees, for any skin of 64 by 64. On the model _l is the side of the right hand, as everywhere here. */
public final class SkinBody {
	private static final CreatureMesh[] MADE = new CreatureMesh[3];
	private static final String[] NAMES = {"body", "chest", "neck", "head", "arm_l", "arm_r", "fore_l", "fore_r", "leg_l", "leg_r", "shin_l", "shin_r"};
	private static final int[] PARENT = {-1, 0, 1, 2, 1, 1, 4, 5, 0, 0, 8, 9};

	private SkinBody() {}

	/** @param mirrored both sides use the picture of the right one, as on everybody but players */
	public static CreatureMesh of(boolean slim, boolean mirrored) {
		int k = mirrored ? 2 : slim ? 1 : 0;
		if (MADE[k] == null) MADE[k] = make(slim, mirrored);
		return MADE[k];
	}

	private static final class Out {
		final List<float[]> vertices = new ArrayList<>();
		final List<Integer> bones = new ArrayList<>();
		final List<int[]> faces = new ArrayList<>();
	}

	/**
	 * A box in sixteenths, seen the way skins are drawn. The front is -z, and x grows towards the right hand.
	 * @param from, to which rows of the side of it, from the top; all of it has high rows
	 */
	private static void box(Out o, int bone, float x0, float top, float z0, int w, int high, int d, int from, int to, int u, int v, float more, boolean mirror, boolean lid, boolean floor) {
		float a = x0 - more, b = x0 + w + more, y1 = top - from + (from == 0 ? more : 0), y0 = top - to - (to == high ? more : 0), c = z0 - more, e = z0 + d + more;
		float s0 = v + d + from, s1 = v + d + to;
		// the right hand is at the left of the picture: front from u+d, then the side of the left hand, the back, and before it the side of the right
		float f0 = u + d, f1 = u + d + w, l1 = f1 + d, k1 = l1 + w;
		face(o, bone, new float[][]{{b, y1, c}, {a, y1, c}, {a, y0, c}, {b, y0, c}}, f0, s0, f1, s1, 0, 0, -1, mirror);
		face(o, bone, new float[][]{{a, y1, e}, {b, y1, e}, {b, y0, e}, {a, y0, e}}, l1, s0, k1, s1, 0, 0, 1, mirror);
		face(o, bone, new float[][]{{b, y1, e}, {b, y1, c}, {b, y0, c}, {b, y0, e}}, mirror ? f1 : u, s0, mirror ? l1 : f0, s1, 1, 0, 0, mirror);
		face(o, bone, new float[][]{{a, y1, c}, {a, y1, e}, {a, y0, e}, {a, y0, c}}, mirror ? u : f1, s0, mirror ? f0 : l1, s1, -1, 0, 0, mirror);
		if (lid) face(o, bone, new float[][]{{b, y1, e}, {a, y1, e}, {a, y1, c}, {b, y1, c}}, f0, v, f1, v + d, 0, 1, 0, mirror);
		if (floor) face(o, bone, new float[][]{{b, y0, c}, {a, y0, c}, {a, y0, e}, {b, y0, e}}, f1, v, f1 + w, v + d, 0, -1, 0, mirror);
	}

	private static void face(Out o, int bone, float[][] p, float u0, float v0, float u1, float v1, float nx, float ny, float nz, boolean mirror) {
		int n = o.vertices.size();
		if (mirror) {
			float t = u0;
			u0 = u1;
			u1 = t;
		}
		for (int i = 0; i < 4; i++) {
			o.vertices.add(new float[]{p[i][0] / 16, p[i][1] / 16, p[i][2] / 16, nx, ny, nz, (i == 0 || i == 3 ? u0 : u1) / 64, (i < 2 ? v0 : v1) / 64});
			o.bones.add(bone);
		}
		o.faces.add(new int[]{n, n + 1, n + 2});
		o.faces.add(new int[]{n + 2, n + 3, n});
	}

	private static CreatureMesh make(boolean slim, boolean mirrored) {
		Out o = new Out();
		int arm = slim ? 3 : 4;
		float half = 4 + arm / 2F;
		for (int layer = 0; layer < (mirrored ? 1 : 2); layer++) {
			boolean over = layer == 1;
			float more = over ? 0.25F : 0;
			box(o, 1, -4, 24, -2, 8, 12, 4, 0, 12, 16, over ? 32 : 16, more, false, true, true);
			box(o, 3, -4, 32, -4, 8, 8, 8, 0, 8, over ? 32 : 0, 0, over ? 0.5F : 0, false, true, true);
			for (int side = 0; side < 2; side++) { // the right hand, then the left
				boolean left = side == 1, m = left && mirrored;
				int au = left && !mirrored ? over ? 48 : 32 : 40, av = left && !mirrored ? 48 : over ? 32 : 16, lu = left && !mirrored ? over ? 0 : 16 : 0, lv = left && !mirrored ? 48 : over ? 32 : 16;
				float ax = left ? -4 - arm : 4, lx = left ? -4 : 0;
				box(o, left ? 5 : 4, ax, 24, -2, arm, 12, 4, 0, 6, au, av, more, m, true, !over);
				box(o, left ? 7 : 6, ax, 24, -2, arm, 12, 4, 6, 12, au, av, more, m, !over, true);
				box(o, left ? 9 : 8, lx, 12, -2, 4, 12, 4, 0, 6, lu, lv, more, m, true, !over);
				box(o, left ? 11 : 10, lx, 12, -2, 4, 12, 4, 6, 12, lu, lv, more, m, !over, true);
			}
		}
		float[][] pivot = {{0, 12, 0}, {0, 12.2F, 0}, {0, 24, 0}, {0, 24, 0}, {half, 22, 0}, {-half, 22, 0}, {half, 18, 0}, {-half, 18, 0}, {2, 12, 0}, {-2, 12, 0}, {2, 6, 0}, {-2, 6, 0}};
		ByteArrayOutputStream raw = new ByteArrayOutputStream();
		try (DataOutputStream out = new DataOutputStream(raw)) {
			out.writeInt(NAMES.length);
			out.writeInt(o.vertices.size());
			out.writeInt(o.faces.size());
			for (int i = 0; i < NAMES.length; i++) {
				out.writeUTF(NAMES[i]);
				out.writeInt(PARENT[i]);
				for (float f : pivot[i]) out.writeFloat(f / 16);
			}
			for (float[] v : o.vertices) for (float f : v) out.writeFloat(f);
			for (int b : o.bones) out.write(new byte[]{(byte) b, 0, 0, 0});
			for (int b : o.bones) out.write(new byte[]{-1, 0, 0, 0});
			for (int[] f : o.faces) for (int i : f) out.writeInt(i);
			for (int[] f : o.faces) out.writeByte(0);
			return CreatureMesh.read(new DataInputStream(new ByteArrayInputStream(raw.toByteArray())));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
