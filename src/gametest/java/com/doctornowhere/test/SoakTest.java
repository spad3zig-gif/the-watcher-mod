package com.doctornowhere.test;

import com.doctornowhere.client.screen.LobbyScreen;
import com.doctornowhere.client.screen.PresetScreen;
import com.doctornowhere.entity.CorpseEntity;
import com.doctornowhere.entity.GibEntity;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.VehicleEntity;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.item.ModItems;
import com.doctornowhere.util.Guard;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;

import java.util.Random;

/** Nobody asks for anything here. Somebody walks about for days with everything switched on, dies now and then, and the log is read afterwards. */
public class SoakTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		String only = System.getenv("WATCHER_ONLY");
		if (only == null || !only.startsWith("soak")) return;
		long started = System.currentTimeMillis(), minutes = only.contains(":") ? Long.parseLong(only.substring(only.indexOf(':') + 1)) : 36;
		java.util.List<Long> memory = new java.util.ArrayList<>();
		java.util.List<Integer> things = new java.util.ArrayList<>();
		Random r = new Random(77);
		context.runOnClient(c -> c.options.getViewDistance().setValue(6));
		try (TestSingleplayerContext g = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(w -> {
			w.setSeed("nobody asked");
			w.setCheatsEnabled(true);
		}).create()) {
			// exactly what somebody new sees: how should it look, then who is coming
			for (int i = 0; i < 60 && !context.computeOnClient(c -> c.currentScreen instanceof PresetScreen); i++) context.waitTicks(5);
			context.takeScreenshot("soak_first");
			if (!context.computeOnClient(c -> c.currentScreen instanceof PresetScreen)) throw new AssertionError("it should ask how it should look first");
			context.waitTicks(120); // nobody reads that fast
			context.runOnClient(c -> c.currentScreen.close());
			context.waitTicks(2);
			if (!context.computeOnClient(c -> c.currentScreen instanceof LobbyScreen)) throw new AssertionError("and then who is coming");
			context.clickScreenButton("Start now");
			context.waitTicks(700);
			g.getServer().runCommand("tick rate 60");
			int deaths = 0, shots = 0, same = 0;
			String last = "";
			for (int n = 0; System.currentTimeMillis() - started < minutes * 60_000; n++) {
				String screen = context.computeOnClient(c -> c.currentScreen == null ? "" : c.currentScreen.getClass().getSimpleName());
				same = !screen.isEmpty() && screen.equals(last) ? same + 1 : 0;
				last = screen;
				if (context.computeOnClient(c -> c.player == null || c.player.isDead())) {
					deaths++;
					context.runOnClient(c -> {
						if (c.player != null) c.player.requestRespawn();
						c.setScreen(null);
					});
					context.waitTicks(60);
				} else if (same >= 2) {
					System.out.println("[soak] closing " + screen);
					context.runOnClient(c -> c.setScreen(null));
				}
				final int turn = n;
				final boolean go = n % 6 == 0;
				g.getServer().runOnServer(s -> {
					if (s.getPlayerManager().getPlayerList().isEmpty()) return;
					ServerPlayerEntity p = s.getPlayerManager().getPlayerList().get(0);
					if (!p.isAlive()) return;
					// tougher than anybody has a right to be, so that it is out there and not in the dream all day
					p.setHealth(20);
					p.getHungerManager().setFoodLevel(18);
					p.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(net.minecraft.entity.effect.StatusEffects.RESISTANCE, 1200, 2, false, false));
					if (turn % 4 == 0) War.get().person(p).bleeding = false;
					if (p.getInventory().count(ModItems.RIFLE) == 0) {
						p.getInventory().setStack(0, new ItemStack(ModItems.RIFLE));
						p.getInventory().setStack(1, new ItemStack(ModItems.ROUNDS, 64));
						p.getInventory().setStack(2, new ItemStack(ModItems.BANDAGE, 8));
					}
					if (!go || War.get() == null) return;
					WarMap map = War.get().map;
					WarMap.Site t = map.sites.get(r.nextInt(map.sites.size()));
					for (int i = 0; i < 200 && Math.hypot(t.x(), t.z()) > 2200; i++) t = map.sites.get(r.nextInt(map.sites.size()));
					var camp = com.doctornowhere.campaign.Campaign.get();
					if (camp != null && turn == 0) { // everything that players can have, and somebody to hate them for it
						var k = com.doctornowhere.config.DnConfig.get().campaign;
						k.playerFactions = k.playerCommand = k.playerRanks = true;
						s.getCommandManager().parseAndExecute(p.getCommandSource(), "faction create The Last Bus");
					}
					if (camp != null && turn == 6) s.getCommandManager().parseAndExecute(p.getCommandSource(), "faction base");
					var fight = camp == null || r.nextInt(3) > 0 ? null : camp.save.fights.stream().filter(e -> !e.over && Math.hypot(e.x, e.z) < 6000).findFirst().orElse(null); // where the shooting is
					double a = r.nextDouble() * Math.PI * 2, d = r.nextInt(3) == 0 ? 150 + r.nextInt(120) : r.nextInt(t.size().radius);
					int x = fight != null ? (int) fight.x + 14 : (int) (t.x() + Math.cos(a) * d), z = fight != null ? (int) fight.z + 14 : (int) (t.z() + Math.sin(a) * d);
					War.get().world.getChunk(x >> 4, z >> 4);
					int y = War.get().world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);
					if (com.doctornowhere.dream.DreamWorld.isIn(p)) { // stays a while wherever it has been taken, then finds the way out
						com.doctornowhere.dream.DreamWorld.wake(p, "You are awake.");
						return;
					}
					if (com.doctornowhere.survival.Cult.isIn(p)) {
						if (com.doctornowhere.survival.Cult.held(p) && r.nextInt(3) == 0) com.doctornowhere.survival.Cult.pit(p, "They have come for you.");
						return;
					}
					if (p.getEntityWorld() != War.get().world) return;
					p.teleportTo(new net.minecraft.world.TeleportTarget(War.get().world, new Vec3d(x + 0.5, y + 0.2, z + 0.5), Vec3d.ZERO, r.nextInt(360), 0, net.minecraft.world.TeleportTarget.NO_OP));
				});
				// walk about, shoot now and then, talk to whoever is there
				if (screen.isEmpty()) {
					float yaw = r.nextInt(360);
					context.runOnClient(c -> {
						if (c.player != null) c.player.setYaw(yaw);
					});
					context.getInput().holdKeyFor(o -> o.forwardKey, 60 + r.nextInt(120));
					if (r.nextInt(3) == 0) context.getInput().holdKeyFor(o -> o.attackKey, 10);
					if (r.nextInt(4) == 0) g.getServer().runOnServer(s -> {
						ServerPlayerEntity p = s.getPlayerManager().getPlayerList().get(0);
						SoldierEntity e = p.getEntityWorld().getClosestEntity(SoldierEntity.class, net.minecraft.entity.ai.TargetPredicate.DEFAULT, p, p.getX(), p.getY(), p.getZ(), p.getBoundingBox().expand(12));
						if (e != null) e.interact(p, Hand.MAIN_HAND);
					});
				}
				context.waitTicks(200);
				if (n % 6 == 5) {
					if (n % 60 == 59) { // what is really being held on to
						System.gc();
						context.waitTicks(20);
						System.gc();
						Runtime rt = Runtime.getRuntime();
						memory.add((rt.totalMemory() - rt.freeMemory()) >> 20);
						things.add(g.getServer().computeOnServer(s -> {
							int k = 0;
							for (var w : s.getWorlds()) for (var e : w.iterateEntities()) k++;
							return k;
						}));
						System.out.println("[soak] kept after cleaning up: " + memory + " MB, things in the world " + things + ", " + g.getServer().computeOnServer(s -> com.doctornowhere.campaign.Campaign.get() == null ? "no campaign" : com.doctornowhere.campaign.Campaign.get().describe() + " " + com.doctornowhere.campaign.Campaign.get().save.known.size() + " people with a name, " + com.doctornowhere.campaign.Campaign.get().save.history.size() + " things remembered, " + com.doctornowhere.campaign.Campaign.get().save.armies.size() + " armies on the list"));
					}
					String out = g.getServer().computeOnServer(s -> {
						if (s.getPlayerManager().getPlayerList().isEmpty()) return "nobody is here";
						ServerPlayerEntity p = s.getPlayerManager().getPlayerList().get(0);
						int people = 0, bodies = 0, gibs = 0, cars = 0, monsters = 0, all = 0;
						for (var w : s.getWorlds()) for (var e : w.iterateEntities()) {
							all++;
							if (e instanceof SoldierEntity) people++;
							else if (e instanceof CorpseEntity) bodies++;
							else if (e instanceof GibEntity) gibs++;
							else if (e instanceof VehicleEntity) cars++;
							else if (e instanceof WatcherEntity) monsters++;
						}
						Runtime rt = Runtime.getRuntime();
						return String.format("day %.2f, %s at %s, health %.0f, %d people, %d bodies, %d parts, %d machines, %d monsters, %d things in all, battles %d, %.1f ms a tick, %d MB used", Mc.world(p).getTimeOfDay() / 24000.0,
								p.getEntityWorld().getRegistryKey().getValue().getPath(), p.getBlockPos().toShortString(), p.getHealth(), people, bodies, gibs, cars, monsters, all, War.get() == null ? -1 : War.get().battles.size(), s.getAverageTickTime() * 1.0, (rt.totalMemory() - rt.freeMemory()) >> 20);
					});
					System.out.println("[soak] " + (System.currentTimeMillis() - started) / 60000 + " min: " + out + ", deaths " + deaths);
				}
				if (n % 9 == 4 && shots++ < 60) context.takeScreenshot("soak_" + shots);
			}
			System.gc();
			System.out.println("[soak] done: " + deaths + " deaths, things that failed and were skipped: " + Guard.failed());
		}
		if (memory.size() >= 6) { // the first two are still filling up
			long early = Math.min(memory.get(1), memory.get(2)), late = Math.min(memory.get(memory.size() - 1), memory.get(memory.size() - 2));
			System.out.println("[soak] memory held on to: " + early + " MB at first, " + late + " MB in the end");
			if (late > early + 600) throw new AssertionError("something is never let go of: " + memory);
		}
		if (Guard.failed().size() > 0) throw new AssertionError("something failed along the way: " + Guard.failed());
	}
}
