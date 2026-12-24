package com.doctornowhere.item;

import com.doctornowhere.entity.ModEntities;
import com.doctornowhere.entity.ShellEntity;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.VehicleEntity;
import com.doctornowhere.network.Net;
import com.doctornowhere.survival.Injuries;
import com.doctornowhere.survival.Life;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.Notes;
import com.doctornowhere.war.War;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.EquippableComponent;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.passive.WolfEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.item.consume.UseAction;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/** Small items that do something when used. */
public final class UseItems {
	private UseItems() {}

	/** Bandages, splints, painkillers, pliers. Takes a moment, on yourself or on somebody else. */
	public static class Medical extends Item {
		private final String kind;

		public Medical(Settings s, String kind) {
			super(s);
			this.kind = kind;
		}

		@Override
		public UseAction getUseAction(ItemStack stack) {
			return kind.equals("painkillers") ? UseAction.EAT : UseAction.BRUSH;
		}

		@Override
		public int getMaxUseTime(ItemStack stack, LivingEntity user) {
			return com.doctornowhere.mission.Skills.treat(user, kind.equals("splint") ? 60 : kind.equals("bandage") ? 36 : 28);
		}

		@Override
		public ActionResult use(World world, PlayerEntity user, Hand hand) {
			if (user instanceof ServerPlayerEntity p) {
				if (kind.equals("pliers")) return Injuries.pliers(p, p) ? ActionResult.CONSUME : ActionResult.FAIL;
				if (!Injuries.wants(p, kind)) {
					p.sendMessage(Text.literal("You do not need that."), true);
					return ActionResult.FAIL;
				}
			}
			user.setCurrentHand(hand);
			return ActionResult.CONSUME;
		}

		@Override
		public ItemStack finishUsing(ItemStack stack, World world, LivingEntity user) {
			if (user instanceof ServerPlayerEntity p && Injuries.treat(p, p, kind)) stack.decrementUnlessCreative(1, p);
			return stack;
		}

		@Override
		public ActionResult useOnEntity(ItemStack stack, PlayerEntity user, LivingEntity e, Hand hand) {
			if (!(user instanceof ServerPlayerEntity p)) return ActionResult.SUCCESS;
			if (e instanceof ServerPlayerEntity o) {
				if (kind.equals("pliers")) return Injuries.pliers(p, o) ? ActionResult.SUCCESS : ActionResult.FAIL;
				if (!Injuries.wants(o, kind) || !Injuries.treat(p, o, kind)) return ActionResult.FAIL;
				stack.decrementUnlessCreative(1, p);
				return ActionResult.SUCCESS;
			}
			if (e instanceof SoldierEntity s && s.stance() == SoldierEntity.DOWN && kind.equals("bandage")) {
				stack.decrementUnlessCreative(1, p);
				Life.saved(p, s);
				return ActionResult.SUCCESS;
			}
			return ActionResult.PASS;
		}
	}

	/** Opens something on the server's say-so. */
	public static class Command extends Item {
		private final String what;

		public Command(Settings s, String what) {
			super(s);
			this.what = what;
		}

		@Override
		public ActionResult use(World world, PlayerEntity user, Hand hand) {
			if (user instanceof ServerPlayerEntity p) Life.open(p, what);
			return ActionResult.SUCCESS;
		}
	}

	public static class GunParts extends Item {
		public GunParts(Settings s) {
			super(s);
		}

		@Override
		public ActionResult use(World world, PlayerEntity user, Hand hand) {
			ItemStack gun = user.getStackInHand(hand == Hand.MAIN_HAND ? Hand.OFF_HAND : Hand.MAIN_HAND);
			if (!(gun.getItem() instanceof GunItem) || Attach.wear(gun) < 20) return ActionResult.PASS;
			if (user instanceof ServerPlayerEntity p) {
				Attach.put(gun, "wear", 0);
				user.getStackInHand(hand).decrementUnlessCreative(1, p);
				p.sendMessage(Text.literal("Cleaned."), true);
			}
			return ActionResult.SUCCESS;
		}
	}

	/** Shows what is really there. Held up, it draws on its battery. */
	public static class Camcorder extends Item {
		public Camcorder(Settings s) {
			super(s);
		}

		@Override
		public ActionResult use(World world, PlayerEntity user, Hand hand) {
			if (!(user instanceof ServerPlayerEntity p)) return ActionResult.SUCCESS;
			ItemStack s = user.getStackInHand(hand);
			if (!Attach.data(s).contains("battery")) Attach.put(s, "battery", 180);
			boolean on = Attach.number(s, "on") == 0 && Attach.number(s, "battery") > 0;
			Attach.put(s, "on", on ? 1 : 0);
			Net.sound(p, "gun_empty", p.getEyePos(), 0.6F, on ? 1.6F : 1.2F);
			p.sendMessage(Text.literal(on ? "Recording. " + Attach.number(s, "battery") + " seconds left." : Attach.number(s, "battery") <= 0 ? "The battery is dead." : "Off."), true);
			return ActionResult.SUCCESS;
		}

