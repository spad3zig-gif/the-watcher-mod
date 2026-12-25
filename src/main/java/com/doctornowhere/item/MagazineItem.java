package com.doctornowhere.item;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.consume.UseAction;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.world.World;

import java.util.function.Supplier;

/** A magazine, with as many rounds in it as somebody has pressed into it. Hold it and use it to fill it from loose rounds. */
public class MagazineItem extends Item {
	public final int holds;
	private final Supplier<Item> round;

	public MagazineItem(Settings settings, int holds, Supplier<Item> round) {
		super(settings);
		this.holds = holds;
		this.round = round;
	}

	/** One that nobody has touched is full. */
	public static int rounds(ItemStack s) {
		if (!(s.getItem() instanceof MagazineItem m)) return 0;
		var n = Attach.data(s);
		return n.contains("r") ? Math.max(0, Math.min(m.holds, n.getInt("r", 0))) : m.holds;
	}

	public static ItemStack with(Item magazine, int rounds) {
		ItemStack s = new ItemStack(magazine);
		if (magazine instanceof MagazineItem m && rounds < m.holds) Attach.put(s, "r", Math.max(0, rounds));
		return s;
	}

	public Item round() {
		return round.get();
	}

	private static ItemStack loose(PlayerEntity p, Item round) {
		for (int i = 0; i < p.getInventory().size(); i++) if (p.getInventory().getStack(i).isOf(round)) return p.getInventory().getStack(i);
		return ItemStack.EMPTY;
	}

	@Override
	public ActionResult use(World world, PlayerEntity user, Hand hand) {
		ItemStack s = user.getStackInHand(hand);
		int have = rounds(s);
		if (user.isSneaking()) { // and out again
			if (have == 0) return ActionResult.PASS;
			if (world instanceof ServerWorld) {
				give(user, new ItemStack(round(), have * s.getCount()));
				ItemStack empty = with(this, 0);
				empty.setCount(s.getCount());
				user.setStackInHand(hand, empty);
				world.playSound(null, user.getX(), user.getY(), user.getZ(), SoundEvents.BLOCK_CHAIN_HIT, SoundCategory.PLAYERS, 0.35F, 1.6F);
			}
			return ActionResult.SUCCESS;
		}
		if (have >= holds) return ActionResult.PASS;
		if (loose(user, round()).isEmpty()) {
			if (world instanceof ServerWorld) user.sendMessage(Text.literal("No loose rounds for it.").formatted(Formatting.GRAY), true);
			return ActionResult.FAIL;
		}
		if (s.getCount() > 1 && world instanceof ServerWorld) { // one at a time
			ItemStack rest = s.split(s.getCount() - 1);
			give(user, rest);
		}
		user.setCurrentHand(hand);
		return ActionResult.CONSUME;
	}

	@Override
	public void usageTick(World world, LivingEntity user, ItemStack stack, int left) {
		if (!(world instanceof ServerWorld) || !(user instanceof PlayerEntity p) || (getMaxUseTime(stack, user) - left) % 4 != 3) return;
		int have = rounds(stack);
		ItemStack from = loose(p, round());
		if (have >= holds || from.isEmpty() || stack.getCount() > 1) {
			p.stopUsingItem();
			return;
		}
		from.decrement(1);
		p.setStackInHand(p.getActiveHand(), with(this, have + 1));
		world.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BLOCK_LEVER_CLICK, SoundCategory.PLAYERS, 0.25F, 1.7F + world.getRandom().nextFloat() * 0.2F);
	}

	static void give(PlayerEntity p, ItemStack s) {
		int max = Math.max(1, s.getMaxCount());
		while (!s.isEmpty()) {
			ItemStack one = s.split(max);
			if (!p.getInventory().insertStack(one) && !one.isEmpty()) p.dropItem(one, false);
		}
	}

	@Override
	public int getMaxUseTime(ItemStack stack, LivingEntity user) {
		return 72000;
	}

	@Override
	public UseAction getUseAction(ItemStack stack) {
		return UseAction.NONE;
	}

	@Override
	public boolean isItemBarVisible(ItemStack s) {
		return true;
	}

	@Override
	public int getItemBarStep(ItemStack s) {
		return Math.round(13F * rounds(s) / holds);
	}

	@Override
	public int getItemBarColor(ItemStack s) {
		return rounds(s) == 0 ? 0x802018 : 0xD8A848;
	}

	@Override
	@SuppressWarnings("deprecation")
	public void appendTooltip(ItemStack stack, TooltipContext context, net.minecraft.component.type.TooltipDisplayComponent display, java.util.function.Consumer<Text> text, net.minecraft.item.tooltip.TooltipType type) {
		int have = rounds(stack);
		text.accept(Text.literal(have == 0 ? "Empty. Holds " + holds : have + " of " + holds + " rounds").formatted(have == 0 ? Formatting.RED : Formatting.GRAY));
		if (have < holds) text.accept(Text.literal("Hold it and keep the right button down to fill it").formatted(Formatting.DARK_GRAY));
		if (have > 0) text.accept(Text.literal("Crouch and use it to take them out").formatted(Formatting.DARK_GRAY));
	}
}
