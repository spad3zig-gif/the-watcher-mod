package com.doctornowhere.sea;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;

import java.util.ArrayList;
import java.util.List;

/** Trains, and what is done to them. */
@SuppressWarnings("UnstableApiUsage")
public class SeaTests implements FabricClientGameTest {
	private interface Part {
		void run() throws Exception;
	}

	private ClientGameTestContext context;
	private TestSingleplayerContext game;
	private final List<String> failed = new ArrayList<>();
	private String[] some = {};
	/** Open, level ground. */
	private int fx, fy, fz;

	private static void check(boolean ok, String what) {
		if (!ok) throw new AssertionError(what);
	}

	private static void say(String s) {
		System.out.println("[sea-test] " + s);
	}

	private void part(String name, Part p) {
		if (some.length > 0 && java.util.Arrays.stream(some).noneMatch(name::contains)) return;
		long t = System.currentTimeMillis();
		try {
			reset();
			p.run();
			say(name + ": ok, " + (System.currentTimeMillis() - t) / 1000 + " s");
		} catch (Throwable e) {
			failed.add(name + ": " + e.getMessage());
			say(name + ": FAILED: " + e);
			e.printStackTrace(System.out);
			context.takeScreenshot("sea_failed_" + name.replace(' ', '_'));
		}
	}

	private void server(java.util.function.Consumer<ServerPlayerEntity> what) {
		game.getServer().runOnServer(s -> what.accept(s.getPlayerManager().getPlayerList().get(0)));
	}

	private <T> T ask(java.util.function.Function<ServerPlayerEntity, T> what) {
		return game.getServer().computeOnServer(s -> what.apply(s.getPlayerManager().getPlayerList().get(0)));
	}

	private void run(String... list) {
		for (String c : list) game.getServer().runCommand("execute as @p at @s run " + c);
	}

