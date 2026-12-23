package com.doctornowhere.item;

import com.doctornowhere.DoctorNowhereMod;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;

import java.util.function.Function;

/** Guns and what they eat. Survivors sell them; nobody else does. */
public final class ModItems {
	public static Item PISTOL, SHOTGUN, RIFLE, SNIPER, ROUNDS, SHELLS, SNIPER_ROUNDS;

	private ModItems() {}

	public static void register() {
		PISTOL = item("pistol", s -> new GunItem(s, GunItem.Kind.PISTOL), new Item.Settings().maxCount(1));
		SHOTGUN = item("shotgun", s -> new GunItem(s, GunItem.Kind.SHOTGUN), new Item.Settings().maxCount(1));
		RIFLE = item("rifle", s -> new GunItem(s, GunItem.Kind.RIFLE), new Item.Settings().maxCount(1));
		SNIPER = item("sniper", s -> new GunItem(s, GunItem.Kind.SNIPER), new Item.Settings().maxCount(1));
		SNIPER_ROUNDS = item("sniper_rounds", Item::new, new Item.Settings().maxCount(32));
		ROUNDS = item("rounds", Item::new, new Item.Settings().maxCount(64));
		SHELLS = item("shells", Item::new, new Item.Settings().maxCount(64));
		ItemGroupEvents.modifyEntriesEvent(ItemGroups.COMBAT).register(e -> {
			e.add(PISTOL);
			e.add(SHOTGUN);
			e.add(RIFLE);
			e.add(SNIPER);
			e.add(ROUNDS);
			e.add(SHELLS);
			e.add(SNIPER_ROUNDS);
		});
	}

	private static Item item(String id, Function<Item.Settings, Item> make, Item.Settings settings) {
		RegistryKey<Item> key = RegistryKey.of(RegistryKeys.ITEM, DoctorNowhereMod.id(id));
		return Registry.register(Registries.ITEM, key, make.apply(settings.registryKey(key)));
	}
}
