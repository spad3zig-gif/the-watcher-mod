package com.watcherbattles.test;

import com.doctornowhere.client.screen.LobbyScreen;
import com.doctornowhere.client.screen.SceneScreen;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.doctornowhere.entity.Creature;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.event.HorrorDirector;
import com.watcherbattles.BattlesMod;
import com.watcherbattles.Drilled;
import com.watcherbattles.Hunters;
import com.watcherbattles.Plan;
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

	/** Puts the camera over the field: s along the trench, d out from it, h above the ground. */
	private void over(double s, double d, double h, double ts, double td, double th, String name) {
		game.getServer().runOnServer(q -> {
			var t = Plan.latest().trench();
			look2(me(q), t.at(s, d).add(0, h, 0), t.at(ts, td).add(0, th, 0));
		});
		context.waitTicks(30);
		context.takeScreenshot(name);
	}

	private String status() {
		return ask(q -> Plan.latest() == null ? "no plan" : Plan.latest().describe());
	}

	/** Everything before the first shot: the digging, and who is standing where. */
	private void trenches(String size, int soldiers) {
		String tag = size + "_" + soldiers;
		context.waitTicks(240);
		say(tag + ", dug: " + status());
		check(status().startsWith("READY"), "a trench is dug outside a " + size);
		check(ask(q -> Plan.latest().trench().saved.posts.size()) >= (size.equals("village") ? 5 : 12), "with room for " + ask(q -> Plan.latest().trench().saved.posts.size()) + " on the step");
		over(-24, -10, 16, 4, 4, 0, tag + "_1_trench_above");
		over(-9, 0.5, 0, 3, 1.5, 0, tag + "_2_trench_inside");
		over(0, 26, 7, 0, 0, 0, tag + "_3_from_the_field");
		if (!size.equals("village")) over(20, 52, 14, -4, 36, 0, tag + "_4_their_trench");
		int waited = 0;
		while (waited < 700 && !status().contains("waves 1")) {
			context.waitTicks(10);
			waited += 10;
		}
		say(tag + ", whistle: " + status());
		check(status().contains("waves 1"), "the whistle goes");
		context.waitTicks(60);
		int[] k = ask(q -> {
			int in = 0, all = 0;
			for (SoldierEntity e : Plan.latest().line()) {
				Vec3d at = ((Drilled) e).battles$station();
				if (!e.isAlive() || at == null || e.stance() == SoldierEntity.DOWN) continue;
				all++;
				if (e.squaredDistanceTo(at) < 5) in++;
			}
			return new int[]{in, all};
		});
		say(tag + ": " + k[0] + " of " + k[1] + " defenders are at their posts");
		check(k[0] >= k[1] * 0.6 && k[1] > 1, "the trench is manned");
		over(-14, -5, 7, 6, 22, 0, tag + "_5_first_wave");
		k = ask(q -> Plan.latest().formed());
		say(tag + ": " + k[0] + " of " + k[1] + " attackers are in formation");
		check(k[1] == 0 || k[0] >= k[1] * 0.5, "the attackers keep their shape");
		over(-18, 34, 12, 0, 16, 0, tag + "_6_from_behind_them");
	}

	/** One of the big ones, in front of a squad. Nobody helps them. */
	private void monster() {
		int before = Hunters.kills;
		for (Creature c : new Creature[]{Creature.THE_STITCHER, Creature.THE_MAW}) {
			int kills = Hunters.kills;
			game.getServer().runOnServer(q -> {
				ServerPlayerEntity p = me(q);
				Vec3d at = com.doctornowhere.util.Mc.pos(p).add(10, 0, 0);
				for (int i = 0; i < 8; i++) {
					Vec3d v = com.doctornowhere.util.Mc.standNear(p.getEntityWorld(), at.add(i * 1.5 - 6, 0, 8), 2F).orElse(at);
					SoldierEntity.spawn((net.minecraft.server.world.ServerWorld) p.getEntityWorld(), v, com.doctornowhere.war.Faction.NINTH_DIVISION, SoldierEntity.Role.REGULAR, -9);
				}
				WatcherEntity m = HorrorDirector.get().spawn(p, c, com.doctornowhere.util.Mc.standNear(p.getEntityWorld(), at.add(0, 0, -10), 3F).orElse(at), WatcherEntity.Mode.STALK, 20 * 120, true);
				say(c + " has " + (m == null ? "not come" : m.getHealth() + " health"));
			});
			int t = 0;
			while (t < 1200 && Hunters.kills == kills) {
				context.waitTicks(10);
				if (t == 60) context.takeScreenshot("monster_" + c.id);
				t += 10;
			}
			say(c + " lasted " + t / 20.0 + " s against eight riflemen");
			check(Hunters.kills > kills, "soldiers kill " + c.id);
			game.getServer().runOnServer(q -> me(q).getEntityWorld().getEntitiesByClass(SoldierEntity.class, me(q).getBoundingBox().expand(60), e -> e.site == -9).forEach(SoldierEntity::discard));
			context.waitTicks(20);
		}
		check(Hunters.kills >= before + 2, "both of them");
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
		if (soldiers <= 60) trenches(size, soldiers);
		boolean fell = false;
		int attackers = 0, defenders = n[1], both = 0;
		double slowest = 0, sum = 0;
		for (int i = 0; i < seconds / 4; i++) {
			context.waitTicks(80);
			n = count(s.id());
			attackers = Math.max(attackers, n[0]);
			defenders = Math.max(defenders, n[1]);
			both = Math.max(both, n[0] + n[1]);
			fell |= ask(q -> Plan.latest() != null && Plan.latest().lost());
			double ms = ask(q -> q.getAverageTickTime() * 1.0);
			slowest = Math.max(slowest, ms);
			sum += ms;
			if (i % 5 == 4) {
				say(size + ", " + soldiers + " a side, " + (i + 1) * 4 + " s: " + n[0] + " against " + n[1] + ", " + String.format("%.1f", ms) + " ms a tick; " + status());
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
		say(size + ", " + soldiers + " a side: the trench " + (fell ? "was taken" : "was held") + "; " + status());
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
			monster();
			battle("city", "ninth_division", 50, 40, 180);
			battle("city", "salt_republic", 100, 66, 140);
			battle("village", "free_camps", 50, 8, 80);
			check(DnConfig.get().war.armySize == setting, "The Watcher's own setting is left alone");
			run("battlesize 50");
		}
		say("everything passed");
	}
}
