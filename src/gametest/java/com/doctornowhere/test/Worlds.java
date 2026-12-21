package com.doctornowhere.test;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.impl.client.gametest.context.TestSingleplayerContextImpl;
import net.fabricmc.fabric.impl.client.gametest.world.TestWorldSaveImpl;
import net.minecraft.client.gui.screen.world.CreateWorldScreen;
import net.minecraft.client.gui.screen.world.LevelLoadingScreen;
import net.minecraft.client.gui.screen.world.WorldCreator;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.world.gen.WorldPresets;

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
		boolean open = false;
		for (int attempt = 0; attempt < 3 && !open; attempt++) {
			context.runOnClient(c -> CreateWorldScreen.show(c, () -> c.setScreen(null)));
			for (int i = 0; i < 100 && !open; i++) {
				open = context.computeOnClient(c -> c.currentScreen instanceof CreateWorldScreen);
				if (i % 25 == 0) System.out.println("[watcher-test] waiting for create world, tick " + i + ": " + screen(context));
				if (!open) context.waitTick();
			}
			context.takeScreenshot("create_world_" + attempt);
		}
		if (!open) throw new AssertionError("the create world screen never opened, showing " + screen(context));
		context.waitTicks(10);
		Path dir = context.computeOnClient(c -> {
			WorldCreator w = ((CreateWorldScreen) c.currentScreen).getWorldCreator();
			w.setWorldType(new WorldCreator.WorldType(w.getGeneratorOptionsHolder().getCombinedRegistryManager().getOrThrow(RegistryKeys.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)));
			w.setSeed("1");
			w.setGenerateStructures(false);
			return c.getLevelStorage().getSavesDirectory().resolve(w.getWorldDirectoryName());
		});
		context.clickScreenButton("selectWorld.create");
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
