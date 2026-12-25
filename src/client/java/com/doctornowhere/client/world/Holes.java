package com.doctornowhere.client.world;

import com.doctornowhere.DoctorNowhereMod;
import com.doctornowhere.client.model.Gait;
import com.doctornowhere.client.render.Pace;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.item.GunItem;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.LivingEntity;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/** What bullets and shells leave behind: holes in walls, burnt ground, and the dust that comes off them. Only on this computer. */
public final class Holes {
	/** On the left half a burn as seen from above, on the right half sixteen holes. */
	private static final Identifier TEXTURE = DoctorNowhereMod.id("textures/entity/holes.png");
	private static final int STONE = 0, WOOD = 4, EARTH = 8, METAL = 12, CLOTH = 14, LIFE = 20 * 150, BURNT = 20 * 300;
	private static final Random RANDOM = new Random();

	private static final class One {
		BlockPos at;
		BlockState was;
		Direction side;
		/** The four corners, from where it is, and the part of the picture each one gets. */
		final float[] c = new float[12], uv = new float[8];
		double x, y, z;
		int color, life, light = -1;
		float strong;
		long born;
	}

	private record Later(Vec3d at, float power, long when) {}

	private static final List<One> ALL = new ArrayList<>();
	private static final ArrayDeque<Later> LATER = new ArrayDeque<>();
	private static int budget = 40;

	private Holes() {}

	public static void clear() {
		ALL.clear();
		LATER.clear();
	}

	public static int count() {
		return ALL.size();
	}

	private static int most() {
		int n = DnConfig.get().graphics.preset.equals("low") ? 160 : DnConfig.get().graphics.preset.equals("medium") ? 420 : 800;
		return Pace.step() >= 3 ? n / 2 : n;
	}

	private static float reach() {
		return DnConfig.get().graphics.preset.equals("low") || Pace.step() >= 3 ? 28 : 52;
	}

	// ---------------------------------------------------------------- bullets

	/** Somebody has fired: whoever stands behind the gun feels it. @return what it was fired from, if anybody can tell */
	public static GunItem.Kind fired(ClientWorld w, double x, double y, double z) {
		LivingEntity by = null;
		double best = 3.2;
		for (LivingEntity e : w.getEntitiesByClass(LivingEntity.class, new Box(x - 2.4, y - 2.6, z - 2.4, x + 2.4, y + 1, z + 2.4), e -> e.getMainHandStack().getItem() instanceof GunItem)) {
			double d = e.getEyePos().squaredDistanceTo(x, y + 0.2, z);
			d = Math.abs(Math.sqrt(d) - 1.5);
			if (d < best) {
				best = d;
				by = e;
			}
		}
		for (int i = 0, n = count(2.4 * Pace.bits()); i < n; i++) w.addParticleClient(new DustParticleEffect(i % 2 == 0 ? 0xB9B4AB : 0x8F8A82, 1.3F), x + RANDOM.nextGaussian() * 0.05, y + RANDOM.nextGaussian() * 0.05, z + RANDOM.nextGaussian() * 0.05, 0, 0.25, 0);
		if (by == null) return null;
		if (by instanceof SoldierEntity s && s.motion instanceof Gait g) g.fired();
		return ((GunItem) by.getMainHandStack().getItem()).kind;
	}

