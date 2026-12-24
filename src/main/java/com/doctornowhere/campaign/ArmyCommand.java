package com.doctornowhere.campaign;

import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.command.CommandSource;
import net.minecraft.command.argument.EntityArgumentType;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

/** /army and /faction, for players. Both do nothing until the server has switched them on, and everything is checked here. */
public final class ArmyCommand {
	private static final String[] MODES = {"follow", "hold", "attack", "back"};

	private ArmyCommand() {}

	private interface Order {
		String give(Campaign c, ServerPlayerEntity p) throws CommandSyntaxException;
	}

	public static void register(CommandDispatcher<ServerCommandSource> d) {
		var army = literal("army").executes(c -> run(c, true, ArmyCommand::panel))
				.then(literal("call").executes(c -> run(c, true, (k, p) -> call(k, p, Ranks.people(Ranks.rank(k, p)))))
						.then(argument("people", IntegerArgumentType.integer(1, 1000)).executes(c -> run(c, true, (k, p) -> call(k, p, IntegerArgumentType.getInteger(c, "people"))))))
				.then(literal("dismiss").executes(c -> run(c, true, (k, p) -> {
					Army a = with(k, p);
					if (a == null) return "Nobody is with you.";
					dismiss(k, a);
					return "";
				})))
				.then(literal("formation").then(argument("formation", StringArgumentType.word()).suggests((c, b) -> CommandSource.suggestMatching(Arrays.stream(Formation.values()).map(f -> f.name().toLowerCase(Locale.ROOT)), b))
						.executes(c -> run(c, true, (k, p) -> formation(k, p, StringArgumentType.getString(c, "formation"))))))
				.then(literal("battle").then(argument("order", StringArgumentType.word()).suggests((c, b) -> CommandSource.suggestMatching(java.util.stream.Stream.concat(Arrays.stream(Formation.values()).filter(f -> f != Formation.COLUMN && f != Formation.RESERVE).map(f -> f.name().toLowerCase(Locale.ROOT)), java.util.stream.Stream.of("advance", "hold", "press", "withdraw", "reserves")), b))
						.executes(c -> run(c, true, (k, p) -> battle(k, p, StringArgumentType.getString(c, "order"))))))
				.then(literal("send").then(argument("town", StringArgumentType.greedyString()).suggests((c, b) -> CommandSource.suggestMatching(towns(c.getSource()), b))
						.executes(c -> run(c, true, (k, p) -> send(k, p, StringArgumentType.getString(c, "town"))))))
				.then(literal("raise").then(argument("people", IntegerArgumentType.integer(8, 1000)).executes(c -> run(c, true, (k, p) -> raise(k, p, IntegerArgumentType.getInteger(c, "people"))))));
		for (String m : MODES) army.then(literal(m).executes(c -> run(c, true, (k, p) -> {
			Army a = with(k, p);
			if (a == null || a.seen == null) return "Nobody is with you. /army call";
			a.seen.order(m, p);
			return "";
		})));
		d.register(army);
		d.register(literal("faction").executes(c -> run(c, false, ArmyCommand::about))
				.then(literal("create").then(argument("name", StringArgumentType.greedyString()).executes(c -> run(c, false, (k, p) -> {
					String no = PlayerFactions.create(k, p, StringArgumentType.getString(c, "name"));
					return no != null ? no : said(p, "It is yours. /faction color, /faction invite and /faction claim come next.");
				}))))
				.then(literal("color").then(argument("color", StringArgumentType.greedyString()).suggests((c, b) -> CommandSource.suggestMatching(Arrays.stream(Formatting.values()).filter(Formatting::isColor).map(Formatting::getName), b))
						.executes(c -> run(c, false, (k, p) -> led(k, p, o -> PlayerFactions.color(k, o, StringArgumentType.getString(c, "color")))))))
				.then(literal("emblem").then(argument("emblem", StringArgumentType.word()).suggests((c, b) -> CommandSource.suggestMatching(PlayerFactions.EMBLEMS, b)).executes(c -> run(c, false, (k, p) -> led(k, p, o -> {
					int i = Arrays.asList(PlayerFactions.EMBLEMS).indexOf(StringArgumentType.getString(c, "emblem"));
					if (i < 0) return "One of: " + String.join(", ", PlayerFactions.EMBLEMS);
					o.emblem = i;
					return null;
				})))))
				.then(literal("invite").then(argument("player", EntityArgumentType.player()).executes(c -> run(c, false, (k, p) -> {
					CampaignSave.Own o = PlayerFactions.of(k, p);
					ServerPlayerEntity t = EntityArgumentType.getPlayer(c, "player");
					if (!PlayerFactions.trusted(o, p)) return "Only its leader and officers can ask somebody in.";
					if (o.members.containsKey(t.getUuidAsString())) return "They are with you already.";
					if (!o.invited.contains(t.getUuidAsString())) o.invited.add(t.getUuidAsString());
					t.sendMessage(Text.literal(p.getGameProfile().name() + " wants you in " + o.name + ". ").append(button("Join", "/faction join " + o.name, "")), false);
					return said(p, "Asked.");
				}))))
				.then(literal("join").then(argument("name", StringArgumentType.greedyString()).executes(c -> run(c, false, (k, p) -> {
					for (CampaignSave.Own o : k.save.own) if (o.name.equalsIgnoreCase(StringArgumentType.getString(c, "name").trim())) {
						String no = PlayerFactions.join(k, o, p);
						return no != null ? no : said(p, "You belong to " + o.name + " now.");
					}
					return "There is no side by that name.";
				}))))
				.then(literal("leave").executes(c -> run(c, false, (k, p) -> {
					CampaignSave.Own o = PlayerFactions.of(k, p);
					if (o == null) return "You do not belong to one.";
					PlayerFactions.remove(k, o, p.getUuidAsString());
					return said(p, "You belong to nobody now.");
				})))
				.then(member("kick", (k, o, p, id) -> {
					if (!PlayerFactions.trusted(o, p) || id.equals(o.leader) || "officer".equals(o.members.get(id)) && !PlayerFactions.leads(o, p)) return "That is not for you to decide.";
					PlayerFactions.remove(k, o, id);
					return null;
				}))
				.then(member("promote", (k, o, p, id) -> {
					if (!PlayerFactions.leads(o, p)) return "Only its leader can do that.";
					o.members.put(id, "officer");
					return null;
				}))
				.then(member("demote", (k, o, p, id) -> {
					if (!PlayerFactions.leads(o, p) || id.equals(o.leader)) return "Only its leader can do that, and not to themselves.";
					o.members.put(id, "member");
					return null;
				}))
				.then(member("transfer", (k, o, p, id) -> {
					if (!PlayerFactions.leads(o, p)) return "Only its leader can do that.";
					o.leader = id;
					o.members.put(id, "officer");
					return null;
				}))
				.then(literal("banner").executes(c -> run(c, false, (k, p) -> {
					CampaignSave.Own o = PlayerFactions.of(k, p);
					if (o == null) return "You do not belong to one.";
					if (!com.doctornowhere.survival.Life.pay(p, net.minecraft.item.Items.EMERALD, 1)) return "It costs an emerald.";
					p.getInventory().offerOrDrop(PlayerFactions.banner(k, o));
					return "";
				})))
				.then(literal("base").executes(c -> run(c, false, (k, p) -> led(k, p, o -> PlayerFactions.base(k, o, p)))))
				.then(literal("give").executes(c -> run(c, false, ArmyCommand::give)))
				.then(literal("truce").then(side().executes(c -> run(c, false, (k, p) -> led(k, p, o -> pact(k, o, p, StringArgumentType.getString(c, "side"), false))))))
				.then(literal("trade").then(side().executes(c -> run(c, false, (k, p) -> led(k, p, o -> pact(k, o, p, StringArgumentType.getString(c, "side"), true))))))
				.then(literal("gift").then(argument("emeralds", IntegerArgumentType.integer(1, 640)).then(side().executes(c -> run(c, false, (k, p) -> gift(k, p, StringArgumentType.getString(c, "side"), IntegerArgumentType.getInteger(c, "emeralds")))))))
				.then(literal("claim").executes(c -> run(c, false, (k, p) -> led(k, p, o -> PlayerFactions.claim(k, o, p)))))
				.then(literal("disband").executes(c -> run(c, false, (k, p) -> led(k, p, o -> {
					PlayerFactions.disband(k, o);
					return null;
				}))))
				.then(literal("ally").then(side().executes(c -> run(c, false, (k, p) -> led(k, p, o -> ally(k, o, p, StringArgumentType.getString(c, "side")))))))
				.then(literal("war").then(side().executes(c -> run(c, false, (k, p) -> led(k, p, o -> {
					Faction f = find(k, StringArgumentType.getString(c, "side"));
					if (f == null || f.ordinal() == o.slot) return "There is no side by that name.";
					k.ally(Faction.at(o.slot), f, false);
					return null;
				}))))));
	}

