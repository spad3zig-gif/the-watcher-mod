package com.watcherrelations.test;

import com.doctornowhere.client.screen.LobbyScreen;
import com.doctornowhere.client.screen.SceneScreen;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.CollectorEntity;
import com.doctornowhere.entity.ModEntities;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import com.watcherrelations.Relations;
import com.watcherrelations.RelationsMenu;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.command.permission.PermissionPredicate;
import net.minecraft.entity.SpawnReason;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.Vec3d;

import java.util.function.Consumer;
import java.util.function.Function;

/** Beside the released Watcher, in a real world: every relation, by command and by menu, and what the soldiers make of it. */
@SuppressWarnings("UnstableApiUsage")
public class RelationsTests implements FabricClientGameTest {
	private ClientGameTestContext context;
	private TestSingleplayerContext game;

	private static void check(boolean ok, String what) {
		if (!ok) throw new AssertionError(what);
		System.out.println("[relations-test] ok: " + what);
	}

	/** The one at the keyboard; the friend comes second. */
	private static ServerPlayerEntity me(MinecraftServer s) {
		return s.getPlayerManager().getPlayerList().get(0);
	}

	private static ServerPlayerEntity friend(MinecraftServer s) {
		return s.getPlayerManager().getPlayer("Friend");
	}

	private void server(Consumer<MinecraftServer> what) {
		game.getServer().runOnServer(what::accept);
	}

	private <T> T ask(Function<MinecraftServer, T> what) {
		return game.getServer().computeOnServer(what::apply);
	}

	private void run(String c) {
		game.getServer().runCommand(c);
		context.waitTicks(2);
	}

	private boolean shot(Faction f, boolean friend) {
		return ask(s -> {
			ServerPlayerEntity p = friend ? friend(s) : me(s);
			SoldierEntity e = SoldierEntity.spawn(p.getEntityWorld(), new Vec3d(p.getX() + 8, p.getY(), p.getZ()), f, SoldierEntity.Role.MILITIA, -1);
			boolean b = War.angry(e, p);
			e.discard();
			return b;
		});
	}

	private void click(int slot, SlotActionType how, int button) {
		context.runOnClient(c -> c.interactionManager.clickSlot(((HandledScreen<?>) c.currentScreen).getScreenHandler().syncId, slot, button, how, c.player));
		context.waitTicks(6);
	}

