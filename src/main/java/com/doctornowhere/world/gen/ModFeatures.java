package com.doctornowhere.world.gen;

import com.doctornowhere.DoctorNowhereMod;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.world.gen.GenerationStep;
import net.minecraft.world.gen.feature.DefaultFeatureConfig;
import net.minecraft.world.gen.feature.Feature;

/** Survivor camps, abandoned villages and abandoned cities, in the ordinary overworld only. */
public final class ModFeatures {
	public static final Feature<DefaultFeatureConfig> CAMP = new CampFeature();
	public static final Feature<DefaultFeatureConfig> RUIN = new RuinFeature();
	public static final Feature<DefaultFeatureConfig> CITY = new CityFeature();

	public static final Feature<DefaultFeatureConfig> OUTPOST = new OutpostFeature();

	public static final Feature<DefaultFeatureConfig> WAR = new WarFeature();

	private ModFeatures() {}

	public static void register() {
		add("survivor_camp", CAMP);
		add("abandoned_village", RUIN);
		add("abandoned_city", CITY);
		add("collector_outpost", OUTPOST);
		// last of all, so that no tree grows through a roof
		Registry.register(Registries.FEATURE, DoctorNowhereMod.id("war_land"), WAR);
		BiomeModifications.addFeature(BiomeSelectors.foundInOverworld(), GenerationStep.Feature.TOP_LAYER_MODIFICATION, RegistryKey.of(RegistryKeys.PLACED_FEATURE, DoctorNowhereMod.id("war_land")));
	}

	private static void add(String id, Feature<DefaultFeatureConfig> f) {
		Registry.register(Registries.FEATURE, DoctorNowhereMod.id(id), f);
		BiomeModifications.addFeature(BiomeSelectors.foundInOverworld(), GenerationStep.Feature.SURFACE_STRUCTURES, RegistryKey.of(RegistryKeys.PLACED_FEATURE, DoctorNowhereMod.id(id)));
	}
}
