package com.doctornowhere.test;

import com.doctornowhere.client.ScreenEffects;
import com.doctornowhere.client.screen.DnConfigScreen;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.dream.DreamLayout;
import com.doctornowhere.dream.DreamWorld;
import com.doctornowhere.entity.Creature;
import com.doctornowhere.event.Gore;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.event.HorrorEvents;
import com.doctornowhere.world.HorrorSave;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.block.Blocks;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;

/** Drives a real client: draws every creature, runs every event, saves, reloads, then joins a dedicated server. */
@SuppressWarnings("UnstableApiUsage")
public class ClientTests implements FabricClientGameTest {
	private static void check(boolean ok, String what) {
		if (!ok) throw new AssertionError(what);
	}

	private static ServerPlayerEntity player(net.minecraft.server.MinecraftServer s) {
		return s.getPlayerManager().getPlayerList().get(0);
	}

	private static final List<String> SHOW = List.of("wall_writing", "handprints", "room_bleeds");

	private static void commands(TestSingleplayerContext game, String... list) {
		for (String c : list) game.getServer().runCommand("execute as @p at @s run " + c);
	}

	/** Tries whatever has not run yet, clearing up after each one so the creature limit never gets in the way. */
	private static void tryRemaining(ClientGameTestContext context, TestSingleplayerContext game, List<String> ran) {
		for (String id : List.copyOf(HorrorEvents.ALL.keySet())) {
			if (ran.contains(id)) continue;
			game.getServer().runOnServer(s -> {
				HorrorDirector.get().data(player(s)).chain = null;
				if (HorrorDirector.get().run(player(s), HorrorEvents.ALL.get(id))) ran.add(id);
			});
			context.waitTicks(SHOW.contains(id) ? 24 : 3);
			if (SHOW.contains(id) && ran.contains(id)) context.takeScreenshot("event_" + id);
			game.getServer().runOnServer(s -> HorrorDirector.get().stopAll());
			context.waitTicks(20);
		}
	}

	/** A farm outdoors by day and by night, then the inside of a house, then deep underground. */
	private static void stage(ClientGameTestContext context, TestSingleplayerContext game, List<String> ran) {
		commands(game, "effect give @s resistance infinite 4 true", "weather clear", "time set noon", "fill ~-6 ~-1 ~8 ~6 ~-1 ~12 farmland", "fill ~-6 ~ ~8 ~6 ~ ~12 wheat[age=7]", "fill ~-9 ~4 ~-6 ~-5 ~6 ~-2 oak_leaves[persistent=true]");
		for (int i = 0; i < 4; i++) commands(game, "summon cow ~" + (i * 2 - 4) + " ~ ~4", "summon villager ~" + (i * 2 - 4) + " ~ ~6");
		context.waitTicks(20);
		tryRemaining(context, game, ran);
		commands(game, "time set midnight");
		context.waitTicks(10);
		tryRemaining(context, game, ran);
		commands(game, "fill ~-5 ~-1 ~-5 ~5 ~4 ~5 oak_planks hollow", "setblock ~ ~ ~5 oak_door[half=lower]", "setblock ~ ~1 ~5 oak_door[half=upper]", "setblock ~3 ~ ~5 oak_door[half=lower]", "setblock ~3 ~1 ~5 oak_door[half=upper]",
				"fill ~-4 ~1 ~5 ~-2 ~2 ~5 glass", "setblock ~4 ~ ~-4 chest", "tp @s ~ ~ ~ 45 0");
		game.getServer().runOnServer(s -> {
			BlockPos p = player(s).getBlockPos();
			HorrorDirector.get().data(player(s)).rooms.add(new HorrorSave.Room("minecraft:overworld", p.getX(), p.getY(), p.getZ()));
			HorrorDirector.get().data(player(s)).rooms.add(new HorrorSave.Room("minecraft:overworld", p.getX(), p.getY(), p.getZ() + 14));
			HorrorDirector.get().data().sightings.add(new HorrorSave.Sighting("somebody-else", "Friend", "skybound"));
		});
		context.waitTicks(20);
		tryRemaining(context, game, ran);
		commands(game, "time set noon");
		context.waitTicks(10);
		tryRemaining(context, game, ran);
	}

	private static boolean dreaming(TestSingleplayerContext game) {
		return game.getServer().computeOnServer(s -> DreamWorld.isIn(player(s)));
	}

