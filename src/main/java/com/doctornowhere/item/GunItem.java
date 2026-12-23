package com.doctornowhere.item;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.ForsakenEntity;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.network.Net;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Hitscan guns. Made for what is out there: they hit the creatures and the Forsaken hard, and anything else (players included)
 * no harder than a sword. Every shot costs ammunition and a moment to work the action.
 */
public class GunItem extends Item {
	public enum Kind {
		//            cooldown pellets spread  monster  forsaken other  range
		PISTOL("pistol", 9, 1, 0.012, 24F, 10F, 5F, 48),
		SHOTGUN("shotgun", 22, 7, 0.085, 7.5F, 3.2F, 1.6F, 22),
		RIFLE("rifle", 32, 1, 0.002, 60F, 18F, 9F, 96);

		public final String id;
		public final int cooldown, pellets, range;
		public final double spread;
		public final float monster, forsaken, other;

		Kind(String id, int cooldown, int pellets, double spread, float monster, float forsaken, float other, int range) {
			this.id = id;
			this.cooldown = cooldown;
			this.pellets = pellets;
			this.spread = spread;
			this.monster = monster;
			this.forsaken = forsaken;
			this.other = other;
			this.range = range;
		}

		public Item ammo() {
			return this == SHOTGUN ? ModItems.SHELLS : ModItems.ROUNDS;
		}

		public float damageTo(Entity e) {
			return e instanceof WatcherEntity ? monster : e instanceof ForsakenEntity || e instanceof com.doctornowhere.entity.CollectorEntity ? forsaken : other;
		}
	}

	public final Kind kind;

	public GunItem(Settings settings, Kind kind) {
		super(settings);
		this.kind = kind;
	}

	@Override
	public ActionResult use(World world, PlayerEntity user, Hand hand) {
		ItemStack stack = user.getStackInHand(hand);
		if (!(world instanceof ServerWorld sw)) return ActionResult.SUCCESS;
		if (!takeAmmo(user, kind)) {
			if (user instanceof ServerPlayerEntity p) Net.sound(p, "gun_empty", user.getEyePos(), 0.7F, 1F);
			user.getItemCooldownManager().set(stack, 8);
			return ActionResult.FAIL;
		}
		fire(sw, user, kind);
		user.getItemCooldownManager().set(stack, kind.cooldown);
		return ActionResult.SUCCESS;
	}

	public static boolean takeAmmo(PlayerEntity user, Kind kind) {
		if (user.isCreative()) return true;
		var inv = user.getInventory();
		for (int i = 0; i < inv.size(); i++) {
			ItemStack s = inv.getStack(i);
			if (s.isOf(kind.ammo())) {
				s.decrement(1);
				return true;
			}
		}
		return false;
	}

	/** @return how many things it hit */
	public static int fire(ServerWorld world, PlayerEntity shooter, Kind kind) {
		Vec3d eye = shooter.getEyePos();
		Vec3d look = shooter.getRotationVec(1F);
		boolean low = DnConfig.get().performance.lowEnd;
		Map<Entity, Float> dealt = new LinkedHashMap<>();
		for (int i = 0; i < kind.pellets; i++) {
			var r = shooter.getRandom();
			Vec3d dir = look.add(r.nextGaussian() * kind.spread, r.nextGaussian() * kind.spread, r.nextGaussian() * kind.spread).normalize();
			Vec3d end = eye.add(dir.multiply(kind.range));
			BlockHitResult block = world.raycast(new RaycastContext(eye, end, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, shooter));
			if (block.getType() != HitResult.Type.MISS) end = block.getPos();
			EntityHitResult hit = ProjectileUtil.raycast(shooter, eye, end, shooter.getBoundingBox().stretch(dir.multiply(eye.distanceTo(end))).expand(1.0),
					e -> e != shooter && !e.isSpectator() && e.canHit(), eye.squaredDistanceTo(end));
			Vec3d at = end;
			if (hit != null) {
				dealt.merge(hit.getEntity(), kind.damageTo(hit.getEntity()), Float::sum);
				at = hit.getPos();
			} else if (block.getType() == HitResult.Type.BLOCK) {
				world.spawnParticles(ParticleTypes.SMOKE, at.x, at.y, at.z, low ? 1 : 4, 0.05, 0.05, 0.05, 0.01);
			}
			if (i == 0 || !low) {
				double len = eye.distanceTo(at);
				for (double d = 3; d < len; d += low ? 4 : 2) {
					Vec3d p = eye.add(dir.multiply(d));
					world.spawnParticles(ParticleTypes.SMOKE, p.x, p.y - 0.1, p.z, 1, 0, 0, 0, 0);
				}
			}
		}
		Vec3d muzzle = eye.add(look.multiply(1.6)).add(0, -0.2, 0);
		world.spawnParticles(ParticleTypes.SMOKE, muzzle.x, muzzle.y, muzzle.z, low ? 1 : 3, 0.03, 0.03, 0.03, 0.01);
		for (ServerPlayerEntity o : world.getPlayers()) {
			if (o.squaredDistanceTo(shooter) < 96 * 96) Net.sound(o, "gun_" + kind.id, muzzle, kind == Kind.RIFLE ? 4F : 3F, 0.94F + shooter.getRandom().nextFloat() * 0.12F);
		}
		if (shooter instanceof ServerPlayerEntity p) Net.effect(p, "recoil_" + kind.id, 2);
		for (Map.Entry<Entity, Float> e : dealt.entrySet()) {
			Entity t = e.getKey();
			t.timeUntilRegen = 0;
			t.damage(world, world.getDamageSources().playerAttack(shooter), e.getValue());
			if (t instanceof LivingEntity l) l.takeKnockback(kind == Kind.SHOTGUN ? 0.5 : 0.2, -look.x, -look.z);
		}
		return dealt.size();
	}
}
