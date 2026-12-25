package com.doctornowhere.test;

import com.doctornowhere.client.ScreenEffects;
import com.doctornowhere.client.screen.DnConfigScreen;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.dream.DreamLayout;
import com.doctornowhere.dream.DreamWorld;
import com.doctornowhere.entity.Creature;
import com.doctornowhere.event.Gore;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.event.HorrorEvents;
import com.doctornowhere.world.HorrorSave;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.block.Blocks;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;

/** Drives a real client: draws every creature, runs every event, saves, reloads, then joins a dedicated server. */
@SuppressWarnings("UnstableApiUsage")
public class ClientTests implements FabricClientGameTest {
	private static void check(boolean ok, String what) {
		if (!ok) throw new AssertionError(what);
	}

	private static ServerPlayerEntity player(net.minecraft.server.MinecraftServer s) {
		return s.getPlayerManager().getPlayerList().get(0);
	}

	private static final List<String> SHOW = List.of("wall_writing", "handprints", "room_bleeds");

	private static void commands(TestSingleplayerContext game, String... list) {
		for (String c : list) game.getServer().runCommand("execute as @p at @s run " + c);
	}

	/** Tries whatever has not run yet, clearing up after each one so the creature limit never gets in the way. */
	private static void tryRemaining(ClientGameTestContext context, TestSingleplayerContext game, List<String> ran) {
		for (String id : List.copyOf(HorrorEvents.ALL.keySet())) {
			if (ran.contains(id)) continue;
			game.getServer().runOnServer(s -> {
				HorrorDirector.get().data(player(s)).chain = null;
				if (HorrorDirector.get().run(player(s), HorrorEvents.ALL.get(id))) ran.add(id);
			});
			context.waitTicks(SHOW.contains(id) ? 24 : 3);
			if (SHOW.contains(id) && ran.contains(id)) context.takeScreenshot("event_" + id);
			game.getServer().runOnServer(s -> HorrorDirector.get().stopAll());
			context.waitTicks(20);
		}
	}

	/** A farm outdoors by day and by night, then the inside of a house, then deep underground. */
	private static void stage(ClientGameTestContext context, TestSingleplayerContext game, List<String> ran) {
		commands(game, "effect give @s resistance infinite 4 true", "weather clear", "time set noon", "fill ~-6 ~-1 ~8 ~6 ~-1 ~12 farmland", "fill ~-6 ~ ~8 ~6 ~ ~12 wheat[age=7]", "fill ~-9 ~4 ~-6 ~-5 ~6 ~-2 oak_leaves[persistent=true]");
		for (int i = 0; i < 4; i++) commands(game, "summon cow ~" + (i * 2 - 4) + " ~ ~4", "summon villager ~" + (i * 2 - 4) + " ~ ~6");
		context.waitTicks(20);
		tryRemaining(context, game, ran);
		commands(game, "time set midnight");
		context.waitTicks(10);
		tryRemaining(context, game, ran);
		commands(game, "fill ~-5 ~-1 ~-5 ~5 ~4 ~5 oak_planks hollow", "setblock ~ ~ ~5 oak_door[half=lower]", "setblock ~ ~1 ~5 oak_door[half=upper]", "setblock ~3 ~ ~5 oak_door[half=lower]", "setblock ~3 ~1 ~5 oak_door[half=upper]",
				"fill ~-4 ~1 ~5 ~-2 ~2 ~5 glass", "setblock ~4 ~ ~-4 chest", "setblock ~-4 ~ ~-3 red_bed[part=foot,facing=north]", "setblock ~-4 ~ ~-4 red_bed[part=head,facing=north]", "setblock ~4 ~ ~-3 crafting_table", "setblock ~5 ~1 ~ glass", "setblock ~5 ~2 ~ glass", "setblock ~-5 ~1 ~1 glass_pane", "setblock ~2 ~1 ~-5 glass", "setblock ~ ~2 ~-4 torch", "setblock ~4 ~ ~3 torch", "setblock ~-4 ~ ~3 torch", "tp @s ~ ~ ~ 45 0");
		game.getServer().runOnServer(s -> {
			BlockPos p = player(s).getBlockPos();
			HorrorDirector.get().data(player(s)).rooms.add(new HorrorSave.Room("minecraft:overworld", p.getX(), p.getY(), p.getZ()));
			HorrorDirector.get().data(player(s)).rooms.add(new HorrorSave.Room("minecraft:overworld", p.getX(), p.getY(), p.getZ() + 14));
			HorrorDirector.get().data().sightings.add(new HorrorSave.Sighting("somebody-else", "Friend", "skybound"));
		});
		context.waitTicks(20);
		windows(context, game, ran);
		tryRemaining(context, game, ran);
		commands(game, "time set noon");
		context.waitTicks(10);
		tryRemaining(context, game, ran);		// and once with the lamps out
		commands(game, "time set midnight", "fill ~-5 ~-1 ~-5 ~5 ~4 ~5 air replace torch");
		context.waitTicks(20);
		tryRemaining(context, game, ran);
		if (!ran.contains("remnant_in_room")) {
			game.getServer().runOnServer(s -> {
				ServerPlayerEntity p = player(s);
				BlockPos b = p.getBlockPos();
				var d = HorrorDirector.get().data(p);
				System.out.println("[watcher-test] remnant_in_room had no chance. player " + b + ", rooms " + d.rooms + ", may appear " + HorrorDirector.get().mayAppear(p, Creature.THE_REMNANT));
				d.rooms.clear();
				d.rooms.add(new HorrorSave.Room("minecraft:overworld", b.getX() + 16, b.getY(), b.getZ()));
				HorrorDirector.get().stopAll();
			});
			context.waitTicks(20);
			event(game, ran, "remnant_in_room");
			context.waitTicks(20);
			game.getServer().runOnServer(s -> HorrorDirector.get().stopAll());
			context.waitTicks(20);
		}
		for (int i = 0; i < 3 && !ran.contains("animals_stare"); i++) { // the cows from before have walked off, or been eaten
			game.getServer().runOnServer(s -> HorrorDirector.get().stopAll());
			for (int k = 0; k < 5; k++) commands(game, "summon cow ~" + (k * 2 - 4) + " ~ ~3");
			context.waitTicks(10);
			event(game, ran, "animals_stare");
		}
		if (!ran.contains("every_door_opens")) {
			game.getServer().runOnServer(s -> {
				ServerPlayerEntity p = player(s);
				BlockPos b = p.getBlockPos();
				System.out.println("[watcher-test] doors missing? player at " + b + ": " + p.getEntityWorld().getBlockState(b.add(0, 0, 5)) + " / " + p.getEntityWorld().getBlockState(b.add(3, 0, 5)));
			});
			commands(game, "setblock ~ ~ ~5 air", "setblock ~ ~1 ~5 air", "setblock ~3 ~ ~5 air", "setblock ~3 ~1 ~5 air");
			commands(game, "setblock ~ ~ ~5 oak_door[half=lower,open=false]", "setblock ~ ~1 ~5 oak_door[half=upper,open=false]", "setblock ~3 ~ ~5 oak_door[half=lower,open=false]", "setblock ~3 ~1 ~5 oak_door[half=upper,open=false]");
			context.waitTicks(10);
			game.getServer().runOnServer(s -> HorrorDirector.get().stopAll());
			context.waitTicks(10);
			event(game, ran, "every_door_opens");
			context.waitTicks(20);
			game.getServer().runOnServer(s -> HorrorDirector.get().stopAll());
		}
	}

