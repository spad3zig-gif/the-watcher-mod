package com.doctornowhere.campaign;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.command.CommandSource;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.Vec3d;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

/** /campaign. Anybody may read; only admins may change anything. */
public final class CampaignCommand {
	private CampaignCommand() {}

	private interface Say {
		Text what(Campaign c, ServerCommandSource s);
	}

	private static int read(ServerCommandSource s, Say say) {
		Campaign c = Campaign.get();
		if (c == null) {
			s.sendError(Text.literal("There is no campaign in this world, or it is switched off: /campaign set enabled on"));
			return 0;
		}
		Text t = say.what(c, s);
		if (t == null) return 0;
		s.sendFeedback(() -> t, false);
		return 1;
	}

	private static MutableText grey(String s) {
		return Text.literal(s).formatted(Formatting.GRAY);
	}

	private static MutableText side(int f) {
		return Text.literal(War.title(Faction.at(f)).replaceFirst("^The ", "")).styled(t -> t.withColor(Campaign.bright(War.color(Faction.at(f)))));
	}

	public static void register(CommandDispatcher<ServerCommandSource> d) {
		Predicate<ServerCommandSource> admin = CommandManager.<ServerCommandSource>requirePermissionLevel(CommandManager.GAMEMASTERS_CHECK);
		var factions = (com.mojang.brigadier.suggestion.SuggestionProvider<ServerCommandSource>) (c, b) -> CommandSource.suggestMatching(Arrays.stream(Faction.ALL).map(f -> f.id), b);
		d.register(literal("campaign").executes(c -> read(c.getSource(), (k, s) -> grey(k.describe())))
				.then(literal("status").executes(c -> read(c.getSource(), (k, s) -> grey(k.describe()))))
				.then(literal("armies").executes(c -> read(c.getSource(), CampaignCommand::armies)))
				.then(literal("army").then(argument("id", IntegerArgumentType.integer(1)).executes(c -> read(c.getSource(), (k, s) -> army(k, k.army(IntegerArgumentType.getInteger(c, "id")))))))
				.then(literal("battles").executes(c -> read(c.getSource(), CampaignCommand::battles)))
				.then(literal("city").executes(c -> read(c.getSource(), (k, s) -> city(k, k.war.map.nearest(s.getPosition().x, s.getPosition().z)))))
				.then(literal("treaties").executes(c -> read(c.getSource(), CampaignCommand::treaties)))
				.then(literal("build").requires(admin).executes(c -> read(c.getSource(), (k, s) -> build(k, s, 1))).then(argument("houses", IntegerArgumentType.integer(1, 30)).executes(c -> read(c.getSource(), (k, s) -> build(k, s, IntegerArgumentType.getInteger(c, "houses"))))))
				.then(literal("pact").requires(admin).then(argument("one", StringArgumentType.word()).suggests(factions).then(argument("other", StringArgumentType.word()).suggests(factions).then(argument("what", StringArgumentType.word()).suggests((c, b) -> CommandSource.suggestMatching(List.of("truce", "trade", "alliance", "war", "betrayal"), b)).executes(c -> read(c.getSource(), (k, s) -> {
					Faction f = ArmyCommand.find(k, StringArgumentType.getString(c, "one")), g = ArmyCommand.find(k, StringArgumentType.getString(c, "other"));
					if (f == null || g == null || f == g) return Text.literal("Two different sides, please.");
					switch (StringArgumentType.getString(c, "what")) {
						case "truce" -> k.talks.truce(f, g, false);
						case "trade" -> k.talks.trade(f, g);
						case "alliance" -> k.talks.alliance(f, g);
						case "war" -> k.talks.end(f, g, false);
						case "betrayal" -> k.talks.end(f, g, true);
						default -> {
							return Text.literal("truce, trade, alliance, war or betrayal.");
						}
					}
					return grey(War.title(f) + ": " + k.talks.about(f));
				}))))))
				.then(literal("history").executes(c -> read(c.getSource(), (k, s) -> {
					MutableText t = Text.literal("What people remember:").formatted(Formatting.GOLD);
					List<CampaignSave.Event> h = k.save.history;
					for (CampaignSave.Event e : h.subList(Math.max(0, h.size() - 12), h.size())) t.append(grey("\nDay " + (e.day() + 1) + ": " + e.text()));
					return t;
				})))
				.then(literal("faction").then(argument("faction", StringArgumentType.word()).suggests(factions).executes(c -> read(c.getSource(), (k, s) -> faction(k, ArmyCommand.find(k, StringArgumentType.getString(c, "faction")))))))
				// ---- admins
				.then(literal("set").requires(admin).executes(c -> read(c.getSource(), (k, s) -> grey(all())))
						.then(argument("option", StringArgumentType.word()).suggests((c, b) -> CommandSource.suggestMatching(Arrays.stream(DnConfig.Campaign.class.getFields()).map(Field::getName), b))
								.then(argument("value", StringArgumentType.word()).executes(c -> set(c.getSource(), StringArgumentType.getString(c, "option"), StringArgumentType.getString(c, "value"))))))
				.then(literal("raise").requires(admin).then(argument("faction", StringArgumentType.word()).suggests(factions).then(argument("people", IntegerArgumentType.integer(4, 1000)).executes(c -> read(c.getSource(), (k, s) -> {
					Faction f = ArmyCommand.find(k, StringArgumentType.getString(c, "faction"));
					if (f == null) return Text.literal("There is no side by that name.");
					WarMap.Site at = k.war.map.nearest(s.getPosition().x, s.getPosition().z);
					Army a = k.raise(f, at, IntegerArgumentType.getInteger(c, "people"), true);
					return army(k, a);
				})))))
				.then(literal("send").requires(admin).then(argument("id", IntegerArgumentType.integer(1)).then(argument("town", StringArgumentType.greedyString()).suggests((c, b) -> CommandSource.suggestMatching(near(c.getSource()), b)).executes(c -> read(c.getSource(), (k, s) -> {
					Army a = k.army(IntegerArgumentType.getInteger(c, "id"));
					WarMap.Site to = null;
					for (WarMap.Site t : k.war.map.sites) if (t.name().equalsIgnoreCase(StringArgumentType.getString(c, "town").trim())) to = t;
					if (a == null || to == null) return Text.literal("There is no such army or town.");
					String no = k.send(a, to, Army.Order.MARCH);
					return grey(no != null ? no : "The " + a.name + " is leaving for " + to.name() + ".");
				})))))
				.then(literal("fight").requires(admin).then(argument("one", StringArgumentType.word()).suggests(factions).then(argument("people", IntegerArgumentType.integer(4, 1000)).then(argument("other", StringArgumentType.word()).suggests(factions).then(argument("others", IntegerArgumentType.integer(4, 1000)).executes(c -> read(c.getSource(), (k, s) -> {
					Faction f = ArmyCommand.find(k, StringArgumentType.getString(c, "one")), g = ArmyCommand.find(k, StringArgumentType.getString(c, "other"));
					if (f == null || g == null || f == g) return Text.literal("Two different sides, please.");
					Engagement e = fight(k, f, IntegerArgumentType.getInteger(c, "people"), g, IntegerArgumentType.getInteger(c, "others"), s.getPosition(), Math.toRadians(s.getRotation().y + 90));
					return grey(e.count(k, true) + " of " + War.title(f) + " and " + e.count(k, false) + " of " + War.title(g) + " are out there in front of you.");
				})))))))
				.then(literal("skip").requires(admin).then(argument("minutes", IntegerArgumentType.integer(1, 120)).executes(c -> read(c.getSource(), (k, s) -> grey(k.skip(IntegerArgumentType.getInteger(c, "minutes")))))))
				.then(literal("detail").requires(admin).then(argument("level", IntegerArgumentType.integer(1, 5)).executes(c -> read(c.getSource(), (k, s) -> {
					k.load.force(5 - IntegerArgumentType.getInteger(c, "level"));
					return grey("Detail " + (5 - k.load.level()) + " of 5. It goes on looking after itself from here.");
				}))))
				.then(literal("save").requires(admin).executes(c -> read(c.getSource(), (k, s) -> {
					k.write();
					return grey("Saved.");
				}))));
	}

