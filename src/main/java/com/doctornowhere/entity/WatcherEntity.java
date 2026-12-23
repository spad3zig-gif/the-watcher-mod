package com.doctornowhere.entity;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.network.Net;
import com.doctornowhere.util.Mc;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.UUID;

/** All five creatures. The {@link Creature} decides how it behaves; the {@link Mode} is what the director asked it to do. */
public class WatcherEntity extends PathAwareEntity {
	/** WATCH: signature behaviour. GLIMPSE: gone almost at once. STALK: closes in while unseen. HUNT: attacks. PEER: at a window. RUSH: charges, but only to frighten. */
	public enum Mode { WATCH, GLIMPSE, STALK, HUNT, PEER, RUSH }

	public static final int VANISH_TICKS = 14;
	private static final TrackedData<Boolean> VANISHING = DataTracker.registerData(WatcherEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
	private static final TrackedData<Boolean> SPEAKING = DataTracker.registerData(WatcherEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
	private static final TrackedData<Boolean> HUNTING = DataTracker.registerData(WatcherEntity.class, TrackedDataHandlerRegistry.BOOLEAN);

	private static final TrackedData<Boolean> PEERING = DataTracker.registerData(WatcherEntity.class, TrackedDataHandlerRegistry.BOOLEAN);

	public final Creature creature;
	private Mode mode = Mode.WATCH;
	private UUID targetId;
	private UUID onlyVisibleTo;
	/** Everybody can see it except this one person. */
	private UUID hiddenFrom;
	private int life = 20 * 90;
	private int vanishTimer = -1;
	private int stared;
	private int attackCooldown;
	private int hits;
	private int speakTimer;
	private int speakCooldown;
	private int screamTimer = 60;
	private boolean held;
	private net.minecraft.util.math.BlockPos glass;
	private net.minecraft.util.math.Direction side;
	private int moreWindows;
	private int patience;
	private boolean startled;

	// Client only: 0 = invisible, 1 = solid.
	private float fade;
	private float lastFade;

	public WatcherEntity(EntityType<? extends WatcherEntity> type, World world, Creature creature) {
		super(type, world);
		this.creature = creature;
	}

	/** @param onlyVisibleTo null for everybody; otherwise the server never even tells other clients it exists. */
	public void assign(ServerPlayerEntity target, UUID onlyVisibleTo, Mode mode, int lifeTicks) {
		this.targetId = target.getUuid();
		this.onlyVisibleTo = onlyVisibleTo;
		this.mode = mode;
		this.life = lifeTicks;
		dataTracker.set(HUNTING, mode == Mode.HUNT);
		if (creature == Creature.THE_REMNANT && mode == Mode.WATCH) {
			face(target, 180); // back turned until you have looked at it for a while
		} else {
			face(target, 0);
		}
	}

	@Override
	protected void initDataTracker(DataTracker.Builder builder) {
		super.initDataTracker(builder);
		builder.add(VANISHING, false);
		builder.add(SPEAKING, false);
		builder.add(HUNTING, false);
		builder.add(PEERING, false);
	}

	public boolean isVanishing() {
		return dataTracker.get(VANISHING);
	}

	/** Puts its face to a window. It hangs there, so any floor will do, and nothing it touches moves. */
	public void lookThrough(net.minecraft.util.math.BlockPos glass, net.minecraft.util.math.Direction side, int moreWindows) {
		this.glass = glass;
		this.side = side;
		this.moreWindows = moreWindows;
		patience = 24 + random.nextInt(40);
		noClip = true;
		dataTracker.set(PEERING, true);
		setNoGravity(true);
		applyYaw(side.getOpposite().getPositiveHorizontalDegrees());
	}

	private static final net.minecraft.particle.DustParticleEffect THREAD = new net.minecraft.particle.DustParticleEffect(0xD8CFC0, 0.5F);
	private int thread, threadCooldown;
	private int feeding;

	/** Busy with somebody: stays where it is and does nothing else until it is done. */
	public void feed(int ticks) {
		feeding = ticks;
		getNavigation().stop();
	}

	public boolean isFeeding() {
		return feeding > 0;
	}

	/** Used by the automated tests: stand still and be looked at. */
	public void hold() {
		held = true;
	}

	public boolean isSpeaking() {
		return dataTracker.get(SPEAKING);
	}

	public boolean isHunting() {
		return dataTracker.get(HUNTING);
	}

	/** At a window, where light from the room reaches its face. */
	public boolean isPeering() {
		return dataTracker.get(PEERING);
	}

	public boolean canSpeak() {
		return speakTimer == 0 && speakCooldown == 0 && vanishTimer < 0;
	}

	/** Moves the mouth. {@link Voices} plays the sound. */
	public void beginSpeaking(int ticks) {
		speakTimer = ticks;
		speakCooldown = ticks + 60;
		dataTracker.set(SPEAKING, true);
	}

	public Mode mode() {
		return mode;
	}

	/** The player it came for. */
	public UUID targetId() {
		return targetId;
	}

	public void hideFrom(UUID player) {
		hiddenFrom = player;
	}

	public UUID hiddenFrom() {
		return hiddenFrom;
	}

	public UUID onlyVisibleTo() {
		return onlyVisibleTo;
	}

	public float fade(float tickProgress) {
		return MathHelper.lerp(tickProgress, lastFade, fade);
	}

	@Override
	public boolean canBeSpectated(ServerPlayerEntity viewer) {
		return (onlyVisibleTo == null || onlyVisibleTo.equals(viewer.getUuid())) && !viewer.getUuid().equals(hiddenFrom) && super.canBeSpectated(viewer);
	}

	public void vanish() {
		if (vanishTimer >= 0) return;
		vanishTimer = VANISH_TICKS;
		getNavigation().stop();
		dataTracker.set(VANISHING, true);
	}

	@Override
	public void tick() {
		super.tick();
		if (getEntityWorld() instanceof ServerWorld world) {
			if (!com.doctornowhere.util.Guard.run(creature.id, () -> serverTick(world))) discard();
		} else {
			clientTick();
		}
	}

	private void clientTick() {
		lastFade = fade;
		fade = MathHelper.clamp(fade + (isVanishing() ? -1F / VANISH_TICKS : 1F / 18F), 0F, 1F);
		if (DnConfig.get().accessibility.reduceParticles || age % 3 != 0) return;
		double x = getX() + (random.nextDouble() - 0.5) * getWidth() * 1.6;
		double z = getZ() + (random.nextDouble() - 0.5) * getWidth() * 1.6;
		double y = getY() + random.nextDouble() * getHeight();
		switch (creature) {
			case HOLLOW_SWARM -> getEntityWorld().addParticleClient(ParticleTypes.MYCELIUM, x, y, z, 0, 0.02, 0);
			case THE_REMNANT -> getEntityWorld().addParticleClient(ParticleTypes.ASH, x, y, z, 0, 0, 0);
			case DAYSTAR -> getEntityWorld().addParticleClient(ParticleTypes.WHITE_ASH, x, y, z, 0, 0.05, 0);
			default -> { }
		}
	}

	private void serverTick(ServerWorld world) {
		if (vanishTimer >= 0) {
			if (vanishTimer-- == 0) discard();
			return;
		}
		if (feeding > 0) {
			feeding--;
			getNavigation().stop();
			return;
		}
		if (--life <= 0 || !DnConfig.get().creature(creature).enabled) {
			vanish();
			return;
		}
		ServerPlayerEntity target = target(world);
		if (target == null) {
			if (targetId != null) vanish();
			return;
		}
		if (attackCooldown > 0) attackCooldown--;
		if (speakCooldown > 0) speakCooldown--;
		if (speakTimer > 0 && --speakTimer == 0) dataTracker.set(SPEAKING, false);
		double distance = distanceTo(target);
		boolean seen = Mc.isLookingAt(target, this, 0.80);
		if (hiddenFrom != null) {
			// the one it is standing behind turns round: and there is nothing there
			ServerPlayerEntity behind = world.getPlayerByUuid(hiddenFrom) instanceof ServerPlayerEntity b ? b : null;
			if (behind == null || Mc.isLookingAt(behind, this, 0.75) || age > 20 * 25) {
				vanish();
				return;
			}
			face(target, 0);
			return;
		}
		if (mode == Mode.PEER) {
			noClip = true;
			setVelocity(Vec3d.ZERO);
		}
		if (held) return;
		stared = seen ? stared + 1 : Math.max(0, stared - 2);
		if (seen && !startled && distance < 26) {
			startled = true; // the first time you notice it
			sound(target, "beat", 1F);
			if (mode != Mode.GLIMPSE && distance < 14) sound(target, "drone", 0.45F);
		}
		if (mode != Mode.GLIMPSE && mode != Mode.PEER && mode != Mode.RUSH && age > 50 && canSpeak() && random.nextInt(mode == Mode.HUNT ? 110 : 260) == 0) {
			Voices.speak(this, target, mode == Mode.HUNT ? "hunt" + (1 + random.nextInt(2)) : "idle" + (1 + random.nextInt(4)));
		}

		if (mode == Mode.GLIMPSE) {
			lookAt(target);
			if (stared > 14 || distance < 3) leave(target, "vanish");
			return;
		}
		if (mode == Mode.HUNT) {
			hunt(world, target, distance);
			return;
		}
		if (mode == Mode.PEER) {
			peer(world, target, distance, seen);
			return;
		}
		if (mode == Mode.RUSH) {
			rush(target, distance);
			return;
		}
		switch (creature) {
			case PALE_WITNESS -> paleWitness(target, distance, seen);
			case HOLLOW_SWARM -> hollowSwarm(target, distance);
			case THE_REMNANT -> remnant(target, distance);
			case SKYBOUND -> skybound(target, distance, seen);
			case DAYSTAR -> daystar(world, target, distance);
			case THE_MAW -> maw(target, distance);
			case THE_CHOIR -> choir(world, target, distance);
			case THE_TENANT -> tenant(world, target, distance, seen);
			case THE_STITCHER -> stitcher(world, target, distance);
			case THE_MOURNER -> mourner(target, distance);
		}
	}

	private ServerPlayerEntity target(ServerWorld world) {
		if (targetId == null) { // spawned from an egg or /summon
			if (age % 20 != 0) return null;
			PlayerEntity near = world.getClosestPlayer(this, 64);
			if (near instanceof ServerPlayerEntity p) targetId = p.getUuid();
			return null;
		}
		return world.getPlayerByUuid(targetId) instanceof ServerPlayerEntity p && p.isAlive() && !p.isSpectator() ? p : null;
	}

	/** Watches through the glass, taps until you turn round, lets you look for a second or two, then goes to another window. */
	private void peer(ServerWorld world, ServerPlayerEntity target, double distance, boolean seen) {
		if (glass == null || !com.doctornowhere.world.Homes.isGlass(world.getBlockState(glass))) {
			leave(target, "vanish");
			return;
		}
		lookAt(target);
		Vec3d pane = Vec3d.ofCenter(glass);
		if (Math.sqrt(target.squaredDistanceTo(pane)) < 1.9 && random.nextInt(8) == 0) {
			scare(target); // you went right up to it
			leave(target, "sting");
			return;
		}
		if (stared == 0 && age % 110 == 70) Net.sound(target, "glass_tap", pane, 0.9F, 1F);
		if (stared == 0 && age % 330 == 200 && canSpeak()) Voices.speak(this, target, "window" + (1 + random.nextInt(2)));
		if (stared > patience) {
			HorrorDirector.get().onEncounterEnd(target, this);
			com.doctornowhere.event.HomeEvents.leftWindow(target, this, glass, side, moreWindows);
			sound(target, "crawl", 0.7F);
			vanish();
		}
	}

	/** Harmless. It stops existing one step before it reaches you. */
	private void rush(ServerPlayerEntity target, double distance) {
		lookAt(target);
		dataTracker.set(HUNTING, true);
		if (age == 2) sound(target, creature.sound, 1.2F);
		if (age % 3 == 0) getNavigation().startMovingTo(target, 1.9);
		if (distance < 3) {
			scare(target);
			leave(target, "vanish");
		}
	}

	private void scare(ServerPlayerEntity target) {
		String face = switch (creature) {
			case THE_MAW, THE_CHOIR, THE_TENANT, THE_STITCHER, THE_MOURNER -> creature.id;
			default -> "pale_witness";
		};
		Net.effect(target, "scare_" + face, 18);
	}

	/** Perfectly still while watched. If stalking, it is closer every time you look back. */
	private void paleWitness(ServerPlayerEntity target, double distance, boolean seen) {
		if (!seen || age < 10) face(target, 0);
		if (distance < minDistance() + 2) {
			leave(target, "sting");
		} else if (mode == Mode.STALK && !seen && age % 50 == 0 && distance > minDistance() + 5) {
			Vec3d step = Mc.pos(target).subtract(Mc.pos(this)).multiply(1, 0, 1).normalize().multiply(Math.min(6, distance - minDistance() - 3));
			Mc.standNear(getEntityWorld(), Mc.pos(this).add(step), creature.height).ifPresent(p -> {
				refreshPositionAndAngles(p.x, p.y, p.z, getYaw(), 0);
				face(target, 0);
			});
		} else if (stared > 20 * 9) {
			leave(target, "vanish");
		}
	}

	/** Skitters in bursts, freezes, then bolts somewhere else. */
	private void hollowSwarm(ServerPlayerEntity target, double distance) {
		lookAt(target);
		if (distance < minDistance()) {
			leave(target, "swarm");
			return;
		}
		if (random.nextInt(22) == 0) {
			if (random.nextInt(3) == 0) {
				getNavigation().stop();
			} else {
				double angle = random.nextDouble() * Math.PI * 2;
				double reach = 5 + random.nextDouble() * 7;
				Vec3d from = random.nextInt(3) == 0 ? Mc.pos(this).lerp(Mc.pos(target), 0.4) : Mc.pos(this);
				getNavigation().startMovingTo(from.x + Math.cos(angle) * reach, from.y, from.z + Math.sin(angle) * reach, 1.0 + random.nextDouble());
			}
		}
		if (random.nextInt(140) == 0) sound(target, "swarm", 0.8F);
	}

	/** Faces the wall. Slowly turns around once it knows you are there. */
	private void remnant(ServerPlayerEntity target, double distance) {
		if (stared > 45) {
			turnTowards(target, 2.2F);
			if (stared == 46) sound(target, "whisper", 0.9F);
		}
		if (distance < Math.max(3, minDistance() * 0.6) || stared > 20 * 8) leave(target, "whisper");
	}

	/** Walks only when unwatched, always keeping its distance. */
	private void skybound(ServerPlayerEntity target, double distance, boolean seen) {
		double keep = Math.max(26, minDistance());
		if (distance < keep * 0.6) {
			leave(target, "skybound");
			return;
		}
		if (seen) {
			getNavigation().stop();
			face(target, 0);
		} else if (distance > keep + 8 && age % 15 == 0) {
			getNavigation().startMovingTo(target, 1.0);
		} else if (distance < keep) {
			getNavigation().stop();
		}
		if (random.nextInt(300) == 0) sound(target, "skybound", 1.0F);
		if (stared > 20 * 14) leave(target, "vanish");
	}

	/** Only exists in daylight. Looking at it hurts to look at. */
	private void daystar(ServerWorld world, ServerPlayerEntity target, double distance) {
		face(target, 0);
		if (!world.isDay() || distance < minDistance() + 2) {
			leave(target, "daystar");
			return;
		}
		if (stared == 30) sound(target, "daystar", 1.0F);
		if (stared > 40 && stared % 20 == 0) Net.effect(target, "burn", 40);
		if (stared > 20 * 8) leave(target, "vanish");
	}

	private double aggression(ServerPlayerEntity target) {
		return target.isCreative() ? 0 : DnConfig.get().creature(creature).aggression;
	}

	/** Circles you low to the ground, then commits. */
	private void maw(ServerPlayerEntity target, double distance) {
		lookAt(target);
		if (age % 12 == 0) {
			double angle = Math.atan2(getZ() - target.getZ(), getX() - target.getX()) + 0.7;
			double ring = Math.max(minDistance() + 2, 13 - age / 40.0);
			getNavigation().startMovingTo(target.getX() + Math.cos(angle) * ring, target.getY(), target.getZ() + Math.sin(angle) * ring, 0.9);
		}
		if (age > 20 * 9 && aggression(target) > 0) {
			mode = Mode.HUNT;
			dataTracker.set(HUNTING, true);
			sound(target, "maw", 1.2F);
		} else if (distance < minDistance() && aggression(target) <= 0) {
			leave(target, "maw");
		}
	}

	/** Never runs and never stops. The scream slows everyone who hears it. */
	private void choir(ServerWorld world, ServerPlayerEntity target, double distance) {
		lookAt(target);
		double keep = aggression(target) > 0 ? 0 : minDistance() + 1;
		if (distance <= keep) getNavigation().stop();
		else if (age % 10 == 0) getNavigation().startMovingTo(target, 1.0);
		if (distance < 22 && --screamTimer <= 0) {
			screamTimer = 170 + random.nextInt(80);
			sound(target, "choir", 1.3F);
			beginSpeaking(45);
			for (ServerPlayerEntity p : world.getPlayers()) {
				if (p.squaredDistanceTo(this) > 18 * 18 || !canBeSpectated(p) || HorrorDirector.get().data(p).safe) continue;
				Net.effect(p, "static", 45);
				Net.effect(p, "vignette", 90);
				if (aggression(p) > 0) p.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 70, 1, false, false));
			}
		}
		strike(world, target, distance, 5, 3);
	}