	/** Die, wake up in the dream, look around, die again, find the door, and end up home. */
	private static void dream(ClientGameTestContext context, TestSingleplayerContext game) {
		commands(game, "time set noon", "tp @s ~ ~ ~ 0 0");
		context.runOnClient(c -> ScreenEffects.start("blood", 200));
		context.waitTicks(4);
		context.takeScreenshot("effect_blood");
		context.runOnClient(c -> ScreenEffects.clear());
		for (Creature k : new Creature[]{Creature.THE_MAW, Creature.THE_TENANT}) {
			game.getServer().runOnServer(s -> {
				ServerPlayerEntity p = player(s);
				WatcherEntity w = HorrorDirector.get().spawn(p, k, new Vec3d(p.getX(), p.getY(), p.getZ() + 2.8), WatcherEntity.Mode.WATCH, 2000, false);
				w.setAiDisabled(true);
				w.hold();
			});
			context.waitTicks(26);
			context.takeScreenshot("gore_" + k.id);
			context.runOnClient(c -> DnConfig.get().accessibility.lessGore = true);
			context.waitTicks(2);
			context.takeScreenshot("lessgore_" + k.id);
			context.runOnClient(c -> DnConfig.get().accessibility.lessGore = false);
			game.getServer().runOnServer(s -> HorrorDirector.get().stopAll());
			context.waitTicks(20);
		}
		game.getServer().runOnServer(s -> Gore.scene(new com.doctornowhere.event.HorrorContext(HorrorDirector.get(), player(s), HorrorDirector.get().data(player(s))), player(s).getBlockPos().add(0, 0, 3), 60));
		commands(game, "tp @s ~ ~ ~ 0 35");
		context.waitTicks(5);
		context.takeScreenshot("gore_scene");

		game.getServer().runOnServer(s -> player(s).kill(player(s).getEntityWorld() instanceof net.minecraft.server.world.ServerWorld w ? w : null));
		context.waitTicks(30);
		check(!dreaming(game), "should still be on the death screen");
		context.runOnClient(c -> {
			c.player.requestRespawn();
			c.setScreen(null);
		});
		context.waitTicks(40);
		check(dreaming(game), "dying did not lead to the dream");
		for (DreamLayout.Zone z : DreamLayout.Zone.values()) {
			for (int i = 0; i < 2; i++) {
				game.getServer().runOnServer(s -> DreamWorld.place(player(s), s.getWorld(DreamWorld.KEY), z));
				context.waitTicks(30);
				game.getClientWorld().waitForChunksRender();
				context.takeScreenshot("dream_" + z.name().toLowerCase(java.util.Locale.ROOT) + "_" + i);
			}
		}
		int loops = game.getServer().computeOnServer(s -> HorrorDirector.get().data(player(s)).dreamLoops);
		game.getServer().runOnServer(s -> player(s).damage(s.getWorld(DreamWorld.KEY), player(s).getDamageSources().generic(), 500));
		context.waitTicks(30);
		check(dreaming(game), "dying in the dream must keep you in the dream");
		check(game.getServer().computeOnServer(s -> player(s).isAlive() && player(s).getHealth() > 15 && HorrorDirector.get().data(player(s)).dreamLoops == loops + 1), "dying in the dream should start you over");
		game.getServer().runOnServer(s -> {
			BlockPos e = DreamLayout.nearestExit(player(s).getBlockX(), player(s).getBlockZ());
			player(s).teleportTo(new net.minecraft.world.TeleportTarget(s.getWorld(DreamWorld.KEY), Vec3d.ofBottomCenter(e).add(0, 0, -5), Vec3d.ZERO, 0F, 0F, net.minecraft.world.TeleportTarget.NO_OP));
		});
		context.waitTicks(30);
		game.getClientWorld().waitForChunksRender();
		context.takeScreenshot("dream_way_out");
		context.getInput().holdKeyFor(o -> o.forwardKey, 40);
		context.waitTicks(30);
		check(!dreaming(game), "walking through the way out did not wake the player");
		check(game.getServer().computeOnServer(s -> player(s).getEntityWorld().getRegistryKey().equals(net.minecraft.world.World.OVERWORLD)), "should be home");
		// Safe mode always gets you out.
		game.getServer().runOnServer(s -> DreamWorld.enter(player(s)));
		context.waitTicks(20);
		check(dreaming(game), "/dn dream");
		commands(game, "dn safe");
		context.waitTicks(45);
		check(!dreaming(game), "safe mode should end the dream");
		commands(game, "dn safe");
	}

