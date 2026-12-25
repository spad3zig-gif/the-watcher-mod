package com.watcherrelations.test;

import com.doctornowhere.campaign.Campaign;
import com.doctornowhere.client.screen.LobbyScreen;
import com.doctornowhere.client.screen.SceneScreen;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.mission.Armories;
import com.doctornowhere.mission.Missions;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.Talk;
import com.doctornowhere.war.TownPlan;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.watcherrelations.Data;
import com.watcherrelations.Events;
import com.watcherrelations.Pacts;
import com.watcherrelations.Rebellion;
import com.watcherrelations.Relations;
import com.watcherrelations.Who;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.block.Blocks;
import net.minecraft.block.DoorBlock;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.screen.MerchantScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

/** What came with 1.2, one thing after the other. One that goes wrong does not stop the others. */
@SuppressWarnings("UnstableApiUsage")
public class NewTests implements FabricClientGameTest {
	private static final Faction CAMPS = Faction.FREE_CAMPS, ROAD = Faction.PALE_ROAD, SALT = Faction.SALT_REPUBLIC, GUARD = Faction.LANTERN_GUARD;
	private ClientGameTestContext context;
	private TestSingleplayerContext game;
	private final List<String> failed = new ArrayList<>();

	private static void say(String s) {
		System.out.println("[relations-new] " + s);
	}

	private static void check(boolean ok, String what) {
		if (!ok) throw new AssertionError(what);
		say("ok: " + what);
	}

	private void part(String name, Runnable r) {
		type("relations reset " + wear());
		try {
			r.run();
			say(name + ": ok");
		} catch (Throwable e) {
			StackTraceElement at = java.util.Arrays.stream(e.getStackTrace()).filter(x -> x.getClassName().contains("NewTests")).skip(1).findFirst().orElse(null);
			say(name + ": FAILED: " + e + (at == null ? "" : " at line " + at.getLineNumber()));
			failed.add(name + ": " + e.getMessage());
			context.takeScreenshot("new_failed_" + name.replace(' ', '_'));
		}
		context.runOnClient(c -> {
			SceneScreen.stop();
			if (c.player != null) c.player.closeHandledScreen();
			c.setScreen(null);
		});
		context.waitTicks(5);
	}

	private static ServerPlayerEntity me(MinecraftServer s) {
		return s.getPlayerManager().getPlayerList().get(0);
	}

	private void server(Consumer<MinecraftServer> what) {
		game.getServer().runOnServer(what::accept);
	}

	private <T> T ask(Function<MinecraftServer, T> what) {
		return game.getServer().computeOnServer(what::apply);
	}

	private void type(String c) {
		context.runOnClient(m -> m.player.networkHandler.sendChatCommand(c));
		context.waitTicks(6);
	}

	private boolean shot(Faction f) {
		return ask(s -> {
			ServerPlayerEntity p = me(s);
			SoldierEntity e = SoldierEntity.spawn(p.getEntityWorld(), new Vec3d(p.getX() + 8, p.getY(), p.getZ()), f, SoldierEntity.Role.MILITIA, -1);
			boolean b = War.angry(e, p);
			e.discard();
			return b;
		});
	}

	private int standing(Faction f) {
		return ask(s -> Relations.standing(me(s), f));
	}

	private void click(int slot) {
		click(slot, SlotActionType.PICKUP);
	}

	private void click(int slot, SlotActionType how) {
		context.runOnClient(c -> c.interactionManager.clickSlot(((HandledScreen<?>) c.currentScreen).getScreenHandler().syncId, slot, 0, how, c.player));
		context.waitTicks(6);
	}

	private void menu() {
		type("relations");
		for (int i = 0; i < 20 && !context.computeOnClient(c -> c.currentScreen instanceof HandledScreen<?>); i++) context.waitTicks(5);
	}

	/** Takes a picture with the mouse on something. */
	private void shot(String name, int slot) {
		context.getInput().setCursorPos(640 + (slot % 9 - 4) * 36, 360 + (slot / 9 * 36 - 158));
		context.waitTicks(4);
		context.takeScreenshot("new_" + name);
	}

