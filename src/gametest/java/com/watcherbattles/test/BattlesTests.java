package com.watcherbattles.test;

import com.doctornowhere.client.screen.ChoiceScreen;
import com.doctornowhere.client.screen.LobbyScreen;
import com.doctornowhere.client.screen.SceneScreen;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.Creature;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.VehicleEntity;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.item.ModItems;
import com.doctornowhere.survival.Survival;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Ballistics;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.doctornowhere.war.WarSave;
import com.watcherbattles.BattlesMod;
import com.watcherbattles.Drilled;
import com.watcherbattles.Fight;
import com.watcherbattles.Hunters;
import com.watcherbattles.Kit;
import com.watcherbattles.Plan;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.command.permission.PermissionPredicate;
import net.minecraft.item.ItemStack;
import net.minecraft.recipe.CraftingRecipe;
import net.minecraft.recipe.input.CraftingRecipeInput;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import net.minecraft.world.TeleportTarget;

import java.util.List;
import java.util.function.Function;

/** Beside the released Watcher: how a battle opens, who is on whose side, how it is fought and how long it takes. PART says which half of it to run. */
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

	private static ServerWorld world(MinecraftServer s) {
		return (ServerWorld) me(s).getEntityWorld();
	}

	private <T> T ask(Function<MinecraftServer, T> what) {
		return game.getServer().computeOnServer(what::apply);
	}

	private void on(java.util.function.Consumer<MinecraftServer> what) {
		game.getServer().runOnServer(what::accept);
	}

	private void run(String c) {
		game.getServer().runCommand("execute as @p at @s run " + c);
		context.waitTicks(2);
	}

	/** As the player would say it, or a button for them. */
	private void type(String c) {
		context.runOnClient(m -> {
			if (m.currentScreen instanceof ChoiceScreen) m.setScreen(null);
			m.player.networkHandler.sendChatCommand(c);
		});
		context.waitTicks(6);
	}

	private String status() {
		return ask(q -> Fight.latest() == null ? "no battle" : Fight.latest().describe());
	}

	private static void look2(ServerPlayerEntity p, Vec3d from, Vec3d at) {
		Vec3d d = at.subtract(from.add(0, 1.62, 0));
		p.networkHandler.requestTeleport(from.x, from.y, from.z, (float) Math.toDegrees(Math.atan2(-d.x, d.z)), (float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z))));
	}

	private void over(double s, double d, double h, double ts, double td, double th, String name) {
		on(q -> {
			var t = Fight.latest().plan().trench();
			me(q).getAbilities().flying = true;
			me(q).sendAbilitiesUpdate();
			look2(me(q), t.at(s, d).add(0, h, 0), t.at(ts, td).add(0, th, 0));
		});
		context.waitTicks(24);
		context.takeScreenshot(name);
	}

	// ---------------------------------------------------------------- which town

	private static boolean dry(War war, WarMap.Site s) {
		int y = war.map.height(war.world, s);
		for (int i = 0; i < 24; i++) {
			double a = i * Math.PI / 12;
			boolean ok = true;
			for (int d = s.size().radius + 12; ok && d < s.size().radius + 48; d += 7) {
				int t = war.map.surface(war.world, (int) (s.x() + Math.cos(a) * d), (int) (s.z() + Math.sin(a) * d));
				ok = t >= 64 && Math.abs(t - y) <= 16;
			}
			if (ok) return true;
		}
		return false;
	}

	private WarMap.Site go(WarMap.Size size) {
		WarMap.Site at = ask(q -> {
			War war = War.get();
			List<WarMap.Site> l = new java.util.ArrayList<>(war.map.sites);
			l.removeIf(s -> s.size() != size || war.town(s).overrun || war.owner(s).hostileToStrangers());
			int n = 0;
			for (WarMap.Site s : l) if (dry(war, s)) n++;
			say(n + " of " + l.size() + " " + size + " towns can be walked up to");
			l.sort(java.util.Comparator.comparingDouble(s -> s.distance(me(q).getX(), me(q).getZ())));
			for (WarMap.Site s : l) if (dry(war, s)) return s;
			return null;
		});
		check(at != null, "a " + size + " with dry land outside it");
		on(q -> {
			War war = War.get();
			war.world.getChunk(at.x() >> 4, at.z() >> 4);
			me(q).teleportTo(new TeleportTarget(war.world, new Vec3d(at.x() + 8.5, war.map.height(war.world, at), at.z() + 8.5), Vec3d.ZERO, 0F, 0F, TeleportTarget.NO_OP));
		});
		context.waitTicks(20);
		return at;
	}

	private int[] count(int site) {
		return ask(s -> {
			int[] k = new int[3];
			for (SoldierEntity e : world(s).getEntitiesByClass(SoldierEntity.class, new Box(War.get().map.byId(site).x() - 220, -64, War.get().map.byId(site).z() - 220, War.get().map.byId(site).x() + 220, 320, War.get().map.byId(site).z() + 220), e -> e.role().fights && e.site == site)) {
				k[e.attacker ? 0 : 1]++;
				if (e.stance() == SoldierEntity.DOWN) k[2]++;
			}
			return k;
		});
	}

	private boolean scene() {
		return context.computeOnClient(c -> SceneScreen.playing());
	}

	private boolean choice() {
		return context.computeOnClient(c -> c.currentScreen instanceof ChoiceScreen);
	}

	private void until(java.util.function.BooleanSupplier what, int ticks, String name) {
		int t = 0;
		while (t < ticks && !what.getAsBoolean()) {
			context.waitTicks(5);
			t += 5;
		}
		check(what.getAsBoolean(), name + " (" + t + " ticks)");
	}

	// ---------------------------------------------------------------- a whole battle

	private void battle(WarMap.Size size, int soldiers, boolean betray, boolean whole) {
		String tag = size.name().toLowerCase(java.util.Locale.ROOT) + "_" + soldiers;
		run("battlesize " + soldiers);
		check(BattlesMod.army() == soldiers, "/battlesize " + soldiers);
		int[] bank = new int[2];
		WarMap.Site s = go(size);
		context.waitTicks(200 + BattlesMod.size() * 8); // they come out of the houses five at a time
		int[] n = count(s.id());
		say(tag + ": " + n[1] + " in " + s.name() + " before it starts");
		// somebody who has seen better days
		run("gamemode survival");
		on(q -> {
			ServerPlayerEntity p = me(q);
			War war = War.get();
			WarSave.Person w = war.person(p);
			w.bullets = 2;
			w.brokenLeg = w.deepWound = w.ribs = true;
			p.setHealth(5F);
			p.getHungerManager().setFoodLevel(4);
			p.getInventory().clear();
			Survival.safeFor(p, 100);
			Faction by = war.owner(s) == Faction.NINTH_DIVISION ? Faction.SALT_REPUBLIC : Faction.NINTH_DIVISION;
			war.startBattle(s, by);
		});
		until(this::scene, 120, "the opening film plays");
		for (int i = 1; i <= 4; i++) {
			context.waitTicks(i == 1 ? 30 : 48);
			context.takeScreenshot(tag + "_a" + i + "_intro");
		}
		until(this::choice, 120, "then it asks");
		context.takeScreenshot(tag + "_b1_fight_or_not");
		check(ask(q -> Fight.latest().stage() == Fight.Stage.ASKING), "and nothing starts until there is an answer");
		context.runOnClient(m -> m.player.networkHandler.sendChatCommand("battle betray"));
		context.waitTicks(6);
		check(ask(q -> Fight.latest().side(me(q)) == Fight.Side.DEFEND), "nobody changes sides without being asked");
		type("battle fight");
		until(this::choice, 60, "it asks which side");
		context.takeScreenshot(tag + "_b2_which_side");
		type(betray ? "battle betray" : "battle defend");
		until(this::scene, 1200, "the second film plays: being taken to the line");
		check(ask(q -> {
			WarSave.Person w = War.get().person(me(q));
			return me(q).getHealth() >= me(q).getMaxHealth() && w.bullets == 0 && !w.brokenLeg && !w.deepWound && !w.ribs && me(q).getHungerManager().getFoodLevel() == 20;
		}), "fully healed: no bullets, no broken bones, not hungry");
		boolean trench = ask(q -> Fight.latest().plan() != null && Fight.latest().plan().leads());
		say(tag + ": " + status());
		check(trench, "there is a trench here");
		check(ask(q -> me(q).getVehicle() instanceof VehicleEntity v && v.kind() == VehicleEntity.Kind.TRUCK), "in the back of a truck");
		Vec3d a = ask(q -> Mc.pos(me(q)));
		context.waitTicks(28);
		context.takeScreenshot(tag + "_c1_deploy");
		context.waitTicks(24);
		context.takeScreenshot(tag + "_c2_deploy");
		check(ask(q -> Mc.pos(me(q))).distanceTo(a) > 5, "and it is moving");
		context.waitTicks(36);
		context.takeScreenshot(tag + "_c3_deploy");
		context.waitTicks(44);
		context.takeScreenshot(tag + "_c4_deploy");
		until(() -> ask(q -> Fight.latest().stage() == Fight.Stage.FIGHTING), 200, "then the battle begins");
		double[] at = ask(q -> Fight.latest().plan().trench().where(me(q).getX(), me(q).getZ()));
		say(tag + ": the player is " + (int) at[0] + " along and " + (int) at[1] + " out from the front trench");
		check(betray ? at[1] > 24 : Math.abs(at[1]) < 14, betray ? "among the attackers" : "in the trench");
		check(ask(q -> me(q).getInventory().contains(Kit::is) && me(q).getInventory().contains(x -> x.isOf(ModItems.BANDAGE)) && me(q).getInventory().contains(x -> x.isOf(ModItems.RIFLE))), "with a rifle, bandages and a surgeon's bag");
		context.waitTicks(10);
		context.takeScreenshot(tag + "_d_in_the_line");
		// whose side
		boolean[] hurt = ask(q -> {
			ServerPlayerEntity p = me(q);
			SoldierEntity own = null, other = null;
			for (SoldierEntity e : world(q).getEntitiesByClass(SoldierEntity.class, new Box(s.x() - 220, -64, s.z() - 220, s.x() + 220, 320, s.z() + 220), e -> e.isAlive() && e.site == s.id() && e.role().fights && e.stance() != SoldierEntity.DOWN)) {
				if (e.attacker) other = e;
				else own = e;
			}
			float h = own.getHealth();
			own.damage(world(q), Ballistics.source(world(q), Ballistics.BULLET, p), 9F);
			boolean first = own.getHealth() < h;
			h = other.getHealth();
			other.damage(world(q), Ballistics.source(world(q), Ballistics.BULLET, p), 9F);
			boolean second = other.getHealth() < h;
			p.changeGameMode(GameMode.SURVIVAL);
			Survival.safeFor(p, 0);
			say("they hate the player: the town " + own.hates(p) + ", the attackers " + other.hates(p));
			return new boolean[]{first, second, own.hates(p), other.hates(p)};
		});
		check(hurt[0] == betray, betray ? "a player who turned on the town can hurt it" : "the player cannot hurt the town's side");
		check(hurt[1] == !betray, betray ? "but not the people they are with now" : "but can hurt the attackers");
		check(hurt[2] == betray && hurt[3] == !betray, "and only the other side shoots at them");
		// on the ground, with friends about
		on(q -> {
			Survival.safeFor(me(q), 0);
			me(q).timeUntilRegen = 0;
			SoldierEntity by = world(q).getEntitiesByClass(SoldierEntity.class, me(q).getBoundingBox().expand(200), e -> e.isAlive() && e.attacker != betray && e.site == s.id()).get(0);
			me(q).damage(world(q), Ballistics.source(world(q), Ballistics.BULLET, by), 400F);
		});
		check(ask(q -> Survival.isDown(me(q))), "the player is down");
		int t = 0;
		while (t < 860 && ask(q -> Survival.isDown(me(q)))) {
			context.waitTicks(10);
			if (t == 60) context.takeScreenshot(tag + "_e_down");
			t += 10;
		}
		check(ask(q -> !Survival.isDown(me(q)) && me(q).isAlive()), "a soldier gets them back up, after " + t / 20.0 + " s");
		run("gamemode creative");
		if (size != WarMap.Size.VILLAGE) {
			over(-24, -10, 16, 4, 4, 0, tag + "_f1_trench_above");
			over(-9, 0.5, 0.2, 3, 1.5, 0.4, tag + "_f2_trench_inside");
			over(20, 52, 14, -4, 36, 0, tag + "_f3_their_trench");
		} else over(-16, -10, 13, 4, 6, 0, tag + "_f1_trench_above");
		until(() -> status().contains("waves 1"), 700, "the whistle goes");
		if (soldiers > BattlesMod.size()) {
			bank = ask(q -> Fight.latest().onTheRoad());
			say(tag + ": " + bank[0] + " and " + bank[1] + " are still on the road");
			check(bank[0] >= (soldiers - BattlesMod.size()) * 0.8 && bank[1] >= (soldiers - BattlesMod.size()) * 0.8, "the rest of both armies is on its way");
		}
		context.waitTicks(60);
		int[] k = ask(q -> {
			int in = 0, all = 0;
			for (SoldierEntity e : Fight.latest().plan().line()) {
				Vec3d v = ((Drilled) e).battles$station();
				if (!e.isAlive() || v == null || e.stance() == SoldierEntity.DOWN || e.age < 300) continue; // or has only just come in by the gate
				all++;
				if (e.squaredDistanceTo(v) < 5) in++;
			}
			return new int[]{in, all};
		});
		say(tag + ": " + k[0] + " of " + k[1] + " defenders are at their posts");
		check(k[0] >= k[1] * 0.4 && k[1] > 1, "the trench is manned"); // the camera keeps the last few from being put there
		over(-14, -5, 7, 6, 22, 0, tag + "_g1_first_wave");
		k = ask(q -> Fight.latest().plan().formed());
		say(tag + ": " + k[0] + " of " + k[1] + " attackers are in formation");
		check(k[1] == 0 || k[0] >= k[1] * 0.45, "the attackers keep their shape");
		over(-18, 34, 12, 0, 16, 0, tag + "_g2_from_behind_them");
		watch(s, tag, whole);
	}

	/** Until it is over, or for two minutes. */
	private void watch(WarMap.Site s, String tag, boolean whole) {
		context.runOnClient(c -> c.options.getViewDistance().setValue(whole ? 5 : 8));
		int attackers = 0, defenders = 0, down = 0, checks = 0;
		double slowest = 0, sum = 0;
		boolean fell = false, over = false;
		int age = 0;
		long wall = System.currentTimeMillis();
		for (int i = 0; i < (whole ? 26 * 15 : 30); i++) {
			context.waitTicks(80);
			if (ask(q -> !War.get().battles.containsKey(s.id()))) {
				over = true;
				break;
			}
			age = ask(q -> Fight.latest().age());
			int[] n = count(s.id());
			attackers = Math.max(attackers, n[0]);
			defenders = Math.max(defenders, n[1]);
			down = Math.max(down, n[2]);
			fell |= ask(q -> Fight.latest().plan().lost());
			double ms = ask(q -> q.getAverageTickTime() * 1.0);
			slowest = Math.max(slowest, ms);
			sum += ms;
			checks++;
			if (i % 8 == 7) say(tag + " " + String.format("%.1f", ms) + " ms; " + status());
			if (i % (whole ? 24 : 8) == 5) {
				context.takeScreenshot(tag + "_h" + String.format("%03d", i));
				int m = i;
				on(q -> {
					List<SoldierEntity> all = world(q).getEntitiesByClass(SoldierEntity.class, new Box(s.x() - 200, -64, s.z() - 200, s.x() + 200, 320, s.z() + 200), e -> e.role().fights && e.getTarget() != null);
					if (all.isEmpty()) return;
					Vec3d e = Mc.pos(all.get(m * 7 % all.size()));
					look2(me(q), e.add(8, 7, 11), e.add(0, 1, 0));
				});
			}
		}
		int saved = ask(q -> Fight.latest().saved());
		if (BattlesMod.army() > BattlesMod.size()) {
			int[] bank = ask(q -> Fight.latest().onTheRoad());
			int from = BattlesMod.army() - BattlesMod.size();
			say(tag + ": " + (from - bank[0]) + " and " + (from - bank[1]) + " have come up from the road since it began, " + bank[0] + " and " + bank[1] + " are left there");
			check(bank[0] < from && bank[1] < from, "both sides have sent more people in");
			check(attackers <= BattlesMod.size() * 1.35 && defenders <= BattlesMod.size() * 1.35, "never many more on the ground than there may be");
			if (whole) check(bank[0] == 0 || bank[1] == 0, "it did not end before one side had nobody left to send");
		}
		say(tag + ": at most " + attackers + " attackers and " + defenders + " defenders at once, " + down + " on the ground at once, " + saved + " got back up, the trench " + (fell ? "was taken" : "was held") + ", " + String.format("%.1f", sum / Math.max(1, checks)) + " ms a tick on average and " + String.format("%.1f", slowest) + " at worst (50 is the limit); " + (System.currentTimeMillis() - wall) / 1000 + " s to run");
		check(saved > 0, "soldiers get each other back up");
		if (whole) {
			check(over, "it came to an end");
			say(tag + ": it took " + String.format("%.1f", age / 1200.0) + " minutes, " + War.title(War.get().owner(s)) + " have the town");
			check(age >= Fight.least() - 100 && age <= Fight.latest().longest() + 100, "a battle takes ten to twenty minutes, and longer with more people in it");
			context.waitTicks(60);
			context.takeScreenshot(tag + "_z_after");
			check(ask(q -> world(q).getEntitiesByClass(SoldierEntity.class, new Box(s.x() - 200, -64, s.z() - 200, s.x() + 200, 320, s.z() + 200), e -> ((Drilled) e).battles$station() != null).isEmpty()), "and everybody is let go afterwards");
		} else {
			check(attackers >= BattlesMod.size() * 0.7, BattlesMod.size() + " a side turn up");
			on(q -> me(q).networkHandler.requestTeleport(s.x() + 8.5, War.get().map.height(War.get().world, s) + 6, s.z() + 8.5, 0, 0));
			context.waitTicks(10);
			run("dn war do win");
			context.waitTicks(60);
			check(ask(q -> !War.get().battles.containsKey(s.id())), "a command still ends it early");
		}
	}

	// ---------------------------------------------------------------- the small things

	/** One of the big ones, in front of a squad. Nobody helps them. */
	private void monsters() {
		for (Creature c : new Creature[]{Creature.THE_STITCHER, Creature.THE_MAW}) {
			int kills = Hunters.kills;
			on(q -> {
				ServerPlayerEntity p = me(q);
				Vec3d at = Mc.pos(p).add(10, 0, 0);
				for (int i = 0; i < 8; i++) {
					Vec3d v = Mc.standNear(p.getEntityWorld(), at.add(i * 1.5 - 6, 0, 8), 2F).orElse(at);
					SoldierEntity.spawn(world(q), v, Faction.NINTH_DIVISION, SoldierEntity.Role.REGULAR, -9);
				}
				WatcherEntity m = HorrorDirector.get().spawn(p, c, Mc.standNear(p.getEntityWorld(), at.add(0, 0, -10), 3F).orElse(at), WatcherEntity.Mode.STALK, 20 * 220, true);
				say(c + " has " + (m == null ? "not come" : m.getHealth() + " health"));
			});
			int t = 0;
			while (t < 1600 && Hunters.kills == kills) {
				context.waitTicks(10);
				t += 10;
				if (t % 200 == 0) say("  " + t / 20 + " s: " + ask(q -> {
					ServerPlayerEntity p = me(q);
					StringBuilder b = new StringBuilder();
					for (WatcherEntity m : HorrorDirector.get().watchers()) b.append(m.mode()).append(" ").append((int) m.getHealth()).append(" health, ").append((int) m.distanceTo(p)).append(" from the player, ").append(m.isVanishing() ? "going, " : "").append("nearest rifle ").append(p.getEntityWorld().getEntitiesByClass(SoldierEntity.class, m.getBoundingBox().expand(90), e -> e.site == -9 && e.isAlive()).stream().mapToInt(e -> (int) e.distanceTo(m)).min().orElse(-1)).append(", they aim at it: ").append(p.getEntityWorld().getEntitiesByClass(SoldierEntity.class, m.getBoundingBox().expand(90), e -> e.site == -9 && e.isAlive() && e.getTarget() == m).size()).append(" of ").append(p.getEntityWorld().getEntitiesByClass(SoldierEntity.class, m.getBoundingBox().expand(90), e -> e.site == -9 && e.isAlive()).size()).append(", see it: ").append(p.getEntityWorld().getEntitiesByClass(SoldierEntity.class, m.getBoundingBox().expand(90), e -> e.site == -9 && e.isAlive() && e.canSee(m)).size()).append("; ");
					return b.toString();
				}));
			}
			say(c + " lasted " + t / 20.0 + " s against eight riflemen");
			check(Hunters.kills > kills, "soldiers kill " + c.id);
			on(q -> world(q).getEntitiesByClass(SoldierEntity.class, me(q).getBoundingBox().expand(60), e -> e.site == -9).forEach(SoldierEntity::discard));
			context.waitTicks(20);
		}
	}

	private void bag() {
		on(q -> {
			var r = q.getRecipeManager().get(RegistryKey.of(RegistryKeys.RECIPE, BattlesMod.id("surgeons_bag"))).orElseThrow();
			ItemStack b = new ItemStack(ModItems.BANDAGE), s = new ItemStack(ModItems.SPLINT), l = new ItemStack(net.minecraft.item.Items.LEATHER), k = new ItemStack(ModItems.PAINKILLERS);
			var in = CraftingRecipeInput.create(3, 2, List.of(b, k, b, s, l, s));
			CraftingRecipe c = (CraftingRecipe) r.value();
			ItemStack out = c.craft(in, q.getRegistryManager());
			check(c.matches(in, world(q)) && Kit.is(out), "the surgeon's bag can be made");
			check(ItemStack.areItemsAndComponentsEqual(out, Kit.stack(1)), "and is the same as the ones that are handed out");
		});
		run("gamemode survival");
		run("battlesize kit");
		on(q -> {
			ServerPlayerEntity p = me(q);
			WarSave.Person w = War.get().person(p);
			w.bullets = 3;
			w.brokenArm = w.brokenLeg = w.deepWound = w.ribs = true;
			p.setHealth(4F);
			for (int i = 0; i < p.getInventory().size(); i++) if (Kit.is(p.getInventory().getStack(i))) {
				ItemStack s = p.getInventory().getStack(i);
				p.getInventory().setStack(i, ItemStack.EMPTY);
				p.getInventory().setStack(0, s);
			}
			p.getInventory().setSelectedSlot(0);
			p.networkHandler.sendPacket(new net.minecraft.network.packet.s2c.play.UpdateSelectedSlotS2CPacket(0));
		});
		context.waitTicks(10);
		context.takeScreenshot("bag_in_hand");
		context.getInput().holdKey(o -> o.useKey);
		context.waitTicks(60);
		context.takeScreenshot("bag_in_use");
		check(ask(q -> War.get().person(me(q)).bullets == 3), "it takes a while");
		context.waitTicks(80);
		context.getInput().releaseKey(o -> o.useKey);
		check(ask(q -> {
			WarSave.Person w = War.get().person(me(q));
			return w.bullets == 0 && !w.brokenArm && !w.brokenLeg && !w.deepWound && !w.ribs && me(q).getHealth() > 10 && !me(q).getInventory().contains(Kit::is);
		}), "the surgeon's bag cures bullets, broken bones, ribs and deep wounds, and is used up");
		run("gamemode creative");
	}

	/** With an army behind it: everybody leaves, it goes on as numbers, and it is there again when somebody comes back. */
	private void walkAway() {
		if (ask(q -> com.doctornowhere.campaign.Campaign.get() == null)) return;
		BattlesMod.settings().introAndSides = false;
		WarMap.Site s = go(WarMap.Size.CITY);
		run("dn war do battle");
		context.waitTicks(20);
		int asked = ask(q -> ((com.watcherbattles.BattleView) (Object) War.get().battles.get(s.id())).battles$left() + ((com.watcherbattles.BattleView) (Object) War.get().battles.get(s.id())).battles$mine().size());
		context.waitTicks(280);
		check(ask(q -> War.get().battles.containsKey(s.id()) && Fight.at(s.id()) != null), "a battle with an army behind it");
		int n = ask(q -> ((com.watcherbattles.BattleView) (Object) War.get().battles.get(s.id())).battles$left() + ((com.watcherbattles.BattleView) (Object) War.get().battles.get(s.id())).battles$mine().size());
		say("after 15 s: " + n + " of " + asked + " attackers are left; " + ask(q -> Fight.at(s.id()).toString()));
		check(asked >= 45, "as many turn out as were asked for: " + asked);
		on(q -> look2(me(q), new Vec3d(s.x() + 900, 160, s.z()), new Vec3d(s.x(), 70, s.z())));
		int steps = -1;
		int events = ask(q -> com.doctornowhere.campaign.Campaign.get().save.history.size());
		for (int i = 0; i < 12; i++) {
			context.waitTicks(40);
			String how = ask(q -> com.doctornowhere.campaign.Campaign.get().save.fights.stream().filter(e -> e.site == s.id()).map(e -> e.steps + " steps, " + e.a.formation + "/" + e.a.action + " " + (int) e.a.morale + ", " + e.a.dead + " of " + e.a.started + " dead, against " + e.b.action + " " + (int) e.b.morale + ", " + e.b.dead + " of " + e.b.started + (e.town ? ", in the town" : "") + (e.over ? ", over, won by " + e.winner : "")).findFirst().orElse("not on the list any more"));
			steps = Math.max(steps, ask(q -> com.doctornowhere.campaign.Campaign.get().save.fights.stream().filter(e -> e.site == s.id()).mapToInt(e -> e.steps).max().orElse(-1)));
			if (i % 2 == 1) say("away " + i * 2 + " s: " + how);
		}
		check(ask(q -> !War.get().battles.containsKey(s.id()) && Fight.at(s.id()) == null), "nobody is there, and nothing is left behind");
		String since = ask(q -> com.doctornowhere.campaign.Campaign.get().save.history.stream().skip(Math.max(0, events - 1)).map(h -> h.text()).filter(t -> t.contains(s.name())).toList().toString());
		say("written down since: " + since);
		check(steps > 0 || since.contains(" beat "), "it goes on without anybody looking");
		on(q -> look2(me(q), new Vec3d(s.x(), 110, s.z() + 30), new Vec3d(s.x(), 70, s.z())));
		context.waitTicks(420);
		boolean on = ask(q -> War.get().battles.containsKey(s.id()) && Fight.at(s.id()) != null), over = ask(q -> com.doctornowhere.campaign.Campaign.get().save.fights.stream().noneMatch(e -> e.site == s.id() && !e.over));
		check(on || over, "and is there again when somebody comes back");
		run("dn war do win");
		context.waitTicks(20);
		check(ask(q -> Fight.at(s.id()) == null), "and ends");
		BattlesMod.settings().introAndSides = true;
	}

	/** Hitting the wrong one, or the wrong tank, in the middle of it. */
	private void mine() {
		WarMap.Site s = go(WarMap.Size.CITY);
		run("dn war do battle");
		context.waitTicks(80);
		run("gamemode survival");
		String said = ask(q -> {
			ServerPlayerEntity p = me(q);
			War war = War.get();
			var w = war.world;
			WarSave.Person me = war.person(p);
			Faction us = war.owner(s), them = war.battles.get(s.id()).attacker;
			me.standing.clear();
			me.wanted.clear();
			Survival.safeFor(p, 0);
			StringBuilder b = new StringBuilder();
			for (int site : new int[]{s.id(), -1}) { // one of the garrison, and somebody of theirs who is only passing
				SoldierEntity one = SoldierEntity.spawn(w, com.doctornowhere.util.Mc.around(p, 0, 5), us, SoldierEntity.Role.REGULAR, site);
				one.damage(w, p.getDamageSources().playerAttack(p), 2);
				one.damage(w, p.getDamageSources().playerAttack(p), 9000);
				b.append(site == -1 ? "passing" : "garrison").append(one.isAlive() ? " spared, " : " dead, ").append(me.standing).append(' ').append(me.wanted.keySet()).append("; ");
				one.discard();
			}
			for (int site : new int[]{s.id(), -1}) {
				var car = com.doctornowhere.entity.VehicleEntity.spawn(w, com.doctornowhere.util.Mc.around(p, 0, 9), com.doctornowhere.entity.VehicleEntity.Kind.TANK, us, 0);
				car.site = site;
				car.hurt(5, p);
				b.append("tank ").append(me.standing).append(' ').append(me.wanted.keySet()).append("; ");
				car.discard();
			}
			if (!me.wanted.isEmpty() || me.standing.values().stream().anyMatch(n -> n != 0)) b.append("WRONG");
			SoldierEntity foe = SoldierEntity.spawn(w, com.doctornowhere.util.Mc.around(p, 2, 6), them, SoldierEntity.Role.REGULAR, s.id());
			foe.attacker = true;
			b.append("an attacker hates ").append(foe.hates(p));
			if (!foe.hates(p)) b.append(" WRONG");
			foe.discard();
			return b.toString();
		});
		run("gamemode creative");
		say("friendly fire: " + said);
		run("dn war do win");
		context.waitTicks(40);
		check(!said.contains("WRONG"), "nobody of the town minds a stray bullet");
	}

	@Override
	public void runTest(ClientGameTestContext c0) {
		context = c0;
		String part = System.getenv().getOrDefault("PART", "small");
		check(BattlesMod.size() == 50, "50 against 50 to begin with");
		context.runOnClient(c -> {
			DnConfig.get().graphics.apply("medium");
			DnConfig.get().progression.enableRandomEvents = false;
			DnConfig.get().accessibility.noExtraDarkness = true;
			c.options.getViewDistance().setValue(9);
		});
		try (TestSingleplayerContext g = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(w -> {
			w.setSeed("4242");
			w.setCheatsEnabled(true);
		}).create()) {
			game = g;
			for (int i = 0; i < 80 && !context.computeOnClient(c -> c.currentScreen instanceof LobbyScreen); i++) context.waitTicks(5);
			on(s -> com.doctornowhere.survival.Opening.act(me(s), "start"));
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
			int setting = DnConfig.get().war.armySize;
			switch (part) {
				case "city" -> battle(WarMap.Size.CITY, 50, false, true);
				case "waves" -> {
					run("battlesize ground 40");
					battle(WarMap.Size.CITY, 200, false, true);
					run("battlesize ground 100");
				}
				case "thousand" -> battle(WarMap.Size.CITY, 1000, true, false);
				case "village" -> battle(WarMap.Size.VILLAGE, 50, true, true);
				case "both" -> { // Relations beside it
					check(net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("watcher_relations"), "both add-ons are installed");
					run("relations points @p ninth_division set 77");
					check(ask(q -> War.get().person(me(q)).standing.getOrDefault("ninth_division", 0)) == 77, "/relations does what it says beside this");
					mine();
					battle(WarMap.Size.CITY, 50, false, false);
					walkAway();
					run("gamemode creative");
					WarMap.Site t = go(WarMap.Size.CITY);
					String was = ask(q -> War.get().owner(t).id);
					run("rebellion start");
					context.waitTicks(480); // they stand in the square first
					int rebels = ask(q -> War.get().world.getEntitiesByClass(SoldierEntity.class, me(q).getBoundingBox().expand(140), e -> e.site == -1 && e.role().fights && t.distance(e.getX(), e.getZ()) < t.size().radius).size());
					context.takeScreenshot("both_rebellion");
					say("a rebellion with both: " + rebels + " with guns in the streets of " + t.name());
					check(rebels > 2, "rebels turn up");
					run("rebellion win");
					context.waitTicks(40);
					check(!ask(q -> War.get().owner(t).id).equals(was), "a rebellion works beside this, too");
				}
				default -> {
					check(ask(s -> {
						var node = s.getCommandManager().getDispatcher().getRoot().getChild("battlesize");
						return node.canUse(me(s).getCommandSource()) && !node.canUse(me(s).getCommandSource().withPermissions(PermissionPredicate.NONE));
					}), "only admins can change it");
					type("battlesize");
					context.takeScreenshot("battlesize_menu");
					bag();
					monsters();
					battle(WarMap.Size.CITY, 100, false, false);
					walkAway();
				}
			}
			check(DnConfig.get().war.armySize == setting, "The Watcher's own setting is left alone");
			run("battlesize 50");
		}
		say("everything passed: " + part);
	}
}