	/** Hunting creatures must reach a survival player who is standing still, hurt them, and then leave. */
	private static void hunted(ClientGameTestContext context, TestSingleplayerContext game) {
		commands(game, "effect clear @s", "tp @s ~40 ~ ~ 180 0", "gamemode survival");
		context.waitTicks(40);
		for (Creature k : new Creature[]{Creature.HOLLOW_SWARM, Creature.THE_MAW, Creature.THE_CHOIR, Creature.THE_TENANT}) {
			game.getServer().runOnServer(s -> {
				ServerPlayerEntity p = player(s);
				p.setHealth(20);
				check(HorrorDirector.get().spawn(p, k, new Vec3d(p.getX(), p.getY(), p.getZ() + 9), k == Creature.THE_TENANT ? WatcherEntity.Mode.WATCH : WatcherEntity.Mode.HUNT, 900, true) != null, k.id + " did not spawn");
			});
			context.waitTicks(k == Creature.THE_CHOIR ? 330 : 220);
			game.getServer().runOnServer(s -> {
				float hp = player(s).getHealth();
				System.out.println("[watcher-test] health after " + k.id + ": " + hp + ", still here: " + HorrorDirector.get().watchers().size());
				check(hp < 20, k.id + " never landed a hit");
				HorrorDirector.get().stopAll();
				player(s).clearStatusEffects();
				player(s).setHealth(20);
			});
			context.waitTicks(30);
		}
	}

	/** Other mods can keep the game alive after a failure, so in that case end it here. */
	@Override
	public void runTest(ClientGameTestContext context) {
		try {
			everything(context);
			System.out.println("[watcher-test] ALL CHECKS PASSED");
		} catch (Throwable t) {
			System.out.println("[watcher-test] FAILED: " + t);
			t.printStackTrace(System.out);
			try { context.takeScreenshot("failed"); } catch (Throwable ignored) { }
			if (Boolean.getBoolean("watcher.skipDedicated")) Runtime.getRuntime().halt(1);
			throw t;
		}
	}