	private WarMap.Site go(String size, int wait) {
		type("dn war goto " + size);
		context.waitTicks(20);
		context.runOnClient(c -> {
			SceneScreen.stop();
			c.setScreen(null);
		});
		WarMap.Site s = ask(q -> War.get().siteAt(me(q)));
		check(s != null, "a " + size + (s == null ? "" : ": " + s.name()));
		context.waitTicks(wait);
		return s;
	}

	private static List<SoldierEntity> people(WarMap.Site s, java.util.function.Predicate<SoldierEntity> who) {
		return War.get().world.getEntitiesByClass(SoldierEntity.class, new Box(s.x() - 150, -64, s.z() - 150, s.x() + 150, 320, s.z() + 150), who);
	}

	private String wear() {
		return ask(s -> me(s).getGameProfile().name());
	}

	@Override
	public void runTest(ClientGameTestContext c0) {
		context = c0;
		context.runOnClient(c -> {
			DnConfig.get().graphics.apply("medium");
			DnConfig.get().progression.enableRandomEvents = false;
			DnConfig.get().accessibility.noExtraDarkness = true;
			c.options.getViewDistance().setValue(6);
		});
		try (TestSingleplayerContext g = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(w -> {
			w.setSeed("4242");
			w.setCheatsEnabled(true);
		}).create()) {
			game = g;
			for (int i = 0; i < 80 && !context.computeOnClient(c -> c.currentScreen instanceof LobbyScreen); i++) context.waitTicks(5);
			server(s -> com.doctornowhere.survival.Opening.act(me(s), "start"));
			for (int i = 0; i < 2; i++) {
				context.waitTicks(i == 0 ? 40 : 100);
				context.runOnClient(c -> {
					SceneScreen.stop();
					c.setScreen(null);
				});
			}
			type("gamemode creative");
			type("gamerule spawn_mobs false");
			type("gamerule advance_time false");
			type("time set 5000");
			server(s -> War.get().save.truceDay = -9);
			part("factions", this::factions);
			part("reasons", this::reasons);
			part("for a while", this::clock);
			part("away", this::away);
			part("undo", this::undo);
			part("setups", this::setups);
			part("doors", this::doors);
			part("armory", this::armory);
			part("sides", this::sides);
			part("spreading", this::spreading);
			part("switch", this::change);
			part("coup", this::coup);
			part("surrender", this::surrender);
			part("menu", this::pages);
		}
		if (!failed.isEmpty()) throw new AssertionError(failed.size() + " failed: " + failed);
		say("everything new passed");
	}

	private void factions() {
		check(ask(s -> Campaign.get() != null), "there is a campaign");
		type("relations between free_camps pale_road alliance");
		check(ask(s -> Campaign.peace(CAMPS, ROAD) && Pacts.now(CAMPS, ROAD).equals("Alliance") && Pacts.feeling(ROAD, CAMPS) >= 60), "allies, and both of them know it");
		type("relations between free_camps pale_road trade");
		check(ask(s -> Pacts.now(CAMPS, ROAD)).equals("Trade"), "only trade now");
		type("relations between free_camps pale_road betrayal");
		check(ask(s -> !Campaign.peace(CAMPS, ROAD) && Pacts.feeling(CAMPS, ROAD) <= -85), "betrayed: " + ask(s -> Pacts.feeling(CAMPS, ROAD)));
		type("relations undo");
		check(ask(s -> Pacts.now(CAMPS, ROAD).equals("Trade") && Pacts.feeling(CAMPS, ROAD) >= 35), "and taken back");
		type("relations between free_camps pale_road truce");
		type("relations between free_camps pale_road keep yes");
		server(s -> {
			var r = Campaign.get().save.realms;
			r[CAMPS.ordinal()].truce[ROAD.ordinal()] = r[ROAD.ordinal()].truce[CAMPS.ordinal()] = 0;
		});
		check(!ask(s -> Campaign.peace(CAMPS, ROAD)), "somebody breaks it");
		context.waitTicks(110);
		check(ask(s -> Campaign.peace(CAMPS, ROAD)), "and it holds all the same, because an admin said so");
		type("relations between free_camps pale_road keep no");
		type("relations between free_camps pale_road war");
		check(ask(s -> Pacts.now(CAMPS, ROAD)).equals("War"), "war again");
		type("relations between free_camps pale_road feeling 40");
		check(ask(s -> Pacts.feeling(ROAD, CAMPS)) == 40, "they can be made to like each other");
	}

