package com.doctornowhere.client.world;

import com.doctornowhere.DoctorNowhereMod;
import com.doctornowhere.client.model.BeastMotion;
import com.doctornowhere.client.model.BeastPoser;
import com.doctornowhere.client.model.CreatureMesh;
import com.doctornowhere.client.model.Gait;
import com.doctornowhere.client.model.Ragdoll;
import com.doctornowhere.client.model.SkinBody;
import com.doctornowhere.client.render.Pace;
import com.doctornowhere.client.render.People;
import com.doctornowhere.client.render.SoldierRenderState;
import com.doctornowhere.client.render.SoldierRenderer;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.CorpseEntity;
import com.doctornowhere.entity.Creature;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.item.GunItem;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.fluid.FluidState;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Everybody who has just died, falling the way a body falls. Every computer works this out for itself, so nothing about it goes
 * over the network; the server only knows roughly where the body is, and it is never far from there.
 */
public final class Dolls {
	/** One of them. */
	public static final class Doll {
		public final Ragdoll body;
		public final float[][] pose;
		/** What it hangs on, if anything: the body the server knows about, or a monster. */
		private final Entity of;
		private final long born;
		private double slack = 2.4;
		private boolean landed;
		/** It has got too far away from where it should be; the old way will do. */
		public boolean over;
		private int scrape;
		// for those the server has nothing left of
		private CreatureMesh mesh;
		private Identifier skin;
		private int light = -1, life;

		private Doll(Ragdoll body, Entity of, long born) {
			this.body = body;
			this.of = of;
			this.born = born;
			pose = new float[body.bones][16];
		}
	}

	private record Seen(SoldierRenderState state, long when) {}

	private record Shot(Vec3d end, Vec3d dir, float force, long when) {}

	private record Blow(Vec3d at, float power, long when) {}

	private static final List<Doll> ALL = new ArrayList<>();
	private static final Map<Integer, Seen> GONE = new HashMap<>();
	private static final List<Shot> SHOTS = new ArrayList<>();
	private static final List<Blow> BLOWS = new ArrayList<>();
	/** How those lay that are too far away to be shown at all, by who they were. */
	private static final Map<Integer, Doll> KEPT = new java.util.LinkedHashMap<>();
	private static final Map<Integer, Long> HIDDEN = new HashMap<>();

	private Dolls() {}

	public static void clear() {
		ALL.clear();
		GONE.clear();
		SHOTS.clear();
		BLOWS.clear();
		HIDDEN.clear();
		KEPT.clear();
	}

	public static int count() {
		return ALL.size();
	}

	public static int moving() {
		int n = 0;
		for (Doll d : ALL) if (!d.body.asleep) n++;
		return n;
	}

	public static List<Doll> all() {
		return List.copyOf(ALL);
	}

	private static int most() {
		int n = switch (DnConfig.get().graphics.preset) {
			case "low" -> 6;
			case "medium" -> 14;
			case "high" -> 26;
			default -> 44;
		};
		return Pace.step() >= 3 ? n / 2 : n;
	}

	private static boolean room(double x, double y, double z) {
		return DnConfig.get().graphics.ragdolls && moving() < most() && MinecraftClient.getInstance().gameRenderer.getCamera().getCameraPos().squaredDistanceTo(x, y, z) < 56 * 56;
	}

	// ---------------------------------------------------------------- how they die

	/** A soldier is not there any more. If a body turns up in the next moment, it begins the way he was last seen. */
	public static void gone(SoldierEntity e) {
		if (e.motion instanceof Gait g && g.last instanceof SoldierRenderState s && e.getEntityWorld() instanceof ClientWorld w) GONE.put(e.getId(), new Seen(s, w.getTime()));
	}

	/** A bullet on its way: where it will end, and how hard. */
	public static void shot(ClientWorld w, Vec3d end, Vec3d dir, GunItem.Kind kind) {
		float force = kind == null ? 0.16F : MathHelper.clamp(0.07F + 0.0030F * kind.body * Math.min(kind.pellets, 8), 0.08F, 0.34F);
		SHOTS.add(new Shot(end, dir, force, w.getTime()));
		if (SHOTS.size() > 60) SHOTS.remove(0);
	}

