package com.doctornowhere.item;

import com.doctornowhere.network.Net;
import com.doctornowhere.mission.Job;
import com.doctornowhere.mission.Skill;
import com.doctornowhere.mission.Squads;
import com.doctornowhere.war.Ballistics;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.EnumSet;
import java.util.Set;

import static com.doctornowhere.item.GunItem.Trait.*;

/**
 * Guns. Where a bullet lands decides what it does to a person (see {@link Ballistics}); monsters take the gun's full
 * weight. Every shot costs ammunition and a moment to work the action.
 */
public class GunItem extends Item {
	public enum Trait { SILENT, BURN, SLOW, PULL, STUN, GAS, ROCKET, FLARE, PIERCE, HEAVY_PIERCE }

	public enum Kind {
		//         cooldown pellets spread monster body range
		PISTOL("pistol", 8, 1, 0.012, 32, 22, 48),
		SHOTGUN("shotgun", 22, 8, 0.075, 20, 9, 26),
		RIFLE("rifle", 16, 1, 0.004, 65, 34, 110, PIERCE),
		/** Only straight when you crouch to aim. */
		SNIPER("sniper", 55, 1, 0.045, 190, 70, 220, HEAVY_PIERCE),
		SMG("smg", 3, 1, 0.035, 22, 20, 44),
		MACHINE_GUN("machine_gun", 3, 1, 0.03, 34, 30, 90, PIERCE),
		ROCKET_LAUNCHER("rocket_launcher", 70, 1, 0.004, 0, 0, 160, ROCKET),
		FLARE_GUN("flare_gun", 40, 1, 0.01, 0, 0, 60, FLARE),
		// one for each faction that has something nobody else sells
		SAWN_OFF("sawn_off", 14, 10, 0.13, 18, 8, 14),
		MARKSMAN("marksman", 11, 1, 0.002, 78, 40, 160, PIERCE),
		FLARE_RIFLE("flare_rifle", 20, 1, 0.006, 60, 26, 90, BURN),
		LONG_GLASS("long_glass", 40, 1, 0.03, 170, 64, 260, HEAVY_PIERCE),
		LANCE_GUN("lance_gun", 34, 3, 0.02, 60, 24, 20, HEAVY_PIERCE),
		SYRINGE_RIFLE("syringe_rifle", 24, 1, 0.004, 40, 10, 70, SLOW, SILENT),
		FLAMETHROWER("flamethrower", 3, 3, 0.10, 9, 3, 13, BURN),
		HARPOON("harpoon", 45, 1, 0.004, 120, 48, 40, PULL),
		REPEATER("repeater", 10, 1, 0.006, 50, 30, 90, PIERCE),
		GAS_LAUNCHER("gas_launcher", 50, 1, 0.01, 0, 0, 50, GAS),
		QUIET_BOW("quiet_bow", 18, 1, 0.006, 62, 32, 80, SILENT),
		WHISPER("whisper", 9, 1, 0.008, 36, 24, 50, SILENT),
		STUNNER("stunner", 26, 1, 0.008, 30, 12, 34, STUN);

		public final String id;
		public final int cooldown, pellets, range;
		public final double spread;
		/** Damage of one pellet to a monster, and to an unarmored chest. */
		public final float monster, body;
		public final Set<Trait> traits;

		Kind(String id, int cooldown, int pellets, double spread, float monster, float body, int range, Trait... traits) {
			this.id = id;
			this.cooldown = cooldown;
			this.pellets = pellets;
			this.spread = spread;
			this.monster = monster;
			this.body = body;
			this.range = range;
			this.traits = traits.length == 0 ? EnumSet.noneOf(Trait.class) : EnumSet.of(traits[0], traits);
		}

		public boolean is(Trait t) {
			return traits.contains(t);
		}

		public boolean scatter() {
			return this == SHOTGUN || this == SAWN_OFF;
		}

		public boolean scoped() {
			return this == SNIPER || this == LONG_GLASS || this == MARKSMAN;
		}

		public Item ammo() {
			return switch (this) {
				case SHOTGUN, SAWN_OFF, LANCE_GUN -> ModItems.SHELLS;
				case SNIPER, LONG_GLASS -> ModItems.SNIPER_ROUNDS;
				case ROCKET_LAUNCHER, GAS_LAUNCHER -> ModItems.ROCKETS;
				case FLARE_GUN, FLARE_RIFLE -> ModItems.FLARES;
				case FLAMETHROWER -> ModItems.FUEL;
				default -> ModItems.ROUNDS;
			};
		}

		public String sound() {
			return switch (this) {
				case PISTOL, STUNNER -> "gun_pistol";
				case SHOTGUN, SAWN_OFF, LANCE_GUN -> "gun_shotgun";
				case SNIPER, LONG_GLASS -> "gun_sniper";
				case SMG -> "gun_smg";
				case MACHINE_GUN -> "gun_mg";
				case ROCKET_LAUNCHER, GAS_LAUNCHER, HARPOON -> "gun_rocket";
				case FLARE_GUN, FLARE_RIFLE -> "gun_flare";
				case FLAMETHROWER -> "gun_flame";
				case SYRINGE_RIFLE, QUIET_BOW, WHISPER -> "gun_quiet";
				default -> "gun_rifle";
			};
		}

		/** @param e what was hit; people are worked out by where it landed */
		public float damageTo(Entity e) {
			return e instanceof com.doctornowhere.entity.WatcherEntity ? monster : body;
		}
	}

	public final Kind kind;

	public GunItem(Settings settings, Kind kind) {
		super(settings);
		this.kind = kind;
	}

