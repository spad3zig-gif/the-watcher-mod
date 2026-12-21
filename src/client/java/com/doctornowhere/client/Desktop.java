package com.doctornowhere.client;

import com.doctornowhere.DoctorNowhereMod;
import com.doctornowhere.config.DnConfig;
import net.minecraft.client.MinecraftClient;
import org.lwjgl.PointerBuffer;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWVidMode;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * Tricks outside the game window, for players who switched them on. Everything here is a small window belonging to this
 * game: it takes no clicks and no keyboard, closes itself within a few seconds, and disappears with the world, the game or
 * the stop key. Nothing outside the game is read or changed, and nothing pretends to be the system or another program.
 */
public final class Desktop {
	private static final String[] TITLES = {"Minecraft - it is in the room with you", "Minecraft - do not turn around", "Minecraft - 2 players", "Minecraft - who is sitting next to you?"};
	private static final String[] FIGURES = {"pale_witness", "the_remnant", "the_tenant"};
	private static final String[] FACES = {"pale_witness", "the_choir", "the_tenant", "the_maw"};
	private static final int REST = 20 * 20;
	private static final Random RANDOM = new Random();

	private static final class Pane {
		String image;
		int x, y, w, h, wait, life, age;
		float top = 1;
		long window;
		GLCapabilities caps;
		int texture;

		Pane(String image, int x, int y, int w, int h, int wait, int life) {
			this.image = image;
			this.x = x;
			this.y = y;
			this.w = w;
			this.h = h;
			this.wait = wait;
			this.life = life;
		}
	}

	private static final List<Pane> PANES = new ArrayList<>();
	private static int titleTicks;
	private static int shiverTicks;
	private static int homeX, homeY;
	private static int rest;
	private static boolean broken;
	/** For the tests. */
	public static int opened;

	private Desktop() {}

	public static int open() {
		return PANES.size();
	}

	public static void start(String trick) {
		DnConfig cfg = DnConfig.get();
		MinecraftClient client = MinecraftClient.getInstance();
		if (!cfg.outsideGame.enabled || broken || rest > 0 || !PANES.isEmpty() || client.world == null) return;
		boolean faces = cfg.outsideGame.faces && !cfg.accessibility.disableJumpscares && !cfg.accessibility.disableFlashing;
		try {
			switch (trick) {
				case "desk_title" -> {
					if (cfg.outsideGame.moveGameWindow) title(client);
				}
				case "desk_shiver" -> {
					if (cfg.outsideGame.moveGameWindow) shiver(client);
				}
				case "desk_figure" -> {
					if (cfg.outsideGame.figures) figure(client);
				}
				case "desk_notes" -> {
					if (cfg.outsideGame.notes) notes(client);
				}
				case "desk_face" -> {
					if (faces) face(client);
				}
				default -> { }
			}
		} catch (Throwable t) {
			fail(t);
		}
	}

	private static void title(MinecraftClient client) {
		client.getWindow().setTitle(TITLES[RANDOM.nextInt(TITLES.length)]);
		GLFW.glfwRequestWindowAttention(client.getWindow().getHandle()); // the taskbar button blinks if you are elsewhere
		titleTicks = 20 * 12;
	}

	private static void shiver(MinecraftClient client) {
		long w = client.getWindow().getHandle();
		if (client.getWindow().isFullscreen() || GLFW.glfwGetWindowAttrib(w, GLFW.GLFW_MAXIMIZED) == GLFW.GLFW_TRUE || GLFW.glfwGetWindowAttrib(w, GLFW.GLFW_ICONIFIED) == GLFW.GLFW_TRUE) {
			title(client);
			return;
		}
		try (MemoryStack s = MemoryStack.stackPush()) {
			IntBuffer x = s.mallocInt(1), y = s.mallocInt(1);
			GLFW.glfwGetWindowPos(w, x, y);
			homeX = x.get(0);
			homeY = y.get(0);
		}
		shiverTicks = 24;
	}

	/** Somebody standing at the edge of a screen, on another monitor if there is one. */
	private static void figure(MinecraftClient client) {
		int[] m = monitor(client);
		int h = (int) (m[3] * 0.62), w = h / 2;
		int x = RANDOM.nextBoolean() ? m[0] + m[2] - w - m[2] / 40 : m[0] + m[2] / 40;
		PANES.add(new Pane("desktop/" + FIGURES[RANDOM.nextInt(FIGURES.length)], x, m[1] + m[3] - h, w, h, 0, 62));
	}

	/** Scraps of paper, one after another. */
	private static void notes(MinecraftClient client) {
		int[] m = monitor(client);
		int w = Math.max(200, m[2] / 6), h = w * 5 / 12;
		for (int i = 0; i < 5; i++) {
			int x = m[0] + RANDOM.nextInt(Math.max(1, m[2] - w)), y = m[1] + RANDOM.nextInt(Math.max(1, m[3] - h - m[3] / 12));
			PANES.add(new Pane("desktop/note_" + (i == 4 ? 4 : i % 4), x, y, w, h, i * 11, 78 - i * 8));
		}
	}