	/** And now it is there. Whoever lies in the way feels it as well. */
	public static void arrived(Vec3d end, Vec3d dir) {
		for (Doll d : ALL) if (Math.abs(d.body.middleX() - end.x) < 2 && Math.abs(d.body.middleZ() - end.z) < 2 && Math.abs(d.body.middleY() - end.y) < 1.6 && age(d) > 3) d.body.hit(end.x, end.y, end.z, (float) dir.x * 0.16F, 0.03F, (float) dir.z * 0.16F, 0.6F);
	}

	private static long age(Doll d) {
		var w = MinecraftClient.getInstance().world;
		return w == null ? 0 : w.getTime() - d.born;
	}

	public static void blast(double x, double y, double z, float power) {
		var w = MinecraftClient.getInstance().world;
		if (w == null) return;
		BLOWS.add(new Blow(new Vec3d(x, y, z), power, w.getTime()));
		if (BLOWS.size() > 20) BLOWS.remove(0);
		for (Doll d : ALL) d.body.blast(x, y, z, power);
	}

	/** Whatever has just happened next to somebody who has just died is what killed him. */
	private static void struck(Doll d, Entity e, long now) {
		Vec3d mid = new Vec3d(e.getX(), e.getY() + 0.9, e.getZ());
		Blow b = null;
		for (Blow o : BLOWS) if (now - o.when <= 4 && o.at.distanceTo(mid) < o.power * 2.6) b = o;
		if (b != null) {
			d.body.blast(b.at.x, b.at.y, b.at.z, b.power);
			return;
		}
		Shot s = null;
		double best = 1.7;
		for (Shot o : SHOTS) if (now - o.when <= 4) {
			double a = Math.max(0, Math.hypot(o.end.x - mid.x, o.end.z - mid.z) + Math.max(0, Math.abs(o.end.y - mid.y) - 1.2));
			if (a < best) {
				best = a;
				s = o;
			}
		}
		Vec3d v = e.getVelocity();
		if (s != null) {
			d.body.hit(s.end.x, s.end.y, s.end.z, (float) s.dir.x * s.force, (float) s.dir.y * s.force + 0.02F, (float) s.dir.z * s.force, 0.65F);
			d.body.push((float) v.x * 0.5F, 0, (float) v.z * 0.5F);
		} else {
			double a = e.getId() * 2.399;
			d.body.push((float) (v.x * 0.9 + Math.cos(a) * 0.02), (float) Math.max(-0.4, Math.min(0.4, v.y)) * 0.6F, (float) (v.z * 0.9 + Math.sin(a) * 0.02));
		}
	}

	// ---------------------------------------------------------------- who they are

	private static void corpse(CorpseEntity c, long now) {
		Seen seen = GONE.remove(c.from());
		if (seen == null || !room(c.getX(), c.getY(), c.getZ())) return; // it was lying here before we came
		SoldierRenderState s = seen.state;
		CreatureMesh body = People.bodyOf(s), head = People.headOf(s);
		SoldierRenderer.pose(body, s);
		Doll d = make(body, head, SoldierRenderer.stand(s), true, s.x, s.y, s.z, c, now);
		struck(d, c, now);
		c.motion = d;
	}

	/** The last thing it did is still in its bones. @return null when it has to do it the old way */
	public static Object monster(WatcherEntity e, CreatureMesh mesh, Creature kind, BeastMotion last, Matrix4f stand, double x, double y, double z) {
		if (kind == Creature.THE_WIDOW_MACHINE || !(e.getEntityWorld() instanceof ClientWorld w) || !room(x, y, z)) return null;
		Doll d = make(mesh, null, stand, BeastPoser.upright(kind), x, y, z, e, w.getTime());
		struck(d, e, w.getTime());
		d.slack = 1.2 + kind.width;
		return d;
	}

	private static Doll make(CreatureMesh mesh, CreatureMesh head, Matrix4f stand, boolean two, double x, double y, double z, Entity of, long now) {
		Ragdoll r = mesh.ragdoll(stand, two, head);
		r.ox = x;
		r.oy = y;
		r.oz = z;
		Doll d = new Doll(r, of, now);
		ALL.add(d);
		r.pose(1, d.pose);
		return d;
	}

