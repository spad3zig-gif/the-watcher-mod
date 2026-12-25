package com.doctornowhere.item;

import com.doctornowhere.DoctorNowhereMod;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroup;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ToolMaterial;
import net.minecraft.item.equipment.ArmorMaterial;
import net.minecraft.item.equipment.EquipmentAssetKeys;
import net.minecraft.item.equipment.EquipmentType;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** Everything the mod adds that fits in a pocket. */
public final class ModItems {
	private static final List<Item> ALL = new ArrayList<>();
	private static final Map<GunItem.Kind, Item> GUNS = new EnumMap<>(GunItem.Kind.class);

	public static Item PISTOL, SHOTGUN, RIFLE, SNIPER, ROUNDS, SHELLS, SNIPER_ROUNDS, ROCKETS, FLARES, FUEL;
	public static Item PISTOL_MAGAZINE, SMG_MAGAZINE, RIFLE_MAGAZINE, SNIPER_MAGAZINE, BELT_BOX;
	public static Item SCRAP_METAL, KEVLAR_FIBER, CERAMIC_PLATE, COMPOSITE_CORE, GUN_PARTS;
	public static Item BANDAGE, SPLINT, PAINKILLERS, PLIERS;
	public static Item WAR_MAP, RADIO, CAMCORDER, WALKIE_TALKIE, NOTE, TAPE, BONE_PICK, NEST_PIECE, UNIFORM, CHARGE, MOLOTOV, COMBAT_KNIFE, CLEAVER, HOOK_AXE, TRUCK_KEY, DOG_WHISTLE, RAILS, EXPLODER;

	/** Armor by tier: scrap, kevlar, plated, heavy; helmet, vest, legs, boots. */
	public static final Item[][] ARMOR = new Item[4][4];
	public static final String[] TIERS = {"scrap", "kevlar", "plated", "heavy"};

	private ModItems() {}

	public static Item gun(GunItem.Kind k) {
		return GUNS.get(k);
	}

