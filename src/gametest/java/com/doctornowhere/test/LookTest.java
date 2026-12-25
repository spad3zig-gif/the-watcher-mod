package com.doctornowhere.test;

import com.doctornowhere.client.render.Lens;
import com.doctornowhere.client.screen.SceneScreen;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.TownPlan;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.Vec3d;

import java.util.Arrays;
import java.util.List;
import java.util.function.Function;

/** Only pictures: the same places with the shader off, at each level, and what the shader itself gets to see. */
public class LookTest implements FabricClientGameTest {
	private ClientGameTestContext context;
	private TestSingleplayerContext game;
	private static final String LEVELS = System.getenv().getOrDefault("WATCHER_LEVELS", "high");

	private void run(String... list) {
		for (String c : list) game.getServer().runCommand("execute as @p at @s run " + c);
	}

	private <T> T ask(Function<ServerPlayerEntity, T> what) {
		return game.getServer().computeOnServer(s -> what.apply(s.getPlayerManager().getPlayerList().get(0)));
	}

	private void look(double x, double y, double z, double tx, double ty, double tz) {
		ask(p -> {
			double dx = tx - x, dy = ty - y - 1.62, dz = tz - z;
			p.networkHandler.requestTeleport(x, y, z, (float) Math.toDegrees(Math.atan2(-dx, dz)), (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))));
			return 0;
		});
	}

	private void settle(int ticks) {
		context.waitTicks(ticks);
		for (int i = 0; i < 30 && !context.computeOnClient(c -> c.worldRenderer.isTerrainRenderComplete()); i++) context.waitTicks(10);
	}

	private void shots(String name) {
		context.runOnClient(c -> {
			SceneScreen.stop();
			c.setScreen(null);
			c.options.hudHidden = true;
		});
		context.waitTicks(3);
		for (int i = 1; i <= 2; i++) {
			int k = i;
			context.runOnClient(c -> Lens.debug = k);
			context.waitTicks(2);
			context.takeScreenshot("look_" + name + (i == 1 ? "_a_before" : "_depth"));
			if (i == 1) System.out.println("[look] " + name + " " + Arrays.toString(Lens.sent));
		}
		context.runOnClient(c -> Lens.debug = 0);
		for (String level : LEVELS.split(",")) {
			context.runOnClient(c -> DnConfig.get().graphics.apply(level));
			context.waitTicks(12);
			context.takeScreenshot("look_" + name + "_b_" + level);
			System.out.println("[look] " + name + " " + level + ": " + context.computeOnClient(c -> c.getCurrentFps()) + " frames a second");
		}
		context.runOnClient(c -> c.options.hudHidden = false);
	}

	/** With Iris there, use the pack that belongs to the mod. */
	private void shaderPack() {
		if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("iris") || System.getenv("WATCHER_PACK_DIR") == null) return;
		context.runOnClient(c -> {
			try {
				java.nio.file.Path from = java.nio.file.Path.of(System.getenv("WATCHER_PACK_DIR")), to = java.nio.file.Path.of("shaderpacks/TheWatcher");
				try (var all = java.nio.file.Files.walk(from)) {
					for (java.nio.file.Path f : all.toList()) {
						java.nio.file.Path t = to.resolve(from.relativize(f).toString());
						if (java.nio.file.Files.isDirectory(f)) java.nio.file.Files.createDirectories(t);
						else java.nio.file.Files.copy(f, t, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
					}
				}
				Class<?> k = Class.forName("net.irisshaders.iris.Iris");
				Object config = k.getMethod("getIrisConfig").invoke(null);
				System.out.println("[look] shader pack before: " + k.getMethod("getCurrentPackName").invoke(null) + ", folder " + java.util.Arrays.toString(new java.io.File("shaderpacks").list()));
				config.getClass().getMethod("setShaderPackName", String.class).invoke(config, "TheWatcher");
				config.getClass().getMethod("setShadersEnabled", boolean.class).invoke(config, true);
				config.getClass().getMethod("save").invoke(config);
				k.getMethod("reload").invoke(null);
				System.out.println("[look] shader pack now: " + k.getMethod("getCurrentPackName").invoke(null));
			} catch (ReflectiveOperationException | java.io.IOException e) {
				throw new AssertionError("the shader pack", e);
			}
		});
		context.waitTicks(40);
		System.out.println("[look] shader pack running: " + context.computeOnClient(c -> {
			try {
				Class<?> k = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
				return k.getMethod("isShaderPackInUse").invoke(k.getMethod("getInstance").invoke(null));
			} catch (ReflectiveOperationException e) {
				return e.toString();
			}
		}));
	}

	private WarMap.Site go(String size, String side) {
		run("dn war goto " + size + (side == null ? "" : " " + side));
		settle(80);
		return ask(p -> War.get().siteAt(p));
	}

	private int height(WarMap.Site s) {
		return ask(p -> War.get().map.height(War.get().world, s));
	}

	/** Somebody with a name and no voice: he comes, writes his sign, leads the way, and the film runs. */
	private void friend() {
		context.runOnClient(c -> {
			DnConfig.get().graphics.apply("medium");
			DnConfig.get().progression.enableRandomEvents = false;
			DnConfig.get().survival.opening = false;
			DnConfig.get().dream.creatures = false;
			c.options.getViewDistance().setValue(8);
		});
		try (TestSingleplayerContext g = Boolean.getBoolean("watcher.skipDedicated") ? Worlds.create(context) : context.worldBuilder().setUseConsistentSettings(false).adjustSettings(w -> {
			w.setSeed("4242");
			w.setCheatsEnabled(true);
		}).create()) {
			game = g;
			settle(60);
			run("gamerule send_command_feedback false", "effect give @s resistance 600 4 true");
			for (int round = 0; round < 3; round++) {
				ask(p -> com.doctornowhere.dream.DreamWorld.enter(p, com.doctornowhere.dream.DreamWorld.KEY, null, null));
				settle(60);
				ask(p -> {
					com.doctornowhere.dream.DreamWorld.place(p, p.getEntityWorld().getServer().getWorld(com.doctornowhere.dream.DreamWorld.KEY), com.doctornowhere.dream.DreamLayout.Zone.HALLS);
					return 0;
				});
				settle(60);
				boolean came = ask(p -> com.doctornowhere.dream.Friend.start(p, p, true));
				System.out.println("[friend-test] round " + round + ": he comes " + came);
				if (!came) continue;
				java.util.ArrayDeque<net.minecraft.util.math.Vec3d> trail = new java.util.ArrayDeque<>();
				String was = "";
				java.util.Set<String> seen = new java.util.LinkedHashSet<>();
				int in = 0;
				for (int t = 0; t < 2600; t += 4) {
					context.waitTicks(4);
					String now = ask(com.doctornowhere.dream.Friend::state);
					net.minecraft.util.math.Vec3d at = ask(com.doctornowhere.dream.Friend::where);
					if (!now.equals(was)) {
						System.out.println("[friend-test]   " + now + " after " + t + " ticks, he is at " + at);
						seen.add(now);
						was = now;
						in = 0;
					}
					in += 4;
					if (now.equals("gone")) break;
					if (at != null && (trail.isEmpty() || trail.peekLast().squaredDistanceTo(at) > 0.5)) trail.add(at);
					if (round == 1 && now.equals("LEADING") && in > 60) { // hit him
						run("damage @e[type=minecraft:mannequin,limit=1] 1 minecraft:player_attack by @s");
						context.waitTicks(12);
						context.takeScreenshot("friend_dropped");
						int left = ask(p -> p.getEntityWorld().getEntitiesByClass(com.doctornowhere.entity.WatcherEntity.class, p.getBoundingBox().expand(40), e -> true).size());
						System.out.println("[friend-test]   hit: " + ask(com.doctornowhere.dream.Friend::state) + ", monsters " + left);
						break;
					}
					if (round == 2 && now.equals("LEADING")) { // nobody follows
						if (in == 400) context.takeScreenshot("friend_come_on");
						continue;
					}
					if (now.equals("WAITING") && in == 24) context.takeScreenshot("friend_waits");
					if (now.equals("WAITING") && in > 40 || now.equals("LEADING")) {
						net.minecraft.util.math.Vec3d him = at, to = now.equals("WAITING") ? null : behind(trail, at, 3.6);
						ask(p -> {
							net.minecraft.util.math.Vec3d q = to != null ? to : him.add(com.doctornowhere.util.Mc.pos(p).subtract(him).normalize().multiply(4.5));
							p.networkHandler.requestTeleport(q.x, q.y, q.z, com.doctornowhere.util.Mc.yawTo(q, him), 4);
							return 0;
						});
					}
					if (now.equals("WRITING") && in == 56) context.takeScreenshot("friend_sign");
					if (now.equals("LEADING") && (in == 80 || in == 200)) context.takeScreenshot("friend_leads_" + in);
					if (now.equals("INSIDE") && in == 40) context.takeScreenshot("friend_room");
					if (now.equals("REEL") && (in == 60 || in == 180 || in == 196 || in == 240 || in == 480 || in == 600)) context.takeScreenshot("friend_reel_" + in);
				}
				settle(30);
				int wrong = ask(p -> {
					int n = 0;
					boolean gore = DnConfig.get().environment.bloodLikeEffects;
					var w = p.getEntityWorld().getServer().getWorld(com.doctornowhere.dream.DreamWorld.KEY);
					var m = trail.isEmpty() ? p.getBlockPos() : net.minecraft.util.math.BlockPos.ofFloored(trail.peekFirst());
					for (int x = -70; x <= 70; x++) for (int z = -70; z <= 70; z++) for (int y = 65; y <= 69; y++) {
						var b = new net.minecraft.util.math.BlockPos(m.getX() + x, y, m.getZ() + z);
						if (w.isChunkLoaded(b.getX() >> 4, b.getZ() >> 4) && w.getBlockState(b).getBlock() != com.doctornowhere.dream.DreamLayout.at(b.getX(), y, b.getZ(), gore).getBlock()) n++;
					}
					return n;
				});
				System.out.println("[friend-test] round " + round + " saw " + seen + ", blocks that are not what they were: " + wrong);
				if (round == 0) context.takeScreenshot("friend_after");
			}
		}
	}

	private static net.minecraft.util.math.Vec3d behind(java.util.ArrayDeque<net.minecraft.util.math.Vec3d> trail, net.minecraft.util.math.Vec3d him, double far) {
		var it = trail.descendingIterator();
		while (it.hasNext()) {
			var v = it.next();
			if (v.distanceTo(him) >= far) return v;
		}
		return trail.peekFirst();
	}

	/** What somebody found in there: pictures of a tape, with and without something in front of it. */
	private void tape() {
		context.runOnClient(c -> {
			DnConfig.get().graphics.apply("medium");
			DnConfig.get().progression.enableRandomEvents = false;
			DnConfig.get().survival.opening = false;
			c.options.getViewDistance().setValue(8);
		});
		try (TestSingleplayerContext g = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(w -> {
			w.setSeed("4242");
			w.setCheatsEnabled(true);
		}).create()) {
			game = g;
			settle(60);
			run("gamerule send_command_feedback false", "effect give @s resistance 600 4 true");
			ask(p -> com.doctornowhere.dream.DreamWorld.enter(p, com.doctornowhere.dream.DreamWorld.KEY, null, null));
			context.waitTicks(6);
			context.takeScreenshot("tape_start");
			settle(70);
			for (var z : com.doctornowhere.dream.DreamLayout.Zone.values()) {
				ask(p -> {
					com.doctornowhere.dream.DreamWorld.place(p, p.getEntityWorld().getServer().getWorld(com.doctornowhere.dream.DreamWorld.KEY), z);
					return 0;
				});
				settle(40);
				context.takeScreenshot("tape_" + z.name().toLowerCase());
				if (z != com.doctornowhere.dream.DreamLayout.Zone.HALLS) continue;
				for (int i = 0; i < 4; i++) {
					context.waitTicks(17);
					context.takeScreenshot("tape_halls_" + i);
				}
				context.runOnClient(c -> DnConfig.get().graphics.tapeSquare = true);
				context.waitTicks(5);
				context.takeScreenshot("tape_square");
				context.runOnClient(c -> {
					DnConfig.get().graphics.tapeSquare = false;
					DnConfig.get().graphics.shader = false;
				});
				context.waitTicks(5);
				context.takeScreenshot("tape_no_shader");
				context.runOnClient(c -> {
					DnConfig.get().graphics.shader = true;
					DnConfig.get().graphics.foundFootage = false;
				});
				context.waitTicks(5);
				context.takeScreenshot("tape_off");
				context.runOnClient(c -> DnConfig.get().graphics.foundFootage = true);
				context.waitTicks(40);
				for (int far : new int[]{14, 7}) {
					ask(p -> {
						double a = Math.toRadians(p.getYaw());
						var at = com.doctornowhere.util.Mc.standNear(Mc.world(p), Mc.pos(p).add(-Math.sin(a) * far, 0, Math.cos(a) * far), 2.4F);
						at.ifPresent(v -> com.doctornowhere.event.HorrorDirector.get().spawn(p, com.doctornowhere.entity.Creature.THE_USHER, v, com.doctornowhere.entity.WatcherEntity.Mode.STALK, 400, false));
						return 0;
					});
					for (int i = 0; i < 3; i++) {
						context.waitTicks(12);
						context.takeScreenshot("tape_near_" + far + "_" + i);
					}
				}
				ask(p -> {
					for (var w : List.copyOf(com.doctornowhere.event.HorrorDirector.get().watchers())) w.discard();
					return 0;
				});
			}
			ask(p -> com.doctornowhere.dream.DreamWorld.enter(p, com.doctornowhere.dream.DreamWorld.INTAKE, null, null));
			settle(80);
			context.takeScreenshot("tape_intake");
			ask(p -> {
				com.doctornowhere.dream.DreamWorld.wake(p, null);
				return 0;
			});
			settle(40);
			context.takeScreenshot("tape_home_again");
			System.out.println("[beast-test] tape: ok, on " + context.computeOnClient(c -> com.doctornowhere.client.world.Tape.on()) + ", shader works " + context.computeOnClient(c -> Lens.works()));
		}
	}

	@Override
	public void runTest(ClientGameTestContext c0) {
		if (String.valueOf(System.getenv("WATCHER_ONLY")).contains("false friend")) {
			context = c0;
			friend();
			if (System.getenv("WATCHER_ONLY").startsWith("beast")) return;
		}
		if ("beast:tape".equals(System.getenv("WATCHER_ONLY"))) {
			context = c0;
			tape();
			return;
		}
		if (!"look".equals(System.getenv("WATCHER_ONLY"))) return;
		context = c0;
		context.runOnClient(c -> {
			DnConfig.get().graphics.apply("high");
			DnConfig.get().progression.enableRandomEvents = false;
			DnConfig.get().survival.opening = false;
			c.options.getViewDistance().setValue(8);
		});
		boolean pack = Boolean.getBoolean("watcher.skipDedicated");
		try (TestSingleplayerContext g = pack ? Worlds.create(context) : context.worldBuilder().setUseConsistentSettings(false).adjustSettings(w -> {
			w.setSeed("4242");
			w.setCheatsEnabled(true);
		}).create()) {
			game = g;
			settle(60);
			shaderPack();
			run("gamerule send_command_feedback false", "gamerule spawn_mobs false", "gamerule advance_time false", "gamerule advance_weather false", "weather clear", "gamemode creative", "dn war sky clear");
			WarMap.Site s = go("city", "lantern_guard");
			int y = height(s);
			look(s.x() + 9, y + 1, s.z() + 13, s.x(), y + 2, s.z());
			run("time set 6000");
			settle(40);
			shots("city_noon");
			run("time set 12600");
			settle(40);
			shots("city_dusk");
			run("time set 18000");
			settle(60);
			shots("city_night");
			// inside a house at night
			TownPlan.Lot l = ask(p -> TownPlan.of(s).lots.stream().filter(q -> q.kind() == TownPlan.Kind.HOUSE).findFirst().orElse(null));
			if (l != null) {
				look(l.cx() + 1.5, y + 1, l.cz() + 1.5, l.x1(), y + 1.5, l.z1());
				settle(40);
				shots("room_night");
			}
			WarMap.Site v = go("village", "free_camps");
			int vy = height(v);
			look(v.x() + 9, vy + 1, v.z() + 13, v.x(), vy + 2, v.z());
			settle(40);
			shots("village_night");
			run("time set 23600");
			settle(40);
			shots("village_dawn");
			run("time set 6000", "dn war sky ash");
			context.waitTicks(130);
			shots("village_ash");
			run("dn war sky black");
			context.waitTicks(130);
			shots("village_black_rain");
			run("dn war sky clear", "time set 18000");
			// a wood at night, between the towns
			double[] w = ask(p -> {
				Vec3d at = com.doctornowhere.survival.Opening.wreck(War.get());
				return new double[]{at.x, at.y, at.z};
			});
			com.doctornowhere.war.War.get();
			ask(p -> {
				com.doctornowhere.survival.Opening.column(War.get(), true);
				return 0;
			});
			look(w[0] + 8, w[1] + 1, w[2] + 9, w[0], w[1] + 1.5, w[2]);
			settle(100);
			shots("wreck_night");
			run("time set 12700");
			settle(40);
			shots("wreck_dusk");
			// nobody holds a light underground
			run("time set 6000", "gamemode creative", "effect give @s night_vision 600 0 true", "fill ~-6 20 ~-6 ~6 26 ~6 stone", "fill ~-5 21 ~-5 ~5 25 ~5 air", "tp @s ~ 21 ~ 45 10");
			settle(60);
			context.runOnClient(c -> c.options.getGamma().setValue(1.0));
			context.waitTicks(40);
			shots("cave_no_light_night_vision");
			run("effect clear @s", "setblock ~2 21 ~2 torch");
			context.waitTicks(80);
			shots("cave_torch");
			// a house on fire at night, a nest, and the places you wake up in
			run("gamemode creative", "dn war do nest", "time set 13000");
			settle(80);
			double[] c = ask(p -> new double[]{p.getX(), p.getY(), p.getZ()});
			double top = ask(p -> (double) com.doctornowhere.util.Mc.world(p).getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING, (int) c[0] + 12, (int) c[2] + 12));
			look(c[0] + 12, Math.max(top, c[1]) + 4, c[2] + 12, c[0], c[1], c[2]);
			settle(60);
			shots("nest_dusk");
			WarMap.Site f = go("village", "alder_rangers");
			if (f != null) {
				int fy = height(f);
				TownPlan.Lot b = ask(p -> TownPlan.of(f).lots.stream().filter(q -> q.kind() == TownPlan.Kind.HOUSE).findFirst().orElse(null));
				run("time set 18000");
				look(b.x1() + 9, fy + 5, b.z1() + 9, b.cx(), fy + 2, b.cz());
				settle(40);
				ask(p -> {
					com.doctornowhere.war.Blast.fire(Mc.world(p), new Vec3d(b.cx() + 0.5, fy + 1, b.cz() + 0.5), 5, null);
					return 0;
				});
				context.waitTicks(150);
				shots("fire_night");
			}
			run("gamemode survival", "effect give @s resistance 600 4 true");
			ask(p -> com.doctornowhere.dream.DreamWorld.enter(p, com.doctornowhere.dream.DreamWorld.KEY, null, null));
			settle(120);
			shots("dream");
			ask(p -> {
				com.doctornowhere.dream.DreamWorld.wake(p, null);
				return 0;
			});
			settle(60);
			ask(p -> com.doctornowhere.dream.DreamWorld.enter(p, com.doctornowhere.dream.DreamWorld.INTAKE, null, null));
			settle(120);
			shots("intake");
			if (pack) Runtime.getRuntime().halt(0);
		}
	}
}
