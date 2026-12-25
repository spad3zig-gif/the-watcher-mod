package com.doctornowhere.client.render;

import com.doctornowhere.DoctorNowhereMod;
import com.doctornowhere.client.ScreenEffects;
import com.doctornowhere.client.world.ClientWar;
import com.doctornowhere.client.world.Tape;
import com.doctornowhere.config.DnConfig;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.enums.CameraSubmersionType;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.gl.SimpleFramebuffer;
import net.minecraft.client.gl.UniformType;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryStack;

import java.lang.reflect.Method;
import java.util.OptionalInt;

/**
 * How the world looks through your eyes: the light itself, corner shadows, mist on the ground, light coming through it, glow,
 * color and grain. All of it works without any shader pack and on every machine; the weaker the machine, the fewer steps run.
 * Nothing here can crash the game. If the graphics card refuses, it is switched off and written to the log.
 */
public final class Lens {
	private static final int LENS_SIZE = 2 * 64 + 16 * 16, LIGHT_SIZE = 4 * 16;
	private static final RenderPipeline LIGHT = pipeline("light", "Light", false), CORNERS = pipeline("corners", "Lens", false, "Depth"), SOFTEN = pipeline("soften", "Lens", false, "Corners"),
			HAZE = pipeline("haze", "Lens", false, "Depth"), AIR = pipeline("air", "Lens", false, "Picture", "Depth", "Corners", "Haze"), BRIGHT = pipeline("bright", "Lens", false, "Picture"), DOWN = pipeline("down", null, false, "Picture"), UP = pipeline("up", null, true, "Picture"),
			FILM = pipeline("film", "Lens", false, "Picture", "Glow", "Depth");
	private static GpuBuffer lens, light;
	private static Framebuffer copy, corners, soft, haze;
	private static final Framebuffer[] GLOW = new Framebuffer[4];
	private static boolean broken, dark, ready;
	/** For building and testing this: 1 shows the picture before, 2 the depth. */
	public static int debug;
	/** What was last sent to the graphics card, while debugging. */
	public static float[] sent = {};

	// what the eye has got used to
	private static float roof, ground = 64, hurt, flicker, night, clock;
	/** How bright it is where they are looking, what their eyes are used to, and what that does to the picture. */
	private static float seen = 0.5F, used = 0.5F, exposure = 1, looked;
	private static Vec3d stood = Vec3d.ZERO;
	private static long last;
	private static final Matrix4f VIEW = new Matrix4f(), BACK = new Matrix4f();
	private static final Vector4f AIR_COLOR = new Vector4f();

	private Lens() {}

