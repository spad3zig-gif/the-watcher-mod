package com.doctornowhere.war;

import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.item.Attach;
import com.doctornowhere.item.GunItem;
import com.doctornowhere.item.ModItems;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.math.random.Random;
import net.minecraft.village.TradeOffer;
import net.minecraft.village.TradeOfferList;
import net.minecraft.village.TradedItem;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** What is in the chests, in the pockets and on the counters. */
public final class Loot {
	public enum Kind { SHOP, CLINIC, BARRACKS, ARMORY, HOUSE, WORKSHOP, OFFICE, VAULT, WRECK, CONVOY, CRASH, TUNNEL, BUNKER, MARKET, NEST }

	private Loot() {}

	private static void add(List<ItemStack> l, java.util.Random r, int percent, Item i, int min, int max) {
		int roll = r.nextInt(100), n = min + r.nextInt(max - min + 1);
		if (roll < percent) l.add(new ItemStack(i, n));
	}

	private static void gun(List<ItemStack> l, java.util.Random r, int percent, GunItem.Kind... kinds) {
		int roll = r.nextInt(100);
		GunItem.Kind k = kinds[r.nextInt(kinds.length)];
		if (roll < percent) l.add(new ItemStack(ModItems.gun(k)));
	}

	private static void note(List<ItemStack> l, java.util.Random r, int percent) {
		int roll = r.nextInt(100), n = r.nextInt(Notes.COUNT);
		if (roll < percent) l.add(Notes.item(n));
	}

