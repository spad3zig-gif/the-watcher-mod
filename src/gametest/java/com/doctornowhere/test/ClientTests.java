package com.doctornowhere.test;

import com.doctornowhere.client.ScreenEffects;
import com.doctornowhere.client.screen.DnConfigScreen;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.Creature;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.event.HorrorEvents;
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

	@Override
	public void runTest(ClientGameTestContext context) {
		TestWorldSave save;
		try (TestSingleplayerContext game = context.worldBuilder().create()) {
			save = game.getWorldSave();
			game.getServer().runCommand("time set noon");
			game.getServer().runCommand("gamerule advance_time false");
			game.getServer().runCommand("weather clear");
			game.getClientWorld().waitForChunksRender();
			game.getServer().runOnServer(s -> HorrorDirector.get().data(player(s)).corruption = 100);
			game.getServer().runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 0");
			context.waitTicks(10);

			for (Creature k : Creature.values()) {
				double away = k == Creature.SKYBOUND ? 17 : k == Creature.HOLLOW_SWARM ? 8 : 9;
				game.getServer().runOnServer(s -> {
					ServerPlayerEntity p = player(s);
					Vec3d at = new Vec3d(p.getX(), p.getY(), p.getZ() + away);
					WatcherEntity w = HorrorDirector.get().spawn(p, k, at, WatcherEntity.Mode.WATCH, 2000, false);
					check(w != null, k.id + " did not spawn");
					w.setAiDisabled(true);
				});
				context.waitTicks(26);
				context.takeScreenshot("creature_" + k.id);
				game.getServer().runOnServer(s -> HorrorDirector.get().stop(player(s)));
				context.waitTicks(8);
				if (k == Creature.PALE_WITNESS) context.takeScreenshot("creature_vanishing");
				context.waitTicks(20);
				game.getServer().runOnServer(s -> check(HorrorDirector.get().watchers().isEmpty(), k.id + " did not leave after stop"));
			}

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
			check(ran.size() >= 25, "too few events could run: " + ran);
			context.waitTicks(60);
			game.getServer().runCommand("dn stop");
			context.waitTicks(30);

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
