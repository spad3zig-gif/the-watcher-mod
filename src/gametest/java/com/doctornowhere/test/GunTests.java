package com.doctornowhere.test;

import com.doctornowhere.client.gun.GunView;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.item.GunItem;
import com.doctornowhere.item.Loading;
import com.doctornowhere.item.MagazineItem;
import com.doctornowhere.item.ModItems;
import com.doctornowhere.war.War;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Hand;

import java.util.ArrayList;
import java.util.List;

/** What is in a gun, how it gets there, who pulls the trigger, and what it looks like. */
@SuppressWarnings("UnstableApiUsage")
public class GunTests implements FabricClientGameTest {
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
		System.out.println("[gun-test] " + s);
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
			context.takeScreenshot("gun_failed_" + name.replace(' ', '_'));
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
		context.takeScreenshot("gun_" + name);
	}

	private void settle(int ticks) {
		context.waitTicks(ticks);
		for (int i = 0; i < 24 && !context.computeOnClient(c -> c.worldRenderer.isTerrainRenderComplete()); i++) context.waitTicks(10);
	}

	public void runTest(ClientGameTestContext c0) {
		String only = String.valueOf(System.getenv("WATCHER_ONLY"));
		if (!only.startsWith("guns")) return;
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
			part("trigger", this::trigger);
			part("magazine", this::magazine);
			part("loose", this::loose);
			part("tube", this::tube);
			part("single", this::single);
			part("filling", this::filling);
			part("doors", this::doors);
			part("first person", this::first);
			part("third person", this::third);
			part("icons", this::icons);
			say("things that failed and were skipped: " + com.doctornowhere.util.Guard.failed());
			if (!com.doctornowhere.util.Guard.failed().isEmpty()) failed.add("skipped: " + com.doctornowhere.util.Guard.failed());
		}
		say("finished in " + (System.currentTimeMillis() - started) / 1000 + " s, " + failed.size() + " failed: " + failed);
		if (!failed.isEmpty()) throw new AssertionError("guns: " + failed);
	}

	// ----------------------------------------------------------------

	private int in() {
		return ask(p -> Loading.in(p.getMainHandStack()));
	}

	private int count(Item i) {
		return ask(p -> p.getInventory().count(i));
	}

	/** All rounds in the magazines he carries. */
	private int kept(Item mag) {
		return ask(p -> {
			int n = 0;
			for (int i = 0; i < p.getInventory().size(); i++) if (p.getInventory().getStack(i).isOf(mag)) n += p.getInventory().getStack(i).getCount() * MagazineItem.rounds(p.getInventory().getStack(i));
			return n;
		});
	}

	private void hold(GunItem.Kind k, ItemStack... more) {
		run("clear @s", "gamemode survival", "attribute @s minecraft:max_health base set 20", "title @s actionbar \"\"");
		server(p -> {
			p.getInventory().setSelectedSlot(0);
			p.setStackInHand(Hand.MAIN_HAND, new ItemStack(ModItems.gun(k)));
			for (ItemStack s : more) p.getInventory().insertStack(s.copy());
		});
		context.runOnClient(c -> c.player.getInventory().setSelectedSlot(0));
		server(p -> p.networkHandler.requestTeleport(p.getX(), p.getY(), p.getZ(), 0, 4));
		context.waitTicks(16);
	}

	private void click() {
		context.getInput().holdKeyFor(o -> o.attackKey, 1);
	}

	private void load(int ticks) {
		context.getInput().pressKey(com.doctornowhere.client.DoctorNowhereClient.loadKey);
		context.waitTicks(ticks);
	}

	/** What the hands do, some moments of it. */
	private void frames(String name, int n, int ticks) {
		for (int i = 0; i < n; i++) {
			context.waitTicks(Math.max(1, ticks / n));
			shot("load_" + name + "_" + (char) ('a' + i));
		}
	}

	private void trigger() {
		hold(GunItem.Kind.RIFLE);
		int before = in();
		click();
		context.waitTicks(1);
		shot("kick");
		context.waitTicks(20);
		check(before == 20 && in() == 19, "one click, one round: from " + before + " to " + in());
		context.getInput().holdKeyFor(o -> o.attackKey, 40);
		context.waitTicks(20);
		check(in() == 18, "a rifle goes on by itself: " + in());
		context.getInput().holdKey(o -> o.useKey);
		context.waitTicks(16);
		check(ask(GunItem::aiming), "the right button does not aim");
		float fov = context.computeOnClient(c -> c.player.getFovMultiplier(true, 1F));
		check(fov < 0.8F, "nothing comes closer: " + fov);
		shot("aim");
		click();
		context.waitTicks(1);
		shot("aim_kick");
		context.waitTicks(18);
		context.getInput().releaseKey(o -> o.useKey);
		check(in() == 17, "no shot while aiming: " + in());
		context.waitTicks(10);
		check(!ask(GunItem::aiming), "he goes on aiming");
		hold(GunItem.Kind.SNIPER); // between two shots it can still be raised
		click();
		context.waitTicks(3);
		context.getInput().holdKey(o -> o.useKey);
		context.waitTicks(12);
		check(ask(GunItem::scoped) && in() == 4, "a gun that has just been fired cannot be raised");
		context.getInput().releaseKey(o -> o.useKey);
		hold(GunItem.Kind.SMG);
		context.getInput().holdKeyFor(o -> o.attackKey, 36);
		context.waitTicks(4);
		say("a submachine gun, 36 ticks: " + (32 - in()) + " rounds");
		check(32 - in() >= 7 && 32 - in() <= 14, "a submachine gun should fire on: " + in());
		hold(GunItem.Kind.PISTOL);
		server(p -> p.setHealth(20));
		context.waitTicks(40);
		run("dn war do down");
		context.waitTicks(10);
		check(ask(com.doctornowhere.survival.Survival::isDown), "he should be down");
		int down = in();
		click();
		context.waitTicks(10);
		check(in() == down, "somebody who is down can shoot");
		server(com.doctornowhere.survival.Survival::up);
		run("dn war do heal");
	}

	private void magazine() {
		hold(GunItem.Kind.RIFLE, new ItemStack(ModItems.RIFLE_MAGAZINE, 2));
		for (int i = 0; i < 3; i++) {
			click();
			context.waitTicks(18);
		}
		check(in() == 17, "three shots: " + in());
		load(6);
		shot("load_1");
		context.waitTicks(9);
		shot("load_2");
		context.waitTicks(9);
		shot("load_3");
		int mid = in();
		click();
		context.waitTicks(3);
		check(in() == mid, "shoots while the magazine is out");
		context.waitTicks(40);
		check(in() == 21, "a fresh magazine and the one in the barrel: " + in());
		check(count(ModItems.RIFLE_MAGAZINE) == 2 && kept(ModItems.RIFLE_MAGAZINE) == 20 + 16, "the old one comes back with what is left: " + kept(ModItems.RIFLE_MAGAZINE));
		server(p -> Loading.set(p.getMainHandStack(), 1));
		click();
		context.waitTicks(14);
		check(in() == 0, "should be empty: " + in());
		click(); // on an empty one it loads by itself
		frames("rifle", 12, 48);
		context.waitTicks(20);
		check(in() == 20, "a full one, and nothing in the barrel before: " + in());
		hold(GunItem.Kind.PISTOL, MagazineItem.with(ModItems.PISTOL_MAGAZINE, 7));
		server(p -> Loading.set(p.getMainHandStack(), 0));
		context.waitTicks(6);
		shot("pistol_empty");
		load(1);
		frames("pistol", 5, 34);
		context.waitTicks(20);
		check(in() == 7, "only what was in it: " + in());
		load(10);
		context.waitTicks(50);
		check(in() == 7, "an empty one is no use: " + in());
		// changing to something else stops it
		hold(GunItem.Kind.SMG, new ItemStack(ModItems.SMG_MAGAZINE));
		server(p -> Loading.set(p.getMainHandStack(), 3));
		context.waitTicks(4);
		load(6);
		server(p -> p.getInventory().setSelectedSlot(4));
		context.runOnClient(c -> c.player.getInventory().setSelectedSlot(4));
		context.waitTicks(60);
		check(ask(p -> Loading.in(p.getInventory().getStack(0))) == 3 && kept(ModItems.SMG_MAGAZINE) == 32, "it was loaded in the pocket");
		context.runOnClient(c -> c.player.getInventory().setSelectedSlot(0));
	}

	private void loose() {
		hold(GunItem.Kind.PISTOL, new ItemStack(ModItems.ROUNDS, 5));
		server(p -> Loading.set(p.getMainHandStack(), 2));
		context.waitTicks(4);
		load(80);
		check(in() == 7 && count(ModItems.ROUNDS) == 0, "five loose ones on two: " + in());
		load(4);
		check(!ask(Loading::busy), "loads nothing");
	}

	private void tube() {
		hold(GunItem.Kind.SHOTGUN, new ItemStack(ModItems.SHELLS, 10));
		click();
		context.waitTicks(5);
		shot("pump");
		context.waitTicks(22);
		server(p -> Loading.set(p.getMainHandStack(), 1));
		context.waitTicks(3);
		load(1);
		frames("shotgun", 4, 12);
		context.waitTicks(12);
		int some = in();
		check(some >= 2 && some < 6, "one after the other: " + some);
		click();
		context.waitTicks(8);
		check(!ask(Loading::busy) && in() < some + 1, "it cannot be broken off: " + in());
		context.waitTicks(20);
		int now = in(), left = count(ModItems.SHELLS);
		load(120);
		check(in() == 6 && count(ModItems.SHELLS) == left - (6 - now), "up to six: " + in());
	}

	private void single() {
		hold(GunItem.Kind.FLARE_GUN, new ItemStack(ModItems.FLARES, 3));
		click();
		context.waitTicks(20);
		shot("load_flare");
		context.waitTicks(50);
		check(in() == 1 && count(ModItems.FLARES) == 2, "the next goes in by itself: " + in() + ", " + count(ModItems.FLARES));
		hold(GunItem.Kind.ROCKET_LAUNCHER, new ItemStack(ModItems.ROCKETS, 2));
		server(p -> Loading.set(p.getMainHandStack(), 0));
		context.waitTicks(3);
		load(1);
		frames("rocket", 6, 66);
		context.waitTicks(12);
		check(in() == 1, "no rocket in it");
		hold(GunItem.Kind.SNIPER, new ItemStack(ModItems.SNIPER_MAGAZINE));
		click();
		context.waitTicks(8);
		shot("load_sniper_a");
		context.waitTicks(4);
		shot("load_sniper_b");
		hold(GunItem.Kind.QUIET_BOW, new ItemStack(ModItems.ROUNDS, 3));
		click();
		context.waitTicks(60);
		check(in() == 1, "the bow is not drawn");
		hold(GunItem.Kind.FLAMETHROWER, new ItemStack(ModItems.FUEL, 2));
		context.getInput().holdKeyFor(o -> o.attackKey, 24);
		context.waitTicks(4);
		check(in() < 118 && in() > 100, "the tank goes down slowly: " + in());
	}

	private void filling() {
		run("clear @s", "gamemode survival");
		server(p -> {
			p.setStackInHand(Hand.MAIN_HAND, MagazineItem.with(ModItems.RIFLE_MAGAZINE, 0));
			p.getInventory().insertStack(new ItemStack(ModItems.ROUNDS, 30));
		});
		context.waitTicks(10);
		context.getInput().holdKeyFor(o -> o.useKey, 110);
		context.waitTicks(5);
		int n = ask(p -> MagazineItem.rounds(p.getMainHandStack())), r = count(ModItems.ROUNDS);
		say("filled to " + n + ", " + r + " loose");
		check(n == 20 && r == 10, "twenty of thirty: " + n + " and " + r);
		context.getInput().holdKey(o -> o.sneakKey);
		context.waitTicks(4);
		context.getInput().holdKeyFor(o -> o.useKey, 1);
		context.waitTicks(4);
		context.getInput().releaseKey(o -> o.sneakKey);
		check(ask(p -> MagazineItem.rounds(p.getMainHandStack())) == 0 && count(ModItems.ROUNDS) == 30, "they do not come out again");
		// and an empty one can be made
		check(ask(p -> {
			var m = p.getEntityWorld().getServer().getRecipeManager();
			int found = 0;
			for (String id : new String[]{"pistol_magazine", "smg_magazine", "rifle_magazine", "sniper_magazine", "belt_box"}) if (m.get(net.minecraft.registry.RegistryKey.of(net.minecraft.registry.RegistryKeys.RECIPE, com.doctornowhere.DoctorNowhereMod.id(id))).isPresent()) found++;
			return found;
		}) == 5, "a recipe is missing");
	}

	/** A door swings a hand, and with a gun in it that would be the trigger. */
	private void doors() {
		hold(GunItem.Kind.RIFLE);
		run("execute align xz run tp @s ~0.5 ~ ~0.5 0 2", "setblock ~ ~1 ~3 minecraft:stone", "setblock ~ ~1 ~2 minecraft:lever[face=wall,facing=north]", "tp @s ~ ~ ~ 0 2");
		context.waitTicks(12);
		int before = in();
		context.getInput().holdKeyFor(o -> o.useKey, 1);
		context.waitTicks(12);
		boolean on = ask(p -> p.getEntityWorld().getBlockState(p.getBlockPos().add(0, 1, 2)).toString().contains("powered=true"));
		say("the lever is " + (on ? "down" : "up") + ", " + in() + " in it");
		check(on && in() == before, "a lever is not a trigger: " + on + ", " + in());
		click();
		context.waitTicks(10);
		check(in() == before - 1 && ask(p -> p.getEntityWorld().getBlockState(p.getBlockPos().add(0, 1, 3)).isOf(net.minecraft.block.Blocks.STONE)), "the left button should shoot and not dig");
		run("setblock ~ ~1 ~2 minecraft:air", "setblock ~ ~1 ~3 minecraft:air");
	}

	private void first() {
		run("gamemode creative", "time set 6000", "tp @s ~ ~ ~ 0 3");
		for (GunItem.Kind k : GunItem.Kind.values()) {
			server(p -> p.setStackInHand(Hand.MAIN_HAND, new ItemStack(ModItems.gun(k))));
			context.waitTicks(18);
			shot("hip_" + k.id);
			context.getInput().holdKey(o -> o.useKey);
			context.waitTicks(14);
			shot("eye_" + k.id);
			context.getInput().releaseKey(o -> o.useKey);
			context.waitTicks(5);
		}
		// everything that can be fitted
		server(p -> {
			ItemStack s = new ItemStack(ModItems.gun(GunItem.Kind.RIFLE));
			for (String a : new String[]{"red_dot", "suppressor", "grip", "gun_light"}) com.doctornowhere.item.Attach.fit(s, a);
			p.setStackInHand(Hand.MAIN_HAND, s);
		});
		context.waitTicks(18);
		shot("hip_fitted");
		context.getInput().holdKey(o -> o.useKey);
		context.waitTicks(14);
		shot("eye_fitted");
		context.getInput().releaseKey(o -> o.useKey);
		context.getInput().holdKey(o -> o.forwardKey);
		context.getInput().holdKey(o -> o.sprintKey);
		context.waitTicks(16);
		shot("running");
		context.getInput().releaseKey(o -> o.sprintKey);
		context.getInput().releaseKey(o -> o.forwardKey);
		context.waitTicks(10);
		run("setblock ~ ~1 ~1 minecraft:stone");
		context.waitTicks(14);
		shot("at_a_wall");
		run("setblock ~ ~1 ~1 minecraft:air");
	}

	/** Somebody else, as he is seen from outside. */
	private void other(int id, double x, double y, double z, float yaw, GunItem.Kind k, boolean aims, boolean runs, float pitch) {
		context.runOnClient(c -> {
			var o = new net.minecraft.client.network.OtherClientPlayerEntity(c.world, new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes(new byte[]{(byte) id}), "Other" + id));
			o.setId(900000 + id);
			o.refreshPositionAndAngles(x, y, z, yaw, pitch);
			o.setHeadYaw(yaw);
			o.setBodyYaw(yaw);
			o.lastBodyYaw = yaw;
			o.lastHeadYaw = yaw;
			o.setStackInHand(Hand.MAIN_HAND, new ItemStack(ModItems.gun(k)));
			o.setSprinting(runs);
			o.setNoGravity(true);
			c.world.addEntity(o);
			if (aims) try {
				var m = net.minecraft.entity.LivingEntity.class.getDeclaredMethod("setLivingFlag", int.class, boolean.class);
				m.setAccessible(true);
				m.invoke(o, 1, true);
			} catch (ReflectiveOperationException e) {
				say("nobody can be made to aim here: " + e);
			}
		});
	}

	private void third() {
		run("gamemode creative", "clear @s", "time set 6000");
		context.runOnClient(c -> c.options.hudHidden = true);
		double[] at = ask(p -> new double[]{p.getX(), p.getY(), p.getZ()});
		double x = at[0], y = at[1] + 40, z = at[2];
		run(String.format(java.util.Locale.ROOT, "fill %d %d %d %d %d %d minecraft:smooth_stone", (int) x - 8, (int) y - 1, (int) z - 3, (int) x + 8, (int) y - 1, (int) z + 9));
		look(x, y, z - 1.4, x, y + 1.0, z + 5);
		context.waitTicks(20);
		GunItem.Kind[][] rows = {{GunItem.Kind.RIFLE, GunItem.Kind.RIFLE, GunItem.Kind.RIFLE, GunItem.Kind.RIFLE, GunItem.Kind.RIFLE}, {GunItem.Kind.PISTOL, GunItem.Kind.PISTOL, GunItem.Kind.PISTOL, GunItem.Kind.PISTOL, GunItem.Kind.PISTOL}, {GunItem.Kind.SHOTGUN, GunItem.Kind.ROCKET_LAUNCHER, GunItem.Kind.MACHINE_GUN, GunItem.Kind.SNIPER, GunItem.Kind.FLAMETHROWER}};
		int id = 0;
		for (int r = 0; r < rows.length; r++) for (float yaw : new float[]{90, 200, 330}) {
			int first = id;
			for (int i = 0; i < 5; i++) other(id++, x + (2 - i) * 1.35, y, z + 2.6, yaw, rows[r][i], r == 2 ? i != 0 : i == 1 || i == 2, r != 2 && i == 3, i == 2 ? 30 : 0);
			context.waitTicks(16);
			if (r != 2) {
				context.runOnClient(c -> com.doctornowhere.client.gun.GunHold.loading(900000 + first + 4, 40));
				context.waitTicks(14);
			}
			shot("others_" + r + "_" + (int) yaw);
			context.runOnClient(c -> {
				for (int i = 0; i < 5; i++) c.world.removeEntity(900000 + first + i, net.minecraft.entity.Entity.RemovalReason.DISCARDED);
			});
		}
		context.runOnClient(c -> c.options.hudHidden = false);
	}

	private void icons() {
		run("clear @s", "gamemode survival");
		server(p -> {
			for (GunItem.Kind k : GunItem.Kind.values()) p.getInventory().insertStack(new ItemStack(ModItems.gun(k)));
			for (Item i : new Item[]{ModItems.PISTOL_MAGAZINE, ModItems.SMG_MAGAZINE, ModItems.RIFLE_MAGAZINE, ModItems.SNIPER_MAGAZINE, ModItems.BELT_BOX}) p.getInventory().insertStack(MagazineItem.with(i, 4));
		});
		context.waitTicks(5);
		context.runOnClient(c -> c.setScreen(new net.minecraft.client.gui.screen.ingame.InventoryScreen(c.player)));
		context.waitTicks(5);
		shot("inventory");
		context.runOnClient(c -> c.setScreen(null));
	}
}