	/** One face over one whole screen, once. It fades up and away rather than flickering. */
	private static void face(MinecraftClient client) {
		int[] m = monitor(client);
		Pane p = new Pane("textures/gui/scare_" + FACES[RANDOM.nextInt(FACES.length)], m[0], m[1], m[2], m[3], 0, 15);
		p.top = 0.9F;
		PANES.add(p);
	}

	/** x, y, width, height of a monitor the game is not on, or of the only one. */
	private static int[] monitor(MinecraftClient client) {
		PointerBuffer all = GLFW.glfwGetMonitors();
		if (all == null || all.remaining() == 0) throw new IllegalStateException("no monitor");
		List<int[]> free = new ArrayList<>();
		int[] here = null;
		int gx = client.getWindow().getX() + 20, gy = client.getWindow().getY() + 20;
		try (MemoryStack s = MemoryStack.stackPush()) {
			IntBuffer x = s.mallocInt(1), y = s.mallocInt(1);
			for (int i = 0; i < all.remaining(); i++) {
				GLFWVidMode v = GLFW.glfwGetVideoMode(all.get(i));
				if (v == null) continue;
				GLFW.glfwGetMonitorPos(all.get(i), x, y);
				int[] m = {x.get(0), y.get(0), v.width(), v.height()};
				if (gx >= m[0] && gx < m[0] + m[2] && gy >= m[1] && gy < m[1] + m[3]) here = m;
				else free.add(m);
			}
		}
		if (free.isEmpty() && here == null) throw new IllegalStateException("no monitor");
		return free.isEmpty() ? here : free.get(RANDOM.nextInt(free.size()));
	}

	/** Once per client tick, on the render thread. */
	public static void tick(MinecraftClient client) {
		if (rest > 0) rest--;
		if (titleTicks > 0 && --titleTicks == 0) client.updateWindowTitle();
		if (shiverTicks > 0) {
			shiverTicks--;
			int d = shiverTicks == 0 ? 0 : 1 + shiverTicks / 5;
			GLFW.glfwSetWindowPos(client.getWindow().getHandle(), homeX + (d == 0 ? 0 : RANDOM.nextInt(d * 2 + 1) - d), homeY + (d == 0 ? 0 : RANDOM.nextInt(d * 2 + 1) - d));
		}
		if (PANES.isEmpty()) return;
		if (client.world == null || !DnConfig.get().outsideGame.enabled) {
			clear();
			return;
		}
		long game = GLFW.glfwGetCurrentContext();
		GLCapabilities gameCaps = GL.getCapabilities();
		try {
			for (Iterator<Pane> it = PANES.iterator(); it.hasNext(); ) {
				Pane p = it.next();
				if (p.wait-- > 0) continue;
				if (p.window == 0) create(p);
				if (++p.age > p.life) {
					it.remove();
					destroy(p);
				} else {
					draw(p);
				}
			}
		} catch (Throwable t) {
			fail(t);
		} finally {
			GLFW.glfwMakeContextCurrent(game);
			GL.setCapabilities(gameCaps);
		}
		if (PANES.isEmpty()) rest = REST;
	}

	private static void create(Pane p) throws IOException {
		GLFW.glfwDefaultWindowHints();
		GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
		GLFW.glfwWindowHint(GLFW.GLFW_DECORATED, GLFW.GLFW_FALSE);
		GLFW.glfwWindowHint(GLFW.GLFW_RESIZABLE, GLFW.GLFW_FALSE);
		GLFW.glfwWindowHint(GLFW.GLFW_FLOATING, GLFW.GLFW_TRUE);
		GLFW.glfwWindowHint(GLFW.GLFW_FOCUSED, GLFW.GLFW_FALSE);
		GLFW.glfwWindowHint(GLFW.GLFW_FOCUS_ON_SHOW, GLFW.GLFW_FALSE);
		GLFW.glfwWindowHint(GLFW.GLFW_AUTO_ICONIFY, GLFW.GLFW_FALSE);
		GLFW.glfwWindowHint(GLFW.GLFW_TRANSPARENT_FRAMEBUFFER, GLFW.GLFW_TRUE);
		GLFW.glfwWindowHint(GLFW.GLFW_MOUSE_PASSTHROUGH, GLFW.GLFW_TRUE);
		try {
			p.window = GLFW.glfwCreateWindow(p.w, p.h, "The Watcher", 0L, 0L);
		} finally {
			GLFW.glfwDefaultWindowHints();
		}
		if (p.window == 0) throw new IllegalStateException("the desktop refused a window");
		opened++;
		GLFW.glfwSetWindowPos(p.window, p.x, p.y);
		GLFW.glfwMakeContextCurrent(p.window);
		p.caps = GL.createCapabilities();
		GLFW.glfwSwapInterval(0);
		p.texture = texture(p.image);
		draw(p);
		GLFW.glfwShowWindow(p.window);
	}

