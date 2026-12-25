package com.doctornowhere.client.gun;

import com.doctornowhere.DoctorNowhereMod;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.item.Attach;
import com.doctornowhere.item.GunItem;
import com.doctornowhere.item.Loading;
import com.doctornowhere.item.MagazineItem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.c2s.play.HandSwingC2SPacket;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** What somebody sees of the gun in his own hands: where he holds it, how it kicks, and what his hands do while he loads it. */
public final class GunView {
	private static final Random R = new Random();
	private static final Identifier FLASH = DoctorNowhereMod.id("textures/entity/guns/flash.png");
	/** Every one of these has a value now and one a tick ago, so that it moves smoothly in between. */
	private static final Slide aim = new Slide(), run = new Slide(), wall = new Slide(), raise = new Slide(), swayX = new Slide(), swayY = new Slide(), roll = new Slide(), kick = new Slide(), climb = new Slide(), side = new Slide(), slide = new Slide(), pump = new Slide(), dip = new Slide(), walk = new Slide(), fast = new Slide();
	private static Item held;
	private static float kickSpeed, climbSpeed, lastYaw, lastPitch, fall;
	private static int since = 1000, flash, pumpIn = -1, shown;
	private static float turn;
	private static String loading = "";
	private static int loadAt, loadLong;
	private static boolean down, wasGround = true;
	private static int click, told;
	private static int sleeve = 0xFF4A4638, sleeveAge;
	private static final List<float[]> cases = new ArrayList<>(); // x y z, vx vy vz, spin, age

	private static final class Slide {
		float now, before;

		void to(float v, float k) {
			before = now;
			now += (v - now) * k;
		}

		void set(float v) {
			before = now;
			now = v;
		}

		float at(float t) {
			return before + (now - before) * t;
		}
	}

	private GunView() {}

	private static MinecraftClient mc() {
		return MinecraftClient.getInstance();
	}

	public static boolean holds(ClientPlayerEntity p) {
		return p != null && p.getMainHandStack().getItem() instanceof GunItem;
	}

	public static float aim(float t) {
		return aim.at(t);
	}

	public static boolean loading() {
		return loadAt < loadLong;
	}

	// ---------------------------------------------------------------- once a tick

	/** The left button went down, as far as the game is concerned. */
	public static void pulled() {
		click = 5;
	}

