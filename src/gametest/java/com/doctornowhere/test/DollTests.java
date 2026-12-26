package com.doctornowhere.test;

import com.doctornowhere.client.world.Dolls;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.CorpseEntity;
import com.doctornowhere.entity.Creature;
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

/** Bodies that fall, and bodies that are dragged. */
@SuppressWarnings("UnstableApiUsage")
public class DollTests implements FabricClientGameTest {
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
		System.out.println("[doll-test] " + s);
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
			context.takeScreenshot("doll_failed_" + name.replace(' ', '_'));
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
			for (var e : new ArrayList<>(War.get().world.getEntitiesByClass(CorpseEntity.class, p.getBoundingBox().expand(400), e -> true))) e.discard();
		});
		run("gamemode creative", "attribute @s minecraft:max_health base set 400", "effect give @s minecraft:instant_health 1 20 true", "effect clear @s", "clear @s", "time set 6000", "dn war do heal");
		context.waitTicks(5);
	}

	private void shot(String name) {
		context.takeScreenshot("doll_" + name);
	}

	private void settle(int ticks) {
		context.waitTicks(ticks);
		for (int i = 0; i < 24 && !context.computeOnClient(c -> c.worldRenderer.isTerrainRenderComplete()); i++) context.waitTicks(10);
	}

	public void runTest(ClientGameTestContext c0) {
		String only = String.valueOf(System.getenv("WATCHER_ONLY"));
		if (!only.startsWith("doll")) return;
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
			part("shots", this::shots);
			part("places", this::places);
			part("blast", this::blast);
			part("drag", this::drag);
			part("water", this::water);
			part("monsters", this::monsters);
			part("crowd", this::crowd);
			part("off", this::off);
			part("away", this::away);
			part("skins", this::skins);
			say("things that failed and were skipped: " + com.doctornowhere.util.Guard.failed());
			if (!com.doctornowhere.util.Guard.failed().isEmpty()) failed.add("skipped: " + com.doctornowhere.util.Guard.failed());
		}
		say("finished in " + (System.currentTimeMillis() - started) / 1000 + " s, " + failed.size() + " failed: " + failed);
		if (Boolean.getBoolean("watcher.skipDedicated")) Runtime.getRuntime().halt(failed.isEmpty() ? 0 : 1);
		if (!failed.isEmpty()) throw new AssertionError("doll: " + failed);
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

	private void setup(String preset) {
		context.runOnClient(c -> {
			DnConfig.get().graphics.apply(preset);
			DnConfig.get().graphics.ragdolls = true;
			c.options.hudHidden = true;
			Dolls.clear();
		});
	}

	/** Shot from where the player stands, so that he dies of it. */
	private void kill(SoldierEntity s, com.doctornowhere.item.GunItem.Kind gun, double high) {
		server(p -> {
			s.setHealth(0.5F);
			Vec3d eye = p.getEyePos();
			com.doctornowhere.war.Ballistics.shoot(Mc.world(p), p, eye, new Vec3d(s.getX(), s.getY() + high, s.getZ()).subtract(eye).normalize(), gun, 0, 1, false);
		});
	}

	private record State(int count, int moving, double low, double high, double far, double wide) {}

	/** Where they are: the lowest and highest middle, the furthest from the body the server knows, and how much of it is on the ground. */
	private State state() {
		return context.computeOnClient(c -> {
			double low = 1e9, high = -1e9, far = 0, wide = 0;
			for (Dolls.Doll d : Dolls.all()) {
				low = Math.min(low, d.body.middleY());
				high = Math.max(high, d.body.middleY());
			}
			for (var e : c.world.getEntities()) if (e instanceof CorpseEntity b && b.motion instanceof Dolls.Doll d) far = Math.max(far, Math.hypot(d.body.middleX() - b.getX(), d.body.middleZ() - b.getZ()));
			return new State(Dolls.count(), Dolls.moving(), low, high, far, wide);
		});
	}

	/** One after the other, with a rifle, a shotgun, a pistol and a sniper. */
	private void shots() {
		setup("high");
		double[] at = field(32, "minecraft:grass_block");
		double x = at[0], z = at[2];
		SoldierEntity[] m = new SoldierEntity[6];
		SoldierEntity.Role[] roles = SoldierEntity.Role.values();
		for (int i = 0; i < m.length; i++) m[i] = man(x - 5 + i * 2, 160, z + 6, i % 2 == 0 ? 180 : 90 * i, i * 2, roles[i % 4]);
		look(x, 160.4, z + 0.5, x, 160.6, z + 6);
		context.waitTicks(25);
		shot("shots_0");
		var kinds = com.doctornowhere.item.GunItem.Kind.values();
		for (int i = 0; i < m.length; i++) kill(m[i], new com.doctornowhere.item.GunItem.Kind[]{kinds[2], kinds[1], kinds[3], kinds[0], kinds[2], kinds[1]}[i], i % 2 == 0 ? 1.3 : 0.9);
		context.waitTicks(3);
		shot("shots_1");
		context.waitTicks(3);
		shot("shots_2");
		context.waitTicks(4);
		shot("shots_3");
		context.waitTicks(50);
		shot("shots_4");
		State s = state();
		say("shots: " + s);
		check(s.count == 6, "only " + s.count + " of 6 fell");
		check(s.moving == 0, s.moving + " still move after three seconds");
		check(s.low > 160 && s.high < 160.5, "they lie at " + s.low + " to " + s.high);
		check(s.far < 1.6, "one is " + s.far + " from where the server has it");
		// and one that already lies there is hit again
		context.runOnClient(c -> Dolls.all().get(0).body.hit(Dolls.all().get(0).body.middleX(), 160.2, Dolls.all().get(0).body.middleZ(), 0.2F, 0.1F, 0, 0.6F));
		context.waitTicks(2);
		check(state().moving == 1, "it did not feel the second shot");
	}

	/** Against a wall, on stairs, over a fence, off a roof. */
	private void places() {
		setup("high");
		double[] at = field(32, "minecraft:stone_bricks");
		int x = (int) Math.floor(at[0]), z = (int) Math.floor(at[2]);
		java.util.Locale r = java.util.Locale.ROOT;
		run(String.format(r, "fill %d 160 %d %d 162 %d minecraft:bricks", x - 8, z + 7, x - 5, z + 7));
		for (int i = 0; i < 4; i++) run(String.format(r, "fill %d %d %d %d %d %d minecraft:oak_stairs[facing=south]", x - 3, 160 + i, z + 5 + i, x - 1, 160 + i, z + 5 + i), String.format(r, "fill %d 160 %d %d %d %d minecraft:oak_planks", x - 3, z + 6 + i, x - 1, 160 + i, z + 9));
		run(String.format(r, "fill %d 160 %d %d 160 %d minecraft:oak_fence", x + 1, z + 5, x + 3, z + 5), String.format(r, "fill %d 160 %d %d 163 %d minecraft:oak_planks", x + 5, z + 6, x + 8, z + 9));
		SoldierEntity[] m = {man(x - 6.5, 160, z + 6.4, 180, 1, SoldierEntity.Role.values()[0]), man(x - 1.5, 164, z + 8.6, 180, 2, SoldierEntity.Role.values()[0]), man(x + 2.5, 160, z + 6.3, 180, 3, SoldierEntity.Role.values()[1]), man(x + 6.5, 164, z + 6.4, 180, 4, SoldierEntity.Role.values()[2])};
		look(x + 0.5, 162, z - 2, x + 0.5, 161.2, z + 6);
		context.waitTicks(25);
		server(p -> {
			for (int i = 0; i < 4; i++) {
				m[i].setVelocity(0, 0, i == 0 ? 0.25 : -0.3);
				m[i].setHealth(0.5F);
				m[i].damage(Mc.world(p), p.getDamageSources().generic(), 50);
			}
		});
		for (int i = 0; i < 4; i++) {
			context.waitTicks(i < 2 ? 4 : i == 2 ? 6 : 60);
			shot("places_" + i);
		}
		State s = state();
		say("places: " + s);
		check(s.count == 4, "only " + s.count + " of 4 fell");
		check(s.low > 160 && s.high < 164.6, "they lie at " + s.low + " to " + s.high);
		check(s.moving <= 1, s.moving + " still move");
	}

	private void blast() {
		setup("high");
		double[] at = field(32, "minecraft:grass_block");
		double x = at[0], z = at[2];
		for (int i = 0; i < 8; i++) man(x + Math.cos(i * Math.PI / 4) * 2.2, 160, z + 8 + Math.sin(i * Math.PI / 4) * 2.2, i * 45, i, SoldierEntity.Role.values()[i % 3]);
		look(x, 161, z - 3, x, 161.5, z + 8);
		context.waitTicks(25);
		server(p -> {
			for (SoldierEntity e : Mc.world(p).getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(20), e -> true)) e.setHealth(0.5F);
			DnConfig.get().war.blockDamage = false;
			com.doctornowhere.war.Blast.at(Mc.world(p), p, new Vec3d(x, 160.3, z + 8), 4, false, false);
		});
		double top = 0;
		for (int i = 0; i < 4; i++) {
			context.waitTicks(i == 0 ? 3 : i < 3 ? 5 : 70);
			top = Math.max(top, state().high);
			shot("blast_" + i);
		}
		State s = state();
		say("blast: " + s + ", highest " + top);
		check(s.count >= 6, "only " + s.count + " of 8 fell");
		check(top > 161.3, "nobody flew, the highest was at " + top);
		server(p -> DnConfig.get().war.blockDamage = true);
		check(s.moving <= 1, s.moving + " still move");
		check(s.far < 3, "one is " + s.far + " from where the server has it");
	}

	private void drag() {
		setup("high");
		double[] at = field(32, "minecraft:grass_block");
		double x = at[0], z = at[2];
		SoldierEntity m = man(x, 160, z + 3, 180, 0, SoldierEntity.Role.values()[0]);
		look(x, 160, z, x, 160.9, z + 3);
		context.waitTicks(20);
		kill(m, com.doctornowhere.item.GunItem.Kind.RIFLE, 1.2);
		context.waitTicks(40);
		check(state().count == 1, "nobody fell");
		server(p -> {
			p.getAbilities().flying = false;
			p.sendAbilitiesUpdate();
			CorpseEntity c = Mc.world(p).getEntitiesByClass(CorpseEntity.class, p.getBoundingBox().expand(9), e -> true).get(0);
			p.networkHandler.requestTeleport(c.getX(), 160, c.getZ() - 1.9, 0, 38);
			p.setSneaking(true);
			c.interact(p, net.minecraft.util.Hand.MAIN_HAND);
			p.setSneaking(false);
		});
		context.waitTicks(12);
		check(context.computeOnClient(c -> Dolls.all().get(0).body.isHeld()), "nobody holds it");
		double[] was = where();
		shot("drag_hold");
		context.getInput().holdKeyFor(o -> o.backKey, 50);
		shot("drag_back");
		context.runOnClient(c -> c.options.setPerspective(net.minecraft.client.option.Perspective.THIRD_PERSON_FRONT));
		context.getInput().holdKeyFor(o -> o.backKey, 20);
		shot("drag_front");
		context.runOnClient(c -> c.options.setPerspective(net.minecraft.client.option.Perspective.THIRD_PERSON_BACK));
		context.getInput().holdKeyFor(o -> o.leftKey, 25);
		shot("drag_side");
		context.runOnClient(c -> c.options.setPerspective(net.minecraft.client.option.Perspective.FIRST_PERSON));
		double[] is = where();
		State s = state();
		double moved = Math.hypot(is[0] - was[0], is[1] - was[1]), arm = context.computeOnClient(c -> Math.hypot(Dolls.all().get(0).body.middleX() - c.player.getX(), Dolls.all().get(0).body.middleZ() - c.player.getZ()));
		say("drag: moved " + moved + ", " + arm + " from the player, " + s);
		boolean aimed = context.computeOnClient(c -> {
			var d = Dolls.all().get(0).body;
			var b = c.world.getEntitiesByClass(CorpseEntity.class, c.player.getBoundingBox().expand(9), e -> true).get(0).getBoundingBox();
			return b.expand(0.1).contains(d.middleX(), d.middleY(), d.middleZ());
		});
		check(aimed, "one cannot point at it where it lies");
		check(moved > 3, "it moved " + moved);
		check(arm < 2.4, "it is " + arm + " behind");
		server(p -> {
			CorpseEntity c = Mc.world(p).getEntitiesByClass(CorpseEntity.class, p.getBoundingBox().expand(9), e -> true).get(0);
			p.setSneaking(true);
			c.interact(p, net.minecraft.util.Hand.MAIN_HAND);
			p.setSneaking(false);
		});
		context.waitTicks(50);
		shot("drag_let_go");
		s = state();
		say("let go: " + s);
		check(!context.computeOnClient(c -> Dolls.all().get(0).body.isHeld()), "it is still held");
		check(s.moving == 0, "it does not come to rest");
		check(s.high < 160.5, "it hangs at " + s.high);
	}

	private double[] where() {
		return context.computeOnClient(c -> new double[]{Dolls.all().get(0).body.middleX(), Dolls.all().get(0).body.middleZ()});
	}

	private void water() {
		setup("high");
		double[] at = field(32, "minecraft:stone");
		int x = (int) Math.floor(at[0]), z = (int) Math.floor(at[2]);
		run(String.format(java.util.Locale.ROOT, "fill %d 155 %d %d 159 %d minecraft:stone", x - 7, z + 1, x + 7, z + 13), String.format(java.util.Locale.ROOT, "fill %d 156 %d %d 159 %d minecraft:water", x - 6, z + 2, x + 6, z + 12));
		SoldierEntity[] m = new SoldierEntity[3];
		for (int i = 0; i < 3; i++) {
			m[i] = man(x - 3 + i * 3, 160.6, z + 6, 180, i, SoldierEntity.Role.values()[0]);
			int k = i;
			server(p -> m[k].setNoGravity(true));
		}
		look(x, 162, z + 1.5, x, 159.8, z + 6);
		context.waitTicks(20);
		for (SoldierEntity s : m) kill(s, com.doctornowhere.item.GunItem.Kind.RIFLE, 1.2);
		context.waitTicks(12);
		shot("water_0");
		context.waitTicks(80);
		shot("water_1");
		State s = state();
		say("water: " + s);
		check(s.count == 3, "only " + s.count + " of 3 fell");
		check(s.low > 158.9 && s.high < 160.4, "they float at " + s.low + " to " + s.high);
	}

	private void monsters() {
		setup("high");
		double[] at = field(48, "minecraft:grass_block");
		double x = at[0], z = at[2];
		Creature[] all = Creature.values();
		java.util.Set<String> without = new java.util.TreeSet<>();
		for (int from = 0; from < all.length; from += 6) {
			int f = from, n = Math.min(6, all.length - from);
			server(p -> {
				for (int k = 0; k < n; k++) {
					var w = HorrorDirector.get().spawn(p, all[f + k], new Vec3d(x - 12.5 + k * 5, 160, z + 12), WatcherEntity.Mode.WATCH, 4000, true);
					if (w != null) w.setAiDisabled(true);
				}
			});
			look(x, 162, z - 3, x, 161.5, z + 12);
			context.waitTicks(30);
			shot("beasts_" + f + "_0");
			server(p -> {
				for (WatcherEntity w : List.copyOf(HorrorDirector.get().watchers())) {
					w.setAiDisabled(false);
					w.setHealth(0.5F);
					w.damage(Mc.world(p), p.getDamageSources().genericKill(), 10000);
				}
			});
			context.waitTicks(8);
			shot("beasts_" + f + "_1");
			context.waitTicks(60);
			shot("beasts_" + f + "_2");
			String log = context.computeOnClient(c -> {
				StringBuilder b = new StringBuilder();
				for (var e : c.world.getEntities()) if (e instanceof WatcherEntity w) b.append(w.creature.id).append(w.isDead() ? "" : " LIVES").append(Dolls.all().stream().anyMatch(d -> d.body.middleX() > w.getX() - 2.4 && d.body.middleX() < w.getX() + 2.4) ? " " : " WITHOUT ");
				return b.toString();
			});
			State s = state();
			say("beasts from " + f + ": " + log + s);
			for (String q : log.split("(?<=WITHOUT) ")) if (q.endsWith("WITHOUT")) without.add(q.substring(q.lastIndexOf(' ', q.length() - 9) + 1));
			check(s.count == 0 || s.low > 159.9, "one lies at " + s.low);
			server(p -> {
				for (WatcherEntity w : Mc.world(p).getEntitiesByClass(WatcherEntity.class, p.getBoundingBox().expand(60), e -> true)) w.discard();
			});
			context.waitTicks(5);
		}
		say("monsters that die the old way: " + without);
		check(without.size() < all.length / 3, "too many: " + without);
	}

	/** Survivors, guards, the Forsaken, and players. */
	private void skins() {
		setup("high");
		double[] at = field(32, "minecraft:grass_block");
		double x = at[0], z = at[2];
		String[] who = {"survivor", "survivor_guard", "collector", "forsaken"};
		StringBuilder made = new StringBuilder();
		server(p -> {
			for (int i = 0; i < who.length; i++) {
				var t = net.minecraft.registry.Registries.ENTITY_TYPE.get(com.doctornowhere.DoctorNowhereMod.id(who[i]));
				var e = t.create(Mc.world(p), net.minecraft.entity.SpawnReason.COMMAND);
				made.append(who[i]).append(e == null ? " missing, " : " " + e.getType() + ", ");
				if (!(e instanceof net.minecraft.entity.mob.MobEntity m)) continue;
				m.setAiDisabled(true);
				m.refreshPositionAndAngles(x - 4 + i * 2.6, 160, z + 5, 180, 0);
				m.setBodyYaw(180);
				m.setHeadYaw(180);
				Mc.world(p).spawnEntity(m);
			}
		});
		say("made " + made);
		look(x, 160.5, z - 1, x, 160.8, z + 5);
		context.waitTicks(25);
		shot("skins_0");
		server(p -> {
			for (var e : Mc.world(p).getEntitiesByClass(net.minecraft.entity.mob.MobEntity.class, p.getBoundingBox().expand(20), e -> !(e instanceof SoldierEntity))) {
				e.setVelocity(0, 0, 0.2);
				e.damage(Mc.world(p), p.getDamageSources().genericKill(), 10000);
			}
		});
		context.waitTicks(4);
		shot("skins_1");
		context.waitTicks(50);
		shot("skins_2");
		State s = state();
		say("skins: " + s);
		check(s.count >= 3, "only " + s.count + " fell");
		check(s.low > 160 && s.high < 160.5, "they lie at " + s.low + " to " + s.high);
		// and the player himself, seen from behind
		run("gamemode survival", "gamerule immediate_respawn false");
		context.runOnClient(c -> c.options.setPerspective(net.minecraft.client.option.Perspective.THIRD_PERSON_BACK));
		look(x, 160, z - 6, x, 161, z);
		context.waitTicks(15);
		int before = state().count;
		shot("player_0");
		server(p -> {
			p.setHealth(1);
			p.damage(Mc.world(p), p.getDamageSources().genericKill(), 10000);
		});
		context.waitTicks(5);
		shot("player_1");
		context.waitTicks(30);
		shot("player_2");
		int after = state().count;
		boolean dead = context.computeOnClient(c -> c.player.isDead());
		say("player: dead " + dead + ", bodies " + before + " then " + after);
		context.runOnClient(c -> {
			c.options.setPerspective(net.minecraft.client.option.Perspective.FIRST_PERSON);
			if (c.player.isDead()) c.player.requestRespawn();
			c.setScreen(null);
		});
		context.waitTicks(30);
		run("gamemode creative");
		if (dead) check(after == before + 1, "the player did not fall: " + before + " then " + after);
	}

	/** Eighty at once: no more than the setting allows, and what it costs. */
	private void crowd() {
		setup("ultra");
		context.runOnClient(c -> {
			DnConfig.get().graphics.keepAbove = "off"; // this machine is far too slow for it
			com.doctornowhere.client.render.Pace.reset();
		});
		double[] at = field(48, "minecraft:grass_block");
		double x = at[0], z = at[2];
		for (int i = 0; i < 80; i++) man(x - 13.5 + i % 10 * 3, 160, z + 5 + i / 10 * 3, i * 40, i, SoldierEntity.Role.values()[i % 4]);
		look(x, 164, z - 4, x, 160, z + 14);
		context.waitTicks(40);
		server(p -> {
			for (SoldierEntity e : Mc.world(p).getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(60), e -> true)) e.damage(Mc.world(p), p.getDamageSources().generic(), 10000);
		});
		context.waitTicks(3);
		State s = state();
		double ms = context.computeOnClient(c -> {
			long t = System.nanoTime();
			for (int i = 0; i < 10; i++) Dolls.tick(c);
			return (System.nanoTime() - t) / 1e7;
		});
		shot("crowd_0");
		context.waitTicks(80);
		State e = state();
		double rest = context.computeOnClient(c -> {
			long t = System.nanoTime();
			for (int i = 0; i < 10; i++) Dolls.tick(c);
			return (System.nanoTime() - t) / 1e7;
		});
		shot("crowd_1");
		say(String.format(java.util.Locale.ROOT, "crowd: %s falling cost %.2f ms a tick, lying %.3f ms a tick, then %s", s, ms, rest, e));
		check(s.count >= 30 && s.count <= 44, s.count + " bodies");
		check(e.moving <= 2, e.moving + " still move");
		check(rest < ms / 4 + 0.2, "those that lie still cost " + rest);
	}

	/** Go away and come back: it lies the way it lay. */
	private void away() {
		setup("high");
		double[] at = field(32, "minecraft:grass_block");
		SoldierEntity m = man(at[0], 160, at[2] + 4, 180, 0, SoldierEntity.Role.values()[0]);
		look(at[0], 160, at[2], at[0], 160.6, at[2] + 4);
		context.waitTicks(15);
		kill(m, com.doctornowhere.item.GunItem.Kind.RIFLE, 1.2);
		context.waitTicks(40);
		State before = state();
		check(before.count == 1, "nobody fell");
		for (int d : new int[]{50, 90, 112, 90, 50}) {
			look(at[0] + d, 170, at[2], at[0], 160, at[2] + 4);
			context.waitTicks(15);
		}
		look(at[0], 160, at[2], at[0], 160.6, at[2] + 4);
		settle(30);
		State after = state();
		shot("away");
		boolean there = context.computeOnClient(c -> c.world.getEntitiesByClass(CorpseEntity.class, c.player.getBoundingBox().expand(12), e -> true).size() == 1);
		say("away: " + before + " then " + after + ", still there " + there);
		check(there, "the body is gone");
		check(after.count == 1, "it lies the old way");
		check(Math.abs(after.low - before.low) < 0.05, "it lies at " + after.low + " and not at " + before.low);
	}

	private void off() {
		setup("high");
		context.runOnClient(c -> DnConfig.get().graphics.ragdolls = false);
		double[] at = field(32, "minecraft:grass_block");
		SoldierEntity m = man(at[0], 160, at[2] + 4, 180, 0, SoldierEntity.Role.values()[0]);
		look(at[0], 160, at[2], at[0], 160.6, at[2] + 4);
		context.waitTicks(15);
		kill(m, com.doctornowhere.item.GunItem.Kind.RIFLE, 1.2);
		context.waitTicks(20);
		shot("off");
		int n = state().count;
		context.runOnClient(c -> DnConfig.get().graphics.ragdolls = true);
		check(n == 0, "it fell although it is switched off");
	}
}