	public static void register() {
		for (GunItem.Kind k : GunItem.Kind.values()) GUNS.put(k, item(k.id, s -> new GunItem(s, k), new Item.Settings().maxCount(1).component(net.minecraft.component.DataComponentTypes.USE_EFFECTS, new net.minecraft.component.type.UseEffectsComponent(false, false, 0.62F))));
		PISTOL = gun(GunItem.Kind.PISTOL);
		SHOTGUN = gun(GunItem.Kind.SHOTGUN);
		RIFLE = gun(GunItem.Kind.RIFLE);
		SNIPER = gun(GunItem.Kind.SNIPER);
		ROUNDS = item("rounds", Item::new, new Item.Settings().maxCount(64));
		PISTOL_MAGAZINE = item("pistol_magazine", x -> new MagazineItem(x, 12, () -> ROUNDS), new Item.Settings().maxCount(4));
		SMG_MAGAZINE = item("smg_magazine", x -> new MagazineItem(x, 32, () -> ROUNDS), new Item.Settings().maxCount(4));
		RIFLE_MAGAZINE = item("rifle_magazine", x -> new MagazineItem(x, 20, () -> ROUNDS), new Item.Settings().maxCount(4));
		SNIPER_MAGAZINE = item("sniper_magazine", x -> new MagazineItem(x, 5, () -> SNIPER_ROUNDS), new Item.Settings().maxCount(4));
		BELT_BOX = item("belt_box", x -> new MagazineItem(x, 100, () -> ROUNDS), new Item.Settings().maxCount(2));
		SHELLS = item("shells", Item::new, new Item.Settings().maxCount(64));
		SNIPER_ROUNDS = item("sniper_rounds", Item::new, new Item.Settings().maxCount(32));
		ROCKETS = item("rockets", Item::new, new Item.Settings().maxCount(8));
		FLARES = item("flares", Item::new, new Item.Settings().maxCount(16));
		FUEL = item("fuel", Item::new, new Item.Settings().maxCount(16));
		for (String a : Attach.KINDS) item(a, AttachmentItem::new, new Item.Settings().maxCount(1));
		SCRAP_METAL = item("scrap_metal", Item::new, new Item.Settings());
		KEVLAR_FIBER = item("kevlar_fiber", Item::new, new Item.Settings());
		CERAMIC_PLATE = item("ceramic_plate", Item::new, new Item.Settings());
		COMPOSITE_CORE = item("composite_core", Item::new, new Item.Settings().maxCount(8));
		GUN_PARTS = item("gun_parts", UseItems.GunParts::new, new Item.Settings());
		float[][] stops = {{2, 5, 4, 1}, {2, 6, 5, 2}, {3, 7, 6, 2}, {3, 8, 6, 3}};
		int[] durability = {14, 24, 34, 44};
		EquipmentType[] slots = {EquipmentType.HELMET, EquipmentType.CHESTPLATE, EquipmentType.LEGGINGS, EquipmentType.BOOTS};
		String[] names = {"helmet", "vest", "leg_guards", "boots"};
		for (int t = 0; t < 4; t++) {
			Map<EquipmentType, Integer> d = new EnumMap<>(EquipmentType.class);
			for (int i = 0; i < 4; i++) d.put(slots[i], (int) stops[t][i]);
			d.put(EquipmentType.BODY, 5);
			TagKey<Item> repair = TagKey.of(RegistryKeys.ITEM, DoctorNowhereMod.id("repairs_" + TIERS[t]));
			ArmorMaterial m = new ArmorMaterial(durability[t], d, 9, t == 0 ? SoundEvents.ITEM_ARMOR_EQUIP_CHAIN : t == 1 ? SoundEvents.ITEM_ARMOR_EQUIP_LEATHER : SoundEvents.ITEM_ARMOR_EQUIP_IRON, t, 0F, repair,
					RegistryKey.of(EquipmentAssetKeys.REGISTRY_KEY, DoctorNowhereMod.id(TIERS[t])));
			for (int i = 0; i < 4; i++) {
				EquipmentType type = slots[i];
				ARMOR[t][i] = item(TIERS[t] + "_" + names[i], Item::new, new Item.Settings().armor(m, type));
			}
		}
		BANDAGE = item("bandage", s -> new UseItems.Medical(s, "bandage"), new Item.Settings().maxCount(16));
		SPLINT = item("splint", s -> new UseItems.Medical(s, "splint"), new Item.Settings().maxCount(8));
		PAINKILLERS = item("painkillers", s -> new UseItems.Medical(s, "painkillers"), new Item.Settings().maxCount(8));
		PLIERS = item("pliers", s -> new UseItems.Medical(s, "pliers"), new Item.Settings().maxCount(1));
		WAR_MAP = item("war_map", s -> new UseItems.Command(s, "map"), new Item.Settings().maxCount(1));
		RADIO = item("radio", s -> new UseItems.Command(s, "radio"), new Item.Settings().maxCount(1));
		CAMCORDER = item("camcorder", UseItems.Camcorder::new, new Item.Settings().maxCount(1));
		WALKIE_TALKIE = item("walkie_talkie", UseItems.Walkie::new, new Item.Settings().maxCount(1));
		NOTE = item("note", UseItems.Paper::new, new Item.Settings().maxCount(1));
		TAPE = item("tape", UseItems.Paper::new, new Item.Settings().maxCount(1));
		BONE_PICK = item("bone_pick", Item::new, new Item.Settings().maxCount(4));
		NEST_PIECE = item("nest_piece", UseItems.NestPiece::new, new Item.Settings().maxCount(1).fireproof());
		UNIFORM = item("uniform", UseItems.Uniform::new, new Item.Settings().maxCount(1));
		CHARGE = item("charge", UseItems.Charge::new, new Item.Settings().maxCount(4));
		RAILS = item("track", UseItems.Rails::new, new Item.Settings().maxCount(32));
		EXPLODER = item("exploder", UseItems.Exploder::new, new Item.Settings().maxCount(1));
		MOLOTOV = item("molotov", UseItems.Molotov::new, new Item.Settings().maxCount(8));
		COMBAT_KNIFE = item("combat_knife", KnifeItem::new, new Item.Settings().sword(ToolMaterial.IRON, 2F, -1.4F));
		CLEAVER = item("cleaver", Item::new, new Item.Settings().sword(ToolMaterial.DIAMOND, 6F, -2.8F));
		HOOK_AXE = item("hook_axe", Item::new, new Item.Settings().axe(ToolMaterial.IRON, 7F, -2.9F));
		TRUCK_KEY = item("truck", UseItems.Truck::new, new Item.Settings().maxCount(1));
		DOG_WHISTLE = item("dog_whistle", UseItems.Whistle::new, new Item.Settings().maxCount(1));
		com.doctornowhere.block.ModBlocks.registerItems(ALL);
		Registry.register(Registries.ITEM_GROUP, DoctorNowhereMod.id("war"), FabricItemGroup.builder().displayName(Text.translatable("itemGroup.doctor_nowhere.war")).icon(() -> new ItemStack(RIFLE)).entries((context, entries) -> ALL.forEach(entries::add)).build());
	}

	public static Item attachment(String id) {
		return Registries.ITEM.get(DoctorNowhereMod.id(id));
	}

	static Item item(String id, Function<Item.Settings, Item> make, Item.Settings settings) {
		RegistryKey<Item> key = RegistryKey.of(RegistryKeys.ITEM, DoctorNowhereMod.id(id));
		Item i = Registry.register(Registries.ITEM, key, make.apply(settings.registryKey(key)));
		ALL.add(i);
		return i;
	}

	/** Which tier a worn piece is, or -1. */
	public static int tier(ItemStack s, EquipmentSlot slot) {
		int i = slot == EquipmentSlot.HEAD ? 0 : slot == EquipmentSlot.CHEST ? 1 : slot == EquipmentSlot.LEGS ? 2 : 3;
		for (int t = 0; t < 4; t++) if (s.isOf(ARMOR[t][i])) return t;
		return -1;
	}
}