	/** Players, and everybody who still has an ordinary skin: the game itself lets them tip over and vanish. */
	private static void skins(MinecraftClient mc, long now) {
		for (Entity e : mc.world.getEntities()) {
			if (!(e instanceof LivingEntity l) || !l.isDead() || l.deathTime > 3 || HIDDEN.containsKey(e.getId()) || e.isInvisible() || e.isSpectator()) continue;
			if (e == mc.player && mc.options.getPerspective().isFirstPerson()) continue;
			Identifier skin;
			boolean slim = false, player = false;
			if (e instanceof AbstractClientPlayerEntity p) {
				skin = p.getSkin().body().texturePath();
				slim = p.getSkin().model() == net.minecraft.entity.player.PlayerSkinType.SLIM;
				player = true;
			} else {
				String n = e instanceof com.doctornowhere.entity.GuardEntity ? "survivor_guard" : e instanceof com.doctornowhere.entity.SurvivorEntity ? "survivor" : e instanceof com.doctornowhere.entity.CollectorEntity ? "collector" : e instanceof com.doctornowhere.entity.ForsakenEntity ? "forsaken" : null;
				if (n == null) continue;
				skin = DoctorNowhereMod.id("textures/entity/" + n + ".png");
			}
			if (!room(e.getX(), e.getY(), e.getZ())) continue;
			CreatureMesh m = SkinBody.of(slim, !player);
			m.rest();
			float walk = l.limbAnimator.getAnimationProgress() * 0.66F, much = Math.min(1, l.limbAnimator.getSpeed());
			m.turn("leg_l", MathHelper.cos(walk) * much, 0, 0);
			m.turn("leg_r", -MathHelper.cos(walk) * much, 0, 0);
			m.turn("arm_l", -MathHelper.cos(walk) * much * 0.7F, 0, 0.05F);
			m.turn("arm_r", MathHelper.cos(walk) * much * 0.7F, 0, -0.05F);
			Doll d = make(m, null, new Matrix4f().rotateY((180 - l.bodyYaw) * MathHelper.RADIANS_PER_DEGREE).scale(0.9375F), true, e.getX(), e.getY(), e.getZ(), null, now);
			d.mesh = m;
			d.skin = skin;
			d.life = player ? 20 * 90 : 20 * 45;
			struck(d, e, now);
			HIDDEN.put(e.getId(), now);
		}
		HIDDEN.values().removeIf(t -> now - t > 60);
	}

	/** Whether something else is being drawn in its place. */
	public static boolean hides(Entity e) {
		return !HIDDEN.isEmpty() && e instanceof LivingEntity l && l.isDead() && HIDDEN.containsKey(e.getId());
	}

	/** Where somebody has his hand on a body, or null. */
	public static Vec3d grip(int player) {
		for (Doll d : ALL) if (d.of instanceof CorpseEntity c && c.dragger() == player && d.body.isHeld()) return new Vec3d(d.body.heldX(), d.body.heldY(), d.body.heldZ());
		return null;
	}

	// ---------------------------------------------------------------- time

	public static void tick(MinecraftClient mc) {
		if (mc.world == null || mc.player == null) {
			clear();
			return;
		}
		if (mc.isPaused()) return;
		ClientWorld w = mc.world;
		long now = w.getTime();
		if (DnConfig.get().graphics.ragdolls) {
			if (!KEPT.isEmpty()) for (Entity e : w.getEntities()) if (e instanceof CorpseEntity c && c.motion == null && c.age < 12) {
				Doll k = KEPT.remove(c.from());
				if (k == null || Math.hypot(k.body.middleX() - c.getX(), k.body.middleZ() - c.getZ()) > 3.5 || Math.abs(k.body.middleY() - c.getY()) > 3) continue;
				Doll d = new Doll(k.body, c, now);
				d.landed = true;
				c.motion = d;
				c.lies(new Vec3d(k.body.middleX(), k.body.middleY() - 0.2, k.body.middleZ()));
				ALL.add(d);
			}
			if (!GONE.isEmpty()) {
				for (Entity e : w.getEntities()) if (e instanceof CorpseEntity c && c.motion == null && c.age < 12 && GONE.containsKey(c.from())) corpse(c, now);
				GONE.values().removeIf(s -> now - s.when > 12 || now < s.when);
			}
			skins(mc, now);
		}
		SHOTS.removeIf(s -> now - s.when > 6 || now < s.when);
		BLOWS.removeIf(s -> now - s.when > 6 || now < s.when);
		if (ALL.isEmpty()) return;
		Ragdoll.Ground ground = ground(w);
		for (Iterator<Doll> it = ALL.iterator(); it.hasNext(); ) {
			Doll d = it.next();
			if (d.over || d.of != null ? d.over || d.of.isRemoved() || d.of.getEntityWorld() != w : now - d.born > d.life || now < d.born) {
				it.remove();
				if (d.of instanceof CorpseEntity c && !d.over && c.getEntityWorld() == w) {
					d.body.drop();
					KEPT.put(c.from(), d);
					if (KEPT.size() > 60) KEPT.remove(KEPT.keySet().iterator().next());
				}
				continue;
			}
			one(d, mc, w, ground, now);
		}
	}

