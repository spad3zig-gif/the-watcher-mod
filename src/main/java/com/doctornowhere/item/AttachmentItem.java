package com.doctornowhere.item;

import com.doctornowhere.network.Net;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.world.World;

/** Fits onto the gun in your other hand. */
public class AttachmentItem extends Item {
	public AttachmentItem(Settings settings) {
		super(settings);
	}

	@Override
	public ActionResult use(World world, PlayerEntity user, Hand hand) {
		if (!(user instanceof ServerPlayerEntity p)) return ActionResult.SUCCESS;
		ItemStack mine = user.getStackInHand(hand), gun = user.getStackInHand(hand == Hand.MAIN_HAND ? Hand.OFF_HAND : Hand.MAIN_HAND);
		String part = Registries.ITEM.getId(this).getPath();
		if (!(gun.getItem() instanceof GunItem) || Attach.has(gun, part)) {
			p.sendMessage(Text.literal(gun.getItem() instanceof GunItem ? "It already has one." : "Hold a gun in your other hand."), true);
			return ActionResult.FAIL;
		}
		Attach.fit(gun, part);
		mine.decrementUnlessCreative(1, p);
		Net.sound(p, "gun_empty", p.getEyePos(), 1F, 0.8F);
		p.sendMessage(Text.literal("Fitted."), true);
		return ActionResult.SUCCESS;
	}

	@Override
	@SuppressWarnings("deprecation")
	public void appendTooltip(ItemStack stack, TooltipContext context, net.minecraft.component.type.TooltipDisplayComponent display, java.util.function.Consumer<Text> text, net.minecraft.item.tooltip.TooltipType type) {
		text.accept(Text.literal(switch (Registries.ITEM.getId(this).getPath()) {
			case "scope" -> "Aim, and you look through it";
			case "red_dot" -> "A red dot instead of the sights, and straighter shots";
			case "ext_mag" -> "Fires faster, and loads faster";
			case "grip" -> "Less kick";
			case "gun_light" -> "Lights what you aim at";
			default -> "Monsters and soldiers do not hear you";
		}).formatted(Formatting.GRAY));
		text.accept(Text.literal("Use it with a gun in your other hand").formatted(Formatting.DARK_GRAY));
	}
}
