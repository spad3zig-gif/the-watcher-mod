package com.doctornowhere.entity;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.dream.DreamWorld;
import com.doctornowhere.item.ModItems;
import com.doctornowhere.network.Net;
import com.doctornowhere.util.Mc;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityData;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.ai.goal.ActiveTargetGoal;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.ai.goal.RevengeGoal;
import net.minecraft.entity.ai.goal.WanderAroundFarGoal;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;

/**
 * Masked men with guns who are against everybody: players, survivors, villagers and the Forsaken alike. A red line shows
 * where one is aiming before it fires, so there is always a moment to get behind something. Whoever they bring down does
 * not wake up at home: see {@link DreamWorld#INTAKE}.
 */
public class CollectorEntity extends ZombieEntity {
	/** On survivors held at an outpost, so their guards don't shoot them. */
	public static final String CAPTIVE = "doctor_nowhere.captive";
	private static final DustParticleEffect LASER = new DustParticleEffect(0xFF1010, 0.45F);
	private static long lastSpoke;

	public CollectorEntity(EntityType<? extends ZombieEntity> type, World world) {
		super(type, world);
	}

	@Override
	protected void initCustomGoals() {
		goalSelector.add(2, new Shoot());
		goalSelector.add(7, new WanderAroundFarGoal(this, 0.9, 0.001F));
		targetSelector.add(1, new RevengeGoal(this, CollectorEntity.class).setGroupRevenge());
		targetSelector.add(2, new ActiveTargetGoal<>(this, PlayerEntity.class, true));
		targetSelector.add(3, new ActiveTargetGoal<>(this, ForsakenEntity.class, true));
		targetSelector.add(3, new ActiveTargetGoal<>(this, GuardEntity.class, true));
		targetSelector.add(4, new ActiveTargetGoal<>(this, SurvivorEntity.class, true, (t, w) -> !t.getCommandTags().contains(CAPTIVE)));
		targetSelector.add(4, new ActiveTargetGoal<>(this, VillagerEntity.class, true));
	}

	@Override
	public EntityData initialize(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason reason, @Nullable EntityData data) {
		EntityData d = super.initialize(world, difficulty, reason, new ZombieEntity.ZombieData(false, false));
		setBaby(false);
		setCanPickUpLoot(false);
		return d;
	}

	@Override
	protected void initEquipment(Random random, LocalDifficulty difficulty) {
		equipStack(EquipmentSlot.MAINHAND, new ItemStack(random.nextInt(3) == 0 ? ModItems.SHOTGUN : ModItems.RIFLE));
	}

	@Override
	protected boolean burnsInDaylight() {
		return false;
	}

	@Override
	protected boolean canConvertInWater() {
		return false;
	}

	@Override
	public boolean infectVillager(ServerWorld world, VillagerEntity villager) {
		return false;
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return null;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.ENTITY_PLAYER_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.ENTITY_PLAYER_DEATH;
	}

	@Override
	public void tick() {
		super.tick();
		if (!(getEntityWorld() instanceof ServerWorld world)) return;
		if (age > 20 * 150 && world.getRegistryKey().equals(DreamWorld.INTAKE)) {
			discard(); // the next shift
			return;
		}
		if (age % 40 != 0 || random.nextInt(7) != 0) return;
		long now = world.getTime();
		if (world.getClosestPlayer(this, 22) instanceof ServerPlayerEntity p && Math.abs(now - lastSpoke) > 260) {
			lastSpoke = now;
			String line = "collector." + (getTarget() == p ? "hunt" : "line") + (1 + random.nextInt(4));
			for (ServerPlayerEntity o : world.getPlayers(o -> o.squaredDistanceTo(this) < 28 * 28)) Voices.play(o, line, Mc.pos(this).add(0, 1.7, 0), 1.2F);
		}
	}

	private Vec3d aimAt(LivingEntity t) {
		return Mc.pos(t).add(0, t.getHeight() * 0.65, 0);
	}

