package com.watcherbattles;

import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.network.Net;
import com.doctornowhere.survival.Injuries;
import com.doctornowhere.survival.Survival;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarSave;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ConsumableComponent;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.consume.UseAction;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The surgeon's bag: everything a bandage cannot do. It is an ordinary item with a different face, so that players do not need
 * this mod themselves.
 */
public final class Kit {
	private static final String MARK = "watcher_surgeon";
	private static final float SECONDS = 6;
	private static final Identifier FIRST = BattlesMod.id("first");

	/** Working on somebody else. */
	private static final class Work {
		Entity on;
		int ticks;
	}

	private static final Map<ServerPlayerEntity, Work> WORK = new HashMap<>();

	private Kit() {}

	public static ItemStack stack(int n) {
		ItemStack s = new ItemStack(Items.PAPER, n);
		NbtCompound mark = new NbtCompound();
		mark.putBoolean(MARK, true);
		s.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(mark));
		s.set(DataComponentTypes.ITEM_NAME, Text.literal("Surgeon's Bag"));
		s.set(DataComponentTypes.ITEM_MODEL, Identifier.ofVanilla("red_bundle"));
		s.set(DataComponentTypes.MAX_STACK_SIZE, 4);
		s.set(DataComponentTypes.LORE, new LoreComponent(List.of(Text.literal("Bullets, broken bones, deep wounds: all of it.").styled(t -> t.withColor(Formatting.GRAY).withItalic(false)),
				Text.literal("Hold to use, or use it on somebody else.").styled(t -> t.withColor(Formatting.DARK_GRAY).withItalic(false)))));
		s.set(DataComponentTypes.CONSUMABLE, ConsumableComponent.builder().consumeSeconds(SECONDS).useAction(UseAction.BRUSH).sound(SoundEvents.ITEM_ARMOR_EQUIP_LEATHER).consumeParticles(false).build());
		return s;
	}

	public static boolean is(ItemStack s) {
		NbtComponent c = s.get(DataComponentTypes.CUSTOM_DATA);
		return s.isOf(Items.PAPER) && c != null && c.copyNbt().getBoolean(MARK, false);
	}

	static void register() {
		UseItemCallback.EVENT.register((player, world, hand) -> {
			if (!(player instanceof ServerPlayerEntity p) || !is(p.getStackInHand(hand)) || needs(p)) return ActionResult.PASS;
			p.sendMessage(Text.literal("There is nothing wrong with you that needs this."), true);
			return ActionResult.FAIL;
		});
		UseEntityCallback.EVENT.addPhaseOrdering(FIRST, Event.DEFAULT_PHASE); // before The Watcher takes the click for something else
		UseEntityCallback.EVENT.register(FIRST, (player, world, hand, entity, hit) -> {
			if (!(player instanceof ServerPlayerEntity p) || !is(p.getStackInHand(hand)) || Survival.isDown(p) || !wants(entity)) return ActionResult.PASS;
			Work w = WORK.get(p);
			if (w == null || w.on != entity) {
				w = new Work();
				w.on = entity;
				WORK.put(p, w);
			}
			return ActionResult.SUCCESS;
		});
	}

	private static boolean wants(Entity e) {
		return e instanceof ServerPlayerEntity o ? Survival.isDown(o) || needs(o) : e instanceof SoldierEntity s && s.stance() == SoldierEntity.DOWN;
	}

	/** Whether there is anything a surgeon would call an injury. */
	public static boolean needs(ServerPlayerEntity p) {
		if (War.get() == null) return false;
		WarSave.Person w = War.get().person(p);
		return w.deepWound || w.brokenLeg || w.brokenArm || w.ribs || w.bullets > 0 || w.concussion > 0 || w.bleeding;
	}

	/** Everything that bandages and splints only put off. */
	public static void treat(ServerPlayerEntity p) {
		if (Survival.isDown(p)) Survival.up(p);
		Injuries.clear(p);
		p.setHealth(Math.max(p.getHealth(), p.getMaxHealth() * 0.6F));
		p.sendMessage(Text.literal("The bullets are out, the bones are set. You will walk away from this."), true);
	}

	/** They have held it for as long as it takes. */
	public static ItemStack used(ItemStack s, ServerPlayerEntity p) {
		treat(p);
		s.decrementUnlessCreative(1, p);
		return s;
	}

	static void tick(MinecraftServer server) {
		if (WORK.isEmpty()) return;
		WORK.entrySet().removeIf(x -> {
			ServerPlayerEntity p = x.getKey();
			Work w = x.getValue();
			Hand hand = is(p.getMainHandStack()) ? Hand.MAIN_HAND : is(p.getOffHandStack()) ? Hand.OFF_HAND : null;
			if (hand == null || p.isRemoved() || !p.isAlive() || Survival.isDown(p) || !w.on.isAlive() || w.on.isRemoved() || w.on.squaredDistanceTo(p) > 9 || !wants(w.on)) return true;
			if (w.ticks++ % 8 == 0) {
				p.swingHand(hand, true);
				int n = w.ticks * 10 / 80;
				p.sendMessage(Text.literal("Working: " + "|".repeat(Math.min(10, n)) + ".".repeat(Math.max(0, 10 - n))), true);
				if (w.on instanceof ServerPlayerEntity o) Net.sound(o, "minecraft:item.armor.equip_leather", o.getEyePos(), 0.8F, 0.8F);
			}
			if (w.ticks < 80) return false;
			if (w.on instanceof ServerPlayerEntity o) treat(o);
			else if (w.on instanceof SoldierEntity s) s.patch();
			p.getStackInHand(hand).decrementUnlessCreative(1, p);
			return true;
		});
	}

	static void clear() {
		WORK.clear();
	}
}