	/** Looking down a scope: crouch with a rifle that has one. */
	public static boolean scoped(PlayerEntity p) {
		ItemStack s = p.getMainHandStack();
		return p.isSneaking() && s.getItem() instanceof GunItem g && (g.kind.scoped() || Attach.has(s, "scope"));
	}

	@Override
	@SuppressWarnings("deprecation")
	public void appendTooltip(ItemStack stack, TooltipContext context, net.minecraft.component.type.TooltipDisplayComponent display, java.util.function.Consumer<Text> text, net.minecraft.item.tooltip.TooltipType type) {
		String per = kind.pellets > 1 ? kind.pellets + " x " : "";
		if (kind.monster > 0) text.accept(Text.literal("Monsters: " + per + (int) kind.monster + "   Chest: " + per + (int) (kind.body / 2) + " hearts").formatted(Formatting.RED));
		text.accept(Text.literal("Uses ").append(kind.ammo().getName()).formatted(Formatting.GRAY));
		if (kind.scoped()) text.accept(Text.literal("Crouch to use the scope").formatted(Formatting.GRAY));
		String extra = switch (kind) {
			case FLARE_RIFLE, FLAMETHROWER -> "Sets things on fire";
			case SYRINGE_RIFLE -> "Slows whatever it hits";
			case HARPOON -> "Pulls whatever it hits towards you";
			case STUNNER -> "Stops a person for a few seconds";
			case GAS_LAUNCHER -> "Leaves a cloud of poison";
			case ROCKET_LAUNCHER -> "Stops tanks";
			case FLARE_GUN -> "Lights up the field";
			case QUIET_BOW, WHISPER -> "Makes no noise";
			default -> null;
		};
		if (extra != null) text.accept(Text.literal(extra).formatted(Formatting.GRAY));
		for (String a : Attach.list(stack)) text.accept(Text.literal("+ ").append(Text.translatable("item.doctor_nowhere." + a)).formatted(Formatting.DARK_GREEN));
		if (Attach.wear(stack) > 160) text.accept(Text.literal("Dirty. It may jam. Clean it with gun parts.").formatted(Formatting.GOLD));
	}

	@Override
	public ActionResult use(World world, PlayerEntity user, Hand hand) {
		ItemStack stack = user.getStackInHand(hand);
		if (hand == Hand.OFF_HAND && !(user.getMainHandStack().isEmpty())) return ActionResult.PASS;
		if (!(world instanceof ServerWorld sw)) return ActionResult.CONSUME;
		if (user instanceof ServerPlayerEntity p && com.doctornowhere.survival.Survival.handsBusy(p)) return ActionResult.FAIL;
		int wear = Attach.wear(stack);
		boolean jam = wear > 160 && user.getRandom().nextInt(400) < wear - 160;
		if (jam || !takeAmmo(user, kind)) {
			if (user instanceof ServerPlayerEntity p) {
				Net.sound(p, "gun_empty", user.getEyePos(), 0.7F, jam ? 0.7F : 1F);
				if (jam) p.sendMessage(Text.literal("Jammed").formatted(Formatting.GOLD), true);
			}
			user.getItemCooldownManager().set(stack, jam ? 30 : 8);
			return ActionResult.FAIL;
		}
		if (!user.isCreative()) Attach.use(stack);
		fire(sw, user, kind, stack);
		user.getItemCooldownManager().set(stack, (int) Math.ceil(kind.cooldown * (Attach.has(stack, "ext_mag") ? 0.75 : 1) * Skill.SHOOTING.less(user, 0.02) * (heavy(kind) && Squads.is(user, Job.GUNNER) ? 0.8 : 1)));
		return ActionResult.CONSUME;
	}

	private static boolean heavy(Kind k) {
		return k == Kind.MACHINE_GUN || k == Kind.SMG || k == Kind.REPEATER;
	}

	public static boolean takeAmmo(PlayerEntity user, Kind kind) {
		if (user.isCreative()) return true;
		var inv = user.getInventory();
		for (int i = 0; i < inv.size(); i++) {
			ItemStack s = inv.getStack(i);
			if (s.isOf(kind.ammo())) {
				if (kind != Kind.FLAMETHROWER || user.getRandom().nextInt(12) == 0) s.decrement(1);
				return true;
			}
		}
		return false;
	}

	/** @return how many things it hit */
	public static int fire(ServerWorld world, PlayerEntity shooter, Kind kind) {
		return fire(world, shooter, kind, ItemStack.EMPTY);
	}

	public static int fire(ServerWorld world, PlayerEntity shooter, Kind kind, ItemStack gun) {
		Vec3d look = shooter.getRotationVec(1F);
		double spread = kind.scoped() || Attach.has(gun, "scope") ? (shooter.isSneaking() ? 0 : kind.spread) : kind.spread * (Attach.has(gun, "red_dot") ? 0.6 : 1);
		boolean steady = heavy(kind) && Squads.is(shooter, Job.GUNNER);
		spread *= Skill.SHOOTING.less(shooter, 0.04) * (steady ? 0.5 : 1);
		if (shooter instanceof ServerPlayerEntity p) spread += com.doctornowhere.survival.Survival.shake(p);
		int hit = Ballistics.shoot(world, shooter, shooter.getEyePos(), look, kind, spread, 1F, kind.is(SILENT) || Attach.has(gun, "suppressor"));
		if (shooter instanceof ServerPlayerEntity p) Net.effect(p, "recoil_" + kind.id, Attach.has(gun, "grip") || steady ? 1 : 2);
		return hit;
	}
}
