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

/** Work for a squad, one after the other. */
@SuppressWarnings("UnstableApiUsage")
public class MissionTests implements FabricClientGameTest {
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
		System.out.println("[mission-test] " + s);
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
			context.takeScreenshot("mission_failed_" + name.replace(' ', '_'));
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
		context.takeScreenshot("mission_" + name);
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
			for (var e : new java.util.ArrayList<>(War.get().world.getEntitiesByClass(net.minecraft.entity.Entity.class, new net.minecraft.util.math.Box(-3e4, -64, -3e4, 3e4, 400, 3e4), e -> true))) if (e instanceof WatcherEntity || e instanceof com.doctornowhere.entity.GiantEntity || e instanceof SoldierEntity && com.doctornowhere.war.Horde.current() == null) e.discard();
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
		if (!only.equals("null") && !only.isEmpty() && !only.startsWith("mission")) return;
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
			part("the board", this::board);
			part("skills", this::skills);
			part("roles", this::roles);
			part("land", this::land);
			part("a drop", this::drop);
			part("a lock", this::lock);
			part("a wreck", this::wreck);
			for (var k : com.doctornowhere.mission.Missions.Kind.values()) part(k.name().toLowerCase(java.util.Locale.ROOT), () -> mission(k));
			part("tidy", this::tidy);
			say("things that failed and were skipped: " + com.doctornowhere.util.Guard.failed());
			if (!com.doctornowhere.util.Guard.failed().isEmpty()) failed.add("skipped: " + com.doctornowhere.util.Guard.failed());
		}
		say("finished in " + (System.currentTimeMillis() - started) / 1000 + " s, " + failed.size() + " failed: " + failed);
		if (!failed.isEmpty()) throw new AssertionError("missions: " + failed);
	}

	// ----------------------------------------------------------------

	private com.doctornowhere.mission.Mission now() {
		return ask(p -> com.doctornowhere.mission.Missions.of(p));
	}

	private void crouch(boolean on) {
		context.runOnClient(c -> c.options.sneakKey.setPressed(on));
		context.waitTicks(2);
	}

	private void board() {
		run("gamemode survival", "dn war goto city", "effect give @s minecraft:resistance 600 4 true");
		settle(60);
		context.waitTicks(40);
		var s = ask(p -> War.get().siteAt(p));
		check(s != null, "not in a town");
		var l = ask(p -> com.doctornowhere.mission.Missions.offers(War.get(), s));
		say(s.name() + " offers " + l.stream().map(o -> o.kind() + " " + (int) Math.hypot(o.place().x - s.x(), o.place().z - s.z()) + " blocks away, against " + o.foe().id).toList());
		check(l.size() >= 3, "nothing to do: " + l.size());
		run("dn act mission");
		context.waitTicks(30);
		shot("board");
		int n = l.size();
		run("dn act mission 1");
		context.waitTicks(40);
		context.runOnClient(c -> c.setScreen(null));
		context.waitTicks(20);
		shot("taken");
		var m = now();
		check(m != null, "nobody has been given anything");
		say(ask(p -> m.describe()));
		check(ask(p -> com.doctornowhere.mission.Missions.offers(War.get(), s).size()) == n - 1, "it is still on the board");
		run("dn act mission 2");
		context.waitTicks(10);
		check(now() == m, "two at once");
		run("dn act mission quit");
		context.waitTicks(30);
		check(now() == null, "it is not over");
	}

	private void skills() {
		run("gamemode survival");
		double a = ask(p -> com.doctornowhere.mission.Skill.SHOOTING.xp(p));
		server(p -> {
			for (int i = 0; i < 40; i++) com.doctornowhere.mission.Skill.SHOOTING.learn(p, 2);
			com.doctornowhere.mission.Skill.MEDICINE.learn(p, 400);
		});
		int l = ask(p -> com.doctornowhere.mission.Skill.SHOOTING.of(p)), k = ask(p -> com.doctornowhere.mission.Skill.MEDICINE.of(p));
		int slow = ask(p -> com.doctornowhere.mission.Skills.treat(p, 60));
		say("shooting " + a + " -> " + ask(p -> com.doctornowhere.mission.Skill.SHOOTING.xp(p)) + ", level " + l + "; medicine " + k + ", a splint takes " + slow + " ticks instead of 60");
		check(l == 1 || l == 2, "wrong level");
		check(slow < 55, "it does not help");
		run("skills");
		context.waitTicks(40);
		shot("skills");
		context.runOnClient(c -> c.setScreen(null));
		// for real: shoot something
		run("gamemode survival");
		var w = send(Creature.THE_MAW, 0, 12, WatcherEntity.Mode.HUNT);
		double b = ask(p -> com.doctornowhere.mission.Skill.SHOOTING.xp(p));
		server(p -> {
			for (int i = 0; i < 6; i++) com.doctornowhere.war.Ballistics.shoot(War.get().world, p, p.getEyePos(), w.getEyePos().subtract(p.getEyePos()).normalize(), com.doctornowhere.item.GunItem.Kind.RIFLE, 0, 1F, false);
		});
		check(ask(p -> com.doctornowhere.mission.Skill.SHOOTING.xp(p)) > b + 2, "nothing learned from shooting");
	}

	private void roles() {
		run("gamemode survival");
		for (var j : com.doctornowhere.mission.Job.values()) {
			run("squad role " + j.name().toLowerCase(java.util.Locale.ROOT));
			context.waitTicks(2);
			check(ask(p -> com.doctornowhere.mission.Squads.is(p, j)), j + " was not chosen");
		}
		run("squad role medic");
		context.waitTicks(2);
		int fast = ask(p -> com.doctornowhere.mission.Skills.treat(p, 60));
		run("squad role scout");
		context.waitTicks(2);
		double shows = ask(p -> com.doctornowhere.mission.Skills.shows(p));
		var w = send(Creature.THE_MAW, 3, 40, WatcherEntity.Mode.WATCH);
		run("item replace entity @s weapon.mainhand with doctor_nowhere:sniper");
		context.waitTicks(4);
		context.getInput().holdKey(o -> o.useKey);
		for (int i = 0; i < 30; i++) {
			server(p -> {
				Vec3d d = w.getEyePos().subtract(p.getEyePos());
				p.networkHandler.requestTeleport(p.getX(), p.getY(), p.getZ(), (float) Math.toDegrees(Math.atan2(-d.x, d.z)), (float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z))));
			});
			context.waitTicks(3);
		}
		boolean marked = context.computeOnClient(c -> !com.doctornowhere.client.world.ClientWar.MARKED.isEmpty());
		shot("marked");
		context.getInput().releaseKey(o -> o.useKey);
		say("a medic needs " + fast + " ticks, a scout shows " + shows + ", marked " + marked);
		run("squad role");
		context.waitTicks(40);
		shot("roles");
		context.runOnClient(c -> c.setScreen(null));
		run("squad role none");
		check(fast <= 30 && shows < 0.7 && marked, "roles do nothing");
	}

	private void land() {
		run("gamemode survival", "dn war goto city", "give @s emerald 640");
		settle(60);
		context.waitTicks(60);
		var s = ask(p -> War.get().siteAt(p));
		var l = ask(p -> com.doctornowhere.mission.Estates.offers(War.get(), s, p));
		say(s.name() + " sells " + l);
		run("dn act land");
		context.waitTicks(20);
		shot("land");
		context.runOnClient(c -> c.setScreen(null));
		check(!l.isEmpty(), "nothing for sale");
		int k = l.size();
		var f = l.get(k - 1);
		run("dn act land look " + f.x() + " " + f.z());
		context.waitTicks(10);
		shot("land_one");
		context.runOnClient(c -> c.setScreen(null));
		run("dn act land show " + f.x() + " " + f.z());
		server(p -> p.networkHandler.requestTeleport(f.x() + 0.5, War.get().map.height(War.get().world, s) + 14, f.z() + f.half() + 12.5, 180, 48));
		run("gamemode creative");
		settle(20);
		shot("land_border");
		run("gamemode survival");
		server(p -> p.networkHandler.requestTeleport(s.x() + 3.5, War.get().map.height(War.get().world, s) + 1, s.z() + 9.5, 180, 0));
		context.waitTicks(10);
		int had = ask(p -> com.doctornowhere.survival.Life.count(p, net.minecraft.item.Items.EMERALD));
		run("dn act land buy " + f.x() + " " + f.z());
		context.waitTicks(10);
		int now = ask(p -> com.doctornowhere.survival.Life.count(p, net.minecraft.item.Items.EMERALD));
		check(ask(p -> com.doctornowhere.mission.Estates.of(p).size()) == 1, "not bought");
		check(had - now == f.price(), "wrong price: " + had + " -> " + now);
		// a shell on it, and one next to it
		BlockPos in = ask(p -> {
			War war = War.get();
			int y = war.world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, f.x(), f.z());
			BlockPos b = new BlockPos(f.x(), y, f.z());
			for (int i = 0; i < 3; i++) war.world.setBlockState(b.up(i), net.minecraft.block.Blocks.OAK_PLANKS.getDefaultState());
			com.doctornowhere.war.Blast.at(war.world, null, Vec3d.ofCenter(b).add(1, 1, 0), 4F, true, true);
			return b;
		});
		context.waitTicks(10);
		int left = ask(p -> (int) java.util.stream.IntStream.range(0, 3).filter(i -> War.get().world.getBlockState(in.up(i)).isOf(net.minecraft.block.Blocks.OAK_PLANKS)).count());
		// somebody else's
		boolean mine = ask(p -> net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(War.get().world, p, in, War.get().world.getBlockState(in), null));
		server(p -> com.doctornowhere.mission.Estates.of(p).get(0).owner = "00000000-0000-0000-0000-000000000001");
		boolean theirs = ask(p -> net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(War.get().world, p, in, War.get().world.getBlockState(in), null));
		server(p -> War.get().save.estates.get(0).owner = p.getUuidAsString());
		say("bought for " + f.price() + ", after a shell " + left + " of 3 planks are left; the owner may break: " + mine + ", others: " + theirs);
		server(p -> p.networkHandler.requestTeleport(f.x() + 0.5, War.get().map.height(War.get().world, s) + 12, f.z() + f.half() + 9.5, 180, 48));
		run("gamemode creative");
		context.waitTicks(20);
		shot("land_bought");
		check(left == 3 && mine && !theirs, "it is not respected");
		run("gamemode survival");
		server(p -> p.networkHandler.requestTeleport(f.x() + 0.5, War.get().world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, f.x(), f.z()), f.z() + 2.5, 0, 0));
		context.waitTicks(5);
		run("land sell");
		context.waitTicks(5);
		check(ask(p -> com.doctornowhere.mission.Estates.of(p).isEmpty()), "not sold");
	}

	private void drop() {
		run("gamemode survival", "effect give @s minecraft:resistance 600 4 true");
		boolean ok = false;
		for (int k = 0; k < 8 && !ok; k++) {
			int n = k;
			server(p -> {
				War war = War.get();
				var s = war.map.nearest(p.getX(), p.getZ());
				double a = n * 0.8, x = s.x() + Math.cos(a) * 260, z = s.z() + Math.sin(a) * 260;
				p.networkHandler.requestTeleport(x, war.map.surface(war.world, (int) x, (int) z) + 1, z, 0, 0);
			});
			settle(60);
			ok = ask(p -> com.doctornowhere.mission.Drops.start(War.get(), p));
		}
		check(ok, "nowhere for it to come down");
		var d = ask(p -> com.doctornowhere.mission.Drops.current());
		Vec3d at = d.at();
		server(p -> {
			double a = Math.atan2(p.getZ() - at.z, p.getX() - at.x), x = at.x + Math.cos(a) * 24, z = at.z + Math.sin(a) * 24;
			p.networkHandler.requestTeleport(x, War.get().world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z)), z, (float) Math.toDegrees(a) + 90, -38);
		});
		for (int i = 0; i < 160 && !ask(p -> d.landed()); i++) {
			context.waitTicks(10);
			if (i == 18 || i == 26) shot("drop_falls_" + i);
		}
		check(ask(p -> d.landed()), "it never lands");
		server(p -> p.networkHandler.requestTeleport(p.getX(), p.getY(), p.getZ(), p.getYaw(), 4));
		context.waitTicks(30);
		shot("drop_landed");
		context.waitTicks(20 * 62);
		say("the crate came down at " + (int) at.x + " " + (int) at.z + ", and " + ask(p -> d.men().size()) + " soldiers of " + ask(p -> d.men().stream().map(x -> x.faction().id).distinct().toList()) + " came for it");
		shot("drop_fight");
		check(ask(p -> d.men().size()) >= 4, "nobody wants it");
		server(p -> d.men().forEach(net.minecraft.entity.Entity::discard));
	}

	private void lock() {
		run("gamemode survival", "dn war goto big");
		settle(80);
		context.waitTicks(120);
		var s = ask(p -> War.get().siteAt(p));
		var lot = ask(p -> com.doctornowhere.war.TownPlan.of(s).first(com.doctornowhere.war.TownPlan.Kind.ARMORY));
		int y = ask(p -> War.get().map.height(War.get().world, s));
		BlockPos door = new BlockPos(lot.doorX(), y, lot.doorZ());
		server(p -> p.networkHandler.requestTeleport(door.getX() + 0.5 + lot.face().getOffsetX() * 2.2, y, door.getZ() + 0.5 + lot.face().getOffsetZ() * 2.2, lot.face().getOpposite().getPositiveHorizontalDegrees(), 10));
		settle(30);
		context.waitTicks(140);
		check(ask(p -> War.get().world.getBlockState(door).isOf(net.minecraft.block.Blocks.IRON_DOOR)), "no iron door: " + ask(p -> War.get().world.getBlockState(door).toString()));
		int boxes = ask(p -> (int) BlockPos.stream(new BlockPos(lot.x0(), y, lot.z0()), new BlockPos(lot.x1(), y, lot.z1())).filter(b -> War.get().world.getBlockEntity(b) instanceof net.minecraft.block.entity.BarrelBlockEntity c && !c.isEmpty()).count());
		context.getInput().pressMouse(1);
		context.waitTicks(20);
		shot("lock");
		context.runOnClient(c -> c.setScreen(null));
		run("dn act armory ask");
		context.waitTicks(5);
		boolean asked = ask(p -> War.get().world.getBlockState(door).get(net.minecraft.block.DoorBlock.OPEN));
		server(p -> p.giveItemStack(com.doctornowhere.mission.Armories.key()));
		run("dn act armory key");
		context.waitTicks(10);
		boolean opened = ask(p -> War.get().world.getBlockState(door).get(net.minecraft.block.DoorBlock.OPEN));
		shot("lock_open");
		say(s.name() + ": " + boxes + " full boxes behind an iron door; asking as a stranger " + asked + ", with a key " + opened);
		check(boxes >= 2 && !asked && opened, "the lock does not work");
		server(p -> { // shut again, and picked
			for (int k = 0; k < 2; k++) War.get().world.setBlockState(door.up(k), War.get().world.getBlockState(door.up(k)).with(net.minecraft.block.DoorBlock.OPEN, false));
		});
		run("dn act armory pick");
		crouch(true);
		boolean picked = false;
		int t = 0;
		for (; t < 60 && !picked; t++) {
			context.waitTicks(20);
			server(p -> { // if they hear it they come, and that is another story
				p.setHealth(p.getMaxHealth());
				for (SoldierEntity x : new java.util.ArrayList<>(p.getEntityWorld().getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(60), x -> true))) x.discard();
			});
			picked = ask(p -> War.get().world.getBlockState(door).get(net.minecraft.block.DoorBlock.OPEN));
		}
		crouch(false);
		say("picked after " + t + " s: " + picked + ", and somebody heard it: " + ask(p -> War.get().angryTo(War.get().owner(s), p)));
		check(picked, "it cannot be picked");
	}

	private void wreck() {
		run("gamemode survival");
		var v = ask(p -> com.doctornowhere.entity.VehicleEntity.hulk(War.get().world, new Vec3d(fx + 0.5, fy, fz + 4.5), com.doctornowhere.entity.VehicleEntity.Kind.HULK_TANK, Faction.NINTH_DIVISION, 0, 5));
		context.waitTicks(20);
		shot("wreck_before");
		String[] of = {"scrap_metal", "gun_parts", "ceramic_plate", "fuel"};
		for (String i : of) {
			run("item replace entity @s weapon.mainhand with doctor_nowhere:" + i + " " + (i.equals("fuel") ? 16 : 32));
			for (int k = 0; k < 30 && ask(p -> !v.isRemoved()); k++) {
				server(p -> v.interact(p, net.minecraft.util.Hand.MAIN_HAND));
				context.waitTicks(15);
			}
		}
		check(ask(p -> v.isRemoved()), "it never gets repaired");
		var tank = ask(p -> War.get().world.getEntitiesByClass(com.doctornowhere.entity.VehicleEntity.class, p.getBoundingBox().expand(12), x -> x.ours).stream().findFirst().orElse(null));
		check(tank != null, "there is no tank");
		context.waitTicks(20);
		shot("wreck_after");
		run("item replace entity @s weapon.mainhand with air", "give @s doctor_nowhere:rockets 8", "give @s doctor_nowhere:rounds 64");
		server(p -> tank.interact(p, net.minecraft.util.Hand.MAIN_HAND));
		context.waitTicks(10);
		check(ask(p -> p.getVehicle() == tank), "nobody can get in");
		shot("in_the_hatch");
		Vec3d from = ask(p -> new Vec3d(tank.getX(), tank.getY(), tank.getZ()));
		context.getInput().holdKeyFor(o -> o.forwardKey, 70);
		double far = ask(p -> new Vec3d(tank.getX(), tank.getY(), tank.getZ()).distanceTo(from));
		int had = ask(p -> com.doctornowhere.survival.Life.count(p, com.doctornowhere.item.ModItems.ROCKETS));
		context.getInput().holdKeyFor(o -> o.jumpKey, 8);
		context.waitTicks(4);
		shot("tank_fires");
		int left = ask(p -> com.doctornowhere.survival.Life.count(p, com.doctornowhere.item.ModItems.ROCKETS));
		say(String.format("drove %.1f blocks in 70 ticks, rockets %d -> %d", far, had, left));
		server(p -> p.stopRiding());
		check(far > 4 && left < had, "it does not drive or shoot");
		server(p -> tank.discard());
	}

	/** Goes where it says and does what it says, with a very good gun and nothing to be afraid of. */
	private void mission(com.doctornowhere.mission.Missions.Kind k) {
		run("gamemode survival", "time set " + (k.name().equals("TAGS") || k.name().equals("WATCH") || k.name().equals("MAST") ? 14500 : 6000), "effect give @s minecraft:resistance 1200 4 true", "effect give @s minecraft:regeneration 1200 4 true", "dn war goto city");
		settle(50);
		context.waitTicks(20);
		String wrong = ask(p -> com.doctornowhere.mission.Missions.test(War.get(), p, k.name()));
		check(wrong == null, wrong);
		var m = now();
		check(m != null, "nothing has begun");
		Vec3d to = ask(p -> m.place);
		if (!k.name().equals("COURIER")) {
			server(p -> {
				double a = Math.atan2(p.getZ() - to.z, p.getX() - to.x);
				double x = to.x + Math.cos(a) * 40, z = to.z + Math.sin(a) * 40;
				War.get().world.getChunk((int) x >> 4, (int) z >> 4);
				p.networkHandler.requestTeleport(x, War.get().world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z)), z, (float) Math.toDegrees(a) + 90, 6);
			});
			settle(30);
		}
		context.waitTicks(70);
		say("  " + ask(p -> m.describe()));
		shot(k.name().toLowerCase(java.util.Locale.ROOT));
		int steps = 0, quiet = 0;
		String last = "";
		boolean half = false;
		while (steps++ < 420 && ask(p -> m.state()) == com.doctornowhere.mission.Mission.State.ON) {
			int turn = steps;
			boolean down = ask(p -> {
				Vec3d t = m.target();
				War war = War.get();
				p.setHealth(p.getMaxHealth());
				if (com.doctornowhere.survival.Survival.isDown(p)) com.doctornowhere.survival.Survival.up(p);
				// whoever is close and does not like you
				if (turn > 12 && !k.name().equals("RECON") && !k.name().equals("DUMP") && (!k.name().equals("WIRE") || turn > 60)) for (var s : List.copyOf(m.foes())) if (s.isAlive() && !s.isRemoved() && s.squaredDistanceTo(p) < 50 * 50 && !s.getCommandTags().contains("wanted") && turn % 3 == 0) {
					s.damage(war.world, com.doctornowhere.war.Ballistics.source(war.world, com.doctornowhere.war.Ballistics.BULLET, p), 60);
					break;
				} else if (s.getCommandTags().contains("wanted") && m.foes().stream().filter(x -> x.isAlive() && x.stance() < 2).count() <= 1 && s.stance() == 0 && turn % 3 == 0) s.setHealth(s.getMaxHealth() * 0.5F);
				for (WatcherEntity b : HorrorDirector.get().watchers()) if (b.isAlive() && b.squaredDistanceTo(p) < 40 * 40 && turn % 4 == 0) b.damage(war.world, com.doctornowhere.war.Ballistics.source(war.world, com.doctornowhere.war.Ballistics.BULLET, p), 160);
				for (var e : war.world.iterateEntities()) if (e instanceof com.doctornowhere.entity.VehicleEntity v && v.attacker && v.squaredDistanceTo(p) < 90 * 90 && turn % 3 == 0 && turn > 14) v.hurt(90, p);
				if (t == null) { // away from here
					double a = Math.atan2(p.getZ() - m.place.z, p.getX() - m.place.x);
					double far = Math.hypot(p.getX() - m.place.x, p.getZ() - m.place.z) + 7;
					if (far < 200 && !k.name().equals("MINES") && !k.name().equals("SNIPER") && !k.name().equals("AMBUSH")) go(p, m.place.x + Math.cos(a) * far, m.place.z + Math.sin(a) * far, m.place);
					if (k.name().equals("SNIPER")) for (var s : m.foes()) if (turn % 9 == 0) s.damage(war.world, com.doctornowhere.war.Ballistics.source(war.world, com.doctornowhere.war.Ballistics.BULLET, p), 30);
					if (k.name().equals("MINES")) for (BlockPos b : BlockPos.iterateOutwards(BlockPos.ofFloored(m.place), 22, 5, 22)) if (war.world.getBlockState(b).isOf(com.doctornowhere.block.ModBlocks.LANDMINE)) {
						p.networkHandler.requestTeleport(b.getX() + 2.1, b.getY(), b.getZ() + 0.5, 90, 40);
						return true;
					}
					return false;
				}
				double d = Math.hypot(t.x - p.getX(), t.z - p.getZ());
				if (k.name().equals("RECON") && !m.goal().equals("Go there")) { // from where it can be seen
					double a = Math.atan2(p.getZ() - t.z, p.getX() - t.x);
					Vec3d eye = null;
					for (int i = 0; i < 14 && eye == null; i++) {
						double b = a + i * 0.45, x = t.x + Math.cos(b) * 34, z = t.z + Math.sin(b) * 34;
						int y = war.world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z)) + 9;
						Vec3d e = new Vec3d(x, y + 1.62, z), g = t.add(0, 1, 0);
						if (war.world.raycast(new net.minecraft.world.RaycastContext(e, g, net.minecraft.world.RaycastContext.ShapeType.VISUAL, net.minecraft.world.RaycastContext.FluidHandling.NONE, p)).getPos().squaredDistanceTo(g) < 20) eye = e.add(0, -1.62, 0);
					}
					if (eye == null) return false;
					Vec3d v = t.add(0, 1, 0).subtract(eye.add(0, 1.62, 0));
					p.getAbilities().allowFlying = true;
					p.getAbilities().flying = true;
					p.sendAbilitiesUpdate();
					p.networkHandler.requestTeleport(eye.x, eye.y, eye.z, (float) Math.toDegrees(Math.atan2(-v.x, v.z)), (float) -Math.toDegrees(Math.atan2(v.y, Math.hypot(v.x, v.z))));
					return false;
				}
				if (p.hasVehicle()) return false;
				double want = 1.4, step = Math.min(d, m.goal().contains("Bring") || m.goal().contains("home") ? 4 : 9);
				if (d > want + 0.4) go(p, p.getX() + (t.x - p.getX()) / d * step, p.getZ() + (t.z - p.getZ()) / d * step, t);
				if (d < 3 && Math.abs(t.y - p.getY()) > 1.5) p.networkHandler.requestTeleport(t.x + 1.2, t.y, t.z, 90, 30);
				if (k.name().equals("STEAL") && d < 5) for (var e : war.world.iterateEntities()) if (e instanceof com.doctornowhere.entity.VehicleEntity v && v.kind() == com.doctornowhere.entity.VehicleEntity.Kind.TRUCK && v.squaredDistanceTo(p) < 64) p.startRiding(v, true, true);
				return d < 6;
			});
			if (k.name().equals("STEAL") && ask(p -> p.hasVehicle())) server(p -> { // it drives by itself today
				var v = p.getVehicle();
				var s = m.from;
				double dx = s.x() - v.getX(), dz = s.z() - v.getZ(), d = Math.hypot(dx, dz), x = v.getX() + dx / d * 9, z = v.getZ() + dz / d * 9;
				v.setPosition(x, War.get().world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z)) + 0.3, z);
			});
			crouch(down);
			context.waitTicks(down ? 18 : 8);
			String now = ask(p -> m.goal());
			if (!now.equals(last)) {
				last = now;
				if (quiet++ < 9) say("    " + steps + ": " + now);
				if (quiet == 2) shot(k.name().toLowerCase(java.util.Locale.ROOT) + "_next");
			}
			if (steps == 40) shot(k.name().toLowerCase(java.util.Locale.ROOT) + "_later");
		}
		crouch(false);
		say(k + ": " + ask(p -> m.describe()));
		int money = ask(p -> com.doctornowhere.survival.Life.count(p, net.minecraft.item.Items.EMERALD));
		server(p -> {
			p.getAbilities().flying = false;
			p.getAbilities().allowFlying = false;
			p.sendAbilitiesUpdate();
			if (p.hasVehicle()) p.stopRiding();
		});
		context.waitTicks(12);
		shot(k.name().toLowerCase(java.util.Locale.ROOT) + "_end");
		say("  paid " + money);
		check(ask(p -> m.state()) != com.doctornowhere.mission.Mission.State.ON, "it never ends");
		check(ask(p -> m.state()) == com.doctornowhere.mission.Mission.State.WON, "it was lost");
		check(money >= k.pay / 3, "nobody was paid: " + money);
	}

	private void go(ServerPlayerEntity p, double x, double z, Vec3d look) {
		int y = War.get().world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
		p.networkHandler.requestTeleport(x, y, z, (float) Math.toDegrees(Math.atan2(-(look.x - x), look.z - z)), 12);
	}

	/** What was built for them is gone, and what was there before is back. */
	private void tidy() {
		int was = ask(p -> War.get().save.props.size());
		for (int i = 0; i < 40 && ask(p -> !War.get().save.props.isEmpty()); i++) {
			String next = ask(p -> War.get().save.props.isEmpty() ? null : War.get().save.props.keySet().iterator().next());
			if (next == null) break;
			String[] q = next.split(" ");
			server(p -> p.networkHandler.requestTeleport(Double.parseDouble(q[0]) + 60, 140, Double.parseDouble(q[2]) + 40, 0, 0));
			run("gamemode spectator");
			context.waitTicks(100);
		}
		int left = ask(p -> War.get().save.props.size());
		say("blocks still standing in for others: " + was + " -> " + left + ", missions " + ask(p -> com.doctornowhere.mission.Missions.all().size()));
		check(left < Math.max(10, was / 4), "things are left lying about");
	}
}
