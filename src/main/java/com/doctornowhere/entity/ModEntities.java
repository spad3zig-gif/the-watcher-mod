package com.doctornowhere.entity;

import com.doctornowhere.DoctorNowhereMod;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.SpawnEggItem;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;

import java.util.EnumMap;
import java.util.Map;

public final class ModEntities {
	private static final Map<Creature, EntityType<WatcherEntity>> TYPES = new EnumMap<>(Creature.class);

	private ModEntities() {}

	public static EntityType<WatcherEntity> type(Creature c) {
		return TYPES.get(c);
	}

	public static void register() {
		for (Creature c : Creature.values()) {
			RegistryKey<EntityType<?>> key = RegistryKey.of(RegistryKeys.ENTITY_TYPE, DoctorNowhereMod.id(c.id));
			EntityType.EntityFactory<WatcherEntity> factory = (type, world) -> new WatcherEntity(type, world, c);
			// Never saved: a crash can't leave a creature stuck in somebody's world.
			EntityType<WatcherEntity> type = EntityType.Builder.create(factory, SpawnGroup.MISC)
					.dimensions(c.width, c.height).maxTrackingRange(12).trackingTickInterval(2).disableSaving().build(key);
			Registry.register(Registries.ENTITY_TYPE, key, type);
			TYPES.put(c, type);
			FabricDefaultAttributeRegistry.register(type, MobEntity.createMobAttributes()
					.add(EntityAttributes.MAX_HEALTH, c.health())
					.add(EntityAttributes.MOVEMENT_SPEED, c.speed)
					.add(EntityAttributes.FOLLOW_RANGE, 64)
					.add(EntityAttributes.STEP_HEIGHT, 1.1));

			RegistryKey<Item> eggKey = RegistryKey.of(RegistryKeys.ITEM, DoctorNowhereMod.id(c.id + "_spawn_egg"));
			Item egg = Registry.register(Registries.ITEM, eggKey, new SpawnEggItem(new Item.Settings().registryKey(eggKey).spawnEgg(type)));
			ItemGroupEvents.modifyEntriesEvent(ItemGroups.SPAWN_EGGS).register(entries -> entries.add(egg));
		}
	}
}