	private void everything(ClientGameTestContext context) {
		TestWorldSave save;
		try (TestSingleplayerContext game = Worlds.create(context)) {
			save = game.getWorldSave();
			game.getServer().runOnServer(s -> {
				System.out.println("[watcher-test] world lifecycle: " + s.getSaveProperties().getLifecycle());
				check(s.getSaveProperties().getLifecycle() == com.mojang.serialization.Lifecycle.stable(), "the world would show an experimental warning");
			});
			game.getServer().runCommand("time set noon");
			game.getServer().runCommand("gamerule advance_time false");
			game.getServer().runCommand("weather clear");
			game.getClientWorld().waitForChunksRender();
			game.getServer().runOnServer(s -> HorrorDirector.get().data(player(s)).corruption = 100);
			game.getServer().runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 0");
			context.waitTicks(10);

			for (Creature k : Creature.values()) {
				double away = k == Creature.SKYBOUND ? 7.5 : k.height > 3 ? 3.6 : k.height < 2 ? 3 : 2.8;
				game.getServer().runOnServer(s -> {
					ServerPlayerEntity p = player(s);
					Vec3d at = new Vec3d(p.getX(), p.getY(), p.getZ() + away);
					WatcherEntity w = HorrorDirector.get().spawn(p, k, at, WatcherEntity.Mode.WATCH, 2000, false);
					check(w != null, k.id + " did not spawn");
					w.setAiDisabled(true);
					w.hold();
				});
				context.waitTicks(26);
				context.takeScreenshot("creature_" + k.id);
				game.getServer().runOnServer(s -> {
					WatcherEntity w = HorrorDirector.get().watchers().get(0);
					com.doctornowhere.entity.Voices.speak(w, player(s), "idle1");
					check(w.isSpeaking(), k.id + " did not speak");
				});
				context.waitTicks(9);
				context.takeScreenshot("speaking_" + k.id);
				game.getServer().runOnServer(s -> HorrorDirector.get().stop(player(s)));
				context.waitTicks(8);
				if (k == Creature.PALE_WITNESS) context.takeScreenshot("creature_vanishing");
				context.waitTicks(20);
				game.getServer().runOnServer(s -> check(HorrorDirector.get().watchers().isEmpty(), k.id + " did not leave after stop"));
			}

			// Typing near a creature gets an answer.
			game.getServer().runOnServer(s -> {
				ServerPlayerEntity p = player(s);
				WatcherEntity w = HorrorDirector.get().spawn(p, Creature.THE_TENANT, new Vec3d(p.getX(), p.getY(), p.getZ() + 9), WatcherEntity.Mode.WATCH, 2000, false);
				w.setAiDisabled(true);
				w.hold();
			});
			context.waitTicks(10);
			context.runOnClient(c -> c.player.networkHandler.sendChatMessage("who are you?"));
			context.waitTicks(40);
			game.getServer().runOnServer(s -> check(HorrorDirector.get().watchers().get(0).isSpeaking(), "no answer to chat"));
			context.takeScreenshot("answers_chat");
			game.getServer().runOnServer(s -> HorrorDirector.get().stop(player(s)));
			context.waitTicks(30);

			// The world must be byte-for-byte what it was, whatever the player was shown.
			game.getServer().runOnServer(s -> {
				ServerPlayerEntity p = player(s);
				BlockPos torch = p.getBlockPos().add(2, 0, 2);
				p.getEntityWorld().setBlockState(torch, Blocks.TORCH.getDefaultState(), 3);
				HorrorDirector.get().data(p).chain = null;
				check(HorrorDirector.get().run(p, HorrorEvents.ALL.get("torches_out")), "torches_out did not run");
			});
			context.waitTicks(20);
			game.getServer().runOnServer(s -> {
				ServerPlayerEntity p = player(s);
				check(p.getEntityWorld().getBlockState(p.getBlockPos().add(2, 0, 2)).isOf(Blocks.TORCH), "an illusion changed the real world");
				check(HorrorDirector.get().illusions().count(p.getUuid()) > 0, "no illusion was shown");
			});
			check(context.computeOnClient(c -> c.world.getBlockState(c.player.getBlockPos().add(2, 0, 2)).isAir()), "the player should see the torch missing");
			game.getServer().runOnServer(s -> HorrorDirector.get().stop(player(s)));
			context.waitTicks(5);
			check(context.computeOnClient(c -> c.world.getBlockState(c.player.getBlockPos().add(2, 0, 2)).isOf(Blocks.TORCH)), "the torch should be back");

			// Run every event once. Returning false is fine (wrong surroundings); throwing is not, and is logged as "failed".
			List<String> ran = new ArrayList<>();
			for (String id : List.copyOf(HorrorEvents.ALL.keySet())) {
				game.getServer().runOnServer(s -> {
					if (HorrorDirector.get().run(player(s), HorrorEvents.ALL.get(id))) ran.add(id);
				});
				context.waitTicks(2);
			}
			System.out.println("[watcher-test] events that ran here: " + ran.size() + "/" + HorrorEvents.ALL.size() + " " + ran);
			context.waitTicks(60);
			game.getServer().runOnServer(s -> HorrorDirector.get().stopAll());
			context.waitTicks(30);
			stage(context, game, ran);
			List<String> never = new ArrayList<>(HorrorEvents.ALL.keySet());
			never.removeAll(ran);
			System.out.println("[watcher-test] never ran: " + never);
			check(never.isEmpty(), "events that never managed to run: " + never);
			hunted(context, game);
			dream(context, game);

			context.runOnClient(c -> ScreenEffects.start("static", 100));
			context.waitTicks(20);
			context.takeScreenshot("effect_static");
			context.runOnClient(c -> {
				ScreenEffects.clear();
				DnConfig.get().accessibility.disableVisualDistortion = true;
				ScreenEffects.start("static", 100);
				check(!ScreenEffects.isActive("static"), "accessibility setting ignored");
				DnConfig.get().accessibility.disableVisualDistortion = false;
			});
			context.setScreen(() -> new DnConfigScreen(null));
			context.waitTicks(3);
			context.takeScreenshot("config_screen");
			context.setScreen(() -> null);
			for (String cmd : new String[]{"dn status", "dn reload"}) game.getServer().runCommand(cmd);
			game.getServer().runOnServer(s -> HorrorDirector.get().data(player(s)).corruption = 37);
		}
		try (TestSingleplayerContext game = save.open()) {
			game.getClientWorld().waitForChunksRender();
			game.getServer().runOnServer(s -> {
				double c = HorrorDirector.get().data(player(s)).corruption;
				check(c >= 37 && c < 39, "corruption was not saved: " + c);
			});
		}
		if (Boolean.getBoolean("watcher.skipDedicated")) return; // covered by the ordinary run
		try (TestDedicatedServerContext server = context.worldBuilder().createServer(); TestServerConnection connection = server.connect()) {
			connection.getClientWorld().waitForChunksRender();
			server.runOnServer(s -> {
				ServerPlayerEntity p = player(s);
				check(HorrorDirector.get().run(p, HorrorEvents.ALL.get("strange_message")), "event on dedicated server");
				check(HorrorDirector.get().spawn(p, Creature.THE_REMNANT, new Vec3d(p.getX(), p.getY(), p.getZ() + 8), WatcherEntity.Mode.WATCH, 400, false) != null, "spawn on dedicated server");
			});
			context.waitTicks(40);
			context.takeScreenshot("dedicated_server");
		}
	}
}
