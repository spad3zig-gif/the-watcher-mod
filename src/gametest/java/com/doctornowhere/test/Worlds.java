package com.doctornowhere.test;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.impl.client.gametest.context.TestSingleplayerContextImpl;
import net.fabricmc.fabric.impl.client.gametest.world.TestWorldSaveImpl;
import net.minecraft.client.gui.screen.world.LevelLoadingScreen;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.resource.DataConfiguration;
import net.minecraft.resource.featuretoggle.FeatureFlags;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;
import net.minecraft.world.gen.GeneratorOptions;
import net.minecraft.world.gen.WorldPresets;
import net.minecraft.world.level.LevelInfo;
import net.minecraft.world.rule.GameRules;

import java.nio.file.Path;

/** Makes a flat test world the way the test API does, but allows for mods that delay or replace the screens on the way. */
final class Worlds {
	private Worlds() {
	}

	private static String screen(ClientGameTestContext context) {
		return context.computeOnClient(c -> c.currentScreen == null ? "none" : c.currentScreen.getClass().getName() + " \"" + c.currentScreen.getTitle().getString() + "\"");
	}

	static TestSingleplayerContext create(ClientGameTestContext context) {
		context.waitTicks(60);
		System.out.println("[watcher-test] screen before world creation: " + screen(context));
		context.takeScreenshot("before_world");
		String name = "watcher-test-" + System.currentTimeMillis();
		Path dir = context.computeOnClient(c -> {
			LevelInfo info = new LevelInfo(name, GameMode.SURVIVAL, false, Difficulty.NORMAL, true, new GameRules(FeatureFlags.DEFAULT_ENABLED_FEATURES), DataConfiguration.SAFE_MODE);
			c.createIntegratedServerLoader().createAndStart(name, info, new GeneratorOptions(1L, false, false),
					r -> r.getOrThrow(RegistryKeys.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value().createDimensionsRegistryHolder(), c.currentScreen);
			return c.getLevelStorage().getSavesDirectory().resolve(name);
		});
		String last = "";
		for (int i = 0; i < 6000; i++) {
			String now = screen(context);
			if (!now.equals(last)) System.out.println("[watcher-test] loading world, tick " + i + ": " + now);
			last = now;
			if (context.computeOnClient(c -> c.world != null && c.player != null && c.getServer() != null && !(c.currentScreen instanceof LevelLoadingScreen))) {
				context.waitTicks(40);
				System.out.println("[watcher-test] in the world, screen: " + screen(context));
				TestSingleplayerContext game = new TestSingleplayerContextImpl(context, new TestWorldSaveImpl(context, dir), context.computeOnClient(c -> c.getServer()));
				game.getServer().runCommand("gamerule spawn_mobs false");
				game.getServer().runCommand("gamerule advance_weather false");
				return game;
			}
			context.waitTick();
		}
		throw new AssertionError("the world never finished loading, showing " + last);
	}
}