	/** Watch it and it is a statue. Look away and it is already running. */
	private void tenant(ServerWorld world, ServerPlayerEntity target, double distance, boolean seen) {
		double keep = aggression(target) > 0 ? 0 : minDistance() + 1;
		dataTracker.set(HUNTING, !seen);
		if (seen) {
			getNavigation().stop();
			setVelocity(0, getVelocity().y, 0);
			if (stared > 20 * 14) leave(target, "tenant");
			return;
		}
		lookAt(target);
		if (distance <= keep) getNavigation().stop();
		else if (age % 4 == 0) getNavigation().startMovingTo(target, 1.35);
		if (age % 26 == 0) sound(target, "tenant", 0.7F);
		if (strike(world, target, distance, 6, 1)) target.addStatusEffect(new StatusEffectInstance(StatusEffects.BLINDNESS, 50, 0, false, false));
	}

	/** Keeps its distance, throws a thread into you, and reels you in to where the needles are. */
	private void stitcher(ServerWorld world, ServerPlayerEntity target, double distance) {
		lookAt(target);
		if (aggression(target) <= 0) {
			if (distance < minDistance() + 1) leave(target, "stitcher");
			else if (distance > 16 && age % 12 == 0) getNavigation().startMovingTo(target, 0.9);
			else if (distance <= 16) getNavigation().stop();
			return;
		}
		boolean line = Mc.clearLine(target, getEyePos());
		if (thread > 0) {
			// caught: pulled a little closer each time, until you break its line of sight or it runs out
			getNavigation().stop();
			if (!line || distance > 26) thread = 0;
			else {
				if (thread % 2 == 0) {
					Vec3d a = Mc.pos(this).add(0, 1.6, 0), b = Mc.pos(target).add(0, 1.1, 0);
					double step = DnConfig.get().performance.lowEnd ? 1.6 : 0.6;
					for (double d = 0; d < a.distanceTo(b); d += step) {
						Vec3d p = a.lerp(b, d / a.distanceTo(b));
						world.spawnParticles(THREAD, p.x, p.y, p.z, 1, 0, 0, 0, 0);
					}
				}
				if (thread % 9 == 0 && distance > 2.5) {
					Vec3d pull = Mc.pos(this).subtract(Mc.pos(target)).multiply(1, 0, 1).normalize().multiply(0.62);
					target.setVelocity(pull.x, 0.18, pull.z);
					target.networkHandler.sendPacket(new net.minecraft.network.packet.s2c.play.EntityVelocityUpdateS2CPacket(target));
					sound(target, "crunch", 0.5F);
				}
				thread--;
			}
			if (thread == 0) threadCooldown = 110 + random.nextInt(60);
		} else {
			if (threadCooldown > 0) threadCooldown--;
			if (line && distance > 5 && distance < 18 && threadCooldown <= 0 && age > 40) {
				thread = 46;
				sound(target, "stitcher", 1.2F);
				Net.effect(target, "vignette", 50);
			} else if (age % 8 == 0) getNavigation().startMovingTo(target, 1.05);
		}
		if (age % 90 == 20) sound(target, "stitcher", 0.8F);
		if (strike(world, target, distance, 5, 3)) thread = 0;
	}