	private static boolean event(TestSingleplayerContext game, List<String> ran, String id) {
		return game.getServer().computeOnServer(s -> {
			HorrorDirector.get().data(player(s)).chain = null;
			boolean ok = HorrorDirector.get().run(player(s), HorrorEvents.ALL.get(id));
			if (ok) ran.add(id);
			return ok;
		});
	}

	/** Teaches the mod where home is, then checks that something can stand at a real window and be found there. */
	private static void windows(ClientGameTestContext context, TestSingleplayerContext game, List<String> ran) {
		game.getServer().runOnServer(s -> {
			ServerPlayerEntity p = player(s);
			var found = com.doctornowhere.world.Homes.survey(p.getEntityWorld(), p.getBlockPos());
			System.out.println("[watcher-test] house: score " + found.score() + ", windows " + found.windows.size() + ", beds " + found.beds.size() + ", doors " + found.doors.size());
			check(found.livedIn() && found.windows.size() >= 6, "the house was not recognised");
			check(HorrorDirector.get().learnHome(p, com.doctornowhere.world.Homes.SETTLED), "home was not learned");
		});
		for (String id : List.of("window_witness", "window_tenant", "window_remnant", "window_choir")) {
			check(event(game, ran, id), id + " could not find a window");
			context.waitTicks(3);
			game.getServer().runOnServer(s -> {
				ServerPlayerEntity p = player(s);
				WatcherEntity w = HorrorDirector.get().watchers().get(0);
				check(w.mode() == WatcherEntity.Mode.PEER, id + " is not at the window");
				w.hold();
				Vec3d face = new Vec3d(w.getX(), w.getY() + w.creature.face(), w.getZ());
				check(com.doctornowhere.util.Mc.clearLine(p, face), id + " cannot be seen through the glass");
				Vec3d d = face.subtract(p.getEyePos());
				p.networkHandler.requestTeleport(p.getX(), p.getY(), p.getZ(), (float) Math.toDegrees(Math.atan2(-d.x, d.z)), (float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z))));
			});
			context.waitTicks(25);
			context.takeScreenshot("at_" + id);
			game.getServer().runOnServer(s -> HorrorDirector.get().stopAll());
			context.waitTicks(20);
		}
		// From the garden, looking in: something is looking out.
		commands(game, "tp @s ~ ~ ~14 180 0");
		context.waitTicks(10);
		check(event(game, ran, "window_inside"), "nothing looks out of the house");
		game.getServer().runOnServer(s -> HorrorDirector.get().watchers().forEach(WatcherEntity::hold));
		context.waitTicks(25);
		context.takeScreenshot("at_window_inside");
		game.getServer().runOnServer(s -> HorrorDirector.get().stopAll());
		commands(game, "tp @s ~ ~ ~-14 45 0");
		context.waitTicks(25);
		// Left to itself: it must notice being stared at, let go, and leave a print behind.
		check(event(game, ran, "window_tenant"), "second visit");
		context.waitTicks(2);
		int before = game.getServer().computeOnServer(s -> {
			ServerPlayerEntity p = player(s);
			WatcherEntity w = HorrorDirector.get().watchers().get(0);
			Vec3d d = new Vec3d(w.getX(), w.getY() + w.creature.face(), w.getZ()).subtract(p.getEyePos());
			p.networkHandler.requestTeleport(p.getX(), p.getY(), p.getZ(), (float) Math.toDegrees(Math.atan2(-d.x, d.z)), (float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z))));
			return HorrorDirector.get().illusions().count(p.getUuid());
		});
		context.waitTicks(110);
		context.takeScreenshot("window_print");
		check(game.getServer().computeOnServer(s -> HorrorDirector.get().illusions().count(player(s).getUuid())) > before, "no print on the glass after being stared at");
		game.getServer().runOnServer(s -> HorrorDirector.get().stopAll());
		commands(game, "tp @s ~ ~ ~ 45 0");
		context.waitTicks(30);
	}

	/** The desktop windows: nothing while switched off, then real ones, all gone again afterwards. */
	private static void desktop(ClientGameTestContext context) {
		context.runOnClient(c -> com.doctornowhere.client.Desktop.start("desk_figure"));
		context.waitTicks(3);
		check(context.computeOnClient(c -> com.doctornowhere.client.Desktop.open() == 0 && com.doctornowhere.client.Desktop.opened == 0), "a window opened although the setting is off");
		context.runOnClient(c -> DnConfig.get().progression.enableRandomEvents = false); // only the windows asked for here
		context.runOnClient(c -> DnConfig.get().outsideGame.enabled = true);
		for (String t : new String[]{"desk_figure", "desk_notes", "desk_face", "desk_shiver", "desk_title"}) {
			context.runOnClient(c -> com.doctornowhere.client.Desktop.start(t));
			context.waitTicks(t.equals("desk_notes") ? 55 : t.equals("desk_face") ? 7 : 20);
			try {
				new ProcessBuilder("import", "-window", "root", "root_" + t + ".png").inheritIO().start().waitFor();
			} catch (java.io.IOException | InterruptedException e) {
				System.out.println("[watcher-test] no picture of the desktop: " + e);
			}
			context.waitTicks(80);
			check(context.computeOnClient(c -> com.doctornowhere.client.Desktop.open()) == 0, t + " left a window open");
			context.waitTicks(420);
		}
		int opened = context.computeOnClient(c -> com.doctornowhere.client.Desktop.opened);
		System.out.println("[watcher-test] desktop windows opened and closed: " + opened);
		check(opened == 7, "expected 7 desktop windows, got " + opened);
		context.runOnClient(c -> com.doctornowhere.client.Desktop.start("desk_figure"));
		context.waitTicks(10);
		context.runOnClient(c -> com.doctornowhere.client.Desktop.stopForGood());
		check(context.computeOnClient(c -> com.doctornowhere.client.Desktop.open() == 0 && !DnConfig.get().outsideGame.enabled), "the stop key must close everything and switch it off");
		context.runOnClient(c -> DnConfig.get().progression.enableRandomEvents = true);
	}

	/** A rift opens, you walk in, you are somewhere else, and afterwards you are put back where you were. */
	private static void rift(ClientGameTestContext context, TestSingleplayerContext game, List<String> ran) {
		commands(game, "time set midnight", "tp @s ~ ~ ~ 0 0", "fill ~-3 ~ ~3 ~3 ~3 ~16 air");
		context.waitTicks(20);
		check(event(game, ran, "rift_opens"), "no rift opened");
		context.waitTicks(30);
		context.takeScreenshot("rift");
		Vec3d before = game.getServer().computeOnServer(s -> {
			ServerPlayerEntity p = player(s);
			BlockPos r = HorrorDirector.get().rifts().of(p.getUuid());
			check(r != null, "the rift is not being watched");
			Vec3d was = com.doctornowhere.util.Mc.pos(p);
			p.networkHandler.requestTeleport(r.getX() + 0.5, r.getY(), r.getZ() + 0.5, p.getYaw(), 0);
			return Vec3d.ofBottomCenter(r);
		});
		context.waitTicks(30);
		check(dreaming(game), "walking into the rift did not take the player anywhere");
		context.takeScreenshot("through_rift");
		game.getServer().runOnServer(s -> DreamWorld.wake(player(s), null));
		context.waitTicks(30);
		check(game.getServer().computeOnServer(s -> player(s).getEntityWorld().getRegistryKey().equals(net.minecraft.world.World.OVERWORLD) && com.doctornowhere.util.Mc.pos(player(s)).distanceTo(before) < 2), "a rift must bring you back to where it was");
	}

	private static boolean dreaming(TestSingleplayerContext game) {
		return game.getServer().computeOnServer(s -> DreamWorld.isIn(player(s)));
	}

	/** Die, wake up in the dream, look around, die again, find the door, and end up home. */
	private static void dream(ClientGameTestContext context, TestSingleplayerContext game) {
		commands(game, "time set noon", "tp @s ~ ~ ~ 0 0");
		context.runOnClient(c -> ScreenEffects.start("blood", 200));
		context.waitTicks(4);
		context.takeScreenshot("effect_blood");
		context.runOnClient(c -> ScreenEffects.clear());
		for (Creature k : new Creature[]{Creature.THE_MAW, Creature.THE_TENANT}) {
			game.getServer().runOnServer(s -> {
				ServerPlayerEntity p = player(s);
				WatcherEntity w = HorrorDirector.get().spawn(p, k, new Vec3d(p.getX(), p.getY(), p.getZ() + 2.8), WatcherEntity.Mode.WATCH, 2000, false);
				w.setAiDisabled(true);
				w.hold();
			});
			context.waitTicks(26);
			context.takeScreenshot("gore_" + k.id);
			context.runOnClient(c -> DnConfig.get().accessibility.lessGore = true);
			context.waitTicks(2);
			context.takeScreenshot("lessgore_" + k.id);
			context.runOnClient(c -> DnConfig.get().accessibility.lessGore = false);
			game.getServer().runOnServer(s -> HorrorDirector.get().stopAll());
			context.waitTicks(20);
		}
		game.getServer().runOnServer(s -> Gore.scene(new com.doctornowhere.event.HorrorContext(HorrorDirector.get(), player(s), HorrorDirector.get().data(player(s))), player(s).getBlockPos().add(0, 0, 3), 60));
		commands(game, "tp @s ~ ~ ~ 0 35");
		context.waitTicks(5);
		context.takeScreenshot("gore_scene");

		game.getServer().runOnServer(s -> player(s).kill(player(s).getEntityWorld() instanceof net.minecraft.server.world.ServerWorld w ? w : null));
		context.waitTicks(30);
		check(!dreaming(game), "should still be on the death screen");
		context.runOnClient(c -> {
			c.player.requestRespawn();
			c.setScreen(null);
		});
		context.waitTicks(40);
		check(dreaming(game), "dying did not lead to the dream");
		for (DreamLayout.Zone z : DreamLayout.Zone.values()) {
			for (int i = 0; i < 2; i++) {
				game.getServer().runOnServer(s -> DreamWorld.place(player(s), s.getWorld(DreamWorld.KEY), z));
				context.waitTicks(30);
				game.getClientWorld().waitForChunksRender(6000);
				context.takeScreenshot("dream_" + z.name().toLowerCase(java.util.Locale.ROOT) + "_" + i);
			}
		}
		int loops = game.getServer().computeOnServer(s -> HorrorDirector.get().data(player(s)).dreamLoops);
		game.getServer().runOnServer(s -> player(s).damage(s.getWorld(DreamWorld.KEY), player(s).getDamageSources().generic(), 500));
		context.waitTicks(30);
		check(dreaming(game), "dying in the dream must keep you in the dream");
		check(game.getServer().computeOnServer(s -> player(s).isAlive() && player(s).getHealth() > 15 && HorrorDirector.get().data(player(s)).dreamLoops == loops + 1), "dying in the dream should start you over");
		game.getServer().runOnServer(s -> {
			BlockPos e = DreamLayout.nearestExit(player(s).getBlockX(), player(s).getBlockZ());
			player(s).teleportTo(new net.minecraft.world.TeleportTarget(s.getWorld(DreamWorld.KEY), Vec3d.ofBottomCenter(e).add(0, 0, -5), Vec3d.ZERO, 0F, 0F, net.minecraft.world.TeleportTarget.NO_OP));
		});
		context.waitTicks(30);
		game.getClientWorld().waitForChunksRender(6000);
		context.takeScreenshot("dream_way_out");
		context.getInput().holdKeyFor(o -> o.forwardKey, 40);
		context.waitTicks(30);
		check(!dreaming(game), "walking through the way out did not wake the player");
		check(game.getServer().computeOnServer(s -> player(s).getEntityWorld().getRegistryKey().equals(net.minecraft.world.World.OVERWORLD)), "should be home");
		// The second world: every kind of place, starting over there, and the way out.
		for (com.doctornowhere.dream.ElsewhereLayout.Theme t : com.doctornowhere.dream.ElsewhereLayout.Theme.values()) {
			game.getServer().runOnServer(s -> {
				ServerPlayerEntity p = player(s);
				if (!DreamWorld.isElsewhere(p)) check(DreamWorld.enter(p, DreamWorld.ELSEWHERE, null, null), "could not enter the second world");
				DreamWorld.placeElsewhere(p, s.getWorld(DreamWorld.ELSEWHERE), t);
			});
			context.waitTicks(40);
			game.getClientWorld().waitForChunksRender(6000);
			context.takeScreenshot("elsewhere_" + t.name().toLowerCase(java.util.Locale.ROOT));
		}
		game.getServer().runOnServer(s -> player(s).damage(s.getWorld(DreamWorld.ELSEWHERE), player(s).getDamageSources().generic(), 500));
		context.waitTicks(30);
		check(game.getServer().computeOnServer(s -> DreamWorld.isElsewhere(player(s)) && player(s).isAlive()), "dying in the second world must start you over there");
		game.getServer().runOnServer(s -> {
			BlockPos e = com.doctornowhere.dream.ElsewhereLayout.nearestExit(player(s).getBlockX(), player(s).getBlockZ());
			player(s).teleportTo(new net.minecraft.world.TeleportTarget(s.getWorld(DreamWorld.ELSEWHERE), Vec3d.ofBottomCenter(e).add(0, 0, -5), Vec3d.ZERO, 0F, 0F, net.minecraft.world.TeleportTarget.NO_OP));
		});
		context.waitTicks(30);
		game.getClientWorld().waitForChunksRender(6000);
		context.takeScreenshot("elsewhere_way_out");
		context.getInput().holdKeyFor(o -> o.forwardKey, 40);
		context.waitTicks(30);
		check(!dreaming(game), "the way out of the second world did not wake the player");
		// The third world: every wing of it, and the way out.
		for (com.doctornowhere.dream.IntakeLayout.Wing t : com.doctornowhere.dream.IntakeLayout.Wing.values()) {
			game.getServer().runOnServer(s -> {
				ServerPlayerEntity p = player(s);
				if (!DreamWorld.isIntake(p)) check(DreamWorld.enter(p, DreamWorld.INTAKE, null, null), "could not enter the Intake");
				DreamWorld.placeIntake(p, s.getWorld(DreamWorld.INTAKE), t);
			});
			context.waitTicks(40);
			game.getClientWorld().waitForChunksRender(6000);
			context.takeScreenshot("intake_" + t.name().toLowerCase(java.util.Locale.ROOT));
		}
		game.getServer().runOnServer(s -> player(s).damage(s.getWorld(DreamWorld.INTAKE), player(s).getDamageSources().generic(), 500));
		context.waitTicks(30);
		check(game.getServer().computeOnServer(s -> DreamWorld.isIntake(player(s)) && player(s).isAlive()), "dying in the Intake must start you over there");
		game.getServer().runOnServer(s -> player(s).teleportTo(new net.minecraft.world.TeleportTarget(s.getWorld(DreamWorld.INTAKE), Vec3d.ofBottomCenter(DreamWorld.exit(player(s))).add(0, 0, -5), Vec3d.ZERO, 0F, 0F, net.minecraft.world.TeleportTarget.NO_OP)));
		context.waitTicks(30);
		game.getClientWorld().waitForChunksRender(6000);
		context.takeScreenshot("intake_way_out");
		context.getInput().holdKeyFor(o -> o.forwardKey, 40);
		context.waitTicks(30);
		check(!dreaming(game), "the way out of the Intake did not wake the player");
		// Safe mode always gets you out.
		game.getServer().runOnServer(s -> DreamWorld.enter(player(s)));
		context.waitTicks(20);
		check(dreaming(game), "/dn dream");
		commands(game, "dn safe");
		context.waitTicks(45);
		check(!dreaming(game), "safe mode should end the dream");
		commands(game, "dn safe");
	}

	/** A pistol from a survivor: costs a round a shot, and puts a Maw down in a handful of shots where a sword takes many. */
	private static void guns(ClientGameTestContext context, TestSingleplayerContext game) {
		game.getServer().runOnServer(s -> {
			ServerPlayerEntity p = player(s);
			HorrorDirector.get().stopAll();
			p.setStackInHand(net.minecraft.util.Hand.MAIN_HAND, new net.minecraft.item.ItemStack(com.doctornowhere.item.ModItems.PISTOL));
			p.getInventory().insertStack(new net.minecraft.item.ItemStack(com.doctornowhere.item.ModItems.ROUNDS, 32));
			WatcherEntity w = HorrorDirector.get().spawn(p, Creature.THE_MAW, new Vec3d(p.getX(), p.getY(), p.getZ() + 6), WatcherEntity.Mode.WATCH, 2000, false);
			check(w != null, "no maw to shoot at");
			w.hold();
		});
		context.waitTicks(30);
		int shots = 0;
		while (shots < 20 && !game.getServer().computeOnServer(s -> HorrorDirector.get().watchers().isEmpty() || HorrorDirector.get().watchers().get(0).isVanishing())) {
			shots++;
			int n = shots;
			game.getServer().runOnServer(s -> {
				ServerPlayerEntity p = player(s);
				WatcherEntity w = HorrorDirector.get().watchers().get(0);
				p.lookAt(net.minecraft.command.argument.EntityAnchorArgumentType.EntityAnchor.EYES, com.doctornowhere.util.Mc.pos(w).add(0, w.getHeight() * 0.5, 0));
				int had = com.doctornowhere.item.Loading.in(p.getMainHandStack());
				com.doctornowhere.item.GunItem.trigger(p);
				check(p.isCreative() || com.doctornowhere.item.Loading.in(p.getMainHandStack()) == had - 1, "the pistol would not fire (shot " + n + ")");
			});
			if (shots == 1) {
				context.waitTicks(2);
				context.takeScreenshot("gun_pistol");
			}
			context.waitTicks(12);
		}
		int fired = shots;
		System.out.println("[watcher-test] the maw took " + fired + " pistol shots");
		check(fired >= 4 && fired <= 9, "a pistol should take a few shots, not one and not many: " + fired);
		game.getServer().runOnServer(s -> {
			ServerPlayerEntity p = player(s);
			int left = com.doctornowhere.item.Loading.in(p.getMainHandStack());
			check(p.isCreative() || left == 12 - fired, "each shot should use a round: " + left + " left after " + fired);
			p.getInventory().clear();
			HorrorDirector.get().stopAll();
		});
		context.waitTicks(20);
		// The sniper: aimed through its scope. One shot for a Tenant, two for the Choir.
		context.getInput().holdKey(o -> o.useKey);
		for (Creature k : new Creature[]{Creature.THE_TENANT, Creature.THE_CHOIR}) {
			game.getServer().runOnServer(s -> {
				ServerPlayerEntity p = player(s);
				p.setStackInHand(net.minecraft.util.Hand.MAIN_HAND, new net.minecraft.item.ItemStack(com.doctornowhere.item.ModItems.SNIPER));
				p.getInventory().insertStack(new net.minecraft.item.ItemStack(com.doctornowhere.item.ModItems.SNIPER_ROUNDS, 8));
				WatcherEntity w = HorrorDirector.get().spawn(p, k, new Vec3d(p.getX(), p.getY(), p.getZ() + 30), WatcherEntity.Mode.WATCH, 2000, false);
				check(w != null, "nothing to snipe");
				w.hold();
			});
			context.waitTicks(30);
			int need = k == Creature.THE_TENANT ? 1 : 2;
			for (int i = 1; i <= need; i++) {
				int n = i;
				game.getServer().runOnServer(s -> {
					ServerPlayerEntity p = player(s);
					check(com.doctornowhere.item.GunItem.scoped(p), "the right button should scope the sniper");
					WatcherEntity w = HorrorDirector.get().watchers().get(0);
					check(!w.isVanishing(), k.id + " went down too early, shot " + n);
					p.lookAt(net.minecraft.command.argument.EntityAnchorArgumentType.EntityAnchor.EYES, com.doctornowhere.util.Mc.pos(w).add(0, w.getHeight() * 0.5, 0));
				});
				if (n == 1) {
					context.waitTicks(12);
					context.takeScreenshot("sniper_scope_" + k.id);
					System.out.println("[watcher-test] scope zoom: " + context.computeOnClient(c -> c.player.getFovMultiplier(true, 1F)));
					check(context.computeOnClient(c -> c.player.getFovMultiplier(true, 1F)) < 0.4F, "the scope does not zoom");
				}
				game.getServer().runOnServer(s -> {
					player(s).getItemCooldownManager().remove(com.doctornowhere.DoctorNowhereMod.id("fired_sniper"));
					com.doctornowhere.item.GunItem.trigger(player(s));
				});
				context.waitTicks(4);
			}
			check(game.getServer().computeOnServer(s -> HorrorDirector.get().watchers().isEmpty() || HorrorDirector.get().watchers().get(0).isVanishing()), k.id + " should be gone after " + need + " sniper shots");
			System.out.println("[watcher-test] sniper: " + k.id + " in " + need);
			game.getServer().runOnServer(s -> {
				player(s).getInventory().clear();
				HorrorDirector.get().stopAll();
			});
			context.waitTicks(20);
		}
		context.getInput().releaseKey(o -> o.useKey);
		context.waitTicks(5);
	}

	/** Builds each new structure on purpose, looks at it, and calls in a raid. */
	private static void world(ClientGameTestContext context, TestSingleplayerContext game) {
		commands(game, "time set noon", "gamemode creative");
		String[] what = {"camp", "village", "city", "outpost"};
		int[] yaw = {0, 90, 180, 270};
		for (int i = 0; i < what.length; i++) {
			if (what[i].equals("outpost")) {
				game.getServer().runOnServer(s -> check(!player(s).getEntityWorld().getEntitiesByClass(com.doctornowhere.entity.GuardEntity.class, player(s).getBoundingBox().expand(60), e -> true).isEmpty(), "the camp has no guards"));
				commands(game, "tp @s ~-160 ~ ~ 0 0");
				context.waitTicks(40);
			}
			commands(game, "tp @s ~ ~ ~ " + yaw[i] + " 15", "dn build " + what[i]);
			context.waitTicks(50);
			game.getClientWorld().waitForChunksRender(6000);
			context.takeScreenshot("built_" + what[i]);
		}
		game.getServer().runOnServer(s -> {
			ServerPlayerEntity p = player(s);
			var survivors = p.getEntityWorld().getEntitiesByClass(com.doctornowhere.entity.SurvivorEntity.class, p.getBoundingBox().expand(60), e -> true);
			check(!survivors.isEmpty(), "the camp has nobody in it");
			check(survivors.get(0).getOffers().stream().anyMatch(o -> o.getSellItem().isOf(com.doctornowhere.item.ModItems.PISTOL)), "survivors should sell pistols");
			int came = com.doctornowhere.world.Factions.raid(p, com.doctornowhere.world.Factions.Side.FORSAKEN);
			System.out.println("[watcher-test] raiders: " + came);
			check(came > 0, "no Forsaken came to the raid");
		});
		context.waitTicks(80);
		context.takeScreenshot("raid");
		game.getServer().runOnServer(s -> {
			ServerPlayerEntity p = player(s);
			check(!p.getEntityWorld().getEntitiesByClass(com.doctornowhere.entity.ForsakenEntity.class, p.getBoundingBox().expand(80), e -> e.isAlive()).isEmpty(), "the raiders vanished");
		});
		commands(game, "kill @e[type=doctor_nowhere:forsaken]", "kill @e[type=doctor_nowhere:collector]");
		context.waitTicks(20);
		// People, face on.
		commands(game, "tp @s ~200 ~ ~ 0 5", "summon doctor_nowhere:survivor ~-1.6 ~ ~3 {NoAI:1b,Rotation:[180f,0f]}", "summon doctor_nowhere:survivor_guard ~ ~ ~3 {NoAI:1b,Rotation:[180f,0f]}", "summon doctor_nowhere:collector ~1.6 ~ ~3 {NoAI:1b,Rotation:[180f,0f]}");
		context.waitTicks(40);
		context.takeScreenshot("people");
		commands(game, "kill @e[type=doctor_nowhere:survivor]", "kill @e[type=doctor_nowhere:survivor_guard]", "kill @e[type=doctor_nowhere:collector]");
		context.waitTicks(30);
		// A Collector shoots a player who stands still in the open.
		commands(game, "gamemode survival", "effect clear @s", "difficulty normal");
		game.getServer().runOnServer(s -> player(s).setHealth(20));
		commands(game, "summon doctor_nowhere:collector ~ ~ ~10");
		float least = 20;
		for (int i = 0; i < 24 && least >= 20; i++) {
			context.waitTicks(20);
			if (i == 1) context.takeScreenshot("collector_aims");
			least = game.getServer().computeOnServer(s -> player(s).getHealth());
		}
		System.out.println("[watcher-test] health after a collector: " + least);
		check(least < 20, "a Collector never hit a player standing in the open");
		commands(game, "gamemode creative", "kill @e[type=doctor_nowhere:collector]", "kill @e[type=doctor_nowhere:forsaken]", "kill @e[type=doctor_nowhere:survivor_guard]", "kill @e[type=doctor_nowhere:survivor]");
		context.waitTicks(20);
	}

	/** A creature that kills you holds on for a moment, and lets go if it is driven off first. */
	private static void kills(ClientGameTestContext context, TestSingleplayerContext game) {
		commands(game, "gamemode survival", "effect clear @s", "tp @s ~ ~ ~ 0 0");
		boolean dreams = DnConfig.get().dream.enabled;
		DnConfig.get().dream.enabled = false;
		// rescued
		game.getServer().runOnServer(s -> {
			ServerPlayerEntity p = player(s);
			p.setHealth(20);
			WatcherEntity w = HorrorDirector.get().spawn(p, Creature.THE_TENANT, new Vec3d(p.getX(), p.getY(), p.getZ() + 2), WatcherEntity.Mode.WATCH, 2000, false);
			w.hold();
			p.damage(com.doctornowhere.util.Mc.world(p), w.getDamageSources().mobAttack(w), 500F);
			check(p.isAlive() && com.doctornowhere.event.Finishers.isFinishing(p), "a creature's kill should be held for its animation");
		});
		context.waitTicks(10);
		context.takeScreenshot("kill_stab");
		game.getServer().runOnServer(s -> HorrorDirector.get().stopAll());
		context.waitTicks(8);
		game.getServer().runOnServer(s -> check(player(s).isAlive() && !com.doctornowhere.event.Finishers.isFinishing(player(s)), "driving it off in time should save you"));
		context.waitTicks(30);
		// not rescued
		game.getServer().runOnServer(s -> {
			ServerPlayerEntity p = player(s);
			p.setHealth(20);
			WatcherEntity w = HorrorDirector.get().spawn(p, Creature.THE_MAW, new Vec3d(p.getX(), p.getY(), p.getZ() + 2), WatcherEntity.Mode.WATCH, 2000, false);
			w.hold();
			p.damage(com.doctornowhere.util.Mc.world(p), w.getDamageSources().mobAttack(w), 500F);
		});
		context.waitTicks(22);
		context.takeScreenshot("kill_eat");
		context.waitTicks(50);
		game.getServer().runOnServer(s -> check(!player(s).isAlive(), "after the animation the player should be dead"));
		context.runOnClient(c -> c.player.requestRespawn());
		context.waitTicks(60);
		game.getServer().runOnServer(s -> {
			HorrorDirector.get().stopAll();
			check(player(s).isAlive(), "did not respawn");
		});
		DnConfig.get().dream.enabled = dreams;
		commands(game, "gamemode creative");
		context.waitTicks(20);
	}

	/** A second player, as the game sees one: joins, is there for the shared scares, and walks through the rifts. */
	private static void together(ClientGameTestContext context, TestSingleplayerContext game) {
		commands(game, "gamemode creative", "tp @s ~600 ~ ~ 0 0", "time set midnight");
		context.waitTicks(60);
		java.util.UUID id = java.util.UUID.nameUUIDFromBytes("second".getBytes(java.nio.charset.StandardCharsets.UTF_8));
		game.getServer().runOnServer(s -> {
			com.mojang.authlib.GameProfile profile = new com.mojang.authlib.GameProfile(id, "SecondPlayer");
			net.minecraft.server.network.ConnectedClientData data = net.minecraft.server.network.ConnectedClientData.createDefault(profile, false);
			ServerPlayerEntity f = new ServerPlayerEntity(s, s.getOverworld(), profile, data.syncedOptions());
			net.minecraft.network.ClientConnection line = new net.minecraft.network.ClientConnection(net.minecraft.network.NetworkSide.SERVERBOUND);
			new io.netty.channel.embedded.EmbeddedChannel(line);
			s.getPlayerManager().onPlayerConnect(line, f, data);
			ServerPlayerEntity p = player(s);
			f.refreshPositionAndAngles(p.getX(), p.getY(), p.getZ() + 8, 0, 0);
			check(s.getPlayerManager().getPlayerList().size() == 2, "the second player did not join");
			HorrorDirector.get().data(p).corruption = 60;
			HorrorDirector.get().data(f).corruption = 60;
		});
		context.waitTicks(20);
		// The events that need company.
		for (String e : HorrorEvents.GROUP) {
			boolean ok = game.getServer().computeOnServer(s -> {
				HorrorDirector.get().data(player(s)).chain = null;
				return HorrorDirector.get().run(player(s), HorrorEvents.ALL.get(e));
			});
			System.out.println("[watcher-test] with a friend, " + e + ": " + ok);
			if (e.equals("headcount")) check(ok, "headcount should run with two players");
			context.waitTicks(20);
			game.getServer().runOnServer(s -> HorrorDirector.get().stopAll());
			context.waitTicks(20);
		}
		// One dies and goes under; the other walks in after them.
		Vec3d here = game.getServer().computeOnServer(s -> com.doctornowhere.util.Mc.pos(player(s)));
		game.getServer().runOnServer(s -> {
			ServerPlayerEntity p = player(s), f = s.getPlayerManager().getPlayer(id);
			BlockPos b = p.getBlockPos();
			f.refreshPositionAndAngles(b.getX() + 20.5, b.getY(), b.getZ() + 0.5, 0, 0);
			check(DreamWorld.enter(p, DreamWorld.ELSEWHERE, "minecraft:overworld", here), "could not enter");
			HorrorDirector.get().rifts().follow(s.getOverworld(), b, p);
			check(HorrorDirector.get().rifts().hasTrail(p.getUuid()), "no way in was left behind");
			f.refreshPositionAndAngles(b.getX() + 0.5, b.getY(), b.getZ() + 0.5, 0, 0);
		});
		context.waitTicks(30);
		game.getServer().runOnServer(s -> {
			ServerPlayerEntity p = player(s), f = s.getPlayerManager().getPlayer(id);
			check(f.getEntityWorld() == p.getEntityWorld() && DreamWorld.isIn(f), "a friend could not follow into the dream");
			DreamWorld.wake(p, null);
			DreamWorld.wake(f, null);
		});
		context.waitTicks(40);
		// Both step into the same rift at the same moment.
		game.getServer().runOnServer(s -> {
			ServerPlayerEntity p = player(s), f = s.getPlayerManager().getPlayer(id);
			check(!DreamWorld.isIn(p) && !DreamWorld.isIn(f), "both should be awake");
			HorrorDirector.get().data(p).chain = null;
			check(HorrorDirector.get().run(p, HorrorEvents.ALL.get("rift_opens")), "no rift opened");
			BlockPos r = HorrorDirector.get().rifts().of(p.getUuid());
			f.refreshPositionAndAngles(r.getX() + 0.5, r.getY(), r.getZ() + 0.5, 0, 0);
			p.networkHandler.requestTeleport(r.getX() + 0.5, r.getY(), r.getZ() + 0.5, p.getYaw(), 0);
		});
		context.waitTicks(40);
		game.getServer().runOnServer(s -> {
			ServerPlayerEntity p = player(s), f = s.getPlayerManager().getPlayer(id);
			check(DreamWorld.isIn(p) && DreamWorld.isIn(f), "a rift should take both of them: " + DreamWorld.isIn(p) + " " + DreamWorld.isIn(f));
			DreamWorld.wake(p, null);
			DreamWorld.wake(f, null);
			HorrorDirector.get().stopAll();
			s.getPlayerManager().remove(f);
			System.out.println("[watcher-test] two players: followed, shared a rift, and woke up");
		});
		context.waitTicks(40);
	}

	/** Hunting creatures must reach a survival player who is standing still, hurt them, and then leave. */
	private static void hunted(ClientGameTestContext context, TestSingleplayerContext game) {
		commands(game, "effect clear @s", "tp @s ~40 ~ ~ 180 0", "gamemode survival");
		context.waitTicks(40);
		for (Creature k : new Creature[]{Creature.HOLLOW_SWARM, Creature.THE_MAW, Creature.THE_CHOIR, Creature.THE_TENANT}) {
			game.getServer().runOnServer(s -> {
				ServerPlayerEntity p = player(s);
				p.setHealth(20);
				check(HorrorDirector.get().spawn(p, k, new Vec3d(p.getX(), p.getY(), p.getZ() + 9), WatcherEntity.Mode.HUNT, 900, true) != null, k.id + " did not spawn");
			});
			// they hit hard enough to kill in two or three blows, so stop at the first
			float hp = 20;
			for (int i = 0; i < 40 && hp >= 20; i++) {
				context.waitTicks(10);
				hp = game.getServer().computeOnServer(s -> player(s).isAlive() ? player(s).getHealth() : 0F);
			}
			System.out.println("[watcher-test] health after " + k.id + ": " + hp);
			check(hp < 20 && hp > 0, k.id + (hp <= 0 ? " killed with one blow" : " never landed a hit"));
			game.getServer().runOnServer(s -> {
				HorrorDirector.get().stopAll();
				player(s).clearStatusEffects();
				player(s).setHealth(20);
			});
			context.waitTicks(30);
		}
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		if (String.valueOf(System.getenv("WATCHER_ONLY")).startsWith("campaign") || String.valueOf(System.getenv("WATCHER_ONLY")).matches("(guns|bench|real|doll).*") || String.valueOf(System.getenv("WATCHER_ONLY")).startsWith("war") || String.valueOf(System.getenv("WATCHER_ONLY")).startsWith("soak") || String.valueOf(System.getenv("WATCHER_ONLY")).startsWith("beast") || String.valueOf(System.getenv("WATCHER_ONLY")).startsWith("siege") || String.valueOf(System.getenv("WATCHER_ONLY")).startsWith("mission") || String.valueOf(System.getenv("WATCHER_ONLY")).matches("(rail|prison|sea|story).*") || "look".equals(System.getenv("WATCHER_ONLY"))) return;
		TestWorldSave save;
		// The war has a test of its own.
		DnConfig.get().war.enabled = false;
		DnConfig.get().survival.opening = false;
		DnConfig.get().survival.injuries = false;
		DnConfig.get().graphics.chosen = true;
		DnConfig.get().structures.towns = false;
		// Keep the test world predictable: structures and raids are tried on purpose further down.
		DnConfig.get().structures.cities = false;
		DnConfig.get().structures.survivorCamps = false;
		DnConfig.get().structures.collectorOutposts = false;
		DnConfig.get().structures.abandonedVillages = false;
		DnConfig.get().factions.enabled = false;
		try (TestSingleplayerContext game = context.worldBuilder().create()) {
			save = game.getWorldSave();
			game.getServer().runOnServer(s -> {
				System.out.println("[watcher-test] world lifecycle: " + s.getSaveProperties().getLifecycle());
				check(s.getSaveProperties().getLifecycle() == com.mojang.serialization.Lifecycle.stable(), "the world would show an experimental warning");
			});
			game.getServer().runCommand("time set noon");
			game.getServer().runCommand("gamerule advance_time false");
			game.getServer().runCommand("weather clear");
			game.getClientWorld().waitForChunksRender(6000);
			game.getServer().runOnServer(s -> HorrorDirector.get().data(player(s)).corruption = 100);
			game.getServer().runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 0");
			context.waitTicks(10);

			for (Creature k : Creature.values()) {
				double away = k == Creature.SKYBOUND ? 7.5 : k.height > 3 ? 3.6 : k.height < 2 ? 3 : 2.8;
				game.getServer().runOnServer(s -> {
					ServerPlayerEntity p = player(s);
					Vec3d at = new Vec3d(p.getX(), p.getY(), p.getZ() + away);
					WatcherEntity w = HorrorDirector.get().spawn(p, k, at, WatcherEntity.Mode.WATCH, 2000, false);
					check(w != null, k.id + " did not spawn");
					w.setAiDisabled(true);
					w.hold();
				});
				context.waitTicks(26);
				context.takeScreenshot("creature_" + k.id);
				game.getServer().runOnServer(s -> {
					WatcherEntity w = HorrorDirector.get().watchers().get(0);
					com.doctornowhere.entity.Voices.speak(w, player(s), "idle1");
					check(k == Creature.THE_QUIET || w.isSpeaking(), k.id + " did not speak");
				});
				context.waitTicks(9);
				context.takeScreenshot("speaking_" + k.id);
				game.getServer().runOnServer(s -> HorrorDirector.get().stop(player(s)));
				context.waitTicks(8);
				if (k == Creature.PALE_WITNESS) context.takeScreenshot("creature_vanishing");
				context.waitTicks(20);
				game.getServer().runOnServer(s -> check(HorrorDirector.get().watchers().isEmpty(), k.id + " did not leave after stop"));
			}

			// Typing near a creature gets an answer.
			game.getServer().runOnServer(s -> {
				ServerPlayerEntity p = player(s);
				WatcherEntity w = HorrorDirector.get().spawn(p, Creature.THE_TENANT, new Vec3d(p.getX(), p.getY(), p.getZ() + 9), WatcherEntity.Mode.WATCH, 2000, false);
				w.setAiDisabled(true);
				w.hold();
			});
			context.waitTicks(10);
			context.runOnClient(c -> c.player.networkHandler.sendChatMessage("who are you?"));
			context.waitTicks(40);
			game.getServer().runOnServer(s -> check(HorrorDirector.get().watchers().get(0).isSpeaking(), "no answer to chat"));
			context.takeScreenshot("answers_chat");
			game.getServer().runOnServer(s -> HorrorDirector.get().stop(player(s)));
			context.waitTicks(30);

			// Hitting one hurts it and makes it angry; it takes several hits to be rid of it.
			net.minecraft.world.GameMode mode = game.getServer().computeOnServer(s -> player(s).interactionManager.getGameMode());
			game.getServer().runOnServer(s -> {
				ServerPlayerEntity p = player(s);
				p.changeGameMode(net.minecraft.world.GameMode.SURVIVAL);
				WatcherEntity w = HorrorDirector.get().spawn(p, Creature.THE_TENANT, new Vec3d(p.getX(), p.getY(), p.getZ() + 3), WatcherEntity.Mode.WATCH, 2000, false);
				check(w.damage(p.getEntityWorld() instanceof net.minecraft.server.world.ServerWorld sw ? sw : null, p.getDamageSources().playerAttack(p), 7), "hitting it did nothing");
				check(w.isAlive() && !w.isVanishing() && w.getHealth() < w.getMaxHealth(), "one hit should hurt it, not end it");
				check(w.mode() == WatcherEntity.Mode.HUNT, "being hit should make it come for you");
				w.hold();
			});
			int swings = 0;
			while (swings++ < 40 && !game.getServer().computeOnServer(s -> HorrorDirector.get().watchers().get(0).isVanishing())) {
				context.waitTicks(12);
				game.getServer().runOnServer(s -> {
					ServerPlayerEntity p = player(s);
					HorrorDirector.get().watchers().get(0).damage((net.minecraft.server.world.ServerWorld) p.getEntityWorld(), p.getDamageSources().playerAttack(p), 7);
				});
			}
			System.out.println("[watcher-test] the tenant took " + swings + " hits");
			check(swings > 12 && swings <= 40, "it should take a long fight with a sword, and then be gone");
			guns(context, game);
			game.getServer().runOnServer(s -> player(s).changeGameMode(mode));
			context.waitTicks(30);
			// The world must be byte-for-byte what it was, whatever the player was shown.
			game.getServer().runOnServer(s -> {
				ServerPlayerEntity p = player(s);
				BlockPos torch = p.getBlockPos().add(2, 0, 2);
				p.getEntityWorld().setBlockState(torch, Blocks.TORCH.getDefaultState(), 3);
				HorrorDirector.get().data(p).chain = null;
				check(HorrorDirector.get().run(p, HorrorEvents.ALL.get("torches_out")), "torches_out did not run");
			});
			context.waitTicks(20);
			game.getServer().runOnServer(s -> {
				ServerPlayerEntity p = player(s);
				check(p.getEntityWorld().getBlockState(p.getBlockPos().add(2, 0, 2)).isOf(Blocks.TORCH), "an illusion changed the real world");
				check(HorrorDirector.get().illusions().count(p.getUuid()) > 0, "no illusion was shown");
			});
			check(context.computeOnClient(c -> c.world.getBlockState(c.player.getBlockPos().add(2, 0, 2)).isAir()), "the player should see the torch missing");
			game.getServer().runOnServer(s -> HorrorDirector.get().stop(player(s)));
			context.waitTicks(5);
			check(context.computeOnClient(c -> c.world.getBlockState(c.player.getBlockPos().add(2, 0, 2)).isOf(Blocks.TORCH)), "the torch should be back");

			// Run every event once. Returning false is fine (wrong surroundings); throwing is not, and is logged as "failed".
			List<String> ran = new ArrayList<>();
			for (String id : List.copyOf(HorrorEvents.ALL.keySet())) {
				game.getServer().runOnServer(s -> {
					if (HorrorDirector.get().run(player(s), HorrorEvents.ALL.get(id))) ran.add(id);
				});
				context.waitTicks(2);
			}
			System.out.println("[watcher-test] events that ran here: " + ran.size() + "/" + HorrorEvents.ALL.size() + " " + ran);
			context.waitTicks(60);
			game.getServer().runOnServer(s -> HorrorDirector.get().stopAll());
			context.waitTicks(30);
			stage(context, game, ran);
			List<String> never = new ArrayList<>(HorrorEvents.ALL.keySet());
			never.removeAll(ran);
			never.removeAll(HorrorEvents.GROUP); // need a second player
			System.out.println("[watcher-test] never ran: " + never);
			check(never.isEmpty(), "events that never managed to run: " + never);
			hunted(context, game);
			rift(context, game, ran);
			dream(context, game);
			world(context, game);
			kills(context, game);
			together(context, game);

			context.runOnClient(c -> ScreenEffects.start("static", 100));
			context.waitTicks(20);
			context.takeScreenshot("effect_static");
			context.runOnClient(c -> {
				ScreenEffects.clear();
				DnConfig.get().accessibility.disableVisualDistortion = true;
				ScreenEffects.start("static", 100);
				check(!ScreenEffects.isActive("static"), "accessibility setting ignored");
				DnConfig.get().accessibility.disableVisualDistortion = false;
			});
			for (String f : new String[]{"pale_witness", "the_maw", "the_choir", "the_tenant"}) {
				context.runOnClient(c -> ScreenEffects.start("scare_" + f, 18));
				context.waitTicks(6);
				context.takeScreenshot("scare_" + f);
				context.waitTicks(16);
			}
			desktop(context);
			context.setScreen(() -> new DnConfigScreen(null));
			context.waitTicks(3);
			context.takeScreenshot("config_screen");
			// Every page, by number, then all the way round with the buttons people actually press.
			int pages = context.computeOnClient(c -> ((DnConfigScreen) c.currentScreen).pageCount());
			for (int i = 0; i < pages; i++) {
				int n = i;
				context.runOnClient(c -> ((DnConfigScreen) c.currentScreen).open(n));
				context.waitTicks(3);
				String title = context.computeOnClient(c -> ((DnConfigScreen) c.currentScreen).heading());
				check(!title.isBlank(), "settings page " + n + " has no title");
				if (i >= pages - 2) context.takeScreenshot("config_page_" + n);
			}
			context.runOnClient(c -> ((DnConfigScreen) c.currentScreen).open(0));
			context.waitTicks(3);
			for (String arrow : new String[]{"<", ">"}) {
				for (int i = 0; i <= pages; i++) {
					context.clickScreenButton(arrow);
					context.waitTicks(2);
				}
			}
			// and every setting on every page, clicked once and put back
			context.runOnClient(c -> DnConfig.save());
			for (int i = 0; i < pages; i++) {
				int n = i;
				context.runOnClient(c -> ((DnConfigScreen) c.currentScreen).open(n));
				int buttons = context.computeOnClient(c -> c.currentScreen.children().size()) - 3;
				for (int b = 0; b < buttons; b++) {
					int k = b;
					String label = context.computeOnClient(c -> ((net.minecraft.client.gui.widget.ButtonWidget) c.currentScreen.children().get(k)).getMessage().getString());
					context.clickScreenButton(label);
					context.waitTicks(1);
				}
			}
			System.out.println("[watcher-test] settings pages: " + pages);
			context.runOnClient(c -> DnConfig.load());
			context.setScreen(() -> null);
			for (String cmd : new String[]{"dn status", "dn reload"}) game.getServer().runCommand(cmd);
			game.getServer().runOnServer(s -> HorrorDirector.get().data(player(s)).corruption = 37);
		}
		try (TestSingleplayerContext game = save.open()) {
			game.getClientWorld().waitForChunksRender(6000);
			game.getServer().runOnServer(s -> {
				double c = HorrorDirector.get().data(player(s)).corruption;
				check(c >= 37 && c < 39, "corruption was not saved: " + c);
			});
		}
		try (TestDedicatedServerContext server = context.worldBuilder().createServer(); TestServerConnection connection = server.connect()) {
			connection.getClientWorld().waitForChunksRender(6000);
			server.runOnServer(s -> {
				ServerPlayerEntity p = player(s);
				check(HorrorDirector.get().run(p, HorrorEvents.ALL.get("strange_message")), "event on dedicated server");
				check(HorrorDirector.get().spawn(p, Creature.THE_REMNANT, new Vec3d(p.getX(), p.getY(), p.getZ() + 8), WatcherEntity.Mode.WATCH, 400, false) != null, "spawn on dedicated server");
			});
			context.waitTicks(40);
			context.takeScreenshot("dedicated_server");
		}
	}
}
