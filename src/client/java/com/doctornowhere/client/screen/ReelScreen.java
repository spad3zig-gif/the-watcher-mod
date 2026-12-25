package com.doctornowhere.client.screen;

import com.doctornowhere.DoctorNowhereMod;
import com.doctornowhere.client.world.ClientWar;
import com.doctornowhere.client.world.Tape;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.Random;

/** A film that was made before: pictures in the mod, with the noise and the tearing of the tape drawn over them as it plays. */
public class ReelScreen extends Screen {
	private static final Identifier NOISE = DoctorNowhereMod.id("textures/gui/noise.png");
	private static final Random R = new Random();
	private final String name;
	private final byte[] all;
	private final int[] at, size;
	private final int fps;
	private final Frame[] two = new Frame[2];
	private long began = -1;
	private boolean over;

	/** One picture on the graphics card. */
	private static final class Frame extends NativeImageBackedTexture {
		private final Identifier id;
		private final int w, h;
		private int shows = -1;

		private Frame(int n, int w, int h) {
			super(() -> "reel " + n, w, h, false);
			this.w = w;
			this.h = h;
			id = DoctorNowhereMod.id("reel_" + n);
			sampler = RenderSystem.getSamplerCache().get(FilterMode.LINEAR);
			MinecraftClient.getInstance().getTextureManager().registerTexture(id, this);
		}
	}

	private ReelScreen(String name, byte[] all) {
		super(Text.empty());
		this.name = name;
		this.all = all;
		ByteBuffer b = ByteBuffer.wrap(all);
		int n = b.getInt();
		fps = b.getInt();
		b.getInt();
		at = new int[n];
		size = new int[n];
		for (int i = 0; i < n; i++) {
			size[i] = b.getInt();
			at[i] = b.position();
			b.position(at[i] + size[i]);
		}
	}

	public static void play(String name) {
		MinecraftClient mc = MinecraftClient.getInstance();
		try (InputStream in = mc.getResourceManager().open(DoctorNowhereMod.id("reels/" + name + ".bin"))) {
			mc.setScreen(new ReelScreen(name, in.readAllBytes()));
		} catch (Exception e) {
			DoctorNowhereMod.LOGGER.warn("No film called {}", name, e);
			ClientWar.command("dn seen");
		}
	}

	/** Seconds since it began. */
	private float now() {
		return began < 0 ? 0 : (Util.getMeasuringTimeMs() - began) / 1000F;
	}

	private Frame show(int n) {
		for (Frame f : two) if (f != null && f.shows == n) return f;
		int slot = two[0] == null || two[0].shows != n - 1 && two[0].shows != n + 1 ? 0 : 1;
		ByteBuffer in = MemoryUtil.memAlloc(size[n]);
		try (MemoryStack s = MemoryStack.stackPush()) {
			in.put(all, at[n], size[n]).flip();
			var w = s.mallocInt(1);
			var h = s.mallocInt(1);
			ByteBuffer px = STBImage.stbi_load_from_memory(in, w, h, s.mallocInt(1), 4);
			if (px == null) return two[slot];
			if (two[slot] == null) two[slot] = new Frame(slot, w.get(0), h.get(0));
			Frame f = two[slot];
			NativeImage to = f.getImage();
			if (to != null && f.w == w.get(0) && f.h == h.get(0)) {
				MemoryUtil.memCopy(MemoryUtil.memAddress(px), to.imageId(), (long) f.w * f.h * 4);
				f.upload();
			}
			STBImage.stbi_image_free(px);
			f.shows = n;
			return f;
		} finally {
			MemoryUtil.memFree(in);
		}
	}

	private static float step(float a, float b, float t) {
		float x = Math.max(0, Math.min(1, (t - a) / (b - a)));
		return x * x * (3 - 2 * x);
	}

	private static float in(float a, float b, float s, float t) {
		return t > a && t < b ? s : 0;
	}

	/** How badly the tape plays at each moment of this film. */
	private static float bad(float t) {
		float v = 0.06F * step(2.2F, 3, t);
		if (t < 1.35F) v = Math.max(v, 1 - 0.8F * step(0.35F, 1.35F, t));
		v = Math.max(v, 0.34F * step(6.2F, 9.4F, t) * (1 - step(10.6F, 11.6F, t) * 0.35F) * (1 - step(20.6F, 21.6F, t) * 0.6F));
		v = Math.max(v, Math.max(in(9.58F, 9.72F, 0.95F, t), Math.max(in(9.72F, 10.3F, 0.72F, t), in(14.28F, 14.42F, 0.85F, t))));
		v = Math.max(v, Math.max(in(17.9F, 18.05F, 0.6F, t), Math.max(in(20.62F, 20.95F, 0.8F, t), in(25.18F, 25.3F, 0.55F, t))));
		return t > 30.2F ? Math.max(v, step(30.2F, 30.9F, t)) : v;
	}

