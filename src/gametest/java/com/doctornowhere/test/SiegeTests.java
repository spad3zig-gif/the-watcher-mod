package com.doctornowhere.test;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.Creature;
import com.doctornowhere.entity.Instinct;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.Legends;
import com.doctornowhere.war.NestRaid;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarSave;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** A night when they come for a town. */
@SuppressWarnings("UnstableApiUsage")
public class SiegeTests implements FabricClientGameTest {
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
		System.out.println("[siege-test] " + s);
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
			context.takeScreenshot("siege_failed_" + name.replace(' ', '_'));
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
			double dx = tx - x, dy = ty - y - 1.62, dz = tz - z;
			p.networkHandler.requestTeleport(x, y, z, (float) Math.toDegrees(Math.atan2(-dx, dz)), (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))));
		});
	}

	/** Turns the player to a monster, as anybody would. */
	private void face(WatcherEntity w) {
		server(p -> {
			double dx = w.getX() - p.getX(), dy = w.getY() + w.getHeight() * 0.5 - p.getEyeY(), dz = w.getZ() - p.getZ();
			p.networkHandler.requestTeleport(p.getX(), p.getY(), p.getZ(), (float) Math.toDegrees(Math.atan2(-dx, dz)), (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))));
		});
		context.waitTicks(2);
	}

	private void shot(String name) {
		context.takeScreenshot("siege_" + name);
	}

	private void settle(int ticks) {
		context.waitTicks(ticks);
		for (int i = 0; i < 24 && !context.computeOnClient(c -> c.worldRenderer.isTerrainRenderComplete()); i++) context.waitTicks(10);
	}

	private double ms() {
		return game.getServer().computeOnServer(s -> s.getAverageTickTime() * 1.0);
	}

	private void reset() {
		if (ask(p -> com.doctornowhere.war.Horde.current() != null)) return; // in the middle of one
		server(p -> {
			for (WatcherEntity w : List.copyOf(HorrorDirector.get().watchers())) w.discard();
			for (var e : War.get().world.iterateEntities()) if (e instanceof WatcherEntity || e instanceof com.doctornowhere.entity.GiantEntity || e instanceof SoldierEntity && com.doctornowhere.war.Horde.current() == null) e.discard();
		});
		run("gamemode survival", "attribute @s minecraft:max_health base set 400", "effect give @s minecraft:instant_health 1 20 true", "effect clear @s", "clear @s", "time set 6000", "dn war do heal");
		server(p -> p.setHealth(p.getMaxHealth()));
		look(fx + 0.5, fy, fz + 0.5, fx + 0.5, fy + 1.6, fz + 20);
		context.waitTicks(10);
	}

	/** Counted from the middle of the field. */
	private void fill(int x0, int y0, int z0, int x1, int y1, int z1, net.minecraft.block.Block b) {
		for (BlockPos p : BlockPos.iterate(fx + x0, fy + y0, fz + z0, fx + x1, fy + y1, fz + z1)) War.get().world.setBlockState(p, b.getDefaultState(), 2 | 16);
	}

	private Vec3d ground(ServerPlayerEntity p, double dx, double dz) {
		double x = fx + 0.5 + dx, z = fz + 0.5 + dz;
		return new Vec3d(x, War.get().world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z)), z);
	}

	private WatcherEntity send(Creature c, double dx, double dz, WatcherEntity.Mode mode) {
		WatcherEntity w = ask(p -> HorrorDirector.get().spawn(p, c, ground(p, dx, dz), mode, 20 * 200, true));
		check(w != null, c.id + " did not come");
		check(ask(p -> w.real() && w.instinct() != null), c.id + " has no instincts");
		return w;
	}

	private String of(WatcherEntity w) {
		return ask(p -> w.isRemoved() ? "gone" : !w.isAlive() ? "dead" : w.instinct().state() + " aware " + (int) w.instinct().awareness() + " at " + String.format("%.1f", w.distanceTo(p)) + ", doing " + w.busyWith() + (w.low() ? ", low" : "") + (w.over() ? ", on the ceiling" : "") + (w.clinging() ? ", climbing" : "") + ", health " + (int) w.getHealth() + ", from " + (int) (p.getX() - fx) + " " + (int) (p.getY() - fy) + " " + (int) (p.getZ() - fz) + " to " + (int) (w.getX() - fx) + " " + (int) (w.getY() - fy) + " " + (int) (w.getZ() - fz));
	}

	private Instinct.State state(WatcherEntity w) {
		return ask(p -> w.isRemoved() || !w.isAlive() ? null : w.instinct().state());
	}

	private float health() {
		return ask(ServerPlayerEntity::getHealth);
	}

	@Override
	public void runTest(ClientGameTestContext c0) {
		String only = String.valueOf(System.getenv("WATCHER_ONLY"));
		if (!only.equals("null") && !only.isEmpty() && !only.startsWith("siege")) return;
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
		try (TestSingleplayerContext g = Boolean.getBoolean("watcher.skipDedicated") ? Worlds.create(context) : context.worldBuilder().setUseConsistentSettings(false).adjustSettings(w -> {
			w.setSeed("4242");
			w.setCheatsEnabled(true);
		}).create()) {
			game = g;
			settle(60);
			run("gamerule send_command_feedback false", "gamerule spawn_mobs false", "gamerule advance_time false", "gamerule advance_weather false", "gamerule natural_health_regeneration false", "time set 6000", "weather clear", "gamemode creative", "dn war sky clear");
			server(p -> {
				War war = War.get();
				int[] best = {600, 600};
				double near = 1e9;
				for (int x = -1200; x <= 1200; x += 60) for (int z = -1200; z <= 1200; z += 60) if (war.map.near(x, z, 230) == null && Math.hypot(x - p.getX(), z - p.getZ()) < near) {
					near = Math.hypot(x - p.getX(), z - p.getZ());
					best = new int[]{x, z};
				}
				fx = best[0];
				fz = best[1];
				fy = 150;
			});
			for (int x = -88; x < 88; x += 16) { // a strip at a time
				int from = x;
				server(p -> {
					fill(from, -1, -88, from + 15, -1, 88, net.minecraft.block.Blocks.GRASS_BLOCK);
					fill(from, -2, -88, from + 15, -2, 88, net.minecraft.block.Blocks.DIRT);
				});
				context.waitTicks(1);
			}
			server(p -> {
				p.networkHandler.requestTeleport(fx + 0.5, fy + 0.1, fz + 0.5, 0, 0);
			});
			settle(40);
			server(p -> say("the field is at " + fx + " " + fy + " " + fz + ", top " + War.get().world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, fx, fz) + " and " + War.get().world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, fx, fz + 80) + ", " + War.get().world.getBiome(new BlockPos(fx, fy, fz)).getIdAsString()));
			part("a giant", this::giant);
			part("in its hand", this::hand);
			part("the other one", this::ditcher);
			part("the signs", this::signs);
			part("the wall", this::wall);
			part("the people", this::people);
			part("it holds", this::holds);
			part("a village", this::village);
			part("it is lost", this::lost);
			say("things that failed and were skipped: " + com.doctornowhere.util.Guard.failed());
			if (!com.doctornowhere.util.Guard.failed().isEmpty()) failed.add("skipped: " + com.doctornowhere.util.Guard.failed());
		}
		say("finished in " + (System.currentTimeMillis() - started) / 1000 + " s, " + failed.size() + " failed: " + failed);
		if (!failed.isEmpty()) throw new AssertionError("sieges: " + failed);
	}

	// ----------------------------------------------------------------

	private com.doctornowhere.entity.GiantEntity giant(com.doctornowhere.entity.GiantEntity.Kind k, double dz) {
		return ask(p -> {
			var g = com.doctornowhere.entity.ModEntities.giant(k).create(War.get().world, net.minecraft.entity.SpawnReason.EVENT);
			g.refreshPositionAndAngles(fx + 0.5, fy, fz + 0.5 + dz, 180, 0);
			g.setBodyYaw(180);
			g.setHeadYaw(180);
			War.get().world.spawnEntity(g);
			return g;
		});
	}

	private void shoot(com.doctornowhere.entity.GiantEntity g, boolean heart, com.doctornowhere.item.GunItem.Kind gun, int times) {
		server(p -> {
			for (int i = 0; i < times; i++) {
				Vec3d eye = p.getEyePos(), at = heart ? g.heart() : Mc.pos(g).add(0, 2.5, 0);
				com.doctornowhere.war.Ballistics.shoot(War.get().world, p, eye, at.subtract(eye).normalize(), gun, 0, 1F, false);
			}
		});
	}

	private void watch(com.doctornowhere.entity.GiantEntity g, String name) {
		server(p -> {
			double dx = g.getX() - p.getX(), dy = g.getY() + g.getHeight() * 0.55 - p.getEyeY(), dz = g.getZ() - p.getZ();
			p.networkHandler.requestTeleport(p.getX(), p.getY(), p.getZ(), (float) Math.toDegrees(Math.atan2(-dx, dz)), (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))));
		});
		if (name == null) return;
		context.waitTicks(2);
		shot(name);
	}

	private void giant() {
		run("gamemode creative");
		server(p -> {
			for (int i = 0; i < 6; i++) SoldierEntity.spawn(War.get().world, ground(p, -5 + i * 2, 16), Faction.NINTH_DIVISION, SoldierEntity.Role.REGULAR, -3);
		});
		look(fx + 24, fy, fz + 20, fx, fy + 8, fz + 24);
		var g = giant(com.doctornowhere.entity.GiantEntity.Kind.THE_STEEPLE, 46);
		server(p -> g.orders = new Vec3d(fx, fy, fz));
		Set<Integer> did = new java.util.TreeSet<>();
		boolean held = false;
		double most = 0;
		Vec3d last = ask(p -> Mc.pos(g));
		for (int i = 0; i < 150; i++) {
			context.waitTicks(4);
			int act = ask(p -> g.act());
			Vec3d now = ask(p -> Mc.pos(g));
			most = Math.max(most, now.distanceTo(last) / 4);
			last = now;
			if (did.add(act) || i == 8) watch(g, "steeple_does_" + act + "_" + i);
			if (act == com.doctornowhere.entity.GiantEntity.GRAB && ask(p -> !g.getPassengerList().isEmpty()) && !held) {
				held = true;
				context.waitTicks(16);
				watch(g, "steeple_holds");
			}
		}
		say("the steeple did " + did + ", held somebody " + held + ", " + String.format("%.2f", most) + " blocks a tick at most, " + ask(p -> War.get().world.getEntitiesByClass(SoldierEntity.class, g.getBoundingBox().expand(60), SoldierEntity::isAlive).size()) + " of 6 soldiers left");
		check(did.size() >= 3, "it does nothing: " + did);
		// where it hurts
		float a = ask(p -> g.getHealth());
		shoot(g, false, com.doctornowhere.item.GunItem.Kind.RIFLE, 1);
		float b = ask(p -> g.getHealth());
		shoot(g, true, com.doctornowhere.item.GunItem.Kind.RIFLE, 1);
		float c = ask(p -> g.getHealth());
		say(String.format("a rifle in the leg costs it %.1f, in the bell %.1f of %.0f", a - b, b - c, ask(p -> g.getMaxHealth())));
		check(b - c > (a - b) * 2.5, "it does not matter where it is hit");
		for (int i = 0; i < 40 && ask(p -> g.act()) != com.doctornowhere.entity.GiantEntity.KNEEL; i++) {
			shoot(g, false, com.doctornowhere.item.GunItem.Kind.SNIPER, 1);
			context.waitTicks(2);
		}
		check(ask(p -> g.act()) == com.doctornowhere.entity.GiantEntity.KNEEL, "it never goes down on its knee");
		context.waitTicks(50);
		watch(g, "steeple_kneels");
		int n = 0;
		while (n++ < 200 && ask(p -> !g.isDead())) {
			shoot(g, true, com.doctornowhere.item.GunItem.Kind.RIFLE, 2);
			context.waitTicks(1);
		}
		say("it took " + n * 2 + " rifle bullets in the bell to finish it");
		for (int i = 0; i < 5; i++) {
			context.waitTicks(12);
			watch(g, "steeple_falls_" + i);
		}
		check(ask(p -> g.isDead() && !g.isRemoved()), "it does not lie there");
	}

	private void hand() {
		run("gamemode survival");
		var g = giant(com.doctornowhere.entity.GiantEntity.Kind.THE_STEEPLE, 26);
		float before = health();
		boolean held = false, hit = false;
		Set<Integer> did = new java.util.TreeSet<>();
		for (int i = 0; i < 400 && !held; i++) {
			context.waitTicks(3);
			did.add(ask(p -> g.act()));
			held = ask(p -> p.getVehicle() == g);
			if (i % 10 == 0 && !held) watch(g, i == 20 ? "over_you" : null);
		}
		if (held) {
			context.waitTicks(14);
			shot("in_its_hand");
			double up = ask(p -> p.getY() - fy);
			context.waitTicks(80);
			hit = health() < before;
			say("it picked the player up, " + String.format("%.1f", up) + " blocks high, and threw them: " + ask(p -> p.getVehicle() == null) + ", health " + before + " -> " + health());
			check(ask(p -> p.getVehicle() == null), "it never lets go");
		}
		say("it did " + did + ", health " + before + " -> " + health());
		server(p -> g.discard());
		check(held, "it never gets hold of anybody");
		check(hit || health() < before, "it does not hurt");
	}

	private void ditcher() {
		run("gamemode creative");
		server(p -> {
			fill(-6, 0, 22, 6, 5, 23, net.minecraft.block.Blocks.STONE_BRICKS);
			for (int i = 0; i < 6; i++) SoldierEntity.spawn(War.get().world, ground(p, -5 + i * 2, 12), Faction.NINTH_DIVISION, SoldierEntity.Role.REGULAR, -3);
		});
		look(fx + 22, fy, fz + 16, fx, fy + 4, fz + 26);
		var g = giant(com.doctornowhere.entity.GiantEntity.Kind.THE_DITCHER, 44);
		server(p -> g.orders = new Vec3d(fx, fy, fz));
		Set<Integer> did = new java.util.TreeSet<>();
		for (int i = 0; i < 150; i++) {
			context.waitTicks(4);
			int act = ask(p -> g.act());
			if (did.add(act) || i % 40 == 30) watch(g, "ditcher_does_" + act + "_" + i);
		}
		int left = ask(p -> {
			int n = 0;
			for (BlockPos q : BlockPos.iterate(fx - 6, fy, fz + 22, fx + 6, fy + 5, fz + 23)) if (!War.get().world.getBlockState(q).isAir()) n++;
			return n;
		});
		say("the ditcher did " + did + ", and of a wall of 156 stones " + left + " are left");
		server(p -> g.discard());
		check(did.size() >= 3, "it does nothing: " + did);
		check(left < 130, "it does not dig");
	}

	private com.doctornowhere.war.WarMap.Site town;

	private com.doctornowhere.war.Horde begin(String size, int hurry) {
		run("gamemode creative", "time set 13500", "dn war goto " + size);
		settle(80);
		town = ask(p -> War.get().siteAt(p));
		check(town != null, "not in a town");
		context.waitTicks(200); // until people are there
		check(ask(p -> com.doctornowhere.war.Horde.start(War.get(), town, hurry)), "they do not come");
		return ask(p -> com.doctornowhere.war.Horde.current());
	}

	private void over(double back, double up) {
		var h = ask(p -> com.doctornowhere.war.Horde.current());
		if (h == null) return;
		server(p -> {
			p.getAbilities().flying = true;
			p.sendAbilitiesUpdate();
			double r = town.size().radius - back, y = War.get().map.height(War.get().world, town) + up;
			p.networkHandler.requestTeleport(town.x() + Math.cos(h.angle) * r, y, town.z() + Math.sin(h.angle) * r, (float) Math.toDegrees(h.angle) - 90, 22);
		});
		context.waitTicks(6);
	}

	private void signs() {
		var h = begin("city", 6);
		over(26, 16);
		for (int i = 0; i < 24 && ask(p -> h.stage()) == com.doctornowhere.war.Horde.Stage.SIGNS; i++) {
			context.waitTicks(20);
			if (i == 2 || i == 12) shot("signs_" + i);
		}
		say(ask(p -> h.describe()));
		check(ask(p -> h.stage()) == com.doctornowhere.war.Horde.Stage.WALL, "after the signs nothing comes");
		check(ask(p -> h.shelters.size()) >= 2 && ask(p -> h.giants.size()) == 1, "no shelters, or no giant");
		for (int i = 0; i < 6; i++) {
			context.waitTicks(20);
			shot("film_" + i);
		}
	}

	private void wall() {
		var h = ask(p -> com.doctornowhere.war.Horde.current());
		check(h != null, "it is over already");
		run("gamemode creative");
		server(p -> p.changeGameMode(net.minecraft.world.GameMode.CREATIVE));
		context.runOnClient(c -> c.setScreen(null));
		over(20, 15);
		int most = 0;
		for (int i = 0; i < 200 && ask(p -> h.stage()) == com.doctornowhere.war.Horde.Stage.WALL; i++) {
			context.waitTicks(20);
			most = Math.max(most, ask(p -> (int) HorrorDirector.get().watchers().size()));
			if (i % 20 == 5) {
				say("  " + ask(p -> h.describe()) + String.format(", %.1f ms", ms()));
				over(20, 15);
				shot("wall_" + i);
			}
		}
		shot("breach");
		say("the wall: " + ask(p -> h.describe()) + ", at most " + most + " at once");
		check(ask(p -> h.stage()) == com.doctornowhere.war.Horde.Stage.STREETS, "the wall stands for ever");
	}

	private void people() {
		var h = ask(p -> com.doctornowhere.war.Horde.current());
		check(h != null && ask(p -> h.stage()) == com.doctornowhere.war.Horde.Stage.STREETS, "nobody is in the streets");
		context.runOnClient(c -> c.setScreen(null));
		int before = ask(p -> h.safe());
		boolean led = false;
		for (int s = 0; s < 3; s++) {
			int k = s;
			Vec3d at = ask(p -> k < h.shelters.size() && h.shelters.get(k).people() > 0 ? h.shelters.get(k).at : null);
			if (at == null) continue;
			server(p -> {
				p.getAbilities().flying = false;
				p.sendAbilitiesUpdate();
				p.networkHandler.requestTeleport(at.x, at.y, at.z, 0, 0);
			});
			context.waitTicks(40);
			led = true;
			Vec3d hall = ask(p -> h.hall());
			for (int i = 1; i <= 12; i++) { // a slow walk to the middle
				double f = i / 12.0;
				server(p -> p.networkHandler.requestTeleport(at.x + (hall.x - at.x) * f, at.y, at.z + (hall.z - at.z) * f, 0, 0));
				context.waitTicks(26);
				if (i == 5) shot("leading_" + k);
			}
			context.waitTicks(80);
		}
		say("led " + led + ", safe " + before + " -> " + ask(p -> h.safe()) + "; " + ask(p -> h.describe()));
		check(led && ask(p -> h.safe()) > before, "nobody arrives in the hall");
		over(town.size().radius * 0.6, 20);
		for (int i = 0; i < 3; i++) {
			context.waitTicks(60);
			shot("streets_" + i);
		}
	}

	private void holds() {
		var h = ask(p -> com.doctornowhere.war.Horde.current());
		check(h != null, "it is over already");
		run("gamemode survival", "effect give @s minecraft:resistance 600 4 true", "clear @s");
		server(p -> h.finish(true));
		context.waitTicks(40);
		int money = ask(p -> com.doctornowhere.survival.Life.count(p, net.minecraft.item.Items.EMERALD));
		say("held: paid " + money + ", " + ask(p -> War.get().save.news.get(War.get().save.news.size() - 1)));
		shot("held");
		check(money >= 12, "nobody is paid");
		check(ask(p -> !War.get().town(town).overrun), "it is lost although it held");
		server(p -> com.doctornowhere.war.Horde.clear());
	}

	private void village() {
		var h = begin("village", 12);
		for (int i = 0; i < 40; i++) {
			context.waitTicks(20);
			if (i == 14 || i == 30) {
				say("  " + ask(p -> h.describe()));
				shot("village_" + i);
			}
		}
		check(ask(p -> h.stage()) != com.doctornowhere.war.Horde.Stage.SIGNS && ask(p -> h.giants.isEmpty()), "a village is not like that");
	}

	private void lost() {
		var h = ask(p -> com.doctornowhere.war.Horde.current());
		check(h != null, "it is over already");
		server(p -> h.finish(false));
		context.waitTicks(40);
		boolean gone = ask(p -> War.get().town(town).overrun);
		say("lost: overrun " + gone + ", " + ask(p -> War.get().save.news.get(War.get().save.news.size() - 1)));
		server(p -> com.doctornowhere.war.Horde.clear());
		check(gone, "nothing happens when it is lost");
	}
}