		public static boolean on(PlayerEntity p) {
			for (Hand h : Hand.values()) {
				ItemStack s = p.getStackInHand(h);
				if (s.isOf(ModItems.CAMCORDER) && Attach.number(s, "on") == 1) return true;
			}
			return false;
		}
	}

	/** Sends whatever you type next to the friends who carry one. */
	public static class Walkie extends Item {
		public Walkie(Settings s) {
			super(s);
		}

		@Override
		public ActionResult use(World world, PlayerEntity user, Hand hand) {
			if (user instanceof ServerPlayerEntity p) Life.open(p, "walkie");
			return ActionResult.SUCCESS;
		}
	}

	public static class Paper extends Item {
		public Paper(Settings s) {
			super(s);
		}

		@Override
		public ActionResult use(World world, PlayerEntity user, Hand hand) {
			if (user instanceof ServerPlayerEntity p) Notes.read(p, user.getStackInHand(hand));
			return ActionResult.SUCCESS;
		}
	}

	/** Somebody else's clothes. Worn on the chest. */
	public static class Uniform extends Item {
		public Uniform(Settings s) {
			super(s.component(DataComponentTypes.EQUIPPABLE, EquippableComponent.builder(EquipmentSlot.CHEST).build()));
		}

		@Override
		@SuppressWarnings("deprecation")
		public void appendTooltip(ItemStack stack, TooltipContext context, net.minecraft.component.type.TooltipDisplayComponent display, java.util.function.Consumer<Text> text, net.minecraft.item.tooltip.TooltipType type) {
			Faction f = Faction.byId(Attach.text(stack, "faction"));
			text.accept(Text.literal(f == null ? "Plain clothes" : f.title).formatted(Formatting.GRAY));
			int b = Attach.number(stack, "blood");
			text.accept(Text.literal(b == 0 ? "Clean" : b < 3 ? "Some blood on it" : "Covered in blood. It fools nobody now.").formatted(b < 3 ? Formatting.DARK_GRAY : Formatting.RED));
			text.accept(Text.literal("Officers and anyone close may still notice").formatted(Formatting.DARK_GRAY));
		}
	}

	public static class Charge extends Item {
		public Charge(Settings s) {
			super(s);
		}

		@Override
		@SuppressWarnings("deprecation")
		public void appendTooltip(ItemStack stack, TooltipContext context, net.minecraft.component.type.TooltipDisplayComponent display, java.util.function.Consumer<Text> text, net.minecraft.item.tooltip.TooltipType type) {
			text.accept(Text.literal("Use it on a parked tank, then leave").formatted(Formatting.GRAY));
			text.accept(Text.literal("On rails: goes off under the first wheels").formatted(Formatting.GRAY));
			text.accept(Text.literal("Crouch on rails: with a wire, for you to set off").formatted(Formatting.GRAY));
		}

		@Override
		public ActionResult useOnBlock(ItemUsageContext c) {
			if (!c.getWorld().getBlockState(c.getBlockPos()).isOf(com.doctornowhere.block.ModBlocks.TRACK)) return super.useOnBlock(c);
			if (!(c.getPlayer() instanceof ServerPlayerEntity p)) return ActionResult.SUCCESS;
			if (!com.doctornowhere.rail.Rails.plant(p, c.getBlockPos(), p.isSneaking())) return ActionResult.FAIL;
			c.getStack().decrementUnlessCreative(1, p);
			return ActionResult.SUCCESS;
		}
	}

	/** A length of rail, and the sleepers for it. */
	public static class Rails extends Item {
		public Rails(Settings s) {
			super(s);
		}

		@Override
		@SuppressWarnings("deprecation")
		public void appendTooltip(ItemStack stack, TooltipContext context, net.minecraft.component.type.TooltipDisplayComponent display, java.util.function.Consumer<Text> text, net.minecraft.item.tooltip.TooltipType type) {
			text.accept(Text.literal("Use it at a gap in a railway line").formatted(Formatting.GRAY));
		}

		@Override
		public ActionResult useOnBlock(ItemUsageContext c) {
			if (!(c.getPlayer() instanceof ServerPlayerEntity p)) return ActionResult.SUCCESS;
			if (com.doctornowhere.rail.Rails.mend(p, c.getBlockPos())) c.getStack().decrementUnlessCreative(1, p);
			return ActionResult.SUCCESS;
		}
	}

	/** A wooden box with a handle. */
	public static class Exploder extends Item {
		public Exploder(Settings s) {
			super(s);
		}