	public static void tick() {
		MinecraftClient mc = mc();
		ClientPlayerEntity p = mc.player;
		if (p == null || !holds(p)) {
			held = null;
			raise.set(0);
			loadLong = 0;
			down = mc.options.attackKey.isPressed();
			return;
		}
		ItemStack s = p.getMainHandStack();
		GunItem g = (GunItem) s.getItem();
		if (g != held) {
			held = g;
			raise.set(0);
			raise.set(0);
			loadLong = 0;
			shown = 0;
			aim.set(0);
			cases.clear();
			pumpIn = -1;
			click = 0;
		}
		boolean pressed = mc.options.attackKey.isPressed() && mc.currentScreen == null;
		if (pressed && !down) click = 5;
		down = pressed;
		if (click > 0) click--;
		if ((click > 0 || pressed && g.kind.automatic()) && mc.currentScreen == null && !p.isSpectator() && !com.doctornowhere.client.ScreenEffects.held() && !GunItem.resting(p, g.kind) && !p.getItemCooldownManager().isCoolingDown(s)) {
			p.networkHandler.sendPacket(new HandSwingC2SPacket(Hand.MAIN_HAND));
			click = 0;
		}
		if (loadAt < loadLong) loadAt++;
		if (!DnConfig.get().guns.told && mc.currentScreen == null && ++told > 260) {
			DnConfig.get().guns.told = true;
			DnConfig.save();
		}
		boolean aims = GunItem.aiming(p) && !loading();
		aim.to(aims ? 1 : 0, aims ? 0.34F : 0.42F);
		if (aims && aim.now > 0.985F) aim.now = 1;
		if (!aims && aim.now < 0.01F) aim.now = 0;
		run.to(p.isSprinting() && !aims && since > 12 && !loading() && p.isOnGround() ? 1 : 0, 0.24F);
		raise.to(1, 0.26F);
		HitResult h = p.raycast(1.1, 1F, false);
		wall.to(h.getType() == HitResult.Type.BLOCK && !loading() ? (float) MathHelper.clamp((1.05 - h.getPos().distanceTo(p.getEyePos())) * 1.4, 0, 1) : 0, 0.3F);
		float yaw = MathHelper.wrapDegrees(p.getYaw() - lastYaw), pitch = p.getPitch() - lastPitch;
		lastYaw = p.getYaw();
		lastPitch = p.getPitch();
		float heavy = weight(g.kind);
		swayX.to(MathHelper.clamp(yaw, -26, 26) * heavy, 0.38F);
		swayY.to(MathHelper.clamp(pitch, -22, 22) * heavy, 0.38F);
		Vec3d v = p.getVelocity();
		float rad = p.getYaw() * MathHelper.RADIANS_PER_DEGREE;
		roll.to((float) MathHelper.clamp((v.x * MathHelper.cos(rad) + v.z * MathHelper.sin(rad)) * 40, -5, 5), 0.2F);
		float speed = p.isOnGround() ? (float) Math.min(0.32, v.horizontalLength()) : 0;
		fast.to(speed * 3.1F, 0.25F);
		walk.set(walk.now + speed * 2.9F);
		if (!wasGround && p.isOnGround()) dip.now += MathHelper.clamp(-fall * 0.30F, 0, 0.16F);
		wasGround = p.isOnGround();
		fall = (float) v.y;
		dip.to(0, 0.28F);
		// two springs: one pushes it into the shoulder, one lifts the barrel
		kickSpeed += -kick.now * 0.42F;
		kickSpeed *= 0.56F;
		kick.set(kick.now + kickSpeed);
		climbSpeed += -climb.now * 0.30F;
		climbSpeed *= 0.60F;
		climb.set(climb.now + climbSpeed);
		side.to(0, 0.3F);
		slide.to(open(s, g.kind) ? 1 : 0, slide.now > 0.9F && !open(s, g.kind) ? 0.75F : 0.9F);
		if (since < 1000) since++;
		if (flash > 0) flash--;
		if (pumpIn >= 0) pumpIn++;
		if (pumpIn > 16) pumpIn = -1;
		pump.set(pumpIn < 3 ? 0 : MathHelper.sin(Math.min(1, (pumpIn - 3) / 11F) * MathHelper.PI));
		if (pumpIn == 8 && hand(g.kind)) eject(g.kind);
		for (float[] c : cases) {
			for (int k = 0; k < 3; k++) c[k] += c[k + 3];
			c[4] -= 0.0125F;
			c[7]++;
		}
		cases.removeIf(c -> c[7] > 14);
		if (shown < 1000) shown++;
		if (sleeveAge-- <= 0) {
			sleeveAge = 60;
			sleeve = sleeve(p);
		}
	}

	private static float weight(GunItem.Kind k) {
		return switch (k) {
			case PISTOL, STUNNER, FLARE_GUN -> 0.5F;
			case SMG, SAWN_OFF, WHISPER -> 0.7F;
			case MACHINE_GUN, ROCKET_LAUNCHER, GAS_LAUNCHER, FLAMETHROWER -> 1.35F;
			default -> 1F;
		};
	}

	/** The slide stays back when there is nothing left to put in front of it. */
	private static boolean open(ItemStack s, GunItem.Kind k) {
		MinecraftClient mc = mc();
		return k == GunItem.Kind.PISTOL && Loading.in(s) == 0 && mc.player != null && !mc.player.isCreative();
	}

	/** Whether the next round is brought up by hand. */
	private static boolean hand(GunItem.Kind k) {
		return switch (k) {
			case SHOTGUN, SNIPER, REPEATER -> true;
			default -> false;
		};
	}

	private static boolean brass(GunItem.Kind k) {
		return switch (k) {
			case PISTOL, SMG, RIFLE, MARKSMAN, MACHINE_GUN, WHISPER, SHOTGUN, SNIPER, REPEATER -> true;
			default -> false;
		};
	}

	private static void eject(GunItem.Kind k) {
		GunModel m = GunModel.of(k.id);
		if (m == null || cases.size() > 20) return;
		cases.add(new float[]{m.port.x, m.port.y, m.port.z, 0.050F + R.nextFloat() * 0.025F, 0.030F + R.nextFloat() * 0.022F, -0.004F + R.nextFloat() * 0.012F, R.nextFloat() * 90, 0, k == GunItem.Kind.SHOTGUN ? 1 : k == GunItem.Kind.SNIPER ? 1.4F : k == GunItem.Kind.PISTOL || k == GunItem.Kind.SMG || k == GunItem.Kind.WHISPER ? 0.55F : 0.9F});
	}

	// ---------------------------------------------------------------- what the server says has happened

