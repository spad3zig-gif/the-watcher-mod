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

/** Monsters that are really there: what they notice, how they move, what they do when it goes wrong. */
@SuppressWarnings("UnstableApiUsage")
public class BeastTests implements FabricClientGameTest {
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
		System.out.println("[beast-test] " + s);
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
			context.takeScreenshot("beast_failed_" + name.replace(' ', '_'));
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
		context.takeScreenshot("beast_" + name);
	}

	private void settle(int ticks) {
		context.waitTicks(ticks);
		for (int i = 0; i < 24 && !context.computeOnClient(c -> c.worldRenderer.isTerrainRenderComplete()); i++) context.waitTicks(10);
	}

	private void reset() {
		server(p -> {
			for (WatcherEntity w : List.copyOf(HorrorDirector.get().watchers())) w.discard();
			for (var e : War.get().world.iterateEntities()) if (e instanceof WatcherEntity || e instanceof SoldierEntity) e.discard();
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
		if (!only.equals("null") && !only.isEmpty() && !only.startsWith("beast")) return;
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
			// a few things to be behind
			server(p -> {
				for (int[] t : new int[][]{{-14, 20}, {12, 24}, {-22, 6}, {20, 4}, {-9, 38}, {17, 42}, {2, -16}, {-18, -12}, {24, -20}, {-30, 28}, {32, 30}}) fill(t[0], 0, t[1], t[0] + 2, 4, t[1] + 1, net.minecraft.block.Blocks.MOSSY_COBBLESTONE);
				p.networkHandler.requestTeleport(fx + 0.5, fy + 0.1, fz + 0.5, 0, 0);
			});
			settle(40);
			server(p -> say("the field is at " + fx + " " + fy + " " + fz + ", top " + War.get().world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, fx, fz) + " and " + War.get().world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, fx, fz + 80) + ", " + War.get().world.getBiome(new BlockPos(fx, fy, fz)).getIdAsString()));
			part("noticing", this::noticing);
			part("a hunt", this::hunt);
			part("stepping aside", this::aside);
			part("breaking off", this::pain);
			part("a body", this::body);
			part("a door", this::door);
			part("a wall to climb", this::climb);
			part("the ceiling", this::ceiling);
			part("going away", this::away);
			part("soldiers", this::soldiers);
			part("a pack", this::pack);
			part("all of them", this::all);
			part("every land", this::lands);
			part("an old one", this::old);
			part("a nest", this::nest);
			part("as before", this::before);
			say("things that failed and were skipped: " + com.doctornowhere.util.Guard.failed());
			if (!com.doctornowhere.util.Guard.failed().isEmpty()) failed.add("skipped: " + com.doctornowhere.util.Guard.failed());
		}
		say("finished in " + (System.currentTimeMillis() - started) / 1000 + " s, " + failed.size() + " failed: " + failed);
		if (!failed.isEmpty()) throw new AssertionError("beasts: " + failed);
	}

	// ----------------------------------------------------------------

	private void noticing() {
		run("time set 18000", "gamemode survival");
		// behind its back, in the dark, on tiptoe
		WatcherEntity w = send(Creature.PALE_WITNESS, 0, 26, WatcherEntity.Mode.WATCH);
		server(p -> {
			w.setYaw(0);
			w.setHeadYaw(0);
			p.setSneaking(true);
		});
		context.waitTicks(30);
		double quiet = ask(p -> w.instinct().awareness());
		say("in the dark behind it: " + of(w));
		check(quiet < 25, "it knows although nobody made a sound: " + quiet);
		server(p -> com.doctornowhere.war.Noise.make(War.get().world, Mc.pos(p), 60, p));
		context.waitTicks(4);
		say("after a shot: " + of(w));
		check(ask(p -> w.instinct().awareness()) > 25 && state(w) != Instinct.State.PROWL, "it has not heard a shot from 26 blocks");
		Set<Instinct.State> seen = EnumSet.noneOf(Instinct.State.class);
		for (int i = 0; i < 40; i++) {
			context.waitTicks(10);
			Instinct.State s = state(w);
			if (s != null) seen.add(s);
			if (i == 6) shot("notices");
		}
		say("and then: " + seen + ", " + of(w));
		check(seen.contains(Instinct.State.CHECK) || seen.contains(Instinct.State.STALK), "it does not come and look: " + seen);
	}

	private void hunt() {
		float before = health();
		WatcherEntity w = send(Creature.THE_MAW, 0, 34, WatcherEntity.Mode.HUNT);
		Set<Instinct.State> seen = new java.util.LinkedHashSet<>();
		double fastest = 0, jump = 0;
		Vec3d last = ask(p -> Mc.pos(w));
		int hit = -1;
		for (int i = 0; i < 600 && hit < 0; i++) {
			context.waitTicks(1);
			Vec3d now = ask(p -> Mc.pos(w));
			double d = Math.hypot(now.x - last.x, now.z - last.z);
			fastest = Math.max(fastest, d);
			if (d > 1.3) jump = d;
			last = now;
			Instinct.State s = state(w);
			if (s != null && seen.add(s) && (s == Instinct.State.CHARGE || s == Instinct.State.WINDUP || s == Instinct.State.STRIKE)) {
				face(w);
				shot("hunt_" + s);
				if (s == Instinct.State.CHARGE) for (int k = 0; k < 5; k++) {
					Instinct.State now2 = state(w);
					if (now2 != null) seen.add(now2);
					context.waitTicks(4);
					face(w);
					shot("hunt_run_" + k);
				}
				last = ask(p -> Mc.pos(w));
			}
			if (health() < before - 1) hit = i;
		}
		say("the maw: " + seen + ", fastest " + String.format("%.2f", fastest) + " blocks a tick, hit after " + hit + " ticks for " + (before - health()) + "; " + of(w));
		check(hit > 0, "it never got there: " + of(w));
		check(jump == 0, "it jumped " + jump + " blocks in one tick");
		check(seen.contains(Instinct.State.WINDUP) || seen.contains(Instinct.State.STRIKE), "no warning before the blow");
	}

	private void aside() {
		WatcherEntity w = send(Creature.THE_STITCHER, 0, 9, WatcherEntity.Mode.HUNT);
		int swings = 0, dodged = 0;
		for (int i = 0; i < 700 && swings < 5; i++) {
			context.waitTicks(1);
			if (state(w) != Instinct.State.WINDUP) continue;
			swings++;
			float was = health();
			context.waitTicks(5);
			server(p -> { // two long steps to the side
				Vec3d to = Mc.pos(p).subtract(Mc.pos(w)).multiply(1, 0, 1).normalize();
				p.networkHandler.requestTeleport(p.getX() - to.z * 4.5 + to.x * 2, p.getY(), p.getZ() + to.x * 4.5 + to.z * 2, p.getYaw(), 0);
			});
			context.waitTicks(16);
			if (health() >= was - 0.5F) dodged++;
		}
		say(swings + " swings, " + dodged + " dodged by stepping aside");
		check(swings >= 3 && dodged >= swings - 1, "stepping aside does not help: " + dodged + " of " + swings);
	}

	private void hurt(WatcherEntity w, float amount) {
		server(p -> {
			w.timeUntilRegen = 0;
			w.damage(War.get().world, com.doctornowhere.war.Ballistics.source(War.get().world, com.doctornowhere.war.Ballistics.BULLET, p), amount);
		});
	}

	private void pain() {
		WatcherEntity w = send(Creature.THE_KENNEL, 0, 12, WatcherEntity.Mode.HUNT);
		context.waitTicks(30);
		hurt(w, 45);
		context.waitTicks(3);
		Instinct.State first = state(w);
		shot("staggers");
		boolean retreat = false, back = false;
		double far = 0;
		for (int i = 0; i < 60; i++) {
			context.waitTicks(10);
			Instinct.State s = state(w);
			if (s == Instinct.State.RETREAT) retreat = true;
			else if (retreat && (s == Instinct.State.CHARGE || s == Instinct.State.STALK)) back = true;
			far = Math.max(far, ask(p -> (double) w.distanceTo(p)));
			if (i % 6 == 5 && !retreat) hurt(w, 32);
			if (back) break;
		}
		say("hit hard: " + first + ", ran off " + retreat + " to " + (int) far + " blocks, came back " + back + "; " + of(w));
		check(first == Instinct.State.STAGGER, "it does not feel it: " + first);
		check(retreat, "it never breaks off");
	}

	private void body() {
		WatcherEntity w = send(Creature.THE_TENANT, 0, 7, WatcherEntity.Mode.WATCH);
		context.waitTicks(10);
		hurt(w, 1000);
		for (int i = 0; i < 6; i++) {
			context.waitTicks(i < 3 ? 6 : 14);
			shot("falls_" + i);
		}
		check(ask(p -> w.isDead() && !w.isRemoved() && !HorrorDirector.get().watchers().contains(w)), "it did not die, or there is no body: " + of(w));
		context.waitTicks(80);
		check(ask(p -> !w.isRemoved()), "the body does not stay");
		server(p -> DnConfig.get().monsters.bodiesStay = 5);
		look(fx + 0.5, fy, fz + 90, fx, fy, fz + 120);
		context.waitTicks(130);
		check(ask(p -> w.isRemoved()), "the body stays for ever");
		server(p -> DnConfig.get().monsters.bodiesStay = 180);
	}

	/** A small house around the player. */
	private void house(String roof) {
		server(p -> fill(-4, -1, -4, 4, 3, 4, net.minecraft.block.Blocks.OAK_PLANKS));
		server(p -> fill(-3, 0, -3, 3, 2, 3, net.minecraft.block.Blocks.AIR));
		run("setblock ~ ~ ~4 minecraft:oak_door[half=lower,facing=south]");
		run("setblock ~ ~1 ~4 minecraft:oak_door[half=upper,facing=south]");
		run("setblock ~2 ~1 ~4 minecraft:glass");
		run("setblock ~-4 ~1 ~ minecraft:glass");
		run("setblock ~-3 ~2 ~-3 minecraft:lantern");
		if (roof.isEmpty()) server(p -> fill(-4, 3, -4, 4, 3, 4, net.minecraft.block.Blocks.AIR));
		context.waitTicks(5);
	}

	private void wreck() {
		server(p -> fill(-5, 0, -5, 5, 8, 5, net.minecraft.block.Blocks.AIR));
		server(p -> fill(-5, -1, -5, 5, -1, 5, net.minecraft.block.Blocks.GRASS_BLOCK));
	}

	private void door() {
		house("roof");
		server(p -> p.networkHandler.requestTeleport(p.getX(), p.getY(), p.getZ() - 1.5, 0, 0));
		float before = health();
		WatcherEntity w = send(Creature.THE_QUIET, 0, 15, WatcherEntity.Mode.HUNT);
		boolean pounded = false, low = false, in = false;
		int i;
		for (i = 0; i < 90 && !in; i++) {
			context.waitTicks(10);
			if (i % 12 == 3) server(p -> com.doctornowhere.war.Noise.make(War.get().world, Mc.pos(p), 22, p)); // it is hard to sit still
			boolean pounds = ask(p -> w.busyWith() == WatcherEntity.POUND);
			if (pounds && !pounded) shot("at_the_door");
			pounded |= pounds;
			low |= ask(p -> w.low());
			in = ask(p -> Math.abs(w.getX() - fx - 0.5) < 3.6 && Math.abs(w.getZ() - fz - 0.5) < 3.6) || health() < before - 1;
			if (i % 10 == 9) say("  after " + (i + 1) / 2 + " s: " + of(w));
			if (i == 30) shot("house");
		}
		shot("inside");
		say("a house: knocked " + pounded + ", went down on its hands " + low + ", inside after " + i / 2 + " s; " + of(w));
		reset();
		wreck();
		check(pounded, "it never knocks");
		check(in, "it never gets in");
	}

	private void climb() {
		server(p -> fill(-1, 0, -1, 1, 6, 1, net.minecraft.block.Blocks.STONE));
		server(p -> p.networkHandler.requestTeleport(fx + 0.5, fy + 7, fz + 0.5, 0, 30));
		context.waitTicks(5);
		float before = health();
		WatcherEntity w = send(Creature.HOLLOW_SWARM, 0, 14, WatcherEntity.Mode.HUNT);
		boolean clung = false, up = false;
		for (int i = 0; i < 60 && !up; i++) {
			context.waitTicks(10);
			if (i % 10 == 2) server(p -> com.doctornowhere.war.Noise.make(War.get().world, Mc.pos(p), 22, p));
			boolean c = ask(p -> w.clinging());
			if (c && !clung) {
				server(p -> p.networkHandler.requestTeleport(p.getX(), p.getY(), p.getZ(), 0, 75));
				context.waitTicks(3);
				shot("climbs");
			}
			clung |= c;
			up = ask(p -> w.getY() > fy + 5) || health() < before - 1;
		}
		say("seven blocks up: climbed " + clung + ", got there " + up + "; " + of(w));
		reset();
		wreck();
		check(clung && up, "it cannot climb: " + clung + " " + up);
	}

	private void ceiling() {
		server(p -> fill(-9, -1, -9, 9, 5, 9, net.minecraft.block.Blocks.STONE));
		server(p -> fill(-8, 0, -8, 8, 4, 8, net.minecraft.block.Blocks.AIR));
		run("setblock ~8 ~2 ~8 minecraft:lantern");
		run("setblock ~-8 ~2 ~-8 minecraft:lantern");
		server(p -> p.networkHandler.requestTeleport(fx + 0.5, fy, fz - 5.5, 180, 0)); // back turned
		context.waitTicks(5);
		WatcherEntity w = ask(p -> HorrorDirector.get().spawn(p, Creature.THE_STITCHER, new Vec3d(fx + 0.5, fy, fz + 7.5), WatcherEntity.Mode.STALK, 4000, true));
		server(p -> DnConfig.get().creature(Creature.THE_STITCHER).aggression = 1);
		boolean over = false, dropped = false;
		for (int i = 0; i < 80 && !dropped; i++) {
			context.waitTicks(5);
			boolean o = ask(p -> w.over());
			if (o && !over) {
				context.waitTicks(16);
				server(p -> p.networkHandler.requestTeleport(p.getX(), p.getY(), p.getZ(), 0, -20));
				context.waitTicks(3);
				shot("ceiling");
				server(p -> p.networkHandler.requestTeleport(p.getX(), p.getY(), p.getZ(), 180, 0));
			}
			if (over && !o) dropped = true;
			over |= o;
		}
		say("a room: on the ceiling " + over + ", came down " + dropped + "; " + of(w));
		reset();
		server(p -> fill(-9, 0, -9, 9, 5, 9, net.minecraft.block.Blocks.AIR));
		server(p -> fill(-9, -1, -9, 9, -1, 9, net.minecraft.block.Blocks.GRASS_BLOCK));
		check(over && dropped, "ceiling " + over + ", came down " + dropped);
	}

	private void away() {
		WatcherEntity w = send(Creature.THE_UNDERSTUDY, 0, 18, WatcherEntity.Mode.STALK);
		context.waitTicks(20);
		server(p -> DnConfig.get().creature(Creature.THE_UNDERSTUDY).aggression = 0);
		boolean faded = false;
		int i;
		hurt(w, 3);
		for (i = 0; i < 100 && !ask(p -> w.isRemoved()); i++) {
			context.waitTicks(10);
			faded |= ask(p -> w.isVanishing());
			if (i == 4) shot("walks_away");
		}
		server(p -> DnConfig.get().creature(Creature.THE_UNDERSTUDY).aggression = 1);
		say("sent away: gone after " + i / 2 + " s, dissolved " + faded);
		check(ask(p -> w.isRemoved()), "it never leaves: " + of(w));
		check(!faded, "it dissolved in front of the player");
	}

	private void soldiers() {
		server(p -> {
			for (int i = 0; i < 5; i++) SoldierEntity.spawn(War.get().world, ground(p, -4 + i * 2, 14), Faction.NINTH_DIVISION, SoldierEntity.Role.REGULAR, -3);
		});
		WatcherEntity w = send(Creature.THE_KENNEL, 0, 26, WatcherEntity.Mode.HUNT);
		boolean on = false;
		for (int i = 0; i < 50; i++) {
			context.waitTicks(10);
			on |= ask(p -> w.isAlive() && w.instinct().prey() instanceof SoldierEntity);
			if (i == 8) shot("soldiers");
		}
		int left = ask(p -> War.get().world.getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(60), SoldierEntity::isAlive).size());
		say("five soldiers: it went for them " + on + ", " + left + " left; " + of(w));
		check(on || left == 5 && ask(p -> !w.isAlive()), "it walks past soldiers");
	}

	private void pack() {
		run("dn war do pack");
		server(p -> HorrorDirector.get().watchers().forEach(WatcherEntity::discard));
		com.doctornowhere.entity.Pack pack = new com.doctornowhere.entity.Pack();
		List<WatcherEntity> all = new ArrayList<>();
		for (int i = 0; i < 4; i++) {
			WatcherEntity w = send(Creature.THE_MAW, -5 + i * 3, 36, WatcherEntity.Mode.HUNT);
			all.add(w);
			server(p -> pack.add(w));
		}
		boolean around = false;
		int most = 0;
		double spread = 0;
		for (int i = 0; i < 80; i++) {
			context.waitTicks(10);
			int striking = ask(p -> (int) all.stream().filter(w -> w.isAlive() && w.instinct() != null && (w.instinct().state() == Instinct.State.WINDUP || w.instinct().state() == Instinct.State.STRIKE)).count());
			most = Math.max(most, striking);
			boolean s = ask(p -> all.stream().filter(w -> w.isAlive() && w.instinct().state() == Instinct.State.SURROUND).count() >= 2);
			if (s) {
				around = true;
				spread = Math.max(spread, ask(p -> {
					double widest = 0;
					for (WatcherEntity a : all) for (WatcherEntity b : all) if (a.isAlive() && b.isAlive()) {
						double x = Math.atan2(a.getZ() - p.getZ(), a.getX() - p.getX()), y = Math.atan2(b.getZ() - p.getZ(), b.getX() - p.getX());
						widest = Math.max(widest, Math.abs(Math.IEEEremainder(x - y, Math.PI * 2)));
					}
					return Math.toDegrees(widest);
				}));
			}
			if (i % 8 == 4 && i < 50) {
				face(all.get(i / 8 % 4));
				shot("pack_" + i);
			}
			server(p -> p.setHealth(p.getMaxHealth()));
		}
		say("four maws: went round " + around + ", up to " + (int) spread + " degrees apart, " + most + " striking at once");
		for (WatcherEntity w : all) say("  " + of(w));
		check(around && spread > 90, "they all come from one side");
		check(most <= 2, most + " at once");
	}

	private void all() {
		for (Creature c : Creature.values()) {
			reset();
			run("time set " + (c == Creature.DAYSTAR ? 6000 : 13000));
			WatcherEntity w = send(c, 0, c == Creature.SKYBOUND ? 22 : 15, WatcherEntity.Mode.HUNT);
			String s = "";
			for (int i = 0; i < 8; i++) {
				context.waitTicks(i == 0 ? 8 : 12);
				if (i < 5) face(w);
				if (i < 5) shot("all_" + c.id + "_" + i);
				Instinct.State x = state(w);
				s += (x == null ? "-" : x) + " ";
			}
			say(c.id + ": " + s + "| " + of(w));
			server(p -> p.setHealth(p.getMaxHealth()));
		}
	}

	private void lands() {
		String[] name = {"plain", "snow", "swamp", "forest", "desert"};
		for (Creature c : new Creature[]{Creature.THE_MAW, Creature.PALE_WITNESS, Creature.THE_KENNEL}) for (int i = 0; i < 5; i++) {
			int land = i;
			reset();
			WatcherEntity w = ask(p -> HorrorDirector.get().spawn(p, c, ground(p, 0.5, 5), WatcherEntity.Mode.WATCH, 2000, false));
			server(p -> {
				w.hold();
				w.land(land);
			});
			context.waitTicks(24);
			shot("land_" + c.id + "_" + name[i]);
		}
	}

	private void old() {
		run("dn war do old");
		context.waitTicks(20);
		WatcherEntity w = ask(p -> War.get().save.old.isEmpty() ? null : Legends.here(War.get().save.old.get(War.get().save.old.size() - 1).id));
		check(w != null, "it did not come");
		WarSave.Old o = ask(p -> War.get().save.old.get(War.get().save.old.size() - 1));
		say(o.name + ", a " + o.creature + " with " + o.kills + " people behind it and " + o.scars + " scars: scale " + ask(p -> w.getScale()) + ", " + of(w));
		check(ask(p -> w.getScale() > 1.15F && w.getMaxHealth() > w.creature.health() * 1.3F), "it is no bigger than the others");
		server(p -> w.refreshPositionAndAngles(fx + 0.5, fy, fz + 7.5, 180, 0));
		context.waitTicks(3);
		shot("old");
		hurt(w, 100000);
		context.waitTicks(30);
		int money = ask(p -> com.doctornowhere.survival.Life.count(p, net.minecraft.item.Items.EMERALD));
		say("killed: " + money + " emeralds, news: " + ask(p -> War.get().save.news.get(War.get().save.news.size() - 1)));
		check(!o.alive && money >= 20, "nobody paid for it: " + money);
		// and a thing that kills enough gets a name
		reset();
		WatcherEntity k = send(Creature.THE_KENNEL, 0, 30, WatcherEntity.Mode.WATCH);
		boolean named = ask(p -> {
			for (int i = 0; i < 40 && k.named().isEmpty(); i++) Legends.took(k, false);
			return !k.named().isEmpty();
		});
		say("after enough people it is called " + ask(p -> k.named()));
		check(named, "nobody names them");
	}

	private void nest() {
		int[] at = ask(p -> {
			WarSave.Nest n = new WarSave.Nest();
			n.id = War.get().save.nests.size() + 1;
			n.x = fx + 6;
			n.z = fz + 62;
			n.age = 5;
			n.stage = 2;
			War.get().save.nests.add(n);
			return new int[]{n.x, n.z};
		});
		context.waitTicks(40);
		run("dn war do raidnest");
		check(ask(p -> NestRaid.current() != null), "nobody goes");
		Vec3d r = ask(p -> NestRaid.current().rally());
		look(r.x + 3, r.y, r.z - 3, at[0], r.y, at[1]);
		run("gamemode creative");
		String was = "";
		boolean won = false;
		for (int i = 0; i < 330; i++) {
			context.waitTicks(20);
			String s = ask(p -> NestRaid.current() == null ? "over" : NestRaid.current().describe());
			String stage = s.split(" ")[0];
			if (!stage.equals(was)) {
				say("  " + s);
				shot("nest_" + stage);
				was = stage;
				if (stage.equals("MARCH") || stage.equals("BURN")) server(p -> {
					double a = Math.atan2(r.z - at[1], r.x - at[0]) + 0.6, x = at[0] + Math.cos(a) * 24, z = at[1] + Math.sin(a) * 24;
					p.networkHandler.requestTeleport(x, War.get().world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z)) + 9, z, (float) Math.toDegrees(Math.atan2(-(at[0] - x), at[1] - z)), 24);
					p.getAbilities().flying = true;
					p.sendAbilitiesUpdate();
				});
			}
			if (i % 30 == 29) {
				say("  " + s);
				shot("nest_at_" + i);
			}
			if (stage.equals("HOME") || stage.equals("over")) break;
		}
		boolean dead = ask(p -> War.get().save.nests.stream().noneMatch(n -> n.x == at[0] && n.z == at[1] && n.alive));
		int money = ask(p -> com.doctornowhere.survival.Life.count(p, net.minecraft.item.Items.EMERALD));
		say("the nest is dead: " + dead + ", paid " + money);
		check(was.equals("HOME") || was.equals("over"), "it never ends: " + was);
		check(!dead || money >= 14, "nobody paid");
	}

	private void before() {
		server(p -> DnConfig.get().monsters.realistic = false);
		WatcherEntity w = ask(p -> HorrorDirector.get().spawn(p, Creature.THE_MAW, ground(p, 0, 12), WatcherEntity.Mode.HUNT, 600, true));
		context.waitTicks(20);
		boolean real = ask(p -> w.real());
		server(p -> w.vanish());
		context.waitTicks(30);
		boolean gone = ask(p -> w.isRemoved());
		server(p -> DnConfig.get().monsters.realistic = true);
		check(!real && gone, "the switch does nothing");
	}
}