	private static RenderPipeline pipeline(String name, String block, boolean add, String... samplers) {
		RenderPipeline.Builder b = RenderPipeline.builder().withLocation(DoctorNowhereMod.id("pipeline/lens_" + name)).withVertexShader(DoctorNowhereMod.id("core/lens")).withFragmentShader(DoctorNowhereMod.id("core/lens_" + name))
				.withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST).withDepthWrite(false).withCull(false).withVertexFormat(VertexFormats.EMPTY, VertexFormat.DrawMode.TRIANGLES);
		if (block != null) b.withUniform(block, UniformType.UNIFORM_BUFFER);
		for (String s : samplers) b.withSampler(s);
		if (add) b.withBlend(BlendFunction.ADDITIVE);
		else b.withoutBlend();
		return b.build();
	}

	/** Whether the picture goes through the shader at all. */
	public static boolean works() {
		return on();
	}

	/** The light comes from here now, so the older way of making things dark can stay away. */
	public static boolean darkens() {
		return dark && !broken;
	}

	private static boolean on() {
		return !broken && DnConfig.get().graphics.shader;
	}

	private static void fail(String what, Throwable e) {
		broken = true;
		DoctorNowhereMod.LOGGER.error("This graphics card did not accept {}; the game goes on without the horror shader", what, e);
	}

	// ---------------------------------------------------------------- the light

	/** Replaces the finished light table. The brightness slider moves it a hair; nothing moves it further. */
	public static void light(GpuTextureView target, float tick) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (broken || mc.world == null || mc.player == null || target == null) return;
		try {
			ClientWorld w = mc.world;
			DnConfig c = DnConfig.get();
			var type = w.getDimension();
			float up = unit((float) Math.cos(sunAngle(w) * Math.PI * 2) * 2 + 0.35F), rain = w.getRainGradient(tick), storm = w.getThunderGradient(tick), gloom = ScreenEffects.gloom();
			float moon = 0.06F + 0.075F * moonSize(w);
			float sky = moon + (1 - moon) * up;
			sky *= 1 - rain * 0.28F - storm * 0.22F;
			sky *= 1 - 0.45F * ClientWar.black - 0.18F * ClientWar.ash - 0.10F * ClientWar.smoke;
			sky *= 1 - 0.42F * gloom * (1 - up * 0.72F);
			if (((com.doctornowhere.client.mixin.LightningAccessor) w).doctorNowhere$lightning() > 0 && !c.accessibility.disableFlashing) sky = Math.max(sky, 0.92F);
			if (!type.hasSkyLight()) sky = 0;
			float low = c.accessibility.noExtraDarkness ? 0.055F : 0.017F * (1 - 0.5F * gloom);
			flicker += ((float) (Math.random() - Math.random()) * 0.06F - flicker) * 0.35F;
			float seen = mc.player.hasStatusEffect(StatusEffects.NIGHT_VISION) || mc.player.hasStatusEffect(StatusEffects.CONDUIT_POWER) ? 1 : 0;
			night += (seen - night) * 0.08F;
			float gone = mc.player.hasStatusEffect(StatusEffects.DARKNESS) ? 0.13F + 0.10F * (float) Math.sin(mc.player.age * 0.05) : 0;
			float slider = (float) Math.max(0, Math.min(1, mc.options.getGamma().getValue()));
			if (light == null) light = RenderSystem.getDevice().createBuffer(() -> "The Watcher, light", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, LIGHT_SIZE);
			try (MemoryStack stack = MemoryStack.stackPush()) {
				RenderSystem.getDevice().createCommandEncoder().writeToBuffer(light.slice(), Std140Builder.onStack(stack, LIGHT_SIZE)
						.putVec4(1.0F, 0.80F, 0.56F, 1.30F + flicker)
						.putVec4(0.60F + 0.40F * up, 0.72F + 0.27F * up, 1.0F - 0.04F * up, sky)
						.putVec4(low * 0.92F, low, low * 1.18F, Math.min(1, type.ambientLight()))
						.putVec4(night, gone, ClientWar.eye, slider).get());
			}
			try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "The Watcher, light", target, OptionalInt.empty())) {
				pass.setPipeline(LIGHT);
				pass.setUniform("Light", light);
				pass.draw(0, 3);
			}
			dark = true;
		} catch (RuntimeException e) {
			fail("the light", e);
		}
	}

	private static float unit(float v) {
		return Math.max(0, Math.min(1, v));
	}

	/** 0 at noon, a quarter at sunset, a half at midnight. */
	private static float sunAngle(ClientWorld w) {
		double d = w.getTimeOfDay() / 24000.0 - 0.25;
		d -= Math.floor(d);
		return (float) ((d * 2 + 0.5 - Math.cos(d * Math.PI) / 2) / 3);
	}

	private static float moonSize(ClientWorld w) {
		int phase = (int) (w.getTimeOfDay() / 24000 % 8 + 8) % 8;
		return new float[]{1, 0.75F, 0.5F, 0.25F, 0, 0.25F, 0.5F, 0.75F}[phase];
	}

	// ---------------------------------------------------------------- the picture

	private static Framebuffer fit(Framebuffer f, String name, int w, int h) {
		w = Math.max(1, w);
		h = Math.max(1, h);
		if (f == null) return new SimpleFramebuffer("The Watcher, " + name, w, h, false);
		if (f.textureWidth != w || f.textureHeight != h) f.resize(w, h);
		return f;
	}

	private interface Fill {
		void with(RenderPass pass);
	}

	private static void draw(RenderPipeline p, Framebuffer to, boolean block, Fill fill) {
		try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> p.getLocation().toString(), to.getColorAttachmentView(), OptionalInt.empty())) {
			pass.setPipeline(p);
			if (block) pass.setUniform("Lens", lens);
			fill.with(pass);
			pass.draw(0, 3);
		}
	}

	private static void bind(RenderPass pass, String name, GpuTextureView view, boolean smooth) {
		pass.bindTexture(name, view, RenderSystem.getSamplerCache().get(smooth ? FilterMode.LINEAR : FilterMode.NEAREST));
	}

	private static void copyMain(Framebuffer main) {
		copy = fit(copy, "copy", main.textureWidth, main.textureHeight);
		RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(main.getColorAttachment(), copy.getColorAttachment(), 0, 0, 0, 0, 0, main.textureWidth, main.textureHeight);
	}

	/** Straight after the world, before the hand: whatever needs to know how far away things are. */
	public static void world(Camera camera, Matrix4fc turn, Matrix4fc projection, Vector4f air, float tick) {
		ready = false;
		MinecraftClient mc = MinecraftClient.getInstance();
		if (!on() || mc.world == null || mc.player == null) return;
		try {
			Framebuffer main = mc.getFramebuffer();
			AIR_COLOR.set(air);
			VIEW.set(projection).mul(turn);
			fill(mc, mc.world, mc.player, camera, main, tick);
			ready = true;
			if (debug == 2) { // the hand wipes the depth, so it has to be now
				copyMain(main);
				GLOW[0] = fit(GLOW[0], "glow 0", 1, 1);
				picture(main);
				ready = false;
			}
			if (debug > 0 || otherShaders() || main.getDepthAttachmentView() == null) return;
			boolean ao = Pace.corners(), air0 = Pace.mist() || Pace.shafts();
			if (!ao && !air0 && !Pace.glow()) return;
			copyMain(main);
			int hw = (main.textureWidth + 1) / 2, hh = (main.textureHeight + 1) / 2;
			corners = fit(corners, "corners", ao ? hw : 1, ao ? hh : 1);
			soft = fit(soft, "soft corners", ao ? hw : 1, ao ? hh : 1);
			if (ao) {
				draw(CORNERS, corners, true, p -> bind(p, "Depth", main.getDepthAttachmentView(), false));
				draw(SOFTEN, soft, true, p -> bind(p, "Corners", corners.getColorAttachmentView(), false));
			}
			// mist and light have no sharp edges of their own, so a quarter of the pixels is enough for them
			haze = fit(haze, "haze", air0 ? hw : 1, air0 ? hh : 1);
			if (air0) draw(HAZE, haze, true, p -> bind(p, "Depth", main.getDepthAttachmentView(), false));
			draw(AIR, main, true, p -> {
				bind(p, "Picture", copy.getColorAttachmentView(), false);
				bind(p, "Depth", main.getDepthAttachmentView(), false);
				bind(p, "Corners", soft.getColorAttachmentView(), false);
				bind(p, "Haze", haze.getColorAttachmentView(), false);
			});
		} catch (RuntimeException e) {
			fail("the mist and shadows", e);
		}
	}

	/** After the hand, before the hearts and the hotbar. */
	public static void film() {
		if (!ready || !on()) return;
		ready = false;
		try {
			Framebuffer main = MinecraftClient.getInstance().getFramebuffer();
			boolean glow = Pace.glow() && debug == 0 && !otherShaders();
			copyMain(main);
			int w = main.textureWidth, h = main.textureHeight;
			for (int i = 0; i < GLOW.length; i++) GLOW[i] = fit(GLOW[i], "glow " + i, glow ? w >> i + 2 : 1, glow ? h >> i + 2 : 1);
			if (glow) {
				draw(BRIGHT, GLOW[0], true, p -> bind(p, "Picture", copy.getColorAttachmentView(), true));
				for (int i = 1; i < GLOW.length; i++) {
					Framebuffer from = GLOW[i - 1];
					draw(DOWN, GLOW[i], false, p -> bind(p, "Picture", from.getColorAttachmentView(), true));
				}
				for (int i = GLOW.length - 1; i > 0; i--) {
					Framebuffer from = GLOW[i];
					draw(UP, GLOW[i - 1], false, p -> bind(p, "Picture", from.getColorAttachmentView(), true));
				}
			}
			picture(main);
		} catch (RuntimeException e) {
			fail("the picture", e);
		}
	}

	private static void picture(Framebuffer main) {
		draw(FILM, main, true, p -> {
			bind(p, "Picture", copy.getColorAttachmentView(), true);
			bind(p, "Glow", GLOW[0].getColorAttachmentView(), true);
			bind(p, "Depth", main.getDepthAttachmentView(), false);
		});
	}

	/** 0 in the middle of the night, 1 in the middle of the day. */
	public static float day(ClientWorld w) {
		return unit((float) Math.cos(sunAngle(w) * Math.PI * 2) * 2.5F + 0.4F) * (1 - 0.4F * w.getRainGradient(1));
	}

	/** What the time of day and the weather do to the colors: a cold morning, a dusty afternoon, rain, a storm. */
	private static float[] hour(float angle, float rain, float storm, float open) {
		float clear = open * (1 - rain) * (1 - Math.min(1, ClientWar.ash + ClientWar.black + ClientWar.eye));
		return new float[]{unit(1 - Math.abs(angle - 0.795F) / 0.105F) * clear, unit(1 - Math.abs(angle - 0.17F) / 0.11F) * clear, rain * open * (1 - ClientWar.black), storm * open};
	}

	/** Eyes take a moment. Into the light everything is too bright for a second; into the dark there is nothing for two or three. */
	private static void eyes(ClientWorld w, ClientPlayerEntity p, Camera camera, Vec3d at, BlockPos b, boolean sky, float day, boolean moon, float rain, float dt, boolean elsewhere) {
		DnConfig c = DnConfig.get();
		looked += dt;
		if (looked > 0.1F) {
			looked = 0;
			Vec3d dir = Vec3d.fromPolar(camera.getPitch(), camera.getYaw());
			var r = w.raycast(new net.minecraft.world.RaycastContext(at, at.add(dir.multiply(20)), net.minecraft.world.RaycastContext.ShapeType.VISUAL, net.minecraft.world.RaycastContext.FluidHandling.NONE, p));
			float out = sky ? (0.10F + 0.90F * day) * (1 - 0.35F * rain) * (1 - 0.5F * ClientWar.black) : 0.35F;
			seen = 0.6F * bright(w, BlockPos.ofFloored(r.getPos().subtract(dir.multiply(0.3))), out) + 0.4F * bright(w, b, out);
			if (at.squaredDistanceTo(stood) > 24 * 24) used = seen; // somewhere else altogether
			stood = at;
		}
		if (!c.graphics.eyes || elsewhere || p.hasStatusEffect(StatusEffects.BLINDNESS) || p.hasStatusEffect(StatusEffects.NIGHT_VISION)) {
			used = seen;
			exposure = 1;
			return;
		}
		used = ease(used, seen, dt, seen > used ? 0.75F : 2.1F);
		float e = (float) Math.pow(2, (seen - used) * 1.25F);
		exposure = ease(exposure, Math.max(c.accessibility.noExtraDarkness ? 0.9F : 0.48F, Math.min(c.accessibility.disableFlashing ? 1.12F : 1.9F, e)), dt, 0.12F);
	}

	private static float bright(ClientWorld w, BlockPos b, float out) {
		float s = w.getLightLevel(net.minecraft.world.LightType.SKY, b) / 15F, l = w.getLightLevel(net.minecraft.world.LightType.BLOCK, b) / 15F;
		return Math.max(out * s * s, 0.62F * l * (0.4F + 0.6F * l));
	}

	/** For the tests. */
	public static float exposure() {
		return exposure;
	}

	private static float ease(float from, float to, float seconds, float time) {
		return from + (to - from) * (1 - (float) Math.exp(-seconds / time));
	}

	private static void fill(MinecraftClient mc, ClientWorld w, ClientPlayerEntity p, Camera camera, Framebuffer main, float tick) {
		DnConfig c = DnConfig.get();
		DnConfig.Graphics g = c.graphics;
		long now = System.nanoTime();
		float dt = last == 0 ? 0.05F : Math.min(0.25F, (now - last) / 1e9F);
		last = now;
		clock = (clock + dt) % 3600;

		Vec3d at = camera.getCameraPos();
		BlockPos b = BlockPos.ofFloored(at);
		boolean sky = w.getDimension().hasSkyLight();
		roof = ease(roof, sky && w.isSkyVisible(b) ? 0 : 1, dt, 0.7F);
		int lowest = Integer.MAX_VALUE;
		for (int i = 0; i < 5; i++) {
			int x = b.getX() + (i == 1 ? 14 : i == 2 ? -14 : 0), z = b.getZ() + (i == 3 ? 14 : i == 4 ? -14 : 0);
			if (w.isChunkLoaded(x >> 4, z >> 4)) lowest = Math.min(lowest, w.getTopY(Heightmap.Type.WORLD_SURFACE, x, z));
		}
		float floor = lowest == Integer.MAX_VALUE || !sky || at.y < lowest - 6 ? (float) p.getY() : Math.max(lowest, (float) p.getY() - 26);
		ground = Math.abs(floor - ground) > 40 ? floor : ease(ground, floor, dt, 2.2F);
		hurt = ease(hurt, p.isCreative() || p.isSpectator() ? 0 : unit(1 - p.getHealth() / (p.getMaxHealth() * 0.45F)), dt, 0.5F);

		String place = w.getRegistryKey().getValue().getNamespace().equals(DoctorNowhereMod.MOD_ID) ? w.getRegistryKey().getValue().getPath() : "";
		float dream = place.equals("dream") || place.equals("elsewhere") ? 1 : 0, cult = place.equals("cult") ? 1 : 0, intake = place.equals("intake") ? 1 : 0;

		float angle = sunAngle(w), y = (float) Math.cos(angle * Math.PI * 2), x = -(float) Math.sin(angle * Math.PI * 2), rain = w.getRainGradient(tick);
		float day = sky ? unit(y * 2.5F + 0.4F) : 0;
		boolean moon = y < -0.02F;
		float strong = !sky ? 0 : moon ? unit((-y - 0.02F) * 4) * (0.12F + 0.30F * moonSize(w)) : unit(y * 4 + 0.3F);
		if (moon && ClientWar.eye > 0.1F) strong = Math.max(strong, 0.5F * ClientWar.eye);
		strong *= (1 - rain * 0.92F) * (1 - Math.min(1, ClientWar.ash * 0.75F + ClientWar.black + ClientWar.fog * 0.7F + ClientWar.snow * 0.5F + ClientWar.smoke * 0.35F));
		float low = unit(1 - Math.abs(y) * 3.2F);
		float mist = 0;
		if (Pace.mist() && camera.getSubmersionType() == CameraSubmersionType.NONE) {
			mist = dream > 0 ? 0.012F : cult + intake > 0 ? 0.008F : !sky ? 0.012F : 0.010F + 0.034F * (1 - day) + 0.036F * low + 0.022F * rain + 0.02F * ClientWar.fog;
			mist *= 1 - 0.62F * roof;
		}
		float mad = c.accessibility.disableVisualDistortion ? 0 : unit((62 - ClientWar.sanity) / 62F);
		float warp = c.accessibility.disableVisualDistortion ? 0 : 1;
		float sight = Math.min(ClientWar.sight(), mc.options.getClampedViewDistance() * 16F);
		boolean water = camera.getSubmersionType() == CameraSubmersionType.WATER;

		eyes(w, p, camera, at, b, sky, day, moon, rain, dt, dream + cult + intake > 0);
		float open = sky && place.isEmpty() ? 1 - 0.8F * roof : 0;
		float[] hour = hour(angle, rain, w.getThunderGradient(tick), open), far = open > 0 ? com.doctornowhere.client.world.Smokes.light(tick) : new float[4];

		VIEW.invert(BACK);
		if (lens == null) lens = RenderSystem.getDevice().createBuffer(() -> "The Watcher, lens", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, LENS_SIZE);
		try (MemoryStack stack = MemoryStack.stackPush()) {
			float mw = main.textureWidth, mh = main.textureHeight;
			java.nio.ByteBuffer all = Std140Builder.onStack(stack, LENS_SIZE)
					.putMat4f(BACK).putMat4f(VIEW)
					.putVec4((float) (at.x - Math.floor(at.x / 2048) * 2048), (float) at.y, (float) (at.z - Math.floor(at.z / 2048) * 2048), clock)
					.putVec4(moon ? -x : x, moon ? -y : y, 0, strong)
					.putVec4(moon ? 0.52F + 0.42F * ClientWar.eye : 1.0F, moon ? 0.66F - 0.50F * ClientWar.eye : 0.90F - 0.34F * low, moon ? 0.92F - 0.78F * ClientWar.eye : 0.76F - 0.48F * low, moon ? 1 : 0)
					.putVec4(AIR_COLOR.x, AIR_COLOR.y, AIR_COLOR.z, sight)
					.putVec4(mist, ground + 0.4F, 0.34F, clock * 0.035F)
					.putVec4(mw, mh, 1 / mw, 1 / mh)
					.putVec4(mad, hurt, ScreenEffects.gloom(), ClientWar.eye)
					.putVec4(ClientWar.ash, ClientWar.black, ClientWar.fog, ClientWar.snow)
					.putVec4(Pace.corners() ? 0.92F : 0, Pace.glow() ? 0.95F : 0, Pace.shafts() ? 1 : 0, g.grain && !c.accessibility.disableFlashing ? 1 : 0)
					.putVec4(0.85F, warp, Pace.corners() ? 1 : 0, ClientWar.smoke)
					.putVec4(dream, cult, intake, roof)
					.putVec4(Pace.samples(), debug, day, water ? 1 : 0)
					.putVec4(Tape.amount(), Tape.glitch(), g.tapeSquare ? 1 : 0, Tape.blur())
					.putVec4(hour[0], hour[1], hour[2], hour[3])
					.putVec4(exposure, 0, 0, 0)
					.putVec4(far[0], far[1], far[2], far[3]).get();
			if (debug > 0) {
				sent = new float[LENS_SIZE / 4];
				for (int i = 0; i < sent.length; i++) sent[i] = all.getFloat(i * 4);
			}
			RenderSystem.getDevice().createCommandEncoder().writeToBuffer(lens.slice(), all);
		}
	}

	// ---------------------------------------------------------------- shader packs

	private static Method inUse;
	private static Object api;
	private static boolean asked;

	/** With a shader pack running, the pack does shadows, mist and glow, and this only does the color and the nerves. */
	public static boolean otherShaders() {
		if (!asked) {
			asked = true;
			if (FabricLoader.getInstance().isModLoaded("iris")) try {
				Class<?> k = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
				api = k.getMethod("getInstance").invoke(null);
				inUse = k.getMethod("isShaderPackInUse");
			} catch (ReflectiveOperationException | LinkageError e) {
				inUse = null;
			}
		}
		if (inUse == null) return false;
		try {
			return (boolean) inUse.invoke(api);
		} catch (ReflectiveOperationException e) {
			return false;
		}
	}
}