	/** Two armies out of nothing, facing each other. */
	public static Engagement fight(Campaign c, Faction f, int n, Faction g, int m, Vec3d from, double look) {
		Campaign.off(f, g);
		WarMap.Site s = c.war.map.nearest(from.x, from.z);
		Army a = c.raise(f, s, n, true), b = c.raise(g, s, m, true); // as many as somebody has typed
		double x = from.x + Math.cos(look) * 48, z = from.z + Math.sin(look) * 48, side = look + Math.PI / 2; // seen from the side, both lines at once
		a.x = x - Math.cos(side) * 30;
		a.z = z - Math.sin(side) * 30;
		b.x = x + Math.cos(side) * 30;
		b.z = z + Math.sin(side) * 30;
		return c.meet(a, b);
	}

	private static List<String> near(ServerCommandSource s) {
		if (War.get() == null) return List.of();
		List<WarMap.Site> l = new ArrayList<>(War.get().map.sites);
		l.sort(Comparator.comparingDouble(t -> t.distance(s.getPosition().x, s.getPosition().z)));
		return l.stream().limit(40).map(WarMap.Site::name).toList();
	}

	private static Text armies(Campaign c, ServerCommandSource s) {
		List<Army> l = new ArrayList<>(c.save.armies);
		l.removeIf(a -> !a.fights());
		Vec3d p = s.getPosition();
		l.sort(Comparator.comparingDouble(a -> Math.hypot(a.x - p.x, a.z - p.z)));
		MutableText t = Text.literal(l.size() + " armies, the nearest first:").formatted(Formatting.GOLD);
		for (Army a : l.subList(0, Math.min(12, l.size()))) {
			WarMap.Site to = c.war.map.byId(a.target);
			t.append(grey("\n" + a.id + " ")).append(side(a.faction)).append(grey(" " + a.name + ", " + a.fit() + " of " + a.size() + " fit, " + (a.engagement >= 0 ? "fighting" : a.order == Army.Order.MARCH && to != null ? "marching to " + to.name() : a.order == Army.Order.RETREAT ? "falling back" : a.order == Army.Order.SERVE ? "with a player" : "in camp") + ", " + (int) Math.hypot(a.x - p.x, a.z - p.z) + " blocks "));
			t.append(ArmyCommand.button("Look", "/campaign army " + a.id, "Who is in it and who leads it"));
		}
		return t;
	}

