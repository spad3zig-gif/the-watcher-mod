package com.doctornowhere.prison;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.survival.Survival;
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

/** Behind two fences. */
@SuppressWarnings("UnstableApiUsage")
public class PrisonTests implements FabricClientGameTest {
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
		System.out.println("[prison-test] " + s);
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
			context.takeScreenshot("prison_failed_" + name.replace(' ', '_'));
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
			for (var e : new ArrayList<>(War.get().world.getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(400), e -> !e.hasVehicle()))) if (!Captivity.held(p)) e.discard();
			for (WatcherEntity w : List.copyOf(HorrorDirector.get().watchers())) w.discard();
		});
		run("gamemode creative", "attribute @s minecraft:max_health base set 400", "effect give @s minecraft:instant_health 1 20 true", "effect clear @s", "clear @s", "time set 6000", "dn war do heal");
		context.waitTicks(5);
	}

	private void shot(String name) {
		context.takeScreenshot("prison_" + name);
	}

	private void settle(int ticks) {
		context.waitTicks(ticks);
		for (int i = 0; i < 24 && !context.computeOnClient(c -> c.worldRenderer.isTerrainRenderComplete()); i++) context.waitTicks(10);
	}

	public void runTest(ClientGameTestContext c0) {
		String only = String.valueOf(System.getenv("WATCHER_ONLY"));
		if (!only.equals("null") && !only.isEmpty() && !only.startsWith("prison") && !only.contains("+prison")) return;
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
			part("taken", this::taken);
			part("counted", this::counted);
			part("the low wire", this::wire);
			part("at night", this::night);
			part("the tunnel", this::tunnel);
			part("a work party", this::work);
			part("the list", this::list);
			part("the cell", this::cell);
			part("friends", this::friends);
			part("a deep one", this::deep);
			part("a helicopter", this::helicopter);
			say("things that failed and were skipped: " + com.doctornowhere.util.Guard.failed());
			if (!com.doctornowhere.util.Guard.failed().isEmpty()) failed.add("skipped: " + com.doctornowhere.util.Guard.failed());
		}
		say("finished in " + (System.currentTimeMillis() - started) / 1000 + " s, " + failed.size() + " failed: " + failed);
		if (!failed.isEmpty()) throw new AssertionError("prisons: " + failed);
	}

	// ----------------------------------------------------------------

	private String now() {
		return ask(Captivity::describe);
	}

	private boolean held() {
		return ask(Captivity::held);
	}

	private Compound camp() {
		return ask(Captivity::compound);
	}

	private void to(double u, double h, double v, float yaw, float pitch) {
		Compound k = camp();
		Vec3d at = k.spot(u, h, v);
		server(p -> p.networkHandler.requestTeleport(at.x, at.y, at.z, yaw, pitch));
	}

	private void hour(int t) {
		run("time set " + t);
		context.waitTicks(25);
	}

	/** Makes sure that somebody is a prisoner and has got through the first ten seconds of it. */
	private void inside() {
		run("gamemode survival");
		if (!held()) {
			hour(8000);
			run("dn war do jail");
		}
		for (int i = 0; i < 90 && (!held() || !now().contains("guards") || now().startsWith("free")); i++) context.waitTicks(20);
		context.waitTicks(240);
		server(p -> {
			War.get().person(p).solitary = 0;
			War.get().person(p).jailMissed = 0;
			Captivity.quiet(p, 0);
		});
		check(held(), "not a prisoner: " + now());
	}

	private void taken() {
		run("gamemode survival", "give @s minecraft:diamond 3", "give @s doctor_nowhere:rifle");
		hour(8000);
		server(p -> {
			DnConfig.get().prison.chance = 1;
			SoldierEntity s = SoldierEntity.spawn(War.get().world, Mc.pos(p).add(6, 0, 0), Faction.NINTH_DIVISION, SoldierEntity.Role.REGULAR, -3);
			p.setHealth(1);
			p.damage(War.get().world, com.doctornowhere.war.Ballistics.source(War.get().world, com.doctornowhere.war.Ballistics.BULLET, s), 9000);
		});
		context.waitTicks(20);
		say("  " + now());
		check(held(), "nobody takes him along");
		boolean built = false;
		for (int i = 0; i < 60 && !built; i++) {
			context.waitTicks(20);
			built = now().contains("guards");
		}
		context.waitTicks(260);
		say("  " + now());
		check(built, "the camp is never built");
		int left = ask(p -> {
			int n = 0;
			for (int i = 0; i < p.getInventory().size(); i++) if (!p.getInventory().getStack(i).isEmpty()) n++;
			return n;
		});
		check(left == 0, "he still has " + left + " things on him");
		shot("woke");
		run("gamemode creative");
		server(p -> {
			p.getAbilities().flying = true;
			p.sendAbilitiesUpdate();
		});
		to(34, 24, 34, 135, 38);
		settle(60);
		shot("above");
		to(0, 1.2, 8, 180, 4);
		settle(30);
		shot("square");
		to(8, 1.2, 0, -90, 0);
		settle(30);
		shot("fence");
		to(-6, 1.1, -9, 90, 8);
		settle(30);
		shot("hut");
		run("gamemode survival");
	}

	private void counted() {
		inside();
		hour(6600);
		to(-10, 1, -9, 0, 0);
		hour(10800);
		context.waitTicks(60);
		int was = ask(p -> War.get().person(p).jailMissed);
		hour(12000);
		context.waitTicks(40);
		int missed = ask(p -> War.get().person(p).jailMissed);
		hour(23400);
		to(0, 0, 3, 180, 0);
		context.waitTicks(200);
		shot("roll_call");
		int standing = ask(p -> (int) War.get().world.getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(12), s -> s.role() == SoldierEntity.Role.PRISONER).stream().count());
		hour(800);
		context.waitTicks(40);
		int after = ask(p -> War.get().person(p).jailMissed);
		say("missed once: " + was + " -> " + missed + "; with " + standing + " others on the square: " + after + "; " + now());
		check(missed == was + 1 && after == missed, "they cannot count");
		check(standing >= 5, "nobody else is on the square");
	}

	private void wire() {
		inside();
		hour(6700);
		run("effect give @s minecraft:regeneration 60 4 true");
		to(22, 0, 0, 90, 0);
		boolean back = false;
		double least = 99999;
		for (int i = 0; i < 40 && !back; i++) {
			context.waitTicks(10);
			least = Math.min(least, ask(p -> (double) p.getHealth()));
			back = ask(p -> War.get().person(p).solitary > 0);
			if (i == 6) shot("low_wire");
			if (!back && i % 6 == 5) to(22, 0, 0, 90, 0);
		}
		say(String.format("beyond the low wire: health down to %.0f, in the cell: %s; %s", least, back, now()));
		check(least < 399 || back, "nobody shoots");
		run("effect clear @s");
	}

	private void night() {
		inside();
		hour(6700);
		to(-10, 1, -9, 0, 0);
		hour(14000);
		context.waitTicks(80);
		shot("hut_at_night");
		check(ask(p -> War.get().person(p).solitary) == 0, "in the cell for being in bed");
		run("gamemode creative");
		server(p -> {
			p.getAbilities().flying = true;
			p.sendAbilitiesUpdate();
		});
		to(20, 13, 30, 155, 28);
		context.waitTicks(80);
		shot("searchlights_0");
		context.waitTicks(60);
		shot("searchlights_1");
		run("gamemode survival");
		boolean caught = false;
		int s = 0;
		for (; s < 60 && !caught; s++) {
			if (s % 5 == 0) to(0, 0, 4, 0, 0);
			context.waitTicks(20);
			caught = ask(p -> War.get().person(p).solitary > 0);
		}
		say("on the square at night: caught after " + s + " s: " + caught + "; " + now());
		check(caught, "nobody sees him");
		context.waitTicks(160);
		shot("cell");
		double du = ask(p -> p.getX()) - camp().d.x;
		check(du < -11, "he is not in the cell");
	}

	private void tunnel() {
		server(p -> {
			DnConfig.get().prison.tunnel = 0.12;
			DnConfig.get().prison.nightDig = 9999;
		});
		inside();
		hour(6700);
		to(-13, 1, -8, 180, 60);
		hour(14000);
		to(-13, 1, -7, 180, 60);
		context.waitTicks(30);
		String before = now();
		context.getInput().holdKey(o -> o.sneakKey);
		boolean done = false;
		int boards = 0;
		for (int i = 0; i < 260 && !done; i++) {
			context.waitTicks(20);
			int n = ask(p -> Captivity.compound(p) == null ? -1 : Captivity.compound(p).d.dug);
			done = n >= Compound.LENGTH;
			if (i == 12) shot("digging");
			if (i % 5 == 4) server(p -> Captivity.compound(p).d.earth = 0);
			if (i % 40 == 39) say("  " + now());
		}
		context.getInput().releaseKey(o -> o.sneakKey);
		say("dug: " + before + " -> " + now());
		check(done, "it is never finished");
		// and through it, on foot as far as a test can
		Compound k = camp();
		String shut = ask(p -> {
			StringBuilder all = new StringBuilder();
			for (int i = 1; i < Compound.LENGTH - 1; i++) { // the last spadeful is left until somebody goes through
				BlockPos b = k.tunnel(i);
				var is = War.get().world.getBlockState(b);
				if (!is.getCollisionShape(War.get().world, b).isEmpty() && !is.isOf(net.minecraft.block.Blocks.LADDER)) all.append(i).append(": ").append(is.getBlock().getName().getString()).append(" at ").append(b.toShortString()).append("; ");
			}
			return all.toString();
		});
		if (!shut.isEmpty()) say("in the way: " + shut + " the hut stands at " + k.at(0, 0, 0).toShortString());
		check(shut.isEmpty(), "there is something in the way down there: " + shut);
		server(p -> {
			BlockPos b = k.tunnel(Compound.DEEP + 8);
			p.networkHandler.requestTeleport(b.getX() + 0.5, b.getY(), b.getZ() + 0.5, 180, 0);
		});
		context.waitTicks(20);
		shot("in_the_tunnel");
		server(p -> {
			BlockPos b = k.tunnel(Compound.LENGTH - 1);
			p.networkHandler.requestTeleport(b.getX() + 0.5, b.getY() + 1, b.getZ() - 1.5, 180, 0);
		});
		context.waitTicks(40);
		shot("outside");
		check(ask(p -> War.get().person(p).solitary) == 0, "seen at the exit");
		away(k, 110);
		context.waitTicks(80);
		String gone = now();
		hunted(k, gone);
		server(p -> {
			DnConfig.get().prison.tunnel = 1;
			DnConfig.get().prison.nightDig = 110;
		});
	}

	private void away(Compound k, double far) {
		server(p -> {
			double x = k.d.x + 0.5, z = k.d.z - far;
			War.get().world.getChunk((int) x >> 4, (int) z >> 4);
			p.networkHandler.requestTeleport(x, War.get().world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z)), z, 0, 0);
		});
	}

	private void hunted(Compound k, String gone) {
		hour(23400);
		hour(800);
		context.waitTicks(40);
		say("  " + gone + " | " + now());
		check(now().contains("hunted"), "nobody misses him");
		boolean dogs = false;
		for (int i = 0; i < 90 && !dogs; i++) {
			context.waitTicks(20);
			dogs = now().contains("2 dogs");
		}
		context.waitTicks(60);
		shot("hunt");
		say("  " + now());
		check(dogs, "no dogs");
		// a stream
		server(p -> {
			BlockPos b = p.getBlockPos();
			for (BlockPos q : BlockPos.iterate(b.add(-5, -1, -5), b.add(5, 0, 5))) War.get().world.setBlockState(q, net.minecraft.block.Blocks.WATER.getDefaultState());
		});
		boolean lost = false;
		for (int i = 0; i < 14 && !lost; i++) {
			context.waitTicks(20);
			lost = now().contains("trail lost");
		}
		say("  after some water: " + now());
		check(lost, "the dogs do not lose the trail in water");
		int far = 120;
		for (; far < 1400 && held(); far += 90) {
			away(k, far);
			context.waitTicks(60);
			run("effect give @s minecraft:resistance 20 4 true");
		}
		say("free after " + far + " blocks: " + now());
		check(!held(), "he never gets away");
	}

	private void work() {
		inside();
		hour(6700);
		hour(800);
		context.waitTicks(120);
		Compound k = camp();
		Vec3d q = ask(p -> k.quarrySpot(-6, 6));
		server(p -> p.networkHandler.requestTeleport(q.x, q.y, q.z, 180, 5));
		for (int i = 0; i < 20; i++) context.waitTicks(20);
		shot("quarry");
		say("  at the stones: " + now());
		check(ask(p -> War.get().person(p).solitary) == 0, "in the cell for working");
		// behind the stones, and further
		boolean away = false;
		for (int i = 0; i < 12 && !away; i++) {
			away(k, 100 + i * 4); // not to the south, where something else lives in this world
			context.waitTicks(20);
			away = !now().contains("cell 1");
		}
		boolean missed = false;
		for (int i = 0; i < 80 && !missed; i++) {
			context.waitTicks(20);
			missed = now().contains("hunted");
		}
		say("slipped away from the stones: " + away + ", missed: " + missed + "; " + now());
		check(missed, "nobody notices that he is gone");
		server(p -> War.get().person(p).jailDay = War.get().day());
		// brought back
		server(p -> {
			p.setHealth(1);
			p.damage(War.get().world, p.getDamageSources().generic(), 9000);
		});
		context.waitTicks(200);
		say("caught: " + now());
		check(held() && ask(p -> War.get().person(p).solitary) > 0, "he is not in the cell");
	}

	private void list() {
		inside();
		hour(12100);
		run("dn war do jailfree");
		to(0, 0, 3, 180, 0);
		hour(23400);
		boolean out = false;
		for (int i = 0; i < 40 && !out; i++) {
			context.waitTicks(20);
			out = !held();
		}
		context.waitTicks(80);
		shot("exchanged");
		int things = ask(p -> com.doctornowhere.survival.Life.count(p, net.minecraft.item.Items.DIAMOND));
		say("exchanged: " + out + ", with " + things + " of his diamonds; " + now());
		check(out, "nobody reads his name");
		check(things == 3, "his things are gone");
	}

	private double u() {
		Compound k = camp();
		return ask(p -> p.getX()) - k.d.x;
	}

	private int cell0() {
		return ask(p -> War.get().person(p).solitary);
	}

	/** Nobody stays in there for good, and nobody goes round in circles. */
	private void cell() {
		DnConfig.get().prison.cellSeconds = 12;
		run("gamemode survival", "dn free @s");
		context.waitTicks(120);
		hour(14000);
		run("dn war do jail"); // brought in after dark
		for (int i = 0; i < 90 && (!held() || !now().contains("guards")); i++) context.waitTicks(20);
		context.waitTicks(20 * 30);
		shot("arrived_at_night");
		say("arrived at night: " + now() + ", " + (int) u() + " across");
		check(held() && cell0() == 0, "in the cell for arriving after dark");
		check(u() < -5, "not in the hut");
		// once is a warning
		server(p -> Captivity.quiet(p, 0));
		boolean thrown = false, caught = false;
		for (int i = 0; i < 70 && !caught; i++) {
			if (i % 4 == 0 && cell0() == 0) {
				server(p -> Captivity.quiet(p, 0));
				to(0, 0, 4, 0, 0);
			}
			context.waitTicks(20);
			caught = cell0() > 0;
			thrown |= !caught && u() < -5;
		}
		say("out at night: thrown back first " + thrown + ", then the cell " + caught);
		check(thrown && caught, "the first time is not a warning");
		// bleeding to death in there does not start it again
		context.waitTicks(110);
		int left = ask(Captivity::left);
		server(p -> {
			War.get().person(p).bleeding = true;
			Survival.safeFor(p, 0);
			p.setHealth(1);
			p.damage(War.get().world, p.getDamageSources().generic(), 9000);
		});
		context.waitTicks(25);
		int then = ask(Captivity::left);
		boolean bleeds = ask(p -> War.get().person(p).bleeding);
		say("died in the cell with " + left + " s to go, and now " + then + "; bleeding " + bleeds);
		check(then <= left && !bleeds, "it starts again");
		int s = 0;
		for (; s < 25 && cell0() > 0; s++) context.waitTicks(20);
		context.waitTicks(20);
		say("let out at night after " + s + " s: " + now() + ", " + (int) u() + " across");
		check(cell0() == 0 && u() > -13, "still in the cell");
		context.waitTicks(20 * 20);
		check(cell0() == 0, "straight back into the cell");
		// by day, and at roll call
		hour(8000);
		server(p -> War.get().person(p).solitary = 1);
		for (s = 0; s < 25 && cell0() > 0; s++) context.waitTicks(20);
		context.waitTicks(10);
		shot("let_out_by_day");
		double at = u();
		Compound k = camp();
		boolean open = ask(p -> War.get().world.getBlockState(k.at(-14, 1, 3)).get(net.minecraft.state.property.Properties.OPEN));
		say("let out by day after " + s + " s, " + (int) at + " across, the door open " + open);
		check(cell0() == 0 && at > -11 && open, "the door does not open");
		to(-14, 1, 5, 0, 0); // he goes back in, of all things
		context.waitTicks(20 * 40);
		check(ask(p -> War.get().world.getBlockState(k.at(-14, 1, 3)).get(net.minecraft.state.property.Properties.OPEN)), "locked in by accident");
		hour(10800);
		context.waitTicks(20 * 30);
		server(p -> Captivity.quiet(p, 0));
		hour(12000);
		context.waitTicks(40);
		say("missed one count: " + now() + ", " + (int) u() + " across");
		check(cell0() == 0 && Math.abs(u()) < 5, "nobody fetched him");
		// and out of it, five times, wherever that may be
		StringBuilder out = new StringBuilder();
		hour(8000);
		run("give @s minecraft:emerald 7");
		for (int i = 0; i < 5; i++) {
			if (!held()) {
				int far = i;
				server(p -> {
					var sites = War.get().map.sites;
					var to = sites.get((far * 7 + 3) % sites.size());
					p.networkHandler.requestTeleport(to.x() + 0.5, 200, to.z() + 0.5, 0, 0);
					Survival.safeFor(p, 400);
				});
				run("dn war do jail");
				context.waitTicks(20 * 14);
			}
			boolean was = held();
			run("dn free @s");
			context.waitTicks(140);
			double y = ask(p -> p.getY());
			boolean alive = ask(p -> p.isAlive());
			int things = ask(p -> com.doctornowhere.survival.Life.count(p, net.minecraft.item.Items.EMERALD));
			out.append(was).append(' ').append((int) y).append(' ').append(things).append(held() || !alive || y < 40 || things != 7 || !was ? " WRONG; " : "; ");
		}
		shot("freed");
		say("freed by command: " + out);
		check(!out.toString().contains("WRONG"), out.toString());
		double chance = DnConfig.get().prison.chance;
		DnConfig.get().prison.chance = 1;
		String again = ask(p -> {
			War war = War.get();
			var side = com.doctornowhere.war.Faction.at(war.person(p).jailSide); // those who had him last have a camp for certain
			SoldierEntity e = SoldierEntity.spawn(war.world, com.doctornowhere.util.Mc.around(p, 0, 4), side, SoldierEntity.Role.REGULAR, -1);
			long ago = war.world.getTime() - war.person(p).letGo;
			boolean first = Captivity.takes(p, p.getDamageSources().mobAttack(e));
			war.person(p).letGo = war.world.getTime() - 24001;
			boolean later = Captivity.takes(p, p.getDamageSources().mobAttack(e)); // and a day later they would
			String t = "let go " + ago + " ticks ago by " + side.id + ", taken at once " + first + ", a day later " + later;
			e.discard();
			return t;
		});
		DnConfig.get().prison.chance = chance;
		say(again);
		check(again.contains("at once false"), "taken again as soon as he is out");
		check(again.contains("later true"), "never taken again");
		run("dn free @s");
		context.waitTicks(100);
		DnConfig.get().prison.cellSeconds = 150;
	}

	private void friends() {
		run("gamemode survival", "give @s minecraft:gold_ingot 5");
		inside();
		hour(6700);
		Compound k = camp();
		server(p -> {
			for (var s : War.get().world.getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(90), s -> s.role() != SoldierEntity.Role.PRISONER)) s.discard();
		});
		context.waitTicks(320);
		boolean out = !held();
		BlockPos box = k.at(-12, 1, 24);
		boolean mine = ask(p -> Captivity.box(p, box));
		int gold = ask(p -> com.doctornowhere.survival.Life.count(p, net.minecraft.item.Items.GOLD_INGOT));
		say("without guards: free " + out + ", the box in the office " + mine + " with " + gold + " of 5 bars");
		check(out && mine && gold == 5, "that is not a rescue");
	}

	// ---------------------------------------------------------------- twenty rooms

	private com.doctornowhere.war.Deep.Data d;

	/** For the camera, before anybody finds the generator. */
	private void lights() {
		server(p -> {
			for (int i = 0; i < 20; i++) {
				Vec3d v = com.doctornowhere.war.Deep.inside(d, i);
				for (int h = 2; h < 4; h++) for (int dx = -3; dx <= 3; dx += 3) War.get().world.setBlockState(BlockPos.ofFloored(v).add(dx, h, 0), net.minecraft.block.Blocks.LIGHT.getDefaultState(), 2);
			}
		});
	}

	private void inspect(int room, String name) {
		Vec3d at = com.doctornowhere.war.Deep.inside(d, room);
		if (room < 0) look(at.x - 3, at.y + 0.1, at.z, at.x + 20, at.y + 1.5, at.z);
		else {
			int side = room % 10 < 5 ? 1 : -1; // from the door, into the room
			look(at.x, at.y + 0.1, at.z + side * 2.6, at.x - 1.5, at.y + 0.6, at.z - side * 4);
		}
		settle(20);
		shot(name);
	}

	private void deep() {
		server(p -> Captivity.release(p));
		run("gamemode creative", "effect give @s minecraft:night_vision infinite 0 true");
		server(p -> {
			DnConfig.get().war.hangars = 9;
			d = com.doctornowhere.war.Deep.nearest(War.get(), p.getX(), p.getZ(), 3, true);
			DnConfig.get().war.hangars = 1;
		});
		check(d != null, "there is none");
		run("dn war do hangar");
		boolean built = false;
		int s = 0;
		for (; s < 90 && !built; s++) {
			context.waitTicks(20);
			built = ask(p -> d.ready);
		}
		say("built after " + s + " s at " + d.x + " " + d.y + " " + d.z + ", home of " + d.who + ", " + this.<List<com.doctornowhere.war.Deep.Room>>ask(p -> List.of(com.doctornowhere.war.Deep.plan(d, War.get().map.seed))));
		check(built, "it is never built");
		BlockPos e = ask(p -> com.doctornowhere.war.Deep.entry(War.get(), d));
		look(e.getX() - 12, e.getY() + 7, e.getZ() - 12, d.x - 12, e.getY() + 2, d.z);
		settle(60);
		shot("deep_door");
		int hy = ask(p -> War.get().world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, d.x + 20, d.z + 12));
		look(d.x + 26, hy + 4, d.z + 4, d.x + 20, hy + 2, d.z + 27);
		settle(40);
		shot("deep_hangar");
		inspect(-1, "deep_corridor");
		inspect(-2, "deep_corridor_low");
		look(d.x + 55.5, d.y + 0.1, d.z + 0.5, d.x + 60, d.y - 3, d.z + 2);
		settle(10);
		shot("deep_stairs");
		// down the stairs on foot, by the shape of them: every step can be stood on
		com.doctornowhere.war.Deep.Room[] plan = ask(p -> com.doctornowhere.war.Deep.plan(d, War.get().map.seed));
		lights();
		for (int i = 0; i < 20; i++) inspect(i, "deep_" + String.format("%02d_", i) + plan[i].name().toLowerCase());
		int seen = ask(p -> d.seen.size());
		// fuel in the generator, then the switch
		int power = 0, command = 0, vault = 0;
		for (int i = 0; i < 20; i++) {
			if (plan[i] == com.doctornowhere.war.Deep.Room.POWER) power = i;
			if (plan[i] == com.doctornowhere.war.Deep.Room.COMMAND) command = i;
			if (plan[i] == com.doctornowhere.war.Deep.Room.VAULT) vault = i;
		}
		int pw = power, cm = command, vt = vault;
		boolean shut = ask(p -> !open(vt));
		server(p -> {
			BlockPos g = new BlockPos(d.x + 1 + pw % 5 * 10 + 5, d.y, d.z + (pw < 5 ? -12 : 2) + 5);
			var b = War.get().world.getBlockState(g);
			say("  the generator: " + b);
			War.get().world.setBlockState(g, b.with(com.doctornowhere.block.WarBlocks.Generator.FUEL, 2));
		});
		context.waitTicks(60);
		boolean lit = ask(p -> d.power);
		run("effect clear @s minecraft:night_vision");
		inspect(-1, "deep_light");
		server(p -> {
			BlockPos l = new BlockPos(d.x + 1 + cm % 5 * 10 + 5, d.y - 8, d.z + (cm % 10 < 5 ? -11 : 11));
			var b = War.get().world.getBlockState(l);
			say("  the switch: " + b);
			War.get().world.setBlockState(l, b.with(net.minecraft.state.property.Properties.POWERED, true));
		});
		context.waitTicks(60);
		boolean opened = ask(p -> open(vt));
		inspect(vt, "deep_vault_open");
		int loot = ask(p -> {
			int n = 0;
			for (BlockPos q : BlockPos.iterate(d.x, d.y - 10, d.z - 12, d.x + 54, d.y + 4, d.z + 12)) if (War.get().world.getBlockEntity(q) instanceof net.minecraft.block.entity.LootableContainerBlockEntity c) for (int i = 0; i < c.size(); i++) if (!c.getStack(i).isEmpty()) n++;
			return n;
		});
		int lives = ask(p -> War.get().world.getEntitiesByClass(SoldierEntity.class, new net.minecraft.util.math.Box(d.x, d.y - 12, d.z - 13, d.x + 55, d.y + 5, d.z + 13), x -> true).size());
		say("rooms seen " + seen + ", light " + lit + ", vault " + (shut ? "shut" : "open") + " -> " + (opened ? "open" : "shut") + ", " + loot + " stacks in boxes, " + lives + " people");
		check(seen >= 18 && lit && shut && opened && loot > 30, "something down there is not right");
	}

	private boolean open(int vt) {
		var b = War.get().world.getBlockState(new BlockPos(d.x + 1 + vt % 5 * 10 + 5, d.y - 9, d.z + (vt % 10 < 5 ? -2 : 2)));
		return b.isOf(net.minecraft.block.Blocks.IRON_DOOR) && b.get(net.minecraft.state.property.Properties.OPEN);
	}

	private void helicopter() {
		run("gamemode survival");
		com.doctornowhere.entity.VehicleEntity v = null;
		if (d != null) v = ask(p -> War.get().world.getEntitiesByClass(com.doctornowhere.entity.VehicleEntity.class, new net.minecraft.util.math.Box(d.x, d.y, d.z + 10, d.x + 40, d.y + 60, d.z + 45), x -> x.kind() == com.doctornowhere.entity.VehicleEntity.Kind.HELICOPTER).stream().findFirst().orElse(null));
		boolean there = v != null;
		var h = v != null ? v : ask(p -> {
			var x = com.doctornowhere.entity.VehicleEntity.spawn(War.get().world, Mc.pos(p).add(0, 1, 5), com.doctornowhere.entity.VehicleEntity.Kind.HELICOPTER, Faction.FREE_CAMPS, 0);
			x.grounded(0.2F);
			return x;
		});
		server(p -> p.networkHandler.requestTeleport(h.getX() + 3, h.getY() + 0.2, h.getZ() - 6, 30, 0));
		settle(40);
		shot("heli_found");
		// what it wants
		run("give @s doctor_nowhere:scrap_metal 32", "give @s doctor_nowhere:fuel 2");
		int scrap = 0;
		for (int i = 0; i < 30 && ask(p -> h.health()) < 170; i++, scrap++) {
			server(p -> {
				for (int k = 0; k < 9; k++) if (p.getInventory().getStack(k).isOf(com.doctornowhere.item.ModItems.SCRAP_METAL)) p.getInventory().setSelectedSlot(k);
				h.interact(p, net.minecraft.util.Hand.MAIN_HAND);
			});
			context.waitTicks(1);
		}
		server(p -> {
			for (int k = 0; k < 9; k++) if (p.getInventory().getStack(k).isOf(com.doctornowhere.item.ModItems.FUEL)) p.getInventory().setSelectedSlot(k);
			h.interact(p, net.minecraft.util.Hand.MAIN_HAND);
			p.getInventory().clear();
			h.interact(p, net.minecraft.util.Hand.MAIN_HAND);
		});
		context.waitTicks(10);
		boolean in = ask(p -> p.getVehicle() == h);
		double y0 = ask(p -> h.getY()), x0 = ask(p -> h.getX()), z0 = ask(p -> h.getZ());
		context.waitTicks(200);
		shot("heli_rotor");
		// out of the hangar first, then up
		context.getInput().holdKey(o -> o.jumpKey);
		context.waitTicks(12);
		context.getInput().releaseKey(o -> o.jumpKey);
		context.getInput().holdKey(o -> o.forwardKey);
		context.waitTicks(55);
		context.getInput().releaseKey(o -> o.forwardKey);
		context.waitTicks(25);
		shot("heli_out");
		context.getInput().holdKey(o -> o.jumpKey);
		context.waitTicks(100);
		shot("heli_climb");
		context.getInput().holdKey(o -> o.forwardKey);
		context.waitTicks(60);
		context.getInput().releaseKey(o -> o.jumpKey);
		context.waitTicks(100);
		shot("heli_fly");
		double far = Math.hypot(ask(p -> h.getX()) - x0, ask(p -> h.getZ()) - z0), up = ask(p -> h.getY()) - y0;
		float hull = ask(p -> h.health());
		context.getInput().holdKey(o -> o.leftKey);
		context.waitTicks(40);
		context.getInput().releaseKey(o -> o.leftKey);
		shot("heli_turn");
		context.getInput().releaseKey(o -> o.forwardKey);
		context.waitTicks(80);
		// and down again
		context.getInput().holdKey(o -> o.sprintKey);
		boolean down = false;
		for (int i = 0; i < 60 && !down; i++) {
			context.waitTicks(10);
			down = ask(p -> h.isOnGround() || h.isTouchingWater());
		}
		context.getInput().releaseKey(o -> o.sprintKey);
		context.waitTicks(20);
		shot("heli_down");
		float after = ask(p -> h.health());
		float me = ask(p -> p.getHealth());
		say(String.format("in the hangar %s, %d pieces of scrap, aboard %s, flew %.0f blocks and %.0f up, hull %.0f, down %s, hull %.0f, pilot %.0f", there, scrap, in, far, up, hull, down, after, me));
		check(in && far > 60 && up > 20 && down && after > 60, "that is not flying");
		// shot down
		server(p -> h.fuel(2400));
		context.getInput().holdKey(o -> o.jumpKey);
		context.waitTicks(260);
		context.getInput().releaseKey(o -> o.jumpKey);
		server(p -> h.hurt(9999, null));
		boolean out = false;
		for (int i = 0; i < 60 && !out; i++) {
			context.waitTicks(10);
			out = ask(p -> p.getVehicle() == null);
			if (i == 2) shot("heli_hit");
		}
		context.waitTicks(30);
		say("shot down: out " + out + ", alive " + ask(p -> p.isAlive()) + ", health " + ask(p -> p.getHealth()));
		check(out && ask(p -> p.isAlive()), "nobody walks away from it");
		shot("heli_wreck");
	}
}
