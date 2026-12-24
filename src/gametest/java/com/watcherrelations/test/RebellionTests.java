package com.watcherrelations.test;

import com.doctornowhere.client.screen.LobbyScreen;
import com.doctornowhere.client.screen.SceneScreen;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Ballistics;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.watcherrelations.Rebellion;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.command.permission.PermissionPredicate;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.List;
import java.util.function.Function;

/** Beside the released Watcher: a town rising against whoever holds it, watched from start to finish, and settled out of sight. */
@SuppressWarnings("UnstableApiUsage")
public class RebellionTests implements FabricClientGameTest {
	private ClientGameTestContext context;
	private TestSingleplayerContext game;

	private static void say(String s) {
		System.out.println("[rebellion-test] " + s);
	}

	private static void check(boolean ok, String what) {
		if (!ok) throw new AssertionError(what);
		say("ok: " + what);
	}

	private static ServerPlayerEntity me(MinecraftServer s) {
		return s.getPlayerManager().getPlayerList().get(0);
	}

	private <T> T ask(Function<MinecraftServer, T> what) {
		return game.getServer().computeOnServer(what::apply);
	}

	private void type(String c) {
		context.runOnClient(m -> m.player.networkHandler.sendChatCommand(c));
		context.waitTicks(6);
	}

	private void clear() {
		context.runOnClient(c -> {
			SceneScreen.stop();
			c.setScreen(null);
		});
	}

	private static List<SoldierEntity> people(MinecraftServer q, WarMap.Site s, java.util.function.Predicate<SoldierEntity> who) {
		return ((ServerWorld) War.get().world).getEntitiesByClass(SoldierEntity.class, new Box(s.x() - 150, -64, s.z() - 150, s.x() + 150, 320, s.z() + 150), who);
	}

	private WarMap.Site go(String size) {
		type("dn war goto " + size);
		context.waitTicks(20);
		clear();
		WarMap.Site s = ask(q -> War.get().siteAt(me(q)));
		check(s != null, "a " + size + ": " + (s == null ? "" : s.name()));
		context.waitTicks(500); // they come out of the houses a few at a time
		return s;
	}

