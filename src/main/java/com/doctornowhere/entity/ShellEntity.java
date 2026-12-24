package com.doctornowhere.entity;

import com.doctornowhere.war.Blast;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.storage.ReadView;
import net.minecraft.storage.WriteView;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

/** Anything big in the air: tank shells, rockets, mortar rounds, bombs, bottles of fire, gas and flares. */
public class ShellEntity extends Entity {
	public enum Kind {
		TANK(0.012, 3.6F), ROCKET(0.004, 3.2F), MORTAR(0.05, 3F), BOMB(0.06, 4.4F), MOLOTOV(0.05, 0), GAS(0.03, 0), FLARE(0.03, 0);

		public final double fall;
		public final float power;

		Kind(double fall, float power) {
			this.fall = fall;
			this.power = power;
		}
	}

	private static final TrackedData<Integer> KIND = DataTracker.registerData(ShellEntity.class, TrackedDataHandlerRegistry.INTEGER);
	private Entity owner;
	private boolean lit;

	public ShellEntity(EntityType<?> type, World world) {
		super(type, world);
	}

	@Override
	protected void initDataTracker(DataTracker.Builder b) {
		b.add(KIND, 0);
	}

	public Kind kind() {
		return Kind.values()[Math.floorMod(dataTracker.get(KIND), Kind.values().length)];
	}

	public static ShellEntity launch(ServerWorld w, Entity owner, Vec3d from, Vec3d velocity, Kind k) {
		ShellEntity s = ModEntities.SHELL.create(w, net.minecraft.entity.SpawnReason.EVENT);
		if (s == null) return null;
		s.owner = owner;
		s.dataTracker.set(KIND, k.ordinal());
		s.refreshPositionAndAngles(from.x, from.y, from.z, (float) Math.toDegrees(Math.atan2(-velocity.x, velocity.z)), (float) -Math.toDegrees(Math.atan2(velocity.y, Math.hypot(velocity.x, velocity.z))));
		s.setVelocity(velocity);
		w.spawnEntity(s);
		return s;
	}

	/** Thrown so that it comes down on a point. */
	public static ShellEntity lob(ServerWorld w, Entity owner, Vec3d from, Vec3d to, Kind k, int ticks) {
		Vec3d d = to.subtract(from);
		double up = d.y / ticks + 0.5 * k.fall * ticks;
		return launch(w, owner, from, new Vec3d(d.x / ticks, up, d.z / ticks), k);
	}

	@Override
	public void tick() {
		super.tick();
		Kind k = kind();
		Vec3d from = new Vec3d(getX(), getY(), getZ());
		if (lit) { // a flare hanging in the air
			setPosition(getX(), getY() - 0.035, getZ());
			if (getEntityWorld() instanceof ServerWorld w) {
				w.spawnParticles(ParticleTypes.END_ROD, true, true, getX(), getY(), getZ(), 2, 0.08, 0.08, 0.08, 0.015); // seen from far away
				if (age % 5 == 0) w.spawnParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, true, getX(), getY() + 0.4, getZ(), 0, 0, 0.05, 0, 1);
				if (age % 10 == 0) Blast.light(w, from, this);
				var in = w.getBlockState(getBlockPos());
				if (age > 20 * 14 || !in.isAir() && !in.isOf(net.minecraft.block.Blocks.LIGHT)) { // its own light does not put it out
					Blast.dark(this);
					discard();
				}
			}
			return;
		}
		Vec3d v = getVelocity(), to = from.add(v);
		if (getEntityWorld() instanceof ServerWorld w) {
			BlockHitResult b = w.raycast(new RaycastContext(from, to, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, this));
			Vec3d stop = b.getType() == HitResult.Type.MISS ? to : b.getPos();
			var e = ProjectileUtil.raycast(this, from, stop, getBoundingBox().stretch(v).expand(1), x -> x != owner && x.canHit() && !(x instanceof ShellEntity) && !(x instanceof CorpseEntity) && (owner == null || !owner.isConnectedThroughVehicle(x)), from.squaredDistanceTo(stop));
			if (e != null) stop = e.getPos();
			if (e != null || b.getType() == HitResult.Type.BLOCK || age > 200 || getY() < w.getBottomY()) {
				land(w, stop, e == null ? null : e.getEntity());
				return;
			}
			if (k == Kind.FLARE && age > 16) {
				lit = true;
				setVelocity(Vec3d.ZERO);
				return;
			}
			w.spawnParticles(k == Kind.MOLOTOV ? ParticleTypes.FLAME : ParticleTypes.SMOKE, getX(), getY(), getZ(), k == Kind.ROCKET ? 3 : 1, 0.03, 0.03, 0.03, 0.005);
		}
		setPosition(to.x, to.y, to.z);
		setVelocity(v.add(0, -k.fall, 0));
		setYaw((float) Math.toDegrees(Math.atan2(-v.x, v.z)));
		setPitch((float) -Math.toDegrees(Math.atan2(v.y, Math.hypot(v.x, v.z))));
	}

	private void land(ServerWorld w, Vec3d at, Entity hit) {
		LivingEntity by = owner instanceof LivingEntity l ? l : owner instanceof VehicleEntity v && v.getFirstPassenger() instanceof LivingEntity l ? l : null;
		switch (kind()) {
			case TANK, ROCKET, MORTAR, BOMB -> {
				if (hit instanceof VehicleEntity v) v.hurt(kind() == Kind.ROCKET ? 210 : 120, by);
				Blast.at(w, by == null ? owner : by, at, kind().power, true, kind() == Kind.BOMB);
			}
			case MOLOTOV -> Blast.fire(w, at, 3, by);
			case GAS -> Blast.gas(w, at, by);
			case FLARE -> Blast.light(w, at.add(0, 0.5, 0), this);
		}
		if (kind() == Kind.FLARE && age < 200) {
			lit = true;
			setPosition(at.x, at.y + 0.6, at.z);
			setVelocity(Vec3d.ZERO);
			return;
		}
		discard();
	}

	@Override
	public boolean shouldRender(double distance) {
		return distance < 200 * 200;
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