	/** Cries. Get close, keep staring or hit it, and it takes its hands away from its face. */
	private void mourner(ServerPlayerEntity target, double distance) {
		getNavigation().stop();
		if (age % 110 == 15) sound(target, "mourner", 1.0F);
		if (stared < 25) return;
		if (stared == 60 && distance < 30) sound(target, "breath", 1.0F);
		if (distance > 5.5 && stared < 130) return;
		if (aggression(target) <= 0) {
			leave(target, "mourner");
			return;
		}
		mode = Mode.HUNT;
		life = Math.max(life, 20 * 22);
		dataTracker.set(HUNTING, true);
		sound(target, "mourner_scream", 1.4F);
		Net.effect(target, "static", 30);
	}

	private void hunt(ServerWorld world, ServerPlayerEntity target, double distance) {
		if (aggression(target) <= 0) {
			leave(target, "vanish");
			return;
		}
		if (creature == Creature.THE_STITCHER) {
			stitcher(world, target, distance);
			return;
		}
		if (creature == Creature.THE_CHOIR) {
			choir(world, target, distance);
			return;
		}
		lookAt(target);
		if (creature == Creature.THE_MAW && age % 9 == 0) com.doctornowhere.event.Gore.track(world, target, getBlockPos());
		if (age % 6 == 0) getNavigation().startMovingTo(target, creature == Creature.THE_MAW ? 1.45 : creature == Creature.THE_MOURNER ? 1.4 : 1.25);
		if (age % 60 == 10) sound(target, creature.sound, 1.0F);
		if (creature == Creature.THE_MAW && isOnGround() && distance > 3.5 && distance < 8 && attackCooldown == 0 && random.nextInt(12) == 0) {
			Vec3d jump = Mc.pos(target).subtract(Mc.pos(this)).multiply(1, 0, 1).normalize().multiply(0.95);
			setVelocity(jump.x, 0.42, jump.z);
			velocityDirty = true;
			sound(target, "maw", 1.0F);
		}
		strike(world, target, distance, 4, creature == Creature.THE_MAW ? 4 : 2);
	}

