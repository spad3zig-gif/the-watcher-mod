package com.doctornowhere.story;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;

import java.util.ArrayList;
import java.util.List;

/** Trains, and what is done to them. */
@SuppressWarnings("UnstableApiUsage")
public class StoryTests implements FabricClientGameTest {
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
		System.out.println("[story-test] " + s);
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
			context.takeScreenshot("story_failed_" + name.replace(' ', '_'));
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
		context.takeScreenshot("story_" + name);
	}

	private void settle(int ticks) {
		context.waitTicks(ticks);
		for (int i = 0; i < 24 && !context.computeOnClient(c -> c.worldRenderer.isTerrainRenderComplete()); i++) context.waitTicks(10);
	}

	public void runTest(ClientGameTestContext c0) {
		String only = String.valueOf(System.getenv("WATCHER_ONLY"));
		if (!only.startsWith("story")) return;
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
			part("first steps", this::steps);
			part("winning", this::winning);
			part("the table", this::table);
			part("the question", this::question);
			part("losing", this::losing);
			part("kept", this::kept);
			say("things that failed and were skipped: " + com.doctornowhere.util.Guard.failed());
			if (!com.doctornowhere.util.Guard.failed().isEmpty()) failed.add("skipped: " + com.doctornowhere.util.Guard.failed());
		}
		say("finished in " + (System.currentTimeMillis() - started) / 1000 + " s, " + failed.size() + " failed: " + failed);
		if (!failed.isEmpty()) throw new AssertionError("story: " + failed);
	}

	// ----------------------------------------------------------------

	private String now() {
		return ask(p -> Ending.describe(War.get(), p));
	}

	private boolean has(Feat f) {
		return ask(p -> {
			var a = p.getEntityWorld().getServer().getAdvancementLoader().get(com.doctornowhere.DoctorNowhereMod.id(f.id()));
			return a != null && p.getAdvancementTracker().getProgress(a).isDone();
		});
	}

	private void to(int site, double off) {
		server(p -> {
			var s = War.get().map.byId(site);
			War.get().world.getChunk((int) (s.x() + off) >> 4, s.z() >> 4);
			int y = War.get().world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) (s.x() + off), s.z());
			p.networkHandler.requestTeleport(s.x() + off + 0.5, Math.max(y, 63) + 1, s.z() + 0.5, 90, 0);
		});
	}

	private void fresh() {
		server(p -> {
			War.get().save.ending = new com.doctornowhere.war.WarSave.Ending();
			War.get().battles.clear();
			War.get().person(p).sawEnd = 0;
		});
		context.runOnClient(c -> c.setScreen(null));
	}

	private String screen() {
		return context.computeOnClient(c -> c.currentScreen == null ? "none" : c.currentScreen.getClass().getSimpleName());
	}

	/** Until it is over and the lines have been read, or nearly. */
	private void read(String name) {
		boolean film = false;
		for (int i = 0; i < 60 && !screen().equals("EpilogueScreen"); i++) {
			context.waitTicks(20);
			if (i == 6 || i == 15) shot(name + "_film" + i);
			film |= screen().equals("SceneScreen");
		}
		check(screen().equals("EpilogueScreen"), "there is nothing to read: " + screen());
		context.waitTicks(110);
		shot(name + "_first");
		context.waitTicks(420);
		shot(name + "_lines");
		say(name + ": film " + film + ", " + ask(p -> {
			for (int i = 0; i < p.getInventory().size(); i++) {
				var b = p.getInventory().getStack(i).get(net.minecraft.component.DataComponentTypes.WRITTEN_BOOK_CONTENT);
				if (b != null) return "the book: " + b.getPages(false).stream().map(net.minecraft.text.Text::getString).map(x -> x.replace("\n", " ")).toList();
			}
			return "no book";
		}));
		context.runOnClient(c -> c.setScreen(null));
	}

	private void steps() {
		run("gamemode survival", "attribute @s minecraft:max_health base set 400", "effect give @s minecraft:instant_health 1 20 true");
		server(p -> {
			War.get().person(p).tally.clear();
			War.get().person(p).seen.clear();
			War.get().person(p).bleeding = true;
			War.get().person(p).pointAt = War.get().map.nearest(p.getX(), p.getZ()).id();
			p.networkHandler.requestTeleport(p.getX() + 300, 200, p.getZ() + 300, 0, 0);
		});
		run("effect give @s minecraft:slow_falling 60 0 true", "item replace entity @s weapon.mainhand with doctor_nowhere:bandage 3");
		context.waitTicks(80);
		shot("bleeding");
		check(ask(p -> Story.first(p, War.get().person(p))) == Feat.BANDAGE, "he is not told about the bandage");
		context.getInput().holdKey(o -> o.useKey);
		context.waitTicks(90);
		context.getInput().releaseKey(o -> o.useKey);
		check(has(Feat.BANDAGE), "the bandage does not count: " + now());
		context.waitTicks(70);
		shot("to_the_lights");
		int town = ask(p -> War.get().person(p).pointAt);
		to(town, 6);
		settle(40);
		check(has(Feat.LIGHTS), "the town does not count: " + now());
		run("dn act goals");
		context.waitTicks(20);
		shot("goals_new");
		say("page: " + screen());
		context.runOnClient(c -> c.setScreen(null));
		// a chest, a gun, a night
		BlockPos chest = ask(p -> {
			for (BlockPos b : BlockPos.iterateOutwards(p.getBlockPos(), 60, 10, 60)) if (War.get().world.getBlockEntity(b) instanceof net.minecraft.block.entity.ChestBlockEntity && War.get().siteAt(p) != null) return b.toImmutable();
			return null;
		});
		check(chest != null, "a town without a chest");
		server(p -> War.get().theft(p, chest));
		run("give @s doctor_nowhere:rifle", "time set 13500");
		context.waitTicks(80);
		run("time set 23900");
		context.waitTicks(160);
		check(has(Feat.CHEST) && has(Feat.ARMED) && has(Feat.NIGHT), "chest " + has(Feat.CHEST) + " gun " + has(Feat.ARMED) + " night " + has(Feat.NIGHT) + "; " + now());
		server(p -> {
			for (int i = 0; i < 3; i++) War.get().person(p).seen.add(War.get().map.sites.get(i).id());
			War.get().person(p).standing.put(Faction.ALL[2].id, 41);
			Story.did(p, "work");
			Story.did(p, "mission");
			Story.did(p, "battle");
		});
		context.waitTicks(80);
		say("all ten: " + java.util.Arrays.stream(Feat.FIRST).map(f -> f + " " + has(f)).toList() + ", told " + ask(p -> War.get().person(p).told));
		check(java.util.Arrays.stream(Feat.FIRST).allMatch(this::has), "one of the first steps does not count");
		check(ask(p -> War.get().person(p).told), "nobody tells him how it can end");
		run("dn act goals");
		context.waitTicks(20);
		shot("goals_later");
		context.runOnClient(c -> {
			c.setScreen(null);
			c.setScreen(new net.minecraft.client.gui.screen.advancement.AdvancementsScreen(c.player.networkHandler.getAdvancementHandler()));
		});
		context.waitTicks(20);
		shot("advancements");
		context.runOnClient(c -> c.setScreen(null));
		int all = ask(p -> (int) p.getEntityWorld().getServer().getAdvancementLoader().getAdvancements().stream().filter(a -> a.id().getNamespace().equals("doctor_nowhere") && a.id().getPath().startsWith("war/")).count());
		say(all + " advancements are there");
		check(all == Feat.values().length, "some of the advancements did not load");
	}

	private void winning() {
		fresh();
		Faction side = Faction.LANTERN_GUARD;
		server(p -> War.get().person(p).faction = side.id);
		var foes = ask(p -> Ending.enemies(War.get(), side));
		say("against " + ask(p -> foes.stream().map(f -> f + " in " + War.get().map.byId(Ending.capital(War.get(), f)).name() + " (" + War.get().map.byId(Ending.capital(War.get(), f)).size() + ") " + (int) War.get().map.byId(Ending.capital(War.get(), f)).distance(p.getX(), p.getZ()) + " blocks away").toList()));
		check(foes.size() == 4, "not four of them");
		run("dn act goals push " + foes.get(0).ordinal());
		check(ask(p -> War.get().save.ending.push) < 0, "they march without a reason");
		server(p -> {
			for (int i = 0; i < 3; i++) Ending.job(p, side, foes.get(0));
			War.get().person(p).seen.add(Ending.capital(War.get(), foes.get(1)));
		});
		run("dn act goals");
		context.waitTicks(20);
		shot("goals_ripe");
		context.runOnClient(c -> c.setScreen(null));
		for (int i = 0; i < 4; i++) {
			int k = i, city = ask(p -> Ending.capital(War.get(), foes.get(k)));
			server(p -> {
				while (War.get().save.ending.ready.getOrDefault(side.ordinal() + ">" + foes.get(k).ordinal(), 0) < 3) Ending.job(p, side, foes.get(k));
				War.get().town(War.get().map.byId(city)).owner = foes.get(k).ordinal();
				War.get().town(War.get().map.byId(city)).overrun = false;
			});
			run("gamemode creative", "effect give @s minecraft:resistance infinite 4 true", "dn act goals push " + foes.get(k).ordinal());
			check(ask(p -> War.get().save.ending.push) == city, "nobody marches: " + now());
			to(city, 130);
			boolean on = false;
			for (int t = 0; t < 40 && !on; t++) {
				context.waitTicks(20);
				on = ask(p -> War.get().battles.containsKey(city) && War.get().save.ending.fighting);
			}
			check(on, "no battle at the capital: " + now());
			if (i == 0) { // the first time they are thrown back
				server(p -> War.get().battles.get(city).end(false));
				context.waitTicks(60);
				int left = ask(p -> War.get().save.ending.ready.getOrDefault(side.ordinal() + ">" + foes.get(0).ordinal(), 0));
				say("thrown back: jobs left over " + left + ", " + now());
				check(left == 1 && ask(p -> War.get().save.ending.push) < 0, "a lost attack is not over");
				server(p -> {
					for (int n = 0; n < 2; n++) Ending.job(p, side, foes.get(0));
				});
				run("dn act goals push " + foes.get(0).ordinal());
				on = false;
				for (int t = 0; t < 40 && !on; t++) {
					context.waitTicks(20);
					on = ask(p -> War.get().battles.containsKey(city) && War.get().save.ending.fighting);
				}
				check(on, "they do not try again: " + now());
			}
			context.waitTicks(100);
			server(p -> War.get().battles.get(city).end(true));
			context.waitTicks(30);
			check(ask(p -> War.get().owner(War.get().map.byId(city))) == side, "the capital has not changed hands");
			check(ask(p -> War.get().save.ending.beaten.getOrDefault(side.ordinal(), java.util.Set.of()).size()) == k + 1, "it does not count: " + now());
			check(ask(p -> com.doctornowhere.campaign.Campaign.peace(side, foes.get(k))), "they have not given up");
			say("  " + (i + 1) + " of 4: " + now());
			if (i == 1) {
				context.runOnClient(c -> c.setScreen(null));
				run("item replace entity @s weapon.mainhand with doctor_nowhere:war_map");
				server(p -> com.doctornowhere.survival.Life.open(p, "map"));
				context.waitTicks(120);
				shot("map_capitals");
			}
			context.runOnClient(c -> c.setScreen(null));
		}
		read("won");
		check(has(Feat.WON) && has(Feat.CAPITAL), "no bells");
		check(ask(p -> Ending.still() && com.doctornowhere.campaign.Campaign.peace(Faction.FREE_CAMPS, Faction.NINTH_DIVISION)), "they go on shooting");
		run("dn act goals");
		context.waitTicks(20);
		shot("goals_after");
		context.runOnClient(c -> c.setScreen(null));
		run("time add 11d");
		context.waitTicks(60);
		check(ask(p -> !Ending.still() && War.get().save.ending.over.isEmpty()), "it stays quiet for ever: " + now());
		say("and it begins again: " + ask(p -> War.get().save.news.get(War.get().save.news.size() - 1)));
	}

	private void table() {
		fresh();
		server(p -> War.get().person(p).faction = null);
		run("gamemode creative", "dn war end trust");
		int asked = 0;
		for (Faction f : Faction.ALL) {
			if (ask(p -> War.get().save.ending.place >= 0)) break;
			Integer at = ask(p -> War.get().map.sites.stream().filter(s -> War.get().owner(s) == f && !War.get().town(s).overrun).map(com.doctornowhere.war.WarMap.Site::id).findFirst().orElse(null));
			if (at == null) continue;
			to(at, 4);
			context.waitTicks(30);
			if (asked == 2) {
				run("dn act goals");
				context.waitTicks(20);
				shot("goals_ask");
				context.runOnClient(c -> c.setScreen(null));
			}
			run("dn act goals ask " + f.ordinal());
			context.waitTicks(3);
			boolean in = ask(p -> War.get().save.ending.table.contains(f.ordinal()));
			say("  " + f + ": " + in);
			if (in) asked++;
		}
		int place = ask(p -> War.get().save.ending.place);
		check(place >= 0, "they never meet: " + now());
		check(ask(p -> War.get().save.ending.over.isEmpty()), "it is over before anybody has met");
		to(place, 4);
		read("peace");
		check(has(Feat.PEACE), "no paper");
		check(ask(p -> Ending.still()), "they go on shooting");
	}

	private void question() {
		for (boolean lie : new boolean[]{true, false}) {
			fresh();
			run("gamemode survival", "time set 15000");
			server(p -> {
				War.get().person(p).scenes.add("arrived");
				War.get().person(p).scenes.remove("answered");
			});
			run("dn act goals rise"); // nobody has asked yet
			boolean asked = false;
			for (int i = 0; i < 80 && !asked; i++) {
				context.waitTicks(20);
				asked = screen().equals("ChoiceScreen");
			}
			check(asked, "it does not ask: " + now());
			check(ask(p -> War.get().save.ending.over.isEmpty()), "it takes an answer it has not asked for");
			context.waitTicks(20);
			if (lie) shot("question");
			context.runOnClient(c -> c.setScreen(null));
			run("dn act goals " + (lie ? "still" : "rise"));
			context.waitTicks(5);
			say("  " + now());
			check(ask(p -> Ending.asleep() == lie && Ending.risen() == !lie), lie ? "it does not lie down" : "it does not get up");
			read(lie ? "quiet" : "rise");
			check(has(lie ? Feat.QUIET : Feat.RISE), "nothing to show for it");
		}
	}

	private void losing() {
		fresh();
		Faction f = Faction.PALE_ROAD, by = Faction.COLLECTORS;
		run("gamemode creative");
		server(p -> {
			War war = War.get();
			war.person(p).faction = f.id;
			com.doctornowhere.war.WarMap.Site last = null;
			for (var s : war.map.sites) if (war.owner(s) == f) {
				last = s;
				war.town(s).owner = by.ordinal();
			}
			war.town(last).owner = f.ordinal();
			war.town(last).overrun = false;
			for (int i = 0; i < 3 && war.owner(last) == f; i++) war.resolve(last, by, true, true);
		});
		for (int i = 0; i < 30 && !screen().equals("EpilogueScreen"); i++) context.waitTicks(10);
		check(screen().equals("EpilogueScreen"), "nobody says anything");
		context.waitTicks(200);
		shot("lost");
		check(ask(p -> War.get().person(p).faction == null) && has(Feat.LOST), "he still belongs to them");
		check(ask(p -> War.get().save.ending.over.isEmpty()), "the war is over for everybody");
		context.runOnClient(c -> c.setScreen(null));
	}

	private void kept() {
		fresh();
		server(p -> {
			var e = War.get().save.ending;
			e.ready.put("3>7", 2);
			e.beaten.put(3, new java.util.TreeSet<>(List.of(2, 4)));
			e.table.add(5);
			e.over = "peace";
			e.ends = 2;
		});
		String back = ask(p -> {
			War.get().write();
			var s = com.doctornowhere.war.WarSave.load(p.getEntityWorld().getServer().getSavePath(net.minecraft.util.WorldSavePath.ROOT).resolve("doctor_nowhere_war.json"));
			return s.ending.ready + " " + s.ending.beaten + " " + s.ending.table + " " + s.ending.over + " " + s.ending.ends + " tally " + s.person(p.getUuid()).tally.size() + " beaten by a number: " + s.ending.beaten.get(3).contains(4);
		});
		say(back);
		check(back.contains("{3>7=2} {3=[2, 4]} [5] peace 2") && back.endsWith("true"), "it is forgotten");
		fresh();
	}
}