	private interface Member {
		String on(Campaign c, CampaignSave.Own o, ServerPlayerEntity p, String id);
	}

	private static com.mojang.brigadier.builder.LiteralArgumentBuilder<ServerCommandSource> member(String name, Member what) {
		return literal(name).then(argument("player", StringArgumentType.word()).suggests((c, b) -> CommandSource.suggestMatching(c.getSource().getPlayerNames(), b)).executes(c -> run(c, false, (k, p) -> {
			CampaignSave.Own o = PlayerFactions.of(k, p);
			if (o == null) return "You do not belong to one.";
			String want = StringArgumentType.getString(c, "player");
			for (String id : o.members.keySet()) if (want.equalsIgnoreCase(who(k, id))) {
				String no = what.on(k, o, p, id);
				return no != null ? no : said(p, "Done.");
			}
			return "Nobody by that name belongs to " + o.name + ".";
		})));
	}

	private static com.mojang.brigadier.builder.RequiredArgumentBuilder<ServerCommandSource, String> side() {
		return argument("side", StringArgumentType.greedyString()).suggests((c, b) -> CommandSource.suggestMatching(Campaign.get() == null ? List.<String>of() : Arrays.stream(Faction.EVERY).filter(f -> !f.players() || PlayerFactions.by(Campaign.get(), f) != null).map(War::title).toList(), b));
	}