	/** The line it is aiming along, for everyone to see. */
	private void laser(ServerWorld world, LivingEntity t) {
		Vec3d from = getEyePos().add(0, -0.3, 0), to = aimAt(t);
		double len = from.distanceTo(to);
		double step = DnConfig.get().performance.lowEnd ? 2.4 : 0.9;
		for (double d = 0.8; d < len; d += step) {
			Vec3d p = from.lerp(to, d / len);
			world.spawnParticles(LASER, p.x, p.y, p.z, 1, 0, 0, 0, 0);
		}
	}

	private void fire(ServerWorld world, LivingEntity t) {
		boolean shotgun = getMainHandStack().isOf(ModItems.SHOTGUN);
		Vec3d eye = getEyePos();
		Vec3d dir = aimAt(t).subtract(eye).normalize();
		double spread = 0.05;
		dir = dir.add(random.nextGaussian() * spread, random.nextGaussian() * spread * 0.6, random.nextGaussian() * spread).normalize();
		Vec3d end = eye.add(dir.multiply(shotgun ? 18 : 40));
		BlockHitResult block = world.raycast(new RaycastContext(eye, end, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, this));
		end = block.getPos();
		EntityHitResult hit = ProjectileUtil.raycast(this, eye, end, getBoundingBox().stretch(dir.multiply(eye.distanceTo(end))).expand(1),
				e -> e instanceof LivingEntity && !(e instanceof CollectorEntity) && !(e instanceof WatcherEntity) && !e.isSpectator() && e.canHit(), eye.squaredDistanceTo(end));
		if (hit != null) {
			Entity e = hit.getEntity();
			e.damage(world, getDamageSources().mobAttack(this), shotgun ? 6F : 4.5F);
			end = hit.getPos();
		}
		Vec3d muzzle = eye.add(dir.multiply(1.1)).add(0, -0.3, 0);
		world.spawnParticles(ParticleTypes.SMOKE, muzzle.x, muzzle.y, muzzle.z, 3, 0.03, 0.03, 0.03, 0.01);
		world.spawnParticles(ParticleTypes.SMOKE, end.x, end.y, end.z, 3, 0.05, 0.05, 0.05, 0.01);
		for (ServerPlayerEntity o : world.getPlayers(o -> o.squaredDistanceTo(this) < 96 * 96)) Net.sound(o, shotgun ? "gun_shotgun" : "gun_rifle", muzzle, 3F, 0.85F + random.nextFloat() * 0.1F);
	}

	private final class Shoot extends Goal {
		private int aim, repath;

		Shoot() {
			setControls(EnumSet.of(Control.MOVE, Control.LOOK));
		}

		@Override
		public boolean canStart() {
			LivingEntity t = getTarget();
			return t != null && t.isAlive();
		}

		@Override
		public void stop() {
			aim = 0;
			setAttacking(false);
			getNavigation().stop();
		}

		@Override
		public boolean shouldRunEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			LivingEntity t = getTarget();
			if (t == null || !(getEntityWorld() instanceof ServerWorld world)) return;
			double d = distanceTo(t), reach = getMainHandStack().isOf(ModItems.SHOTGUN) ? 11 : 24;
			boolean see = canSee(t);
			getLookControl().lookAt(t, 30, 30);
			if (!see || d > reach) {
				if (--repath <= 0) {
					repath = 10;
					getNavigation().startMovingTo(t, 1.1);
				}
			} else if (d < 5) {
				if (--repath <= 0) {
					repath = 8;
					Vec3d away = Mc.pos(CollectorEntity.this).subtract(Mc.pos(t)).multiply(1, 0, 1).normalize().multiply(5);
					getNavigation().startMovingTo(getX() + away.x, getY(), getZ() + away.z, 1.0);
				}
			} else {
				getNavigation().stop();
			}
			if (!see || d > reach + 3) {
				aim = Math.min(aim, 0);
				setAttacking(false);
				return;
			}
			aim++;
			setAttacking(aim > 0);
			if (aim > 6 && aim % 3 == 0) laser(world, t);
			if (aim >= 26) {
				fire(world, t);
				aim = -14 - random.nextInt(24);
			}
		}
	}
}