	public static List<ItemStack> town(Kind k, java.util.Random r) {
		List<ItemStack> l = new ArrayList<>();
		switch (k) {
			case SHOP -> {
				add(l, r, 80, Items.BREAD, 2, 6);
				add(l, r, 60, ModItems.ROUNDS, 6, 20);
				clip(l, r, 45);
				add(l, r, 40, ModItems.BANDAGE, 1, 3);
				add(l, r, 50, Items.EMERALD, 1, 6);
			}
			case CLINIC -> {
				add(l, r, 100, ModItems.BANDAGE, 2, 5);
				add(l, r, 70, ModItems.SPLINT, 1, 2);
				add(l, r, 60, ModItems.PAINKILLERS, 1, 3);
				add(l, r, 25, ModItems.PLIERS, 1, 1);
			}
			case BARRACKS -> {
				add(l, r, 100, ModItems.ROUNDS, 12, 32);
				clip(l, r, 75);
				add(l, r, 60, ModItems.SHELLS, 4, 12);
				add(l, r, 45, ModItems.GUN_PARTS, 1, 3);
				add(l, r, 35, ModItems.KEVLAR_FIBER, 1, 3);
				add(l, r, 25, ModItems.CHARGE, 1, 1);
				gun(l, r, 25, GunItem.Kind.PISTOL, GunItem.Kind.SMG);
			}
			case ARMORY -> {
				add(l, r, 100, ModItems.KEVLAR_FIBER, 3, 7);
				add(l, r, 85, ModItems.CERAMIC_PLATE, 1, 4);
				add(l, r, 70, ModItems.GUN_PARTS, 2, 6);
				add(l, r, 60, ModItems.ROUNDS, 24, 48);
				clip(l, r, 45);
				add(l, r, 40, ModItems.ROCKETS, 1, 3);
				gun(l, r, 60, GunItem.Kind.RIFLE, GunItem.Kind.SMG, GunItem.Kind.SHOTGUN, GunItem.Kind.MACHINE_GUN);
				int a = r.nextInt(Attach.KINDS.size() * 2);
				if (a < Attach.KINDS.size()) l.add(new ItemStack(ModItems.attachment(Attach.KINDS.get(a))));
			}
			case HOUSE -> {
				add(l, r, 70, Items.BREAD, 1, 4);
				add(l, r, 30, Items.EMERALD, 1, 3);
				add(l, r, 25, ModItems.SCRAP_METAL, 1, 4);
				add(l, r, 15, ModItems.BANDAGE, 1, 1);
				note(l, r, 12);
			}
			case WORKSHOP -> {
				add(l, r, 100, ModItems.SCRAP_METAL, 4, 12);
				add(l, r, 55, ModItems.GUN_PARTS, 1, 4);
				add(l, r, 40, ModItems.FUEL, 1, 3);
				add(l, r, 40, Items.IRON_INGOT, 2, 6);
				add(l, r, 20, ModItems.PLIERS, 1, 1);
			}
			case OFFICE -> {
				add(l, r, 100, Items.PAPER, 2, 6);
				add(l, r, 60, Items.EMERALD, 4, 12);
				l.add(plans());
				note(l, r, 60);
			}
			case VAULT -> {
				add(l, r, 100, ModItems.COMPOSITE_CORE, 1, 1);
				add(l, r, 100, ModItems.CERAMIC_PLATE, 3, 6);
				add(l, r, 80, Items.EMERALD, 10, 30);
				add(l, r, 60, Items.DIAMOND, 1, 4);
				gun(l, r, 70, GunItem.Kind.SNIPER, GunItem.Kind.MACHINE_GUN, GunItem.Kind.ROCKET_LAUNCHER);
				note(l, r, 50);
			}
			case WRECK -> {
				add(l, r, 100, ModItems.SCRAP_METAL, 2, 7);
				add(l, r, 40, ModItems.FUEL, 1, 1);
				add(l, r, 30, ModItems.ROUNDS, 4, 12);
				clip(l, r, 22);
				add(l, r, 20, ModItems.BANDAGE, 1, 2);
				note(l, r, 14);
			}
			case CONVOY -> {
				add(l, r, 100, ModItems.ROUNDS, 32, 64);
				clip(l, r, 75);
				add(l, r, 100, Items.BREAD, 8, 16);
				add(l, r, 70, ModItems.KEVLAR_FIBER, 2, 6);
				add(l, r, 60, ModItems.PAINKILLERS, 1, 3);
				add(l, r, 50, ModItems.CERAMIC_PLATE, 1, 2);
				add(l, r, 40, ModItems.FUEL, 2, 4);
			}
			case CRASH -> {
				add(l, r, 100, ModItems.CERAMIC_PLATE, 2, 5);
				add(l, r, 80, ModItems.ROCKETS, 1, 4);
				add(l, r, 45, ModItems.COMPOSITE_CORE, 1, 1);
				add(l, r, 100, ModItems.SCRAP_METAL, 6, 14);
				gun(l, r, 80, GunItem.Kind.SNIPER, GunItem.Kind.ROCKET_LAUNCHER, GunItem.Kind.MACHINE_GUN, GunItem.Kind.MARKSMAN);
			}
			case TUNNEL, BUNKER -> {
				add(l, r, 100, ModItems.ROUNDS, 8, 30);
				clip(l, r, 75);
				add(l, r, 70, Items.BREAD, 2, 8);
				add(l, r, 60, ModItems.KEVLAR_FIBER, 2, 5);
				add(l, r, 40, ModItems.CERAMIC_PLATE, 1, 2);
				add(l, r, 30, ModItems.RADIO, 1, 1);
				add(l, r, 50, ModItems.FLARES, 2, 6);
				note(l, r, 55);
			}
			case MARKET -> add(l, r, 100, ModItems.COMPOSITE_CORE, 1, 1);
			case NEST -> {
				add(l, r, 100, Items.BONE, 3, 9);
				add(l, r, 60, ModItems.KEVLAR_FIBER, 1, 4);
				add(l, r, 40, Items.DIAMOND, 1, 3);
				note(l, r, 70);
			}
		}
		return l;
	}

	/** Papers from an official's desk: worth a lot to the people they are about to be used on. */
	public static ItemStack plans() {
		ItemStack s = new ItemStack(ModItems.NOTE);
		Attach.put(s, "kind", "plans");
		s.set(net.minecraft.component.DataComponentTypes.CUSTOM_NAME, net.minecraft.text.Text.literal("Battle plans").styled(x -> x.withItalic(false)));
		return s;
	}

	/** @param used somebody has been shooting with it */
	public static ItemStack magazine(java.util.Random r, net.minecraft.item.Item kind, boolean used) {
		int of = ((com.doctornowhere.item.MagazineItem) kind).holds;
		return com.doctornowhere.item.MagazineItem.with(kind, used ? 1 + r.nextInt(of) : of);
	}

	/** One of the more common ones, for a chest that has loose rounds in it as well. */
	private static void clip(List<ItemStack> l, java.util.Random r, int chance) {
		if (r.nextInt(100) >= chance) return;
		int k = r.nextInt(10);
		l.add(magazine(r, k < 4 ? ModItems.PISTOL_MAGAZINE : k < 7 ? ModItems.RIFLE_MAGAZINE : k < 9 ? ModItems.SMG_MAGAZINE : r.nextBoolean() ? ModItems.SNIPER_MAGAZINE : ModItems.BELT_BOX, r.nextInt(3) > 0));
	}