	/** @return how much of the kick goes into the whole view, because the gun takes the rest */
	public static void shot(String id, boolean light) {
		MinecraftClient mc = mc();
		ClientPlayerEntity p = mc.player;
		if (p == null || !(p.getMainHandStack().getItem() instanceof GunItem g) || !g.kind.id.equals(id)) return;
		float k = switch (g.kind) {
			case SNIPER, LONG_GLASS, ROCKET_LAUNCHER -> 2.6F;
			case SHOTGUN, SAWN_OFF, LANCE_GUN, GAS_LAUNCHER, HARPOON -> 2.1F;
			case RIFLE, MARKSMAN, FLARE_RIFLE, REPEATER -> 1.35F;
			case MACHINE_GUN -> 0.8F;
			case SMG, WHISPER -> 0.6F;
			case FLAMETHROWER -> 0.12F;
			case QUIET_BOW, SYRINGE_RIFLE -> 0.5F;
			default -> 1.1F;
		} * (light ? 0.65F : 1);
		kickSpeed += 0.030F * k;
		climbSpeed += (g.kind == GunItem.Kind.PISTOL ? 3.4F : 1.7F) * k;
		side.now += (R.nextFloat() - 0.5F) * 2.4F * k;
		slide.now = 1;
		since = 0;
		shown = 0;
		turn = R.nextFloat() * 360;
		boolean quiet = g.kind.is(GunItem.Trait.SILENT) || Attach.has(p.getMainHandStack(), "suppressor");
		flash = g.kind == GunItem.Kind.FLAMETHROWER || quiet && g.kind != GunItem.Kind.WHISPER ? 0 : 2;
		if (quiet) flash = 0;
		if (hand(g.kind)) pumpIn = 0;
		else if (brass(g.kind)) eject(g.kind);
		if (!quiet && g.kind != GunItem.Kind.FLAMETHROWER && mc.world != null) {
			Vec3d look = p.getRotationVec(1F), right = look.crossProduct(new Vec3d(0, 1, 0)).normalize(), at = p.getEyePos().add(look.multiply(1.5)).add(right.multiply(0.12 * (1 - aim.now))).add(0, -0.10, 0);
			for (int i = 0; i < (k > 1.2F ? 2 : 1); i++) mc.particleManager.addParticle(ParticleTypes.WHITE_SMOKE, at.x, at.y, at.z, look.x * 0.06 + (R.nextDouble() - 0.5) * 0.02, look.y * 0.06 + 0.012, look.z * 0.06 + (R.nextDouble() - 0.5) * 0.02);
		}
	}

	/** magazine, empty (the bolt has to be pulled as well), loose, round, single; x stops it */
	public static void load(String how, int ticks) {
		loading = how;
		loadAt = 0;
		loadLong = how.equals("x") ? 0 : ticks;
		shown = 0;
	}

	// ---------------------------------------------------------------- drawing

	private static float ease(float t) {
		t = MathHelper.clamp(t, 0, 1);
		return t * t * (3 - 2 * t);
	}

	/** From 0 to 1 between a and b, and back again between c and d. */
	private static float there(float t, float a, float b, float c, float d) {
		return ease((t - a) / (b - a)) * (1 - ease((t - c) / (d - c)));
	}

