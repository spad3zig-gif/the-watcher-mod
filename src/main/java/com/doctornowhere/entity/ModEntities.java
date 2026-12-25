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

	public static EntityType<SurvivorEntity> SURVIVOR;
	public static EntityType<GuardEntity> GUARD;
	public static EntityType<ForsakenEntity> FORSAKEN;
	public static EntityType<CollectorEntity> COLLECTOR;

	public static EntityType<SoldierEntity> SOLDIER;
	public static EntityType<CorpseEntity> CORPSE;
	public static EntityType<GibEntity> GIB;
	public static EntityType<ShellEntity> SHELL;
	public static EntityType<VehicleEntity> VEHICLE;

	private static <T extends net.minecraft.entity.Entity> EntityType<T> thing(String id, EntityType.Builder<T> builder) {
		RegistryKey<EntityType<?>> key = RegistryKey.of(RegistryKeys.ENTITY_TYPE, DoctorNowhereMod.id(id));
		return Registry.register(Registries.ENTITY_TYPE, key, builder.build(key));
	}

	private ModEntities() {}

	private static <T extends MobEntity> EntityType<T> people(String id, EntityType.Builder<T> builder, int color) {
		RegistryKey<EntityType<?>> key = RegistryKey.of(RegistryKeys.ENTITY_TYPE, DoctorNowhereMod.id(id));
		EntityType<T> type = Registry.register(Registries.ENTITY_TYPE, key, builder.build(key));
		RegistryKey<Item> eggKey = RegistryKey.of(RegistryKeys.ITEM, DoctorNowhereMod.id(id + "_spawn_egg"));
		Item egg = Registry.register(Registries.ITEM, eggKey, new SpawnEggItem(new Item.Settings().registryKey(eggKey).spawnEgg(type)));
		ItemGroupEvents.modifyEntriesEvent(ItemGroups.SPAWN_EGGS).register(entries -> entries.add(egg));
		return type;
	}

	private static final Map<GiantEntity.Kind, EntityType<GiantEntity>> GIANTS = new java.util.EnumMap<>(GiantEntity.Kind.class);

	public static EntityType<GiantEntity> giant(GiantEntity.Kind k) {
		return GIANTS.get(k);
	}

	public static EntityType<WatcherEntity> type(Creature c) {
		return TYPES.get(c);
	}

	public static void register() {
		// Soldiers and what is left of them are put back by the war, so they are never saved.
		SOLDIER = thing("soldier", EntityType.Builder.<SoldierEntity>create(SoldierEntity::new, SpawnGroup.MISC).dimensions(0.6F, 1.88F).eyeHeight(1.66F).maxTrackingRange(8).trackingTickInterval(2).disableSaving());
		CORPSE = thing("corpse", EntityType.Builder.<CorpseEntity>create(CorpseEntity::new, SpawnGroup.MISC).dimensions(1.2F, 0.4F).maxTrackingRange(5).trackingTickInterval(4).disableSaving());
		GIB = thing("gib", EntityType.Builder.<GibEntity>create(GibEntity::new, SpawnGroup.MISC).dimensions(0.3F, 0.25F).maxTrackingRange(4).trackingTickInterval(4).disableSaving());
		SHELL = thing("shell", EntityType.Builder.<ShellEntity>create(ShellEntity::new, SpawnGroup.MISC).dimensions(0.3F, 0.3F).maxTrackingRange(12).trackingTickInterval(1).disableSaving());
		VEHICLE = thing("vehicle", EntityType.Builder.<VehicleEntity>create(VehicleEntity::new, SpawnGroup.MISC).dimensions(3F, 2.5F).maxTrackingRange(14).trackingTickInterval(2));
		FabricDefaultAttributeRegistry.register(SOLDIER, MobEntity.createMobAttributes().add(EntityAttributes.MOVEMENT_SPEED, 0.27).add(EntityAttributes.MAX_HEALTH, 40).add(EntityAttributes.FOLLOW_RANGE, 40).add(EntityAttributes.STEP_HEIGHT, 1.0));
		for (GiantEntity.Kind k : GiantEntity.Kind.values()) {
			EntityType<GiantEntity> type = thing(k.id, EntityType.Builder.<GiantEntity>create((t, world) -> new GiantEntity(t, world, k), SpawnGroup.MISC).dimensions(k.width, k.height).eyeHeight(k.height * 0.78F).maxTrackingRange(18).trackingTickInterval(2)); // the game lets nobody be carried by something that cannot be saved
			GIANTS.put(k, type);
			FabricDefaultAttributeRegistry.register(type, MobEntity.createMobAttributes().add(EntityAttributes.MAX_HEALTH, 1024).add(EntityAttributes.MOVEMENT_SPEED, 0.2).add(EntityAttributes.FOLLOW_RANGE, 64).add(EntityAttributes.KNOCKBACK_RESISTANCE, 1));
		}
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
		SURVIVOR = people("survivor", EntityType.Builder.<SurvivorEntity>create(SurvivorEntity::new, SpawnGroup.CREATURE).dimensions(0.6F, 1.95F).maxTrackingRange(10), 0);
		GUARD = people("survivor_guard", EntityType.Builder.<GuardEntity>create(GuardEntity::new, SpawnGroup.MONSTER).dimensions(0.6F, 1.95F).maxTrackingRange(10), 0);
		FORSAKEN = people("forsaken", EntityType.Builder.<ForsakenEntity>create(ForsakenEntity::new, SpawnGroup.MONSTER).dimensions(0.6F, 1.95F).maxTrackingRange(10), 0);
		COLLECTOR = people("collector", EntityType.Builder.<CollectorEntity>create(CollectorEntity::new, SpawnGroup.MONSTER).dimensions(0.6F, 1.95F).maxTrackingRange(10), 0);
		FabricDefaultAttributeRegistry.register(COLLECTOR, net.minecraft.entity.mob.ZombieEntity.createZombieAttributes().add(EntityAttributes.MAX_HEALTH, 30).add(EntityAttributes.ATTACK_DAMAGE, 4)
				.add(EntityAttributes.MOVEMENT_SPEED, 0.26).add(EntityAttributes.SPAWN_REINFORCEMENTS, 0).add(EntityAttributes.FOLLOW_RANGE, 44).add(EntityAttributes.ARMOR, 6));
		FabricDefaultAttributeRegistry.register(SURVIVOR, MobEntity.createMobAttributes().add(EntityAttributes.MOVEMENT_SPEED, 0.5).add(EntityAttributes.MAX_HEALTH, 24).add(EntityAttributes.FOLLOW_RANGE, 48));
		FabricDefaultAttributeRegistry.register(GUARD, net.minecraft.entity.mob.HostileEntity.createHostileAttributes().add(EntityAttributes.MOVEMENT_SPEED, 0.35).add(EntityAttributes.MAX_HEALTH, 28)
				.add(EntityAttributes.FOLLOW_RANGE, 32).add(EntityAttributes.ATTACK_DAMAGE, 5));
		FabricDefaultAttributeRegistry.register(FORSAKEN, net.minecraft.entity.mob.ZombieEntity.createZombieAttributes().add(EntityAttributes.MAX_HEALTH, 26).add(EntityAttributes.ATTACK_DAMAGE, 4.5)
				.add(EntityAttributes.MOVEMENT_SPEED, 0.25).add(EntityAttributes.SPAWN_REINFORCEMENTS, 0).add(EntityAttributes.FOLLOW_RANGE, 40).add(EntityAttributes.ARMOR, 2));
	}
}