	static Text army(Campaign c, Army a) {
		if (a == null) return Text.literal("There is no such army.");
		Officer o = c.officer(a.commander), q = c.officer(a.second);
		MutableText t = side(a.faction).append(grey(" " + a.name + " (" + a.id + "): " + a.fit() + " fit, " + (a.size() - a.fit()) + " wounded, " + a.lost + " lost, " + a.kills + " killed. " + Organizer.title(a.tier) + ": " + a.squads.size() + " squads. " + (a.wheels().isEmpty() ? "" : "With " + a.wheels() + ". ") + "Morale " + (int) a.morale() + ", supplies " + (int) a.supplies + "."));
		if (o != null) t.append(grey("\nCommander: " + o.name + ", " + o.known() + ". " + o.battles + " battles, " + o.wins + " won. Intelligence " + o.intelligence + ", experience " + o.experience + ", bravery " + o.bravery + ", caution " + o.caution + ", aggression " + o.aggression + ", discipline " + o.discipline + ", loyalty " + o.loyalty + ", adaptability " + o.adaptability + "."));
		if (q != null) t.append(grey("\nSecond in command: " + q.name + ", " + q.known() + "."));
		int shown = 0;
		for (Group g : a.groups) {
			if (shown++ > 11) {
				t.append(grey("\nand " + (a.groups.size() - 12) + " more"));
				break;
			}
			Officer k = c.officer(g.officer);
			int n = 0;
			for (Squad s : a.squads) if (s.group == a.groups.indexOf(g)) n += s.size();
			t.append(grey("\n" + (g.level == 2 ? "" : "  ") + g.name + ": " + (k == null ? "nobody" : k.name + ", " + k.known()) + (g.level == 1 ? ", " + n + " people, " + g.formation.title : "")));
		}
		if (!a.squads.isEmpty()) {
			long l = a.squads.get(0).leader();
			if (l != 0) t.append(grey("\nLongest there: " + Trooper.RANKS[Trooper.rank(l)] + " " + Trooper.name(l) + ", skill " + Trooper.skill(l) + ", experience " + Trooper.xp(l) + "."));
		}
		return t;
	}

	private static Text battles(Campaign c, ServerCommandSource s) {
		MutableText t = Text.literal(c.save.fights.size() + " battles").formatted(Formatting.GOLD);
		Vec3d p = s.getPosition();
		for (Engagement e : c.save.fights.subList(0, Math.min(10, c.save.fights.size()))) {
			t.append(grey("\n" + e.name + ", " + (int) Math.hypot(e.x - p.x, e.z - p.z) + " blocks, " + e.steps * 2 / 60 + " min: ")).append(side(e.a.faction)).append(grey(" " + e.count(c, true) + " (" + e.a.dead + " dead, morale " + (int) e.a.morale + ", " + e.a.formation.title + ", " + e.a.action.title + ") against ")).append(side(e.b.faction))
					.append(grey(" " + e.count(c, false) + " (" + e.b.dead + " dead, morale " + (int) e.b.morale + ", " + e.b.formation.title + ", " + e.b.action.title + ")" + (e.field != null || e.town ? ", in front of somebody" : "")));
		}
		return t;
	}