	/** A bullet has arrived. @param dir the way it was going */
	public static void hit(ClientWorld w, Vec3d end, Vec3d dir, double length, int pellets) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (!DnConfig.get().graphics.holes || mc.player == null) return;
		double d = mc.gameRenderer.getCamera().getCameraPos().squaredDistanceTo(end);
		if (d > 72 * 72) return;
		Vec3d from = end.subtract(dir.multiply(length));
		Vec3d first = one(w, mc, from, end.add(dir.multiply(0.35)), d); // where it went in
		if (first != null && first.distanceTo(end) > 0.8) one(w, mc, end.subtract(dir.multiply(0.7)), end.add(dir.multiply(0.35)), d); // it went through, and on
		if (pellets < 5) return;
		for (int i = 0; i < 6; i++) {
			Vec3d o = dir.add(RANDOM.nextGaussian() * 0.045, RANDOM.nextGaussian() * 0.045, RANDOM.nextGaussian() * 0.045).normalize();
			one(w, mc, from, from.add(o.multiply(length + 3)), d);
		}
	}

	private static Vec3d one(ClientWorld w, MinecraftClient mc, Vec3d from, Vec3d to, double far) {
		if (budget-- <= 0) return null;
		BlockHitResult r = w.raycast(new RaycastContext(from, to, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, mc.player));
		if (r.getType() != HitResult.Type.BLOCK || r.isInsideBlock()) return null;
		BlockPos b = r.getBlockPos();
		BlockState s = w.getBlockState(b);
		BlockSoundGroup g = s.getSoundGroup();
		if (g == BlockSoundGroup.GLASS || s.isIn(BlockTags.LEAVES)) return r.getPos();
		int kind = kind(s, g), tint = s.getMapColor(w, b).color;
		dust(w, r.getPos(), r.getSide(), s, kind, tint, far);
		if (far > reach() * reach() * 1.3) return r.getPos();
		float size = kind == EARTH ? 0.11F + RANDOM.nextFloat() * 0.05F : kind == WOOD ? 0.075F + RANDOM.nextFloat() * 0.03F : kind == STONE ? 0.10F + RANDOM.nextFloat() * 0.05F : 0.065F;
		int cell = kind + RANDOM.nextInt(kind >= METAL ? 2 : 4);
		add(w, b, s, r.getSide(), r.getPos(), size, RANDOM.nextFloat() * MathHelper.TAU, 0.5F + cell % 4 / 8F, cell / 4 / 4F, 0.125F, 0.25F, light(tint, kind == EARTH ? 0.30F : 0.55F), 0.95F, LIFE);
		return r.getPos();
	}

	private static int kind(BlockState s, BlockSoundGroup g) {
		if (s.isIn(BlockTags.LOGS) || s.isIn(BlockTags.PLANKS) || g == BlockSoundGroup.WOOD || s.isIn(BlockTags.WOODEN_STAIRS) || s.isIn(BlockTags.WOODEN_SLABS)) return WOOD;
		if (g == BlockSoundGroup.METAL || g == BlockSoundGroup.IRON || g == BlockSoundGroup.COPPER || g == BlockSoundGroup.NETHERITE || g == BlockSoundGroup.ANVIL || g == BlockSoundGroup.CHAIN || g == BlockSoundGroup.LANTERN) return METAL;
		if (g == BlockSoundGroup.WOOL) return CLOTH;
		if (s.isIn(BlockTags.DIRT) || s.isIn(BlockTags.SAND) || g == BlockSoundGroup.GRASS || g == BlockSoundGroup.GRAVEL || g == BlockSoundGroup.SAND || g == BlockSoundGroup.SNOW || g == BlockSoundGroup.POWDER_SNOW || g == BlockSoundGroup.MUD || g == BlockSoundGroup.ROOTED_DIRT || g == BlockSoundGroup.WET_GRASS)
			return EARTH;
		return STONE;
	}

	/** The color of the block, closer to white: broken edges and dust are paler than what they come from. */
	private static int light(int c, float by) {
		int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255, grey = (r + g + b) / 3;
		r = (r + grey) / 2;
		g = (g + grey) / 2;
		b = (b + grey) / 2;
		return (int) (r + (235 - r) * by) << 16 | (int) (g + (230 - g) * by) << 8 | (int) (b + (222 - b) * by);
	}

	private static void dust(ClientWorld w, Vec3d at, Direction side, BlockState s, int kind, int tint, double far) {
		double bits = Pace.bits();
		int nx = side.getOffsetX(), ny = side.getOffsetY(), nz = side.getOffsetZ();
		double x = at.x + nx * 0.05, y = at.y + ny * 0.05, z = at.z + nz * 0.05;
		if (kind == METAL) {
			for (int i = 0, n = count(3 * bits); i < n; i++) w.addParticleClient(ParticleTypes.ELECTRIC_SPARK, x, y, z, nx * 0.6 + RANDOM.nextGaussian() * 0.5, ny * 0.6 + 0.2 + RANDOM.nextGaussian() * 0.4, nz * 0.6 + RANDOM.nextGaussian() * 0.5);
			return;
		}
		if (kind == EARTH && far < 40 * 40) for (int i = 0, n = count(3 * bits); i < n; i++) // it jumps up in a little fountain
			w.addParticleClient(new BlockStateParticleEffect(ParticleTypes.BLOCK, s), x, y, z, RANDOM.nextGaussian() * 0.04, 0.16 + RANDOM.nextDouble() * 0.16, RANDOM.nextGaussian() * 0.04);
		if (kind == CLOTH) return;
		var puff = new DustParticleEffect(light(tint, kind == WOOD ? 0.25F : 0.45F), kind == WOOD ? 0.9F : 1.7F);
		for (int i = 0, n = count((kind == WOOD ? 1.5 : 3) * bits); i < n; i++) {
			double out = 0.05 + RANDOM.nextDouble() * 0.3;
			w.addParticleClient(puff, x + nx * out + RANDOM.nextGaussian() * 0.06, y + ny * out + RANDOM.nextGaussian() * 0.06, z + nz * out + RANDOM.nextGaussian() * 0.06, nx * 0.6, ny * 0.6 + 0.1, nz * 0.6);
		}
	}

	private static int count(double n) {
		return (int) (n + RANDOM.nextDouble());
	}

	// ---------------------------------------------------------------- shells

	/** Something has blown up. The ground is only looked at once the blocks that went with it are gone. */
	public static void blast(double x, double y, double z, float power) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (!DnConfig.get().graphics.holes || mc.world == null || LATER.size() > 24) return;
		LATER.add(new Later(new Vec3d(x, y, z), power, mc.world.getTime() + 4));
		BlockPos b = BlockPos.ofFloored(x, y - 0.6, z);
		BlockState s = mc.world.getBlockState(b);
		if (s.isAir()) s = mc.world.getBlockState(b.down());
		if (s.isAir() || mc.gameRenderer.getCamera().getCameraPos().squaredDistanceTo(x, y, z) > 90 * 90) return;
		double bits = Pace.bits();
		for (int i = 0, n = count(26 * bits); i < n; i++) { // earth and stones, up and outwards
			double a = RANDOM.nextDouble() * Math.PI * 2, out = 0.05 + RANDOM.nextDouble() * 0.16;
			mc.world.addParticleClient(new BlockStateParticleEffect(ParticleTypes.DUST_PILLAR, s), x, y + 0.2, z, Math.cos(a) * out, 0.35 + RANDOM.nextDouble() * 0.55, Math.sin(a) * out);
		}
		var cloud = new DustParticleEffect(light(s.getMapColor(mc.world, b).color, 0.2F), 4);
		for (int i = 0, n = count(22 * bits); i < n; i++) {
			double a = RANDOM.nextDouble() * Math.PI * 2, r = power * (0.3 + RANDOM.nextDouble() * 0.9);
			mc.world.addParticleClient(cloud, x + Math.cos(a) * r, y + 0.1 + RANDOM.nextDouble() * 0.9, z + Math.sin(a) * r, Math.cos(a), 0.6, Math.sin(a));
		}
	}

	/** One burn over everything around it, cut into the sides of the blocks it falls on. */
	private static void burn(ClientWorld w, Later l) {
		float r = MathHelper.clamp(l.power * 0.85F, 1.6F, 5F);
		int n = 0, most = Math.min(110, most() / 4);
		BlockPos c = BlockPos.ofFloored(l.at);
		int k = MathHelper.ceil(r);
		for (BlockPos p : BlockPos.iterateOutwards(c, k, k, k)) {
			if (n >= most) return;
			BlockState s = w.getBlockState(p);
			if (s.isAir() || !s.isOpaqueFullCube()) continue;
			for (Direction d : Direction.values()) {
				int nx = d.getOffsetX(), ny = d.getOffsetY(), nz = d.getOffsetZ();
				double fx = p.getX() + 0.5 + nx * 0.5, fy = p.getY() + 0.5 + ny * 0.5, fz = p.getZ() + 0.5 + nz * 0.5;
				float away = (float) ((l.at.x - fx) * nx + (l.at.y - fy) * ny + (l.at.z - fz) * nz);
				if (away <= 0.02F || away > r || w.getBlockState(p.offset(d)).isOpaqueFullCube()) continue;
				One o = new One();
				Direction.Axis a = d.getAxis();
				// along the side: how far this square of it is from the middle, in both directions
				float u = (float) (a == Direction.Axis.X ? fz - l.at.z : fx - l.at.x), v = (float) (a == Direction.Axis.Y ? fz - l.at.z : fy - l.at.y);
				float u0 = MathHelper.clamp(u - 0.5F, -r, r), u1 = MathHelper.clamp(u + 0.5F, -r, r), v0 = MathHelper.clamp(v - 0.5F, -r, r), v1 = MathHelper.clamp(v + 0.5F, -r, r);
				if (u1 - u0 < 0.02F || v1 - v0 < 0.02F || Math.hypot(u, v) > r + 0.4) continue;
				for (int i = 0; i < 4; i++) {
					float uu = i == 0 || i == 3 ? u0 : u1, vv = i < 2 ? v0 : v1;
					o.c[i * 3] = a == Direction.Axis.X ? 0 : uu - u;
					o.c[i * 3 + 1] = a == Direction.Axis.Y ? 0 : vv - v;
					o.c[i * 3 + 2] = a == Direction.Axis.X ? uu - u : a == Direction.Axis.Y ? vv - v : 0;
					o.uv[i * 2] = (0.5F + uu / r * 0.5F) * 0.5F;
					o.uv[i * 2 + 1] = 0.5F + vv / r * 0.5F;
				}
				put(w, o, p.toImmutable(), s, d, fx, fy, fz, 0xFFFFFF, 0.92F * (1 - away / r * 0.8F), BURNT);
				n++;
			}
		}
	}

	private static void put(ClientWorld w, One o, BlockPos b, BlockState s, Direction d, double x, double y, double z, int color, float strong, int life) {
		o.at = b;
		o.was = s;
		o.side = d;
		o.x = x;
		o.y = y;
		o.z = z;
		o.color = color;
		o.strong = strong;
		o.life = life;
		o.born = w.getTime();
		o.light = WorldRenderer.getLightmapCoordinates(w, b.offset(d));
		ALL.add(o);
		while (ALL.size() > most()) ALL.remove(0);
	}

	private static void add(ClientWorld w, BlockPos b, BlockState s, Direction d, Vec3d at, float size, float turn, float u, float v, float du, float dv, int color, float strong, int life) {
		One o = new One();
		Direction.Axis a = d.getAxis();
		float sin = MathHelper.sin(turn) * size, cos = MathHelper.cos(turn) * size;
		// never over the edge of the block it is in
		double x = a == Direction.Axis.X ? at.x : keep(at.x, b.getX(), size), y = a == Direction.Axis.Y ? at.y : keep(at.y, b.getY(), size), z = a == Direction.Axis.Z ? at.z : keep(at.z, b.getZ(), size);
		for (int i = 0; i < 4; i++) {
			float p = i == 0 || i == 3 ? -1 : 1, q = i < 2 ? -1 : 1, m = p * cos - q * sin, n = p * sin + q * cos;
			o.c[i * 3] = a == Direction.Axis.X ? 0 : m;
			o.c[i * 3 + 1] = a == Direction.Axis.Y ? 0 : n;
			o.c[i * 3 + 2] = a == Direction.Axis.X ? m : a == Direction.Axis.Y ? n : 0;
			o.uv[i * 2] = u + (p + 1) / 2 * du;
			o.uv[i * 2 + 1] = v + (q + 1) / 2 * dv;
		}
		put(w, o, b, s, d, x, y, z, color, strong, life);
	}

	private static double keep(double v, int block, float size) {
		return MathHelper.clamp(v, block + size * 0.8, block + 1 - size * 0.8);
	}

	// ---------------------------------------------------------------- time, and showing it

	public static void tick(MinecraftClient mc) {
		budget = 40;
		if (mc.world == null || mc.player == null) return;
		long now = mc.world.getTime();
		while (!LATER.isEmpty() && (LATER.peek().when <= now || LATER.peek().when > now + 40)) burn(mc.world, LATER.poll());
		if (ALL.isEmpty() || mc.player.age % 5 != 0) return;
		int part = mc.player.age / 5 & 7;
		for (Iterator<One> it = ALL.iterator(); it.hasNext(); ) {
			One o = it.next();
			if (now - o.born > o.life || now < o.born || mc.player.squaredDistanceTo(o.x, o.y, o.z) > 100 * 100 || mc.world.getBlockState(o.at) != o.was) it.remove();
			else if ((o.at.hashCode() & 7) == part) o.light = WorldRenderer.getLightmapCoordinates(mc.world, o.at.offset(o.side));
		}
	}

	public static void draw(WorldRenderContext c) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (ALL.isEmpty() || mc.world == null || !DnConfig.get().graphics.holes) return;
		Vec3d eye = c.worldState().cameraRenderState.pos;
		long now = mc.world.getTime();
		double reach = reach();
		List<One> near = new ArrayList<>();
		for (One o : ALL) {
			double far = o.life == BURNT ? reach * 1.7 : reach, dx = eye.x - o.x, dy = eye.y - o.y, dz = eye.z - o.z;
			// only the ones that face this way
			if (dx * dx + dy * dy + dz * dz < far * far && dx * o.side.getOffsetX() + dy * o.side.getOffsetY() + dz * o.side.getOffsetZ() > 0) near.add(o);
		}
		if (near.isEmpty()) return;
		c.commandQueue().submitCustom(c.matrices(), RenderLayers.entityTranslucent(TEXTURE), (entry, to) -> {
			for (One o : near) one(o, entry, to, eye, now, o.life == BURNT ? reach * 1.7 : reach);
		});
	}

	private static void one(One o, MatrixStack.Entry e, VertexConsumer to, Vec3d eye, long now, double reach) {
		float x = (float) (o.x - eye.x), y = (float) (o.y - eye.y), z = (float) (o.z - eye.z), d = MathHelper.sqrt(x * x + y * y + z * z);
		float a = o.strong * Math.min(1, (o.life - (now - o.born)) / (o.life * 0.3F)) * MathHelper.clamp((float) (reach - d) / 8, 0, 1);
		int color = (int) (255 * MathHelper.clamp(a, 0, 1)) << 24 | o.color;
		if (color >>> 24 < 6) return;
		int nx = o.side.getOffsetX(), ny = o.side.getOffsetY(), nz = o.side.getOffsetZ();
		float up = 0.004F + d * 0.0010F + (o.life == BURNT ? 0 : 0.002F);
		for (int i = 0; i < 4; i++) to.vertex(e, x + o.c[i * 3] + nx * up, y + o.c[i * 3 + 1] + ny * up, z + o.c[i * 3 + 2] + nz * up)
				.color(color).texture(o.uv[i * 2], o.uv[i * 2 + 1]).overlay(OverlayTexture.DEFAULT_UV).light(o.light).normal(e, nx, ny, nz);
	}
}