	static Faction find(Campaign c, String s) {
		String want = s.trim().replaceFirst("(?i)^the ", "");
		for (Faction f : Faction.EVERY) if ((!f.players() || PlayerFactions.by(c, f) != null) && (f.id.equalsIgnoreCase(want) || War.title(f).replaceFirst("^The ", "").equalsIgnoreCase(want))) return f;
		return null;
	}

	/** The other side has to want it. Players decide for themselves; the rest go by what they think of you. */
	private static String ally(Campaign c, CampaignSave.Own o, ServerPlayerEntity p, String name) {
		Faction f = find(c, name);
		if (f == null || f.ordinal() == o.slot) return "There is no side by that name.";
		if (Campaign.friends(Faction.at(o.slot), f)) return "You are allies already.";
		if (f.players()) {
			CampaignSave.Own t = PlayerFactions.by(c, f);
			String key = "ally:" + o.slot;
			if (o.invited.remove("ally:" + t.slot)) {
				c.ally(Faction.at(o.slot), f, true);
				return null;
			}
			if (!t.invited.contains(key)) t.invited.add(key);
			ServerPlayerEntity l = c.war.server.getPlayerManager().getPlayer(UUID.fromString(t.leader));
			if (l != null) l.sendMessage(Text.literal(o.name + " want an alliance. ").append(button("Agree", "/faction ally " + o.name, "")), false);
			return said(p, "Asked. They have to agree.");
		}
		if (f.hostileToStrangers()) return War.title(f) + " do not have allies.";
		int k = c.war.person(p).standing.getOrDefault(f.id, 0) + c.realm(f.ordinal()).feeling[o.slot];
		if (k < 40) return War.title(f) + " do not know you well enough. Their opinion of you is " + k + " and it would have to be 40.";
		c.ally(Faction.at(o.slot), f, true);
		return null;
	}