	public static List<ItemStack> pockets(SoldierEntity s, Random random) {
		List<ItemStack> l = new ArrayList<>();
		java.util.Random r = new java.util.Random(random.nextLong());
		if (!s.role().fights) {
			add(l, r, 40, Items.EMERALD, 1, 3);
			add(l, r, 30, Items.BREAD, 1, 2);
			return l;
		}
		if (s.gun != null && s.gun.magazine() != null) { // what was in the pouches, some of it half empty
			if (r.nextInt(100) < 62) l.add(magazine(r, s.gun.magazine(), true));
			if (r.nextInt(100) < 18) l.add(magazine(r, s.gun.magazine(), false));
			add(l, r, 24, s.gun.ammo(), 2, s.gun.ammo() == ModItems.ROUNDS ? 8 : 2);
		} else if (s.gun != null) add(l, r, 70, s.gun.ammo(), 2, 3);
		add(l, r, 45, ModItems.SCRAP_METAL, 1, 3);
		add(l, r, 20, ModItems.GUN_PARTS, 1, 1);
		add(l, r, s.role() == SoldierEntity.Role.MEDIC ? 100 : 14, ModItems.BANDAGE, 1, 2);
		add(l, r, s.role().armor > 0.4F ? 22 : 4, ModItems.KEVLAR_FIBER, 1, 2);
		add(l, r, s.role() == SoldierEntity.Role.ELITE || s.role() == SoldierEntity.Role.OFFICER ? 14 : 0, ModItems.CERAMIC_PLATE, 1, 1);
		if (s.role() == SoldierEntity.Role.OFFICER) {
			if (r.nextInt(5) == 0) l.add(plans());
			if (r.nextInt(10) == 0) l.add(com.doctornowhere.mission.Armories.key());
			add(l, r, 25, ModItems.RADIO, 1, 1);
			note(l, r, 12);
		}
		if (s.gun != null && r.nextInt(100) < 9 && s.gun != GunItem.Kind.STUNNER) l.add(new ItemStack(ModItems.gun(s.gun)));
		return l;
	}

	// ---------------------------------------------------------------- shops

	private static void sell(TradeOfferList o, int emeralds, ItemStack what, int uses) {
		o.add(new TradeOffer(new TradedItem(Items.EMERALD, Math.min(64, Math.max(1, emeralds))), Optional.empty(), what, uses, 1, 0.05F));
	}

	private static void sell(TradeOfferList o, int emeralds, Item also, int n, ItemStack what, int uses) {
		o.add(new TradeOffer(new TradedItem(Items.EMERALD, Math.min(64, Math.max(1, emeralds))), Optional.of(new TradedItem(also, n)), what, uses, 1, 0.05F));
	}

	private static void buy(TradeOfferList o, Item what, int n, int emeralds) {
		o.add(new TradeOffer(new TradedItem(what, n), Optional.empty(), new ItemStack(Items.EMERALD, emeralds), 12, 1, 0.05F));
	}

