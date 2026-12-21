package com.doctornowhere.client.model;

import com.doctornowhere.entity.Creature;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import org.joml.Matrix4f;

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
	private final float[] rotation;
	private final float[] offset;
	private final Matrix4f[] pose;

	private CreatureMesh(DataInputStream in) throws IOException {
		int bones = in.readInt(), verts = in.readInt(), faces = in.readInt();
		parent = new int[bones];
		pivot = new float[bones * 3];
		rotation = new float[bones * 3];
		offset = new float[bones * 3];
		pose = new Matrix4f[bones];
		for (int i = 0; i < bones; i++) {
			names.put(new String(in.readNBytes(in.readUnsignedShort()), java.nio.charset.StandardCharsets.UTF_8), i);
			parent[i] = in.readInt();
			for (int k = 0; k < 3; k++) pivot[i * 3 + k] = in.readFloat();
			pose[i] = new Matrix4f();
		}
		vertices = new float[verts * 8];
		for (int i = 0; i < vertices.length; i++) vertices[i] = in.readFloat();
		boneOf = in.readNBytes(verts * 4);
		weightOf = in.readNBytes(verts * 4);
		triangles = new int[faces * 3];
		for (int i = 0; i < triangles.length; i++) triangles[i] = in.readInt();
		byte[] glow = in.readNBytes(faces);
		int n = 0;
		for (byte b : glow) n += b;
		glowing = new int[n * 3];
		n = 0;
		for (int i = 0; i < faces; i++) if (glow[i] != 0) for (int k = 0; k < 3; k++) glowing[n++] = triangles[i * 3 + k];
	}

	public static CreatureMesh load(Creature c) {
		String path = "/assets/doctor_nowhere/meshes/" + c.id + ".bin";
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

	public void rest() {
		java.util.Arrays.fill(rotation, 0);
		java.util.Arrays.fill(offset, 0);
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

	/** Bends the body into its current pose, returning positions and normals that are safe to draw later. */
	public float[] bend() {
		float[] m = new float[pose.length * 12];
		for (int i = 0; i < pose.length; i++) { // parents always come first in the file
			if (parent[i] < 0) pose[i].identity();
			else pose[i].set(pose[parent[i]]);
			float px = pivot[i * 3], py = pivot[i * 3 + 1], pz = pivot[i * 3 + 2];
			pose[i].translate(px + offset[i * 3], py + offset[i * 3 + 1], pz + offset[i * 3 + 2])
					.rotateZYX(rotation[i * 3 + 2], rotation[i * 3 + 1], rotation[i * 3]).translate(-px, -py, -pz);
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
		int[] t = glowOnly ? glowing : triangles;
		for (int i = 0; i < t.length; i += 3) {
			vertex(bent, t[i], entry, to, color, light);
			vertex(bent, t[i + 1], entry, to, color, light);
			vertex(bent, t[i + 2], entry, to, color, light);
			vertex(bent, t[i + 2], entry, to, color, light); // the entity format draws quads, so close the triangle
		}
	}

	private void vertex(float[] b, int v, MatrixStack.Entry entry, VertexConsumer to, int color, int light) {
		int d = v * 6;
		to.vertex(entry, b[d], b[d + 1], b[d + 2]).color(color).texture(vertices[v * 8 + 6], vertices[v * 8 + 7])
				.overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, b[d + 3], b[d + 4], b[d + 5]);
	}
}