	/** A truce, or open roads as well. */
	private static String pact(Campaign c, CampaignSave.Own o, ServerPlayerEntity p, String name, boolean trade) {
		Faction f = find(c, name), us = Faction.at(o.slot);
		if (f == null || f == us) return "There is no side by that name.";
		if (Campaign.friends(us, f)) return "You are allies already.";
		String word = trade ? "trade" : "truce";
		if (f.players()) {
			CampaignSave.Own t = PlayerFactions.by(c, f);
			if (o.invited.remove(word + ":" + t.slot)) {
				if (trade) c.talks.trade(us, f);
				else c.talks.truce(us, f, false);
				return null;
			}
			if (!t.invited.contains(word + ":" + o.slot)) t.invited.add(word + ":" + o.slot);
			ServerPlayerEntity l = c.war.server.getPlayerManager().getPlayer(UUID.fromString(t.leader));
			if (l != null) l.sendMessage(Text.literal(o.name + (trade ? " want to trade with you. " : " want a truce. ")).append(button("Agree", "/faction " + word + " " + o.name, "")), false);
			return said(p, "Asked. They have to agree.");
		}
		if (c.war.save.sides[f.ordinal()].returns >= 0) return War.title(f) + " are gone.";
		int k = c.war.person(p).standing.getOrDefault(f.id, 0) / 2 + c.realm(f.ordinal()).feeling[o.slot], need = (trade ? 15 : -15) + (f.hostileToStrangers() ? 30 : 0);
		if (k < need) return War.title(f) + " will not hear of it. Their opinion of you is " + k + " and it would have to be " + need + ". Presents help: /faction gift";
		if (trade) c.talks.trade(us, f);
		else c.talks.truce(us, f, Campaign.peace(us, f));
		return null;
	}

	/** Emeralds change people's minds, up to a point. */
	private static String gift(Campaign c, ServerPlayerEntity p, String name, int n) {
		CampaignSave.Own o = PlayerFactions.of(c, p);
		Faction f = find(c, name);
		if (o == null) return "You do not belong to one.";
		if (f == null || f.ordinal() == o.slot) return "There is no side by that name.";
		if (!com.doctornowhere.survival.Life.pay(p, net.minecraft.item.Items.EMERALD, n)) return "You do not have " + n + " emeralds.";
		Realm r = c.realm(f.ordinal());
		r.treasury += n;
		int was = r.feeling[o.slot], by = (int) Math.ceil(n * 0.9 * (was > 40 ? 0.35 : was > 0 ? 0.7 : 1));
		r.feeling[o.slot] = Math.min(75, Math.max(was, was + by));
		return said(p, War.title(f) + " have taken it. Their opinion of you was " + was + " and is " + r.feeling[o.slot] + " now.");
	}

	/** Whatever they can eat out of somebody's hand goes into the stores. */
	private static String give(Campaign c, ServerPlayerEntity p) {
		CampaignSave.Own o = PlayerFactions.of(c, p);
		if (!PlayerFactions.home(o, p.getX(), p.getZ())) return "Do that at your base. /faction base";
		var s = p.getMainHandStack();
		var food = s.get(net.minecraft.component.DataComponentTypes.FOOD);
		if (food == null) return "Hold something they can eat.";
		int n = s.getCount();
		o.food += n * Math.max(1, food.nutrition()) * 0.5;
		s.decrement(n);
		return said(p, "The stores have food for " + (int) (o.food / Math.max(1, o.folk * 0.06) * 40 / 1200) + " days now, for " + o.folk + " people. More of them come while there is plenty.");
	}

	private static String who(Campaign c, String uuid) {
		UUID u = UUID.fromString(uuid);
		ServerPlayerEntity p = c.war.server.getPlayerManager().getPlayer(u);
		if (p != null) return p.getGameProfile().name();
		return c.save.names.getOrDefault(uuid, uuid.substring(0, 8));
	}

	private interface Led {
		String on(CampaignSave.Own o);
	}

	private static String led(Campaign c, ServerPlayerEntity p, Led what) {
		CampaignSave.Own o = PlayerFactions.of(c, p);
		if (o == null) return "You do not belong to one. /faction create";
		if (!PlayerFactions.leads(o, p)) return "Only its leader can do that.";
		String no = what.on(o);
		return no != null ? no : said(p, "Done.");
	}

	private static String said(ServerPlayerEntity p, String s) {
		p.sendMessage(Text.literal(s).formatted(Formatting.GRAY), false);
		return "";
	}

	static MutableText button(String says, String command, String tip) {
		return Text.literal("[" + says + "] ").styled(s -> s.withColor(Formatting.GREEN).withClickEvent(new ClickEvent.RunCommand(command)).withHoverEvent(new HoverEvent.ShowText(Text.literal(tip.isEmpty() ? command : tip))));
	}

