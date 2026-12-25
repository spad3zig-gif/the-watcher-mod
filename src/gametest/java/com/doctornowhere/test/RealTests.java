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

/** The look of 0.28: what it costs, what it does, and whether it goes away when it should. */
@SuppressWarnings("UnstableApiUsage")
public class RealTests implements FabricClientGameTest {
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
		System.out.println("[real-test] " + s);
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
			context.takeScreenshot("real_failed_" + name.replace(' ', '_'));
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
		context.takeScreenshot("real_" + name);
	}

	private void settle(int ticks) {
		context.waitTicks(ticks);
		for (int i = 0; i < 24 && !context.computeOnClient(c -> c.worldRenderer.isTerrainRenderComplete()); i++) context.waitTicks(10);
	}

	public void runTest(ClientGameTestContext c0) {
		String only = String.valueOf(System.getenv("WATCHER_ONLY"));
		if (!only.startsWith("real")) return;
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
			part("shapes", this::shapes);
			part("pace", this::pace);
			part("holes", this::holes);
			part("eyes", this::eyes);
			part("horizon", this::horizon);
			part("hours", this::hours);
			part("walk", this::walk);
			say("things that failed and were skipped: " + com.doctornowhere.util.Guard.failed());
			if (!com.doctornowhere.util.Guard.failed().isEmpty()) failed.add("skipped: " + com.doctornowhere.util.Guard.failed());
		}
		say("finished in " + (System.currentTimeMillis() - started) / 1000 + " s, " + failed.size() + " failed: " + failed);
		if (!failed.isEmpty()) throw new AssertionError("real: " + failed);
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

	private int client(java.util.function.ToIntFunction<net.minecraft.client.MinecraftClient> f) {
		return context.computeOnClient(c -> f.applyAsInt(c));
	}

	/** What the pairs and the simpler shapes come to. */
	private void shapes() {
		for (String n : new String[]{"people/body_alder_rangers", "people/kit_3", "pale_witness", "the_ditcher"}) {
			String s = context.computeOnClient(c -> {
				var m = com.doctornowhere.client.model.CreatureMesh.load(n);
				long until = System.currentTimeMillis() + 6000;
				while (m.weight(0.2F)[1] == m.weight(0)[1] && System.currentTimeMillis() < until && !n.startsWith("people")) Thread.onSpinWait();
				return java.util.Arrays.toString(m.weight(0)) + " " + java.util.Arrays.toString(m.weight(0.04F)) + " " + java.util.Arrays.toString(m.weight(0.09F));
			});
			say("shape " + n + ": " + s);
		}
	}

	/** Goes down when it is slow, comes back when it is not, and does not go up and down all the time. */
	private void pace() {
		String log = context.computeOnClient(c -> {
			var p = new StringBuilder();
			String was = DnConfig.get().graphics.keepAbove;
			DnConfig.get().graphics.keepAbove = "60";
			com.doctornowhere.client.render.Pace.reset();
			for (int i = 0; i < 6; i++) com.doctornowhere.client.render.Pace.second(70, 1000);
			p.append(com.doctornowhere.client.render.Pace.step());
			for (int i = 0; i < 9; i++) com.doctornowhere.client.render.Pace.second(40, 1000);
			p.append(com.doctornowhere.client.render.Pace.step());
			for (int i = 0; i < 30; i++) com.doctornowhere.client.render.Pace.second(20, 1000);
			p.append(com.doctornowhere.client.render.Pace.step());
			for (int i = 0; i < 26; i++) com.doctornowhere.client.render.Pace.second(90, 1000);
			p.append(com.doctornowhere.client.render.Pace.step());
			int turns = 0, last = com.doctornowhere.client.render.Pace.step();
			for (int i = 0; i < 1200; i++) { // twenty minutes on a machine that can do all but the last of it
				com.doctornowhere.client.render.Pace.second(com.doctornowhere.client.render.Pace.step() < 2 ? 44 : 80, 1000);
				if (com.doctornowhere.client.render.Pace.step() != last) turns++;
				last = com.doctornowhere.client.render.Pace.step();
			}
			p.append(" ").append(turns);
			DnConfig.get().graphics.keepAbove = "off";
			com.doctornowhere.client.render.Pace.second(5, 1000);
			p.append(" ").append(com.doctornowhere.client.render.Pace.step());
			DnConfig.get().graphics.keepAbove = was;
			com.doctornowhere.client.render.Pace.reset();
			return p.toString();
		});
		say("pace: " + log);
		String[] s = log.split(" ");
		check(s[0].equals("0254"), "steps were " + s[0]);
		check(Integer.parseInt(s[1]) < 26, "it went up and down " + s[1] + " times");
		check(s[2].equals("0"), "off did not turn it off");
	}

	private void holes() {
		context.runOnClient(c -> {
			DnConfig.get().graphics.apply("high");
			c.options.hudHidden = true;
		});
		double[] at = field(16, "minecraft:grass_block");
		int x = (int) Math.floor(at[0]), z = (int) Math.floor(at[2]);
		String[] walls = {"stone_bricks", "oak_planks", "iron_block", "white_wool", "sandstone"};
		for (int i = 0; i < walls.length; i++) run(String.format(java.util.Locale.ROOT, "fill %d 160 %d %d 163 %d minecraft:%s", x - 8 + i * 3, z + 7, x - 6 + i * 3, z + 7, walls[i]));
		run("gamemode creative", "time set 4000");
		look(x, 160, z + 2, x, 161.6, z + 7);
		context.waitTicks(30);
		java.util.Random r = new java.util.Random(3);
		for (int i = 0; i < 60; i++) {
			int k = i;
			double tx = x - 7.5 + r.nextDouble() * 14, ty = i % 6 == 0 ? 160 : 160.5 + r.nextDouble() * 2.6, tz = i % 6 == 0 ? z + 4.6 + r.nextDouble() * 2 : z + 7;
			server(p -> {
				Vec3d eye = p.getEyePos();
				com.doctornowhere.war.Ballistics.shoot(Mc.world(p), p, eye, new Vec3d(tx, ty, tz).subtract(eye).normalize(), com.doctornowhere.item.GunItem.Kind.RIFLE, 0, 1, false);
			});
			if (i % 6 == 5) context.waitTicks(1);
			if (k == 53) {
				context.waitTicks(2);
				shot("dust");
			}
		}
		context.waitTicks(70);
		int n = client(c -> com.doctornowhere.client.world.Holes.count());
		say("holes: " + n + " after 60 shots");
		check(n >= 48 && n <= 80, "only " + n + " holes");
		shot("holes_wall");
		look(x - 5.5, 160, z + 5.2, x - 6.5, 161.4, z + 7);
		context.waitTicks(20);
		shot("holes_near");
		run(String.format(java.util.Locale.ROOT, "fill %d 160 %d %d 163 %d minecraft:air", x - 8, z + 7, x + 6, z + 7));
		context.waitTicks(20);
		int left = client(c -> com.doctornowhere.client.world.Holes.count());
		check(left < n / 2, left + " holes in the air");
		look(x, 163, z - 4, x, 160, z + 5);
		context.waitTicks(10);
		server(p -> com.doctornowhere.war.Blast.at(Mc.world(p), null, new Vec3d(x + 0.5, 160.4, z + 5.5), 2.6F, false, false));
		context.waitTicks(3);
		shot("blast_3");
		context.waitTicks(9);
		shot("blast_12");
		context.waitTicks(80);
		shot("blast_burnt");
		int b = client(c -> com.doctornowhere.client.world.Holes.count()) - left;
		say("burnt sides: " + b);
		check(b > 8, "nothing burnt");
	}

	private void eyes() {
		context.runOnClient(c -> {
			DnConfig.get().accessibility.noExtraDarkness = false;
			DnConfig.get().graphics.apply("medium");
		});
		double[] at = field(16, "minecraft:stone");
		int x = (int) Math.floor(at[0]), z = (int) Math.floor(at[2]);
		run(String.format(java.util.Locale.ROOT, "fill %d 160 %d %d 166 %d minecraft:stone", x - 5, z - 9, x + 5, z + 3), String.format(java.util.Locale.ROOT, "fill %d 160 %d %d 162 %d minecraft:air", x - 1, z - 7, x + 1, z + 3), "time set 6000");
		look(x + 0.5, 160, z - 5.5, x + 0.5, 161, z - 9);
		settle(120);
		shot("eyes_dark_used_to_it");
		look(x + 0.5, 160, z + 5.5, x + 0.5, 162, z + 20);
		double[] most = {0, 9};
		for (int i = 0; i < 12; i++) {
			context.waitTicks(1);
			most[0] = Math.max(most[0], context.computeOnClient(c -> (double) com.doctornowhere.client.render.Lens.exposure()));
			if (i == 3 || i == 8) shot("eyes_out_" + i);
		}
		settle(140);
		double calm = context.computeOnClient(c -> (double) com.doctornowhere.client.render.Lens.exposure());
		shot("eyes_out_used_to_it");
		look(x + 0.5, 160, z - 5.5, x + 0.5, 161, z - 9);
		for (int i = 0; i < 14; i++) {
			context.waitTicks(1);
			most[1] = Math.min(most[1], context.computeOnClient(c -> (double) com.doctornowhere.client.render.Lens.exposure()));
			if (i == 12) shot("eyes_in_12");
		}
		say(String.format(java.util.Locale.ROOT, "eyes: out %.2f, calm %.2f, in %.2f", most[0], calm, most[1]));
		context.runOnClient(c -> DnConfig.get().accessibility.noExtraDarkness = true);
		check(most[0] > 1.15 && Math.abs(calm - 1) < 0.08 && most[1] < 0.85, "eyes do not adjust");
	}

	private void horizon() {
		context.runOnClient(c -> {
			DnConfig.get().graphics.apply("high");
			c.options.getViewDistance().setValue(12);
		});
		run("tp @s ~ ~ ~", "gamemode creative");
		double[] at = ask(p -> new double[]{p.getX(), Mc.world(p).getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING, (int) p.getX(), (int) p.getZ()) + 14, p.getZ()});
		for (String hour : new String[]{"6000", "12700", "18000"}) {
			run("time set " + hour);
			look(at[0], at[1], at[2], at[0] + 40, at[1] + 7, at[2] + 60);
			context.runOnClient(c -> com.doctornowhere.client.world.Smokes.clear());
			settle(60);
			server(p -> com.doctornowhere.network.Net.data(p, "horizon", "{\"x\":0.555,\"z\":0.832,\"d\":420,\"n\":20}"));
			context.waitTicks(330);
			shot("horizon_" + hour);
			server(p -> com.doctornowhere.network.Net.data(p, "horizon", "{\"x\":0.555,\"z\":0.832,\"d\":420,\"n\":20}"));
			for (int i = 0; i < 40; i++) {
				context.waitTicks(1);
				float f = context.computeOnClient(c -> com.doctornowhere.client.world.Smokes.light(0)[2]);
				if (f > 0.6F) break;
			}
			shot("horizon_flash_" + hour);
		}
		check(client(c -> com.doctornowhere.client.world.Smokes.count()) == 1, "there should be one column");
		context.runOnClient(c -> c.options.getViewDistance().setValue(8));
	}

	/** The same place at different times, in different weather, with less and less of the look. */
	private void hours() {
		context.runOnClient(c -> DnConfig.get().graphics.apply("high"));
		var s = ask(p -> War.get().map.sites.stream().filter(q -> q.size() == com.doctornowhere.war.WarMap.Size.VILLAGE).findFirst().orElse(null));
		run("tp @s " + s.x() + " 200 " + s.z());
		settle(80);
		int y = ask(p -> Mc.world(p).getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, s.x() + 14, s.z() + 18));
		look(s.x() + 14, y + 1, s.z() + 18, s.x(), y + 2.5, s.z());
		settle(100);
		for (String t : new String[]{"23300", "300", "6000", "10000", "12600", "18000"}) {
			run("time set " + t);
			context.waitTicks(50);
			shot("hour_" + t);
		}
		run("time set 8000", "weather rain");
		context.waitTicks(140);
		shot("hour_rain");
		run("weather thunder");
		context.waitTicks(140);
		shot("hour_storm");
		run("weather clear");
		context.waitTicks(140);
		for (int i = 0; i < com.doctornowhere.client.render.Pace.MOST; i++) {
			context.runOnClient(c -> {
				for (int k = 0; k < 4; k++) com.doctornowhere.client.render.Pace.second(33, 1000);
			});
			context.waitTicks(3);
			shot("less_" + client(c -> com.doctornowhere.client.render.Pace.step()));
		}
		context.runOnClient(c -> com.doctornowhere.client.render.Pace.reset());
	}

	private void walk() {
		context.runOnClient(c -> {
			DnConfig.get().graphics.apply("high");
			c.options.hudHidden = true;
		});
		double[] at = field(16, "minecraft:smooth_stone");
		double x = at[0], z = at[2];
		run("time set 5000");
		look(x - 5.2, 160.1, z, x, 161, z);
		SoldierEntity[] m = new SoldierEntity[7];
		for (int i = 0; i < 7; i++) m[i] = man(x + i % 2 * 1.5, 160, z - 5 + i * 1.6, 90, i + 2, i == 5 ? SoldierEntity.Role.CIVILIAN : SoldierEntity.Role.REGULAR);
		context.waitTicks(40);
		for (int i = 0; i < 3; i++) {
			context.waitTicks(55);
			shot("stand_" + i);
		}
		// one walks, three run, one limps; the camera goes along with them from the side
		double[] speed = {0.10, 0.27, 0.27, 0.10, 0.27, 0.27, 0.10};
		server(p -> {
			m[3].setHealth(m[3].getMaxHealth() * 0.15F);
			m[6].setHealth(m[6].getMaxHealth() * 0.30F);
		});
		for (int t = 0; t < 26; t++) {
			int k = t;
			server(p -> {
				for (int i = 0; i < 7; i++) m[i].refreshPositionAndAngles(x + (i - 3) * 1.3, 160, z - 7 + speed[i] * k, 0, 0);
				for (SoldierEntity s : m) {
					s.setBodyYaw(0);
					s.setHeadYaw(0);
				}
			});
			context.waitTicks(1);
			if (t == 10) look(x - 8.5, 160.2, z - 1.5, x, 161, z - 1.4);
			if (t >= 18 && t % 2 == 0) shot("walk_" + t);
		}
		look(x - 5.2, 160.1, z, x, 161, z);
		server(p -> {
			for (int i = 0; i < 7; i++) {
				m[i].heal(100);
				m[i].refreshPositionAndAngles(x, 160, z - 5 + i * 1.6, 90, 0);
				m[i].setBodyYaw(90);
				m[i].setHeadYaw(90);
			}
		});
		context.waitTicks(30);
		server(p -> {
			for (int i = 0; i < 7; i += 2) m[i].damage(Mc.world(p), Mc.world(p).getDamageSources().generic(), 2);
		});
		for (int t = 0; t < 5; t++) {
			context.waitTicks(2);
			shot("hit_" + t);
		}
		server(p -> {
			for (SoldierEntity s : m) s.stance(SoldierEntity.AIMING);
		});
		context.waitTicks(2);
		shot("raise_2");
		context.waitTicks(14);
		shot("aim");
		server(p -> {
			for (SoldierEntity s : m) com.doctornowhere.war.Ballistics.shoot(Mc.world(p), s, s.getEyePos(), new Vec3d(-1, 0.02, 0), com.doctornowhere.item.GunItem.Kind.RIFLE, 0, 1, false);
		});
		context.waitTicks(2);
		shot("recoil");
	}

}
