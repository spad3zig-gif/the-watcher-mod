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
	/** WATCH: signature behaviour. GLIMPSE: gone almost at once. STALK: closes in while unseen. HUNT: attacks. */
	public enum Mode { WATCH, GLIMPSE, STALK, HUNT }

	public static final int VANISH_TICKS = 14;
	private static final TrackedData<Boolean> VANISHING = DataTracker.registerData(WatcherEntity.class, TrackedDataHandlerRegistry.BOOLEAN);

	public final Creature creature;
	private Mode mode = Mode.WATCH;
	private UUID targetId;
	private UUID onlyVisibleTo;
	private int life = 20 * 90;
	private int vanishTimer = -1;
	private int stared;
	private int attackCooldown;
	private int hits;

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
	}

	public boolean isVanishing() {
		return dataTracker.get(VANISHING);
	}

	public Mode mode() {
		return mode;
	}

	public UUID onlyVisibleTo() {
		return onlyVisibleTo;
	}

	public float fade(float tickProgress) {
		return MathHelper.lerp(tickProgress, lastFade, fade);
	}

	@Override
	public boolean canBeSpectated(ServerPlayerEntity viewer) {
		return (onlyVisibleTo == null || onlyVisibleTo.equals(viewer.getUuid())) && super.canBeSpectated(viewer);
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
			serverTick(world);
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
		double distance = distanceTo(target);
		boolean seen = Mc.isLookingAt(target, this, 0.80);
		stared = seen ? stared + 1 : Math.max(0, stared - 2);

		if (mode == Mode.GLIMPSE) {
			lookAt(target);
			if (stared > 14 || distance < 3) leave(target, "vanish");
			return;
		}
		if (mode == Mode.HUNT) {
			hunt(world, target, distance);
			return;
		}
		switch (creature) {
			case PALE_WITNESS -> paleWitness(target, distance, seen);
			case HOLLOW_SWARM -> hollowSwarm(target, distance);
			case THE_REMNANT -> remnant(target, distance);
			case SKYBOUND -> skybound(target, distance, seen);
			case DAYSTAR -> daystar(world, target, distance);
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

	private void hunt(ServerWorld world, ServerPlayerEntity target, double distance) {
		double aggression = DnConfig.get().creature(creature).aggression;
		if (aggression <= 0 || target.isCreative()) {
			leave(target, "vanish");
			return;
		}
		lookAt(target);
		if (age % 8 == 0) getNavigation().startMovingTo(target, 1.25);
		if (age % 60 == 10) sound(target, creature.sound, 1.0F);
		if (distance < 2.4 + getWidth() / 2 && attackCooldown == 0) {
			attackCooldown = 25;
			if (target.damage(world, getDamageSources().mobAttack(this), (float) (4 * aggression))) {
				sound(target, "sting", 1.0F);
				Net.effect(target, "static", 25);
				if (++hits >= 2) vanish();
			}
		}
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
				if (p.squaredDistanceTo(this) < 64 * 64) Net.sound(p, id, getEyePos(), volume, 1.0F);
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

	/** Hitting it does not hurt it. It simply stops being there. Commands such as /kill still work. */
	@Override
	public boolean damage(ServerWorld world, DamageSource source, float amount) {
		if (source.getAttacker() instanceof ServerPlayerEntity p) {
			leave(p, "sting");
			return false;
		}
		return source.getAttacker() == null && super.damage(world, source, amount);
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