	private void look(Vec3d from, Vec3d at) {
		game.getServer().runOnServer(q -> {
			Vec3d d = at.subtract(from.add(0, 1.62, 0));
			me(q).getAbilities().flying = true;
			me(q).sendAbilitiesUpdate();
			me(q).networkHandler.requestTeleport(from.x, from.y, from.z, (float) Math.toDegrees(Math.atan2(-d.x, d.z)), (float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z))));
		});
		context.waitTicks(16);
	}

	@Override
	public void runTest(ClientGameTestContext c0) {
		context = c0;
		context.runOnClient(c -> {
			DnConfig.get().graphics.apply("medium");
			DnConfig.get().progression.enableRandomEvents = false;
			DnConfig.get().accessibility.noExtraDarkness = true;
			c.options.getViewDistance().setValue(7);
		});
		try (TestSingleplayerContext g = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(w -> {
			w.setSeed("4242");
			w.setCheatsEnabled(true);
		}).create()) {
			game = g;
			for (int i = 0; i < 80 && !context.computeOnClient(c -> c.currentScreen instanceof LobbyScreen); i++) context.waitTicks(5);
			game.getServer().runOnServer(s -> com.doctornowhere.survival.Opening.act(me(s), "start"));
			for (int i = 0; i < 2; i++) {
				context.waitTicks(i == 0 ? 40 : 100);
				clear();
			}
			type("gamemode creative");
			type("gamerule spawn_mobs false");
			type("gamerule advance_time false");
			type("time set 5000");
			game.getServer().runOnServer(s -> War.get().save.truceDay = -9);
			check(ask(s -> {
				var node = s.getCommandManager().getDispatcher().getRoot().getChild("rebellion");
				return node.canUse(me(s).getCommandSource()) && !node.canUse(me(s).getCommandSource().withPermissions(PermissionPredicate.NONE));
			}), "only for admins");

			// one of them from start to finish
			WarMap.Site s = go("city");
			Faction was = ask(q -> War.get().owner(s));
			int before = ask(q -> people(q, s, e -> e.site == s.id() && e.role().fights).size()), folk = ask(q -> people(q, s, e -> e.site == s.id() && e.role() == SoldierEntity.Role.CIVILIAN).size());
			type("rebellion");
			context.takeScreenshot("rebellion_menu");
			check(ask(q -> Rebellion.at(s.id())) == null, "looking at the menu starts nothing");
			type("rebellion start");
			check(ask(q -> Rebellion.at(s.id())) != null, "it starts where the player is");
			Faction by = ask(q -> Rebellion.at(s.id()).rebels);
			say(s.name() + ", " + was.title + " with " + before + " soldiers and " + folk + " residents; " + by.title + " behind it");
			double y = ask(q -> (double) War.get().map.height(War.get().world, s));
			final Vec3d square = new Vec3d(s.x() + 0.5, y, s.z() + 8.5);
			context.waitTicks(200);
			look(square.add(9, 7, 13), square);
			context.takeScreenshot("rebellion_square");
			check(ask(q -> War.get().owner(s)) == was && ask(q -> people(q, s, e -> e.faction() == by && e.role().fights && e.site == -1).isEmpty()), "for a while they only stand in the square");
			context.waitTicks(230);
			int[] n = ask(q -> Rebellion.at(s.id()).count());
			say("it breaks out: " + n[0] + " rebels and " + n[1] + " more to come, against " + n[2] + " and " + n[3]);
			check(n[0] >= 3 && n[2] > 0, "some of them have guns");
			context.takeScreenshot("rebellion_outbreak");
			int t = 0, most = n[2] + n[3];
			boolean fought = false;
			while (t < 20 * 60 * 13 && ask(q -> Rebellion.at(s.id())) != null) {
				context.waitTicks(100);
				t += 100;
				int[] k = this.<int[]>ask(q -> Rebellion.at(s.id()) == null ? new int[0] : Rebellion.at(s.id()).count());
				if (k.length == 0) break;
				most = Math.max(most, k[2] + k[3]);
				fought |= ask(q -> !people(q, s, e -> e.getTarget() instanceof SoldierEntity).isEmpty());
				if (t % 400 == 0) {
					say(t / 20 + " s: " + k[0] + " (and " + k[1] + ") against " + k[2] + " (and " + k[3] + "), " + String.format("%.1f", this.<Double>ask(q -> q.getAverageTickTime() * 1.0)) + " ms a tick");
					Vec3d at = this.<Vec3d>ask(q -> {
						List<SoldierEntity> l = people(q, s, e -> e.getTarget() != null);
						return l.isEmpty() ? square : Mc.pos(l.get(0));
					});
					look(at.add(7, 6, 9), at.add(0, 1, 0));
					context.takeScreenshot("rebellion_fight_" + t / 20);
				}
			}
			check(fought, "they shoot at each other");
			check(most <= n[2] + n[3] + 2, "the garrison gets nobody beyond the ones in the barracks");
			check(ask(q -> Rebellion.at(s.id())) == null, "it comes to an end by itself, after " + t / 20 + " s");
			Faction now = ask(q -> War.get().owner(s));
			check(now == was || now == by, "and " + now.title + " have the town");
			context.waitTicks(60);
			context.takeScreenshot("rebellion_after");
			clear();
			check(ask(q -> War.get().save.news.stream().anyMatch(x -> x.contains(s.name()))), "the dawn news will say so");

			// one that the admin decides, with somebody's help
			WarMap.Site v = go("village");
			Faction had = ask(q -> War.get().owner(v)), given = had == Faction.SALT_REPUBLIC ? Faction.PALE_ROAD : Faction.SALT_REPUBLIC;
			String quoted = "\"" + v.name() + "\"";
			type("rebellion in " + quoted + " " + given.id);
			check(ask(q -> Rebellion.at(v.id()) != null && Rebellion.at(v.id()).rebels == given), "a town by name, with a faction of one's own choice");
			context.waitTicks(430);
			game.getServer().runOnServer(q -> {
				for (SoldierEntity e : people(q, v, e -> e.site == v.id() && e.role().fights && e.isAlive())) {
					e.damage(War.get().world, Ballistics.source(War.get().world, Ballistics.BULLET, me(q)), 1000F);
					break;
				}
			});
			int points = ask(q -> War.get().person(me(q)).standing.getOrDefault(given.id, 0));
			type("rebellion win");
			check(ask(q -> War.get().owner(v)) == given, "/rebellion win: the town changes hands");
			check(ask(q -> War.get().person(me(q)).standing.getOrDefault(given.id, 0)) == points + 15, "and they remember who helped");
			context.waitTicks(200);
			clear();
			check(ask(q -> people(q, v, e -> e.site == v.id() && e.faction() == given).size()) > 0 && ask(q -> people(q, v, e -> e.site == v.id() && e.faction() == had && e.isAlive()).isEmpty()), "their own people move in");
			type("rebellion in " + quoted + " " + given.id);
			check(ask(q -> Rebellion.at(v.id())) == null, "nobody rebels against themselves");

			type("rebellion in " + quoted);
			context.waitTicks(430);
			type("rebellion stop");
			check(ask(q -> Rebellion.at(v.id()) == null && War.get().owner(v) == given), "/rebellion stop: nothing has changed");
			type("rebellion in " + quoted);
			context.waitTicks(430);
			type("rebellion lose");
			check(ask(q -> Rebellion.at(v.id()) == null && War.get().owner(v) == given), "/rebellion lose: put down");
			type("rebellion win");

			// out of sight
			int won = 0, all = 0;
			for (int i = 0; i < 12; i++) {
				int k = i;
				WarMap.Site far = ask(q -> War.get().map.sites.stream().filter(x -> x.distance(me(q).getX(), me(q).getZ()) > 700 && !War.get().town(x).overrun && !War.get().battles.containsKey(x.id())).skip(k * 5L).findFirst().orElseThrow());
				Faction o = ask(q -> War.get().owner(far)), b = o == Faction.FREE_CAMPS ? Faction.PALE_ROAD : Faction.FREE_CAMPS;
				WarMap.Site real = ask(q -> War.get().map.sites.stream().filter(x -> x.name().equalsIgnoreCase(far.name())).min(java.util.Comparator.comparingDouble(x -> x.distance(me(q).getX(), me(q).getZ()))).orElseThrow());
				if (real != far) continue; // the nearer one of two with the same name
				type("rebellion in \"" + far.name() + "\" " + b.id);
				check(ask(q -> Rebellion.at(far.id())) == null, "far away it is settled at once");
				Faction x = ask(q -> War.get().owner(far));
				check(x == o || x == b, far.name() + ": " + x.title);
				all++;
				if (x == b) won++;
			}
			say(won + " of " + all + " far away were won");
			check(won > 0 && won < all, "some work and some do not");
			context.takeScreenshot("rebellion_far");
		}
		say("everything passed");
	}
}
