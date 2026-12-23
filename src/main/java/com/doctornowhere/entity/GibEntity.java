package com.doctornowhere.entity;

import com.doctornowhere.config.DnConfig;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.storage.ReadView;
import net.minecraft.storage.WriteView;
import net.minecraft.world.World;

/** An arm, a leg or a head on its own. */
public class GibEntity extends Entity {
	private static final TrackedData<Integer> FACTION = DataTracker.registerData(GibEntity.class, TrackedDataHandlerRegistry.INTEGER);
	private static final TrackedData<Integer> ROLE = DataTracker.registerData(GibEntity.class, TrackedDataHandlerRegistry.INTEGER);
	private static final TrackedData<Integer> LIMB = DataTracker.registerData(GibEntity.class, TrackedDataHandlerRegistry.INTEGER);
	private static final TrackedData<Integer> LOOK = DataTracker.registerData(GibEntity.class, TrackedDataHandlerRegistry.INTEGER);
	public float spin, lastSpin;

	public GibEntity(EntityType<?> type, World world) {
		super(type, world);
	}

	@Override
	protected void initDataTracker(DataTracker.Builder b) {
		b.add(FACTION, 0);
		b.add(ROLE, 0);
		b.add(LIMB, SoldierEntity.RIGHT_ARM);
		b.add(LOOK, 0);
	}

	public int faction() {
		return dataTracker.get(FACTION);
	}

	public int role() {
		return dataTracker.get(ROLE);
	}

	public int limb() {
		return dataTracker.get(LIMB);
	}

	public int look() {
		return dataTracker.get(LOOK);
	}

	public static void throwPart(ServerWorld w, SoldierEntity from, int limb) {
		if (!DnConfig.get().environment.bloodLikeEffects) return;
		GibEntity g = ModEntities.GIB.create(w, net.minecraft.entity.SpawnReason.EVENT);
		if (g == null) return;
		g.dataTracker.set(FACTION, from.faction().ordinal());
		g.dataTracker.set(ROLE, from.role().ordinal());
		g.dataTracker.set(LIMB, limb);
		g.dataTracker.set(LOOK, from.look());
		double h = limb == SoldierEntity.HEAD ? 1.6 : limb == SoldierEntity.RIGHT_ARM || limb == SoldierEntity.LEFT_ARM ? 1.2 : 0.5;
		g.refreshPositionAndAngles(from.getX(), from.getY() + h, from.getZ(), w.getRandom().nextFloat() * 360F, 0);
		var r = w.getRandom();
		g.setVelocity(from.getVelocity().add(r.nextGaussian() * 0.16, 0.24 + r.nextDouble() * 0.2, r.nextGaussian() * 0.16));
		w.spawnEntity(g);
	}

	@Override
	public void tick() {
		super.tick();
		setVelocity(getVelocity().add(0, -0.05, 0));
		move(MovementType.SELF, getVelocity());
		lastSpin = spin;
		if (!isOnGround()) spin += 22;
		setVelocity(getVelocity().multiply(isOnGround() ? 0.55 : 0.97));
		if (!(getEntityWorld() instanceof ServerWorld w)) return;
		if (age < 30 && age % 2 == 0) w.spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, Blocks.REDSTONE_BLOCK.getDefaultState()), getX(), getY() + 0.1, getZ(), 3, 0.05, 0.05, 0.05, 0);
		if (age > 20 * (DnConfig.get().performance.lowEnd ? 60 : 900)) discard();
	}

	@Override
	public boolean damage(ServerWorld world, DamageSource source, float amount) {
		return false;
	}

	@Override
	protected void readCustomData(ReadView view) { }

	@Override
	protected void writeCustomData(WriteView view) { }
}
