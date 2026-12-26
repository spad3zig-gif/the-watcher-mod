package com.doctornowhere.test;

import com.doctornowhere.client.ScreenEffects;
import com.doctornowhere.client.screen.LobbyScreen;
import com.doctornowhere.client.screen.PresetScreen;
import com.doctornowhere.client.screen.SceneScreen;
import com.doctornowhere.client.screen.SurgeryScreen;
import com.doctornowhere.client.screen.TalkScreen;
import com.doctornowhere.client.screen.WarMapScreen;
import com.doctornowhere.client.world.ClientWar;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.dream.CultLayout;
import com.doctornowhere.entity.CorpseEntity;
import com.doctornowhere.entity.Creature;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.VehicleEntity;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.item.GunItem;
import com.doctornowhere.item.ModItems;
import com.doctornowhere.survival.Cult;
import com.doctornowhere.survival.Injuries;
import com.doctornowhere.survival.Survival;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Battle;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.Talk;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.doctornowhere.war.WarSave;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;

/** The war, from the lobby to a battle, in an ordinary world. Every part is tried even when an earlier one fails, and all failures are listed at the end. */
@SuppressWarnings("UnstableApiUsage")
public class WarTests implements FabricClientGameTest {
	private interface Part {
		void run() throws Exception;
	}

	private ClientGameTestContext context;
	private TestSingleplayerContext game;
	private final List<String> failed = new ArrayList<>();
	private long started;

	private static void check(boolean ok, String what) {
		if (!ok) throw new AssertionError(what);
	}

	private void part(String name, Part p) {
		long t = System.currentTimeMillis();
		String only = String.valueOf(System.getenv("WATCHER_ONLY"));
		if (only.startsWith("war:") && java.util.Arrays.stream(only.substring(4).split(",")).noneMatch(name::contains)) return;
		try {
			p.run();
			System.out.println("[war-test] " + name + ": ok, " + (System.currentTimeMillis() - t) / 1000 + " s");
		} catch (Throwable e) {
			failed.add(name + ": " + e.getMessage());
			System.out.println("[war-test] " + name + ": FAILED: " + e);
			e.printStackTrace(System.out);
			shot("failed_" + name.replace(' ', '_'));
		}
		try {
			context.runOnClient(c -> {
				SceneScreen.stop();
				ScreenEffects.clear();
				if (c.player != null && c.player.isDead()) c.player.requestRespawn();
				c.setScreen(null);
				c.inGameHud.getChatHud().clear(true);
			});
			context.waitTicks(5);
			server(p2 -> {
				HorrorDirector.get().stopAll();
				if (p2.getY() > 150) for (Entity e : Mc.world(p2).getOtherEntities(p2, p2.getBoundingBox().expand(90, 60, 90))) if (!(e instanceof ServerPlayerEntity)) e.discard();
				Injuries.clear(p2);
				p2.setHealth(20);
				p2.clearStatusEffects();
				p2.changeGameMode(net.minecraft.world.GameMode.CREATIVE);
			});
			context.waitTicks(3);
		} catch (Throwable e) {
			System.out.println("[war-test] could not tidy up after " + name + ": " + e);
		}
	}

	private static ServerPlayerEntity player(net.minecraft.server.MinecraftServer s) {
		return s.getPlayerManager().getPlayerList().get(0);
	}

	private void server(java.util.function.Consumer<ServerPlayerEntity> what) {
		game.getServer().runOnServer(s -> what.accept(player(s)));
	}

	private <T> T ask(java.util.function.Function<ServerPlayerEntity, T> what) {
		return game.getServer().computeOnServer(s -> what.apply(player(s)));
	}

	private void run(String... list) {
		for (String c : list) game.getServer().runCommand("execute as @p at @s run " + c);
	}

	private void shot(String name) {
		context.takeScreenshot("war_" + name);
	}

