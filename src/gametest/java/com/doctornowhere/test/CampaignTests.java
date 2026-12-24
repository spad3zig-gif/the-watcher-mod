package com.doctornowhere.test;

import com.doctornowhere.campaign.Army;
import com.doctornowhere.campaign.Campaign;
import com.doctornowhere.campaign.CampaignSave;
import com.doctornowhere.campaign.City;
import com.doctornowhere.campaign.Engagement;
import com.doctornowhere.campaign.Formation;
import com.doctornowhere.campaign.Group;
import com.doctornowhere.campaign.Mind;
import com.doctornowhere.campaign.Officer;
import com.doctornowhere.campaign.PlayerFactions;
import com.doctornowhere.campaign.Squad;
import com.doctornowhere.campaign.Trooper;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.doctornowhere.war.WarSave;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.entity.Entity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.Heightmap;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;

/** Armies: as numbers, as people, and going from one to the other and back without losing anybody. */
@SuppressWarnings("UnstableApiUsage")
public class CampaignTests implements FabricClientGameTest {
	private interface Part {
		void run() throws Exception;
	}

	private ClientGameTestContext context;
	private TestSingleplayerContext game;
	private final List<String> failed = new ArrayList<>();
	private double[] field;
	/** Only these parts, when trying something out. */
	private String[] some = {};

	private static void check(boolean ok, String what) {
		if (!ok) throw new AssertionError(what);
	}

	private static void say(String s) {
		System.out.println("[campaign-test] " + s);
	}

	private void part(String name, Part p) {
		if (some.length > 0 && java.util.Arrays.stream(some).noneMatch(name::contains)) return;
		long t = System.currentTimeMillis();
		try {
			p.run();
			say(name + ": ok, " + (System.currentTimeMillis() - t) / 1000 + " s");
		} catch (Throwable e) {
			failed.add(name + ": " + e.getMessage());
			say(name + ": FAILED: " + e);
			e.printStackTrace(System.out);
			context.takeScreenshot("campaign_failed_" + name.replace(' ', '_'));
		}
	}

	private static ServerPlayerEntity player(net.minecraft.server.MinecraftServer s) {
		return s.getPlayerManager().getPlayerList().get(0);
	}

	private void server(java.util.function.Consumer<ServerPlayerEntity> what) {
		game.getServer().runOnServer(s -> what.accept(player(s)));
	}

	private <T> T ask(java.util.function.Function<ServerPlayerEntity, T> what) {
		return game.getServer().computeOnServer(s -> what.apply(player(s)));
	}

	private void run(String... list) {
		for (String c : list) game.getServer().runCommand("execute as @p at @s run " + c);
	}

	private void as(String who, String c) {
		game.getServer().runCommand("execute as " + who + " at @s run " + c);
	}