	private static Text city(Campaign c, WarMap.Site s) {
		if (s == null) return Text.literal("There is no town.");
		City k = c.city(s.id());
		StringBuilder b = new StringBuilder();
		for (City.District d : City.District.values()) if (k.of(d) > 0) b.append(b.isEmpty() ? "" : ", ").append(k.of(d)).append(" ").append(d.name().toLowerCase(java.util.Locale.ROOT));
		return Text.literal(s.name() + ", ").formatted(Formatting.GOLD).append(side(c.war.town(s).owner)).append(grey("\n" + k.kind() + " with " + (int) k.people + " people and homes for " + (int) k.housing + ". Prosperity " + (int) k.prosperity + ", damage " + (int) k.damage + ", garrison strength " + (int) c.war.town(s).strength + ".\nFood for " + (int) (k.food / Math.max(1, k.people)) + " days, materials " + (int) k.materials + ", " + (int) k.recruits + " recruits.\nBlocks: " + b + (k.building >= 0 ? ". Building " + City.District.values()[k.building].name().toLowerCase(java.util.Locale.ROOT) : "") + ".\n" + c.growth.about(s) + "." + (c.walled(s) ? "\nThe wall stands at " + (int) k.wall + "%" + (k.breaches.isEmpty() ? "" : ", with " + k.breaches.size() + (k.breaches.size() == 1 ? " hole" : " holes") + " in it") + "." : "")));
	}

	private static Text build(Campaign c, ServerCommandSource s, int n) {
		WarMap.Site t = c.war.map.nearest(s.getPosition().x, s.getPosition().z);
		int k = c.growth.now(t, n);
		return grey(k + " new buildings in " + t.name() + (k < n ? ". There was no wild, level and dry ground near enough for more, or it is not loaded." : "."));
	}

	private static Text treaties(Campaign c, ServerCommandSource s) {
		MutableText t = Text.literal("Who is talking to whom:").formatted(Formatting.GOLD);
		for (Faction f : Faction.EVERY) if (!f.players() || PlayerFactions.by(c, f) != null) t.append(grey("\n")).append(side(f.ordinal())).append(grey(": " + c.talks.about(f)));
		return t;
	}

	private static Text faction(Campaign c, Faction f) {
		if (f == null) return Text.literal("There is no side by that name.");
		Realm r = c.realm(f.ordinal());
		int towns = 0, men = 0, armies = 0;
		double people = 0;
		for (WarMap.Site s : c.war.map.sites) if (c.war.owner(s) == f && !c.war.town(s).overrun) {
			towns++;
			people += c.city(s.id()).people;
		}
		for (Army a : c.save.armies) if (a.faction == f.ordinal() && a.fights()) {
			armies++;
			men += a.size();
		}
		StringBuilder b = new StringBuilder();
		for (Realm.Tech t : Realm.Tech.values()) b.append(b.isEmpty() ? "" : ", ").append(t.title).append(" ").append(r.level(t));
		return side(f.ordinal()).append(grey(": " + towns + " towns, " + (int) people + " people, " + armies + " armies with " + men + " soldiers. Battles won " + r.battlesWon + ", lost " + r.battlesLost + ". Treasury " + (int) r.treasury + ".\n" + b + ". Working on " + Realm.Tech.values()[Math.floorMod(r.studying, Realm.Tech.values().length)].title + ".\n" + c.talks.about(f)));
	}

	private static String all() {
		StringBuilder b = new StringBuilder();
		try {
			for (Field f : DnConfig.Campaign.class.getFields()) b.append(b.isEmpty() ? "" : ", ").append(f.getName()).append(" ").append(f.get(DnConfig.get().campaign));
		} catch (IllegalAccessException e) {
			return "";
		}
		return b.toString();
	}

	private static int set(ServerCommandSource s, String option, String value) {
		try {
			Field f = DnConfig.Campaign.class.getField(option);
			Object o = DnConfig.get().campaign;
			Function<String, Boolean> yes = v -> v.equalsIgnoreCase("on") || v.equalsIgnoreCase("true") || v.equalsIgnoreCase("yes");
			if (f.getType() == boolean.class) f.setBoolean(o, yes.apply(value));
			else if (f.getType() == int.class) f.setInt(o, Integer.parseInt(value));
			else if (f.getType() == double.class) f.setDouble(o, Double.parseDouble(value));
			else f.set(o, value);
			DnConfig.get().campaign.sanitize();
			DnConfig.save();
			Object now = f.get(o);
			s.sendFeedback(() -> Text.literal(option + " is " + now + "."), true);
			return 1;
		} catch (NoSuchFieldException | IllegalAccessException e) {
			s.sendError(Text.literal("There is no setting called " + option + "."));
		} catch (NumberFormatException e) {
			s.sendError(Text.literal(value + " is not a number."));
		}
		return 0;
	}
}