	private static int texture(String image) throws IOException {
		byte[] bytes;
		try (InputStream in = Desktop.class.getResourceAsStream("/assets/" + DoctorNowhereMod.MOD_ID + "/" + image + ".png")) {
			if (in == null) throw new IOException(image + " is missing from the jar");
			bytes = in.readAllBytes();
		}
		ByteBuffer raw = MemoryUtil.memAlloc(bytes.length);
		try (MemoryStack s = MemoryStack.stackPush()) {
			raw.put(bytes).flip();
			IntBuffer w = s.mallocInt(1), h = s.mallocInt(1), n = s.mallocInt(1);
			ByteBuffer pixels = STBImage.stbi_load_from_memory(raw, w, h, n, 4);
			if (pixels == null) throw new IOException(image + ": " + STBImage.stbi_failure_reason());
			int id = GL11.glGenTextures();
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
			GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
			GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
			GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, w.get(0), h.get(0), 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
			STBImage.stbi_image_free(pixels);
			return id;
		} finally {
			MemoryUtil.memFree(raw);
		}
	}

	private static void draw(Pane p) {
		GLFW.glfwMakeContextCurrent(p.window);
		GL.setCapabilities(p.caps);
		float a = p.top * Math.max(0, Math.min(1, Math.min(p.age / 4F, (p.life - p.age) / 6F)));
		try (MemoryStack s = MemoryStack.stackPush()) {
			IntBuffer w = s.mallocInt(1), h = s.mallocInt(1);
			GLFW.glfwGetFramebufferSize(p.window, w, h);
			GL11.glViewport(0, 0, w.get(0), h.get(0));
		}
		GL11.glClearColor(0, 0, 0, 0);
		GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
		GL11.glEnable(GL11.GL_TEXTURE_2D);
		GL11.glEnable(GL11.GL_BLEND);
		GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ZERO); // the desktop expects colour already multiplied by alpha
		GL11.glColorMask(true, true, true, false);
		GL11.glColor4f(1, 1, 1, a);
		quad();
		GL11.glColorMask(false, false, false, true);
		GL11.glDisable(GL11.GL_BLEND);
		quad();
		GL11.glColorMask(true, true, true, true);
		GLFW.glfwSwapBuffers(p.window);
	}

	private static void quad() {
		GL11.glBegin(GL11.GL_QUADS);
		GL11.glTexCoord2f(0, 1);
		GL11.glVertex2f(-1, -1);
		GL11.glTexCoord2f(1, 1);
		GL11.glVertex2f(1, -1);
		GL11.glTexCoord2f(1, 0);
		GL11.glVertex2f(1, 1);
		GL11.glTexCoord2f(0, 0);
		GL11.glVertex2f(-1, 1);
		GL11.glEnd();
	}

	private static void destroy(Pane p) {
		if (p.window == 0) return;
		GLFW.glfwMakeContextCurrent(p.window);
		GL.setCapabilities(p.caps);
		GL11.glDeleteTextures(p.texture);
		GLFW.glfwMakeContextCurrent(0L);
		GLFW.glfwDestroyWindow(p.window);
		p.window = 0;
	}

	/** Puts everything back as it was, now. */
	public static void clear() {
		MinecraftClient client = MinecraftClient.getInstance();
		if (titleTicks > 0) {
			titleTicks = 0;
			client.updateWindowTitle();
		}
		if (shiverTicks > 0) {
			shiverTicks = 0;
			GLFW.glfwSetWindowPos(client.getWindow().getHandle(), homeX, homeY);
		}
		if (PANES.isEmpty()) return;
		long game = GLFW.glfwGetCurrentContext();
		GLCapabilities caps = GL.getCapabilities();
		try {
			PANES.forEach(Desktop::destroy);
		} finally {
			PANES.clear();
			GLFW.glfwMakeContextCurrent(game);
			GL.setCapabilities(caps);
		}
	}

	/** The stop key: clears the desktop and switches the whole feature off until it is turned on again in the settings. */
	public static void stopForGood() {
		clear();
		DnConfig.get().outsideGame.enabled = false;
		DnConfig.save();
	}

	private static void fail(Throwable t) {
		DoctorNowhereMod.LOGGER.warn("Desktop tricks do not work on this computer, so they are off until the game restarts", t);
		broken = true;
		try {
			for (Pane p : PANES) if (p.window != 0) GLFW.glfwDestroyWindow(p.window);
		} finally {
			PANES.clear();
		}
	}
}