	/** @return true on the tick it lands a hit. It leaves once it has had enough. */
	private boolean strike(ServerWorld world, ServerPlayerEntity target, double distance, float damage, int enough) {
		double aggression = aggression(target);
		if (aggression <= 0 || attackCooldown > 0 || distance > 2.2 + getWidth() / 2) return false;
		attackCooldown = 24;
		if (!target.damage(world, getDamageSources().mobAttack(this), (float) (damage * aggression))) return false;
		if (com.doctornowhere.event.Finishers.isFinishing(target)) return true;
		sound(target, "sting", 1.0F);
		sound(target, "gore", 1.0F);
		com.doctornowhere.event.Gore.burst(world, target, 130);
		HorrorDirector.get().wounded(target);
		if (DnConfig.get().environment.bloodLikeEffects) Net.effect(target, "blood", 220);
		if (!target.isAlive() || random.nextInt(3) == 0) scare(target);
		Net.effect(target, "static", 25);
		if (++hits >= enough) vanish();
		return true;
	}

	private int minDistance() {
		return DnConfig.get().creature(creature).minimumDistanceFromPlayer;
	}

	private void leave(ServerPlayerEntity target, String sound) {
		sound(target, sound, 1.0F);
		HorrorDirector.get().onEncounterEnd(target, this);
		vanish();
	}