	private void look(double x, double y, double z, double tx, double ty, double tz) {
		server(p -> {
			if (p.getAbilities().allowFlying && !p.getAbilities().flying) {
				p.getAbilities().flying = true;
				p.sendAbilitiesUpdate();
			}
			double dx = tx - x, dy = ty - y - 1.62, dz = tz - z;
			p.networkHandler.requestTeleport(x, y, z, (float) Math.toDegrees(Math.atan2(-dx, dz)), (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))));
		});
	}

	private void reset() {
		server(p -> {
			for (var e : new ArrayList<>(War.get().world.getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(400), e -> !e.hasVehicle()))) e.discard();
			for (WatcherEntity w : List.copyOf(HorrorDirector.get().watchers())) w.discard();
		});
		run("gamemode creative", "attribute @s minecraft:max_health base set 400", "effect give @s minecraft:instant_health 1 20 true", "effect clear @s", "clear @s", "time set 6000", "dn war do heal");
		context.waitTicks(5);
	}

	private void shot(String name) {
		context.takeScreenshot("sea_" + name);
	}

	private void settle(int ticks) {
		context.waitTicks(ticks);
		for (int i = 0; i < 24 && !context.computeOnClient(c -> c.worldRenderer.isTerrainRenderComplete()); i++) context.waitTicks(10);
	}

	public void runTest(ClientGameTestContext c0) {
		String only = String.valueOf(System.getenv("WATCHER_ONLY"));
		if (!only.startsWith("sea")) return;
		if (only.contains(":")) some = only.substring(only.indexOf(':') + 1).split(",");
		context = c0;
		long started = System.currentTimeMillis();
		context.runOnClient(c -> {
			DnConfig.get().graphics.apply("medium");
			DnConfig.get().progression.enableRandomEvents = false;
			DnConfig.get().accessibility.noExtraDarkness = true;
			DnConfig.get().survival.opening = false;
			DnConfig.get().war.monstersOutsideTowns = false;
			DnConfig.get().monsters = new DnConfig.Monsters();
			DnConfig.get().monsters.byLand = false; // the same everywhere, as long as this is about something else
			c.options.getViewDistance().setValue(8);
		});
		try (TestSingleplayerContext g = Boolean.getBoolean("watcher.skipDedicated") ? com.doctornowhere.test.Worlds.create(context) : context.worldBuilder().setUseConsistentSettings(false).adjustSettings(w -> {
			w.setSeed("4242");
			w.setCheatsEnabled(true);
		}).create()) {
			game = g;
			settle(60);
			run("gamerule send_command_feedback false", "gamerule spawn_mobs false", "gamerule advance_time false", "gamerule advance_weather false", "gamerule natural_health_regeneration false", "time set 6000", "weather clear", "gamemode creative", "dn war sky clear");
			part("harbors", this::harbors);
			part("a landing", this::landing);
			part("a passage", this::passage);
			part("sinking", this::sinking);
			part("a blockade", this::blockade);
			part("a boat", this::boat);
			part("the chart", this::map);
			say("things that failed and were skipped: " + com.doctornowhere.util.Guard.failed());
			if (!com.doctornowhere.util.Guard.failed().isEmpty()) failed.add("skipped: " + com.doctornowhere.util.Guard.failed());
		}
		say("finished in " + (System.currentTimeMillis() - started) / 1000 + " s, " + failed.size() + " failed: " + failed);
		if (!failed.isEmpty()) throw new AssertionError("sea: " + failed);
	}

	// ----------------------------------------------------------------

	private Waters chart;
	private Waters.Harbor h;

	private void to(double u, double up, double v, double tu, double tup, double tv) {
		look(h.px(u, v), Waters.LEVEL + 1 + up, h.pz(u, v), h.px(tu, tv), Waters.LEVEL + 1 + tup, h.pz(tu, tv));
	}

	private void home() {
		if (chart == null) chart = ask(p -> Waters.wait(War.get()));
		if (h == null) {
			run("dn war sea goto");
			context.waitTicks(20);
			h = ask(p -> chart.harbors.values().stream().min(java.util.Comparator.comparingDouble(q -> Math.hypot(q.x() - p.getX(), q.z() - p.getZ()))).orElse(null));
		}
		if (h == null) throw new AssertionError("there is no harbor in this world");
		server(p -> {
			p.getAbilities().allowFlying = true;
			p.networkHandler.requestTeleport(h.x() + 0.5, Waters.LEVEL + 3, h.z() + 0.5, 0, 0);
		});
		context.waitTicks(20);
		run("dn war sea goto");
		for (int i = 0; i < 60 && ask(p -> War.get().save.sea.built.getOrDefault(h.site(), 0)) < Quay.PARTS; i++) context.waitTicks(20);
		BlockPos end = BlockPos.ofFloored(h.px(h.length(), 0), Waters.LEVEL, h.pz(h.length(), 0));
		for (int i = 0; i < 60 && !ask(p -> War.get().world.shouldTickEntityAt(end)); i++) context.waitTicks(20);
		check(ask(p -> War.get().save.sea.built.getOrDefault(h.site(), 0)) >= Quay.PARTS, "the harbor is not built: " + ask(p -> War.get().save.sea.built + " shut " + War.get().save.sea.shut));
	}

	private Ship ship() {
		return ask(p -> War.get().save.sea.ships.stream().filter(x -> x.from == h.site() || x.to == h.site()).min(java.util.Comparator.comparingInt(x -> x.seen != null ? 0 : x.from == h.site() ? 1 : 2)).orElse(null));
	}

	private String now(Ship x) {
		return ask(p -> x.state + " " + x.load + " from " + x.from + " to " + x.to + (x.back ? " (back)" : "") + String.format(" s %.0f v %.2f wait %.0f hull %.0f", x.s, x.v, x.wait, x.hull) + (x.seen == null ? ", nobody sees it" : ", at " + (int) x.seen.getX() + " " + (int) x.seen.getY() + " " + (int) x.seen.getZ() + " with " + x.seen.getPassengerList().size()));
	}

	private void harbors() {
		long t = System.nanoTime();
		chart = ask(p -> Waters.wait(War.get()));
		say(chart.harbors.size() + " harbors of " + ask(p -> War.get().map.sites.size()) + " towns, found out in " + chart.took + " ms");
		check(!chart.harbors.isEmpty(), "no city lies on a coast");
		int ways = 0, over = 0, none = 0, beaches = 0;
		double far = 0;
		for (var a : chart.harbors.values()) {
			if (a.beach()) beaches++;
			for (var b : chart.harbors.values()) if (a.site() < b.site() && a.body() == b.body() && Math.hypot(a.x() - b.x(), a.z() - b.z()) < 5000) {
				var c = chart.course(a.site(), b.site(), false);
				if (c == null) none++;
				else {
					ways++;
					far = Math.max(far, c.length());
					for (double s = 0; s < c.length(); s += 16) if (!chart.wet(c.at(s)[0], c.at(s)[1])) {
						int ground = chart.floor((int) c.at(s)[0], (int) c.at(s)[1]);
						if (ground < 60) continue;
						say("  a way from " + a.site() + " to " + b.site() + " goes over land at " + (int) c.at(s)[0] + " " + (int) c.at(s)[1] + ", height " + ground + ", " + (int) s + " of " + (int) c.length());
						over++;
						break;
					}
				}
			}
		}
		say(ways + " ways between them, " + none + " that nobody found, the longest " + (int) far + " blocks; " + beaches + " with a beach; " + (System.nanoTime() - t) / 1000000 + " ms for all of it");
		check(over == 0, over + " ships would sail over land");
		int trade = ask(p -> (int) chart.harbors.keySet().stream().filter(q -> Sea.trade(War.get(), q)).count());
		say(trade + " harbors have somebody to trade with");
		home();
		say("the slowest piece took " + String.format("%.1f", Sea.slowest()) + " ms; " + h);
		to(-26, 16, 24, 12, 0, 0);
		settle(40);
		shot("harbor_land");
		to(h.length() + 24, 9, 22, 0, 2, 0);
		settle(30);
		shot("harbor_sea");
		to(-4, 1.4, 1, 30, 1, 0);
		settle(20);
		shot("harbor_pier");
	}

	private void passage() {
		home();
		run("dn war sea ship");
		context.waitTicks(30);
		Ship x = ship();
		check(x != null && ask(p -> x.seen != null), "there is no ship");
		to(h.length() - 2, 3.5, -9, h.length() - 13, 2, 6);
		settle(20);
		shot("ship_pier");
		server(p -> Sea.board(p));
		context.waitTicks(15);
		shot("ship_board");
		context.runOnClient(c -> c.setScreen(null));
		run("gamemode survival", "give @s minecraft:emerald 6");
		String said = ask(p -> Sea.climb(p, x.seen));
		check(said != null, "it does not let anybody on");
		boolean on = ask(p -> p.startRiding(x.seen));
		say("on board: " + on + ", \"" + said + "\"; " + now(x));
		check(on, "nobody can sit on it");
		run("dn war sea go");
		int home = h.site();
		double most = 0;
		for (int i = 0; i < 26; i++) {
			context.waitTicks(40);
			most = Math.max(most, ask(p -> x.v));
			if (i == 8) shot("ship_leaves");
			if (i == 25) shot("ship_at_sea");
			if (i % 6 == 5) say("  " + now(x) + ", the player rides: " + ask(p -> p.hasVehicle()));
		}
		check(ask(p -> x.state == Ship.State.SAILING && x.s > 90), "it does not move: " + now(x));
		check(ask(p -> p.getVehicle() == x.seen && x.seen != null), "the player has fallen off");
		boolean there = false, open = false;
		for (int i = 0; i < 420 && !there; i++) { // the whole way, like a passenger
			context.waitTicks(20);
			if (!open && ask(p -> War.get().save.sea.open.size() > 20)) {
				open = true;
				shot("ship_bridge");
			}
			there = ask(p -> x.state == Ship.State.LYING && x.from != home);
			if (i % 40 == 39) say("  " + now(x) + ", rides " + ask(p -> p.hasVehicle()));
		}
		settle(30);
		shot("ship_arrives");
		say("fastest " + String.format("%.2f", most) + "; " + now(x) + "; the player is on it: " + ask(p -> p.hasVehicle()));
		int left = ask(p -> War.get().save.sea.open.size());
		say("a bridge on the way was opened: " + open + ", pieces that are still missing: " + left);
		check(there, "it never arrives");
		check(ask(p -> p.hasVehicle()), "it arrives without its passenger");
		run("ride @s dismount");
		run("gamemode creative");
	}

	private void sinking() {
		home();
		run("dn war sea ship", "dn war sea go");
		Ship x = ship();
		context.waitTicks(260);
		to(h.length() + 6, 9, -14, h.length() + 10, 1, 8);
		context.waitTicks(10);
		check(ask(p -> x.seen != null), "nobody sees it: " + now(x));
		run("dn war sea sink");
		context.waitTicks(40);
		shot("ship_hit");
		context.waitTicks(150);
		shot("ship_sinks");
		context.waitTicks(280);
		int boats = ask(p -> War.get().world.getEntitiesByClass(net.minecraft.entity.vehicle.ChestBoatEntity.class, p.getBoundingBox().expand(90), e -> true).size());
		boolean gone = ask(p -> !War.get().save.sea.ships.contains(x));
		say("gone: " + gone + ", " + boats + " boats with things in them float about");
		check(gone && boats > 0, "it does not sink");
	}

	private void blockade() {
		home();
		run("dn war sea blockade");
		Ship.Blockade b = ask(p -> Sea.blocked(War.get(), h.site()));
		check(b != null, "nobody comes");
		to(h.length() + 1, 1.2, 0, h.length() + 60, 0, 0);
		settle(60);
		check(ask(p -> b.seen != null), "nobody sees the boats");
		shot("blockade");
		String where = ask(p -> java.util.Arrays.stream(b.seen).map(v -> v == null ? "none" : (int) v.getX() + " " + (int) v.getY() + " " + (int) v.getZ() + ", " + (int) v.distanceTo(p) + " away, " + v.getPassengerList().size() + " on it").toList().toString());
		run("gamemode survival");
		server(p -> War.get().outrage(p, Faction.at(b.by), 600));
		float before = ask(p -> p.getHealth());
		context.waitTicks(500);
		float after = ask(p -> p.getHealth());
		shot("blockade_fire");
		say("boats at " + where + "; they shot " + before + " -> " + after);
		int had = ask(p -> com.doctornowhere.survival.Life.count(p, net.minecraft.item.Items.EMERALD));
		server(p -> {
			for (var v : b.seen) if (v != null) v.damage(War.get().world, War.get().world.getDamageSources().explosion(null, p), 400);
		});
		context.waitTicks(20);
		shot("blockade_hit");
		context.waitTicks(80);
		boolean over = ask(p -> Sea.blocked(War.get(), h.site()) == null);
		int paid = ask(p -> com.doctornowhere.survival.Life.count(p, net.minecraft.item.Items.EMERALD)) - had;
		say("over: " + over + ", paid " + paid);
		run("gamemode creative");
		check(over, "it goes on without boats");
		check(paid > 0, "nobody pays");
		check(after < before, "they do not shoot");
	}

	private void boat() {
		home();
		run("dn war sea boat");
		context.waitTicks(10);
		to(h.length() - 2, 2, -9, h.length() - 6, 0, -4);
		settle(10);
		var v = ask(p -> War.get().world.getEntitiesByClass(com.doctornowhere.entity.VehicleEntity.class, p.getBoundingBox().expand(40), e -> e.kind() == com.doctornowhere.entity.VehicleEntity.Kind.PATROL && e.ours).stream().findFirst().orElse(null));
		check(v != null, "there is no boat");
		shot("boat_pier");
		run("gamemode survival", "give @s doctor_nowhere:rounds 64");
		Vec3d a = ask(p -> Mc.pos(v));
		check(ask(p -> p.startRiding(v)), "nobody can sit in it");
		server(p -> v.setYaw((float) Math.toDegrees(Math.atan2(-h.dx(), h.dz()))));
		context.getInput().holdKey(o -> o.forwardKey);
		context.waitTicks(120);
		shot("boat_goes");
		context.getInput().holdKey(o -> o.rightKey);
		context.waitTicks(40);
		context.getInput().releaseKey(o -> o.rightKey);
		context.getInput().holdKey(o -> o.jumpKey);
		context.waitTicks(20);
		shot("boat_shoots");
		context.getInput().releaseKey(o -> o.jumpKey);
		context.getInput().releaseKey(o -> o.forwardKey);
		Vec3d b = ask(p -> Mc.pos(v));
		say("went " + (int) a.distanceTo(b) + " blocks, height " + String.format("%.2f -> %.2f", a.y, b.y) + ", hull " + ask(p -> v.health()) + ", rides " + ask(p -> p.hasVehicle()));
		run("ride @s dismount", "gamemode creative");
		server(p -> v.discard());
		check(a.distanceTo(b) > 25, "it does not go anywhere");
		check(Math.abs(b.y - 62.9) < 0.6, "it does not float");
	}

	private void landing() {
		home();
		var c = ask(p -> com.doctornowhere.campaign.Campaign.get());
		int[] ids = ask(p -> {
			War war = War.get();
			for (var a : chart.harbors.values()) for (var b : chart.harbors.values()) {
				if (a == b || a.body() != b.body() || !b.beach() || Math.hypot(a.x() - b.x(), a.z() - b.z()) > 3500 || Math.hypot(a.x() - b.x(), a.z() - b.z()) < 520 || chart.course(a.site(), b.site(), true) == null) continue;
				var sa = war.map.byId(a.site());
				var sb = war.map.byId(b.site());
				Faction f = war.owner(sa), foe = null;
				for (Faction o : Faction.EVERY) if (War.rivals(o, f) && o != Faction.FORSAKEN) foe = o;
				if (foe == null) continue;
				war.town(sb).owner = foe.ordinal();
				war.town(sa).overrun = war.town(sb).overrun = false;
				war.save.sea.ships.clear();
				war.save.sea.blockades.clear();
				for (var l : war.save.rails.values()) l.closed = true; // this is about ships
				if (war.save.day % 2 == 1) war.save.day++;
				Ship x = Sea.commission(war, a.site(), f);
				x.wait = 200;
				var y = c.raise(f, sa, 60);
				if (y == null) continue;
				String wrong = c.send(y, sb, com.doctornowhere.campaign.Army.Order.MARCH);
				if (wrong != null) {
					say("  " + wrong);
					continue;
				}
				
				return new int[]{x.id, y.id, b.site()};
			}
			return null;
		});
		check(ids != null, "nobody to send");
		boolean sailed = false, landed = false;
		int took = 0;
		for (; took < 900 && !landed; took += 10) {
			context.waitTicks(200);
			Ship x = ask(p -> Sea.ship(War.get(), ids[0]));
			String s = x == null ? "no ship" : now(x);
			boolean on = ask(p -> c.army(ids[1]) != null && c.army(ids[1]).ship >= 0);
			sailed |= on && x != null && ask(p -> x.state == Ship.State.SAILING);
			if (sailed && !on) landed = true;
			if (took % 100 == 0 || landed) say("  " + took + " s: " + s + "; the army " + ask(p -> c.army(ids[1]) == null ? "is gone" : c.army(ids[1]).order + " at " + (int) c.army(ids[1]).x + " " + (int) c.army(ids[1]).z + ", ship " + c.army(ids[1]).ship) + "; " + ask(p -> Sea.why));
		}
		var b = chart.harbors.get(ids[2]);
		double off = ask(p -> c.army(ids[1]) == null ? 1e9 : Math.hypot(c.army(ids[1]).x - b.beachX(), c.army(ids[1]).z - b.beachZ()));
		say("by sea: " + sailed + ", ashore after " + took + " s, " + (int) off + " blocks from the beach");
		check(sailed && landed && off < 160, "they did not land");
	}

	private void map() {
		home();
		run("dn war sea blockade");
		server(p -> {
			for (var s : War.get().map.sites) War.get().person(p).seen.add(s.id());
			for (Ship x : War.get().save.sea.ships) x.wait = 0;
		});
		context.waitTicks(200);
		run("gamemode survival", "item replace entity @s weapon.mainhand with doctor_nowhere:war_map");
		server(p -> com.doctornowhere.survival.Life.open(p, "map"));
		context.waitTicks(140);
		shot("map");
		say(ask(p -> Sea.map(War.get(), s -> true).toString().length() + " characters of chart, " + War.get().save.sea.ships.size() + " ships"));
		context.runOnClient(c -> c.setScreen(null));
	}
}