	@Override
	public void runTest(ClientGameTestContext c0) {
		context = c0;
		context.runOnClient(c -> {
			DnConfig.get().graphics.apply("medium");
			DnConfig.get().progression.enableRandomEvents = false;
			DnConfig.get().factions.enabled = false;
			c.options.getViewDistance().setValue(5);
		});
		TestWorldSave save;
		String id;
		try (TestSingleplayerContext g = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(w -> {
			w.setSeed("4242");
			w.setCheatsEnabled(true);
		}).create()) {
			game = g;
			save = g.getWorldSave();
			for (int i = 0; i < 80 && !context.computeOnClient(c -> c.currentScreen instanceof LobbyScreen); i++) context.waitTicks(5);
			server(s -> com.doctornowhere.survival.Opening.act(me(s), "start"));
			context.waitTicks(40);
			context.runOnClient(c -> {
				SceneScreen.stop();
				c.setScreen(null);
			});
			context.waitTicks(100);
			context.runOnClient(c -> {
				SceneScreen.stop();
				c.setScreen(null);
			});
			run("difficulty normal");
			run("gamerule send_command_feedback false");
			server(s -> {
				var profile = new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes("Friend".getBytes(java.nio.charset.StandardCharsets.UTF_8)), "Friend");
				var data = net.minecraft.server.network.ConnectedClientData.createDefault(profile, false);
				ServerPlayerEntity f = new ServerPlayerEntity(s, s.getOverworld(), profile, data.syncedOptions());
				var line = new net.minecraft.network.ClientConnection(net.minecraft.network.NetworkSide.SERVERBOUND);
				new io.netty.channel.embedded.EmbeddedChannel(line);
				s.getPlayerManager().onPlayerConnect(line, f, data);
			});
			context.waitTicks(40);
			String me = ask(s -> me(s).getGameProfile().name());
			check(ask(s -> War.get() != null && friend(s) != null), "two players in a world with a war");
			server(s -> War.get().save.truceDay = -9);

			// by command
			check(!shot(Faction.FREE_CAMPS, false) && shot(Faction.COLLECTORS, false), "before anything: camps let you in, Collectors shoot");
			run("relations set " + me + " free_camps hostile");
			check(shot(Faction.FREE_CAMPS, false), "hostile: the camps shoot now");
			check(!shot(Faction.FREE_CAMPS, true), "but only at the one player");
			run("relations set " + me + " free_camps neutral");
			check(!shot(Faction.FREE_CAMPS, false), "neutral: they stop");
			run("relations set " + me + " collectors friendly");
			check(!shot(Faction.COLLECTORS, false) && shot(Faction.COLLECTORS, true), "friendly: even the Collectors let that player by, and still shoot the other one");
			server(s -> War.get().outrage(me(s), Faction.COLLECTORS, 600));
			check(shot(Faction.COLLECTORS, false), "friendly ends when they do something bad");
			run("relations forgive " + me + " collectors");
			check(!shot(Faction.COLLECTORS, false), "forgive calls it off");
			run("relations set " + me + " forsaken ally");
			server(s -> War.get().outrage(me(s), Faction.FORSAKEN, 600));
			check(!shot(Faction.FORSAKEN, false), "ally: not even then");
			run("relations set " + me + " lantern_guard enemy");
			run("relations points " + me + " lantern_guard set 100");
			check(shot(Faction.LANTERN_GUARD, false), "enemy: whatever the points say");
			run("relations join " + me + " salt_republic");
			check(ask(s -> "salt_republic".equals(War.get().person(me(s)).faction) && War.get().person(friend(s)).faction == null), "join");
			check(shot(Faction.LANTERN_GUARD, false), "joining somebody else changes nothing about the enemy");
			run("relations points " + me + " pale_road add 40");
			check(ask(s -> Relations.standing(me(s), Faction.PALE_ROAD)) == 40, "points add");
			run("relations set " + me + " salt_republic enemy");
			check(shot(Faction.SALT_REPUBLIC, false) && ask(s -> War.get().person(me(s)).faction == null), "an enemy cannot stay a member");
			run("relations set @a glass_eye enemy");
			check(shot(Faction.GLASS_EYE, false) && shot(Faction.GLASS_EYE, true), "@a does everybody");
			check(ask(s -> {
				var node = s.getCommandManager().getDispatcher().getRoot().getChild("relations");
				return node.canUse(me(s).getCommandSource()) && !node.canUse(me(s).getCommandSource().withPermissions(PermissionPredicate.NONE));
			}), "only for admins");
			run("relations set " + me + " nobody_at_all ally");
			run("relations set " + me + " free_camps lovely");
			run("relations view " + me);

			// raiders, who are not soldiers
			server(s -> {
				ServerPlayerEntity p = me(s);
				p.changeGameMode(net.minecraft.world.GameMode.SURVIVAL);
				p.setHealth(20);
				com.doctornowhere.survival.Survival.safeFor(p, 0);
				CollectorEntity e = ModEntities.COLLECTOR.create(p.getEntityWorld(), SpawnReason.EVENT);
				e.refreshPositionAndAngles(p.getX() + 5, p.getY(), p.getZ(), 90, 0);
				p.getEntityWorld().spawnEntity(e);
				e.setTarget(p);
				check(e.getTarget() == null, "a raider cannot even be pointed at a friend");
			});
			context.waitTicks(80);
			server(s -> {
				ServerPlayerEntity p = me(s);
				for (CollectorEntity e : p.getEntityWorld().getEntitiesByClass(CollectorEntity.class, p.getBoundingBox().expand(40), e -> true)) {
					check(e.getTarget() != p, "four seconds later it still has nothing against them");
					Relations.set(p, Faction.COLLECTORS, Relations.Level.ENEMY);
					e.setTarget(p);
					check(e.getTarget() == p, "and as an enemy it does");
					e.discard();
				}
				p.changeGameMode(net.minecraft.world.GameMode.CREATIVE);
				p.getInventory().clear();
			});
			run("relations reset " + me);
			check(ask(s -> War.get().person(me(s)).standing.isEmpty()) && !shot(Faction.LANTERN_GUARD, false) && shot(Faction.COLLECTORS, false), "reset: a stranger again");

			// the menu
			run("time set noon");
			context.runOnClient(c -> c.player.networkHandler.sendChatCommand("relations"));
			for (int i = 0; i < 20 && !context.computeOnClient(c -> c.currentScreen instanceof HandledScreen<?>); i++) context.waitTicks(5);
			check(context.computeOnClient(c -> c.currentScreen instanceof HandledScreen<?>), "the menu opens");
			context.waitTicks(20);
			context.takeScreenshot("rel_players");
			click(0, SlotActionType.PICKUP, 0);
			context.takeScreenshot("rel_factions");
			click(11, SlotActionType.PICKUP, 0);
			context.takeScreenshot("rel_one");
			click(20, SlotActionType.PICKUP, 0);
			check(!shot(Faction.COLLECTORS, false), "the ally button");
			context.runOnClient(c -> {
			});
			context.getInput().setCursorPos(400, 70);
			context.waitTicks(5);
			context.takeScreenshot("rel_one_ally");
			click(24, SlotActionType.PICKUP, 0);
			check(ask(s -> Relations.now(me(s), Faction.COLLECTORS)).equals("Enemy, always"), "the enemy button");
			click(29, SlotActionType.PICKUP, 0);
			click(33, SlotActionType.PICKUP, 0);
			click(33, SlotActionType.PICKUP, 0);
			check(ask(s -> Relations.standing(me(s), Faction.COLLECTORS)) == -50, "the points buttons");
			click(39, SlotActionType.PICKUP, 0);
			check(ask(s -> Relations.member(me(s), Faction.COLLECTORS)), "the join button");
			context.takeScreenshot("rel_one_member");
			click(39, SlotActionType.PICKUP, 0);
			check(!ask(s -> Relations.member(me(s), Faction.COLLECTORS)), "and out again");
			// nothing may be carried off
			click(20, SlotActionType.QUICK_MOVE, 0);
			click(21, SlotActionType.SWAP, 0);
			click(22, SlotActionType.THROW, 0);
			click(23, SlotActionType.CLONE, 2);
			click(4, SlotActionType.PICKUP, 0);
			click(-999, SlotActionType.PICKUP, 0);
			check(ask(s -> me(s).getInventory().isEmpty() && me(s).currentScreenHandler.getCursorStack().isEmpty()), "nothing can be taken out of the menu");
			server(s -> me(s).getInventory().insertStack(new ItemStack(Items.APPLE, 3)));
			context.waitTicks(4);
			for (int i = 54; i < 90; i++) click(i, SlotActionType.QUICK_MOVE, 0);
			check(ask(s -> me(s).getInventory().count(Items.APPLE)) == 3, "and nothing of theirs is lost in it");
			click(45, SlotActionType.PICKUP, 0);
			click(47, SlotActionType.PICKUP, 0);
			check(ask(s -> java.util.Arrays.stream(Faction.ALL).allMatch(f -> Relations.now(me(s), f).equals("Ally, always"))), "every faction at once");
			context.takeScreenshot("rel_factions_ally");
			click(53, SlotActionType.PICKUP, 0);
			context.waitTicks(4);
			click(45, SlotActionType.PICKUP, 0);
			context.takeScreenshot("rel_players_again");
			context.runOnClient(c -> c.player.closeHandledScreen());
			context.waitTicks(5);
			server(s -> RelationsMenu.open(me(s), com.watcherrelations.Who.of(friend(s))));
			context.waitTicks(10);
			server(s -> s.getPlayerManager().remove(friend(s)));
			click(11, SlotActionType.PICKUP, 0);
			context.takeScreenshot("rel_friend_left");
			click(24, SlotActionType.PICKUP, 0);
			check(ask(s -> me(s).currentScreenHandler instanceof RelationsMenu), "somebody leaving does not break it");
			check(ask(s -> Relations.now(com.watcherrelations.Who.byName("Friend"), Faction.COLLECTORS)).equals("Enemy, always"), "and they can still be changed");
			context.runOnClient(c -> c.player.closeHandledScreen());

			run("relations set " + me + " hearthless ally");
			run("relations points " + me + " alder_rangers set 77");
			context.waitTicks(5);
		}
		try (TestSingleplayerContext g = save.open()) {
			game = g;
			context.waitTicks(40);
			check(!shot(Faction.HEARTHLESS, false) && ask(s -> Relations.standing(me(s), Faction.ALDER_RANGERS)) == 77, "it is all still there after leaving and coming back");
			id = ask(s -> me(s).getUuidAsString());
		}
		try { // a file from before 1.2
			java.nio.file.Files.writeString(save.getSaveDirectory().resolve("watcher_relations.json"), "{\"" + id + "\":{\"glass_eye\":\"ENEMY\"}}");
		} catch (java.io.IOException e) {
			throw new AssertionError(e);
		}
		try (TestSingleplayerContext g = save.open()) {
			game = g;
			context.waitTicks(40);
			check(ask(s -> Relations.now(me(s), Faction.GLASS_EYE)).equals("Enemy, always") && !ask(s -> Relations.now(me(s), Faction.HEARTHLESS)).startsWith("Ally"), "a file from an older version is read");
			check(shot(Faction.GLASS_EYE, false), "and it counts");
		}
		System.out.println("[relations-test] relations passed");
	}
}