	private void sound(ServerPlayerEntity target, String id, float volume) {
		if (onlyVisibleTo == null) {
			for (ServerPlayerEntity p : ((ServerWorld) getEntityWorld()).getPlayers()) {
				if (p.squaredDistanceTo(this) < 64 * 64 && !p.getUuid().equals(hiddenFrom)) Net.sound(p, id, getEyePos(), volume, 1.0F);
			}
		} else {
			Net.sound(target, id, getEyePos(), volume, 1.0F);
		}
	}

	private void lookAt(Entity target) {
		getLookControl().lookAt(target, 30, 30);
	}

	private void face(Entity target, float offset) {
		float yaw = Mc.yawTo(Mc.pos(this), Mc.pos(target)) + offset;
		applyYaw(yaw);
		if (offset == 0) lookAt(target);
	}

	private void turnTowards(Entity target, float degreesPerTick) {
		float wanted = Mc.yawTo(Mc.pos(this), Mc.pos(target));
		float diff = MathHelper.wrapDegrees(wanted - getYaw());
		applyYaw(getYaw() + MathHelper.clamp(diff, -degreesPerTick, degreesPerTick));
	}

	private void applyYaw(float yaw) {
		setYaw(yaw);
		setBodyYaw(yaw);
		setHeadYaw(yaw);
	}