	@Override
	public void renderBackground(DrawContext g, int mouseX, int mouseY, float delta) { }

	@Override
	public void render(DrawContext g, int mouseX, int mouseY, float delta) {
		if (began < 0) {
			began = Util.getMeasuringTimeMs();
			ClientWar.sound("reel_" + name, 1F, 1F);
		}
		g.fill(0, 0, width, height, 0xFF000000);
		float t = now(), f = t * fps;
		int n = (int) f;
		if (n >= at.length || over) {
			finish();
			return;
		}
		int w = Math.min(width, height * 16 / 9), h = Math.min(height, width * 9 / 16), x = (width - w) / 2, y = (height - h) / 2;
		float bad = bad(t);
		picture(g, show(n), x, y, w, h, bad, 255);
		if (n + 1 < at.length) picture(g, show(n + 1), x, y, w, h, bad, (int) (255 * (f - n)));
		// what is wrong with the tape
		int cell = Math.max(64, (int) (h * 256 / 300F)), strong = (int) Math.min(255, 70 + 260 * bad);
		noise(g, x, y, w, h, cell, strong);
		if (bad > 0.8F) noise(g, x, y, w, h, cell, 255);
		for (int i = y; i < y + h; i += 2) g.fill(x, i, x + w, i + 1, 0x12000000);
		int band = y + (int) ((((-t * 0.083F + 0.31F * Math.sin(t * 0.11F)) % 1 + 1) % 1) * h), thick = 3 + (int) (h * (0.02F + 0.05F * bad));
		if (band + thick < y + h) noise(g, x, band, w, thick, cell, 255);
		for (int i = R.nextInt(3); i > 0; i--) {
			int a = x + R.nextInt(w), b = y + R.nextInt(h);
			g.fill(a, b, Math.min(x + w, a + 8 + R.nextInt(w / 14)), b + 1, 0x90FFF6E0);
		}
		if (t < 30.6F) Tape.draw(g, textRenderer, width, height);
		if (t > 3) g.drawTextWithShadow(textRenderer, "Space to skip", x + 8, y + h - 13, 0x50FFFFFF);
	}

	private void picture(DrawContext g, Frame f, int x, int y, int w, int h, float bad, int alpha) {
		if (f == null || alpha < 4) return;
		int color = alpha << 24 | 0xFFFFFF;
		if (bad < 0.12F) {
			g.drawTexture(RenderPipelines.GUI_TEXTURED, f.id, x, y, 0, 0, w, h, f.w, f.h, f.w, f.h, color);
			return;
		}
		int rows = 54, from = 0;
		R.setSeed((long) (now() * 30) * 7919); // the same tear in both pictures
		for (int i = 0; i < rows; i++) {
			int to = h * (i + 1) / rows, v0 = f.h * i / rows, v1 = f.h * (i + 1) / rows;
			double off = (R.nextDouble() - 0.5) * 0.012 * bad * w + (R.nextDouble() < 0.10 * bad ? (R.nextDouble() - 0.5) * 0.30 * bad * w : 0);
			g.drawTexture(RenderPipelines.GUI_TEXTURED, f.id, x + (int) off, y + from, 0, v0, w, to - from, f.w, Math.max(1, v1 - v0), f.w, f.h, color);
			from = to;
		}
		R.setSeed(System.nanoTime());
	}

	private void noise(DrawContext g, int x, int y, int w, int h, int cell, int alpha) {
		int ox = R.nextInt(cell), oy = R.nextInt(cell);
		g.enableScissor(x, y, x + w, y + h);
		for (int a = x - ox; a < x + w; a += cell) for (int b = y - oy; b < y + h; b += cell) g.drawTexture(RenderPipelines.GUI_TEXTURED, NOISE, a, b, 0, 0, cell, cell, 256, 256, 256, 256, alpha << 24 | 0xFFFFFF);
		g.disableScissor();
	}

	private void finish() {
		if (client != null && client.currentScreen == this) client.setScreen(null);
	}

	@Override
	public void removed() {
		if (over) return;
		over = true;
		MinecraftClient mc = MinecraftClient.getInstance();
		mc.getSoundManager().stopSounds(DoctorNowhereMod.id("reel_" + name), null);
		for (Frame f : two) if (f != null) mc.getTextureManager().destroyTexture(f.id);
		ClientWar.command("dn seen");
	}

	@Override
	public boolean keyPressed(KeyInput key) {
		if (now() > 1 && (key.isEnterOrSpace() || key.isEscape())) finish();
		return true;
	}

	@Override
	public boolean shouldPause() {
		return false;
	}
}
