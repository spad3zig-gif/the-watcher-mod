package com.doctornowhere.war;

import com.doctornowhere.DoctorNowhereMod;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.ShellEntity;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.VehicleEntity;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.item.GunItem;
import com.doctornowhere.item.GunItem.Trait;
import com.doctornowhere.item.ModItems;
import com.doctornowhere.network.Net;
import com.doctornowhere.survival.Injuries;
import com.doctornowhere.util.Mc;
import net.minecraft.block.BlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.damage.DamageType;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** One set of rules for every bullet, whoever fires it and whoever it hits. */
public final class Ballistics {
	public enum Part {
		HEAD(2F), CHEST(1F), STOMACH(0.5F), ARM(0.4F), LEG(0.4F);

		public final float times;

		Part(float times) {
			this.times = times;
		}
	}

	public static final RegistryKey<DamageType> BULLET = type("bullet"), MAULED = type("mauled"), BLED = type("bled"), SHELL = type("shell");

	private Ballistics() {}

	private static RegistryKey<DamageType> type(String id) {
		return RegistryKey.of(RegistryKeys.DAMAGE_TYPE, DoctorNowhereMod.id(id));
	}

	public static DamageSource source(ServerWorld w, RegistryKey<DamageType> type, Entity by) {
		return by == null ? w.getDamageSources().create(type) : w.getDamageSources().create(type, by);
	}

	// ---------------------------------------------------------------- where it lands

	/** Which part of a standing person a line passes through. */
	public static Part part(LivingEntity e, Vec3d from, Vec3d dir) {
		double cx = e.getX() - from.x, cz = e.getZ() - from.z, flat = dir.x * dir.x + dir.z * dir.z;
		double t = flat < 1.0E-6 ? 0 : (cx * dir.x + cz * dir.z) / flat;
		double y = (from.y + dir.y * t - e.getY()) / Math.max(0.3, e.getHeight());
		double side = flat < 1.0E-6 ? 0 : Math.abs(cx * dir.z - cz * dir.x) / Math.sqrt(flat);
		if (e.getHeight() < 1.1F) return side > 0.34 ? Part.ARM : y > 0.55 ? Part.CHEST : Part.LEG; // lying down
		if (y > 0.79) return side > 0.38 ? Part.ARM : Part.HEAD;
		if (y < 0.42) return Part.LEG;
		if (side > 0.24) return Part.ARM;
		return y > 0.60 ? Part.CHEST : Part.STOMACH;
	}

	// ---------------------------------------------------------------- armor

	private static float[] vanilla(ItemStack s) {
		if (s.isOf(Items.LEATHER_HELMET) || s.isOf(Items.LEATHER_CHESTPLATE) || s.isOf(Items.LEATHER_LEGGINGS) || s.isOf(Items.LEATHER_BOOTS)) return new float[]{0.05F, 0.15F};
		if (s.isOf(Items.IRON_HELMET) || s.isOf(Items.IRON_CHESTPLATE) || s.isOf(Items.IRON_LEGGINGS) || s.isOf(Items.IRON_BOOTS)) return new float[]{0.25F, 0.40F};
		if (s.isOf(Items.DIAMOND_HELMET) || s.isOf(Items.DIAMOND_CHESTPLATE) || s.isOf(Items.DIAMOND_LEGGINGS) || s.isOf(Items.DIAMOND_BOOTS)) return new float[]{0.40F, 0.60F};
		if (s.isOf(Items.NETHERITE_HELMET) || s.isOf(Items.NETHERITE_CHESTPLATE) || s.isOf(Items.NETHERITE_LEGGINGS) || s.isOf(Items.NETHERITE_BOOTS)) return new float[]{0.50F, 0.70F};
		return s.isEmpty() || !s.isDamageable() ? new float[]{0, 0} : new float[]{0.10F, 0.25F}; // copper, gold, chain, turtle and whatever other mods bring
	}

