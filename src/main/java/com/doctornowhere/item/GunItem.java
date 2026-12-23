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
 * Hitscan guns, each with its own damage. They hit the creatures hardest, the armed factions hard, and other players least:
 * nothing here takes a healthy player down in one shot. Every shot costs ammunition and a moment to work the action.
 */
public class GunItem extends Item {
	public enum Kind {
		//               cooldown pellets spread monster faction other player range
		/** Quick and cheap: five shots for a Tenant. */
		PISTOL("pistol", 8, 1, 0.012, 32F, 12F, 7F, 6F, 48),
		/** Each pellet counts. All eight up close is 160; across a field it is almost nothing. */
		SHOTGUN("shotgun", 22, 8, 0.075, 20F, 6F, 3F, 2F, 22),
		/** Steady at any distance: three shots for a Tenant. */
		RIFLE("rifle", 18, 1, 0.004, 65F, 20F, 11F, 8F, 96),
		/** One shot for most of them, two for the biggest. Slow, dear, and only straight when you crouch to aim. */
		SNIPER("sniper", 55, 1, 0.045, 190F, 80F, 40F, 14F, 200);

		public final String id;
		public final int cooldown, pellets, range;
		public final double spread;
		/** Damage of one pellet to creatures, to Forsaken and Collectors, to anything else, and to other players. */
		public final float monster, faction, other, player;

		Kind(String id, int cooldown, int pellets, double spread, float monster, float faction, float other, float player, int range) {
			this.id = id;
			this.cooldown = cooldown;
			this.pellets = pellets;
			this.spread = spread;
			this.monster = monster;
			this.faction = faction;
			this.other = other;
			this.player = player;
			this.range = range;
		}

		public Item ammo() {
			return this == SHOTGUN ? ModItems.SHELLS : this == SNIPER ? ModItems.SNIPER_ROUNDS : ModItems.ROUNDS;
		}

		public float damageTo(Entity e) {
			if (e instanceof WatcherEntity) return monster;
			if (e instanceof ForsakenEntity || e instanceof com.doctornowhere.entity.CollectorEntity) return faction;
			return e instanceof PlayerEntity ? player : other;
		}
	}

	public final Kind kind;

	public GunItem(Settings settings, Kind kind) {
		super(settings);
		this.kind = kind;
	}

	/** The sniper's scope: crouch with it in hand. */
	public static boolean scoped(PlayerEntity p) {
		return p.isSneaking() && p.getMainHandStack().isOf(ModItems.SNIPER);
	}

	@Override
	@SuppressWarnings("deprecation")
	public void appendTooltip(ItemStack stack, TooltipContext context, net.minecraft.component.type.TooltipDisplayComponent display, java.util.function.Consumer<net.minecraft.text.Text> text, net.minecraft.item.tooltip.TooltipType type) {
		String per = kind.pellets > 1 ? kind.pellets + " x " : "";
		text.accept(net.minecraft.text.Text.literal("Monsters: " + per + (int) kind.monster + "   Raiders: " + per + (int) kind.faction).formatted(net.minecraft.util.Formatting.RED));
		text.accept(net.minecraft.text.Text.literal("Uses ").append(kind.ammo().getName()).formatted(net.minecraft.util.Formatting.GRAY));
		if (kind == Kind.SNIPER) text.accept(net.minecraft.text.Text.literal("Crouch to use the scope").formatted(net.minecraft.util.Formatting.GRAY));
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
		double spread = kind == Kind.SNIPER && scoped(shooter) ? 0 : kind.spread;
		Map<Entity, Float> dealt = new LinkedHashMap<>();
		for (int i = 0; i < kind.pellets; i++) {
			var r = shooter.getRandom();
			Vec3d dir = look.add(r.nextGaussian() * spread, r.nextGaussian() * spread, r.nextGaussian() * spread).normalize();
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
				for (double d = 3, step = Math.max(low ? 4 : 2, len / 24); d < len; d += step) {
					Vec3d p = eye.add(dir.multiply(d));
					world.spawnParticles(ParticleTypes.SMOKE, p.x, p.y - 0.1, p.z, 1, 0, 0, 0, 0);
				}
			}
		}
		Vec3d muzzle = eye.add(look.multiply(1.6)).add(0, -0.2, 0);
		world.spawnParticles(ParticleTypes.SMOKE, muzzle.x, muzzle.y, muzzle.z, low ? 1 : 3, 0.03, 0.03, 0.03, 0.01);
		for (ServerPlayerEntity o : world.getPlayers()) {
			if (o.squaredDistanceTo(shooter) < 128 * 128) Net.sound(o, "gun_" + kind.id, muzzle, kind == Kind.SNIPER ? 6F : kind == Kind.RIFLE ? 4F : 3F, 0.94F + shooter.getRandom().nextFloat() * 0.12F);
		}
		if (shooter instanceof ServerPlayerEntity p) Net.effect(p, "recoil_" + kind.id, 2);
		for (Map.Entry<Entity, Float> e : dealt.entrySet()) {
			Entity t = e.getKey();
			t.timeUntilRegen = 0;
			t.damage(world, world.getDamageSources().playerAttack(shooter), e.getValue());
			if (t instanceof LivingEntity l) l.takeKnockback(kind == Kind.SHOTGUN || kind == Kind.SNIPER ? 0.5 : 0.2, -look.x, -look.z);
		}
		return dealt.size();
	}
}