	private static void one(Doll d, MinecraftClient mc, ClientWorld w, Ragdoll.Ground ground, long now) {
		Ragdoll r = d.body;
		double x = r.middleX(), y = r.middleY(), z = r.middleZ();
		if (!w.getChunkManager().isChunkLoaded(MathHelper.floor(x) >> 4, MathHelper.floor(z) >> 4)) return; // too far away: there is no ground to lie on just now
		Entity by = d.of instanceof CorpseEntity c && c.dragger() != 0 ? w.getEntityById(c.dragger()) : null;
		if (by != null) {
			double dx = x - by.getX(), dz = z - by.getZ(), l = Math.max(0.05, Math.hypot(dx, dz));
			if (!r.isHeld()) {
				Vec3d eye = by.getEyePos(), at = eye.add(by.getRotationVec(1).multiply(Math.min(3, eye.distanceTo(new Vec3d(x, y, z)))));
				r.grab(at.x, at.y, at.z);
			}
			r.hand(by.getX() + dx / l * 0.52, by.getY() + (by.isSneaking() ? 0.55 : 0.72), by.getZ() + dz / l * 0.52);
		} else if (r.isHeld()) {
			r.drop();
		}
		// people walk through each other's bodies here, but not without moving them
		for (PlayerEntity p : w.getPlayers()) {
			if (p == by || p.isSpectator() || !p.isAlive() || p.squaredDistanceTo(x, y, z) > 6.5) continue;
			double vx = p.getX() - p.lastX, vz = p.getZ() - p.lastZ;
			if (vx * vx + vz * vz > 0.0009) r.kick(p.getX(), p.getY(), p.getZ(), 0.24F, 0.8F, (float) vx, (float) vz);
		}
		if (r.asleep && (now + d.hashCode()) % 10 == 0 && !stands(d, w)) r.wake(); // somebody has dug the ground away
		if (d.of != null) {
			double dx = d.of.getX() - x, dy = d.of.getY() + 0.15 - y, dz = d.of.getZ() - z, l = Math.hypot(dx, dz), most = by != null ? 1.7 : d.slack;
			if (l > 7 || Math.abs(dy) > 7) {
				d.over = true;
				if (d.of instanceof CorpseEntity c) c.lies(null);
				return;
			} else if (l > most) {
				double k = (l - most) / l * 0.12;
				r.shift((float) (dx * k), 0, (float) (dz * k));
				if (l > most + 0.25) r.wake();
			}
		}
		r.tick(ground);
		if (d.of instanceof CorpseEntity c && (!r.asleep || !c.lies())) c.lies(new Vec3d(r.middleX(), r.middleY() - 0.2, r.middleZ())); // so that one can point at it
		if (r.thud > 0.22F && !d.landed) {
			d.landed = true;
			w.playSoundClient(x, y, z, r.thud > 0.55F ? SoundEvents.ENTITY_GENERIC_BIG_FALL : SoundEvents.ENTITY_GENERIC_SMALL_FALL, SoundCategory.NEUTRAL, 0.45F, 0.72F, false);
		}
		if (by != null && --d.scrape <= 0) {
			double moved = Math.hypot(by.getX() - by.lastX, by.getZ() - by.lastZ);
			if (moved > 0.03) {
				BlockPos b = BlockPos.ofFloored(x, y - 0.35, z);
				BlockState s = w.getBlockState(b);
				d.scrape = 7;
				if (!s.isAir()) {
					w.playSoundClient(x, y, z, s.getSoundGroup().getStepSound(), SoundCategory.NEUTRAL, 0.22F, 0.55F, false);
					for (int i = 0, n = (int) (2 * Pace.bits() + Math.random()); i < n; i++) w.addParticleClient(new BlockStateParticleEffect(ParticleTypes.BLOCK, s), x + (Math.random() - 0.5) * 0.6, y - 0.1, z + (Math.random() - 0.5) * 0.6, 0, 0.04, 0);
				}
			}
		}
		if (d.mesh != null && (now + d.hashCode()) % 10 == 0 || d.light < 0) d.light = WorldRenderer.getLightmapCoordinates(w, BlockPos.ofFloored(x, y + 0.3, z));
	}