	private void look(double x, double y, double z, double tx, double ty, double tz) {
		server(p -> {
			double dx = tx - x, dy = ty - y - 1.62, dz = tz - z;
			p.networkHandler.requestTeleport(x, y, z, (float) Math.toDegrees(Math.atan2(-dx, dz)), (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))));
		});
	}

	private void settle(int ticks) {
		context.waitTicks(ticks);
		for (int i = 0; i < 24 && !context.computeOnClient(c -> c.worldRenderer.isTerrainRenderComplete()); i++) context.waitTicks(10);
	}

	private double ms() {
		return game.getServer().computeOnServer(s -> s.getAverageTickTime() * 1.0);
	}

	private void shot(String name) {
		context.takeScreenshot("campaign_" + name);
	}

	// ----------------------------------------------------------------

	/** Everybody of an engagement, in the records and on the ground. */
	private record Census(int a, int b, int lostA, int lostB, int startedA, int startedB, int ground, int twice, int strangers, String how) {
		boolean adds() {
			return a + lostA == startedA && b + lostB == startedB && twice == 0 && strangers == 0;
		}

		@Override
		public String toString() {
			return a + " and " + lostA + " gone of " + startedA + "; " + b + " and " + lostB + " gone of " + startedB + "; on the ground " + ground + (twice > 0 ? ", " + twice + " TWICE" : "") + (strangers > 0 ? ", " + strangers + " IN NO LIST" : "") + how;
		}
	}

	private static List<SoldierEntity> lent(ServerWorld w) {
		List<SoldierEntity> out = new ArrayList<>();
		for (Entity e : w.iterateEntities()) if (e instanceof SoldierEntity s && s.site == SoldierEntity.CAMPAIGN && s.isAlive() && s.army >= 0) out.add(s);
		return out;
	}

	private static int size(Campaign c, Engagement.Side s) {
		int n = 0;
		for (int id : s.armies) if (c.army(id) != null) n += c.army(id).size();
		return n;
	}

	private static Set<Integer> ids(Campaign c, Engagement.Side s) {
		Set<Integer> out = new HashSet<>();
		for (int id : s.armies) if (c.army(id) != null) for (Squad q : c.army(id).squads) for (int i = 0; i < q.size(); i++) check(out.add(Trooper.id(q.men.get(i))), "the same person is in two squads");
		return out;
	}

	private static Census census(ServerPlayerEntity p, Engagement e) {
		Campaign c = Campaign.get();
		int twice = 0, strangers = 0, ground = 0;
		Set<Integer> seen = new HashSet<>();
		for (SoldierEntity s : lent(War.get().world)) {
			ground++;
			if (!seen.add(s.trooper)) twice++;
			Army a = c.army(s.army);
			if (a == null || a.with(s.trooper) == null) strangers++;
		}
		return new Census(size(c, e.a), size(c, e.b), e.a.dead + e.a.captured, e.b.dead + e.b.captured, e.a.started + e.a.arrived, e.b.started + e.b.arrived, ground, twice, strangers, ", " + e.a.formation + "/" + e.a.action + " " + (int) e.a.morale + " against " + e.b.formation + "/" + e.b.action + " " + (int) e.b.morale + (e.over ? ", over, won by " + e.winner : ""));
	}

	private static Engagement last() {
		List<Engagement> l = Campaign.get().save.fights;
		return l.isEmpty() ? null : l.get(l.size() - 1);
	}

	/** Two sides somewhere nobody is. */
	private static Engagement far(int n, int m, int k) {
		Campaign c = Campaign.get();
		WarMap.Site s = c.war.map.sites.get(0);
		Army a = c.raise(Faction.at(k % 15), s, n), b = c.raise(Faction.at((k + 7) % 15), s, m);
		a.x = b.x = 200000 + k * 4000;
		a.z = 200000;
		b.z = 200060;
		return c.meet(a, b);
	}

	private void clear() {
		server(p -> {
			Campaign c = Campaign.get();
			for (Engagement e : List.copyOf(c.save.fights)) {
				if (e.field != null) e.field.leave();
				e.field = null;
			}
			c.save.fights.clear();
			for (Army a : List.copyOf(c.save.armies)) c.disband(a);
			check(lent(War.get().world).isEmpty(), "people were left standing");
		});
	}

	@Override
	public void runTest(ClientGameTestContext c0) {
		String only = System.getenv("WATCHER_ONLY");
		if (only != null && !only.isEmpty() && !only.startsWith("campaign")) return;
		if (only != null && only.contains(":")) some = only.substring(only.indexOf(':') + 1).split(",");
		context = c0;
		long started = System.currentTimeMillis();
		DnConfig.Campaign first = new DnConfig.Campaign();
		context.runOnClient(c -> {
			DnConfig.get().graphics.apply("medium");
			DnConfig.get().progression.enableRandomEvents = false;
			DnConfig.get().accessibility.noExtraDarkness = true;
			DnConfig.get().survival.opening = false;
			DnConfig.get().campaign = new DnConfig.Campaign();
			c.options.getViewDistance().setValue(8);
		});
		TestWorldSave save;
		int[] keep = new int[8];
		Map<Integer, String> before = new HashMap<>();
		boolean pack = Boolean.getBoolean("watcher.skipDedicated"); // beside other people's mods
		try (TestSingleplayerContext g = pack ? Worlds.create(context) : context.worldBuilder().setUseConsistentSettings(false).adjustSettings(w -> {
			w.setSeed("4242");
			w.setCheatsEnabled(true);
		}).create()) {
			game = g;
			save = g.getWorldSave();
			settle(60);
			run("gamerule send_command_feedback false", "gamerule spawn_mobs false", "gamerule advance_time false", "gamerule advance_weather false", "time set 5000", "weather clear", "gamemode creative", "dn war sky clear");
			part("defaults", () -> {
				check(first.enabled && !first.playerRanks && !first.playerCommand && !first.playerFactions, "ranks, leading and player factions have to be off");
				check(ask(p -> Campaign.get() != null), "there is no campaign");
				say(ask(p -> Campaign.get().describe()));
			});
			part("settings", this::settings);
			part("shapes", this::shapes);
			part("an hour of war", this::war);
			part("a town", this::town);
			part("organisation", this::organisation);
			part("officers", this::officers);
			part("numbers", this::numbers);
			part("benchmark", this::benchmark);
			part("the open field", this::field);
			part("to and fro", this::toAndFro);
			part("less when it is slow", this::slower);
			part("a thousand a side", this::thousand);
			part("formations on the ground", this::formations);
			part("on the road", this::road);
			part("reinforcements", this::help);
			part("players", this::players);
			part("new houses", this::houses);
			part("treaties", this::treaties);
			part("tanks in the open", this::wheels);
			part("spoken orders", this::orders);
			part("the map", this::map);
			part("the war room", this::room);
			if (pack) {
				say("things that failed and were skipped: " + com.doctornowhere.util.Guard.failed());
				say("with the whole pack: finished in " + (System.currentTimeMillis() - started) / 1000 + " s, " + failed.size() + " failed: " + failed);
				context.waitTicks(40);
				Runtime.getRuntime().halt(failed.isEmpty() ? 0 : 1);
			}
			part("before the restart", () -> {
				clear();
				go();
				run("campaign fight ninth_division 120 salt_republic 110");
				context.waitTicks(260);
				Engagement e = ask(p -> last());
				check(ask(p -> e.field != null), "nobody is on the ground");
				shot("before_restart");
				server(p -> {
					Campaign c = Campaign.get();
					Engagement o = far(300, 280, 3);
					for (int i = 0; i < 20; i++) o.step(c, new Random(5));
					keep[2] = o.id;
					keep[0] = e.id;
				});
			});
		}
		// what the file says is what has to be there again
		CampaignSave[] file = new CampaignSave[1];
		part("the file", () -> {
			java.nio.file.Path f = save.getSaveDirectory().resolve("doctor_nowhere_campaign.json");
			String s = java.nio.file.Files.readString(f);
			file[0] = new com.google.gson.Gson().fromJson(s, CampaignSave.class);
			say("the file has " + s.length() / 1024 + " kB for " + file[0].armies.size() + " armies and " + file[0].cities.size() + " towns, version " + file[0].version);
			check(file[0].version == CampaignSave.VERSION, "no version");
		});
		try (TestSingleplayerContext g = save.open()) {
			game = g;
			context.waitTicks(2);
			part("after the restart", () -> {
				Map<Integer, Integer> now = ask(p -> {
					Map<Integer, Integer> m = new HashMap<>();
					for (Army a : Campaign.get().save.armies) m.put(a.id, a.size());
					return m;
				});
				int people = 0;
				for (Army a : file[0].armies) {
					check(now.containsKey(a.id), "the " + a.name + " is gone");
					people += a.size();
				}
				check(people > 700, "only " + people + " in the file");
				String text = ask(p -> {
					Campaign c = Campaign.get();
					StringBuilder b = new StringBuilder();
					for (int id : new int[]{keep[0], keep[2]}) {
						Engagement e = c.fight(id), o = null;
						for (Engagement k : file[0].fights) if (k.id == id) o = k;
						check(e != null && o != null, "a battle is gone");
						check(e.a.formation == o.a.formation || e.steps > o.steps, "another formation");
						for (Army a : file[0].armies) if (a.engagement == id) {
							Army q = c.army(a.id);
							check(q.commander == a.commander && c.officer(q.commander).name.equals(file[0].officers.get(a.commander).name), "somebody else is in command");
							check(q.squads.size() == a.squads.size(), "other squads");
							Set<Integer> was = new HashSet<>();
							for (Squad s : a.squads) for (int i = 0; i < s.size(); i++) was.add(Trooper.id(s.men.get(i)));
							for (Squad s : q.squads) for (int i = 0; i < s.size(); i++) check(was.contains(Trooper.id(s.men.get(i))), "somebody new");
						}
						b.append(census(p, e)).append("\n");
						check(census(p, e).adds(), "the numbers do not add up after the restart: " + census(p, e));
					}
					return b.toString();
				});
				say(text);
				check(ask(p -> Campaign.get().save.clock) >= file[0].clock && file[0].clock > 60 && file[0].steps > 1000, "the clock starts again: " + file[0].clock);
				settle(60);
				context.waitTicks(260);
				check(ask(p -> Campaign.get().fight(keep[0]) == null || Campaign.get().fight(keep[0]).field != null || Campaign.get().fight(keep[0]).over), "the battle in front of the player did not go on");
				Census c = ask(p -> Campaign.get().fight(keep[0]) == null ? null : census(p, Campaign.get().fight(keep[0])));
				say("and it goes on: " + c);
				check(c == null || c.twice == 0 && c.strangers == 0, "people twice: " + c);
				shot("after_restart");
			});
			part("switched off", () -> {
				run("campaign set enabled off");
				context.waitTicks(30);
				check(ask(p -> Campaign.get() == null), "still there");
				run("campaign set enabled on");
				context.waitTicks(5);
				check(ask(p -> Campaign.get() != null), "it did not come back");
			});
		}
		part("a world from 0.15.1", () -> { // fifteen sides and no campaign: what that version leaves behind
			java.nio.file.Path w = save.getSaveDirectory().resolve("doctor_nowhere_war.json"), k = save.getSaveDirectory().resolve("doctor_nowhere_campaign.json");
			java.nio.file.Files.deleteIfExists(k);
			com.google.gson.JsonObject o = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(w)).getAsJsonObject();
			com.google.gson.JsonArray all = o.getAsJsonArray("sides"), old = new com.google.gson.JsonArray();
			for (int i = 0; i < 15; i++) old.add(all.get(i));
			old.get(3).getAsJsonObject().addProperty("name", "The Old Ninth");
			o.add("sides", old);
			Map<Integer, Integer> owner = new HashMap<>();
			for (var e : o.getAsJsonObject("towns").entrySet()) owner.put(Integer.parseInt(e.getKey()), e.getValue().getAsJsonObject().get("owner").getAsInt());
			java.nio.file.Files.writeString(w, o.toString());
			try (TestSingleplayerContext g = save.open()) {
				game = g;
				settle(60);
				context.waitTicks(100);
				String s = ask(p -> {
					War war = War.get();
					int same = 0;
					for (var e : owner.entrySet()) if (war.map.byId(e.getKey()) != null && war.town(war.map.byId(e.getKey())).owner == e.getValue()) same++;
					return same + " of " + owner.size() + " towns, " + war.save.sides.length + " sides, " + War.title(Faction.NINTH_DIVISION) + ", " + Campaign.get().save.cities.size() + " cities";
				});
				say("an old world: " + s);
				check(s.startsWith(owner.size() + " of " + owner.size() + " towns, " + Faction.EVERY.length + " sides, The Old Ninth, 361"), "the old world is not the same: " + s);
				run("campaign fight ninth_division 60 salt_republic 60");
				context.waitTicks(200);
				check(ask(p -> last() != null), "no battle in an old world");
				server(p -> com.doctornowhere.survival.Life.open(p, "map"));
				context.waitTicks(20);
				context.runOnClient(c -> c.setScreen(null));
			}
		});
		part("a broken file", () -> {
			java.nio.file.Path f = save.getSaveDirectory().resolve("doctor_nowhere_campaign.json");
			java.nio.file.Files.writeString(f, "{\"version\":1,\"armies\":[{\"id\":");
			try (TestSingleplayerContext g = save.open()) {
				game = g;
				context.waitTicks(60);
				String s = ask(p -> Campaign.get() == null ? "none" : Campaign.get().save.armies.size() + " armies, " + Campaign.get().save.cities.size() + " towns");
				say("with half a file: " + s);
				check(s.startsWith("0 armies") && !s.contains(" 0 towns"), "it did not start over: " + s);
				check(java.nio.file.Files.exists(f.resolveSibling("doctor_nowhere_campaign.json.broken")), "the old file is gone");
			}
		});
		say("things that failed and were skipped: " + com.doctornowhere.util.Guard.failed());
		say("finished in " + (System.currentTimeMillis() - started) / 1000 + " s, " + failed.size() + " failed: " + failed);
		DnConfig.load();
		if (!failed.isEmpty() || !com.doctornowhere.util.Guard.failed().isEmpty()) throw new AssertionError("campaign: " + failed + " " + com.doctornowhere.util.Guard.failed());
	}

	// ----------------------------------------------------------------

	private void settings() {
		DnConfig.Campaign c = new DnConfig.Campaign();
		c.maxArmySize = 999999;
		c.maxActiveSoldiers = -4;
		c.formations = "nonsense";
		c.announcements = null;
		c.aggression = Double.NaN;
		c.sanitize();
		check(c.maxArmySize == 1000 && c.maxActiveSoldiers == 8 && c.formations.equals("auto") && c.announcements.equals("all"), "nonsense got through");
		check(!(c.aggression != c.aggression), "NaN got through");
		run("campaign set maxArmySize 1000", "campaign set formations wedge");
		check(DnConfig.get().campaign.maxArmySize == 1000 && DnConfig.get().campaign.formations.equals("wedge"), "the command did nothing");
		run("campaign set formations auto", "campaign set nonsense 4", "campaign set maxArmySize many");
		check(DnConfig.get().campaign.maxArmySize == 1000, "a word is not a number");
	}

	private void shapes() {
		for (Formation f : Formation.values()) for (int n : new int[]{1, 4, 8, 10, 12}) {
			double w0 = 0, w1 = 0, d0 = 0, d1 = 0;
			List<double[]> all = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				double[] p = f.place(i, n);
				for (double[] q : all) check(Math.hypot(p[0] - q[0], p[1] - q[1]) > 0.9, f + " puts two people in one place with " + n);
				all.add(p);
				w0 = Math.min(w0, p[0]);
				w1 = Math.max(w1, p[0]);
				d0 = Math.min(d0, p[1]);
				d1 = Math.max(d1, p[1]);
			}
			if (n == 10) {
				say(f + ": " + String.format("%.1f wide, %.1f deep", w1 - w0, d1 - d0));
				if (f == Formation.LINE || f == Formation.SKIRMISH) check(w1 - w0 > (d1 - d0) * 2, f + " is not a line");
				if (f == Formation.COLUMN) check(d1 - d0 > (w1 - w0) * 3, "a column is long");
			}
		}
	}

	private void organisation() {
		DnConfig.get().campaign.maxArmySize = 1000;
		say(ask(p -> {
			Campaign c = Campaign.get();
			StringBuilder b = new StringBuilder("tiers:");
			int was = -1;
			for (int n : new int[]{24, 120, 400, 1000}) {
				Army a = c.raise(Faction.NINTH_DIVISION, c.war.map.sites.get(0), n);
				check(a.size() == n, n + " became " + a.size());
				check(a.tier > was, "an army of " + n + " is organised like a smaller one");
				was = a.tier;
				check(c.officer(a.commander) != null, "nobody leads it");
				for (Group g : a.groups) check(c.officer(g.officer) != null, "nobody leads the " + g.name);
				int kept = 0;
				for (Squad s : a.squads) {
					check(s.size() > 0 && s.size() <= 12, "a squad of " + s.size());
					check(a.groups.isEmpty() || s.group >= 0 && s.group < a.groups.size(), "a squad that belongs to nothing");
					if (s.reserve) kept++;
				}
				check(kept > 0 && kept < a.squads.size(), kept + " squads in reserve of " + a.squads.size());
				b.append(" ").append(n).append(" people: tier ").append(a.tier).append(", ").append(a.squads.size()).append(" squads, ").append(a.groups.size()).append(" groups;");
				// half of it is gone: it is organised again, and nobody is lost by that
				for (Squad s : a.squads) while (s.size() > 3) s.men.remove(0);
				int left = a.size(), squads = a.squads.size();
				c.sort(a);
				check(a.size() == left, "sorting lost " + (left - a.size()));
				check(a.squads.size() < squads, "the squads were not put together");
				c.save.officers.remove(a.commander);
				c.sort(a);
				check(c.officer(a.commander) != null, "nobody took over");
				c.disband(a);
			}
			return b.toString();
		}));
	}

	private void officers() {
		Random r = new Random(7);
		Officer hot = Officer.born(1, 50, 0, r), cold = Officer.born(2, 50, 0, r);
		hot.aggression = hot.bravery = 95;
		hot.caution = 10;
		cold.aggression = cold.bravery = 15;
		cold.caution = 95;
		hot.intelligence = cold.intelligence = hot.experience = cold.experience = 60;
		Mind.Situation even = new Mind.Situation(1, 60, 60, 80, 0.8, 0.2, false, false, 0.2, 30), more = new Mind.Situation(2.2, 70, 50, 80, 0.9, 0.1, false, false, 0.2, 30), fewer = new Mind.Situation(0.5, 45, 75, 40, 0.8, 0.2, false, false, 0.2, 30);
		for (Object[] k : new Object[][]{{"even", even}, {"stronger", more}, {"weaker", fewer}}) for (Officer o : List.of(hot, cold)) {
			Map<Formation, Integer> f = new EnumMap<>(Formation.class);
			Map<Mind.Action, Integer> a = new EnumMap<>(Mind.Action.class);
			for (int i = 0; i < 400; i++) {
				f.merge(Mind.formation(o, Faction.FREE_CAMPS, (Mind.Situation) k[1], Formation.LINE, r), 1, Integer::sum);
				a.merge(Mind.action(o, (Mind.Situation) k[1], r), 1, Integer::sum);
			}
			say(k[0] + ", " + (o == hot ? "a fierce one" : "a careful one") + ": " + f + " " + a);
			if (k[1] == even) (o == hot ? a : f).size();
		}
		int press = 0, pressed = 0, lineHot = 0, lineCold = 0, ring = 0;
		for (int i = 0; i < 400; i++) {
			if (Mind.action(hot, even, r) == Mind.Action.PRESS) press++;
			if (Mind.action(cold, even, r) == Mind.Action.PRESS) pressed++;
			if (Mind.formation(hot, Faction.FREE_CAMPS, even, Formation.LINE, r) == Formation.LINE) lineHot++;
			if (Mind.formation(cold, Faction.FREE_CAMPS, even, Formation.LINE, r) == Formation.LINE) lineCold++;
			if (Mind.formation(hot, Faction.HEARTHLESS, more, Formation.LINE, r) == Formation.ENCIRCLE) ring++;
		}
		check(press > pressed + 60, "a fierce commander attacks no more than a careful one: " + press + " and " + pressed);
		check(lineCold > lineHot + 60, "a careful commander stands no more than a fierce one: " + lineCold + " and " + lineHot);
		check(ring > 60, "nobody ever surrounds anybody: " + ring);
	}

	/** Battles nobody sees. */
	private void numbers() {
		int[] wins = new int[2];
		Set<Formation> used = new TreeSet<>();
		int changes = 0, longest = 0, shortest = 9999;
		for (int i = 0; i < 24; i++) {
			int k = i;
			int[] out = ask(p -> {
				Campaign c = Campaign.get();
				Engagement e = far(40 + k * 12, 40 + k * 12, k);
				Set<Integer> a0 = ids(c, e.a);
				Random r = new Random(k);
				while (!e.over && e.steps < 4000) {
					e.step(c, r);
					used.add(e.a.formation);
					used.add(e.b.formation);
					int left = size(c, e.a);
					if (!e.over) check(left + e.a.dead == e.a.started && size(c, e.b) + e.b.dead == e.b.started, "somebody vanished: " + left + " + " + e.a.dead + " of " + e.a.started);
				}
				check(e.over, "it never ends");
				for (int id : e.a.armies) if (c.army(id) != null) for (Squad q : c.army(id).squads) for (int j = 0; j < q.size(); j++) check(a0.contains(Trooper.id(q.men.get(j))), "somebody new");
				check(e.a.dead + e.b.dead > 3, "nobody died");
				return new int[]{e.winner, e.steps, e.a.changes + e.b.changes, e.a.dead, e.b.dead};
			});
			wins[out[0] - 1]++;
			changes += out[2];
			longest = Math.max(longest, out[1]);
			shortest = Math.min(shortest, out[1]);
			if (i % 6 == 0) say((40 + i * 12) + " against as many: " + out[1] * 2 / 60.0 + " minutes, " + out[3] + " and " + out[4] + " dead");
		}
		say("24 even battles: " + wins[0] + " and " + wins[1] + " won, " + shortest * 2 / 60 + " to " + longest * 2 / 60 + " minutes, " + changes + " changes of formation, used " + used);
		check(wins[0] > 3 && wins[1] > 3, "one side always wins");
		check(used.size() >= 4, "only " + used);
		check(changes > 24, "nobody ever changes anything");
		int strong = ask(p -> {
			int n = 0;
			for (int i = 0; i < 12; i++) {
				Engagement e = far(180, 70, i);
				Random r = new Random(i);
				while (!e.over && e.steps < 4000) e.step(Campaign.get(), r);
				if (e.winner == 1) n++;
			}
			return n;
		});
		check(strong >= 10, "180 beat 70 only " + strong + " times of 12");
		clear();
	}

	private void benchmark() {
		Runtime rt = Runtime.getRuntime();
		say("measured on " + rt.availableProcessors() + " processors with " + rt.maxMemory() / 1048576 + " MB, " + System.getProperty("java.version"));
		for (int[] k : new int[][]{{50, 1}, {200, 1}, {1000, 1}, {200, 10}, {1000, 6}}) {
			String s = ask(p -> {
				Campaign c = Campaign.get();
				System.gc();
				long m0 = rt.totalMemory() - rt.freeMemory();
				List<Engagement> all = new ArrayList<>();
				for (int i = 0; i < k[1]; i++) all.add(far(k[0], k[0], i));
				System.gc();
				long m1 = rt.totalMemory() - rt.freeMemory(), t = System.nanoTime(), worst = 0;
				int n = 0;
				Random r = new Random(3);
				for (int i = 0; i < 100; i++) for (Engagement e : all) if (!e.over) {
					long q = System.nanoTime();
					e.step(c, r);
					worst = Math.max(worst, System.nanoTime() - q);
					n++;
				}
				double each = (System.nanoTime() - t) / 1000.0 / Math.max(1, n);
				return k[1] + " battles of " + k[0] + " against " + k[0] + ": " + String.format("%.0f microseconds for two seconds of one of them (%.0f at worst), so %.3f ms a tick for all of them; %.1f MB", each, worst / 1000.0, each * k[1] / 40 / 1000, (m1 - m0) / 1048576.0);
			});
			say(s);
			clear();
		}
	}

	// ----------------------------------------------------------------

	/** Somewhere without a town, a wood on a cliff or a lake. */
	private void go() {
		if (field == null) field = ask(p -> {
			ServerWorld w = War.get().world;
			double[] best = null;
			double least = 1e9;
			Random r = new Random(11);
			for (int i = 0; i < 700 && least > 4; i++) {
				int x = (int) p.getX() + r.nextInt(3000) - 1500, z = (int) p.getZ() + r.nextInt(3000) - 1500;
				WarMap.Site s = War.get().map.nearest(x, z);
				if (s != null && s.distance(x, z) < s.size().radius + 130) continue;
				int lo = 999, hi = -999;
				for (int a = -2; a <= 2; a++) for (int b = -2; b <= 2; b++) {
					int y = w.getChunkManager().getChunkGenerator().getHeight(x + a * 14, z + b * 14, Heightmap.Type.OCEAN_FLOOR_WG, w, w.getChunkManager().getNoiseConfig());
					lo = Math.min(lo, y);
					hi = Math.max(hi, y);
				}
				if (lo < 64) continue;
				double v = hi - lo + (w.getChunkManager().getChunkGenerator().getBiomeSource().getBiome(x >> 2, 20, z >> 2, w.getChunkManager().getNoiseConfig().getMultiNoiseSampler()).getIdAsString().matches(".*(plains|meadow|desert|savanna|snowy_plains|beach).*") ? 0 : 25);
				if (v < least) {
					least = v;
					best = new double[]{x, hi, z};
				}
			}
			say("the field is at " + (int) best[0] + " " + (int) best[1] + " " + (int) best[2] + ", " + least + " between its highest and its lowest");
			return best;
		});
		// the lines form 48 blocks in front of whoever asks for them
		look(field[0], field[1] + 9, field[2] - 48, field[0], field[1] + 1, field[2]);
		run("gamemode creative");
		server(p -> {
			p.getAbilities().flying = true;
			p.sendAbilitiesUpdate();
		});
		settle(80);
	}

	private void field() {
		clear();
		run("campaign set maxActiveSoldiers 90");
		go();
		run("campaign fight ninth_division 70 salt_republic 70");
		context.waitTicks(230);
		Engagement e = ask(p -> last());
		check(e != null, "there is no battle");
		double worst = 0, sum = 0;
		int n = 0, most = 0, dead = 0;
		Set<Formation> used = new TreeSet<>();
		Set<Mind.Action> acts = new TreeSet<>();
		for (int i = 0; i < 150; i++) {
			context.waitTicks(20);
			Census c = ask(p -> census(p, e));
			boolean over = ask(p -> e.over);
			if (!over) check(c.adds(), "after " + i + " s: " + c);
			check(c.twice == 0 && c.strangers == 0, "after " + i + " s: " + c);
			check(c.ground <= 94, "too many on the ground: " + c.ground);
			most = Math.max(most, c.ground);
			dead = Math.max(dead, c.lostA + c.lostB);
			used.add(ask(p -> e.a.formation));
			used.add(ask(p -> e.b.formation));
			acts.add(ask(p -> e.a.action));
			acts.add(ask(p -> e.b.action));
			double m = ms();
			sum += m;
			n++;
			worst = Math.max(worst, m);
			if (i % 12 == 0) say("field " + i + " s: " + c + String.format(", %.1f ms", m));
			if (i == 1 || i == 12 || i == 30 || i == 60 || i == 90) shot("field_" + i);
			if (i == 30) look(field[0] - 22, field[1] + 5, field[2] - 26, field[0] + 6, field[1] + 1, field[2]);
			if (over) {
				say("it is over after " + i + " s: " + c);
				break;
			}
		}
		say("fought by people: " + most + " on the ground at most, " + dead + " gone, formations " + used + ", " + acts + String.format(", %.1f ms a tick on average, %.1f at worst", sum / n, worst));
		check(most >= 50, "only " + most + " people on the ground");
		check(dead > 10, "only " + dead + " fell");
		say(ask(p -> Campaign.get().describe()));
		context.waitTicks(300);
		check(ask(p -> e.over ? lent(War.get().world).size() : 0) < 30, "they never leave");
	}

	/** Away, and back, and away. */
	private void toAndFro() {
		clear();
		go();
		run("campaign fight lantern_guard 160 black_orchard 150");
		context.waitTicks(230);
		Engagement e = ask(p -> last());
		int turns = 0;
		for (int i = 0; i < 6 && !ask(p -> e.over); i++) {
			Set<Integer> was = ask(p -> ids(Campaign.get(), e.a));
			check(ask(p -> e.field != null), "nobody is on the ground, time " + i);
			String led = ask(p -> Campaign.get().army(e.a.armies.get(0)).name + Campaign.get().army(e.a.armies.get(0)).commander);
			Census near = ask(p -> census(p, e));
			look(field[0] + 420, field[1] + 60, field[2], field[0], field[1], field[2]);
			context.waitTicks(230);
			Census c = ask(p -> census(p, e));
			say("away " + i + ": " + near + " -> " + c);
			if (ask(p -> e.over)) break;
			check(c.ground == 0, c.ground + " people are still standing there");
			check(c.adds(), "gone on the way out: " + c);
			check(ask(p -> e.field == null), "it is still in front of somebody");
			Set<Integer> now = ask(p -> ids(Campaign.get(), e.a));
			check(was.containsAll(now), "somebody new after " + i);
			int steps = ask(p -> e.steps);
			context.waitTicks(100);
			check(ask(p -> e.over || e.steps > steps), "it stands still while nobody is there");
			go();
			for (int k = 0; k < 24 && ask(p -> lent(War.get().world).size()) <= 20; k++) context.waitTicks(20); // the land comes back first
			context.waitTicks(40);
			Census back = ask(p -> census(p, e));
			say("back " + i + ": " + back);
			if (ask(p -> e.over)) break;
			check(back.adds(), "gone on the way in: " + back);
			check(back.ground > 20, "only " + back.ground + " came back");
			check(ask(p -> (Campaign.get().army(e.a.armies.get(0)).name + Campaign.get().army(e.a.armies.get(0)).commander)).length() > 0 && led != null, "no leader");
			turns++;
		}
		check(turns >= 2, "it was over after " + turns);
		// leaving and coming back every second must not make it flicker
		int[] flips = {0};
		boolean[] on = {ask(p -> e.field != null)};
		for (int i = 0; i < 12 && !ask(p -> e.over); i++) {
			look(field[0] + (i % 2 == 0 ? 170 : 100), field[1] + 40, field[2], field[0], field[1], field[2]);
			context.waitTicks(20);
			boolean is = ask(p -> e.field != null);
			if (is != on[0]) flips[0]++;
			on[0] = is;
		}
		say("walking in and out of range twelve times changed it " + flips[0] + " times");
		check(flips[0] <= 2, "it flickers: " + flips[0]);
	}

	private void slower() {
		clear();
		go();
		run("campaign fight ninth_division 100 salt_republic 100");
		context.waitTicks(240);
		int all = ask(p -> Campaign.get().active());
		run("campaign set adaptive off");
		context.waitTicks(25);
		run("campaign set adaptive on", "campaign detail 1");
		context.waitTicks(400);
		Engagement e = ask(p -> last());
		int less = ask(p -> Campaign.get().active());
		Census c = ask(p -> census(p, e));
		say("with everything " + all + " on the ground, with the least " + less + ": " + c);
		check(ask(p -> e.over) || c.adds(), "people were lost by it: " + c);
		check(less < all * 0.65, "it does not get any less: " + all + " and " + less);
		check(ask(p -> Campaign.get().load.level()) >= 3, "it changed its mind at once");
		run("campaign detail 5");
	}

	/** The most there can be, with ten more battles going on elsewhere. */
	private void thousand() {
		clear();
		DnConfig.get().campaign.maxArmySize = 1000;
		go();
		for (int most : new int[]{70, 150, 250}) {
			run("campaign set maxActiveSoldiers " + most);
			clear();
			server(p -> {
				for (int i = 0; i < 10; i++) far(200, 200, i);
			});
			run("campaign fight ironmouth_union 1000 drowned_fleet 1000");
			Engagement e = ask(p -> last());
			context.waitTicks(300);
			double sum = 0, worst = 0;
			int n = 0, seen = 0;
			for (int i = 0; i < 20; i++) {
				context.waitTicks(20);
				double m = ms();
				sum += m;
				worst = Math.max(worst, m);
				n++;
				Census c = ask(p -> census(p, e));
				seen = Math.max(seen, c.ground);
				check(ask(p -> e.over) || c.adds(), "at " + most + ": " + c);
			}
			int entities = ask(p -> {
				int k = 0;
				for (Entity x : War.get().world.iterateEntities()) k++;
				return k;
			});
			long used = (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / 1048576;
			say("1000 against 1000 with at most " + most + " on the ground, and ten battles of 200 against 200 elsewhere: " + seen + " on the ground, " + entities + " entities in all, " + String.format("%.1f ms a tick on average, %.1f at worst, ", sum / n, worst) + used + " MB in use, " + ask(p -> "the campaign itself " + Campaign.get().load.microsPerTick() + " microseconds a tick"));
			shot("thousand_" + most);
		}
		run("campaign set maxActiveSoldiers 90");
		clear();
	}

	/** Every shape, with people in it and nobody to fight. */
	private void formations() {
		clear();
		go();
		run("campaign set playerCommand on");
		server(p -> {
			War.get().person(p).faction = Faction.NINTH_DIVISION.id;
			Campaign c = Campaign.get();
			Army a = c.raise(Faction.NINTH_DIVISION, c.war.map.sites.get(0), 60);
			a.x = p.getX();
			a.z = p.getZ();
		});
		look(field[0], field[1] + 1, field[2] - 20, field[0], field[1] + 1, field[2]);
		context.waitTicks(30);
		run("army call 8");
		context.waitTicks(20);
		check(ask(p -> lent(War.get().world).size()) == 8, "nobody came along: " + ask(p -> lent(War.get().world).size()));
		run("army hold");
		Map<Formation, double[]> got = new EnumMap<>(Formation.class);
		for (Formation f : Formation.values()) {
			run("army formation " + f.name().toLowerCase());
			context.waitTicks(130);
			double[] v = ask(p -> {
				double yaw = Math.toRadians(p.getYaw() + 90), fx = Math.cos(yaw), fz = Math.sin(yaw), w0 = 1e9, w1 = -1e9, d0 = 1e9, d1 = -1e9;
				int in = 0;
				List<SoldierEntity> l = lent(War.get().world);
				for (SoldierEntity s : l) {
					double dx = s.getX() - p.getX(), dz = s.getZ() - p.getZ(), along = dx * fx + dz * fz, side = -dx * fz + dz * fx;
					w0 = Math.min(w0, side);
					w1 = Math.max(w1, side);
					d0 = Math.min(d0, along);
					d1 = Math.max(d1, along);
					if (s.station() != null && Math.hypot(s.getX() - s.station().x, s.getZ() - s.station().z) < 3) in++;
				}
				return new double[]{w1 - w0, d1 - d0, in, l.size()};
			});
			got.put(f, v);
			say(f + " on the ground: " + String.format("%.1f wide, %.1f deep, %.0f of %.0f in their places", v[0], v[1], v[2], v[3]));
			look(field[0], field[1] + 13, field[2] - 34, field[0], field[1], field[2] - 18);
			settle(6);
			shot("formation_" + f.name().toLowerCase());
			look(field[0], field[1] + 1, field[2] - 20, field[0], field[1] + 1, field[2]);
			context.waitTicks(10);
		}
		for (Formation f : Formation.values()) check(got.get(f)[2] >= got.get(f)[3] * 0.6, "in a " + f + " only " + got.get(f)[2] + " of " + got.get(f)[3] + " find their place");
		check(got.get(Formation.LINE)[0] > got.get(Formation.COLUMN)[0] && got.get(Formation.COLUMN)[1] > got.get(Formation.LINE)[1], "a line and a column look the same");
		check(got.get(Formation.SKIRMISH)[0] > got.get(Formation.LINE)[0] * 1.6, "a skirmish line is no wider");
		run("army follow");
		look(field[0] + 24, field[1] + 1, field[2] + 6, field[0], field[1] + 1, field[2] + 30);
		context.waitTicks(200);
		double far = ask(p -> lent(War.get().world).stream().mapToDouble(s -> s.distanceTo(p)).average().orElse(99));
		say("they follow, " + (int) far + " blocks behind on average");
		check(far < 22, "they do not follow: " + far);
		int all = ask(p -> Campaign.get().save.armies.stream().mapToInt(Army::size).sum());
		run("army dismiss");
		context.waitTicks(10);
		check(ask(p -> Campaign.get().save.armies.stream().mapToInt(Army::size).sum()) == all, "somebody went missing on the way home");
		run("campaign set playerCommand off");
		server(p -> War.get().person(p).faction = null);
	}

	private void road() {
		clear();
		String way = ask(p -> {
			Campaign c = Campaign.get();
			for (WarMap.Road r : c.war.map.roads) {
				double d = Math.hypot(r.a().x() - r.b().x(), r.a().z() - r.b().z());
				if (c.war.owner(r.a()) != c.war.owner(r.b()) && d > 620 && d < 1600) {
					Army a = c.raise(c.war.owner(r.a()), r.a(), 60);
					String no = c.send(a, r.b(), Army.Order.MARCH);
					if (no != null) {
						c.disband(a);
						continue;
					}
					return a.id + " from " + r.a().name() + " to " + r.b().name();
				}
			}
			return null;
		});
		check(way != null, "no road to walk");
		int id = Integer.parseInt(way.split(" ")[0]);
		run("campaign set marchSpeed 4");
		for (int i = 0; i < 80; i++) { // until it is out on the road, away from both towns
			context.waitTicks(20);
			if (ask(p -> {
				Army a = Campaign.get().army(id);
				WarMap.Site near = War.get().map.nearest(a.x, a.z);
				return near.distance(a.x, a.z) > near.size().radius + 110;
			})) break;
		}
		run("campaign set marchSpeed 1");
		double[] at = ask(p -> new double[]{Campaign.get().army(id).x, Campaign.get().army(id).z, Campaign.get().army(id).size()});
		int y = ask(p -> War.get().world.getChunkManager().getChunkGenerator().getHeight((int) at[0], (int) at[1], Heightmap.Type.WORLD_SURFACE_WG, War.get().world, War.get().world.getChunkManager().getNoiseConfig()));
		look(at[0] + 14, y + 9, at[1] + 14, at[0], y, at[1]);
		settle(60);
		context.waitTicks(60);
		int here = ask(p -> lent(War.get().world).size());
		double[] a0 = ask(p -> lent(War.get().world).stream().findFirst().map(s -> new double[]{s.getX(), s.getZ()}).orElse(new double[]{0, 0}));
		server(p -> {
			SoldierEntity s = lent(War.get().world).stream().findFirst().orElse(null);
			if (s == null) return;
			double dx = s.getX() - p.getX(), dy = s.getY() - p.getY(), dz = s.getZ() - p.getZ();
			p.networkHandler.requestTeleport(p.getX(), p.getY(), p.getZ(), (float) Math.toDegrees(Math.atan2(-dx, dz)), (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))));
		});
		context.waitTicks(4);
		shot("road");
		say(way + ": " + here + " people of " + (int) at[2] + " on the road");
		check(here >= 10, "only " + here + " people on the road");
		context.waitTicks(160);
		double[] a1 = ask(p -> lent(War.get().world).stream().findFirst().map(s -> new double[]{s.getX(), s.getZ()}).orElse(new double[]{0, 0}));
		say("the first of them went " + (int) Math.hypot(a1[0] - a0[0], a1[1] - a0[1]) + " blocks in 8 s");
		check(Math.hypot(a1[0] - a0[0], a1[1] - a0[1]) > 6, "they stand still");
		look(at[0] + 700, y + 60, at[1], at[0], y, at[1]);
		context.waitTicks(60);
		check(ask(p -> lent(War.get().world).size()) == 0, "people were left on the road");
		check(ask(p -> Campaign.get().army(id) == null || Campaign.get().army(id).size() == (int) at[2] || Campaign.get().army(id).engagement >= 0 || Campaign.get().army(id).lost > 0), "people were lost on the road");
	}

	private void help() {
		clear();
		String s = ask(p -> {
			Campaign c = Campaign.get();
			DnConfig.get().campaign.reinforcements = 1;
			DnConfig.get().campaign.marchSpeed = 3;
			WarMap.Site t = null;
			for (WarMap.Site k : c.war.map.sites) if (k.size() == WarMap.Size.CITY && c.war.map.neighbors(k).stream().anyMatch(n -> c.war.owner(n) != c.war.owner(k) && n.distance(k.x(), k.z()) < 1500)) {
				t = k;
				break;
			}
			WarMap.Site from = null;
			WarMap.Site home = t;
			for (WarMap.Site n : c.war.map.neighbors(t)) if (c.war.owner(n) != c.war.owner(home) && n.distance(home.x(), home.z()) < 1500) from = n;
			Army a = c.raise(c.war.owner(from), from, 60), more = c.raise(c.war.owner(from), from, 90);
			a.x = home.x() + home.size().radius + 50;
			a.z = home.z();
			Engagement e = c.attack(a, home);
			int need = 0;
			String said = "at first " + e.count(c, true) + " against " + e.count(c, false);
			for (int i = 0; i < 40 && !e.over && e.a.armies.size() < 2; i++) {
				String out = c.skip(1);
				need++;
				said = out;
			}
			DnConfig.get().campaign.reinforcements = 0.8;
			DnConfig.get().campaign.marchSpeed = 1;
			return more.order + " " + e.a.armies.size() + " armies, " + e.a.arrived + " arrived, over " + e.over + " after " + need + " minutes, asked " + e.a.called + ". " + said;
		});
		say("help: " + s);
		check(s.contains("asked true"), "nobody asks for help");
		check(s.contains("2 armies"), "nobody came");
	}

	// ----------------------------------------------------------------

	private void friend(String name) {
		game.getServer().runOnServer(s -> {
			com.mojang.authlib.GameProfile profile = new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes(name.getBytes(java.nio.charset.StandardCharsets.UTF_8)), name);
			net.minecraft.server.network.ConnectedClientData data = net.minecraft.server.network.ConnectedClientData.createDefault(profile, false);
			ServerPlayerEntity f = new ServerPlayerEntity(s, s.getOverworld(), profile, data.syncedOptions());
			net.minecraft.network.ClientConnection line = new net.minecraft.network.ClientConnection(net.minecraft.network.NetworkSide.SERVERBOUND);
			new io.netty.channel.embedded.EmbeddedChannel(line);
			s.getPlayerManager().onPlayerConnect(line, f, data);
			f.changeGameMode(net.minecraft.world.GameMode.CREATIVE);
		});
	}

	private <T> T of(String name, java.util.function.Function<ServerPlayerEntity, T> what) {
		return game.getServer().computeOnServer(s -> {
			ServerPlayerEntity f = s.getPlayerManager().getPlayer(name);
			check(f != null, name + " is not here");
			return what.apply(f);
		});
	}

	/** Three of them: one leads, one joins, one is not asked. */
	private void players() {
		clear();
		go();
		friend("Friend");
		friend("Late");
		context.waitTicks(20);
		String me = ask(p -> p.getGameProfile().name());
		for (String n : new String[]{"Friend", "Late"}) game.getServer().runOnServer(s -> {
			ServerPlayerEntity f = s.getPlayerManager().getPlayer(n), p = s.getPlayerManager().getPlayer(me);
			f.refreshPositionAndAngles(p.getX() + 3, field[1] + 1, p.getZ() + 3, 0, 0);
		});
		// switched off: nothing happens, whoever asks
		as(me, "faction create The Night Watch");
		as(me, "army call");
		check(ask(p -> Campaign.get().save.own.isEmpty()), "a faction was started although it is off");
		run("campaign set playerFactions on", "campaign set playerCommand on", "campaign set playerRanks on");
		as(me, "faction create x");
		check(ask(p -> Campaign.get().save.own.isEmpty()), "a name of one letter");
		as(me, "faction create The Night Watch");
		check(ask(p -> Campaign.get().save.own.size()) == 1, "no faction");
		Faction side = ask(p -> Faction.byId(War.get().person(p).faction));
		check(side != null && side.players() && War.title(side).equals("The Night Watch"), "it is called " + (side == null ? null : War.title(side)));
		as("Friend", "faction create The Night Watch");
		check(ask(p -> Campaign.get().save.own.size()) == 1, "two of the same name");
		as("Friend", "faction join The Night Watch");
		check(of("Friend", f -> War.get().person(f).faction) == null, "joined without being asked");
		as(me, "faction invite Friend");
		as("Friend", "faction join The Night Watch");
		check(side.id.equals(of("Friend", f -> War.get().person(f).faction)), "the friend could not join");
		as("Friend", "faction kick Late");
		as("Friend", "faction color red");
		as("Friend", "faction disband");
		check(ask(p -> Campaign.get().save.own.size()) == 1 && ask(p -> Campaign.get().save.own.get(0).color) != 0xFF5555, "a member can do what only the leader may");
		as(me, "faction color #336699");
		check(ask(p -> War.color(side)) == 0x336699, "the color stays");
		// a rank that has to be earned, and people who come along
		check(ask(p -> com.doctornowhere.campaign.Ranks.rank(Campaign.get(), p)) == com.doctornowhere.campaign.Ranks.LEADER, "the founder does not lead");
		int there = ask(p -> Campaign.get().save.armies.stream().filter(a -> a.faction == side.ordinal()).mapToInt(Army::size).sum());
		check(there == 16, there + " people started it");
		as("Friend", "army call 6");
		context.waitTicks(30);
		int with = of("Friend", f -> (int) lent(War.get().world).stream().filter(s -> s.faction() == side).count());
		say("the friend takes " + with + " people along");
		check(with >= 4, "nobody goes with the friend");
		shot("friend_with_soldiers");
		// and then the connection is gone
		game.getServer().runOnServer(s -> {
			ServerPlayerEntity f = s.getPlayerManager().getPlayer("Friend");
			Campaign.left(f);
			s.getPlayerManager().remove(f);
		});
		context.waitTicks(30);
		check(ask(p -> lent(War.get().world).stream().noneMatch(s -> s.army >= 0 && Campaign.get().army(s.army).player != null)), "the soldiers of somebody who left are still being led");
		check(ask(p -> Campaign.get().save.armies.stream().filter(a -> a.faction == side.ordinal()).mapToInt(Army::size).sum()) == 16, "people were lost when the friend left");
		// ranks
		check(!of("Late", f -> {
			var node = War.get().server.getCommandManager().getDispatcher().getRoot().getChild("campaign");
			var plain = f.getCommandSource().withPermissions(net.minecraft.command.permission.PermissionPredicate.NONE);
			return !node.canUse(plain) || List.of("set", "raise", "send", "fight", "skip", "detail", "save").stream().anyMatch(k -> node.getChild(k).canUse(plain));
		}), "anybody can change the settings");
		of("Late", f -> {
			War.get().person(f).faction = Faction.SALT_REPUBLIC.id;
			Campaign c = Campaign.get();
			check(com.doctornowhere.campaign.Ranks.rank(c, f) == 0, "a rank for nothing");
			com.doctornowhere.campaign.Ranks.merit(c, f, 500);
			check(com.doctornowhere.campaign.Ranks.rank(c, f) == com.doctornowhere.campaign.Ranks.CAPTAIN, "500 makes a " + com.doctornowhere.campaign.Ranks.rank(c, f));
			return 0;
		});
		// two real sides, an alliance, and what is left when the leader goes
		game.getServer().runOnServer(s -> {
			Campaign c = Campaign.get();
			c.ally(side, Faction.SALT_REPUBLIC, true);
			check(Campaign.friends(side, Faction.SALT_REPUBLIC), "no alliance");
			c.ally(side, Faction.SALT_REPUBLIC, false);
			check(!Campaign.friends(side, Faction.SALT_REPUBLIC), "still allies");
		});
		as(me, "faction leave");
		String led = ask(p -> Campaign.get().save.own.isEmpty() ? "gone" : Campaign.get().save.own.get(0).leader);
		check(led.equals(java.util.UUID.nameUUIDFromBytes("Friend".getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString()), "nobody leads it now: " + led);
		friend("Friend");
		context.waitTicks(10);
		as("Friend", "faction disband");
		check(ask(p -> Campaign.get().save.own.isEmpty() && Campaign.get().save.armies.stream().noneMatch(a -> a.faction == side.ordinal())), "it is still there");
		run("campaign set playerFactions off", "campaign set playerCommand off", "campaign set playerRanks off");
		game.getServer().runOnServer(s -> {
			for (String n : new String[]{"Friend", "Late"}) s.getPlayerManager().remove(s.getPlayerManager().getPlayer(n));
		});
	}

	/** A siege that somebody walks into, away from, and back to. */
	private void town() {
		clear();
		int id = ask(p -> {
			Campaign c = Campaign.get();
			for (WarMap.Site s : c.war.map.sites) if (s.size() == WarMap.Size.CITY && !c.war.town(s).overrun && !c.war.owner(s).hostileToStrangers() && s.distance(p.getX(), p.getZ()) < 9000) return s.id();
			return -1;
		});
		WarMap.Site s = ask(p -> War.get().map.byId(id));
		Engagement e = ask(p -> {
			Campaign c = Campaign.get();
			Army a = c.raise(War.get().aggressor(s), s, 130);
			a.x = s.x() + s.size().radius + 55;
			a.z = s.z();
			return c.attack(a, s);
		});
		check(ask(p -> !e.town), "a battle in a town nobody is in");
		int y = ask(p -> War.get().map.height(War.get().world, s));
		look(s.x() + 4, y + 20, s.z() + 30, s.x(), y + 2, s.z());
		settle(60);
		for (int i = 0; i < 20 && !ask(p -> e.town); i++) context.waitTicks(20);
		check(ask(p -> e.town && War.get().battles.containsKey(id)), "nobody came to fight for the town");
		for (int i = 0; i < 110 && ask(p -> e.a.dead + e.b.dead) < 3 && !ask(p -> e.over); i++) {
			context.waitTicks(20);
			if (i % 15 == 0) say("siege " + i + " s: " + ask(p -> {
				int a = 0, d = 0;
				for (Entity x : War.get().world.iterateEntities()) if (x instanceof SoldierEntity q && q.site == id && q.isAlive() && q.role().fights) {
					if (q.attacker) a++;
					else d++;
				}
				return a + " attackers and " + d + " defenders here, each worth " + String.format("%.1f and %.1f", War.get().battles.containsKey(id) ? War.get().battles.get(id).weight(true) : 0, War.get().battles.containsKey(id) ? War.get().battles.get(id).weight(false) : 0) + "; " + e.a.dead + " and " + e.b.dead + " dead";
			}));
		}
		shot("town_siege");
		check(ask(p -> e.a.dead + e.b.dead) >= 3, "nobody falls in the town");
		int gone = ask(p -> e.a.dead + e.b.dead), at = ask(p -> size(Campaign.get(), e.a) + e.a.dead), of = ask(p -> e.a.started + e.a.arrived);
		say("in the town: " + gone + " fell so far, attackers " + at + " of " + of);
		check(at == of || ask(p -> e.over), "the attackers do not add up: " + at + " of " + of);
		if (!ask(p -> e.over)) {
			look(s.x() + 900, y + 60, s.z(), s.x(), y, s.z());
			for (int i = 0; i < 30 && ask(p -> e.town); i++) context.waitTicks(20);
			check(ask(p -> !e.town && !War.get().battles.containsKey(id)), "it goes on in front of nobody");
			int steps = ask(p -> e.steps);
			context.waitTicks(130);
			check(ask(p -> e.over || e.steps > steps), "it stopped when nobody was looking");
			say("and without anybody: ground " + ask(p -> e.ground) + ", " + ask(p -> e.a.dead + e.b.dead) + " fell");
			look(s.x() + 4, y + 20, s.z() + 30, s.x(), y + 2, s.z());
			settle(40);
			context.waitTicks(240);
			check(ask(p -> e.over || e.town), "it did not come back");
			run("dn war do win");
			context.waitTicks(40);
		}
		check(ask(p -> e.over), "the siege is not over");
		say("winner " + ask(p -> e.winner) + ", the town belongs to " + ask(p -> War.title(War.get().owner(s))));
	}

	private void map() {
		run("campaign fight ninth_division 100 salt_republic 90");
		server(p -> {
			Campaign c = Campaign.get();
			for (WarMap.Site s : c.war.map.sites) War.get().person(p).seen.add(s.id());
			int n = 0;
			for (WarMap.Site s : c.war.map.sites) if (n < 8 && s.id() % 3 == 0) {
				c.raise(c.war.owner(s), s, 40 + n++ * 30);
			}
		});
		context.waitTicks(10);
		run("campaign", "campaign armies", "campaign battles", "campaign city", "campaign history", "campaign faction ninth_division", "campaign army 1");
		context.waitTicks(200);
		server(p -> com.doctornowhere.survival.Life.open(p, "map"));
		context.waitTicks(40);
		check(context.computeOnClient(c -> c.currentScreen instanceof com.doctornowhere.client.screen.WarMapScreen), "the map did not open");
		shot("map");
		for (int i = 0; i < 3; i++) context.runOnClient(c -> c.currentScreen.mouseScrolled(c.getWindow().getScaledWidth() / 3.0, c.getWindow().getScaledHeight() / 2.0, 0, 1));
		context.waitTicks(4);
		shot("map_near");
		context.runOnClient(c -> c.setScreen(null));
		String s = ask(p -> {
			com.google.gson.JsonObject o = com.doctornowhere.war.Dawn.map(War.get(), p, false);
			return o.getAsJsonArray("armies").size() + " armies and " + o.getAsJsonArray("fights").size() + " battles";
		});
		say("on the map: " + s);
		check(!s.startsWith("0 "), "no armies on the map");
	}

	/** Outside the walls, block by block, and never on what somebody else has built. */
	private void houses() {
		clear();
		run("campaign set buildingSpeed 6");
		List<WarMap.Site> near = ask(p -> {
			List<WarMap.Site> all = new ArrayList<>();
			for (WarMap.Site q : War.get().map.sites) if (q.size() == WarMap.Size.CITY && !War.get().town(q).overrun && !War.get().owner(q).hostileToStrangers()) all.add(q);
			all.sort(java.util.Comparator.comparingDouble(q -> q.distance(p.getX(), p.getZ())));
			return List.copyOf(all.subList(0, 5));
		});
		WarMap.Site s = null;
		int first = 0, y = 0;
		for (WarMap.Site q : near) { // not every town has room around it
			s = q;
			y = ask(p -> War.get().map.height(War.get().world, q));
			look(q.x(), y + 60, q.z() + 1, q.x(), y, q.z() - 60);
			settle(160);
			first = ask(p -> Campaign.get().growth.now(q, 3));
			say(q.name() + " has room for " + first + " of 3; turned down: " + ask(p -> "not loaded " + Campaign.get().growth.why[0] + ", water " + Campaign.get().growth.why[1] + ", something there " + Campaign.get().growth.why[2] + ", steep " + Campaign.get().growth.why[3]));
			if (first >= 2) break;
		}
		houses(s, y, first);
	}

	private void houses(WarMap.Site s, int y, int first) {
		int id = s.id();
		List<com.doctornowhere.campaign.Plot> plots = ask(p -> List.copyOf(Campaign.get().city(id).plots));
		say(s.name() + ": " + first + " new buildings at once: " + ask(p -> {
			StringBuilder b = new StringBuilder();
			for (var q : plots) {
				int n = 0;
				for (var at : net.minecraft.util.math.BlockPos.iterate(s.x() + q.i * 16 - 6, q.y, s.z() + q.j * 16 - 6, s.x() + q.i * 16 + 6, q.y + 9, s.z() + q.j * 16 + 6)) if (!War.get().world.getBlockState(at).isAir()) n++;
				b.append(q.kind()).append(" at ").append(q.i).append(",").append(q.j).append(" level ").append(q.y).append(" with ").append(n).append(" blocks; ");
				check(n > 60, "there is hardly anything there: " + q.kind() + " " + n);
			}
			return b.toString();
		}));
		check(first >= 2, "only " + first + " buildings found a place");
		// somebody lives next door: one plank is enough, and one that has been cut down is too
		Set<Integer> taken = new HashSet<>();
		server(p -> {
			ServerWorld w = War.get().world;
			for (int i = -8; i <= 8; i++) for (int j = -8; j <= 8; j++) {
				int a = i, b = j;
				if (Math.hypot(i * 16, j * 16) < s.size().radius + 13 || Math.hypot(i * 16, j * 16) > s.size().radius + 58 || (i + j) % 2 != 0 || Campaign.get().city(id).plots.stream().anyMatch(q -> q.i == a && q.j == b)) continue;
				int x = s.x() + i * 16 + 3, z = s.z() + j * 16 - 2;
				if (!w.isChunkLoaded(x >> 4, z >> 4)) continue;
				w.setBlockState(new net.minecraft.util.math.BlockPos(x, w.getTopY(Heightmap.Type.WORLD_SURFACE, x, z), z), net.minecraft.block.Blocks.OAK_PLANKS.getDefaultState());
				taken.add(i * 100 + j);
			}
		});
		int more = ask(p -> Campaign.get().growth.now(s, 5));
		check(ask(p -> Campaign.get().city(id).plots.stream().noneMatch(q -> taken.contains(q.i * 100 + q.j))), "it built over somebody's planks");
		check(ask(p -> {
			for (int k : taken) {
				int i = Math.round(k / 100F), j = k - i * 100, x = s.x() + i * 16 + 3, z = s.z() + j * 16 - 2;
				if (!War.get().world.getBlockState(new net.minecraft.util.math.BlockPos(x, War.get().world.getTopY(Heightmap.Type.WORLD_SURFACE, x, z) - 1, z)).isOf(net.minecraft.block.Blocks.OAK_PLANKS)) return false;
			}
			return true;
		}), "somebody's planks are gone");
		say(more + " more, and " + taken.size() + " places left alone because of one plank");
		var q0 = ask(p -> Campaign.get().city(id).plots.stream().filter(q -> q.kind().building()).findFirst().orElse(null));
		server(p -> {
			p.getAbilities().flying = true;
			p.sendAbilitiesUpdate();
		});
		look(s.x() + q0.i * 16 + 22, q0.y + 13, s.z() + q0.j * 16 + 24, s.x() + q0.i * 16, q0.y + 3, s.z() + q0.j * 16);
		settle(60);
		shot("houses");
		// one while we watch
		server(p -> { // the planks go again, or there would be no room left
			ServerWorld w = War.get().world;
			for (int k : taken) {
				int i = Math.round(k / 100F), j = k - i * 100, x = s.x() + i * 16 + 3, z = s.z() + j * 16 - 2;
				var at = new net.minecraft.util.math.BlockPos(x, w.getTopY(Heightmap.Type.WORLD_SURFACE, x, z) - 1, z);
				if (w.getBlockState(at).isOf(net.minecraft.block.Blocks.OAK_PLANKS)) w.setBlockState(at, net.minecraft.block.Blocks.AIR.getDefaultState());
			}
			Campaign.get().growth.now(s, 0);
			Campaign.get().city(id).owed.clear();
			Campaign.get().city(id).owed.add(City.District.HOMES.ordinal());
		});
		int have = ask(p -> Campaign.get().city(id).plots.size());
		for (int i = 0; i < 20 && ask(p -> Campaign.get().city(id).plots.size()) == have; i++) context.waitTicks(20);
		if (ask(p -> Campaign.get().city(id).plots.size()) > have) {
			var q = ask(p -> Campaign.get().city(id).plots.get(have));
			look(s.x() + q.i * 16 + 17, q.y + 8, s.z() + q.j * 16 + 19, s.x() + q.i * 16, q.y + 2, s.z() + q.j * 16);
			context.waitTicks(230);
			boolean half = q.state == com.doctornowhere.campaign.Plot.BUILDING;
			shot("house_half");
			for (int i = 0; i < 90 && q.state == com.doctornowhere.campaign.Plot.BUILDING; i++) context.waitTicks(20);
			shot("house_done");
			say("one went up while somebody watched: half way " + half + ", then " + q.state);
			check(half && q.state == com.doctornowhere.campaign.Plot.STANDING, "it was never finished: " + q.state);
			check(ask(p -> net.minecraft.util.math.BlockPos.stream(s.x() + q.i * 16 - 8, q.y, s.z() + q.j * 16 - 8, s.x() + q.i * 16 + 8, q.y + 14, s.z() + q.j * 16 + 8).noneMatch(at -> War.get().world.getBlockState(at).isOf(net.minecraft.block.Blocks.SCAFFOLDING))), "the scaffolding is still up");
		} else throw new AssertionError("nothing is being built although there is something to build");
		// a shell, and somebody who puts it right again; but not where a player has been at work
		var mine = ask(p -> Campaign.get().city(id).plots.stream().filter(q -> q.kind().building() && q != q0).findFirst().orElse(q0));
		int[] gone = ask(p -> {
			ServerWorld w = War.get().world;
			int[] n = new int[2];
			for (var q : List.of(q0, mine)) for (var at : net.minecraft.util.math.BlockPos.iterate(s.x() + q.i * 16 - 6, q.y + 1, s.z() + q.j * 16 - 6, s.x() + q.i * 16 + 6, q.y + 2, s.z() + q.j * 16)) if (w.getBlockState(at).isOpaqueFullCube()) {
				w.setBlockState(at, net.minecraft.block.Blocks.AIR.getDefaultState());
				n[q == q0 ? 0 : 1]++;
			}
			p.setStackInHand(net.minecraft.util.Hand.MAIN_HAND, new net.minecraft.item.ItemStack(net.minecraft.item.Items.DIRT));
			var hit = new net.minecraft.util.hit.BlockHitResult(new net.minecraft.util.math.Vec3d(s.x() + mine.i * 16, mine.y, s.z() + mine.j * 16), net.minecraft.util.math.Direction.UP, new net.minecraft.util.math.BlockPos(s.x() + mine.i * 16, mine.y - 1, s.z() + mine.j * 16), false);
			net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.invoker().interact(p, w, net.minecraft.util.Hand.MAIN_HAND, hit);
			Campaign.get().growth.mend(s);
			return n;
		});
		context.waitTicks(200);
		int[] back = ask(p -> {
			int[] n = new int[2];
			for (var q : List.of(q0, mine)) for (var at : net.minecraft.util.math.BlockPos.iterate(s.x() + q.i * 16 - 6, q.y + 1, s.z() + q.j * 16 - 6, s.x() + q.i * 16 + 6, q.y + 2, s.z() + q.j * 16)) if (War.get().world.getBlockState(at).isOpaqueFullCube()) n[q == q0 ? 0 : 1]++;
			return n;
		});
		say("of " + gone[0] + " blocks shot out, " + back[0] + " are back; where a player had been at work, " + back[1] + " of " + gone[1]);
		check(back[0] >= gone[0] * 0.9, "nobody repairs anything");
		check(q0 == mine || back[1] < gone[1] * 0.5, "they rebuilt what a player has changed");
		run("campaign set buildingSpeed 1", "campaign city");
	}

	private void treaties() {
		clear();
		run("campaign pact lantern_guard salt_republic truce");
		check(ask(p -> Campaign.peace(Faction.LANTERN_GUARD, Faction.SALT_REPUBLIC) && !Campaign.friends(Faction.LANTERN_GUARD, Faction.SALT_REPUBLIC)), "no truce");
		run("campaign pact lantern_guard salt_republic alliance");
		check(ask(p -> Campaign.friends(Faction.SALT_REPUBLIC, Faction.LANTERN_GUARD)), "no alliance");
		// allies come, and people with a peace on the other side do not
		run("campaign pact salt_republic ironmouth_union war", "campaign pact lantern_guard ironmouth_union war", "campaign pact pale_road ironmouth_union war", "campaign pact pale_road lantern_guard war", "campaign pact pale_road salt_republic truce"); // or those two would fight each other on the way
		String s = ask(p -> {
			Campaign c = Campaign.get();
			Army a = c.raise(Faction.LANTERN_GUARD, c.war.map.sites.get(0), 100), b = c.raise(Faction.IRONMOUTH_UNION, c.war.map.sites.get(0), 100), ally = c.raise(Faction.SALT_REPUBLIC, c.war.map.sites.get(0), 60), other = c.raise(Faction.PALE_ROAD, c.war.map.sites.get(0), 60);
			a.x = b.x = 210000;
			a.z = 200000;
			b.z = 200060;
			Engagement e = c.meet(a, b);
			ally.x = other.x = 210020;
			ally.z = other.z = 200010;
			ally.order = other.order = Army.Order.MARCH;
			ally.target = other.target = c.war.map.sites.get(0).id();
			ally.route = new ArrayList<>(List.of(ally.target));
			other.route = new ArrayList<>(List.of(ally.target));
			c.skip(1);
			return (e.a.armies.contains(ally.id) ? "the ally came" : "the ally stayed away") + ", " + (e.a.armies.contains(other.id) || e.b.armies.contains(other.id) ? "a stranger joined" : "strangers kept out");
		});
		say(s);
		check(s.equals("the ally came, strangers kept out"), s);
		run("campaign pact salt_republic lantern_guard betrayal");
		check(ask(p -> !Campaign.peace(Faction.SALT_REPUBLIC, Faction.LANTERN_GUARD)), "still at peace after that");
		check(ask(p -> Campaign.get().realm(Faction.LANTERN_GUARD.ordinal()).feeling[Faction.SALT_REPUBLIC.ordinal()]) < 0, "nobody minds being betrayed");
		run("campaign treaties");
	}

	private static List<com.doctornowhere.entity.VehicleEntity> cars() {
		List<com.doctornowhere.entity.VehicleEntity> out = new ArrayList<>();
		for (Entity e : War.get().world.iterateEntities()) if (e instanceof com.doctornowhere.entity.VehicleEntity v && v.site == SoldierEntity.CAMPAIGN && !v.isRemoved()) out.add(v);
		return out;
	}

	private void wheels() {
		clear();
		go();
		run("campaign fight ninth_division 300 ironmouth_union 300");
		Engagement e = ask(p -> last());
		int[] had = ask(p -> new int[]{e.vehicles(Campaign.get(), true), e.vehicles(Campaign.get(), false)});
		check(had[0] > 0 && had[1] > 0, "armies of 300 without a single truck");
		for (int i = 0; i < 40 && ask(p -> cars().size()) < 2; i++) context.waitTicks(20);
		int here = ask(p -> cars().size());
		say(had[0] + " and " + had[1] + " vehicles, " + here + " of them on the field: " + ask(p -> cars().stream().map(v -> v.kind() + " of " + v.faction().id).toList()));
		check(here >= 2 && here <= 4, here + " vehicles on the field");
		server(p -> {
			var v = cars().get(0);
			double dx = v.getX() - p.getX(), dy = v.getY() - p.getY(), dz = v.getZ() - p.getZ();
			p.networkHandler.requestTeleport(p.getX(), p.getY(), p.getZ(), (float) Math.toDegrees(Math.atan2(-dx, dz)), (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))));
		});
		context.waitTicks(30);
		shot("tanks");
		double[] at = ask(p -> cars().stream().flatMapToDouble(v -> java.util.stream.DoubleStream.of(v.getX(), v.getZ())).toArray());
		context.waitTicks(200);
		double[] to = ask(p -> cars().stream().flatMapToDouble(v -> java.util.stream.DoubleStream.of(v.getX(), v.getZ())).toArray());
		double far = 0;
		for (int i = 0; i + 1 < Math.min(at.length, to.length); i += 2) far = Math.max(far, Math.hypot(at[i] - to[i], at[i + 1] - to[i + 1]));
		say("the one that went furthest went " + (int) far + " blocks in 10 s");
		int sum = ask(p -> e.vehicles(Campaign.get(), true) + e.vehicles(Campaign.get(), false));
		boolean one = ask(p -> {
			if (e.over || cars().isEmpty()) return false;
			cars().get(0).hurt(99999, null);
			return true;
		});
		context.waitTicks(45);
		if (one) check(ask(p -> e.over || e.vehicles(Campaign.get(), true) + e.vehicles(Campaign.get(), false) < sum), "one burns and nobody counts it");
		Census c = ask(p -> census(p, e));
		check(ask(p -> e.over) || c.adds(), "people went missing beside the tanks: " + c);
		look(field[0] + 460, field[1] + 60, field[2], field[0], field[1], field[2]);
		context.waitTicks(230);
		check(ask(p -> cars().isEmpty()), "vehicles were left on the field");
		say("after that " + ask(p -> e.vehicles(Campaign.get(), true)) + " and " + ask(p -> e.vehicles(Campaign.get(), false)) + " are left");
	}

	/** The screen under K, every page of it. */
	private void room() {
		run("campaign set playerCommand on", "campaign set playerRanks on");
		server(p -> {
			War.get().person(p).faction = Faction.NINTH_DIVISION.id;
			com.doctornowhere.campaign.Ranks.merit(Campaign.get(), p, 700);
		});
		run("campaign pact ninth_division lantern_guard alliance", "campaign pact ninth_division salt_republic trade", "campaign pact ninth_division free_camps truce");
		run("campaign fight ninth_division 90 collectors 80");
		context.waitTicks(40);
		context.runOnClient(c -> com.doctornowhere.client.world.ClientWar.act("warroom"));
		context.waitTicks(20);
		check(context.computeOnClient(c -> c.currentScreen instanceof com.doctornowhere.client.screen.WarRoomScreen), "the war room did not open");
		String[] pages = {"overview", "armies", "battles", "treaties", "past", "orders"};
		for (int i = 0; i < pages.length; i++) {
			int n = i;
			context.runOnClient(c -> ((com.doctornowhere.client.screen.WarRoomScreen) c.currentScreen).show(n));
			context.waitTicks(4);
			shot("room_" + pages[i]);
			check(context.computeOnClient(c -> c.currentScreen instanceof com.doctornowhere.client.screen.WarRoomScreen), "the page " + pages[i] + " closed itself");
		}
		context.waitTicks(80);
		check(context.computeOnClient(c -> c.currentScreen instanceof com.doctornowhere.client.screen.WarRoomScreen), "it closed while nobody touched it");
		context.runOnClient(c -> c.setScreen(null));
		run("campaign set playerCommand off", "campaign set playerRanks off");
		server(p -> War.get().person(p).faction = null);
	}

	/** Every side has something to say, and says it. */
	private void orders() {
		List<String> missing = new ArrayList<>();
		for (Faction f : Faction.ALL) for (String k : List.of("line", "wedge", "flank", "ring", "loose", "press", "back", "keep", "help", "come")) for (String sex : List.of("m", "f")) {
			String key = "people_" + f.id + ".order_" + k + "1" + sex;
			if (!com.doctornowhere.entity.Voices.exists(key) || com.doctornowhere.entity.Voices.ticks(key) < 8) missing.add(key);
		}
		check(missing.isEmpty(), missing.size() + " lines are missing: " + missing.subList(0, Math.min(4, missing.size())));
		clear();
		go();
		run("campaign fight free_camps 80 pale_road 80");
		context.waitTicks(420);
		boolean on = ask(p -> last() != null && last().field != null);
		check(on, "nobody is on the ground");
		check(ask(p -> last().spoke) > 0, "nobody has said a word");
		say("officers have spoken in this battle");
	}

	/** Whether it does anything by itself, and what it costs. */
	private void war() {
		clear();
		if (field != null) look(field[0] + 2, field[1] + 120, field[2], field[0], field[1], field[2]);
		context.waitTicks(20);
		String[] s = ask(p -> {
			Campaign c = Campaign.get();
			Map<Integer, Integer> owner = new HashMap<>();
			double people = 0;
			for (WarMap.Site t : c.war.map.sites) {
				owner.put(t.id(), c.war.town(t).owner);
				people += c.city(t.id()).people;
			}
			List<String> out = new ArrayList<>();
			for (int i = 0; i < 6; i++) out.add(c.skip(20));
			int changed = 0, least = 1 << 30, over = 0;
			double now = 0;
			for (WarMap.Site t : c.war.map.sites) {
				if (owner.get(t.id()) != c.war.town(t).owner) changed++;
				if (c.war.town(t).overrun) over++;
				City k = c.city(t.id());
				check((k.people >= 19 || c.war.town(t).overrun) && k.food >= 0 && k.materials >= -0.01 && k.recruits >= -0.01 && k.prosperity >= 0 && k.prosperity <= 100, t.name() + " makes no sense: " + k.people + " people, food " + k.food + ", materials " + k.materials + ", recruits " + k.recruits + ", prosperity " + k.prosperity);
				now += k.people;
			}
			Set<Integer> all = new HashSet<>();
			for (Army a : c.save.armies) for (Squad q : a.squads) for (int i = 0; i < q.size(); i++) check(all.add(Trooper.id(q.men.get(i))), "one person in two armies");
			int battles = 0, won = 0;
			for (var r : c.save.realms) {
				battles += r.battlesWon;
				won += java.util.Arrays.stream(r.tech).sum();
			}
			Map<String, Integer> kinds = new HashMap<>();
			for (City k : c.save.cities.values()) kinds.merge(k.kind(), 1, Integer::sum);
			out.add("two hours: " + battles + " battles, " + changed + " towns in other hands, " + over + " overrun, " + (int) people + " people became " + (int) now + ", " + won + " things learned, " + kinds);
			for (CampaignSave.Event e : c.save.history.subList(Math.max(0, c.save.history.size() - 12), c.save.history.size())) out.add("  " + e.text());
			long dead = c.save.history.stream().filter(e -> e.kind().equals("command")).count();
			out.add(dead + " commanders were killed, and others took over");
			check(dead > 0, "no commander ever dies");
			for (Army a : c.save.armies) check(a.size() == 0 || c.officer(a.commander) != null, "nobody leads the " + a.name);
			Map<String, Integer> talks = new HashMap<>();
			for (CampaignSave.Event e : c.save.history) if (List.of("truce", "trade", "treaty", "betrayal").contains(e.kind())) talks.merge(e.kind(), 1, Integer::sum);
			out.add("agreements: " + talks);
			for (Faction f : Faction.ALL) {
				int allies = 0;
				for (boolean a : c.realm(f.ordinal()).ally) if (a) allies++;
				check(allies <= 2, War.title(f) + " have " + allies + " allies");
				for (Faction g : Faction.ALL) check(Campaign.peace(f, g) == Campaign.peace(g, f), "peace is not the same for both");
			}
			check(talks.getOrDefault("truce", 0) > 0, "nobody ever makes peace");
			check(battles > 20, "hardly any war: " + battles);
			check(won > 0, "nobody learns anything");
			check(now > people * 0.8, "people die out: " + people + " became " + now);
			return out.toArray(new String[0]);
		});
		for (String k : s) say(k);
	}
}