	private static final float[] BULLETS = {0.20F, 0.45F, 0.65F, 0.80F}, CLAWS = {0.20F, 0.25F, 0.35F, 0.45F};

	private static float piece(LivingEntity e, EquipmentSlot slot, boolean bullet) {
		ItemStack s = e.getEquippedStack(slot);
		int t = ModItems.tier(s, slot);
		float base = t >= 0 ? (bullet ? BULLETS[t] : CLAWS[t]) : vanilla(s)[bullet ? 0 : 1];
		if (base > 0 && s.hasEnchantments()) base = Math.min(0.9F, base + (bullet ? 0.05F : 0.08F));
		return base;
	}

	/** The share of a bullet that never gets through. */
	public static float stops(LivingEntity e, Part part) {
		if (e instanceof SoldierEntity s) return s.armor(part);
		return switch (part) {
			case HEAD -> piece(e, EquipmentSlot.HEAD, true);
			case CHEST, STOMACH, ARM -> piece(e, EquipmentSlot.CHEST, true);
			case LEG -> Math.max(piece(e, EquipmentSlot.LEGS, true), piece(e, EquipmentSlot.FEET, true));
		};
	}

	/** Claws, teeth and blades land anywhere, so the whole set counts. */
	public static float stopsClaws(LivingEntity e) {
		if (e instanceof SoldierEntity s) return s.armor(Part.CHEST) * 0.6F;
		return piece(e, EquipmentSlot.HEAD, false) * 0.2F + piece(e, EquipmentSlot.CHEST, false) * 0.4F + piece(e, EquipmentSlot.LEGS, false) * 0.25F + piece(e, EquipmentSlot.FEET, false) * 0.15F;
	}

	/** Something with claws or a blade gets hold of somebody. */
	public static boolean maul(ServerWorld w, LivingEntity target, Entity by, float amount) {
		float d = amount * (1 - stopsClaws(target));
		if (target.isBlocking()) d *= 0.35F;
		if (target instanceof ServerPlayerEntity p) d *= com.doctornowhere.mission.Skills.breach(p) * (float) com.doctornowhere.mission.Skill.ENDURANCE.less(p, 0.02);
		target.timeUntilRegen = 0;
		if (!target.damage(w, source(w, MAULED, by), d)) return false;
		if (target instanceof ServerPlayerEntity p && d > 2) {
			Injuries.mauled(p, d);
			com.doctornowhere.mission.Skill.ENDURANCE.learn(p, 2);
		}
		return true;
	}

	// ---------------------------------------------------------------- shooting

	private static double falloff(GunItem.Kind k, double dist) {
		if (!k.scatter()) return dist > k.range * 0.7 ? 0.7 : 1;
		if (dist <= 5) return 1;
		if (dist <= 10) return MathHelper.lerp((dist - 5) / 5, 1, 0.5);
		if (dist <= 15) return MathHelper.lerp((dist - 10) / 5, 0.5, 0.25);
		return Math.max(0.04, MathHelper.lerp((dist - 15) / 10, 0.25, 0.04));
	}

	private static boolean soft(BlockState s) {
		return s.isIn(BlockTags.PLANKS) || s.isIn(BlockTags.LOGS) || s.isIn(BlockTags.WOOL) || s.isIn(BlockTags.LEAVES) || s.isIn(BlockTags.WOODEN_DOORS) || s.isIn(BlockTags.WOODEN_FENCES) || s.isIn(BlockTags.WOODEN_STAIRS)
				|| s.isIn(BlockTags.WOODEN_SLABS) || s.isIn(BlockTags.WOODEN_TRAPDOORS) || s.getSoundGroup() == BlockSoundGroup.WOOD;
	}

	private static boolean glass(BlockState s) {
		return s.getSoundGroup() == BlockSoundGroup.GLASS && s.getBlock().getHardness() >= 0 && s.getBlock().getHardness() < 1;
	}

