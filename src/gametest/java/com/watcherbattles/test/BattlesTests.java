package com.watcherbattles.test;

import com.doctornowhere.client.screen.LobbyScreen;
import com.doctornowhere.client.screen.SceneScreen;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.watcherbattles.BattlesMod;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.command.permission.PermissionPredicate;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.Vec3d;

import java.util.List;
import java.util.function.Function;

/** Beside the released Watcher: whether both sides really turn up in those numbers, and what it costs the server. */
@SuppressWarnings("UnstableApiUsage")
public class BattlesTests implements FabricClientGameTest {
	private ClientGameTestContext context;
	private TestSingleplayerContext game;

	private static void say(String s) {
		System.out.println("[battles-test] " + s);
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

	private void run(String c) {
		game.getServer().runCommand("execute as @p at @s run " + c);
		context.waitTicks(2);
	}

	private void look(double x, double y, double z, double tx, double ty, double tz) {
		game.getServer().runOnServer(s -> {
			double dx = tx - x, dy = ty - y - 1.62, dz = tz - z;
			me(s).networkHandler.requestTeleport(x, y, z, (float) Math.toDegrees(Math.atan2(-dx, dz)), (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))));
		});
	}

	private int[] count(int site) {
		return ask(s -> {
			int[] k = new int[2];
			for (SoldierEntity e : me(s).getEntityWorld().getEntitiesByClass(SoldierEntity.class, me(s).getBoundingBox().expand(190), e -> e.role().fights && e.site == site)) k[e.attacker ? 0 : 1]++;
			return k;
		});
	}

	private void battle(String size, String faction, int soldiers, int least, int seconds) {
		run("battlesize " + soldiers);
		check(BattlesMod.size() == soldiers, "/battlesize " + soldiers);
		run("dn war goto " + size + " " + faction);
		context.waitTicks(20);
		WarMap.Site s = ask(q -> War.get().siteAt(me(q)));
		check(s != null, "a " + size + " of " + faction);
		int y = ask(q -> War.get().map.height(War.get().world, s));
		look(s.x() + 10, y + 9, s.z() + 14, s.x() - 8, y + 2, s.z() - 14);
		context.waitTicks(200 + soldiers * 8); // they come out of the houses five at a time
		int[] n = count(s.id());
		double strength = ask(q -> War.get().town(s).strength);
		say(size + ", " + soldiers + " a side: " + n[1] + " in the town before it starts, strength " + (int) strength);
		run("dn war do battle");
		int attackers = 0, defenders = n[1], both = 0;
		double slowest = 0, sum = 0;
		for (int i = 0; i < seconds / 4; i++) {
			context.waitTicks(80);
			n = count(s.id());
			attackers = Math.max(attackers, n[0]);
			defenders = Math.max(defenders, n[1]);
			both = Math.max(both, n[0] + n[1]);
			double ms = ask(q -> q.getAverageTickTime() * 1.0);
			slowest = Math.max(slowest, ms);
			sum += ms;
			if (i % 5 == 4) {
				say(size + ", " + soldiers + " a side, " + (i + 1) * 4 + " s: " + n[0] + " against " + n[1] + ", " + String.format("%.1f", ms) + " ms a tick");
				context.takeScreenshot("battle_" + size + "_" + soldiers + "_" + i);
				int k = i;
				game.getServer().runOnServer(q -> {
					List<SoldierEntity> all = me(q).getEntityWorld().getEntitiesByClass(SoldierEntity.class, me(q).getBoundingBox().expand(140), e -> e.role().fights && e.getTarget() != null);
					if (all.isEmpty()) return;
					Vec3d e = com.doctornowhere.util.Mc.pos(all.get(k * 7 % all.size()));
					look2(me(q), e.add(8, 7, 11), e.add(0, 1, 0));
				});
			}
		}
		say(size + ", " + soldiers + " a side: at most " + attackers + " attackers and " + defenders + " defenders, " + both + " at once, " + String.format("%.1f", sum / (seconds / 4)) + " ms a tick on average and " + String.format("%.1f", slowest) + " at worst (50 is the limit)");
		run("dn war do win");
		context.waitTicks(60);
		check(attackers >= least && defenders >= least * strength / 100, soldiers + " a side turn up in a " + size);
	}

	private static void look2(ServerPlayerEntity p, Vec3d from, Vec3d at) {
		Vec3d d = at.subtract(from.add(0, 1.62, 0));
		p.networkHandler.requestTeleport(from.x, from.y, from.z, (float) Math.toDegrees(Math.atan2(-d.x, d.z)), (float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z))));
	}

	@Override
	public void runTest(ClientGameTestContext c0) {
		context = c0;
		check(BattlesMod.size() == 50, "50 against 50 to begin with");
		context.runOnClient(c -> {
			DnConfig.get().graphics.apply("medium");
			DnConfig.get().progression.enableRandomEvents = false;
			DnConfig.get().accessibility.noExtraDarkness = true;
			c.options.getViewDistance().setValue(8);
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
				context.runOnClient(c -> {
					SceneScreen.stop();
					c.setScreen(null);
				});
			}
			run("gamemode creative");
			run("gamerule spawn_mobs false");
			run("gamerule advance_time false");
			run("time set 5000");
			check(ask(s -> {
				var node = s.getCommandManager().getDispatcher().getRoot().getChild("battlesize");
				return node.canUse(me(s).getCommandSource()) && !node.canUse(me(s).getCommandSource().withPermissions(PermissionPredicate.NONE));
			}), "only admins can change it");
			context.runOnClient(c -> c.player.networkHandler.sendChatCommand("battlesize"));
			context.waitTicks(10);
			context.takeScreenshot("battlesize_menu");
			int setting = DnConfig.get().war.armySize;
			battle("city", "ninth_division", 50, 40, 100);
			battle("city", "salt_republic", 100, 72, 100);
			battle("village", "free_camps", 50, 8, 60);
			check(DnConfig.get().war.armySize == setting, "The Watcher's own setting is left alone");
			run("battlesize 50");
		}
		say("everything passed");
	}
}
