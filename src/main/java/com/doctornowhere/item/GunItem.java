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
		/** Only straight when you look through the glass. */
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

		/** How it is loaded, how much goes in, how long that takes, and whether it goes on while the trigger is held. */
		public Loading.Way way() {
			return switch (this) {
				case PISTOL, WHISPER, SMG, RIFLE, MARKSMAN, MACHINE_GUN, SNIPER -> Loading.Way.MAGAZINE;
				case SHOTGUN, SAWN_OFF, REPEATER, GAS_LAUNCHER, STUNNER -> Loading.Way.ROUNDS;
				default -> Loading.Way.SINGLE;
			};
		}

		public Item magazine() {
			return switch (this) {
				case PISTOL, WHISPER -> ModItems.PISTOL_MAGAZINE;
				case SMG -> ModItems.SMG_MAGAZINE;
				case RIFLE, MARKSMAN -> ModItems.RIFLE_MAGAZINE;
				case MACHINE_GUN -> ModItems.BELT_BOX;
				case SNIPER -> ModItems.SNIPER_MAGAZINE;
				default -> null;
			};
		}

		public int holds() {
			return switch (this) {
				case PISTOL, WHISPER -> 12;
				case SMG -> 32;
				case RIFLE, MARKSMAN -> 20;
				case MACHINE_GUN -> 100;
				case SNIPER -> 5;
				case SHOTGUN, GAS_LAUNCHER -> 6;
				case REPEATER -> 8;
				case STUNNER -> 4;
				case SAWN_OFF -> 2;
				case FLAMETHROWER -> 120;
				default -> 1;
			};
		}

		public int reload() {
			return switch (this) {
				case PISTOL -> 34;
				case WHISPER, SMG -> 42;
				case RIFLE, MARKSMAN -> 48;
				case SNIPER -> 56;
				case MACHINE_GUN -> 96;
				case SHOTGUN, REPEATER -> 11;
				case STUNNER -> 12;
				case SAWN_OFF, GAS_LAUNCHER -> 15;
				case FLAMETHROWER, ROCKET_LAUNCHER -> 66;
				case HARPOON, LONG_GLASS -> 40;
				case FLARE_GUN, LANCE_GUN -> 32;
				default -> 24;
			};
		}

		public boolean automatic() {
			return this == SMG || this == MACHINE_GUN || this == FLAMETHROWER || this == WHISPER;
		}

		/** Ticks until the next shot. Those that hold only one take their time over the loading instead. */
		public int pause() {
			return way() == Loading.Way.SINGLE && this != FLAMETHROWER ? 6 : cooldown;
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

	private static net.minecraft.util.Identifier group(Kind k) {
		return com.doctornowhere.DoctorNowhereMod.id("fired_" + k.id);
	}

	private static final java.util.Map<Kind, ItemStack> ASK = new java.util.EnumMap<>(Kind.class);

	/** The time between two shots. It has a name of its own, because the game does not let anybody raise an item that has to rest. */
	public static void rest(PlayerEntity p, Kind k, int ticks) {
		p.getItemCooldownManager().set(group(k), ticks);
	}

	public static synchronized boolean resting(PlayerEntity p, Kind k) {
		ItemStack s = ASK.computeIfAbsent(k, x -> {
			ItemStack n = new ItemStack(net.minecraft.item.Items.STICK);
			n.set(net.minecraft.component.DataComponentTypes.USE_COOLDOWN, new net.minecraft.component.type.UseCooldownComponent(1F, java.util.Optional.of(group(x))));
			return n;
		});
		return p.getItemCooldownManager().isCoolingDown(s);
	}

	/** Somebody who looks along the barrel: the right button is down. */
	public static boolean aiming(PlayerEntity p) {
		return p.isUsingItem() && p.getActiveHand() == Hand.MAIN_HAND && p.getMainHandStack().getItem() instanceof GunItem;
	}

	public static boolean glass(ItemStack s) {
		return s.getItem() instanceof GunItem g && (g.kind.scoped() || Attach.has(s, "scope"));
	}

	/** Looking down a scope. */
	public static boolean scoped(PlayerEntity p) {
		return aiming(p) && glass(p.getMainHandStack());
	}

	@Override
	@SuppressWarnings("deprecation")
	public void appendTooltip(ItemStack stack, TooltipContext context, net.minecraft.component.type.TooltipDisplayComponent display, java.util.function.Consumer<Text> text, net.minecraft.item.tooltip.TooltipType type) {
		String per = kind.pellets > 1 ? kind.pellets + " x " : "";
		if (kind.monster > 0) text.accept(Text.literal("Monsters: " + per + (int) kind.monster + "   Chest: " + per + (int) (kind.body / 2) + " hearts").formatted(Formatting.RED));
		text.accept(Text.literal(Loading.in(stack) + " of " + kind.holds() + ". Takes ").append((kind.magazine() != null ? kind.magazine() : kind.ammo()).getName()).formatted(Formatting.GRAY));
		text.accept(Text.literal("Left button shoots, right button aims, R loads").formatted(Formatting.DARK_GRAY));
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

	/** The right button: the gun comes up to the eye, and stays there as long as it is held. */
	@Override
	public ActionResult use(World world, PlayerEntity user, Hand hand) {
		if (hand == Hand.OFF_HAND) return ActionResult.PASS;
		if (user instanceof ServerPlayerEntity p && (com.doctornowhere.survival.Survival.handsBusy(p) || Loading.busy(p))) return ActionResult.FAIL;
		user.setCurrentHand(hand);
		return ActionResult.CONSUME;
	}

	@Override
	public int getMaxUseTime(ItemStack stack, net.minecraft.entity.LivingEntity user) {
		return 72000;
	}

	@Override
	public net.minecraft.item.consume.UseAction getUseAction(ItemStack stack) {
		return net.minecraft.item.consume.UseAction.NONE;
	}

	/** The count changes with every shot. The gun does not leave the hand for that. */
	@Override
	public boolean allowComponentsUpdateAnimation(PlayerEntity player, Hand hand, ItemStack before, ItemStack after) {
		return false;
	}

	/** The left button. It arrives as the swing of a hand, and with a gun in it that means a finger on a trigger. */
	public static void trigger(ServerPlayerEntity p) {
		ItemStack stack = p.getMainHandStack();
		if (!(stack.getItem() instanceof GunItem g) || p.isSpectator() || !p.isAlive() || !(p.getEntityWorld() instanceof ServerWorld sw) || com.doctornowhere.survival.Survival.handsBusy(p) || resting(p, g.kind) || p.getItemCooldownManager().isCoolingDown(stack)) return;
		Kind kind = g.kind;
		if (Loading.busy(p) && !Loading.interrupt(p, kind, stack)) return;
		int in = Loading.in(stack), wear = Attach.wear(stack);
		boolean jam = wear > 160 && p.getRandom().nextInt(400) < wear - 160;
		if (jam || in <= 0 && !p.isCreative()) {
			Net.sound(p, "gun_empty", p.getEyePos(), 0.7F, jam ? 0.7F : 1F);
			if (jam) p.sendMessage(Text.literal("Jammed").formatted(Formatting.GOLD), true);
			rest(p, kind, jam ? 30 : 10);
			if (!jam) Loading.begin(p, false);
			return;
		}
		if (!p.isCreative()) {
			Loading.set(stack, in - 1);
			Attach.use(stack);
		}
		fire(sw, p, kind, stack);
		String by = kind == Kind.SHOTGUN || kind == Kind.REPEATER ? "pump" : kind == Kind.SNIPER ? "sniper" : null;
		if (by != null) com.doctornowhere.war.Roads.later(kind == Kind.SNIPER ? 9 : 4, () -> {
			if (!p.isRemoved() && p.isAlive()) Loading.click(p, by, 0.6F);
		});
		rest(p, kind, (int) Math.ceil(kind.pause() * (Attach.has(stack, "ext_mag") ? 0.75 : 1) * Skill.SHOOTING.less(p, 0.02) * (heavy(kind) && Squads.is(p, Job.GUNNER) ? 0.85 : 1)));
		if (kind.way() == Loading.Way.SINGLE && kind != Kind.FLAMETHROWER) com.doctornowhere.war.Roads.later(9, () -> { // it only holds one: the next goes in at once
			if (!p.isRemoved() && !p.isCreative() && p.getMainHandStack().getItem() == g && Loading.in(p.getMainHandStack()) == 0) Loading.begin(p, false);
		});
	}

	private static boolean heavy(Kind k) {
		return k == Kind.MACHINE_GUN || k == Kind.SMG || k == Kind.REPEATER;
	}

	/** One round for a gun that is bolted to something: loose ones first, then out of a box or a magazine. */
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
		for (int i = 0; i < inv.size(); i++) {
			ItemStack s = inv.getStack(i);
			if (!(s.getItem() instanceof MagazineItem m) || m.round() != kind.ammo() || MagazineItem.rounds(s) == 0 || s.getCount() > 1 && inv.getEmptySlot() < 0) continue;
			int n = MagazineItem.rounds(s);
			if (s.getCount() > 1) MagazineItem.give(user, s.split(s.getCount() - 1));
			inv.setStack(i, MagazineItem.with(m, n - 1));
			return true;
		}
		return false;
	}

	/** @return how many things it hit */
	public static int fire(ServerWorld world, PlayerEntity shooter, Kind kind) {
		return fire(world, shooter, kind, ItemStack.EMPTY);
	}

	public static int fire(ServerWorld world, PlayerEntity shooter, Kind kind, ItemStack gun) {
		Vec3d look = shooter.getRotationVec(1F);
		boolean aim = aiming(shooter);
		// from the hip it goes roughly where you want it; along the sights it goes where they point, and lying low helps as well
		double spread = glass(gun) ? aim ? 0 : kind.spread + 0.05 : kind.scatter() || kind.is(BURN) && kind.pellets > 1 ? kind.spread * (aim ? 0.85 : 1) : aim ? kind.spread * (Attach.has(gun, "red_dot") ? 0.35 : 0.55) : kind.spread + 0.028;
		if (shooter.isSneaking()) spread *= 0.75;
		if (shooter.isSprinting()) spread += 0.03;
		boolean steady = heavy(kind) && Squads.is(shooter, Job.GUNNER);
		spread *= Skill.SHOOTING.less(shooter, 0.04) * (steady ? 0.5 : 1);
		if (shooter instanceof ServerPlayerEntity p) spread += com.doctornowhere.survival.Survival.shake(p);
		int hit = Ballistics.shoot(world, shooter, shooter.getEyePos(), look, kind, spread, 1F, kind.is(SILENT) || Attach.has(gun, "suppressor"));
		if (shooter instanceof ServerPlayerEntity p) Net.effect(p, "recoil_" + kind.id, Attach.has(gun, "grip") || steady ? 1 : 2);
		return hit;
	}
}