	/**
	 * It takes a beating and bleeds for it. Anything that was only watching turns on you once hit, unless it is set never to
	 * attack. It never really dies: at the last blow it is simply gone. Commands such as /kill still work.
	 */
	@Override
	public boolean damage(ServerWorld world, DamageSource source, float amount) {
		if (!(source.getAttacker() instanceof ServerPlayerEntity p)) return source.getAttacker() == null && super.damage(world, source, amount);
		if (vanishTimer >= 0 || mode == Mode.PEER) return false; // gone, or on the far side of the glass
		if (getHealth() - amount <= 0) {
			com.doctornowhere.event.Gore.burst(world, this, 90);
			sound(p, creature.sound, 1.3F);
			leave(p, "vanish");
			return true;
		}
		if (!super.damage(world, source, amount)) return false;
		com.doctornowhere.event.Gore.burst(world, this, 35);
		sound(p, random.nextBoolean() ? creature.sound : "gore", 1.1F);
		if (mode == Mode.RUSH) return true;
		if (mode != Mode.HUNT && aggression(p) > 0) {
			targetId = p.getUuid();
			mode = Mode.HUNT;
			life = Math.max(life, 20 * 40);
			hits = 0;
			dataTracker.set(HUNTING, true);
		} else if (aggression(p) <= 0 && getHealth() < getMaxHealth() * 0.5F) {
			leave(p, "vanish");
		}
		return true;
	}

	@Override
	public boolean shouldRender(double squaredDistance) {
		return squaredDistance < 200 * 200;
	}

	@Override
	public boolean cannotDespawn() {
		return true;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	protected void pushAway(Entity entity) { }

	@Override
	public boolean isSilent() {
		return true; // all audio is sent by the director so private encounters stay private
	}
}