	/** @return false when the game should draw it the way it always has */
	public static boolean draw(AbstractClientPlayerEntity p, float tick, ItemStack s, MatrixStack matrices, OrderedRenderCommandQueue queue, int light) {
		if (!(s.getItem() instanceof GunItem g)) return false;
		GunModel m = GunModel.of(g.kind.id);
		if (m == null) return false;
		float a = ease(aim.at(tick)), hip = 1 - a, time = p.age + tick;
		if (GunItem.glass(s) && a > 0.93F) return true; // the eye is at the glass
		float up = ease(raise.at(tick)), t = loading() ? (loadAt + tick) / loadLong : 1;
		boolean busy = loading(), pistol = m.hold.equals("pistol"), shoulder = m.hold.equals("shoulder");
		CraftedSight sight = sight(s, m);
		matrices.push();
		float zoom = 1 + 0.55F * a;
		matrices.scale(zoom, zoom, 1);
		// where it is held: low on the right, or in front of the eye
		float hx = pistol ? 0.105F : shoulder ? 0.17F : 0.125F, hy = pistol ? -0.135F : shoulder ? -0.17F : -0.145F, hz = pistol ? -0.42F : -0.33F;
		float x = hx * hip - sight.x * a, y = hy * hip - sight.y * a, z = hz * hip - (sight.eye + sight.z) * a;
		// walking, breathing, being tired
		float w = walk.at(tick), f = fast.at(tick) * (0.16F + 0.84F * hip);
		x += MathHelper.sin(w) * 0.011F * f;
		y += -Math.abs(MathHelper.cos(w)) * 0.012F * f + MathHelper.sin(time * 0.055F) * 0.0016F * (0.25F + 0.75F * hip) - dip.at(tick) * (0.4F + 0.6F * hip);
		x += MathHelper.sin(time * 0.031F) * 0.0011F * (0.3F + 0.7F * hip);
		// the kick
		z += kick.at(tick) * (0.55F + 0.45F * hip);
		// up from the belt, down in front of a wall, and across the chest when running
		float low = 1 - up, r = run.at(tick), b = wall.at(tick) * hip;
		y -= low * 0.30F + b * 0.05F;
		z += b * 0.10F;
		x -= r * 0.055F;
		y -= r * 0.012F;
		matrices.translate(x, y, z);
		float lag = 0.35F + 0.65F * hip;
		matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(swayX.at(tick) * 0.34F * lag + 3.2F * hip + r * 38 + side.at(tick) * lag));
		matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(swayY.at(tick) * 0.30F * lag + 1.4F * hip + climb.at(tick) * (0.42F + 0.58F * hip) - low * 46 - r * 17 - b * 34 + MathHelper.sin(w * 2) * 0.5F * f));
		matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(-roll.at(tick) * lag - swayX.at(tick) * 0.22F * lag + r * 9 + b * 10));
		// ---- what the hands do
		CreatureMeshPose pose = new CreatureMeshPose();
		pose.left.set(m.left);
		pose.fist = pistol || m.leftGrip;
		float mag = 0;
		boolean noMag = false;
		if (busy) switch (g.kind.way()) {
			case MAGAZINE -> {
				// up in front of the face, with the well turned to the left hand
				float tilt = there(t, 0, 0.14F, 0.84F, 1), push = there(t, 0.52F, 0.56F, 0.57F, 0.66F), over = loading.equals("empty") && !pistol ? there(t, 0.66F, 0.74F, 0.88F, 0.97F) : 0;
				matrices.translate(-0.035F * tilt, (pistol ? 0.075F : 0.105F) * tilt + 0.012F * push, -0.05F * tilt);
				matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees((pistol ? 12 : 16) * tilt));
				matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(tilt * (pistol ? -14 : -30) + over * 34));
				matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(tilt * (pistol ? 20 : 17) + 2.5F * push));
				float out = there(t, 0.20F, 0.36F, 0.40F, 0.57F), reach = there(t, 0.05F, 0.19F, 0.60F, 0.72F);
				mag = -0.40F * out;
				magForward = 0.05F * out;
				float[] c = m.mesh.pivot("mag");
				Vector3f at = new Vector3f(c[0], c[1] - (pistol ? 0.02F : 0.015F) + mag, c[2]);
				pose.left.lerp(at, reach);
				pose.fist |= reach > 0.5F;
				pose.turn = reach;
				boolean bolt = loading.equals("empty") && !pistol;
				float pull = bolt ? there(t, 0.70F, 0.76F, 0.86F, 0.95F) : 0;
				if (bolt) { // over the top, and back
					float[] q = m.mesh.pivot(m.mesh.has("charge") ? "charge" : "bolt");
					slideBy = there(t, 0.77F, 0.83F, 0.835F, 0.86F);
					pose.left.lerp(new Vector3f(q[0] - 0.02F, q[1] + 0.012F, q[2] + m.back * 1.6F * slideBy), pull);
				}
				if (loading.equals("loose")) { // pressed in one by one, with the magazine on the knee
					float busyHand = there(t, 0.36F, 0.42F, 0.50F, 0.56F);
					pose.left.y += MathHelper.sin(time * 1.1F) * 0.01F * busyHand;
				}
			}
			case ROUNDS -> {
				float tilt = 1;
				matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees((g.kind == GunItem.Kind.SAWN_OFF ? 8 : -34) * tilt));
				matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees((g.kind == GunItem.Kind.SAWN_OFF ? -24 : 14) * tilt));
				matrices.translate(-0.03F, 0.075F, -0.03F);
				matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(10));
				float in = there(t, 0.10F, 0.50F, 0.66F, 0.98F);
				Vector3f port = new Vector3f(m.port.x * 0.4F, m.port.y - 0.075F, m.port.z + 0.02F), pouch = new Vector3f(-0.06F, -0.36F, m.port.z + 0.14F);
				pose.left.set(pouch.lerp(port, in));
				pose.fist = true;
				pose.round = t < 0.62F;
			}
			case SINGLE -> {
				float tilt = there(t, 0, 0.16F, 0.86F, 1);
				boolean front = g.kind == GunItem.Kind.ROCKET_LAUNCHER || g.kind == GunItem.Kind.HARPOON;
				matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees((front ? -26 : 13) * tilt));
				matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(-12 * tilt));
				matrices.translate(-0.02F * tilt, (front ? 0.06F : 0.04F) * tilt, 0.03F * tilt);
				Vector3f goal = front ? new Vector3f(m.muzzle.x, m.muzzle.y - 0.05F, m.muzzle.z + 0.05F) : new Vector3f(m.port.x * 0.3F, m.port.y - 0.02F, m.port.z), pouch = new Vector3f(-0.10F, -0.40F, 0.05F);
				float away = there(t, 0.08F, 0.24F, 0.70F, 0.9F), in = ease((t - 0.30F) / 0.28F);
				pose.left.lerp(pouch.lerp(goal, in), away);
				pose.fist |= away > 0.4F;
				pose.round = !m.mesh.has("mag") && t > 0.28F && t < 0.6F;
				noMag = m.mesh.has("mag") && t < 0.30F;
				if (m.mesh.has("mag") && t < 0.6F) {
					float far = 1 - ease((t - 0.30F) / 0.30F);
					magForward = -far * (front ? 0.34F : 0.10F);
					mag = -0.30F * far;
				}
			}
		} else if (m.mesh.has("mag") && g.kind.way() == Loading.Way.SINGLE && g.kind != GunItem.Kind.FLAMETHROWER && Loading.in(s) == 0 && !p.isCreative()) noMag = true;
		// ---- the gun itself
		var mesh = m.mesh;
		mesh.rest();
		float bolt = Math.max(slide.at(tick), slideBy);
		float hand = hand(g.kind) ? pump.at(tick) : 0;
		if (g.kind == GunItem.Kind.SNIPER) bolt = hand;
		mesh.move("bolt", 0, 0, m.back * (hand(g.kind) ? hand : bolt));
		if (g.kind == GunItem.Kind.SNIPER || g.kind == GunItem.Kind.LONG_GLASS) mesh.turn("bolt", 0, 0, 0);
		mesh.move("charge", 0, 0, m.back * 1.6F * slideBy);
		mesh.move("pump", 0, 0, 0.085F * hand);
		mesh.turn("lever", -0.75F * hand, 0, 0);
		mesh.move("mag", 0, mag, magForward + mag * 0.12F);
		mesh.move("trigger", 0, 0, since < 3 ? 0.004F : 0);
		mesh.move("string", 0, 0, Loading.in(s) == 0 && g.kind == GunItem.Kind.QUIET_BOW ? -0.11F : 0);
		if (g.kind == GunItem.Kind.GAS_LAUNCHER) mesh.turn("mag", 0, 0, Loading.in(s) * MathHelper.PI / 3);
		boolean optic = !m.scope && s.get(net.minecraft.component.DataComponentTypes.CUSTOM_DATA) != null && (Attach.has(s, "red_dot") || Attach.has(s, "scope"));
		m.draw(matrices, queue, light, (noMag ? mesh.mask("mag") : 0) | (optic ? mesh.mask("irons") : 0), 0xFFFFFFFF);
		if (g.kind == GunItem.Kind.SHOTGUN) pose.left.z += 0.085F * hand;
		slideBy = magForward = 0;
		fittings(s, m, matrices, queue, light);
		if (pose.round) shell(matrices, queue, light, pose.left.x + 0.006F, pose.left.y - 0.022F, pose.left.z - 0.026F, g.kind);
		// ---- the hands
		if (!p.isInvisible()) {
			GunModel right = GunModel.of("hand_r"), left = GunModel.of(pose.fist ? "hand_f" : "hand_l");
			if (right != null) {
				matrices.push();
				matrices.translate(m.right.x, m.right.y, m.right.z);
				if (m.stock) matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-38));
				if (g.kind == GunItem.Kind.SNIPER || g.kind == GunItem.Kind.REPEATER) matrices.translate(0.012F * hand, -0.01F * hand, m.back * 0.8F * hand);
				right.drawHand(matrices, queue, light, sleeve);
				matrices.pop();
			}
			if (left != null && (!pistol || p.getOffHandStack().isEmpty() || busy)) {
				matrices.push();
				if (pistol && !busy) {
					matrices.translate(-0.015F, 0.014F, -0.019F);
					matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-24));
					matrices.scale(1.08F, 1.08F, 1.08F);
				} else {
					matrices.translate(pose.left.x, pose.left.y, pose.left.z);
					if (pose.turn > 0) matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-10 * pose.turn));
				}
				left.drawHand(matrices, queue, light, sleeve);
				matrices.pop();
			}
		}
		// ---- fire, and brass
		if (flash > 0) flash(matrices, queue, m, s, g.kind);
		for (float[] c : cases) brass(matrices, queue, light, c, tick);
		matrices.pop();
		return true;
	}

	private static float slideBy, magForward;

	private static final class CreatureMeshPose {
		final Vector3f left = new Vector3f();
		boolean fist, round;
		float turn;
	}

	private record CraftedSight(float x, float y, float z, float eye) {}

	private static CraftedSight sight(ItemStack s, GunModel m) {
		GunModel dot = Attach.has(s, "red_dot") && !m.scope ? GunModel.of("att_red_dot") : null;
		if (dot != null) return new CraftedSight(m.sightX, rail(m) + dot.sight, m.rear - 0.05F, Math.max(0.17F, m.eye));
		return new CraftedSight(m.sightX, m.sight, m.rear, m.eye);
	}

	/** How high the top of the gun is, under its own sights. */
	private static float rail(GunModel m) {
		return m.sight - (m.hold.equals("pistol") ? 0.008F : 0.028F);
	}

	static void fittings(ItemStack s, GunModel m, MatrixStack matrices, OrderedRenderCommandQueue queue, int light) {
		if (s.get(net.minecraft.component.DataComponentTypes.CUSTOM_DATA) == null) return;
		if (!m.scope && Attach.has(s, "red_dot")) fit("att_red_dot", m.sightX, rail(m), m.rear - 0.05F, matrices, queue, light);
		if (!m.scope && Attach.has(s, "scope")) fit("att_scope", m.sightX, rail(m), m.rear - 0.05F, matrices, queue, light);
		if (Attach.has(s, "suppressor")) fit("att_suppressor", m.muzzle.x, m.muzzle.y, m.muzzle.z + 0.005F, matrices, queue, light);
		if (m.hold.equals("rifle") && !m.leftGrip) {
			if (Attach.has(s, "grip")) fit("att_grip", m.left.x, m.left.y + 0.004F, m.left.z - 0.055F, matrices, queue, light);
			if (Attach.has(s, "gun_light")) fit("att_gun_light", m.muzzle.x, m.muzzle.y - 0.028F, Math.min(m.left.z - 0.12F, m.muzzle.z + 0.12F), matrices, queue, light);
		} else if (Attach.has(s, "gun_light")) fit("att_gun_light", m.muzzle.x, m.muzzle.y - 0.045F, m.muzzle.z + 0.06F, matrices, queue, light);
	}

	private static void fit(String what, float x, float y, float z, MatrixStack matrices, OrderedRenderCommandQueue queue, int light) {
		GunModel a = GunModel.of(what);
		if (a == null) return;
		matrices.push();
		matrices.translate(x, y, z);
		a.drawStill(matrices, queue, light);
		if (what.equals("att_red_dot")) { // the dot is light, not paint
			float k = 0.0013F;
			queue.submitCustom(matrices, RenderLayers.entityTranslucentEmissive(FLASH), (e, to) -> quad(e, to, 0, a.sight, 0.0F, k, 0, 0.75F, 0.75F, 0.99F, 0.99F, 0xFFFF2010));
		}
		matrices.pop();
	}

	private static void quad(MatrixStack.Entry e, VertexConsumer to, float x, float y, float z, float r, float turn, float u1, float v1, float u2, float v2, int color) {
		float c = MathHelper.cos(turn) * r, s = MathHelper.sin(turn) * r;
		vertex(e, to, x - c + s, y - s - c, z, u1, v2, color);
		vertex(e, to, x + c + s, y + s - c, z, u2, v2, color);
		vertex(e, to, x + c - s, y + s + c, z, u2, v1, color);
		vertex(e, to, x - c - s, y - s + c, z, u1, v1, color);
	}

	private static void vertex(MatrixStack.Entry e, VertexConsumer to, float x, float y, float z, float u, float v, int color) {
		to.vertex(e, x, y, z).color(color).texture(u, v).overlay(OverlayTexture.DEFAULT_UV).light(15728880).normal(e, 0, 0, 1);
	}

	private static void flash(MatrixStack matrices, OrderedRenderCommandQueue queue, GunModel m, ItemStack s, GunItem.Kind k) {
		float size = (k.scatter() || k == GunItem.Kind.SNIPER || k == GunItem.Kind.ROCKET_LAUNCHER ? 0.20F : k == GunItem.Kind.PISTOL ? 0.10F : 0.13F) * (flash == 2 ? 1 : 0.7F), a = turn * MathHelper.RADIANS_PER_DEGREE;
		queue.submitCustom(matrices, RenderLayers.entityTranslucentEmissive(FLASH), (e, to) -> {
			quad(e, to, m.muzzle.x, m.muzzle.y, m.muzzle.z - 0.02F, size, a, 0, 0, 0.5F, 0.5F, 0xFFFFFFFF);
			quad(e, to, m.muzzle.x, m.muzzle.y, m.muzzle.z - 0.10F, size * 0.62F, -a, 0, 0, 0.5F, 0.5F, 0xE0FFE0B0);
			// and one along the barrel
			vertex(e, to, m.muzzle.x - size * 0.4F, m.muzzle.y, m.muzzle.z + 0.01F, 0.5F, 0.5F, 0xF0FFFFFF);
			vertex(e, to, m.muzzle.x + size * 0.4F, m.muzzle.y, m.muzzle.z + 0.01F, 1, 0.5F, 0xF0FFFFFF);
			vertex(e, to, m.muzzle.x + size * 0.4F, m.muzzle.y, m.muzzle.z - size * 2.2F, 1, 0, 0xF0FFFFFF);
			vertex(e, to, m.muzzle.x - size * 0.4F, m.muzzle.y, m.muzzle.z - size * 2.2F, 0.5F, 0, 0xF0FFFFFF);
		});
	}

	private static void brass(MatrixStack matrices, OrderedRenderCommandQueue queue, int light, float[] c, float tick) {
		matrices.push();
		matrices.translate(c[0] + c[3] * tick, c[1] + c[4] * tick, c[2] + c[5] * tick);
		matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(c[6] + (c[7] + tick) * 34));
		matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees((c[7] + tick) * 47));
		tube(matrices, queue, light, 0.0042F * Math.min(1.3F, c[8] + 0.25F), 0.034F * c[8], c[8] == 1 ? 0xFF8A1C14 : 0xFFB8873A);
		matrices.pop();
	}

	/** A round between two fingers. */
	private static void shell(MatrixStack matrices, OrderedRenderCommandQueue queue, int light, float x, float y, float z, GunItem.Kind k) {
		matrices.push();
		matrices.translate(x, y, z);
		boolean fat = k.scatter() || k == GunItem.Kind.GAS_LAUNCHER || k == GunItem.Kind.FLARE_GUN || k == GunItem.Kind.FLARE_RIFLE || k == GunItem.Kind.LANCE_GUN;
		tube(matrices, queue, light, fat ? k == GunItem.Kind.GAS_LAUNCHER ? 0.018F : 0.0095F : 0.0055F, fat ? 0.06F : 0.055F, fat ? k == GunItem.Kind.GAS_LAUNCHER ? 0xFF6A7440 : 0xFF9A2016 : 0xFFC8963C);
		matrices.pop();
	}

	private static void tube(MatrixStack matrices, OrderedRenderCommandQueue queue, int light, float r, float l, int color) {
		queue.submitCustom(matrices, RenderLayers.entityCutoutNoCull(FLASH), (e, to) -> {
			int n = 8;
			for (int i = 0; i < n; i++) {
				float a = MathHelper.TAU * i / n, b = MathHelper.TAU * (i + 1) / n, ca = MathHelper.cos(a), sa = MathHelper.sin(a), cb = MathHelper.cos(b), sb = MathHelper.sin(b);
				side(e, to, ca, sa, r, -l / 2, 0.55F, color, light);
				side(e, to, cb, sb, r, -l / 2, 0.70F, color, light);
				side(e, to, cb, sb, r, l / 2, 0.70F, color, light);
				side(e, to, ca, sa, r, l / 2, 0.55F, color, light);
				for (int end = -1; end <= 1; end += 2) {
					side(e, to, 0, 0, r, end * l / 2, 0.6F, color, light);
					side(e, to, ca, sa, r, end * l / 2, 0.6F, color, light);
					side(e, to, cb, sb, r, end * l / 2, 0.6F, color, light);
					side(e, to, cb, sb, r, end * l / 2, 0.6F, color, light);
				}
			}
		});
	}

	private static void side(MatrixStack.Entry e, VertexConsumer to, float c, float s, float r, float z, float u, int color, int light) {
		to.vertex(e, c * r, s * r, z).color(color).texture(u, 0.70F).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, c, s, 0);
	}

	// ---------------------------------------------------------------- the sleeve

	/** The colour of what he has on: a vest over it, or the arms of his own skin. */
	private static int sleeve(ClientPlayerEntity p) {
		ItemStack chest = p.getEquippedStack(EquipmentSlot.CHEST);
		if (!chest.isEmpty()) {
			String n = net.minecraft.registry.Registries.ITEM.getId(chest.getItem()).getPath();
			if (n.contains("kevlar") || n.contains("plated") || n.contains("heavy")) return 0xFF3A3D34;
			if (n.contains("scrap") || n.contains("iron")) return 0xFF6A6660;
			if (n.contains("leather")) return 0xFF6E4A30;
		}
		try {
			if (mc().getTextureManager().getTexture(p.getSkin().body().texturePath()) instanceof NativeImageBackedTexture t && t.getImage() != null) {
				NativeImage i = t.getImage();
				long r = 0, g = 0, b = 0;
				int n = 0;
				for (int y = 22; y < 29; y++) for (int x = 44; x < 48; x++) for (int layer = 0; layer < 2; layer++) {
					int c = i.getColorArgb(x, y + layer * 16);
					if ((c >>> 24) < 128) continue;
					r += c >> 16 & 255;
					g += c >> 8 & 255;
					b += c & 255;
					n++;
				}
				if (n > 0) return 0xFF000000 | (int) Math.min(255, 24 + r / n * 1.1) << 16 | (int) Math.min(255, 24 + g / n * 1.1) << 8 | (int) Math.min(255, 24 + b / n * 1.1);
			}
		} catch (RuntimeException e) { // a skin that cannot be read is not worth a crash
			return 0xFF5A5644;
		}
		return 0xFF5A5644;
	}

	// ---------------------------------------------------------------- on the screen

	/** What is in it, for a moment after a shot or while loading, and a dot to walk about with. */
	public static void hud(DrawContext g) {
		MinecraftClient mc = mc();
		ClientPlayerEntity p = mc.player;
		if (p == null || !holds(p) || mc.currentScreen != null || p.isSpectator()) return;
		int w = g.getScaledWindowWidth(), h = g.getScaledWindowHeight();
		boolean first = mc.options.getPerspective().isFirstPerson();
		if (first && DnConfig.get().guns.dot && aim.now < 0.25F && !loading() && run.now < 0.4F) g.fill(w / 2, h / 2, w / 2 + 1, h / 2 + 1, 0x90FFFFFF);
		if (!DnConfig.get().guns.told && first) {
			String say = "Left button shoots, right button aims, " + com.doctornowhere.client.DoctorNowhereClient.loadKey.getBoundKeyLocalizedText().getString() + " loads";
			int a = (int) (255 * MathHelper.clamp(Math.min(told / 10F, (260 - told) / 20F), 0, 1));
			if (a > 8) g.drawCenteredTextWithShadow(mc.textRenderer, say, w / 2, h - 74, a << 24 | 0xE8E0D0);
		}
		ItemStack s = p.getMainHandStack();
		if (!DnConfig.get().guns.count || p.isCreative()) return;
		float a = MathHelper.clamp((90 - shown) / 25F, 0, 1);
		if (loading() || Loading.in(s) == 0) a = 1;
		if (a < 0.05F) return;
		GunItem.Kind k = ((GunItem) s.getItem()).kind;
		int more = 0, loose = 0;
		for (int i = 0; i < p.getInventory().size(); i++) {
			ItemStack q = p.getInventory().getStack(i);
			if (k.magazine() != null && q.isOf(k.magazine()) && MagazineItem.rounds(q) > 0) more += q.getCount();
			if (q.isOf(k.ammo())) loose += q.getCount();
		}
		String one = k == GunItem.Kind.FLAMETHROWER ? Loading.in(s) * 100 / k.holds() + "%" : String.valueOf(Loading.in(s)), two = k.magazine() != null ? more + (more == 1 ? " magazine" : " magazines") + (loose > 0 ? ", " + loose + " loose" : "") : loose + " more";
		int alpha = (int) (255 * a), x = w - 10, y = h - 40;
		g.drawText(mc.textRenderer, one, x - mc.textRenderer.getWidth(one), y, alpha << 24 | (Loading.in(s) == 0 ? 0xD05040 : 0xE8E0D0), true);
		g.drawText(mc.textRenderer, two, x - mc.textRenderer.getWidth(two), y + 11, alpha << 24 | 0x9A9284, true);
	}
}