	public static TradeOfferList offers(SoldierEntity s, Random random) {
		TradeOfferList o = new TradeOfferList();
		Faction f = s.faction();
		War war = War.get();
		WarMap.Site site = war == null ? null : war.map.byId(s.site);
		double dear = 1;
		if (site != null) dear = 1 + (100 - war.town(site).supply) / 100 * 1.6 + (war.winter() ? 0.6 : 0);
		int size = site == null ? 0 : site.size().ordinal();
		java.util.Random r = new java.util.Random(random.nextLong());
		double bread = dear * com.doctornowhere.campaign.Supply.dear(site, true); // and what the town has in its cellars just now
		dear *= com.doctornowhere.campaign.Supply.dear(site, false);
		int food = (int) Math.max(1, Math.round(2 * bread));
		if (s.site == -2) { // the black market: stolen, and dear
			sell(o, 40, Items.DIAMOND, 3, new ItemStack(ModItems.COMPOSITE_CORE), 1);
			sell(o, 24, new ItemStack(ModItems.CERAMIC_PLATE, 2), 2);
			GunItem.Kind[] odd = {GunItem.Kind.STUNNER, GunItem.Kind.HARPOON, GunItem.Kind.LANCE_GUN, GunItem.Kind.LONG_GLASS, GunItem.Kind.SAWN_OFF, GunItem.Kind.SYRINGE_RIFLE};
			sell(o, 38, new ItemStack(ModItems.gun(odd[r.nextInt(odd.length)])), 1);
			ItemStack u = new ItemStack(ModItems.UNIFORM);
			Attach.put(u, "faction", Faction.ALL[r.nextInt(15)].id);
			sell(o, 12, u, 1);
			sell(o, 9, Notes.item(r.nextInt(Notes.COUNT)), 1);
			sell(o, 6, new ItemStack(ModItems.CHARGE), 3);
			buy(o, ModItems.NEST_PIECE, 1, 40);
			buy(o, ModItems.UNIFORM, 1, 6);
			return o;
		}
		sell(o, food, new ItemStack(Items.BREAD, 6), 12);
		sell(o, (int) Math.ceil(4 * dear), new ItemStack(ModItems.ROUNDS, f == Faction.NINTH_DIVISION ? 32 : 16), 12);
		sell(o, (int) Math.ceil(4 * dear), new ItemStack(ModItems.PISTOL_MAGAZINE), 6);
		if (size > 0) sell(o, (int) Math.ceil(6 * dear), new ItemStack(r.nextBoolean() ? ModItems.RIFLE_MAGAZINE : ModItems.SMG_MAGAZINE), 6);
		if (size > 1) {
			sell(o, (int) Math.ceil(9 * dear), new ItemStack(ModItems.SNIPER_MAGAZINE), 3);
			sell(o, (int) Math.ceil(16 * dear), new ItemStack(ModItems.BELT_BOX), 3);
		}
		sell(o, (int) Math.ceil(5 * dear), new ItemStack(ModItems.SHELLS, 8), 10);
		sell(o, (int) Math.ceil(3 * dear), new ItemStack(ModItems.BANDAGE, 2), 10);
		sell(o, 12, new ItemStack(ModItems.PISTOL), 2);
		if (size > 0 || r.nextBoolean()) sell(o, 20, Items.IRON_INGOT, 4, new ItemStack(ModItems.SHOTGUN), 1);
		if (size > 0) {
			sell(o, 26, ModItems.GUN_PARTS, 2, new ItemStack(ModItems.RIFLE), 1);
			sell(o, 24, ModItems.GUN_PARTS, 2, new ItemStack(ModItems.gun(GunItem.Kind.SMG)), 1);
			sell(o, 8, new ItemStack(ModItems.KEVLAR_FIBER, 2), 4);
			sell(o, 14, new ItemStack(ModItems.RADIO), 2);
		}
		if (size > 1) {
			sell(o, 44, ModItems.GUN_PARTS, 5, new ItemStack(ModItems.gun(GunItem.Kind.MACHINE_GUN)), 1);
			sell(o, 48, ModItems.GUN_PARTS, 5, new ItemStack(ModItems.SNIPER), 1);
			sell(o, 50, ModItems.GUN_PARTS, 6, new ItemStack(ModItems.gun(GunItem.Kind.ROCKET_LAUNCHER)), 1);
			sell(o, 10, new ItemStack(ModItems.ROCKETS, 2), 4);
			sell(o, 6, new ItemStack(ModItems.SNIPER_ROUNDS, 4), 6);
			sell(o, 16, new ItemStack(ModItems.CERAMIC_PLATE), 3);
		}
		special(o, f, r);
		buy(o, ModItems.SCRAP_METAL, 8, 1);
		buy(o, Items.IRON_INGOT, 5, 2);
		buy(o, Items.GUNPOWDER, 6, 1);
		buy(o, Items.ROTTEN_FLESH, 20, 1);
		if (site != null && war.town(site).supply < 55) { // a town under siege pays
			buy(o, Items.BREAD, 4, 4);
			buy(o, ModItems.PAINKILLERS, 1, 5);
			buy(o, ModItems.ROUNDS, 16, 6);
		}
		return o;
	}