	/** A bullet on its way. Sent with where it lands as its velocity. */
	public static final net.minecraft.particle.SimpleParticleType TRACER = net.minecraft.registry.Registry.register(net.minecraft.registry.Registries.PARTICLE_TYPE, com.doctornowhere.DoctorNowhereMod.id("tracer"), net.fabricmc.fabric.api.particle.v1.FabricParticleTypes.simple(true));

	public static void register() { }

	/** @return how many things it hit */
	public static int shoot(ServerWorld world, LivingEntity shooter, Vec3d eye, Vec3d look, GunItem.Kind kind, double spread, float scale, boolean quiet) {
		boolean low = DnConfig.get().performance.lowEnd;
		Vec3d muzzle = eye.add(look.multiply(1.5)).add(0, -0.2, 0);
		heard(world, shooter, muzzle, kind, quiet);
		com.doctornowhere.mission.Missions.heard(muzzle, shooter, quiet);
		var r = shooter.getRandom();
		if (kind.is(Trait.ROCKET) || kind.is(Trait.GAS) || kind.is(Trait.FLARE)) {
			ShellEntity.Kind k = kind.is(Trait.ROCKET) ? ShellEntity.Kind.ROCKET : kind.is(Trait.GAS) ? ShellEntity.Kind.GAS : ShellEntity.Kind.FLARE;
			ShellEntity.launch(world, shooter, muzzle, look.add(r.nextGaussian() * spread, r.nextGaussian() * spread, r.nextGaussian() * spread).normalize().multiply(k == ShellEntity.Kind.ROCKET ? 2.4 : 1.3), k);
			return 0;
		}
		Map<Entity, float[]> dealt = new LinkedHashMap<>(); // damage, close, part of the hardest hit, its share
		Map<Entity, Vec3d> dirs = new HashMap<>();
		for (int i = 0; i < kind.pellets; i++) {
			Vec3d dir = look.add(r.nextGaussian() * spread, r.nextGaussian() * spread, r.nextGaussian() * spread).normalize();
			Vec3d from = eye, end = eye.add(dir.multiply(kind.range));
			int through = kind.is(Trait.HEAVY_PIERCE) ? 3 : kind.is(Trait.PIERCE) ? 2 : 0;
			double kept = 1;
			Vec3d at = end;
			for (int leg = 0; leg < 6; leg++) {
				BlockHitResult block = world.raycast(new RaycastContext(from, end, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, shooter));
				Vec3d stop = block.getType() == HitResult.Type.MISS ? end : block.getPos();
				EntityHitResult hit = ProjectileUtil.raycast(shooter, from, stop, shooter.getBoundingBox().stretch(dir.multiply(eye.distanceTo(stop))).expand(1.5),
						e -> e != shooter && !e.isSpectator() && e.canHit() && !shooter.isConnectedThroughVehicle(e) && !(shooter instanceof SoldierEntity s && s.friendly(e)), from.squaredDistanceTo(stop));
				if (hit != null) {
					at = hit.getPos();
					hit(kind, shooter, hit.getEntity(), eye, dir, eye.distanceTo(at), (float) (kept * scale), dealt);
					dirs.put(hit.getEntity(), dir);
					break;
				}
				at = stop;
				if (block.getType() != HitResult.Type.BLOCK) break;
				BlockPos b = block.getBlockPos();
				BlockState s = world.getBlockState(b);
				if (!low || i == 0) world.spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, s), at.x, at.y, at.z, low ? 2 : 6, 0.06, 0.06, 0.06, 0.05);
				if (glass(s) && DnConfig.get().war.blockDamage) {
					world.breakBlock(b, false, shooter);
				} else if (through > 0 && soft(s)) {
					through--;
					kept *= 0.7;
					if (DnConfig.get().war.blockDamage && r.nextInt(9) == 0) world.breakBlock(b, false, shooter);
				} else {
					if (kind.is(Trait.BURN) && DnConfig.get().war.fireSpreads && r.nextInt(6) == 0) {
						BlockPos f = b.offset(block.getSide());
						if (world.getBlockState(f).isAir() && net.minecraft.block.AbstractFireBlock.canPlaceAt(world, f, net.minecraft.util.math.Direction.UP)) world.setBlockState(f, net.minecraft.block.AbstractFireBlock.getState(world, f));
					}
					if (kind.is(Trait.STUN)) break;
					break;
				}
				from = at.add(dir.multiply(1.05));
				if (from.squaredDistanceTo(eye) > kind.range * (double) kind.range) break;
			}
			if (kind == GunItem.Kind.FLAMETHROWER) {
				double len = Math.min(kind.range, eye.distanceTo(at));
				for (double d = 1.5; d < len; d += 1.1) world.spawnParticles(ParticleTypes.FLAME, eye.x + dir.x * d, eye.y - 0.2 + dir.y * d, eye.z + dir.z * d, low ? 1 : 3, 0.05 * d, 0.05 * d, 0.05 * d, 0.02);
			} else if (i == 0 || !low && kind.pellets < 5) {
				double len = eye.distanceTo(at);
				if (len > 2.5 && !quiet) world.spawnParticles(TRACER, true, false, muzzle.x, muzzle.y, muzzle.z, 0, at.x - muzzle.x, at.y - muzzle.y, at.z - muzzle.z, 1);
			}
		}
		if (kind != GunItem.Kind.FLAMETHROWER && quiet) world.spawnParticles(ParticleTypes.SMOKE, muzzle.x, muzzle.y, muzzle.z, low ? 1 : 3, 0.03, 0.03, 0.03, 0.01);
		for (Map.Entry<Entity, float[]> e : dealt.entrySet()) land(world, shooter, e.getKey(), kind, e.getValue(), dirs.get(e.getKey()));
		return dealt.size();
	}

	private static void hit(GunItem.Kind kind, LivingEntity shooter, Entity e, Vec3d eye, Vec3d dir, double dist, float kept, Map<Entity, float[]> dealt) {
		float[] d = dealt.computeIfAbsent(e, k -> new float[]{0, 0, 1, 0});
		if (dist <= 5) d[1]++;
		if (e instanceof com.doctornowhere.entity.GiantEntity g) {
			com.doctornowhere.entity.GiantEntity.Where at = g.struck(eye, dir);
			float a = kind.monster * kept * at.counts * (shooter instanceof PlayerEntity ? 1F : 0.35F) * (kind.scatter() ? (float) Math.max(0.3, falloff(kind, dist)) : 1);
			g.hit(at, a, shooter instanceof PlayerEntity);
			d[0] += a;
			return;
		}
		if (e instanceof WatcherEntity) {
			float share = shooter instanceof PlayerEntity ? 1F : 0.12F; // soldiers can hold them off, not hunt them
			d[0] += (float) (kind.monster * kept * share * (kind.scatter() ? Math.max(0.3, falloff(kind, dist)) : 1));
			return;
		}
		if (e instanceof LivingEntity l && (e instanceof PlayerEntity || e instanceof SoldierEntity || person(l))) {
			Part p = part(l, eye, dir);
			float a = (float) (kind.body * p.times * kept * falloff(kind, dist)) * (1 - stops(l, p));
			if (a >= d[3]) {
				d[3] = a;
				d[2] = p.ordinal();
			}
			d[0] += a;
			return;
		}
		d[0] += (float) (kind.body * 0.8 * kept * falloff(kind, dist));
	}

	private static boolean person(LivingEntity l) {
		return l instanceof com.doctornowhere.entity.CollectorEntity || l instanceof com.doctornowhere.entity.ForsakenEntity || l instanceof com.doctornowhere.entity.GuardEntity || l instanceof com.doctornowhere.entity.SurvivorEntity || l instanceof net.minecraft.entity.passive.VillagerEntity;
	}

	private static void land(ServerWorld world, LivingEntity shooter, Entity t, GunItem.Kind kind, float[] d, Vec3d dir) {
		Part part = Part.values()[(int) d[2]];
		float amount = d[0];
		DnConfig.War cfg = DnConfig.get().war;
		if (t instanceof ServerPlayerEntity p) {
			if (com.doctornowhere.survival.Survival.untouchable(p)) return;
			if (shooter instanceof PlayerEntity) amount *= (float) cfg.playerDamage;
			else amount *= (float) War.softened(t) * switch (cfg.difficulty) {
				case "story" -> 0.5F;
				case "nightmare" -> 1.15F;
				default -> 1F;
			};
			if (amount <= 0) return;
			// a limb never kills outright
			if (part == Part.ARM || part == Part.LEG) amount = Math.min(amount, Math.max(0, p.getHealth() - 2F));
			amount *= com.doctornowhere.mission.Skills.breach(p);
		}
		if (t instanceof VehicleEntity v) {
			v.shot(shooter, kind, amount);
			return;
		}
		t.timeUntilRegen = 0;
		if (t instanceof SoldierEntity s) s.struck(part, amount, kind.scatter() && d[1] > 2 || kind.is(Trait.HEAVY_PIERCE));
		boolean hurt = t.damage(world, source(world, BULLET, shooter), Math.max(0.01F, amount));
		if ((hurt || t instanceof WatcherEntity) && shooter instanceof PlayerEntity q && (t instanceof WatcherEntity || t instanceof SoldierEntity x && !x.friendly(q) || t instanceof net.minecraft.entity.mob.Monster)) com.doctornowhere.mission.Skill.SHOOTING.learn(q, kind.scoped() ? 3 : kind.cooldown < 5 ? 0.4 : 1);
		if (!(t instanceof LivingEntity l)) return;
		if (hurt) {
			if (dir != null) l.takeKnockback(kind.scatter() || kind.is(Trait.HEAVY_PIERCE) ? 0.5 : 0.12, -dir.x, -dir.z);
			if (kind.is(Trait.BURN)) l.setOnFireFor(kind == GunItem.Kind.FLAMETHROWER ? 4 : 6);
			if (kind.is(Trait.SLOW)) {
				l.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 200, 2));
				l.addStatusEffect(new StatusEffectInstance(StatusEffects.WEAKNESS, 200, 1));
			}
			if (kind.is(Trait.STUN) && !(l instanceof WatcherEntity)) {
				l.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 60, 6));
				if (l instanceof SoldierEntity s) s.stun(70);
			}
			if (kind.is(Trait.PULL)) l.setVelocity(Mc.pos(shooter).subtract(Mc.pos(l)).normalize().multiply(1.3).add(0, 0.35, 0));
			if (t instanceof ServerPlayerEntity p && p.isAlive()) Injuries.shot(p, part, kind, d[1] > 2, shooter instanceof PlayerEntity ? 1 : War.wounds(p));
			if (!(t instanceof WatcherEntity)) com.doctornowhere.event.Gore.burst(world, t, (int) Math.min(40, 8 + amount));
		}
	}

	/** Everybody nearby hears it, and so does everything else. */
	private static void heard(ServerWorld world, LivingEntity shooter, Vec3d at, GunItem.Kind kind, boolean quiet) {
		double reach = quiet ? 14 : kind.scoped() || kind.is(Trait.ROCKET) ? 220 : 150;
		float volume = quiet ? 0.6F : kind.scoped() ? 6F : 4F;
		String id = quiet ? "gun_quiet" : kind.sound();
		for (ServerPlayerEntity o : world.getPlayers()) if (o.squaredDistanceTo(at) < reach * reach) Net.sound(o, id, at, volume, 0.94F + shooter.getRandom().nextFloat() * 0.12F);
		if (!quiet) Noise.make(world, at, reach * 0.4, shooter);
	}
}