	private static List<String> towns(ServerCommandSource s) {
		Campaign c = Campaign.get();
		ServerPlayerEntity p = s.getPlayer();
		if (c == null || p == null) return List.of();
		List<String> l = new ArrayList<>();
		var w = c.war.person(p);
		for (WarMap.Site t : c.war.map.sites) if (w.seen.contains(t.id()) || w.heard.contains(t.id())) l.add(t.name());
		return l;
	}

	/** An empty answer is a good one. */
	private static int run(CommandContext<ServerCommandSource> x, boolean army, Order what) throws CommandSyntaxException {
		Campaign c = Campaign.get();
		ServerPlayerEntity p = x.getSource().getPlayerOrThrow();
		if (c == null) {
			x.getSource().sendError(Text.literal("There is no campaign in this world."));
			return 0;
		}
		if (army ? !c.settings().playerCommand : !c.settings().playerFactions) {
			x.getSource().sendError(Text.literal((army ? "Players do not lead soldiers here." : "Players cannot start their own side here.") + " An admin can change that: /campaign set " + (army ? "playerCommand" : "playerFactions") + " on"));
			return 0;
		}
		c.save.names.put(p.getUuidAsString(), p.getGameProfile().name());
		String no = what.give(c, p);
		if (no == null || no.isEmpty()) return 1;
		x.getSource().sendError(Text.literal(no));
		return 0;
	}

	// ---------------------------------------------------------------- leading people

	/** The people who are with a player just now. */
	static Army with(Campaign c, ServerPlayerEntity p) {
		for (Army a : c.save.armies) if (a.order == Army.Order.SERVE && p.getUuidAsString().equals(a.player)) return a;
		return null;
	}

	private static String panel(Campaign c, ServerPlayerEntity p) {
		Faction f = Faction.byId(String.valueOf(c.war.person(p).faction));
		if (f == null) return "You belong to nobody. Join a side first: talk to an official in one of their towns.";
		int rank = Ranks.rank(c, p);
		Army a = with(c, p);
		MutableText t = Text.literal(Ranks.TITLES[rank] + " of " + War.title(f) + (c.settings().playerRanks && PlayerFactions.of(c, p) == null ? ", " + Ranks.of(c, p).merit + " merit" : "") + ". ").formatted(Formatting.GOLD);
		if (Ranks.people(rank) == 0) t.append(Text.literal("Nobody follows a " + Ranks.TITLES[rank] + " yet.").formatted(Formatting.GRAY));
		else if (a == null) t.append(button("Call " + Math.min(Ranks.people(rank), c.room()), "/army call", "From the nearest army or town of yours"));
		else {
			t.append(Text.literal(a.fit() + " people with you.\n").formatted(Formatting.GRAY));
			for (String m : MODES) t.append(button(m.substring(0, 1).toUpperCase(Locale.ROOT) + m.substring(1), "/army " + m, ""));
			t.append(button("Dismiss", "/army dismiss", "")).append("\n");
			for (Formation k : Formation.values()) t.append(button(k.title.substring(0, 1).toUpperCase(Locale.ROOT) + k.title.substring(1), "/army formation " + k.name().toLowerCase(Locale.ROOT), ""));
		}
		if (rank >= Ranks.CAPTAIN) t.append(Text.literal("\nWhole armies: /army send <town>. In a battle: /army battle <order>.").formatted(Formatting.DARK_GRAY));
		p.sendMessage(t, false);
		return "";
	}