	/** Whether there is still something under it. */
	private static boolean stands(Doll d, ClientWorld w) {
		Ragdoll r = d.body;
		double x = r.middleX(), y = r.middleY(), z = r.middleZ();
		return w.getBlockCollisions(null, new Box(x - 0.5, y - 0.7, z - 0.5, x + 0.5, y, z + 0.5)).iterator().hasNext() || !w.getFluidState(BlockPos.ofFloored(x, y, z)).isEmpty();
	}

	private static Ragdoll.Ground ground(ClientWorld w) {
		return new Ragdoll.Ground() {
			@Override
			public int near(double x0, double y0, double z0, double x1, double y1, double z1, double[] into) {
				int[] n = {0};
				for (var s : w.getBlockCollisions(null, new Box(x0, y0, z0, x1, y1, z1))) {
					if (n[0] + 6 > into.length) break;
					s.forEachBox((a, b, c, d, e, f) -> {
						if (n[0] + 6 > into.length || d <= x0 || a >= x1 || e <= y0 || b >= y1 || f <= z0 || c >= z1) return;
						into[n[0]++] = a;
						into[n[0]++] = b;
						into[n[0]++] = c;
						into[n[0]++] = d;
						into[n[0]++] = e;
						into[n[0]++] = f;
					});
				}
				return n[0] / 6;
			}

			@Override
			public double water(double x, double y, double z) {
				BlockPos b = BlockPos.ofFloored(x, y, z);
				for (int i = 1; i >= 0; i--) {
					FluidState f = w.getFluidState(b.up(i));
					if (f.isIn(FluidTags.WATER)) return b.getY() + i + f.getHeight(w, b.up(i));
				}
				return -1e9;
			}
		};
	}

	// ---------------------------------------------------------------- those that hang on nothing

	public static void draw(WorldRenderContext c) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (ALL.isEmpty() || mc.world == null) return;
		Vec3d eye = c.worldState().cameraRenderState.pos;
		float tick = mc.getRenderTickCounter().getTickProgress(false);
		long now = mc.world.getTime();
		for (Doll d : ALL) {
			if (d.mesh == null || d.light < 0) continue;
			double far = eye.squaredDistanceTo(d.body.middleX(), d.body.middleY(), d.body.middleZ());
			if (far > 90 * 90) continue;
			float left = (d.life - (now - d.born) - tick) / 30F;
			int color = (int) (255 * MathHelper.clamp(left, 0, 1)) << 24 | 0xE4DEDA, light = d.light;
			d.body.pose(tick, d.pose);
			d.mesh.rest();
			d.mesh.force(d.pose);
			float small = Pace.small(far);
			CreatureMesh.Shape s = d.mesh.shape(small);
			float[] b = d.mesh.bend(s);
			d.mesh.rest();
			MatrixStack m = c.matrices();
			m.push();
			m.translate(d.body.ox - eye.x, d.body.oy - eye.y, d.body.oz - eye.z);
			CreatureMesh mesh = d.mesh;
			c.commandQueue().submitCustom(m, left < 1 ? RenderLayers.entityTranslucent(d.skin) : RenderLayers.entityCutoutNoCull(d.skin), (entry, to) -> mesh.draw(s, b, 0, 0, small, entry, to, color, light, OverlayTexture.DEFAULT_UV));
			m.pop();
		}
	}
}