	private List<Data.Deed> deeds() {
		return ask(s -> List.copyOf(Relations.data().deeds.getOrDefault(me(s).getUuidAsString(), List.of())));
	}

	private void reasons() {
		server(s -> {
			ServerPlayerEntity p = me(s);
			SoldierEntity e = SoldierEntity.spawn(p.getEntityWorld(), new Vec3d(p.getX() + 4, p.getY(), p.getZ()), SALT, SoldierEntity.Role.MILITIA, -1);
			War.crime(e, p, false);
			War.crime(e, p, true);
			SoldierEntity t = SoldierEntity.spawn(p.getEntityWorld(), new Vec3d(p.getX() + 4, p.getY(), p.getZ()), GUARD, SoldierEntity.Role.TRADER, -1);
			for (int i = 0; i < 3; i++) War.traded(t, p, null);
			SoldierEntity w = SoldierEntity.spawn(p.getEntityWorld(), new Vec3d(p.getX() + 4, p.getY(), p.getZ()), ROAD, SoldierEntity.Role.WOUNDED, -1);
			com.doctornowhere.survival.Life.saved(p, w);
			e.discard();
			t.discard();
			w.discard();
		});
		context.waitTicks(60);
		List<Data.Deed> l = deeds();
		for (Data.Deed d : l) say("  " + d.faction + " " + d.by + ": " + d.why);
		check(l.stream().anyMatch(d -> d.faction.equals(SALT.id) && d.by < 0 && d.why.equals("you killed one of theirs")), "killing one, in one line");
		check(l.stream().anyMatch(d -> d.faction.equals(GUARD.id) && d.by == 3 && d.why.equals("you traded with them")), "three deals, in one line");
		check(l.stream().anyMatch(d -> d.faction.equals(ROAD.id) && d.by == 10 && d.why.equals("you saved one of theirs")), "saving one");
		type("standing");
		context.takeScreenshot("new_standing");
		type("standing quiet");
		check(ask(s -> Relations.data().quiet.contains(me(s).getUuidAsString())), "somebody does not want to be told");
		type("standing tell");
		type("relations reset " + wear());
	}

	private void clock() {
		String me = wear();
		type("relations points " + me + " free_camps set 12");
		type("relations set " + me + " free_camps enemy for 10");
		type("relations set " + me + " free_camps hostile for 30");
		check(shot(CAMPS) && ask(s -> Relations.minutesLeft(Who.of(me(s)), CAMPS)) == 30, "hostile for half an hour");
		server(s -> Relations.data().timed.forEach(t -> t.until = War.get().world.getTime() + 20));
		context.waitTicks(45);
		check(!shot(CAMPS) && standing(CAMPS) == 12, "and as it was before both of them: " + standing(CAMPS));
		type("relations set " + me + " free_camps enemy for 10");
		type("relations set " + me + " free_camps friendly");
		check(ask(s -> Relations.data().timed.isEmpty()), "something for good stops the clock");
	}