	/** What nobody else will sell you. */
	private static void special(TradeOfferList o, Faction f, java.util.Random r) {
		switch (f) {
			case FREE_CAMPS -> {
				sell(o, 16, new ItemStack(ModItems.gun(GunItem.Kind.SAWN_OFF)), 1);
				sell(o, 3, new ItemStack(ModItems.MOLOTOV, 2), 6);
			}
			case NINTH_DIVISION -> {
				sell(o, 38, ModItems.GUN_PARTS, 4, new ItemStack(ModItems.gun(GunItem.Kind.MARKSMAN)), 1);
				sell(o, 12, new ItemStack(ModItems.ROUNDS, 64), 8);
				sell(o, 9, new ItemStack(ModItems.CHARGE), 4);
			}
			case LANTERN_GUARD -> {
				sell(o, 30, new ItemStack(ModItems.gun(GunItem.Kind.FLARE_RIFLE)), 1);
				sell(o, 14, new ItemStack(ModItems.gun(GunItem.Kind.FLARE_GUN)), 2);
				sell(o, 3, new ItemStack(ModItems.FLARES, 6), 10);
				sell(o, 10, Items.IRON_INGOT, 6, new ItemStack(com.doctornowhere.block.ModBlocks.GENERATOR), 2);
				sell(o, 6, new ItemStack(com.doctornowhere.block.ModBlocks.FLOODLIGHT, 2), 4);
			}
			case SALT_REPUBLIC -> {
				sell(o, 46, ModItems.GUN_PARTS, 5, new ItemStack(ModItems.gun(GunItem.Kind.LONG_GLASS)), 1);
				sell(o, 12, new ItemStack(ModItems.attachment("scope")), 2);
				sell(o, 7, new ItemStack(ModItems.attachment("red_dot")), 2);
			}
			case HOLLOW_CROWN -> {
				sell(o, 36, new ItemStack(ModItems.gun(GunItem.Kind.LANCE_GUN)), 1);
				sell(o, 40, ModItems.CERAMIC_PLATE, 2, new ItemStack(ModItems.ARMOR[2][1]), 1);
				sell(o, 26, ModItems.CERAMIC_PLATE, 1, new ItemStack(ModItems.ARMOR[2][0]), 1);
			}
			case VESPER_INSTITUTE -> {
				sell(o, 32, new ItemStack(ModItems.gun(GunItem.Kind.SYRINGE_RIFLE)), 1);
				sell(o, 4, new ItemStack(ModItems.PAINKILLERS, 2), 8);
				sell(o, 6, new ItemStack(ModItems.PLIERS), 2);
				buy(o, ModItems.NEST_PIECE, 1, 50);
				buy(o, ModItems.TAPE, 1, 8);
			}
			case IRONMOUTH_UNION -> {
				sell(o, 40, ModItems.FUEL, 2, new ItemStack(ModItems.gun(GunItem.Kind.FLAMETHROWER)), 1);
				sell(o, 13, new ItemStack(ModItems.CERAMIC_PLATE, 2), 4);
				sell(o, 4, new ItemStack(ModItems.SCRAP_METAL, 12), 8);
			}
			case DROWNED_FLEET -> {
				sell(o, 34, new ItemStack(ModItems.gun(GunItem.Kind.HARPOON)), 1);
				sell(o, 4, new ItemStack(ModItems.FUEL, 3), 10);
			}
			case PALE_ROAD -> {
				sell(o, 28, new ItemStack(ModItems.gun(GunItem.Kind.REPEATER)), 1);
				sell(o, 18, new ItemStack(ModItems.WALKIE_TALKIE, 1), 4);
				sell(o, 9, Notes.item(r.nextInt(Notes.COUNT)), 1);
				Faction g = Faction.ALL[r.nextInt(15)];
				if (g != Faction.PALE_ROAD && !g.hostileToStrangers()) special(o, g, r);
			}
			case BLACK_ORCHARD -> {
				sell(o, 36, new ItemStack(ModItems.gun(GunItem.Kind.GAS_LAUNCHER)), 1);
				sell(o, 2, new ItemStack(Items.APPLE, 8), 10);
				sell(o, 12, new ItemStack(Items.GOLDEN_APPLE), 2);
			}
			case ALDER_RANGERS -> {
				sell(o, 32, new ItemStack(ModItems.gun(GunItem.Kind.QUIET_BOW)), 1);
				sell(o, 20, Items.BONE, 8, new ItemStack(ModItems.DOG_WHISTLE), 1);
				sell(o, 4, new ItemStack(com.doctornowhere.block.ModBlocks.BEAR_TRAP, 2), 6);
			}
			case GLASS_EYE -> {
				sell(o, 34, new ItemStack(ModItems.gun(GunItem.Kind.WHISPER)), 1);
				sell(o, 14, new ItemStack(ModItems.attachment("suppressor")), 2);
				sell(o, 16, new ItemStack(ModItems.CAMCORDER), 1);
				buy(o, ModItems.TAPE, 1, 7);
			}
			default -> { }
		}
	}
}