	private static String call(Campaign c, ServerPlayerEntity p, int n) {
		Faction f = Faction.byId(String.valueOf(c.war.person(p).faction));
		if (f == null) return "You belong to nobody.";
		int most = Math.min(Ranks.people(Ranks.rank(c, p)), Math.max(4, c.room() - c.active()));
		if (Ranks.people(Ranks.rank(c, p)) == 0) return "Nobody follows a " + Ranks.TITLES[Ranks.rank(c, p)] + " yet.";
		if (with(c, p) != null) return "You have people with you already. /army dismiss";
		n = Math.min(n, most);
		Army from = null;
		for (Army a : c.save.armies) if (a.fights() && a.faction == f.ordinal() && a.engagement < 0 && a.player == null && a.fit() > n && Math.hypot(a.x - p.getX(), a.z - p.getZ()) < 260 && (from == null || Math.hypot(a.x - p.getX(), a.z - p.getZ()) < Math.hypot(from.x - p.getX(), from.z - p.getZ()))) from = a;
		Army mine;
		if (from != null) mine = c.split(from, n);
		else {
			WarMap.Site s = c.war.map.near(p.getX(), p.getZ(), 60);
			if (s == null || c.war.owner(s) != f || c.war.town(s).overrun || c.city(s.id()).recruits < 3) return "There is nobody of yours near enough. Go to one of your towns, or to an army.";
			n = (int) Math.min(n, c.city(s.id()).recruits);
			c.city(s.id()).recruits -= n;
			mine = c.raise(f, s, Math.max(4, n));
		}
		c.serve(mine, p);
		if (mine.seen == null) {
			dismiss(c, mine);
			return "There is no room for them here.";
		}
		return said(p, mine.fit() + " people are with you.");
	}

	static void dismiss(Campaign c, Army a) {
		a.player = null;
		c.release(a);
		a.seen = null;
		WarMap.Site h = c.war.map.byId(a.home);
		if (h != null) c.send(a, h, Army.Order.MARCH);
	}

	private static String formation(Campaign c, ServerPlayerEntity p, String s) {
		Formation f = Formation.of(s);
		if (f == null) return "One of: " + Arrays.stream(Formation.values()).map(k -> k.name().toLowerCase(Locale.ROOT)).toList();
		Army a = with(c, p);
		if (a == null) return "Nobody is with you.";
		for (Squad q : a.squads) q.formation = f;
		return "";
	}