	private ServerPlayerEntity join(MinecraftServer s) {
		var profile = new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes("Friend".getBytes(java.nio.charset.StandardCharsets.UTF_8)), "Friend");
		var data = net.minecraft.server.network.ConnectedClientData.createDefault(profile, false);
		ServerPlayerEntity f = new ServerPlayerEntity(s, s.getOverworld(), profile, data.syncedOptions());
		var line = new net.minecraft.network.ClientConnection(net.minecraft.network.NetworkSide.SERVERBOUND);
		new io.netty.channel.embedded.EmbeddedChannel(line);
		s.getPlayerManager().onPlayerConnect(line, f, data);
		return f;
	}

	private void away() {
		server(this::join);
		context.waitTicks(45);
		server(s -> s.getPlayerManager().remove(s.getPlayerManager().getPlayer("Friend")));
		context.waitTicks(5);
		int known = ask(s -> War.get().save.people.size());
		type("relations set Friend free_camps enemy");
		type("relations let Friend salt_republic trade no");
		type("relations set Nobody_At_All free_camps ally");
		check(ask(s -> War.get().save.people.size()) == known, "nobody is made up");
		check(ask(s -> {
			ServerPlayerEntity f = join(s);
			SoldierEntity e = SoldierEntity.spawn(f.getEntityWorld(), new Vec3d(f.getX() + 8, f.getY(), f.getZ()), CAMPS, SoldierEntity.Role.MILITIA, -1);
			boolean b = War.angry(e, f) && Boolean.FALSE.equals(Relations.door(f.getUuid(), SALT, Relations.Door.TRADE));
			e.discard();
			s.getPlayerManager().remove(f);
			return b;
		}), "changed while they were away, and it counts when they come back");
	}

	private void undo() {
		String me = wear();
		type("relations reset " + me);
		type("relations join " + me + " salt_republic");
		type("relations points " + me + " salt_republic set 80");
		type("relations set " + me + " all enemy");
		check(shot(CAMPS) && ask(s -> War.get().person(me(s)).faction) == null, "everybody hates them, and they are thrown out");
		type("relations undo");
		check(!shot(CAMPS) && ask(s -> SALT.id.equals(War.get().person(me(s)).faction)) && standing(SALT) == 80, "taken back: a member again, 80 points");
		type("relations undo");
		check(standing(SALT) == 25, "undo again goes one further back: " + standing(SALT));
		type("relations undo");
		check(ask(s -> War.get().person(me(s)).faction) == null, "and again");
		type("relations history");
		context.takeScreenshot("new_history");
		int n = ask(s -> Relations.data().history.size());
		check(n >= 5, n + " things written down");
		type("relations reset " + me);
	}

	private void setups() {
		String me = wear();
		type("relations points " + me + " salt_republic set 55");
		type("relations set " + me + " collectors ally");
		type("relations let " + me + " free_camps armory yes");
		type("relations setup save mine " + me);
		type("relations setup load hated " + me);
		check(shot(CAMPS) && shot(SALT) && shot(Faction.COLLECTORS), "hated by everybody");
		type("relations setup load mine " + me);
		check(!shot(CAMPS) && !shot(Faction.COLLECTORS) && standing(SALT) == 55 && ask(s -> Boolean.TRUE.equals(Relations.door(me(s).getUuid(), CAMPS, Relations.Door.ARMORY))), "and as it was saved");
		type("relations setup load outlaw " + me);
		check(shot(CAMPS) && !shot(Faction.COLLECTORS), "outlaw");
		type("relations setup rename mine Mine_Too");
		check(ask(s -> Relations.data().setups.containsKey("mine_too")), "renamed");
		type("relations setup delete mine_too");
		type("relations setup delete hated");
		check(ask(s -> Relations.data().setups.isEmpty()), "deleted");
		type("relations reset " + me);
	}

	private void doors() {
		String me = wear();
		WarMap.Site s = go("village", 400);
		Faction f = ask(q -> War.get().owner(s));
		say(s.name() + " belongs to " + f.title);
		type("relations set " + me + " " + f.id + " friendly");
		type("relations let " + me + " " + f.id + " enter no");
		server(q -> {
			me(q).changeGameMode(net.minecraft.world.GameMode.SURVIVAL);
			com.doctornowhere.survival.Survival.safeFor(me(q), 0);
		});
		context.waitTicks(60);
		check(!shot(f), "they are asked to leave first");
		context.takeScreenshot("new_leave");
		context.waitTicks(200);
		check(shot(f), "and after that they are shot at");
		server(q -> me(q).changeGameMode(net.minecraft.world.GameMode.CREATIVE));
		type("relations set " + me + " " + f.id + " hostile");
		type("relations let " + me + " " + f.id + " enter yes");
		check(!shot(f), "hated, but allowed in");
		Vec3d in = ask(q -> new Vec3d(me(q).getX(), me(q).getY(), me(q).getZ()));
		server(q -> me(q).networkHandler.requestTeleport(s.x() + s.size().radius + 90, 150, s.z(), 0, 0));
		context.waitTicks(20);
		check(shot(f), "outside of it nothing has changed");
		server(q -> me(q).networkHandler.requestTeleport(in.x, in.y, in.z, 0, 0));
		context.waitTicks(20);
		type("relations let " + me + " " + f.id + " enter auto");
		type("relations let " + me + " " + f.id + " trade no");
		type("relations set " + me + " " + f.id + " friendly");
		check(!trades(f), "liked, but they do not sell to them");
		type("relations let " + me + " " + f.id + " trade yes");
		check(trades(f), "and now they do");
		type("relations let " + me + " " + f.id + " missions no");
		server(q -> Missions.act(me(q), "1"));
		check(ask(q -> Missions.of(me(q))) == null, "no work for them");
		type("relations let " + me + " " + f.id + " missions yes");
		type("relations set " + me + " " + f.id + " hostile");
		server(q -> Missions.act(me(q), "1"));
		check(ask(q -> Missions.of(me(q))) != null, "hated, but there is work for them");
		server(q -> Missions.act(me(q), "quit"));
		context.waitTicks(60);
		check(deeds().stream().anyMatch(d -> d.why.equals("you gave up on a mission of theirs")), "giving up on it is remembered");
		type("relations reset " + me);
	}

	private boolean trades(Faction f) {
		boolean b = ask(q -> {
			ServerPlayerEntity p = me(q);
			SoldierEntity t = SoldierEntity.spawn(p.getEntityWorld(), new Vec3d(p.getX() + 2, p.getY(), p.getZ()), f, SoldierEntity.Role.TRADER, -1);
			Talk.interact(t, p);
			boolean open = p.currentScreenHandler instanceof MerchantScreenHandler;
			p.closeHandledScreen();
			t.discard();
			return open;
		});
		context.waitTicks(5);
		return b;
	}

	private boolean opens(BlockPos d) {
		server(q -> Armories.act(me(q), "ask"));
		context.waitTicks(3);
		return ask(q -> War.get().world.getBlockState(d).get(DoorBlock.OPEN));
	}

	private void armory() {
		String me = wear();
		WarMap.Site s = go("big", 200);
		Faction f = ask(q -> War.get().owner(s));
		BlockPos door = ask(q -> {
			for (TownPlan.Lot l : TownPlan.of(s).all(TownPlan.Kind.ARMORY)) {
				int y = War.get().map.height(War.get().world, s);
				War.get().world.getChunk(l.cx() >> 4, l.cz() >> 4);
				for (BlockPos p : BlockPos.iterate(l.x0() - 1, y - 2, l.z0() - 1, l.x1() + 1, y + 4, l.z1() + 1)) if (War.get().world.getBlockState(p).isOf(Blocks.IRON_DOOR)) return p.toImmutable();
			}
			return null;
		});
		check(door != null, "an iron door in " + s.name());
		server(q -> me(q).networkHandler.requestTeleport(door.getX() + 0.5, door.getY(), door.getZ() - 1.5, 0, 0));
		context.waitTicks(20);
		type("relations set " + me + " " + f.id + " ally");
		type("relations let " + me + " " + f.id + " armory no");
		check(!opens(door), "a friend who is not let in");
		type("relations points " + me + " " + f.id + " set 0");
		type("relations let " + me + " " + f.id + " armory yes");
		check(opens(door), "a stranger who is");
		type("relations reset " + me);
	}

	private void sides() {
		WarMap.Site s = go("village", 500);
		Faction was = ask(q -> War.get().owner(s)), by = was == SALT ? ROAD : SALT;
		String quoted = "\"" + s.name() + "\"";
		type("relations reset " + wear());
		type("rebellion in " + quoted + " " + by.id + " small");
		context.waitTicks(430);
		int[] few = ask(q -> Rebellion.at(s.id()).count());
		type("rebellion stop");
		context.waitTicks(900); // they go home
		type("rebellion menu " + quoted + " huge true");
		context.takeScreenshot("new_rebellion_menu");
		type("rebellion in " + quoted + " " + by.id + " huge true");
		check(ask(q -> Rebellion.at(s.id())).plan.spreads(), "a big one that can spread");
		context.takeScreenshot("new_which_side");
		type("uprising rebels");
		check(ask(q -> Boolean.TRUE.equals(Rebellion.at(s.id()).side(me(q).getUuid()))), "with the rebels");
		check(ask(q -> people(s, e -> e.site == s.id() && e.role().fights).stream().noneMatch(e -> War.angry(e, me(q)))), "nobody knows yet");
		context.waitTicks(430);
		int[] many = ask(q -> Rebellion.at(s.id()).count());
		say("small: " + few[0] + " and " + few[1] + " more; huge: " + many[0] + " and " + many[1] + " more");
		check(many[0] + many[1] > (few[0] + few[1]) * 1.6, "a big one is bigger");
		check(ask(q -> {
			var guards = people(s, e -> e.site == s.id() && !e.attacker && e.faction() == was && e.role().fights);
			var rebels = people(s, e -> e.site == -1 && e.faction() == by && e.role().fights);
			say(guards.size() + " guards, " + rebels.size() + " rebels");
			return !guards.isEmpty() && !rebels.isEmpty() && guards.stream().allMatch(e -> War.angry(e, me(q))) && rebels.stream().noneMatch(e -> War.angry(e, me(q)));
		}), "the guards shoot at them, the rebels do not");
		type("uprising town");
		check(ask(q -> Boolean.TRUE.equals(Rebellion.at(s.id()).side(me(q).getUuid()))), "it is too late to change sides");
		context.takeScreenshot("new_uprising");
		int points = standing(by);
		type("rebellion win");
		check(ask(q -> War.get().owner(s)) == by && standing(by) == points + 8, "they won, and know who stood with them: " + points + ", " + standing(by));
		context.waitTicks(40);
	}

	private void spreading() {
		int n = ask(q -> Rebellion.waiting());
		say(n + " towns are going to hear of it");
		if (n == 0) { // it had no neighbours under the same flag
			WarMap.Site s = ask(q -> War.get().map.sites.stream().filter(x -> !War.get().town(x).overrun && !War.get().battles.containsKey(x.id()) && War.get().siteAt(me(q)) != x && War.get().map.neighbors(x).stream().filter(y -> War.get().owner(y) == War.get().owner(x) && !War.get().town(y).overrun).count() >= 2).findFirst().orElseThrow());
			Faction o = ask(q -> War.get().owner(s));
			for (int i = 0; i < 12 && ask(q -> Rebellion.waiting()) == 0 && ask(q -> War.get().owner(s)) == o; i++) type("rebellion in \"" + s.name() + "\" " + (o == SALT ? ROAD : SALT).id + " huge true");
			n = ask(q -> Rebellion.waiting());
		}
		check(n > 0, "it spreads to " + n);
		int before = ask(q -> War.get().save.news.size());
		int t = 0;
		while (t < 2600 && ask(q -> Rebellion.waiting()) >= n) {
			context.waitTicks(100);
			t += 100;
		}
		say("after " + t / 20 + " s: " + ask(q -> Rebellion.waiting()) + " still waiting, " + (ask(q -> War.get().save.news.size()) - before) + " more lines of news");
		check(ask(q -> Rebellion.waiting()) != n || t < 2600, "the next town rises by itself");
		type("rebellion calm");
		check(ask(q -> Rebellion.waiting()) == 0, "and an admin can stop it there");
	}

	private void change() {
		WarMap.Site s = go("village", 400);
		Faction was = ask(q -> War.get().owner(s)), to = was == SALT ? ROAD : SALT;
		int n = ask(q -> people(s, e -> e.site == s.id()).size());
		type("relations event switch \"" + s.name() + "\" " + to.id);
		check(ask(q -> War.get().owner(s)) == was, "for a moment they only take the flag down");
		context.waitTicks(300);
		int now = ask(q -> people(s, e -> e.site == s.id() && e.faction() == to).size()), old = ask(q -> people(s, e -> e.site == s.id() && e.faction() == was).size());
		say(n + " people before, " + now + " under the new flag, " + old + " under the old one");
		check(ask(q -> War.get().owner(s)) == to && now >= n * 0.7 && old == 0, "the town has changed sides, and its people with it");
		context.takeScreenshot("new_switched");
		type("relations undo");
		context.waitTicks(10);
		check(ask(q -> War.get().owner(s)) == was, "and it can be taken back");
	}

	private void coup() {
		String me = wear();
		type("relations points " + me + " free_camps set 70");
		type("relations points " + me + " pale_road set 40");
		type("relations between free_camps pale_road alliance");
		String old = ask(q -> Events.leader(CAMPS));
		type("relations event coup free_camps");
		String now = ask(q -> Events.leader(CAMPS));
		say(old + " is gone, " + now + " has come");
		check(!now.equals(old) && ask(q -> Pacts.now(CAMPS, ROAD)).equals("War") && standing(CAMPS) == 0 && standing(ROAD) == 40, "somebody new, no more treaties, and no more friends");
		context.waitTicks(30);
		context.takeScreenshot("new_coup");
		type("relations undo");
		check(ask(q -> Events.leader(CAMPS)).equals(old) && ask(q -> Pacts.now(CAMPS, ROAD)).equals("Alliance") && standing(CAMPS) == 70, "and taken back");
		type("relations reset " + me);
	}

	private void surrender() {
		int a = ask(q -> Events.towns(War.get(), CAMPS).size()), b = ask(q -> Events.towns(War.get(), SALT).size());
		WarMap.Site capital = ask(q -> Events.capital(War.get(), CAMPS));
		type("relations event surrender free_camps salt_republic");
		int c = ask(q -> Events.towns(War.get(), CAMPS).size()), d = ask(q -> Events.towns(War.get(), SALT).size());
		say("Camps " + a + " to " + c + ", Salt " + b + " to " + d);
		check(c < a && d > b && c >= 1 && ask(q -> War.get().owner(capital)) == CAMPS && ask(q -> Campaign.peace(CAMPS, SALT)), "about half of the towns, not the capital, and a truce");
		type("relations undo");
		check(ask(q -> Events.towns(War.get(), CAMPS).size()) == a, "and taken back");
		type("relations event surrender glass_eye salt_republic everything");
		check(ask(q -> Events.towns(War.get(), Faction.GLASS_EYE).isEmpty() && War.get().save.sides[Faction.GLASS_EYE.ordinal()].returns > 0), "everything: they are gone, until they come back");
		int k = ask(q -> Relations.data().history.size());
		type("relations undo");
		check(ask(q -> Events.towns(War.get(), Faction.GLASS_EYE).isEmpty()), "and that cannot be taken back");
		say(k + " things written down");
	}

	private void pages() {
		menu();
		shot("home", 48);
		click(0);
		click(8);
		shot("player", 8);
		click(13);
		shot("pair", 47);
		click(47);
		check(ask(s -> Boolean.TRUE.equals(Relations.door(me(s).getUuid(), Faction.ALL[2], Relations.Door.TRADE))), "trading: always");
		click(20);
		check(ask(s -> Relations.minutesLeft(Who.of(me(s)), Faction.ALL[2])) == 10, "ally, for ten minutes");
		shot("pair_after", 4);
		click(45);
		click(0);
		shot("setups", 0);
		click(49);
		check(ask(s -> Relations.data().setups.size()) == 1, "saved from the menu");
		click(4, SlotActionType.QUICK_MOVE);
		check(ask(s -> Relations.data().setups.isEmpty()), "and deleted");
		click(45);
		click(45);
		click(47);
		shot("which", 11);
		click(13);
		shot("other", 14);
		click(14);
		shot("pact", 24);
		click(22);
		check(ask(s -> Pacts.now(Faction.ALL[2], Faction.ALL[3])).equals("Alliance"), "an alliance from the menu");
		click(40);
		check(ask(s -> Pacts.held(Faction.ALL[2], Faction.ALL[3])), "and it stays");
		click(45);
		click(45);
		click(45);
		click(50);
		shot("changes", 1);
		click(0);
		check(!ask(s -> Pacts.held(Faction.ALL[2], Faction.ALL[3])), "taken back from the menu");
		click(45);
		click(48);
		shot("events", 21);
		click(19);
		shot("towns", 3);
		click(3);
		click(48);
		click(50);
		shot("rebellion", 48);
		click(45);
		click(45);
		click(21);
		String old = ask(s -> Events.leader(Faction.ALL[3]));
		click(14);
		check(!ask(s -> Events.leader(Faction.ALL[3])).equals(old) && context.computeOnClient(c -> !(c.currentScreen instanceof HandledScreen<?>)), "a coup from the menu, and it closes so that one can see it");
	}
}