	private void look(double x, double y, double z, double tx, double ty, double tz) {
		server(p -> {
			double dx = tx - x, dy = ty - y - 1.62, dz = tz - z;
			p.networkHandler.requestTeleport(x, y, z, (float) Math.toDegrees(Math.atan2(-dx, dz)), (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))));
		});
	}

	private void settle(int ticks) {
		context.waitTicks(ticks);
		for (int i = 0; i < 24 && !context.computeOnClient(c -> c.worldRenderer.isTerrainRenderComplete()); i++) context.waitTicks(10);
	}

	private String state(String when) {
		double ms = game.getServer().computeOnServer(s -> s.getAverageTickTime() * 1.0);
		int fps = context.computeOnClient(c -> c.getCurrentFps());
		int people = ask(p -> Mc.world(p).getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(140), e -> true).size());
		int dead = ask(p -> Mc.world(p).getEntitiesByClass(CorpseEntity.class, p.getBoundingBox().expand(140), e -> true).size());
		String out = String.format("%s: server %.1f ms a tick, %d frames a second, %d people, %d bodies", when, ms, fps, people, dead);
		System.out.println("[war-test] " + out);
		return out;
	}

	@Override
	public void runTest(ClientGameTestContext c0) {
		if (String.valueOf(System.getenv("WATCHER_ONLY")).startsWith("campaign") || "old".equals(System.getenv("WATCHER_ONLY")) || String.valueOf(System.getenv("WATCHER_ONLY")).matches("(guns|bench|real|doll).*") || String.valueOf(System.getenv("WATCHER_ONLY")).startsWith("soak") || String.valueOf(System.getenv("WATCHER_ONLY")).startsWith("beast") || String.valueOf(System.getenv("WATCHER_ONLY")).startsWith("siege") || String.valueOf(System.getenv("WATCHER_ONLY")).startsWith("mission") || String.valueOf(System.getenv("WATCHER_ONLY")).matches("(rail|prison|sea|story).*") || "look".equals(System.getenv("WATCHER_ONLY"))) return;
		context = c0;
		started = System.currentTimeMillis();
		context.runOnClient(c -> {
			DnConfig.get().graphics.apply("medium");
			DnConfig.get().progression.enableRandomEvents = false;
			DnConfig.get().accessibility.noExtraDarkness = true;
			c.options.getViewDistance().setValue(7);
		});
		TestWorldSave save;
		int[] owner = new int[2];
		boolean pack = Boolean.getBoolean("watcher.skipDedicated"); // beside other people's mods, some of which replace the screens the test would click through
		try (TestSingleplayerContext g = pack ? Worlds.create(context) : context.worldBuilder().setUseConsistentSettings(false).adjustSettings(w -> {
			w.setSeed("4242");
			w.setCheatsEnabled(true);
		}).create()) {
			game = g;
			save = g.getWorldSave();
			part("lobby", this::lobby);
			part("opening", this::opening);
			part("friends", this::friends);
			run("gamerule send_command_feedback false", "gamerule spawn_mobs false", "gamerule advance_time false", "time set 5000", "weather clear", "gamemode creative");
			if ("new".equals(System.getenv("WATCHER_ONLY"))) {
				part("going down", this::down);
				part("injury screen", this::checkup);
				part("feelings", this::feelings);
				System.out.println("[war-test] things that failed and were skipped: " + com.doctornowhere.util.Guard.failed());
				System.out.println("[war-test] only the new things: finished in " + (System.currentTimeMillis() - started) / 1000 + " s, " + failed.size() + " failed: " + failed);
				context.waitTicks(20);
				Runtime.getRuntime().halt(failed.isEmpty() ? 0 : 1);
			}
			part("villages and cities", this::towns);
			part("talking and joining", this::joining);
			part("map and dawn", this::maps);
			part("faces", this::people);
			part("machines", this::machines);
			part("guns and armor", this::guns);
			part("looting", this::looting);
			part("bullets", this::bullets);
			part("new monsters", this::monsters);
			part("injuries", this::injuries);
			part("going down", this::down);
			part("injury screen", this::checkup);
			part("feelings", this::feelings);
			part("sky", this::sky);
			part("nest", this::nest);
			part("the front", this::front);
			part("shrine", this::shrine);
			part("sabotage", this::sabotage);
			part("fire", this::burn);
			part("followed", this::followed);
			part("road events", this::road);
			part("ruins", this::ruins);
			part("tracks", this::tracks);
			part("convoys", this::convoys);
			part("echo", this::echo);
			part("battle", () -> battle(owner));
			part("friendly fire", this::friendly);
			part("city battle", this::siege);
			part("the cult", this::cult);
			part("away from the cult", this::freed);
			part("screens", this::screens);
			if (pack) {
				System.out.println("[war-test] with the whole pack: finished in " + (System.currentTimeMillis() - started) / 1000 + " s, " + failed.size() + " failed: " + failed);
				context.waitTicks(40);
				Runtime.getRuntime().halt(failed.isEmpty() ? 0 : 1);
			}
		}
		try (TestSingleplayerContext g = save.open()) {
			game = g;
			settle(80);
			part("saved", () -> {
				check(ask(p -> War.get().person(p).faction) != null, "membership was not saved");
				if (owner[1] > 0) check(ask(p -> War.get().owner(War.get().map.byId(owner[0])) != null), "the town was not saved");
				shot("after_reload");
			});
		}
		System.out.println("[war-test] finished in " + (System.currentTimeMillis() - started) / 1000 + " s, " + failed.size() + " failed: " + failed);
		DnConfig.load();
		if (!failed.isEmpty()) throw new AssertionError("war: " + failed);
	}

	// ----------------------------------------------------------------

	private void lobby() {
		for (int i = 0; i < 60 && !context.computeOnClient(c -> c.currentScreen instanceof LobbyScreen); i++) context.waitTicks(5);
		check(context.computeOnClient(c -> c.currentScreen instanceof LobbyScreen), "the lobby did not open");
		context.waitTicks(5);
		shot("lobby");
		long t = ask(p -> Mc.world(p).getTimeOfDay());
		context.waitTicks(40);
		check(Math.abs(ask(p -> Mc.world(p).getTimeOfDay()) - t) <= 2, "time should stand still in the lobby");
		server(p -> check(!p.damage(Mc.world(p), p.getDamageSources().generic(), 5), "nothing should hurt anybody in the lobby"));
		context.clickScreenButton("Wait for friends");
		context.waitTicks(15);
		shot("lobby_waiting");
		friend("Friend");
		for (int i = 0; i < 80 && !context.computeOnClient(c -> c.currentScreen instanceof LobbyScreen l && l.count() == 2); i++) context.waitTicks(10); // a busy computer takes its time
		check(context.computeOnClient(c -> c.currentScreen instanceof LobbyScreen l && l.count() == 2), "the friend is not on the list");
		game.getServer().runOnServer(s -> {
			ServerPlayerEntity f = other(s, "Friend");
			check(com.doctornowhere.survival.Opening.waiting(f), "the friend should be waiting too");
			com.doctornowhere.survival.Opening.act(f, "start");
			check(com.doctornowhere.survival.Opening.waiting(f), "only the host may start it");
			com.doctornowhere.survival.Opening.act(f, "ready");
		});
		context.waitTicks(10);
		shot("lobby_everybody_ready");
		for (int i = 0; i < 80 && !context.tryClickScreenButton("Everyone is ready. Begin"); i++) context.waitTicks(10);
	}

	/** Somebody else, as far as the server can tell. */
	private void friend(String name) {
		game.getServer().runOnServer(s -> {
			com.mojang.authlib.GameProfile profile = new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes(name.getBytes(java.nio.charset.StandardCharsets.UTF_8)), name);
			net.minecraft.server.network.ConnectedClientData data = net.minecraft.server.network.ConnectedClientData.createDefault(profile, false);
			ServerPlayerEntity f = new ServerPlayerEntity(s, s.getOverworld(), profile, data.syncedOptions());
			net.minecraft.network.ClientConnection line = new net.minecraft.network.ClientConnection(net.minecraft.network.NetworkSide.SERVERBOUND);
			new io.netty.channel.embedded.EmbeddedChannel(line);
			s.getPlayerManager().onPlayerConnect(line, f, data);
			if (!com.doctornowhere.survival.Opening.waiting(f)) com.doctornowhere.survival.Opening.joined(f);
		});
	}

	private static ServerPlayerEntity other(net.minecraft.server.MinecraftServer s, String name) {
		ServerPlayerEntity f = s.getPlayerManager().getPlayer(name);
		check(f != null, name + " is not here");
		return f;
	}

	/** Two at the wreck, one more who joins late, and one picking the other up. */
	private void friends() {
		game.getServer().runOnServer(s -> {
			Vec3d w = com.doctornowhere.survival.Opening.wreck(War.get());
			ServerPlayerEntity f = other(s, "Friend");
			System.out.println("[war-test] the friend is at " + f.getBlockPos().toShortString() + ", " + f.distanceTo(player(s)) + " from you");
			check(f.squaredDistanceTo(w) < 30 * 30, "the friend should wake in the same convoy");
			check(f.getInventory().count(ModItems.PISTOL) == 1, "the friend should have a pistol too");
		});
		friend("Late");
		context.waitTicks(20);
		game.getServer().runOnServer(s -> {
			Vec3d w = com.doctornowhere.survival.Opening.wreck(War.get());
			ServerPlayerEntity f = other(s, "Late");
			System.out.println("[war-test] the late one is at " + f.getBlockPos().toShortString());
			check(f.squaredDistanceTo(w) < 30 * 30, "somebody late should wake at the wreck while the others are still there");
			ServerPlayerEntity p = player(s);
			p.changeGameMode(net.minecraft.world.GameMode.SURVIVAL);
			p.setHealth(20);
		});
		context.waitTicks(130);
		game.getServer().runOnServer(s -> player(s).damage(Mc.world(player(s)), com.doctornowhere.war.Ballistics.source(Mc.world(player(s)), com.doctornowhere.war.Ballistics.SHELL, null), 100F));
		context.waitTicks(10);
		check(ask(Survival::isDown), "with friends about you should go down, not die");
		for (int i = 0; i < 14 && ask(Survival::isDown); i++) {
			game.getServer().runOnServer(s -> {
				ServerPlayerEntity p = player(s), f = other(s, "Friend");
				f.refreshPositionAndAngles(p.getX() + 1, p.getY(), p.getZ(), 90, 0);
				net.fabricmc.fabric.api.event.player.UseEntityCallback.EVENT.invoker().interact(f, f.getEntityWorld(), Hand.MAIN_HAND, p, null);
			});
			context.waitTicks(5);
		}
		check(ask(p -> !Survival.isDown(p) && p.isAlive()), "the friend could not pick you up");
		int friend = game.getServer().computeOnServer(s -> {
			ServerPlayerEntity p = player(s), f = other(s, "Friend");
			p.giveItemStack(new ItemStack(ModItems.BANDAGE, 2));
			WarSave.Person w = War.get().person(f);
			w.bleeding = w.brokenLeg = true;
			f.refreshPositionAndAngles(p.getX() + 1, p.getY(), p.getZ(), 90, 0);
			return f.getId();
		});
		context.runOnClient(c -> ClientWar.act("check"));
		context.waitTicks(10);
		context.runOnClient(c -> {
			if (c.currentScreen instanceof com.doctornowhere.client.screen.InjuryScreen i) i.look(friend);
		});
		shot("injuries_friend");
		context.runOnClient(c -> ClientWar.act("treat bandage " + friend));
		context.waitTicks(14);
		context.waitTicks(36);
		game.getServer().runOnServer(s -> check(!War.get().person(other(s, "Friend")).bleeding, "a friend's bandage from the screen did nothing"));
		context.runOnClient(c -> c.setScreen(null));
		game.getServer().runOnServer(s -> {
			for (String n : new String[]{"Friend", "Late"}) s.getPlayerManager().remove(other(s, n));
			check(s.getPlayerManager().getPlayerList().size() == 1, "they should have left");
		});
	}

	private void opening() {
		for (int i = 0; i < 80 && !context.computeOnClient(c -> SceneScreen.playing()); i++) context.waitTicks(5);
		check(context.computeOnClient(c -> SceneScreen.playing()), "the opening did not play");
		for (int i = 0; i < 4; i++) {
			context.waitTicks(i == 0 ? 90 : 135);
			shot("opening_" + i);
		}
		context.waitTicks(140);
		shot("opening_awake");
		check(!context.computeOnClient(c -> SceneScreen.playing()), "the opening did not end");
		server(p -> {
			WarSave.Person me = War.get().person(p);
			Vec3d w = com.doctornowhere.survival.Opening.wreck(War.get());
			System.out.println("[war-test] woke at " + p.getBlockPos().toShortString() + ", wreck " + BlockPos.ofFloored(w).toShortString() + ", bleeding " + me.bleeding + ", time " + Mc.world(p).getTimeOfDay());
			check(p.squaredDistanceTo(w) < 30 * 30, "should wake at the wreck");
			check(me.bleeding, "should be bleeding");
			check(p.getInventory().count(ModItems.PISTOL) == 1 && p.getInventory().count(ModItems.WAR_MAP) == 1, "should have a pistol and a map");
			p.networkHandler.requestTeleport(p.getX() + 14, p.getY() + 9, p.getZ() + 12, 130F, 30F);
			p.changeGameMode(net.minecraft.world.GameMode.CREATIVE);
			p.getAbilities().flying = true;
			p.sendAbilitiesUpdate();
		});
		settle(30);
		shot("wreck_from_above");
	}

	private WarMap.Site go(String size, String side) {
		run("dn war goto " + size + (side == null ? "" : " " + side));
		settle(60);
		server(p -> {
			p.getAbilities().flying = true;
			p.sendAbilitiesUpdate();
		});
		return ask(p -> War.get().siteAt(p));
	}

	private void towns() {
		String[][] all = {{"village", "free_camps"}, {"city", "lantern_guard"}, {"big", null}, {"village", "hearthless"}, {"city", "vesper_institute"}, {"village", "drowned_fleet"}, {"city", "hollow_crown"}, {"village", "forsaken"}};
		for (String[] a : all) {
			WarMap.Site s = go(a[0], a[1]);
			check(s != null, "not in a town after going to " + a[0] + " " + a[1]);
			String n = a[0] + "_" + (a[1] == null ? "any" : a[1]);
			int y = ask(p -> War.get().map.height(War.get().world, s)), r = s.size().radius;
			look(s.x() + r + 10, y + r * 0.62, s.z() + r + 10, s.x(), y, s.z());
			settle(70);
			shot(n + "_above");
			look(s.x() + 9, y + 1, s.z() + 13, s.x(), y + 2, s.z());
			settle(20);
			shot(n + "_street");
			state(s.name() + " (" + n + ")");
			int here = ask(p -> Mc.world(p).getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(110), e -> true).size());
			check(here >= 3, "nobody lives in " + s.name() + ": " + here);
		}
	}

	private void joining() {
		WarMap.Site s = go("city", "free_camps");
		check(s != null, "no city of the Free Camps");
		context.waitTicks(60);
		Integer id = ask(p -> {
			SoldierEntity o = Mc.world(p).getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(120), e -> e.role() == SoldierEntity.Role.OFFICIAL).stream().findFirst().orElse(null);
			if (o == null) return null;
			p.networkHandler.requestTeleport(o.getX(), o.getY(), o.getZ() + 2, 180F, 5F);
			Talk.interact(o, p);
			return o.getId();
		});
		check(id != null, "no official in " + s.name());
		context.waitTicks(30);
		shot("official");
		check(context.computeOnClient(c -> c.currentScreen instanceof TalkScreen), "talking opened nothing");
		context.runOnClient(c -> {
			c.setScreen(null);
			ClientWar.act("join " + id);
		});
		context.waitTicks(60);
		shot("oath");
		check("free_camps".equals(ask(p -> War.get().person(p).faction)), "joining did not work: " + ask(p -> War.get().person(p).faction));
		context.runOnClient(c -> SceneScreen.stop());
		// work, and a trader
		context.runOnClient(c -> ClientWar.act("work"));
		context.waitTicks(10);
		shot("task");
		System.out.println("[war-test] task: " + ask(p -> War.get().person(p).task == null ? "none" : War.get().person(p).task.kind + ": " + War.get().person(p).task.text));
		server(p -> {
			SoldierEntity t = Mc.world(p).getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(120), e -> e.role() == SoldierEntity.Role.TRADER).stream().findFirst().orElse(null);
			check(t != null, "no trader in the city");
			System.out.println("[war-test] a trader has " + t.getOffers().size() + " offers");
			check(t.getOffers().size() >= 4, "the trader has nothing to sell");
			Talk.interact(t, p);
		});
		context.waitTicks(20);
		shot("trader");
	}

	private void maps() {
		int pieces = 0; // the land around the start is surveyed first
		for (int i = 0, last = -1; i < 60 && (pieces == 0 || pieces != last || i < 4); i++) {
			last = pieces;
			context.waitTicks(100);
			pieces = context.computeOnClient(c -> com.doctornowhere.client.world.ClientLand.pieces());
		}
		check(pieces > 0, "no land arrived for the map");
		server(p -> com.doctornowhere.survival.Life.open(p, "map"));
		context.waitTicks(12);
		check(context.computeOnClient(c -> c.currentScreen instanceof WarMapScreen), "the map did not open");
		drawn("map_start");
		context.runOnClient(c -> c.currentScreen.mouseScrolled(200, 100, 0, 1));
		context.runOnClient(c -> c.currentScreen.mouseScrolled(200, 100, 0, 1));
		context.waitTicks(5);
		shot("map_start_close");
		context.runOnClient(c -> c.setScreen(null));
		run("dn war do discover");
		for (int i = 0; i < 14 && pieces < 250; i++) {
			context.waitTicks(100);
			pieces = context.computeOnClient(c -> com.doctornowhere.client.world.ClientLand.pieces());
		}
		double[] t = ask(p -> War.get().land.progress());
		com.doctornowhere.DoctorNowhereMod.LOGGER.info("MAP: {} pieces on the client, {} drawn on the server at {} ms each", pieces, (int) t[0], (int) t[1]);
		server(p -> com.doctornowhere.survival.Life.open(p, "map"));
		context.waitTicks(12);
		drawn("map");
		for (int i = 0; i < 3; i++) context.runOnClient(c -> c.currentScreen.mouseScrolled(200, 100, 0, 1));
		context.waitTicks(5);
		shot("map_close");
		for (int i = 0; i < 9; i++) context.runOnClient(c -> c.currentScreen.mouseScrolled(200, 100, 0, -1));
		context.waitTicks(5);
		shot("map_whole");
		context.runOnClient(c -> c.setScreen(null));
		server(p -> War.get().save.yesterday.replaceAll((k, v) -> k % 5 == 0 ? (v + 3) % 15 : v));
		run("dn war do dawn");
		context.waitTicks(40);
		shot("dawn_0");
		context.waitTicks(40);
		shot("dawn_1");
		context.waitTicks(80);
		shot("dawn_2");
	}

	/** Waits for the drawing to be done, and takes a picture of it. */
	private void drawn(String name) {
		for (int i = 0; i < 40 && !context.computeOnClient(c -> com.doctornowhere.client.world.ClientLand.ready); i++) context.waitTicks(10);
		check(context.computeOnClient(c -> com.doctornowhere.client.world.ClientLand.ready), "the map was never drawn");
		context.waitTicks(60);
		shot(name);
	}

	private void ruins() {
		StringBuilder missing = new StringBuilder();
		for (com.doctornowhere.war.Ruins.Kind k : com.doctornowhere.war.Ruins.Kind.values()) {
			int[] at = ask(p -> {
				var map = War.get().map;
				com.doctornowhere.war.Ruins.Ruin best = null;
				for (int i = -5; i <= 5; i++) for (int j = -5; j <= 5; j++) {
					var r = com.doctornowhere.war.Ruins.in(Mc.world(p), map, i, j);
					if (r != null && r.kind() == k && (best == null || Math.hypot(r.x(), r.z()) < Math.hypot(best.x(), best.z()))) best = r;
				}
				return best == null ? null : new int[]{best.x(), best.z(), map.surface(Mc.world(p), best.x(), best.z())};
			});
			if (at == null) {
				missing.append(k.id).append(" has no place; ");
				continue;
			}
			boolean inside = k == com.doctornowhere.war.Ruins.Kind.HOUSE || k == com.doctornowhere.war.Ruins.Kind.SHACK;
			look(at[0] + 10, at[2] + 8, at[1] + 11, at[0], at[2] + 1, at[1]);
			settle(50);
			shot("ruin_" + k.id);
			if (inside) {
				look(at[0] + 0.5, at[2], at[1] + 1.5, at[0], at[2] + 2, at[1] - 3);
				context.waitTicks(20);
				shot("ruin_" + k.id + "_inside");
			}
			boolean radio = ask(p -> {
				for (BlockPos b : BlockPos.iterate(at[0] - 9, at[2] - 3, at[1] - 9, at[0] + 9, at[2] + 6, at[1] + 9)) if (Mc.world(p).getBlockState(b).isOf(com.doctornowhere.block.ModBlocks.OLD_RADIO)) return true;
				return false;
			});
			if (!radio) missing.append(k.id).append(" has no radio; ");
			look(at[0] + 0.5, at[2] + 1, at[1] + 3.5, at[0], at[2] + 1, at[1]);
			context.waitTicks(45);
			if (!ask(p -> War.get().save.found.stream().anyMatch(f -> f.equals("ruin " + at[0] + " " + at[1])))) missing.append(k.id).append(" was not noticed; ");
		}
		server(p -> com.doctornowhere.war.Notes.read(p, com.doctornowhere.war.Ruins.note(com.doctornowhere.war.Ruins.Kind.BUS)));
		context.waitTicks(20);
		boolean opened = context.computeOnClient(c -> c.currentScreen != null);
		shot("ruin_note");
		if (!opened) missing.append("the note did not open; ");
		context.runOnClient(c -> c.setScreen(null));
		check(missing.isEmpty(), missing.toString());
	}

	private void tracks() {
		BlockPos o = stage();
		run("fill ~-24 199 ~-14 ~-9 199 ~14 snow_block", "fill ~-8 199 ~-14 ~7 199 ~14 mud", "fill ~8 199 ~-14 ~24 199 ~14 sand", "kill @e[type=item]");
		server(p -> {
			ServerWorld w = Mc.world(p);
			Vec3d v = Vec3d.ofBottomCenter(o);
			for (int k = 0; k < 8; k++) com.doctornowhere.war.Tracks.trail(w, v.add(-20 + k * 5.5, 0, 12), v.add(-20 + k * 5.5, 0, 3), k, false);
			p.changeGameMode(net.minecraft.world.GameMode.SURVIVAL);
		});
		int before = ask(p -> com.doctornowhere.war.Tracks.count());
		look(o.getX() - 12, 200, o.getZ() - 2, o.getX() + 12, 201.6, o.getZ() - 2);
		context.waitTicks(10);
		context.getInput().holdKeyFor(c -> c.forwardKey, 100);
		context.waitTicks(15);
		int own = ask(p -> com.doctornowhere.war.Tracks.count()) - before;
		Vec3d next = ask(p -> com.doctornowhere.war.Tracks.follow(p.getUuid(), new Vec3d(o.getX() - 10, 200, o.getZ() - 2), Mc.world(p).getTime()));
		int seen = context.computeOnClient(c -> com.doctornowhere.client.world.Marks.count());
		System.out.println("[war-test] marks: " + before + " laid, " + own + " from walking, " + seen + " on the client, a nose at the start would go to " + next);
		run("gamemode creative");
		look(o.getX(), 206, o.getZ() - 4, o.getX(), 200, o.getZ() + 5);
		context.waitTicks(30);
		shot("tracks");
		look(o.getX() - 14.5, 200, o.getZ() + 1.5, o.getX() - 14.5, 199, o.getZ() + 4.5);
		context.waitTicks(20);
		shot("tracks_snow");
		look(o.getX() + 1.5, 200, o.getZ() + 1.5, o.getX() + 1.5, 199, o.getZ() + 4.5);
		context.waitTicks(20);
		shot("tracks_close");
		check(before > 40, "trails were not laid: " + before);
		check(own > 8, "walking left " + own + " prints");
		check(seen > 40, "the client knows " + seen);
		check(next != null, "nothing to follow");
	}

	private void convoys() {
		int[] town = ask(p -> {
			var map = War.get().map;
			var from = map.nearest(0, 0);
			com.doctornowhere.war.WarMap.Site to = null;
			for (var s : map.sites) if (s.id() != from.id() && from.distance(s.x(), s.z()) > 900 && from.distance(s.x(), s.z()) < 1500 && (to == null || s.id() % 7 == 3)) to = s;
			return new int[]{from.x(), from.z(), to.x(), to.z(), to.id()};
		});
		for (int go = 0; go < 2; go++) {
			boolean trouble = go == 1;
			look(town[0] + 0.5, ask(p -> {
				Mc.world(p).getChunk(town[0] >> 4, town[1] >> 4);
				return (double) Mc.world(p).getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, town[0], town[1]);
			}), town[1] + 0.5, town[0] + 5, 70, town[1]);
			settle(60);
			run(trouble ? "gamemode creative" : "gamemode survival");
			String wrong = ask(p -> {
				String w = com.doctornowhere.war.Convoys.start(War.get(), p, null, town[4], true);
				if (w == null) {
					com.doctornowhere.war.Convoys.last().trouble = trouble ? 150 : 0;
					com.doctornowhere.war.Convoys.last().plan = trouble ? 80 : -1;
				}
				return w == null ? "" : w;
			});
			check(wrong.isEmpty(), "the truck did not come: " + wrong);
			context.waitTicks(100);
			shot("convoy_" + go + "_waiting");
			boolean pictured = false;
			int t = 0;
			for (; t < 260 && ask(p -> com.doctornowhere.war.Convoys.running()) > 0; t++) {
				context.waitTicks(10);
				if (t == 14) shot("convoy_" + go + "_road");
				if (t % 8 == 6 && ask(p -> p.hurtTime > 0 || p.getHealth() < 20)) System.out.println("[war-test] hurt on the way at " + t + ": " + ask(p -> p.getHealth() + " " + (p.getRecentDamageSource() == null ? "nothing" : p.getRecentDamageSource().getName() + " by " + p.getRecentDamageSource().getAttacker())));
				if (t % 40 == 30) {
					context.runOnClient(c -> c.options.setPerspective(net.minecraft.client.option.Perspective.THIRD_PERSON_BACK));
					context.waitTicks(5);
					shot("convoy_" + go + "_behind_" + t);
					context.runOnClient(c -> c.options.setPerspective(net.minecraft.client.option.Perspective.FIRST_PERSON));
				}
				if (trouble && !pictured && ask(p -> Mc.world(p).getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(50), e -> e.role() == SoldierEntity.Role.DESERTER).size()) > 0) {
					pictured = true;
					context.waitTicks(25);
					shot("convoy_ambush");
					server(p -> Mc.world(p).getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(60), e -> e.role() == SoldierEntity.Role.DESERTER).forEach(Entity::discard));
				}
			}
			double far = ask(p -> Math.hypot(p.getX() - town[2], p.getZ() - town[3]));
			System.out.println("[war-test] convoy " + go + ": over after " + t / 2 + " s, " + (int) far + " blocks from the middle of the town" + (trouble ? ", ambushed: " + pictured : ""));
			shot("convoy_" + go + "_arrived");
			System.out.println("[war-test] health after the ride: " + ask(p -> p.getHealth() + ", last hurt by " + (p.getRecentDamageSource() == null ? "nothing" : p.getRecentDamageSource().getName() + " " + p.getRecentDamageSource().getAttacker())));
			check(far < 170, "the ride ended " + (int) far + " blocks away");
			check(!trouble || pictured, "nobody lay in wait");
		}
	}

	private void echo() {
		BlockPos o = stage();
		context.waitTicks(60);
		float out = context.computeOnClient(c -> com.doctornowhere.client.world.Echo.room());
		server(p -> com.doctornowhere.network.Net.sound(p, "gun_rifle", p.getEyePos().add(60, 0, 0), 3F, 1F));
		context.waitTicks(50);
		settle(20);
		run("fill ~-10 199 ~-10 ~10 210 ~10 stone hollow", "tp @s ~ 200 ~");
		context.waitTicks(90);
		shot("echo_hall");
		float in = context.computeOnClient(c -> com.doctornowhere.client.world.Echo.room());
		server(p -> com.doctornowhere.network.Net.sound(p, "gun_rifle", p.getEyePos().add(20, 0, 0), 3F, 1F));
		context.waitTicks(20);
		System.out.println("[war-test] echo: outside " + out + ", in a stone hall " + in + "; " + context.computeOnClient(c -> com.doctornowhere.client.world.Echo.state()));
		run("fill ~-10 199 ~-10 ~10 210 ~10 air");
		check(out < 0.03F, "an echo in the open: " + out);
		check(in > 0.15F, "no echo in a stone hall: " + in);
	}

	/** A flat stage in the sky, so that nothing gets in the way of the pictures. */
	private BlockPos stage() {
		run("fill ~-24 199 ~-14 ~24 199 ~14 smooth_stone", "fill ~-24 200 ~-14 ~24 214 ~14 air", "tp @s ~ 200 ~ 0 0", "kill @e[type=!player,distance=..60]");
		context.waitTicks(10);
		return ask(p -> p.getBlockPos());
	}

	private void people() {
		BlockPos o = stage();
		Vec3d v = Vec3d.ofBottomCenter(o);
		server(p -> {
			ServerWorld w = Mc.world(p);
			for (int i = 0; i < 15; i++) {
				SoldierEntity e = SoldierEntity.spawn(w, v.add((i % 8 - 3.5) * 1.5 + (i / 8) * 0.75, 0, 6 + (i / 8) * 2), Faction.ALL[i], SoldierEntity.Role.REGULAR, -1);
				still(e, 180);
			}
		});
		look(v.x, v.y, v.z, v.x, v.y + 1.1, v.z + 6);
		context.waitTicks(15);
		shot("soldiers");
		look(v.x - 3, v.y, v.z + 3, v.x - 4, v.y + 1.4, v.z + 6);
		context.waitTicks(10);
		shot("soldiers_close");
		run("kill @e[type=!player,distance=..60]");
		context.waitTicks(5);
		server(p -> {
			ServerWorld w = Mc.world(p);
			SoldierEntity.Role[] r = {SoldierEntity.Role.CIVILIAN, SoldierEntity.Role.CIVILIAN, SoldierEntity.Role.CIVILIAN, SoldierEntity.Role.TRADER, SoldierEntity.Role.OFFICIAL, SoldierEntity.Role.DOCTOR, SoldierEntity.Role.PRISONER, SoldierEntity.Role.OFFICER, SoldierEntity.Role.FAKE};
			for (int i = 0; i < r.length; i++) still(SoldierEntity.spawn(w, v.add((i - 4) * 1.3, 0, 5), Faction.FREE_CAMPS, r[i], -1), 180);
			int[] st = {SoldierEntity.AIMING, SoldierEntity.DOWN, SoldierEntity.SURRENDER, SoldierEntity.SITTING, SoldierEntity.LYING, SoldierEntity.SALUTE};
			for (int i = 0; i < st.length; i++) {
				SoldierEntity e = SoldierEntity.spawn(w, v.add((i - 2.5) * 2.2, 0, 8), Faction.NINTH_DIVISION, SoldierEntity.Role.REGULAR, -1);
				still(e, 180);
				e.stance(st[i]);
			}
		});
		look(v.x, v.y + 1, v.z, v.x, v.y + 1, v.z + 6);
		context.waitTicks(15);
		shot("civilians_and_stances");
		run("kill @e[type=!player,distance=..60]");
		context.waitTicks(5);
		server(p -> {
			ServerWorld w = Mc.world(p);
			for (int i = 0; i < 8; i++) {
				SoldierEntity e = SoldierEntity.spawn(w, v.add((i - 3.5) * 1.8, 0, 5), Faction.ALL[(i * 2 + 1) % 15], SoldierEntity.Role.REGULAR, -1);
				e.setAiDisabled(true);
				for (int k = 0; k < 6 && e.isAlive(); k++) e.damage(w, w.getDamageSources().explosion(null, null), 60);
			}
		});
		look(v.x, v.y + 1.5, v.z, v.x, v.y, v.z + 5);
		context.waitTicks(40);
		shot("bodies");
		check(ask(p -> Mc.world(p).getEntitiesByClass(CorpseEntity.class, p.getBoundingBox().expand(40), e -> true).size()) > 3, "nobody left a body");
	}

	private static void still(SoldierEntity e, float yaw) {
		if (e == null) return;
		e.setAiDisabled(true);
		e.refreshPositionAndAngles(e.getX(), e.getY(), e.getZ(), yaw, 0);
		e.setBodyYaw(yaw);
		e.setHeadYaw(yaw);
	}

	private void machines() {
		BlockPos o = stage();
		Vec3d v = Vec3d.ofBottomCenter(o);
		VehicleEntity.Kind[][] rows = {{VehicleEntity.Kind.TANK, VehicleEntity.Kind.GUN_TRUCK, VehicleEntity.Kind.TRUCK}, {VehicleEntity.Kind.GUN_NEST, VehicleEntity.Kind.MORTAR, VehicleEntity.Kind.ANTI_AIR}, {VehicleEntity.Kind.HELICOPTER, VehicleEntity.Kind.PLANE}, {VehicleEntity.Kind.TRAIN}, {VehicleEntity.Kind.WARSHIP}};
		for (int i = 0; i < rows.length; i++) {
			int n = i;
			server(p -> {
				for (int k = 0; k < rows[n].length; k++) VehicleEntity.spawn(Mc.world(p), v.add((k - (rows[n].length - 1) / 2.0) * (n == 1 ? 3.4 : 6), n == 2 ? 2 : 0.05, n == 1 ? 5 : n == 4 ? 11 : 9), rows[n][k], new Faction[]{Faction.NINTH_DIVISION, Faction.COLLECTORS, Faction.SALT_REPUBLIC}[k], 150);
			});
			look(v.x, v.y + 1.4, v.z, v.x, v.y + 1.6, v.z + 9);
			context.waitTicks(6);
			shot("machines_" + i);
			run("kill @e[type=!player,distance=..60]");
			context.waitTicks(5);
		}
		// a truck you can drive
		server(p -> {
			VehicleEntity t = VehicleEntity.spawn(Mc.world(p), v.add(0, 0.1, 2), VehicleEntity.Kind.TRUCK, Faction.FREE_CAMPS, 0);
			check(p.startRiding(t, true, true), "could not get into the truck");
		});
		context.waitTicks(10);
		double z = ask(p -> p.getZ());
		context.getInput().holdKeyFor(k -> k.forwardKey, 30);
		context.waitTicks(4);
		shot("driving");
		double moved = Math.abs(ask(p -> p.getZ()) - z);
		System.out.println("[war-test] the truck moved " + moved);
		server(Entity::stopRiding);
		check(moved > 2, "the truck does not drive: " + moved);
		run("kill @e[type=!player,distance=..60]");
	}

	private void guns() {
		BlockPos o = stage();
		Vec3d v = Vec3d.ofBottomCenter(o);
		look(v.x, v.y, v.z, v.x, v.y + 1.4, v.z + 10);
		for (GunItem.Kind k : GunItem.Kind.values()) {
			server(p -> p.setStackInHand(Hand.MAIN_HAND, new ItemStack(ModItems.gun(k))));
			context.waitTicks(9);
			if (k.ordinal() < 8 || k.ordinal() % 4 == 0) shot("gun_" + k.id);
		}
		server(p -> {
			p.setStackInHand(Hand.MAIN_HAND, new ItemStack(ModItems.gun(GunItem.Kind.RIFLE)));
			EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
			for (int i = 0; i < 4; i++) p.equipStack(slots[i], new ItemStack(ModItems.ARMOR[3][i]));
			for (int t = 0; t < 4; t++) {
				var a = new net.minecraft.entity.decoration.ArmorStandEntity(Mc.world(p), v.x + (t - 1.5) * 1.4, v.y, v.z + 3.4);
				for (int i = 0; i < 4; i++) a.equipStack(slots[i], new ItemStack(ModItems.ARMOR[t][i]));
				a.setYaw(180);
				Mc.world(p).spawnEntity(a);
			}
		});
		context.waitTicks(10);
		shot("armor");
		context.runOnClient(c -> c.options.setPerspective(net.minecraft.client.option.Perspective.THIRD_PERSON_FRONT));
		context.waitTicks(5);
		shot("player_with_gun");
		context.runOnClient(c -> c.options.setPerspective(net.minecraft.client.option.Perspective.FIRST_PERSON));
		run("kill @e[type=armor_stand]");
		// what a rifle does to an unarmored chest and to a head
		server(p -> {
			p.changeGameMode(net.minecraft.world.GameMode.SURVIVAL);
			p.getInventory().clear();
			p.setStackInHand(Hand.MAIN_HAND, new ItemStack(ModItems.gun(GunItem.Kind.RIFLE)));
			p.getInventory().insertStack(new ItemStack(ModItems.ROUNDS, 32));
			SoldierEntity e = SoldierEntity.spawn(Mc.world(p), v.add(0, 0, 8), Faction.HEARTHLESS, SoldierEntity.Role.MILITIA, -1);
			still(e, 180);
		});
		context.waitTicks(8);
		int shots = 0;
		while (shots < 12 && ask(p -> Mc.world(p).getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(20), e -> e.isAlive() && e.stance() != SoldierEntity.DOWN).size()) > 0) {
			shots++;
			server(p -> {
				SoldierEntity e = Mc.world(p).getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(20), x -> x.isAlive()).get(0);
				p.lookAt(net.minecraft.command.argument.EntityAnchorArgumentType.EntityAnchor.EYES, Mc.pos(e).add(0, 1.25, 0));
				GunItem.trigger(p);
			});
			if (shots == 1) {
				context.waitTicks(1);
				shot("muzzle_flash");
			}
			context.waitTicks(18);
		}
		System.out.println("[war-test] a rifle took " + shots + " shots to the chest");
		check(shots >= 1 && shots <= 4, "a rifle should need one to four shots: " + shots);
		run("kill @e[type=!player,distance=..60]", "clear @s");
	}

	/** Somebody takes what is in a chest of the town, with a soldier looking on. */
	private void looting() {
		Vec3d back = ask(p -> Mc.pos(p)); // commands go to whoever is nearest to the middle of the world, and that has to stay the same person
		WarMap.Site s = ask(p -> {
			WarMap.Site best = null;
			for (WarMap.Site q : War.get().map.sites) if (!War.get().town(q).overrun && !War.get().owner(q).hostileToStrangers() && (best == null || q.distance(p.getX(), p.getZ()) < best.distance(p.getX(), p.getZ()))) best = q;
			return best;
		});
		server(p -> {
			p.changeGameMode(net.minecraft.world.GameMode.CREATIVE);
			p.networkHandler.requestTeleport(s.x() + 0.5, War.get().map.height(War.get().world, s) + 12, s.z() + 0.5, 0, 60);
		});
		context.waitTicks(80);
		Faction f = ask(p -> War.get().owner(s));
		for (boolean angry : new boolean[]{false, true}) {
			BlockPos at = ask(p -> {
				var w = War.get().world;
				int y = w.getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, s.x() + 3, s.z() + 3) + 6;
				for (int a = -4; a <= 4; a++) for (int b = -4; b <= 4; b++) w.setBlockState(new BlockPos(s.x() + 3 + a, y - 1, s.z() + 3 + b), net.minecraft.block.Blocks.STONE.getDefaultState()); // a floor of their own above the square
				BlockPos c = new BlockPos(s.x() + 3, y, s.z() + 5);
				w.setBlockState(c, net.minecraft.block.Blocks.CHEST.getDefaultState());
				com.doctornowhere.config.DnConfig.get().war.lootingAngers = angry;
				War.get().person(p).wanted.clear();
				War.get().person(p).standing.put(f.id, 0);
				p.networkHandler.requestTeleport(s.x() + 3.5, y, s.z() + 3.5, 0, 30);
				p.changeGameMode(net.minecraft.world.GameMode.SURVIVAL);
				SoldierEntity e = SoldierEntity.spawn(w, new Vec3d(s.x() + 0.5, y, s.z() + 3.5), f, SoldierEntity.Role.REGULAR, s.id());
				still(e, 270);
				return c;
			});
			context.waitTicks(30);
			server(p -> p.interactionManager.interactBlock(p, War.get().world, p.getMainHandStack(), Hand.MAIN_HAND, new net.minecraft.util.hit.BlockHitResult(Vec3d.ofCenter(at), net.minecraft.util.math.Direction.UP, at, false)));
			boolean open = ask(p -> p.currentScreenHandler != p.playerScreenHandler);
			context.waitTicks(20);
			long wanted = ask(p -> War.get().person(p).wanted.getOrDefault(f.id, 0L));
			int think = ask(p -> War.get().person(p).standing.getOrDefault(f.id, 0));
			System.out.println("[war-test] a chest in " + s.name() + " with a soldier watching, " + (angry ? "with towns that mind" : "as it comes") + ": open " + open + ", wanted " + (wanted > 0) + ", standing " + think);
			server(p -> {
				p.closeHandledScreen();
				p.changeGameMode(net.minecraft.world.GameMode.CREATIVE);
				com.doctornowhere.config.DnConfig.get().war.lootingAngers = false;
				War.get().person(p).wanted.clear();
				War.get().person(p).standing.put(f.id, 0);
			});
			run("kill @e[type=doctor_nowhere:soldier,distance=..6]");
			check(open, "the chest did not open");
			if (angry) check(wanted > 0 && think < 0, "nobody was looking, so this shows nothing");
			else check(wanted == 0 && think == 0, "they mind that somebody has opened a chest");
		}
		server(p -> p.networkHandler.requestTeleport(back.x, back.y, back.z, 0, 0));
		context.waitTicks(40);
	}

	/** The same bullet from a soldier and from another player. @return health it costs on average, and how many of them left a wound */
	private float[] hits(Vec3d v, boolean player, int times) {
		float[] out = new float[2];
		for (int n = 0; n < times; n++) out[0] += ask(p -> {
			p.changeGameMode(net.minecraft.world.GameMode.SURVIVAL);
			p.getInventory().clear();
			Injuries.clear(p);
			p.clearStatusEffects();
			p.setHealth(20);
			p.setAbsorptionAmount(0);
			p.networkHandler.requestTeleport(v.x, v.y, v.z, 0, 0);
			net.minecraft.entity.LivingEntity by;
			if (player) {
				ServerPlayerEntity e = p.getEntityWorld().getServer().getPlayerManager().getPlayer("Shooter");
				e.refreshPositionAndAngles(v.x, v.y, v.z + 8, 180, 0);
				by = e;
			} else {
				SoldierEntity e = SoldierEntity.spawn(Mc.world(p), v.add(0, 0, 8), Faction.FORSAKEN, SoldierEntity.Role.REGULAR, -1);
				still(e, 180);
				by = e;
			}
			Vec3d eye = by.getEyePos(), to = new Vec3d(v.x, v.y + p.getHeight() * 0.7, v.z);
			com.doctornowhere.war.Ballistics.shoot(Mc.world(p), by, eye, to.subtract(eye).normalize(), GunItem.Kind.RIFLE, 0, 1, true);
			var w = War.get().person(p);
			if (w.bleeding || w.deepWound || w.ribs || w.brokenArm || w.brokenLeg || w.bullets > 0) out[1]++;
			float left = p.getHealth();
			Injuries.clear(p);
			p.setHealth(20);
			if (by instanceof SoldierEntity e) e.discard();
			return 20 - left;
		}) / times;
		return out;
	}

	private void bullets() {
		Vec3d back = ask(p -> Mc.pos(p));
		float[][] got = new float[4][];
		boolean[] in = new boolean[3];
		for (int battle = 0; battle < 2; battle++) {
			WarMap.Site s = null;
			if (battle == 1) {
				s = go("village", "ninth_division");
				run("dn war do battle");
				context.waitTicks(40);
			}
			Vec3d v = Vec3d.ofBottomCenter(stage());
			in[battle] = ask(p -> War.get().inBattle(p.getX(), p.getZ()));
			got[battle] = hits(v, false, 200);
			friend("Shooter"); // and gone again before the next command, which is for whoever is nearest to the middle of the world
			context.waitTicks(20);
			got[battle + 2] = hits(v, true, 30);
			server(p -> {
				var e = p.getEntityWorld().getServer().getPlayerManager().getPlayer("Shooter");
				if (e != null) p.getEntityWorld().getServer().getPlayerManager().remove(e);
				p.changeGameMode(net.minecraft.world.GameMode.CREATIVE);
			});
			context.waitTicks(5);
			if (battle == 1) {
				int id = s.id();
				run("dn war do win");
				context.waitTicks(60);
				in[2] = ask(p -> War.get().battles.containsKey(id));
			}
		}
		System.out.printf("[war-test] a rifle bullet in the chest, from a soldier: %.1f health and %d wounds in 200; in a battle %.1f and %d. From a player: %.1f and %d in 30; in a battle %.1f and %d%n", got[0][0], (int) got[0][1], got[1][0], (int) got[1][1], got[2][0], (int) got[2][1], got[3][0], (int) got[3][1]);
		server(p -> {
			p.networkHandler.requestTeleport(back.x, back.y, back.z, 0, 0);
		});
		context.waitTicks(40);
		check(!in[0] && in[1] && !in[2], "a battle where there is none, or the other way round: " + java.util.Arrays.toString(in));
		check(Math.abs(got[0][0] - 5.1F) < 0.3F, "a soldier's bullet costs " + got[0][0]);
		check(Math.abs(got[1][0] - 2.04F) < 0.2F, "a soldier's bullet in a battle costs " + got[1][0]);
		for (int k = 2; k < 4; k++) check(Math.abs(got[k][0] - 17F) < 0.5F && got[k][1] >= 28, "a player's bullet costs " + got[k][0] + " and wounds " + got[k][1] + " times in 30");
		check(got[0][1] > 3 && got[0][1] < 32 && got[1][1] < 18, "wounds " + got[0][1] + " and " + got[1][1]);
	}

	private void monsters() {
		BlockPos o = stage();
		Vec3d v = Vec3d.ofBottomCenter(o);
		run("time set 5000");
		for (Creature k : new Creature[]{Creature.THE_USHER, Creature.THE_KENNEL, Creature.THE_UNDERSTUDY, Creature.THE_WIDOW_MACHINE, Creature.THE_QUIET}) {
			server(p -> {
				HorrorDirector.get().stopAll();
				WatcherEntity w = HorrorDirector.get().spawn(p, k, v.add(0, 0, k == Creature.THE_WIDOW_MACHINE ? 7 : 4), WatcherEntity.Mode.WATCH, 2000, false);
				check(w != null, k.id + " did not spawn");
				w.setAiDisabled(true);
				w.hold();
			});
			look(v.x, v.y, v.z, v.x, v.y + 1.3, v.z + 5);
			context.waitTicks(24);
			shot("new_" + k.id);
		}
		// and that they really do something to a person who stands still
		for (Creature k : new Creature[]{Creature.THE_KENNEL, Creature.THE_UNDERSTUDY, Creature.THE_WIDOW_MACHINE, Creature.THE_QUIET}) {
			server(p -> {
				HorrorDirector.get().stopAll();
				p.changeGameMode(net.minecraft.world.GameMode.SURVIVAL);
				p.setHealth(20);
				p.networkHandler.requestTeleport(v.x, v.y, v.z, 0, 0);
				check(HorrorDirector.get().spawn(p, k, v.add(0, 0, 10), WatcherEntity.Mode.HUNT, 900, true) != null, k.id + " would not hunt");
			});
			float least = 20;
			for (int i = 0; i < 22 && least >= 20; i++) {
				context.waitTicks(10);
				least = ask(p -> p.isAlive() && !Survival.isDown(p) ? p.getHealth() : 0F);
			}
			System.out.println("[war-test] health after " + k.id + ": " + least);
			check(least < 20, k.id + " never landed a hit");
			server(p -> {
				HorrorDirector.get().stopAll();
				if (Survival.isDown(p)) Survival.up(p);
				Injuries.clear(p);
				p.setHealth(20);
				p.changeGameMode(net.minecraft.world.GameMode.CREATIVE);
			});
			context.waitTicks(25);
		}
	}

	private void injuries() {
		stage();
		server(p -> p.changeGameMode(net.minecraft.world.GameMode.SURVIVAL));
		run("dn war do hurt", "dn war sanity 30");
		context.waitTicks(30);
		shot("hurt");
		check(context.computeOnClient(c -> ClientWar.bleeding && ClientWar.leg && ClientWar.arm), "the screen does not know about the injuries");
		server(p -> {
			p.setStackInHand(Hand.MAIN_HAND, new ItemStack(ModItems.BANDAGE));
			check(Injuries.treat(p, "bandage"), "a bandage did nothing");
			check(!War.get().person(p).bleeding, "still bleeding after a bandage");
		});
		run("dn war do bullet");
		context.waitTicks(15);
		check(context.computeOnClient(c -> c.currentScreen instanceof SurgeryScreen), "surgery did not open");
		shot("surgery");
		server(Injuries::out);
		check(ask(p -> War.get().person(p).bullets) == 1, "it must not come out at once");
		context.waitTicks(200);
		server(Injuries::out);
		context.waitTicks(5);
		check(ask(p -> War.get().person(p).bullets) == 0, "the bullet never came out");
		run("dn war sanity 100", "dn war do heal");
	}

	private void down() {
		stage();
		context.waitTicks(40); // whoever has just been got up again cannot be hurt for a moment
		server(p -> {
			p.changeGameMode(net.minecraft.world.GameMode.SURVIVAL);
			p.setHealth(20);
		});
		run("dn war do down");
		context.waitTicks(12);
		check(ask(Survival::isDown), "should be down, not dead");
		shot("down");
		String shots = ask(p -> { // a pistol, a rifle and a bottle of fire, and none of them may do anything
			StringBuilder out = new StringBuilder();
			for (GunItem.Kind k : new GunItem.Kind[]{GunItem.Kind.PISTOL, GunItem.Kind.WHISPER, GunItem.Kind.RIFLE}) {
				p.setStackInHand(net.minecraft.util.Hand.MAIN_HAND, new ItemStack(ModItems.gun(k)));
				int before = com.doctornowhere.item.Loading.in(p.getMainHandStack());
				GunItem.trigger(p);
				if (com.doctornowhere.item.Loading.in(p.getMainHandStack()) != before || GunItem.resting(p, k)) out.append(k.id).append(" fired; ");
			}
			return out.toString();
		});
		check(ask(Survival::isDown), "got up while being tested");
		check(shots.isEmpty(), "somebody who is down could still shoot: " + shots);
		server(Survival::up);
		context.waitTicks(5);
		check(ask(p -> p.isAlive() && !Survival.isDown(p)), "should be up again");
		run("dn war do heal");
	}

	/** Faces that go with what is happening, and townspeople who will not have a zombie in the street. */
	private void feelings() {
		BlockPos o = stage();
		Vec3d v = Vec3d.ofBottomCenter(o);
		run("time set 5000");
		server(p -> {
			for (int i = 0; i < 14; i++) {
				SoldierEntity e = SoldierEntity.spawn(Mc.world(p), v.add((i % 7 - 3) * 1.25, 0, 3.4 + i / 7 * 1.9), i < 7 ? Faction.FREE_CAMPS : Faction.NINTH_DIVISION, i < 7 ? SoldierEntity.Role.CIVILIAN : SoldierEntity.Role.MILITIA, -1);
				e.post = null; // stay there
				e.setYaw(180);
				e.setBodyYaw(180);
				e.setHeadYaw(180);
				e.feel(i % 7, 20 * 60);
			}
		});
		look(v.x, v.y + 0.4, v.z, v.x, v.y + 1.3, v.z + 4);
		context.waitTicks(20);
		shot("feelings");
		List<Integer> shown = ask(p -> Mc.world(p).getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(20), e -> e.role() == SoldierEntity.Role.CIVILIAN).stream().map(SoldierEntity::feeling).sorted().toList());
		System.out.println("[war-test] feelings on show: " + shown);
		check(shown.size() == 7 && shown.stream().distinct().count() == 7, "each should show its own: " + shown);
		run("kill @e[type=!player,distance=..60]");
		context.waitTicks(5);
		// a friend dies next to somebody
		server(p -> {
			ServerWorld w = Mc.world(p);
			SoldierEntity a = SoldierEntity.spawn(w, v.add(-1, 0, 5), Faction.FREE_CAMPS, SoldierEntity.Role.CIVILIAN, -1), b = SoldierEntity.spawn(w, v.add(1, 0, 5), Faction.FREE_CAMPS, SoldierEntity.Role.CIVILIAN, -1);
			a.post = b.post = null;
			a.damage(w, w.getDamageSources().generic(), 500);
		});
		context.waitTicks(10);
		check(feeling() == SoldierEntity.SAD, "should be grieving, not " + feeling());
		server(p -> {
			ServerWorld w = Mc.world(p);
			SoldierEntity a = SoldierEntity.spawn(w, v.add(-1, 0, 5), Faction.FREE_CAMPS, SoldierEntity.Role.TRADER, -1);
			a.damage(w, w.getDamageSources().playerAttack(p), 500);
		});
		context.waitTicks(10);
		check(feeling() == SoldierEntity.ANGRY, "should be furious, not " + feeling());
		run("kill @e[type=!player,distance=..60]");
		context.waitTicks(5);
		// something comes
		server(p -> {
			SoldierEntity.spawn(Mc.world(p), v.add(0, 0, 5), Faction.FREE_CAMPS, SoldierEntity.Role.CIVILIAN, -1).post = null;
			HorrorDirector.get().spawn(p, com.doctornowhere.entity.Creature.THE_STITCHER, v.add(4, 0, 9), com.doctornowhere.entity.WatcherEntity.Mode.WATCH, 200, false).hold();
		});
		context.waitTicks(45);
		check(feeling() == SoldierEntity.SCARED, "should be terrified, not " + feeling());
		shot("feelings_scared");
		server(p -> HorrorDirector.get().stopAll());
		run("kill @e[type=!player,distance=..60]", "time set 18000");
		context.waitTicks(5);
		// ordinary mobs at night, in a town asleep
		server(p -> {
			ServerWorld w = Mc.world(p);
			for (int i = 0; i < 3; i++) SoldierEntity.spawn(w, v.add(i * 2 - 2, 0, 4), Faction.FREE_CAMPS, i == 0 ? SoldierEntity.Role.DOCTOR : SoldierEntity.Role.CIVILIAN, -1);
			for (int i = 0; i < 2; i++) {
				var z = net.minecraft.entity.EntityType.ZOMBIE.create(w, net.minecraft.entity.SpawnReason.EVENT);
				z.refreshPositionAndAngles(v.x + i * 3 - 1, v.y, v.z + 12, 180, 0);
				w.spawnEntity(z);
			}
		});
		boolean armed = false;
		int left = 2;
		for (int i = 0; i < 60 && left > 0; i++) {
			context.waitTicks(10);
			armed |= ask(p -> !Mc.world(p).getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(40), e -> !e.getMainHandStack().isEmpty()).isEmpty());
			if (i == 6) shot("townspeople_and_zombies");
			left = ask(p -> Mc.world(p).getEntitiesByClass(net.minecraft.entity.mob.ZombieEntity.class, p.getBoundingBox().expand(40), Entity::isAlive).size());
		}
		int people = ask(p -> Mc.world(p).getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(40), Entity::isAlive).size());
		System.out.println("[war-test] townspeople against two zombies: " + left + " zombies left, " + people + " people, armed " + armed);
		check(left == 0 && armed, "the townspeople did not deal with the zombies");
		context.waitTicks(30);
		check(ask(p -> Mc.world(p).getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(40), e -> !e.getMainHandStack().isEmpty()).isEmpty()), "they should put the shovels back");
		run("kill @e[type=!player,distance=..60]", "time set 5000");
	}

	private int feeling() {
		return ask(p -> {
			var l = Mc.world(p).getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(20), Entity::isAlive);
			return l.isEmpty() ? -1 : l.get(0).feeling();
		});
	}

	/** The injury screen: what it says, and that using something from it does what using it by hand does. */
	private void checkup() {
		stage();
		server(p -> {
			p.changeGameMode(net.minecraft.world.GameMode.SURVIVAL);
			p.getInventory().clear();
			p.setHealth(11);
			p.giveItemStack(new ItemStack(ModItems.BANDAGE, 3));
			p.giveItemStack(new ItemStack(ModItems.SPLINT, 2));
			p.giveItemStack(new ItemStack(ModItems.PAINKILLERS, 2));
			p.giveItemStack(new ItemStack(ModItems.PLIERS));
			WarSave.Person w = War.get().person(p);
			w.bleeding = w.deepWound = w.brokenLeg = w.brokenArm = w.ribs = true;
			w.bullets = 1;
			w.concussion = 20 * 60;
			w.marks.add("pale_witness");
		});
		context.waitTicks(25);
		shot("hurt_hud");
		context.runOnClient(c -> ClientWar.act("check"));
		context.waitTicks(12);
		check(context.computeOnClient(c -> c.currentScreen instanceof com.doctornowhere.client.screen.InjuryScreen), "the injury screen did not open");
		shot("injuries");
		context.runOnClient(c -> ClientWar.act("treat bandage"));
		context.waitTicks(14);
		check(ask(p -> War.get().person(p).bleeding), "a bandage takes a moment");
		shot("injuries_bandaging");
		context.waitTicks(40);
		check(ask(p -> !War.get().person(p).bleeding && p.getInventory().count(ModItems.BANDAGE) == 2), "the bandage did nothing");
		for (int i = 0; i < 2; i++) {
			context.runOnClient(c -> ClientWar.act("treat splint"));
			context.waitTicks(75);
		}
		check(ask(p -> War.get().person(p).splintLeg && War.get().person(p).splintArm && p.getInventory().count(ModItems.SPLINT) == 0), "the splints did nothing");
		shot("injuries_treated");
		context.runOnClient(c -> ClientWar.act("treat splint"));
		context.waitTicks(10);
		check(ask(p -> !com.doctornowhere.survival.Checkup.busy(p)), "nothing left to splint with, or anything to splint");
		context.runOnClient(c -> c.setScreen(null));
		run("dn war do heal");
		context.waitTicks(5);
		context.runOnClient(c -> ClientWar.act("check"));
		context.waitTicks(12);
		shot("injuries_none");
		context.runOnClient(c -> c.setScreen(null));
		context.waitTicks(5);
	}

	private void sky() {
		go("village", "pale_road");
		WarMap.Site s = ask(p -> War.get().siteAt(p));
		int y = ask(p -> War.get().map.height(War.get().world, s));
		look(s.x() + 12, y + 1, s.z() + 14, s.x(), y + 4, s.z());
		for (String w : new String[]{"ash", "black", "fog", "snow"}) {
			run("dn war sky " + w);
			context.waitTicks(130);
			shot("sky_" + w);
		}
		run("dn war sky clear", "time set 18000", "dn war do moon");
		context.waitTicks(100);
		shot("moon_scene");
		context.runOnClient(c -> SceneScreen.stop());
		server(p -> p.networkHandler.requestTeleport(s.x() + 12, y + 1, s.z() + 14, 90F, -78F));
		context.waitTicks(70);
		shot("moon");
		check(context.computeOnClient(c -> ClientWar.moon), "the moon should be open");
		run("dn war sky auto", "time set 5000");
	}

	private void nest() {
		double[] q = ask(p -> com.doctornowhere.world.gen.WarFeature.column(War.get().map, War.get().world)).get(0);
		server(p -> p.networkHandler.requestTeleport(q[0] + 60, 120, q[1] + 40, 0F, 10F));
		settle(60);
		server(p -> { // somewhere dry
			for (int i = 0; i < 400; i++) {
				int x = (int) (q[0] + 60 + 3 * Math.sqrt(i) * Math.cos(i * 2.4)), z = (int) (q[1] + 40 + 3 * Math.sqrt(i) * Math.sin(i * 2.4)), top = Mc.world(p).getTopY(net.minecraft.world.Heightmap.Type.WORLD_SURFACE, x, z);
				if (!Mc.world(p).getFluidState(new BlockPos(x, top - 1, z)).isEmpty()) continue;
				p.networkHandler.requestTeleport(x, 120, z, 0F, 10F);
				break;
			}
		});
		context.waitTicks(10);
		server(p -> p.networkHandler.requestTeleport(p.getX(), Mc.world(p).getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, p.getBlockX(), p.getBlockZ()) + 1, p.getZ(), 0F, 10F));
		context.waitTicks(20);
		run("dn war do nest");
		context.waitTicks(160);
		WarSave.Nest n = ask(p -> War.get().save.nests.isEmpty() ? null : War.get().save.nests.get(War.get().save.nests.size() - 1));
		check(n != null && n.drawn > 0, "the nest was not built: " + (n == null ? "none" : "drawn " + n.drawn));
		int top = ask(p -> Mc.world(p).getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING, n.x, n.z));
		look(n.x + 13, top + 6, n.z + 13, n.x, top - 2, n.z);
		settle(30);
		shot("nest");
		check(ask(p -> {
			for (BlockPos b : BlockPos.iterate(n.x - 20, n.y - 30, n.z - 20, n.x + 20, n.y + 14, n.z + 20)) if (Mc.world(p).getBlockState(b).isOf(com.doctornowhere.block.ModBlocks.NEST_HEART)) return true;
			return false;
		}), "a grown nest has no heart");
	}

	private void road() {
		run("time set 5000");
		List<double[]> line = ask(p -> com.doctornowhere.world.gen.WarFeature.column(War.get().map, War.get().world));
		double[] at = line.get(8), to = line.get(9);
		for (String w : new String[]{"convoy", "refugees", "deserters", "hitchhiker"}) {
			server(p -> {
				Mc.world(p).getChunk((int) at[0] >> 4, (int) at[1] >> 4);
				p.networkHandler.requestTeleport(at[0], Mc.world(p).getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(at[0]), (int) Math.floor(at[1])) + 3, at[1], (float) Math.toDegrees(Math.atan2(-(to[0] - at[0]), to[1] - at[1])), 8F);
			});
			settle(40);
			run("dn war do " + w);
			context.waitTicks(40);
			System.out.println("[war-test] " + w + ": " + ask(p -> {
				StringBuilder b = new StringBuilder();
				Entity near = null;
				for (Entity e : Mc.world(p).getOtherEntities(p, p.getBoundingBox().expand(60), e -> e instanceof SoldierEntity f && f.site < 0 || e instanceof VehicleEntity v && !v.kind().dead())) {
					b.append(e instanceof SoldierEntity f ? f.role().name() : ((VehicleEntity) e).kind().name()).append(' ').append((int) e.distanceTo(p)).append(", ");
					if (near == null || e.distanceTo(p) < near.distanceTo(p)) near = e;
				}
				if (near != null) {
					Vec3d c = Mc.pos(near).add(5, 3, 6), d = Mc.pos(near).add(0, 1, 0).subtract(c.add(0, 1.62, 0));
					p.networkHandler.requestTeleport(c.x, c.y, c.z, (float) Math.toDegrees(Math.atan2(-d.x, d.z)), (float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z))));
				}
				return b.toString();
			}));
			context.waitTicks(8);
			shot("road_" + w);
			server(p -> {
				for (Entity e : Mc.world(p).getOtherEntities(p, p.getBoundingBox().expand(90), e -> e instanceof SoldierEntity || e instanceof VehicleEntity v && !v.kind().dead())) e.discard();
			});
		}
		run("dn war do crash");
		context.waitTicks(80);
		shot("crash");
	}

	private void front() {
		run("time set 5000", "dn war do front");
		settle(60);
		double[] c = ask(p -> new double[]{p.getX(), p.getY(), p.getZ()});
		look(c[0] + 24, c[1] + 17, c[2] + 24, c[0], c[1] - 1, c[2]);
		settle(50);
		shot("front_above");
		int bags = ask(p -> {
			int n = 0;
			for (BlockPos b : BlockPos.iterate((int) c[0] - 40, (int) c[1] - 14, (int) c[2] - 40, (int) c[0] + 40, (int) c[1] + 14, (int) c[2] + 40)) if (Mc.world(p).getBlockState(b).isOf(com.doctornowhere.block.ModBlocks.SANDBAGS)) n++;
			return n;
		});
		System.out.println("[war-test] sandbags at the front: " + bags);
		check(bags > 30, "no trenches: " + bags);
		look(c[0] + 7, c[1] + 2, c[2] + 9, c[0] - 8, c[1] - 1, c[2] - 9);
		settle(20);
		shot("front_ground");
	}

	private void shrine() {
		run("dn war do shrine");
		settle(60);
		double[] c = ask(p -> new double[]{p.getX(), p.getY(), p.getZ() - 4});
		look(c[0] + 5, c[1] + 2.5, c[2] + 9, c[0], c[1] + 2, c[2]);
		run("time set 17000");
		settle(30);
		shot("shrine");
		int before = ask(p -> com.doctornowhere.event.HorrorDirector.get().data(p).encounters);
		server(p -> check(com.doctornowhere.survival.Deeds.sing(p, War.get(), new Vec3d(c[0], c[1] - 1, c[2])), "nobody came to sing"));
		context.waitTicks(100);
		shot("shrine_singing");
		boolean came = false;
		for (int i = 0; i < 90 && !came; i++) {
			context.waitTicks(20);
			came = ask(p -> com.doctornowhere.event.HorrorDirector.get().data(p).encounters) > before;
		}
		context.waitTicks(6);
		shot("shrine_after");
		check(came, "nothing answered the singing");
		run("time set 5000");
	}

	private void sabotage() {
		WarMap.Site s = go("city", "salt_republic");
		check(s != null, "no city");
		server(p -> {
			War war = War.get();
			int y = war.map.height(war.world, s);
			com.doctornowhere.war.TownPlan.Lot radio = com.doctornowhere.war.TownPlan.of(s).first(com.doctornowhere.war.TownPlan.Kind.RADIO), inn = com.doctornowhere.war.TownPlan.of(s).first(com.doctornowhere.war.TownPlan.Kind.INN);
			ItemStack shears = new ItemStack(net.minecraft.item.Items.SHEARS), bad = new ItemStack(net.minecraft.item.Items.SPIDER_EYE);
			boolean cut = false, foul = false;
			for (BlockPos b : BlockPos.iterate(radio.x0(), y - 1, radio.z0(), radio.x1(), y + 24, radio.z1())) if (!cut && com.doctornowhere.survival.Deeds.used(p, b.toImmutable(), shears)) cut = true;
			for (BlockPos b : BlockPos.iterate(inn.x0(), y - 1, inn.z0(), inn.x1(), y + 24, inn.z1())) if (!foul && com.doctornowhere.survival.Deeds.used(p, b.toImmutable(), bad)) foul = true;
			check(cut && war.town(s).silentUntil > war.day(), "the radio could not be cut");
			check(foul && war.town(s).poisoned && bad.isEmpty(), "the food could not be spoiled");
		});
	}

	/** Set a house alight with nobody able to reach it, wait for the roof, then see the town put it right. */
	private void burn() {
		WarMap.Site s = go("village", "alder_rangers");
		check(s != null, "no village");
		run("gamerule fire_spread_radius_around_player 128");
		int y = ask(p -> War.get().map.height(War.get().world, s));
		com.doctornowhere.war.TownPlan.Lot l = ask(p -> com.doctornowhere.war.TownPlan.of(s).lots.stream().filter(q -> q.kind() == com.doctornowhere.war.TownPlan.Kind.HOUSE).findFirst().orElse(null));
		check(l != null, "no house");
		look(l.x1() + 7, y + 17, l.z1() + 7, l.cx(), y + 2, l.cz());
		settle(40);
		int before = blocks(l, y);
		shot("house_before");
		server(p -> com.doctornowhere.war.Blast.fire(Mc.world(p), new Vec3d(l.cx() + 0.5, y + 1, l.cz() + 0.5), 4, null));
		context.waitTicks(200);
		shot("house_burning");
		int helpers = ask(p -> Mc.world(p).getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(70), e -> e.getOffHandStack().isOf(net.minecraft.item.Items.WATER_BUCKET)).size());
		System.out.println("[war-test] people with buckets: " + helpers);
		server(p -> com.doctornowhere.war.Fires.fall(Mc.world(p), new BlockPos(l.cx(), y + 1, l.cz())));
		context.waitTicks(30);
		shot("house_falling");
		context.waitTicks(80);
		int after = blocks(l, y);
		shot("house_fallen");
		System.out.println("[war-test] the house: " + before + " blocks, then " + after);
		check(after < before * 0.7, "it did not come down");
		for (int i = 0; i < 60 && ask(p -> com.doctornowhere.war.Fires.burning()) > 0; i++) context.waitTicks(20);
		run("dn war do mend");
		context.waitTicks(200);
		int again = blocks(l, y);
		System.out.println("[war-test] rebuilt to " + again);
		shot("house_rebuilt");
		check(again > before * 0.85, "it was not rebuilt: " + again + " of " + before);
	}

	private int blocks(com.doctornowhere.war.TownPlan.Lot l, int y) {
		return ask(p -> {
			int n = 0;
			for (BlockPos b : BlockPos.iterate(l.x0(), y + 2, l.z0(), l.x1(), y + 14, l.z1())) if (!Mc.world(p).getBlockState(b).isAir()) n++;
			return n;
		});
	}

	private void followed() {
		WarMap.Site s = go("village", "alder_rangers");
		server(p -> p.networkHandler.requestTeleport(s.x() + s.size().radius + 12, Mc.world(p).getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, s.x() + s.size().radius + 12, s.z()), s.z() + 0.5, -90F, 0F));
		settle(20);
		run("time set 13000", "gamemode survival", "dn war do follow");
		context.waitTicks(100);
		check(ask(p -> !Mc.world(p).getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(60), e -> e.getCommandTags().contains("followed")).isEmpty()), "nobody followed");
		run("time set 5000");
	}

	/** The big one: shells, armor, fire, in bad light. */
	private void siege() {
		WarMap.Site s = go("city", "salt_republic");
		check(s != null, "no city");
		int y = ask(p -> War.get().map.height(War.get().world, s)), r = s.size().radius;
		run("time set 12700", "dn war sky ash");
		look(s.x() + 10, y + 7, s.z() + 14, s.x() - 8, y + 2, s.z() - 14);
		settle(60);
		state("before the city battle");
		run("dn war do battle");
		java.util.Set<String> seen = new java.util.TreeSet<>();
		int most = 0;
		double slowest = 0;
		for (int i = 0; i < 16; i++) {
			for (int k = 0; k < 5; k++) {
				context.waitTicks(24);
				seen.addAll(ask(p -> {
					List<String> out = new ArrayList<>();
					for (VehicleEntity v : Mc.world(p).getEntitiesByClass(VehicleEntity.class, p.getBoundingBox().expand(200), v -> true)) out.add(v.kind().name());
					return out;
				}));
			}
			shot("siege_" + i);
			state("city battle " + i * 6 + " s");
			System.out.println("[war-test] machines: " + ask(p -> {
				StringBuilder b = new StringBuilder();
				for (VehicleEntity v : Mc.world(p).getEntitiesByClass(VehicleEntity.class, p.getBoundingBox().expand(200), v -> true)) b.append(v.kind().name()).append(v.attacker ? " attacking " : " defending ").append(v.getBlockPos().toShortString()).append(" health ").append((int) v.health()).append(v.orders == null ? "" : " to " + BlockPos.ofFloored(v.orders).toShortString()).append("; ");
				return b.toString();
			}));
			slowest = Math.max(slowest, game.getServer().computeOnServer(q -> q.getAverageTickTime() * 1.0));
			most = Math.max(most, ask(p -> Mc.world(p).getEntitiesByClass(CorpseEntity.class, p.getBoundingBox().expand(140), e -> true).size()));
			int n = i;
			// follow the fighting: behind somebody who is in it
			server(p -> {
				List<SoldierEntity> all = Mc.world(p).getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(140), e -> e.role().fights && e.getTarget() != null);
				List<VehicleEntity> big = Mc.world(p).getEntitiesByClass(VehicleEntity.class, p.getBoundingBox().expand(140), e -> e.kind() == VehicleEntity.Kind.TANK || e.kind() == VehicleEntity.Kind.GUN_TRUCK || e.kind() == VehicleEntity.Kind.HELICOPTER);
				Entity e = n % 4 == 0 && !big.isEmpty() ? big.get(n / 2 % big.size()) : all.isEmpty() ? null : all.get(n * 7 % all.size());
				if (e == null) return;
				Vec3d q = Mc.pos(e).add(e instanceof VehicleEntity ? 7 : 3.5, e instanceof VehicleEntity ? 4 : 2.2, e instanceof VehicleEntity ? 8 : 4), d = Mc.pos(e).add(0, 1.2, 0).subtract(q.add(0, 1.62, 0));
				p.networkHandler.requestTeleport(q.x, q.y, q.z, (float) Math.toDegrees(Math.atan2(-d.x, d.z)), (float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z))));
			});
		}
		System.out.println("[war-test] city battle: " + most + " bodies at most, machines " + seen + ", slowest " + slowest + " ms a tick");
		run("dn war do win");
		context.waitTicks(40);
		run("dn war sky auto", "time set 5000");
		check(most >= 5, "hardly anybody died: " + most);
		check(!seen.isEmpty(), "no machines came");
	}

	private void battle(int[] owner) {
		WarMap.Site s = go("village", "ninth_division");
		check(s != null, "no village");
		int y = ask(p -> War.get().map.height(War.get().world, s));
		look(s.x() + 4, y + 16, s.z() + 34, s.x(), y + 2, s.z());
		settle(60);
		state("before the battle");
		run("dn war do battle");
		int most = 0;
		for (int i = 0; i < 9; i++) {
			context.waitTicks(140);
			shot("battle_" + i);
			state("battle " + i * 7 + " s");
			most = Math.max(most, ask(p -> Mc.world(p).getEntitiesByClass(CorpseEntity.class, p.getBoundingBox().expand(140), e -> true).size()));
			if (i == 3) look(s.x() + 10, y + 1, s.z() + 12, s.x() + 20, y + 2, s.z() + 26);
			if (i == 5) look(s.x() - 12, y + 9, s.z() - 30, s.x(), y + 1, s.z());
		}
		check(most >= 3, "nobody died in a minute of battle: " + most);
		boolean on = ask(p -> War.get().battles.containsKey(s.id()));
		System.out.println("[war-test] still fighting after a minute: " + on);
		if (on) {
			run("dn war do win");
			context.waitTicks(60);
			shot("battle_over");
		}
		check(!ask(p -> War.get().battles.containsKey(s.id())), "the battle would not end");
		owner[0] = s.id();
		owner[1] = 1;
		System.out.println("[war-test] " + s.name() + " belongs to " + ask(p -> War.title(War.get().owner(s))));
	}

	/** Hitting one's own side: in a battle nobody minds, outside of one they do. */
	private void friendly() {
		WarMap.Site s = go("village", "free_camps");
		check(s != null, "no village");
		context.waitTicks(20);
		String said = ask(p -> {
			War war = War.get();
			var w = war.world;
			var me = war.person(p);
			StringBuilder b = new StringBuilder();
			p.changeGameMode(net.minecraft.world.GameMode.SURVIVAL);
			Faction us = war.owner(s);
			me.standing.clear();
			me.wanted.clear();
			String was = me.faction;
			me.faction = null;
			b.append("untouchable ").append(com.doctornowhere.survival.Survival.untouchable(p)).append(", ");
			for (int round = 0; round < 4; round++) { // before, in the battle, as it ends, and long after it
				com.doctornowhere.war.Battle fight = round == 1 ? war.startBattle(s, null) : null;
				if (round == 2) war.battles.get(s.id()).end(true);
				if (round == 3) com.doctornowhere.config.DnConfig.get().war.forgiveInBattle = false;
				if (round == 0) com.doctornowhere.survival.Survival.safeFor(p, 400); // as after a scene: nobody may shoot at him, and so nobody seems to mind
				if (round == 0 && !com.doctornowhere.survival.Survival.untouchable(p)) b.append("he can be shot at, WRONG ");
				if (round == 0) b.append("protected: ").append(SoldierEntity.spawn(w, Mc.around(p, 3, 5), Faction.FORSAKEN, SoldierEntity.Role.REGULAR, s.id()).hates(p)).append(", ");
				com.doctornowhere.survival.Survival.safeFor(p, 0);
				me.standing.clear();
				me.wanted.clear();
				SoldierEntity one = SoldierEntity.spawn(w, Mc.around(p, 0, 4), us, SoldierEntity.Role.REGULAR, s.id()), two = SoldierEntity.spawn(w, Mc.around(p, 1, 4), us, SoldierEntity.Role.REGULAR, s.id());
				var car = com.doctornowhere.entity.VehicleEntity.spawn(w, Mc.around(p, 0, 9), com.doctornowhere.entity.VehicleEntity.Kind.TANK, us, 0);
				boolean before = one.hates(p);
				one.damage(w, p.getDamageSources().playerAttack(p), 2);
				boolean mad = one.hates(p) || two.hates(p);
				int hit = me.standing.getOrDefault(us.id, 0);
				one.damage(w, p.getDamageSources().playerAttack(p), 9000);
				int dead = me.standing.getOrDefault(us.id, 0);
				car.hurt(5, p);
				int shot = me.standing.getOrDefault(us.id, 0);
				b.append(round).append(": hated before ").append(before).append(", mad ").append(mad).append(", ").append(hit).append(' ').append(dead).append(' ').append(shot).append(", wanted ").append(me.wanted.containsKey(us.id));
				boolean fine = !mad && shot == 0 && me.wanted.isEmpty();
				if (fine != (round == 1 || round == 2)) b.append(" WRONG");
				if (round == 1) { // those who have come to take the town still mind
					SoldierEntity foe = SoldierEntity.spawn(w, Mc.around(p, 2, 5), fight.attacker, SoldierEntity.Role.REGULAR, s.id());
					foe.attacker = true;
					foe.damage(w, p.getDamageSources().playerAttack(p), 2);
					b.append(", an attacker minds ").append(foe.hates(p));
					if (!foe.hates(p)) b.append(" WRONG");
					foe.discard();
				}
				two.discard();
				car.discard();
				b.append("; ");
			}
			com.doctornowhere.config.DnConfig.get().war.forgiveInBattle = true;
			me.standing.clear();
			me.wanted.clear();
			me.faction = was;
			p.changeGameMode(net.minecraft.world.GameMode.CREATIVE);
			return b.toString();
		});
		System.out.println("[war-test] friendly fire: " + said);
		check(!said.contains("WRONG"), said);
	}

	/** From the table and from the cell, with one word of whoever runs the server. */
	private void freed() {
		StringBuilder out = new StringBuilder();
		game.getServer().runOnServer(srv -> { // whoever is left over from the parts before this
			for (ServerPlayerEntity o : List.copyOf(srv.getPlayerManager().getPlayerList())) if (o.getGameProfile().name().equals("Friend") || o.getGameProfile().name().equals("Second")) srv.getPlayerManager().remove(o);
		});
		for (int round = 0; round < 2; round++) {
			go("village", "free_camps");
			server(p -> {
				p.changeGameMode(net.minecraft.world.GameMode.SURVIVAL);
				p.getInventory().clear();
				p.getInventory().insertStack(new ItemStack(ModItems.PISTOL));
				War.get().person(p).letGo = -1;
				War.get().person(p).kept.clear();
			});
			run("dn war do capture");
			for (int i = 0; i < 60 && !ask(p -> Cult.isIn(p)); i++) context.waitTicks(10);
			context.waitTicks(60);
			boolean there = ask(p -> Cult.isIn(p) && War.get().person(p).captive);
			run("dn free @s");
			context.waitTicks(100);
			context.runOnClient(c -> c.setScreen(null));
			String now = ask(p -> (Cult.isIn(p) || War.get().person(p).captive ? "still theirs" : "out") + ", " + p.getInventory().count(ModItems.PISTOL) + " pistol, y " + (int) p.getY() + (p.isAlive() ? "" : ", dead"));
			boolean tied = context.computeOnClient(c -> com.doctornowhere.client.ScreenEffects.held());
			boolean again = ask(p -> {
				SoldierEntity e = SoldierEntity.spawn(War.get().world, Mc.around(p, 0, 4), Faction.FORSAKEN, SoldierEntity.Role.REGULAR, -1);
				boolean t = Cult.captures(p, p.getDamageSources().mobAttack(e));
				e.discard();
				return t;
			});
			out.append("there ").append(there).append(", then ").append(now).append(", tied ").append(tied).append(", taken again ").append(again);
			if (!there || !now.startsWith("out, 1 pistol") || now.contains("dead") || tied || again) out.append(" WRONG");
			out.append("; ");
		}
		shot("away_from_the_cult");
		run("gamemode creative");
		System.out.println("[war-test] away from the cult: " + out);
		check(!out.toString().contains("WRONG"), out.toString());
	}

	private void cult() {
		go("village", "free_camps");
		server(p -> {
			p.changeGameMode(net.minecraft.world.GameMode.SURVIVAL);
			p.getInventory().clear();
			p.getInventory().insertStack(new ItemStack(ModItems.PISTOL));
		});
		run("dn war do capture");
		context.waitTicks(40);
		shot("cult_taken");
		for (int i = 0; i < 60 && !ask(p -> p.getEntityWorld().getRegistryKey().getValue().getPath().equals("cult")); i++) context.waitTicks(10);
		check(ask(p -> p.getEntityWorld().getRegistryKey().getValue().getPath().equals("cult")), "never arrived");
		settle(60);
		shot("cult_table");
		check(context.computeOnClient(c -> com.doctornowhere.client.ScreenEffects.held()), "should be tied down on the table");
		friend("Second");
		context.waitTicks(20);
		game.getServer().runOnServer(srv -> Cult.take(other(srv, "Second")));
		context.waitTicks(100);
		game.getServer().runOnServer(srv -> {
			ServerPlayerEntity f = other(srv, "Second");
			System.out.println("[war-test] the second one is at " + f.getEntityWorld().getRegistryKey().getValue() + " " + f.getBlockPos().toShortString());
			check(Cult.isIn(f) && Cult.inCell(f), "with the table taken, the second one should be waiting in a cell");
			srv.getPlayerManager().remove(f);
		});
		check(ask(p -> p.getInventory().count(ModItems.PISTOL)) == 0, "they let you keep the pistol");
		for (int i = 0; i < 12; i++) {
			context.waitTicks(100);
			boolean asking = context.computeOnClient(c -> c.currentScreen instanceof com.doctornowhere.client.screen.ChoiceScreen);
			if (i % 2 == 0 || asking) shot("cult_" + i + (asking ? "_choice" : ""));
			if (asking) context.runOnClient(c -> {
				c.setScreen(null);
				ClientWar.act("resist");
			});
			if (ask(p -> War.get().person(p).captive && p.squaredDistanceTo(Vec3d.ofBottomCenter(CultLayout.TABLE)) > 100 && p.getZ() > 19)) break;
		}
		// a friend who is caught while the table is taken waits in a cell of their own; they come for them afterwards
		settle(40);
		shot("cult_cell");
		check(ask(p -> War.get().person(p).captive && p.isAlive()), "should be a living prisoner");
		check(!context.computeOnClient(c -> com.doctornowhere.client.ScreenEffects.held()), "still tied down in the cell");
		// left alone in there with the guards walking past: nothing should happen
		for (int i = 0; i < 14; i++) {
			context.waitTicks(40);
			check(ask(p -> Cult.isIn(p) && Cult.inCell(p) && p.isAlive()), "did not stay in the cell: " + ask(p -> p.getEntityWorld().getRegistryKey().getValue() + " " + p.getBlockPos().toShortString()));
		}
		int guards = ask(p -> Mc.world(p).getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(90), e -> e.role().fights).size());
		float health = ask(p -> p.getHealth());
		System.out.println("[war-test] 28 seconds in the cell with " + guards + " guards about, health " + health);
		check(guards > 0, "there should be guards");
		check(ask(p -> Mc.world(p).getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(90), e -> e.getTarget() == p).isEmpty()), "a guard is after somebody who is locked up");
		// dying in the cell, whatever of, is not a way to the bottom of the pit
		server(p -> {
			p.setHealth(2);
			Survival.safeFor(p, 0);
			War.get().person(p).bleeding = true;
		});
		context.waitTicks(110);
		server(p -> p.damage(Mc.world(p), p.getDamageSources().starve(), 100F));
		context.waitTicks(20);
		check(ask(p -> Cult.isIn(p) && Cult.inCell(p) && p.isAlive() && War.get().person(p).captive), "dying in the cell should leave you in the cell: " + ask(p -> p.getEntityWorld().getRegistryKey().getValue().toString()));
		// caught outside it: carried back once, and only then the pit
		context.waitTicks(150);
		server(p -> {
			p.networkHandler.requestTeleport(CultLayout.HALL.getX() + 0.5, CultLayout.FLOOR, CultLayout.HALL.getZ() + 0.5, 0F, 0F);
			SoldierEntity g = Mc.world(p).getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(90), e -> e.role().fights).get(0);
			Survival.safeFor(p, 0);
			p.damage(Mc.world(p), p.getDamageSources().mobAttack(g), 100F);
		});
		context.waitTicks(30);
		check(ask(p -> Cult.isIn(p) && Cult.inCell(p) && p.isAlive()), "the first time they should carry you back");
		shot("cult_carried_back");
		// out through the door at the far end, with nobody looking
		server(p -> {
			p.setHealth(20);
			for (SoldierEntity e : Mc.world(p).getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(90), e -> true)) e.discard();
			BlockPos x = CultLayout.find('X', 0);
			p.networkHandler.requestTeleport(x.getX() - 3.5, x.getY(), x.getZ() + 0.5, -90F, 0F);
		});
		settle(30);
		shot("cult_way_out");
		server(p -> p.networkHandler.requestTeleport(CultLayout.find('X', 0).getX() + 0.5, CultLayout.FLOOR, CultLayout.find('X', 0).getZ() + 0.5, -90F, 0F));
		context.waitTicks(80);
		check(ask(p -> p.getEntityWorld().getRegistryKey() == net.minecraft.world.World.OVERWORLD), "the way up did not lead home");
		check(!ask(p -> War.get().person(p).captive), "still counted as a prisoner");
		shot("cult_free");
	}

	private void screens() {
		stage();
		context.runOnClient(c -> c.setScreen(new PresetScreen()));
		context.waitTicks(4);
		shot("preset");
		context.runOnClient(c -> c.setScreen(null));
		server(p -> com.doctornowhere.war.Notes.read(p, com.doctornowhere.war.Notes.item(com.doctornowhere.war.Notes.COUNT - 3)));
		context.waitTicks(6);
		shot("note");
		context.runOnClient(c -> c.setScreen(new com.doctornowhere.client.screen.WalkieScreen()));
		context.waitTicks(4);
		shot("walkie");
		context.runOnClient(c -> c.setScreen(null));
		server(p -> {
			ItemStack cam = new ItemStack(ModItems.CAMCORDER);
			com.doctornowhere.item.Attach.put(cam, "battery", 180);
			com.doctornowhere.item.Attach.put(cam, "on", 1);
			p.setStackInHand(Hand.MAIN_HAND, cam);
		});
		context.waitTicks(30);
		shot("camcorder");
		for (String e : new String[]{"shellshock", "taken", "figure"}) {
			context.runOnClient(c -> ScreenEffects.start(e, 120));
			context.waitTicks(20);
			shot("effect_" + e);
			context.runOnClient(c -> ScreenEffects.clear());
		}
		run("clear @s", "dn war do truce");
		context.waitTicks(60);
		shot("truce");
	}
}