		@Override
		public ActionResult use(net.minecraft.world.World world, net.minecraft.entity.player.PlayerEntity user, net.minecraft.util.Hand hand) {
			if (!(user instanceof ServerPlayerEntity p)) return ActionResult.SUCCESS;
			boolean any = com.doctornowhere.rail.Rails.push(p);
			p.getItemCooldownManager().set(p.getStackInHand(hand), 20);
			com.doctornowhere.network.Net.sound(p, "minecraft:block.lever.click", p.getEyePos(), 1F, 0.6F);
			if (!any) p.sendMessage(Text.literal("Nothing is wired to it, or you are too far away."), true);
			return ActionResult.SUCCESS;
		}
	}

	public static class Molotov extends Item {
		public Molotov(Settings s) {
			super(s);
		}

		@Override
		public ActionResult use(World world, PlayerEntity user, Hand hand) {
			if (world instanceof ServerWorld w) {
				ShellEntity.launch(w, user, user.getEyePos(), user.getRotationVec(1F).multiply(0.95).add(0, 0.18, 0), ShellEntity.Kind.MOLOTOV);
				user.getStackInHand(hand).decrementUnlessCreative(1, user);
				user.getItemCooldownManager().set(user.getStackInHand(hand), 20);
			}
			return ActionResult.SUCCESS;
		}
	}

	public static class Truck extends Item {
		public Truck(Settings s) {
			super(s);
		}

		@Override
		public ActionResult useOnBlock(ItemUsageContext c) {
			if (!(c.getWorld() instanceof ServerWorld w) || c.getPlayer() == null) return ActionResult.SUCCESS;
			Vec3d at = Vec3d.ofBottomCenter(c.getBlockPos().up());
			VehicleEntity v = VehicleEntity.spawn(w, at.add(0, 0.3, 0), VehicleEntity.Kind.TRUCK, Faction.FREE_CAMPS, c.getPlayer().getYaw());
			if (v == null) return ActionResult.FAIL;
			ItemStack s = c.getStack();
			v.fuel(Attach.data(s).contains("fuel") ? Attach.number(s, "fuel") : 1200);
			s.decrement(1);
			return ActionResult.SUCCESS;
		}
	}

	/** Brings a pup that has already decided about you. */
	public static class Whistle extends Item {
		public Whistle(Settings s) {
			super(s);
		}

		@Override
		public ActionResult use(World world, PlayerEntity user, Hand hand) {
			if (!(world instanceof ServerWorld w) || !(user instanceof ServerPlayerEntity p)) return ActionResult.SUCCESS;
			ItemStack s = user.getStackInHand(hand);
			var mine = w.getEntitiesByClass(WolfEntity.class, p.getBoundingBox().expand(160), d -> d.isOwner(p));
			if (!mine.isEmpty()) {
				for (WolfEntity d : mine) {
					d.setSitting(false);
					d.getNavigation().startMovingTo(p, 1.4);
				}
				Net.sound(p, "minecraft:item.goat_horn.sound.0", p.getEyePos(), 0.3F, 2F);
				return ActionResult.SUCCESS;
			}
			if (Attach.number(s, "used") == 1) {
				p.sendMessage(Text.literal("Nothing comes.").formatted(Formatting.GRAY, Formatting.ITALIC), true);
				return ActionResult.SUCCESS;
			}
			WolfEntity d = EntityType.WOLF.create(w, SpawnReason.EVENT);
			if (d == null) return ActionResult.FAIL;
			d.refreshPositionAndAngles(p.getX() + 2, p.getY(), p.getZ() + 2, 0, 0);
			d.setTamedBy(p);
			d.setPersistent();
			w.spawnEntity(d);
			Attach.put(s, "used", 1);
			p.sendMessage(Text.literal("It growls at what is really there, and ignores what is not."), true);
			return ActionResult.SUCCESS;
		}
	}

	/** For places that need to know the class is alive. */
	static boolean ready() {
		return ModEntities.SOLDIER != null && War.get() != null;
	}

	/** Still beating. Pushed under a floor in somebody else's town, it brings everything that wants it back. */
	public static class NestPiece extends Item {
		public NestPiece(Settings settings) {
			super(settings);
		}

		@Override
		public net.minecraft.util.ActionResult useOnBlock(net.minecraft.item.ItemUsageContext c) {
			if (!(c.getPlayer() instanceof net.minecraft.server.network.ServerPlayerEntity p) || com.doctornowhere.war.War.get() == null) return net.minecraft.util.ActionResult.SUCCESS;
			if (!com.doctornowhere.war.Wilds.hide(com.doctornowhere.war.War.get(), p, c.getBlockPos())) return net.minecraft.util.ActionResult.PASS;
			c.getStack().decrement(1);
			return net.minecraft.util.ActionResult.SUCCESS;
		}
	}
}