	/** Takes charge of a battle: from a Captain up, for the length of it. */
	private static String battle(Campaign c, ServerPlayerEntity p, String s) {
		if (Ranks.rank(c, p) < Ranks.CAPTAIN) return "A Captain could do that. You are a " + Ranks.TITLES[Ranks.rank(c, p)] + ".";
		Faction f = Faction.byId(String.valueOf(c.war.person(p).faction));
		for (Engagement e : c.save.fights) {
			if (e.over || Math.hypot(e.x - p.getX(), e.z - p.getZ()) > 220) continue;
			Engagement.Side side = f.ordinal() == e.a.faction ? e.a : f.ordinal() == e.b.faction ? e.b : null;
			if (side == null) continue;
			for (int id : side.armies) {
				Army a = c.army(id);
				if (a == null) continue;
				if (a.player != null && !a.player.equals(p.getUuidAsString())) return "Somebody else is in command here.";
			}
			for (int id : side.armies) if (c.army(id) != null) c.army(id).player = p.getUuidAsString();
			Formation k = Formation.of(s);
			if (k != null) {
				if (k == Formation.COLUMN || k == Formation.RESERVE) return "Not in the middle of a battle.";
				side.formation = k;
			} else if (s.equals("reserves")) {
				for (int id : side.armies) if (c.army(id) != null) for (Squad q : c.army(id).squads) q.reserve = false;
			} else try {
				side.action = Mind.Action.valueOf(s.toUpperCase(Locale.ROOT));
			} catch (IllegalArgumentException x) {
				return "A formation, or advance, hold, press, withdraw or reserves.";
			}
			side.next = 0;
			c.speak(e, side, k != null ? Engagement.voice(k) : s.equals("reserves") ? "keep" : s.equals("press") ? "press" : s.equals("withdraw") ? "back" : s.equals("advance") ? "wedge" : "line", false);
			c.say(e, side, p.getGameProfile().name() + ": \"" + (k != null ? Engagement.order(k) : s.equals("reserves") ? "Everybody. Now." : s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1) + "!") + "\"", true);
			return "";
		}
		return "None of your people are fighting near here.";
	}

	private static String send(Campaign c, ServerPlayerEntity p, String town) {
		if (Ranks.rank(c, p) < Ranks.CAPTAIN) return "A Captain could do that. You are a " + Ranks.TITLES[Ranks.rank(c, p)] + ".";
		Faction f = Faction.byId(String.valueOf(c.war.person(p).faction));
		WarMap.Site to = null;
		for (WarMap.Site s : c.war.map.sites) if (s.name().equalsIgnoreCase(town.trim())) to = s;
		if (to == null) return "There is no town by that name.";
		Army best = null;
		for (Army a : c.save.armies) if (a.fights() && a.faction == f.ordinal() && a.engagement < 0 && a.order != Army.Order.SERVE && a.fit() > 7 && a.size() <= Ranks.people(Ranks.rank(c, p)) && (best == null || to.distance(a.x, a.z) < to.distance(best.x, best.z))) best = a;
		if (best == null) return "There is no army you may give orders to that is free.";
		String no = c.send(best, to, Army.Order.MARCH);
		if (no != null) return no;
		return said(p, "The " + best.name + ", " + best.fit() + " strong, is leaving for " + to.name() + ".");
	}

	/** Only for a side of one's own: the others raise theirs themselves. */
	private static String raise(Campaign c, ServerPlayerEntity p, int n) {
		CampaignSave.Own o = PlayerFactions.of(c, p);
		if (!PlayerFactions.trusted(o, p)) return "Only the leader and officers of a side that players started can do that.";
		if (PlayerFactions.home(o, p.getX(), p.getZ())) { // the ones who have come to the flag
			if (o.folk < 8) return "Only " + o.folk + " people have come to your flag so far. They come while there is food: /faction give";
			n = Math.min(Math.min(n, o.folk), c.settings().maxArmySize);
			o.folk -= n;
			Army a = c.volunteers(Faction.at(o.slot), o.x, o.z, n);
			return said(p, "The " + a.name + " is ready, " + a.size() + " strong. /army send <town>");
		}
		WarMap.Site s = c.war.map.near(p.getX(), p.getZ(), 30);
		if (s == null || c.war.owner(s).ordinal() != o.slot) return "Do that in one of your own towns, or at your base.";
		City k = c.city(s.id());
		if (k.recruits < 8) return "Only " + (int) k.recruits + " people in " + s.name() + " are ready. It gets more with time, food and barracks.";
		n = (int) Math.min(Math.min(n, k.recruits), c.settings().maxArmySize);
		k.recruits -= n;
		Army a = c.raise(Faction.at(o.slot), s, n);
		return said(p, "The " + a.name + " is ready, " + a.size() + " strong. /army send <town>");
	}

	private static String about(Campaign c, ServerPlayerEntity p) {
		CampaignSave.Own o = PlayerFactions.of(c, p);
		if (o == null) {
			MutableText t = Text.literal("You have no side of your own. /faction create <name>").formatted(Formatting.GRAY);
			for (CampaignSave.Own k : c.save.own) t.append(Text.literal("\n" + k.name + ", led by " + who(c, k.leader) + ", " + k.members.size() + " players").styled(s -> s.withColor(Campaign.bright(k.color))));
			p.sendMessage(t, false);
			return "";
		}
		Faction f = Faction.at(o.slot);
		int towns = 0, men = 0;
		double people = 0;
		for (WarMap.Site s : c.war.map.sites) if (c.war.owner(s) == f && !c.war.town(s).overrun) {
			towns++;
			people += c.city(s.id()).people;
		}
		for (Army a : c.save.armies) if (a.faction == o.slot && a.fights()) men += a.size();
		Realm r = c.realm(o.slot);
		List<String> allies = new ArrayList<>();
		for (Faction k : Faction.EVERY) if (k != f && Campaign.friends(f, k)) allies.add(War.title(k));
		List<String> names = new ArrayList<>();
		o.members.forEach((id, what) -> names.add(who(c, id) + (id.equals(o.leader) ? " (leader)" : what.equals("officer") ? " (officer)" : "")));
		p.sendMessage(Text.literal(o.name).styled(s -> s.withColor(Campaign.bright(o.color)).withBold(true)).append(Text.literal("\n" + String.join(", ", names) + "\n" + towns + " towns with " + (int) people + " people, " + men + " soldiers. Treasury " + (int) r.treasury + ". Working on " + Realm.Tech.values()[r.studying].title + ".\nAllies: " + (allies.isEmpty() ? "none" : String.join(", ", allies)) + (o.capital >= 0 ? ". Capital: " + c.war.map.byId(o.capital).name() : "")).styled(s -> s.withColor(Formatting.GRAY).withBold(false))), false);
		return "";
	}
}
