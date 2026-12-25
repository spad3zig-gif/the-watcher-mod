package com.doctornowhere.rail;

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
public class RailTests implements FabricClientGameTest {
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
		System.out.println("[rail-test] " + s);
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
			context.takeScreenshot("rail_failed_" + name.replace(' ', '_'));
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

	private void reset() {
		server(p -> {
			for (var e : new ArrayList<>(War.get().world.getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(400), e -> !e.hasVehicle()))) e.discard();
			for (WatcherEntity w : List.copyOf(HorrorDirector.get().watchers())) w.discard();
		});
		run("gamemode creative", "attribute @s minecraft:max_health base set 400", "effect give @s minecraft:instant_health 1 20 true", "effect clear @s", "clear @s", "time set 6000", "dn war do heal");
		context.waitTicks(5);
	}

	private void shot(String name) {
		context.takeScreenshot("rail_" + name);
	}

	private void settle(int ticks) {
		context.waitTicks(ticks);
		for (int i = 0; i < 24 && !context.computeOnClient(c -> c.worldRenderer.isTerrainRenderComplete()); i++) context.waitTicks(10);
	}

	public void runTest(ClientGameTestContext c0) {
		String only = String.valueOf(System.getenv("WATCHER_ONLY"));
		if (!only.equals("null") && !only.isEmpty() && !only.startsWith("rail")) return;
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
			part("the line", this::line);
			part("a ride", this::ride);
			part("a gap", this::gap);
			part("off the rails", this::derail);
			part("a wire", this::wire);
			part("the empty car", this::empty);
			part("guns", this::guns);
			part("driving", this::driving);
			part("raid", this::raid);
			part("an army", this::army);
			part("the map", this::map);
			say("things that failed and were skipped: " + com.doctornowhere.util.Guard.failed());
			if (!com.doctornowhere.util.Guard.failed().isEmpty()) failed.add("skipped: " + com.doctornowhere.util.Guard.failed());
		}
		say("finished in " + (System.currentTimeMillis() - started) / 1000 + " s, " + failed.size() + " failed: " + failed);
		if (!failed.isEmpty()) throw new AssertionError("rails: " + failed);
	}

	// ----------------------------------------------------------------

	private Rail rail;
	private Line l;

	private String say2() {
		return ask(p -> Rails.describe(rail));
	}

	private Rail.Train train() {
		return ask(p -> rail.train);
	}

	private Rail.State state() {
		return ask(p -> rail.train == null ? null : rail.train.state);
	}

	private void line() {
		rail = ask(p -> RailCommand.nearest(War.get(), p.getX(), p.getZ()));
		long t = System.nanoTime();
		l = ask(p -> Rails.lineNow(War.get(), rail));
		server(p -> {
			Rails.on();
			p.getAbilities().allowFlying = true;
		});
		int steep = 0, wood = 0;
		for (int i = 8; i < l.n; i++) steep = Math.max(steep, Math.abs(l.ys[i] * 8 + l.rise[i] - l.ys[i - 8] * 8 - l.rise[i - 8]));
		say("from " + l.link.a().name() + " to " + l.link.b().name() + ": " + l.n + " rails, " + (int) l.length + " blocks, worked out in " + (System.nanoTime() - t) / 1000000 + " ms, at most " + steep + " eighths up in eight blocks, " + ask(p -> Rails.all(War.get()).size()) + " lines in all");
		run("dn war rail goto");
		build(0);
		var at = l.rail(12);
		look(at.getX() - 14, at.getY() + 9, at.getZ() + 26, at.getX() + 4, at.getY() + 2, at.getZ() + 4);
		settle(40);
		shot("station_front");
		look(at.getX() - 8, at.getY() + 1.2, at.getZ() + 3.5, at.getX() + 14, at.getY() + 1.6, at.getZ() + 2);
		settle(20);
		shot("platform");
		look(at.getX() + 10, at.getY() + 11, at.getZ() - 22, at.getX() + 4, at.getY() + 2, at.getZ());
		settle(20);
		shot("station_back");
		// along the whole of it
		int shots = 0, bridges = 0, deep = 0;
		int[] seen = new int[4];
		for (int i = 60; i < l.n - 40; i += 60) {
			int c = i;
			build(c);
			int kind = ask(p -> {
				BlockPos b = l.rail(c);
				int g = War.get().world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, b.getX() + 14, b.getZ() + 14);
				boolean wood2 = War.get().world.getBlockState(b.down()).isOf(net.minecraft.block.Blocks.SPRUCE_PLANKS);
				return wood2 ? 1 : g > b.getY() + 6 ? 2 : g < b.getY() - 3 ? 3 : 0;
			});
			if (kind == 1) bridges++;
			if (kind == 2) deep++;
			boolean laid = ask(p -> War.get().world.getBlockState(l.rail(c)).isOf(com.doctornowhere.block.ModBlocks.TRACK));
			check(laid, "no rail at " + c + ", " + l.rail(c));
			if (seen[kind]++ < 2) {
				BlockPos b = l.rail(c), e = l.rail(Math.min(l.n - 1, c + 30));
				int[] s = l.step(c);
				look(b.getX() - s[0] * 9 - s[1] * 11, b.getY() + 7, b.getZ() - s[1] * 9 + s[0] * 11, e.getX() - s[0] * 14, e.getY(), e.getZ() - s[1] * 14);
				settle(30);
				shot("line_" + new String[]{"flat", "bridge", "cut", "bank"}[kind] + "_" + seen[kind]);
			}
		}
		int posts = 0;
		for (int i = 0; i < l.n; i++) if (Works.post(l, i) && (l.step(i)[0] == 0 || l.step(i)[1] == 0)) {
			posts++;
			if (posts > 1) continue;
			int c = i;
			build(c);
			BlockPos b = ask(p -> Works.post(War.get().world, l, c));
			look(b.getX() + 12, b.getY() + 8, b.getZ() + 12, b.getX(), b.getY() + 1, b.getZ());
			settle(40);
			shot("post");
		}
		say(bridges + " places on legs, " + deep + " in cuttings, " + posts + " guard posts, " + String.format("%.1f ms at most for sixteen rails", Rails.slowest) + "; " + say2());
	}

	/** Goes there and waits until it has been laid. */
	private void build(int cell) {
		BlockPos b = l.rail(cell);
		server(p -> p.networkHandler.requestTeleport(b.getX() + 0.5, b.getY() + 6, b.getZ() + 6.5, p.getYaw(), p.getPitch()));
		run("gamemode creative");
		server(p -> {
			p.getAbilities().flying = true;
			p.sendAbilitiesUpdate();
		});
		settle(20);
		for (int i = 0; i < 60 && !ask(p -> laid(cell)); i++) context.waitTicks(10);
		check(ask(p -> laid(cell)), "the line is not laid at " + cell);
	}

	private boolean laid(int cell) {
		return rail.built.contains(cell / 16) && rail.built.contains(Math.min(l.n - 1, cell + 24) / 16) && rail.built.contains(Math.max(0, cell - 24) / 16);
	}

	private Rail.Train order(Rail.Load what, boolean end, int in) {
		return ask(p -> Rails.order(War.get(), rail, what, end, War.get().owner(end ? l.link.b() : l.link.a()), in));
	}

	private com.doctornowhere.entity.VehicleEntity car(com.doctornowhere.entity.VehicleEntity.Kind k) {
		return ask(p -> {
			for (var v : War.get().world.getEntitiesByClass(com.doctornowhere.entity.VehicleEntity.class, p.getBoundingBox().expand(160), v -> v.kind() == k && v.train == rail.id && !v.isRemoved())) return v;
			return null;
		});
	}

	private void ride() {
		build(17);
		order(Rail.Load.LOCAL, false, 14);
		run("dn war rail goto");
		run("gamemode survival");
		context.waitTicks(50);
		say("  " + say2());
		var at = l.rail(20);
		look(at.getX() - 2, at.getY() + 1.1, at.getZ() + 4, at.getX() + 5, at.getY() + 2, at.getZ());
		context.waitTicks(20);
		shot("standing");
		var coach = car(com.doctornowhere.entity.VehicleEntity.Kind.COACH);
		check(coach != null, "there is no coach");
		server(p -> {
			p.networkHandler.requestTeleport(coach.getX(), coach.getY() + 0.5, coach.getZ() + 2.4, 180, 0);
			p.giveItemStack(new net.minecraft.item.ItemStack(net.minecraft.item.Items.EMERALD, 10));
			coach.interact(p, net.minecraft.util.Hand.MAIN_HAND);
		});
		context.waitTicks(20);
		check(ask(p -> p.getVehicle() == coach), "nobody can sit down");
		shot("inside");
		double top = 0;
		int same = 0;
		double most = 0;
		Vec3d last = null;
		boolean there = false;
		for (int i = 0; i < 520 && !there; i++) {
			context.waitTicks(10);
			top = Math.max(top, ask(p -> rail.train == null ? 0 : rail.train.v));
			Vec3d now = ask(p -> Mc.pos(p));
			if (last != null) most = Math.max(most, now.distanceTo(last));
			last = now;
			if (i == 30 || i == 90 || i == 150) {
				shot("ride_" + i);
				say("  " + say2() + String.format(", the player at %.0f %.0f %.0f", now.x, now.y, now.z));
			}
			there = i > 40 && state() == Rail.State.WAITING;
		}
		say(String.format("top speed %.2f, at most %.1f blocks in ten ticks, there: %s; ", top, most, there) + say2());
		boolean seated = ask(p -> p.hasVehicle());
		context.waitTicks(20);
		shot("arrived");
		server(p -> p.stopRiding());
		check(there && seated, "it never gets there");
		check(top > 0.5, "it is too slow");
		int far = ask(p -> (int) Math.hypot(p.getX() - l.xs[l.n - 1], p.getZ() - l.zs[l.n - 1]));
		check(far < 60, "the player is not at the other station but " + far + " away");
	}

	private void beside(int cell, double back, double side, double up) {
		BlockPos b = l.rail(cell);
		int[] s = l.step(cell);
		BlockPos e = l.rail(Math.min(l.n - 1, cell + 6));
		look(b.getX() - s[0] * back - s[1] * side, b.getY() + up, b.getZ() - s[1] * back + s[0] * side, e.getX() + 0.5, e.getY() + 1, e.getZ() + 0.5);
	}

	private void gap() {
		build(150);
		server(p -> {
			for (var b : List.copyOf(rail.breaks)) rail.breaks.remove(b);
			Rails.cutAt(War.get(), rail, 156, 4, false, false);
		});
		order(Rail.Load.GOODS, false, 1);
		beside(150, 10, 12, 6);
		boolean held = false;
		for (int i = 0; i < 120 && !held; i++) {
			context.waitTicks(10);
			held = state() == Rail.State.HELD || state() == Rail.State.WRECKED;
		}
		say("  " + say2());
		shot("gap");
		check(state() == Rail.State.HELD, "it does not stop in front of a gap in daylight: " + state());
		boolean gang = false;
		for (int i = 0; i < 320 && !ask(p -> rail.breaks.isEmpty()); i++) {
			context.waitTicks(10);
			if (!gang && ask(p -> rail.describeGang() != null)) {
				gang = true;
				say("  a crew after " + i / 2 + " s: " + ask(p -> rail.describeGang()));
			}
			if (i % 60 == 59) say("  " + say2() + ", " + ask(p -> rail.describeGang()));
			if (gang && i % 40 == 0) shot("crew_" + i);
		}
		say("repaired: " + ask(p -> rail.breaks.isEmpty()) + ", with a crew: " + gang + "; " + say2());
		check(ask(p -> rail.breaks.isEmpty()), "nobody repairs it");
		check(ask(p -> War.get().world.getBlockState(l.rail(157)).isOf(com.doctornowhere.block.ModBlocks.TRACK)), "there is no rail in the gap");
		// and once by hand
		server(p -> Rails.cutAt(War.get(), rail, 150, 2, false, true));
		beside(150, 0, 2.5, 1);
		run("gamemode survival", "item replace entity @s weapon.mainhand with doctor_nowhere:track 4");
		int had = ask(p -> com.doctornowhere.survival.Life.count(p, net.minecraft.item.Items.EMERALD));
		for (int i = 0; i < 2; i++) {
			server(p -> Rails.mend(p, l.rail(150)));
			context.waitTicks(10);
		}
		say("by hand: " + ask(p -> rail.breaks.size()) + " gaps left, " + (ask(p -> com.doctornowhere.survival.Life.count(p, net.minecraft.item.Items.EMERALD)) - had) + " emeralds");
		check(ask(p -> rail.breaks.isEmpty()), "a player cannot repair it");
	}

	private void derail() {
		build(150);
		run("time set 18000");
		server(p -> Rails.cutAt(War.get(), rail, 156, 4, false, false));
		order(Rail.Load.TROOPS, false, 1);
		beside(152, 6, 15, 7);
		boolean over = false;
		for (int i = 0; i < 160 && !over; i++) {
			context.waitTicks(5);
			server(p -> { // the land decides how fast it is, and this is not about the land
				if (rail.train != null && rail.train.state == Rail.State.RUNNING && !rail.train.noticed) rail.train.v = Math.max(rail.train.v, 0.5);
			});
			over = state() == Rail.State.WRECKED || state() == Rail.State.HELD;
			if (i % 10 == 9 || over) say("    " + ask(p -> rail.train == null ? "no train" : String.format("%s %s s %.1f v %.2f, the gap begins at %.1f, seen %s, day %s", rail.train.load, rail.train.state, rail.train.s, rail.train.v, l.arc(156), rail.train.noticed, War.get().world.isDay())));
		}
		String now = say2();
		shot("derail_0");
		context.waitTicks(16);
		shot("derail_1");
		context.waitTicks(60);
		run("time set 6000");
		context.waitTicks(20);
		shot("derail_2");
		say("at night: " + now);
		check(state() == Rail.State.WRECKED, "it sees the gap at night");
		var box = car(com.doctornowhere.entity.VehicleEntity.Kind.BOXCAR);
		run("gamemode survival", "clear @s");
		server(p -> box.stores = Math.max(box.stores, 2));
		for (int i = 0; i < 2; i++) {
			context.waitTicks(20);
			server(p -> box.interact(p, net.minecraft.util.Hand.MAIN_HAND));
		}
		int things = ask(p -> {
			int n = 0;
			for (int i = 0; i < p.getInventory().size(); i++) if (!p.getInventory().getStack(i).isEmpty()) n++;
			return n;
		});
		say("found in the wreck: " + things);
		check(things > 0 || !ask(p -> box.falling()), "there is nothing in the cars");
		clean();
	}

	private void clean() {
		server(p -> {
			if (rail.train != null) rail.train.wait = 5000;
			rail.breaks.clear();
			rail.next = 0;
			for (int i = 0; i < l.n; i++) if (rail.built.contains(i / 16) && War.get().world.isChunkLoaded(l.xs[i] >> 4, l.zs[i] >> 4)) rail.works.rail(i);
			Rails.order(War.get(), rail, Rail.Load.LOCAL, false, War.get().owner(l.link.a()), 900);
		});
		context.waitTicks(30);
	}

	private void wire() {
		clean();
		build(130);
		run("gamemode survival", "effect give @s minecraft:resistance 600 4 true");
		beside(130, 0, 2, 1);
		boolean ok = ask(p -> Rails.plant(p, l.rail(130), true));
		check(ok, "it cannot be planted");
		run("gamemode creative");
		server(p -> {
			p.getAbilities().flying = true;
			p.sendAbilitiesUpdate();
		});
		beside(131, 14, 16, 8);
		order(Rail.Load.GOODS, false, 1);
		double at = l.arc(130);
		boolean over = false;
		for (int i = 0; i < 400 && !over; i++) {
			context.waitTicks(3);
			over = ask(p -> rail.train != null && rail.train.s > at + 3);
		}
		check(over, "it never comes past");
		server(p -> Rails.push(p));
		context.waitTicks(3);
		shot("wire_0");
		context.waitTicks(20);
		shot("wire_1");
		say("with a wire: " + say2());
		check(state() == Rail.State.WRECKED, "the engine is still on the rails");
		clean();
	}

	private void empty() {
		clean();
		build(130);
		run("gamemode creative");
		beside(130, 0, 2, 1);
		server(p -> Rails.plant(p, l.rail(130), false));
		beside(128, 8, 22, 8);
		order(Rail.Load.ARMORED, false, 1);
		boolean gone = false;
		for (int i = 0; i < 400 && !gone; i++) {
			context.waitTicks(4);
			gone = ask(p -> rail.train == null || rail.train.gone > 0 || rail.train.state == Rail.State.WRECKED);
		}
		context.waitTicks(12);
		shot("empty_car");
		say("a charge under the first wheels: " + say2());
		check(ask(p -> rail.train != null && rail.train.gone == 1 && rail.train.state != Rail.State.WRECKED), "the empty car did not do its job");
		clean();
	}

	private void guns() {
		clean();
		build(60);
		run("gamemode creative");
		order(Rail.Load.ARMORED, false, 400);
		look(l.xs[17] - l.step(17)[0] * 6 + l.step(17)[1] * 13, l.ys[17] + 7, l.zs[17] - l.step(17)[1] * 6 - l.step(17)[0] * 13, l.xs[17] + l.step(17)[0] * 4, l.ys[17] + 1, l.zs[17] + l.step(17)[1] * 4);
		context.waitTicks(60);
		shot("armored");
		int c = 17;
		BlockPos b = l.rail(c);
		int[] s = l.step(c);
		server(p -> {
			Faction own = Faction.at(rail.train.faction), foe = Faction.FORSAKEN;
			int n = 0;
			for (int far = 42; far >= 18 && n < 6; far -= 6) for (int side : new int[]{1, -1}) for (int i = 0; i < 8 && n < 8; i++) {
				var v = Mc.standNear(War.get().world, new Vec3d(b.getX() + s[1] * far * side + i * 2 * s[0], b.getY(), b.getZ() - s[0] * far * side + i * 2 * s[1]), 2F);
				if (v.isPresent() && SoldierEntity.spawn(War.get().world, v.get(), foe, SoldierEntity.Role.REGULAR, -3) != null) n++;
			}
		});
		int before = ask(p -> War.get().world.getEntitiesByClass(SoldierEntity.class, new net.minecraft.util.math.Box(b).expand(70), e -> e.isAlive() && e.faction() == Faction.FORSAKEN).size());
		for (int i = 0; i < 30; i++) {
			context.waitTicks(20);
			if (i == 6 || i == 14) shot("armored_fires_" + i);
		}
		int after = ask(p -> War.get().world.getEntitiesByClass(SoldierEntity.class, new net.minecraft.util.math.Box(b).expand(70), e -> e.isAlive() && e.faction() == Faction.FORSAKEN).size());
		say("against an armored train: " + before + " -> " + after + "; " + say2());
		check(before > 3 && after < before, "it does not defend itself");
		clean();
	}

	private void driving() {
		clean();
		build(17);
		order(Rail.Load.GOODS, false, 400);
		context.waitTicks(40);
		run("gamemode survival", "effect give @s minecraft:resistance 600 4 true");
		var loco = car(com.doctornowhere.entity.VehicleEntity.Kind.LOCO);
		check(loco != null, "there is no engine");
		server(p -> {
			for (var e : List.copyOf(loco.getPassengerList())) e.discard();
			p.networkHandler.requestTeleport(loco.getX(), loco.getY() + 1, loco.getZ() + 2.5, 180, 0);
		});
		context.waitTicks(10);
		server(p -> loco.interact(p, net.minecraft.util.Hand.MAIN_HAND));
		context.waitTicks(10);
		check(ask(p -> p.getVehicle() == loco), "nobody can get on the engine");
		double from = ask(p -> rail.train.s);
		context.getInput().holdKeyFor(o -> o.forwardKey, 160);
		context.waitTicks(80);
		shot("driving");
		double fast = ask(p -> rail.train.v), at = ask(p -> rail.train.s);
		context.getInput().holdKeyFor(o -> o.backKey, 60);
		context.waitTicks(170);
		double slow = ask(p -> rail.train == null ? -1 : rail.train.v);
		say(String.format("drove %.0f blocks, %.2f, and after braking %.2f", Math.abs(at - from), fast, slow));
		server(p -> p.stopRiding());
		check(Math.abs(at - from) > 20 && fast > 0.2 && slow < 0.05, "it cannot be driven");
		clean();
	}

	private void raid() {
		clean();
		build(150);
		run("gamemode creative");
		beside(150, 4, 14, 9);
		server(p -> Rails.raid(War.get(), rail, War.get().owner(l.link.a()) == Faction.NINTH_DIVISION ? Faction.GLASS_EYE : Faction.NINTH_DIVISION, 150.0 / (l.n - 1)));
		boolean cut = false;
		for (int i = 0; i < 200 && !cut; i++) {
			context.waitTicks(10);
			if (i == 24 || i == 40) shot("raid_" + i);
			cut = ask(p -> !rail.breaks.isEmpty());
		}
		shot("raid_done");
		say("cut: " + cut + "; " + say2());
		check(cut, "they never do it");
		clean();
	}

	/** Far away from everybody: an army that has to get to the next city. */
	private void army() {
		var c = ask(p -> com.doctornowhere.campaign.Campaign.get());
		check(c != null, "there is no campaign");
		int[] ids = ask(p -> {
			for (Rail r : Rails.all(War.get())) {
				var k = Rails.link(War.get(), r);
				if (k.off(p.getX(), p.getZ()) < 700) continue;
				var f = War.get().owner(k.a());
				War.get().town(k.b()).owner = f.ordinal();
				War.get().town(k.a()).overrun = War.get().town(k.b()).overrun = false;
				r.breaks.clear();
				var a = c.raise(f, k.a(), 60);
				String wrong = c.send(a, k.b(), com.doctornowhere.campaign.Army.Order.MARCH);
				if (wrong != null) continue;
				return new int[]{r.id, a.id};
			}
			return null;
		});
		check(ids != null, "nobody to send");
		boolean rode = false;
		int took = 0;
		for (; took < 900; took += 10) {
			context.waitTicks(200);
			String now = ask(p -> {
				var a = c.army(ids[1]);
				return a == null ? "gone" : a.order + " rail " + a.rail + " at " + (int) a.x + " " + (int) a.z + "; " + Rails.describe(War.get().save.rails.get(ids[0]));
			});
			if (now.contains("armies [" + ids[1])) rode = true;
			if (took % 100 == 0) say("  " + took + " s: " + now);
			if (ask(p -> c.army(ids[1]) == null || c.army(ids[1]).order != com.doctornowhere.campaign.Army.Order.MARCH)) break;
		}
		double left = ask(p -> {
			var a = c.army(ids[1]);
			var k = Rails.link(War.get(), War.get().save.rails.get(ids[0]));
			return a == null ? 1e9 : k.b().distance(a.x, a.z);
		});
		say("took the train: " + rode + ", there after " + took + " s, " + (int) left + " blocks from the middle of the town");
		check(rode && left < 220, "the army did not take the train");
	}

	private void map() {
		server(p -> {
			for (var s : War.get().map.sites) War.get().person(p).seen.add(s.id());
			Rails.cutAt(War.get(), rail, l.n / 2, 4, false, true);
		});
		run("gamemode survival", "item replace entity @s weapon.mainhand with doctor_nowhere:war_map");
		server(p -> com.doctornowhere.survival.Life.open(p, "map"));
		context.waitTicks(140);
		shot("map");
		context.runOnClient(c -> c.setScreen(null));
		run("dn war rail goto");
		context.waitTicks(40);
		server(p -> Rails.board(p));
		context.waitTicks(20);
		shot("board");
		context.runOnClient(c -> c.setScreen(null));
		clean();
	}
}
