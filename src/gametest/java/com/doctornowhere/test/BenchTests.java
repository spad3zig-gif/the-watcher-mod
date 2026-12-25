package com.doctornowhere.test;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.war.War;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Faction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.server.network.ServerPlayerEntity;

import java.util.ArrayList;
import java.util.List;

/** How long one picture takes. The same scenes for every version, so that they can be put next to each other. */
@SuppressWarnings("UnstableApiUsage")
public class BenchTests implements FabricClientGameTest {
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
		System.out.println("[bench-test] " + s);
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
			context.takeScreenshot("bench_failed_" + name.replace(' ', '_'));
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
		context.takeScreenshot("bench_" + name);
	}

	private void settle(int ticks) {
		context.waitTicks(ticks);
		for (int i = 0; i < 24 && !context.computeOnClient(c -> c.worldRenderer.isTerrainRenderComplete()); i++) context.waitTicks(10);
	}

	public void runTest(ClientGameTestContext c0) {
		String only = String.valueOf(System.getenv("WATCHER_ONLY"));
		if (!only.startsWith("bench")) return;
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
			part("cost", this::cost);
			say("things that failed and were skipped: " + com.doctornowhere.util.Guard.failed());
			if (!com.doctornowhere.util.Guard.failed().isEmpty()) failed.add("skipped: " + com.doctornowhere.util.Guard.failed());
		}
		say("finished in " + (System.currentTimeMillis() - started) / 1000 + " s, " + failed.size() + " failed: " + failed);
		if (!failed.isEmpty()) throw new AssertionError("bench: " + failed);
	}


	/** A flat field high up, so that nothing else is in the picture. */
	private double[] field(int half, String block) {
		run("tp @s ~ 160 ~");
		context.waitTicks(10);
		double[] at = ask(p -> new double[]{Math.floor(p.getX()) + 0.5, 160, Math.floor(p.getZ()) + 0.5});
		for (int x = -half; x < half; x += 16) for (int z = -half; z < half; z += 16)
			run(String.format(java.util.Locale.ROOT, "fill %d 158 %d %d 159 %d %s", (int) at[0] + x, (int) at[2] + z, (int) at[0] + x + 15, (int) at[2] + z + 15, block));
		return at;
	}

	private SoldierEntity man(double x, double y, double z, float yaw, int i, SoldierEntity.Role r) {
		return ask(p -> {
			SoldierEntity s = SoldierEntity.spawn(Mc.world(p), new Vec3d(x, y, z), Faction.EVERY[i % Faction.EVERY.length], r, i * 7);
			s.setAiDisabled(true);
			s.refreshPositionAndAngles(x, y, z, yaw, 0);
			s.setBodyYaw(yaw);
			s.setHeadYaw(yaw);
			return s;
		});
	}

	/** Milliseconds for one picture of the world. */
	private double time(int n) {
		return context.computeOnClient(c -> {
			for (int i = 0; i < 4; i++) c.gameRenderer.render(net.minecraft.client.render.RenderTickCounter.ONE, true);
			org.lwjgl.opengl.GL11.glFinish();
			long t = System.nanoTime();
			for (int i = 0; i < n; i++) c.gameRenderer.render(net.minecraft.client.render.RenderTickCounter.ONE, true);
			org.lwjgl.opengl.GL11.glFinish();
			return (System.nanoTime() - t) / 1e6 / n;
		});
	}

	private void cost() {
		double[] at = field(48, "minecraft:grass_block");
		double x = at[0], z = at[2];
		run("time set 6000");
		context.runOnClient(c -> c.options.hudHidden = true);
		for (int i = 0; i < 40; i++) man(x - 28 + i % 10 * 5, 160, z - 32 + i / 10 * 6, 180, i, SoldierEntity.Role.REGULAR);
		context.waitTicks(10);
		time(160); // until the machine has got used to it
		for (String preset : new String[]{"low", "medium", "high", "ultra"}) {
			server(p -> Mc.world(p).getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(200), e -> true).forEach(net.minecraft.entity.Entity::discard));
			context.runOnClient(c -> DnConfig.get().graphics.apply(preset));
			look(x, 163, z - 44, x, 160, z);
			settle(30);
			double empty = time(40);
			for (int i = 0; i < 150; i++) man(x - 28 + i % 15 * 4, 160, z - 32 + i / 15 * 6, 180, i, SoldierEntity.Role.REGULAR);
			context.waitTicks(30);
			double people = time(40);
			shot("people_" + preset);
			server(p -> Mc.world(p).getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(200), e -> true).forEach(net.minecraft.entity.Entity::discard));
			for (int i = 0; i < 8; i++) {
				int k = i;
				ask(p -> {
					var w = HorrorDirector.get().spawn(p, com.doctornowhere.entity.Creature.values()[k * 2 % com.doctornowhere.entity.Creature.values().length], new Vec3d(x - 14 + k * 4, 160, z - 30 + k % 2 * 22), WatcherEntity.Mode.WATCH, 4000, true);
					if (w != null) w.setAiDisabled(true);
					return 0;
				});
			}
			context.waitTicks(25);
			double beasts = time(40);
			shot("beasts_" + preset);
			server(p -> List.copyOf(HorrorDirector.get().watchers()).forEach(net.minecraft.entity.Entity::discard));
			context.waitTicks(5);
			say(String.format(java.util.Locale.ROOT, "%s: empty %.1f ms, 150 people +%.1f ms, 8 monsters +%.1f ms", preset, empty, people - empty, beasts - empty));
		}
	}

}
