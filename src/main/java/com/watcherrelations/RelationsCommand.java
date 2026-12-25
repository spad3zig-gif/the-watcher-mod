package com.watcherrelations;

import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.command.CommandSource;
import net.minecraft.command.argument.GameProfileArgumentType;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import java.util.stream.Stream;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

/** /relations. On its own it opens the menu; everything in the menu can also be typed, for command blocks and consoles. */
public final class RelationsCommand {
	/** Whoever may use /gamemode may use this. */
	static final Predicate<ServerCommandSource> ADMIN = CommandManager.<ServerCommandSource>requirePermissionLevel(CommandManager.GAMEMASTERS_CHECK);

	private interface Change {
		void on(Who p, Faction f);
	}

	private static final SuggestionProvider<ServerCommandSource> PEOPLE = (c, b) -> CommandSource.suggestMatching(Stream.concat(Stream.of("@a", "@p"), Who.all().stream().map(Who::name)), b);

	private RelationsCommand() {}

	static void register(CommandDispatcher<ServerCommandSource> d) {
		d.register(literal("relations").requires(ADMIN)
				.executes(c -> open(c.getSource(), null))
				.then(literal("menu").then(people().executes(c -> open(c.getSource(), who(c).get(0)))))
				.then(literal("view").then(people().executes(c -> view(c.getSource(), who(c).get(0)))))
				.then(literal("set").then(people().then(faction(true).then(argument("relation", StringArgumentType.word())
						.suggests((c, b) -> CommandSource.suggestMatching(Arrays.stream(Relations.Level.values()).map(l -> l.name().toLowerCase(Locale.ROOT)), b))
						.executes(c -> set(c, 0)).then(literal("for").then(minutes().executes(c -> set(c, IntegerArgumentType.getInteger(c, "minutes")))))))))
				.then(literal("points").then(people().then(faction(true)
						.then(literal("set").then(argument("amount", IntegerArgumentType.integer(-100, 100)).executes(c -> {
							int n = IntegerArgumentType.getInteger(c, "amount");
							return each(c, 0, "set to " + n + " points", (p, f) -> Relations.number(p, f, n));
						})))
						.then(literal("add").then(argument("amount", IntegerArgumentType.integer(-200, 200)).executes(c -> {
							int n = IntegerArgumentType.getInteger(c, "amount");
							return each(c, 0, (n < 0 ? "" : "+") + n + " points", (p, f) -> Relations.number(p, f, Relations.standing(p, f) + n));
						}))))))
				.then(literal("join").then(people().then(faction(false).executes(c -> each(c, 0, "joined", Relations::join)))))
				.then(literal("leave").then(people().executes(c -> everybody(c, Relations::leave, " belongs to nobody now."))))
				.then(literal("forgive").then(people().then(faction(true).executes(c -> each(c, 0, "forgiven", Relations::forgive)))))
				.then(literal("reset").then(people().executes(c -> everybody(c, Relations::reset, " is a stranger to every faction again."))))
				.then(literal("let").then(people().then(faction(true).then(argument("what", StringArgumentType.word())
						.suggests((c, b) -> CommandSource.suggestMatching(Arrays.stream(Relations.Door.values()).map(k -> k.name().toLowerCase(Locale.ROOT)), b))
						.then(literal("yes").executes(c -> let(c, true))).then(literal("no").executes(c -> let(c, false))).then(literal("auto").executes(c -> let(c, null)))))))
				.then(literal("between").then(faction("one").then(faction("other").executes(RelationsCommand::between)
						.then(literal("keep").then(literal("yes").executes(c -> keep(c, true))).then(literal("no").executes(c -> keep(c, false))))
						.then(literal("feeling").then(argument("amount", IntegerArgumentType.integer(-100, 100)).executes(RelationsCommand::feeling)))
						.then(argument("what", StringArgumentType.word()).suggests((c, b) -> CommandSource.suggestMatching(Arrays.stream(Pacts.Kind.values()).map(k -> k.name().toLowerCase(Locale.ROOT)), b)).executes(RelationsCommand::pact)))))
				.then(literal("history").executes(c -> history(c.getSource())))
				.then(literal("undo").executes(c -> undo(c.getSource(), History.last())).then(argument("number", IntegerArgumentType.integer(1)).executes(c -> undo(c.getSource(), History.byNumber(IntegerArgumentType.getInteger(c, "number"))))))
				.then(literal("setup").executes(c -> setups(c.getSource()))
						.then(literal("list").executes(c -> setups(c.getSource())))
						.then(literal("save").then(argument("name", StringArgumentType.word()).then(people().executes(c -> {
							if (noWar(c.getSource())) return 0;
							Who w = who(c).get(0);
							String n = Setups.clean(StringArgumentType.getString(c, "name"));
							Setups.save(n, w);
							c.getSource().sendFeedback(() -> Text.literal("Saved how the factions treat " + w.name() + " as \"" + n + "\"."), true);
							return 1;
						}))))
						.then(literal("load").then(setup().then(people().executes(c -> load(c, 0)).then(literal("for").then(minutes().executes(c -> load(c, IntegerArgumentType.getInteger(c, "minutes"))))))))
						.then(literal("rename").then(setup().then(argument("name", StringArgumentType.word()).executes(c -> {
							Data.Setup s = Relations.data().setups.remove(StringArgumentType.getString(c, "setup"));
							if (s == null) return no(c.getSource(), "There is no saved setup by that name.");
							String n = Setups.clean(StringArgumentType.getString(c, "name"));
							Relations.data().setups.put(n, s);
							Relations.changed();
							c.getSource().sendFeedback(() -> Text.literal("It is called \"" + n + "\" now."), true);
							return 1;
						}))))
						.then(literal("delete").then(setup().executes(c -> {
							String n = StringArgumentType.getString(c, "setup");
							if (Relations.data().setups.remove(n) == null) return no(c.getSource(), Setups.builtIn(n) ? "That one is always there." : "There is no saved setup by that name.");
							Relations.changed();
							c.getSource().sendFeedback(() -> Text.literal("Deleted \"" + n + "\"."), true);
							return 1;
						}))))
				.then(literal("tell").then(literal("on").executes(c -> tell(c.getSource(), true))).then(literal("off").executes(c -> tell(c.getSource(), false))))
				.then(literal("event")
						.then(literal("coup").then(faction("one").executes(c -> {
							Faction f = faction(c, "one");
							if (noWar(c.getSource()) || f == null) return no(c.getSource(), f == null ? "There is no such faction." : null);
							String no = Events.noCoup(War.get(), f);
							return no != null ? no(c.getSource(), no) : said(c.getSource(), Events.coup(War.get(), f, c.getSource().getName()));
						})))
						.then(literal("switch").then(argument("town", StringArgumentType.string()).suggests((c, b) -> CommandSource.suggestMatching(RebellionCommand.close(c.getSource(), 60).stream().map(s -> StringArgumentType.escapeIfRequired(s.name())), b)).then(faction("one").executes(c -> {
							Faction f = faction(c, "one");
							if (noWar(c.getSource())) return 0;
							WarMap.Site t = RebellionCommand.close(c.getSource(), Integer.MAX_VALUE).stream().filter(s -> s.name().equalsIgnoreCase(StringArgumentType.getString(c, "town"))).findFirst().orElse(null);
							if (f == null || t == null) return no(c.getSource(), t == null ? "There is no town by that name." : "There is no such faction.");
							String no = Events.noSwitch(War.get(), t, f);
							return no != null ? no(c.getSource(), no) : said(c.getSource(), Events.change(War.get(), t, f, c.getSource().getName()));
						}))))
						.then(literal("surrender").then(faction("one").then(faction("other").executes(c -> surrender(c, false)).then(literal("half").executes(c -> surrender(c, false))).then(literal("everything").executes(c -> surrender(c, true))))))));

		// and two that everybody may use
		d.register(literal("standing").executes(c -> own(c.getSource()))
				.then(literal("quiet").executes(c -> quiet(c.getSource(), true)))
				.then(literal("tell").executes(c -> quiet(c.getSource(), false))));
		d.register(literal("uprising").then(literal("rebels").executes(c -> side(c.getSource(), true))).then(literal("town").executes(c -> side(c.getSource(), false))).then(literal("out").executes(c -> side(c.getSource(), null))));
	}

	// ---------------------------------------------------------------- who, which faction, for how long

	private static RequiredArgumentBuilder<ServerCommandSource, ?> people() {
		return argument("players", GameProfileArgumentType.gameProfile()).suggests(PEOPLE);
	}

	/** Whoever has ever been here, by name, or everybody who is here by @a. */
	private static List<Who> who(CommandContext<ServerCommandSource> c) throws CommandSyntaxException {
		List<Who> l = new ArrayList<>();
		String typed = "";
		for (var n : c.getNodes()) if (n.getNode().getName().equals("players")) typed = n.getRange().get(c.getInput());
		Who by = typed.startsWith("@") ? null : Who.byName(typed);
		if (by != null) return List.of(by);
		for (var e : GameProfileArgumentType.getProfileArgument(c, "players")) {
			Who w = new Who(e.id(), e.name());
			if (w.known()) l.add(w);
		}
		if (l.isEmpty()) throw NOBODY.create();
		return l;
	}

	private static final com.mojang.brigadier.exceptions.SimpleCommandExceptionType NOBODY = new com.mojang.brigadier.exceptions.SimpleCommandExceptionType(Text.literal("Nobody by that name has ever been in this world."));

	private static RequiredArgumentBuilder<ServerCommandSource, Integer> minutes() {
		return argument("minutes", IntegerArgumentType.integer(1, 10080));
	}

	private static RequiredArgumentBuilder<ServerCommandSource, String> setup() {
		return argument("setup", StringArgumentType.word()).suggests((c, b) -> CommandSource.suggestMatching(Setups.all().keySet(), b));
	}

	private static RequiredArgumentBuilder<ServerCommandSource, String> faction(boolean all) {
		return argument("faction", StringArgumentType.word()).suggests((c, b) -> CommandSource.suggestMatching(Stream.concat(all ? Stream.of("all") : Stream.empty(), Arrays.stream(Faction.ALL).map(f -> f.id)), b));
	}

	private static RequiredArgumentBuilder<ServerCommandSource, String> faction(String name) {
		return argument(name, StringArgumentType.word()).suggests((c, b) -> CommandSource.suggestMatching(Arrays.stream(Faction.ALL).map(f -> f.id), b));
	}

	private static Faction faction(CommandContext<ServerCommandSource> c, String name) {
		for (Faction f : Faction.ALL) if (f.id.equalsIgnoreCase(StringArgumentType.getString(c, name))) return f;
		return null;
	}

	private static boolean noWar(ServerCommandSource s) {
		if (War.get() != null) return false;
		s.sendError(Text.literal("There is no war in this world, so there are no factions to get along with."));
		return true;
	}

	private static int no(ServerCommandSource s, String why) {
		if (why != null) s.sendError(Text.literal(why));
		return 0;
	}

	private static int said(ServerCommandSource s, String what) {
		s.sendFeedback(() -> Text.literal(what), true);
		return 1;
	}

	private static int open(ServerCommandSource s, Who about) {
		if (noWar(s)) return 0;
		ServerPlayerEntity p = s.getPlayer();
		if (p == null) {
			s.sendError(Text.literal("The menu needs a player to look at it. Try /relations view or /relations set."));
			return 0;
		}
		RelationsMenu.open(p, about);
		return 1;
	}

	// ---------------------------------------------------------------- one player and the factions

	private static int set(CommandContext<ServerCommandSource> c, int minutes) throws CommandSyntaxException {
		String s = StringArgumentType.getString(c, "relation");
		for (Relations.Level l : Relations.Level.values()) if (l.name().equalsIgnoreCase(s)) return each(c, minutes, l.title.toLowerCase(Locale.ROOT), (p, f) -> Relations.set(p, f, l));
		c.getSource().sendError(Text.literal("\"" + s + "\" is not one of: ally, friendly, neutral, hostile, enemy."));
		return 0;
	}

	private static int let(CommandContext<ServerCommandSource> c, Boolean yes) throws CommandSyntaxException {
		String s = StringArgumentType.getString(c, "what");
		for (Relations.Door d : Relations.Door.values()) if (d.name().equalsIgnoreCase(s)) return each(c, 0, d.title.toLowerCase(Locale.ROOT) + ": " + (yes == null ? "up to them" : yes ? "always" : "never"), (p, f) -> Relations.door(p, f, d, yes));
		return no(c.getSource(), "\"" + s + "\" is not one of: trade, enter, armory, missions.");
	}

	private static List<Faction> factions(CommandContext<ServerCommandSource> c) {
		String s = StringArgumentType.getString(c, "faction");
		if (s.equalsIgnoreCase("all")) return List.of(Faction.ALL);
		for (Faction f : Faction.ALL) if (f.id.equalsIgnoreCase(s)) return List.of(f);
		return List.of();
	}

	/** The one way in which anything between a player and a faction is changed, so that it can always be taken back. */
	static void change(String by, List<Who> who, List<Faction> f, int minutes, String what, java.util.function.BiConsumer<Who, Faction> how) {
		change(by, who, f, minutes, what, how, p -> {});
	}

	private static void change(String by, List<Who> who, List<Faction> f, int minutes, String what, java.util.function.BiConsumer<Who, Faction> how, java.util.function.Consumer<Who> all) {
		Data.Entry e = History.begin(by);
		for (Who p : who) {
			History.person(e, p);
			for (Faction k : f) {
				Data.Pair was = Relations.before(p, k);
				e.pairs.add(was);
				how.accept(p, k);
				if (minutes == 0) Relations.forgetClock(p.key(), k.id);
			}
			all.accept(p);
			Data.Belonged b = e.people.get(e.people.size() - 1);
			if (java.util.Objects.equals(b.faction, War.get().save.person(p.id()).faction)) e.people.remove(b); // that is none of its business
		}
		String names = who.size() > 3 ? who.size() + " players" : String.join(", ", who.stream().map(Who::name).toList());
		String text = names + " and " + (f.size() == 1 ? War.title(f.get(0)) : "every faction") + ": " + what + (minutes > 0 ? ", for " + minutes + " min" : "");
		if (minutes > 0) Relations.clock(e.pairs, minutes, text);
		History.done(e, text);
		for (Who p : who) if (f.size() == 1) Relations.tell(p.key(), f.get(0));
	}

	private static int each(CommandContext<ServerCommandSource> c, int minutes, String said, Change what) throws CommandSyntaxException {
		ServerCommandSource s = c.getSource();
		if (noWar(s)) return 0;
		List<Who> all = who(c);
		List<Faction> f = factions(c);
		if (f.isEmpty()) {
			s.sendError(Text.literal("There is no faction called \"" + StringArgumentType.getString(c, "faction") + "\"."));
			return 0;
		}
		change(s.getName(), all, f, minutes, said, what::on);
		for (Who p : all) s.sendFeedback(() -> f.size() == 1 ? line(p, f.get(0), true) : Text.literal(p.name() + " and every faction: done. /relations view " + p.name() + " shows them all."), true);
		return all.size();
	}

	static void everybody(String by, Who p, java.util.function.Consumer<Who> what, String said) {
		change(by, List.of(p), List.of(Faction.ALL), 0, said, (w, f) -> {}, what);
	}

	private static int everybody(CommandContext<ServerCommandSource> c, java.util.function.Consumer<Who> what, String said) throws CommandSyntaxException {
		if (noWar(c.getSource())) return 0;
		List<Who> all = who(c);
		for (Who p : all) {
			everybody(c.getSource().getName(), p, what, said.trim().replaceAll("\\.$", ""));
			c.getSource().sendFeedback(() -> Text.literal(p.name() + said), true);
		}
		return all.size();
	}

	private static int view(ServerCommandSource s, Who p) {
		if (noWar(s)) return 0;
		s.sendFeedback(() -> Text.literal(p.name() + " and the factions:").formatted(Formatting.GOLD), false);
		for (Faction f : Faction.ALL) s.sendFeedback(() -> line(p, f, false), false);
		return 1;
	}

	private static int load(CommandContext<ServerCommandSource> c, int minutes) throws CommandSyntaxException {
		if (noWar(c.getSource())) return 0;
		String n = StringArgumentType.getString(c, "setup");
		if (!Setups.all().containsKey(n)) return no(c.getSource(), "There is no setup called \"" + n + "\". /relations setup shows them all.");
		List<Who> all = who(c);
		load(c.getSource().getName(), n, all, minutes);
		return said(c.getSource(), "\"" + n + "\" is on " + String.join(", ", all.stream().map(Who::name).toList()) + " now" + (minutes > 0 ? ", for " + minutes + " min." : "."));
	}

	static void load(String by, String n, List<Who> all, int minutes) {
		Data.Setup s = Setups.all().get(n);
		change(by, all, List.of(Faction.ALL), minutes, "\"" + n + "\"", (w, f) -> Setups.load(s, w, f));
	}

	private static int setups(ServerCommandSource s) {
		Setups.all().forEach((k, v) -> s.sendFeedback(() -> Text.literal(k).formatted(Formatting.GOLD).append(Text.literal(": " + v.from).formatted(Formatting.GRAY)), false));
		return 1;
	}

	// ---------------------------------------------------------------- the factions among themselves

	private static Faction[] two(CommandContext<ServerCommandSource> c) {
		if (noWar(c.getSource())) return null;
		Faction a = faction(c, "one"), b = faction(c, "other");
		if (a == null || b == null || a == b || Pacts.off() != null) {
			no(c.getSource(), a == null || b == null ? "There is no such faction." : a == b ? "Two different ones, please." : Pacts.off());
			return null;
		}
		return new Faction[]{a, b};
	}

	static MutableText between(Faction a, Faction b) {
		return Text.literal(War.title(a)).withColor(readable(War.color(a))).append(Text.literal(" and ").formatted(Formatting.WHITE)).append(Text.literal(War.title(b)).withColor(readable(War.color(b)))).append(Text.literal(": " + Pacts.now(a, b).toLowerCase(Locale.ROOT) + (Pacts.held(a, b) ? ", and it stays that way" : "") + ". They " + Pacts.feels(Pacts.feeling(a, b)) + " (" + Pacts.feeling(a, b) + ").").formatted(Formatting.WHITE));
	}

	private static int between(CommandContext<ServerCommandSource> c) {
		Faction[] f = two(c);
		if (f == null) return 0;
		c.getSource().sendFeedback(() -> between(f[0], f[1]), false);
		return 1;
	}

	static void pact(String by, Faction a, Faction b, Pacts.Kind k) {
		Data.Entry e = History.begin(by);
		e.pacts.add(Pacts.before(a, b));
		if (k == Pacts.Kind.BETRAYAL) for (Faction o : Faction.ALL) if (o != a && o != b) e.pacts.add(Pacts.before(o, a)); // everybody hears of that
		Pacts.make(a, b, k);
		History.done(e, War.title(a) + " and " + War.title(b) + ": " + k.title.toLowerCase(Locale.ROOT));
	}

	private static int pact(CommandContext<ServerCommandSource> c) {
		Faction[] f = two(c);
		if (f == null) return 0;
		for (Pacts.Kind k : Pacts.Kind.values()) if (k.name().equalsIgnoreCase(StringArgumentType.getString(c, "what"))) {
			pact(c.getSource().getName(), f[0], f[1], k);
			c.getSource().sendFeedback(() -> between(f[0], f[1]), true);
			return 1;
		}
		return no(c.getSource(), "Truce, trade, alliance, war or betrayal.");
	}

	static void feeling(String by, Faction a, Faction b, int n) {
		Data.Entry e = History.begin(by);
		e.pacts.add(Pacts.before(a, b));
		Pacts.feel(a, b, n);
		History.done(e, War.title(a) + " and " + War.title(b) + " " + Pacts.feels(n) + " now (" + n + ")");
	}

	private static int feeling(CommandContext<ServerCommandSource> c) {
		Faction[] f = two(c);
		if (f == null) return 0;
		feeling(c.getSource().getName(), f[0], f[1], IntegerArgumentType.getInteger(c, "amount"));
		c.getSource().sendFeedback(() -> between(f[0], f[1]), true);
		return 1;
	}

	static void keep(String by, Faction a, Faction b, boolean yes) {
		Data.Entry e = History.begin(by);
		e.pacts.add(Pacts.before(a, b));
		Pacts.hold(a, b, yes);
		History.done(e, War.title(a) + " and " + War.title(b) + ": " + (yes ? "it stays as it is" : "up to them again"));
	}

	private static int keep(CommandContext<ServerCommandSource> c, boolean yes) {
		Faction[] f = two(c);
		if (f == null) return 0;
		keep(c.getSource().getName(), f[0], f[1], yes);
		c.getSource().sendFeedback(() -> between(f[0], f[1]), true);
		return 1;
	}

	private static int surrender(CommandContext<ServerCommandSource> c, boolean all) {
		if (noWar(c.getSource())) return 0;
		Faction a = faction(c, "one"), b = faction(c, "other");
		String no = a == null || b == null ? "There is no such faction." : Events.noSurrender(War.get(), a, b);
		return no != null ? no(c.getSource(), no) : said(c.getSource(), Events.surrender(War.get(), a, b, all, c.getSource().getName()));
	}

	// ---------------------------------------------------------------- looking back

	private static int history(ServerCommandSource s) {
		List<Data.Entry> l = History.newest();
		if (l.isEmpty()) return no(s, "Nothing has been changed yet.");
		for (Data.Entry e : l.subList(0, Math.min(12, l.size()))) {
			MutableText m = Text.literal("#" + e.number + " ").formatted(Formatting.DARK_GRAY).append(Text.literal(e.text).formatted(e.undone ? Formatting.DARK_GRAY : Formatting.WHITE)).append(Text.literal(" (" + e.by + ", " + History.ago(e.at) + ") ").formatted(Formatting.GRAY));
			if (!e.undone && !e.never) m.append(RebellionCommand.button("Undo", 0xFFC46A, "/relations undo " + e.number, "Make it as it was before"));
			s.sendFeedback(() -> m, false);
		}
		return 1;
	}

	private static int undo(ServerCommandSource s, Data.Entry e) {
		if (noWar(s)) return 0;
		String no = History.undo(e, s.getName());
		return no != null ? no(s, no) : said(s, "Taken back: " + e.text);
	}

	private static int tell(ServerCommandSource s, boolean yes) {
		Relations.data().tell = yes;
		Relations.changed();
		return said(s, yes ? "Players are told when an admin changes something about them." : "Players are not told what admins change.");
	}

	// ---------------------------------------------------------------- for everybody

	private static int own(ServerCommandSource s) throws CommandSyntaxException {
		if (noWar(s)) return 0;
		Who w = Who.of(s.getPlayerOrThrow());
		s.sendFeedback(() -> Text.literal("What they think of you:").formatted(Formatting.GOLD), false);
		for (Faction f : Faction.ALL) if (Relations.standing(w, f) != 0 || Relations.member(w, f) || Relations.wantedFor(w, f) > 0) s.sendFeedback(() -> line(w, f, false), false);
		List<Data.Deed> l = Relations.data().deeds.getOrDefault(w.key(), List.of());
		s.sendFeedback(() -> Text.literal(l.isEmpty() ? "You have not done anything yet that anybody remembers." : "What they remember:").formatted(Formatting.GOLD), false);
		for (Data.Deed d : l.subList(0, Math.min(8, l.size()))) {
			Faction f = Faction.byId(d.faction);
			if (f != null) s.sendFeedback(() -> Reasons.line(f, d.by, d.why).append(Text.literal(" " + History.ago(d.at)).formatted(Formatting.DARK_GRAY)), false);
		}
		boolean q = Relations.data().quiet.contains(w.key());
		s.sendFeedback(() -> RebellionCommand.button(q ? "Tell me when it changes" : "Do not tell me when it changes", 0xAAAAAA, q ? "/standing tell" : "/standing quiet", "The lines in the chat"), false);
		return 1;
	}

	private static int quiet(ServerCommandSource s, boolean yes) throws CommandSyntaxException {
		String k = s.getPlayerOrThrow().getUuidAsString();
		if (yes) Relations.data().quiet.add(k);
		else Relations.data().quiet.remove(k);
		Relations.changed();
		s.sendFeedback(() -> Text.literal(yes ? "You will not be told any more. /standing still shows it." : "You are told whenever somebody thinks better or worse of you."), false);
		return 1;
	}

	private static int side(ServerCommandSource s, Boolean rebels) throws CommandSyntaxException {
		ServerPlayerEntity p = s.getPlayerOrThrow();
		Rebellion r = Rebellion.around(p);
		if (r == null) return no(s, "Nobody is rebelling here.");
		String said = r.choose(p, rebels);
		s.sendFeedback(() -> Text.literal(said).formatted(Formatting.GOLD), false);
		return 1;
	}

	static String name(ServerPlayerEntity p) {
		return p.getGameProfile().name();
	}

	static MutableText line(Who p, Faction f, boolean who) {
		int left = Relations.minutesLeft(p, f);
		return Text.literal(who ? p.name() + " and " : "").append(Text.literal(War.title(f)).withColor(readable(War.color(f)))).append(Text.literal(": " + Relations.now(p, f) + " (" + Relations.standing(p, f) + ")" + (left > 0 ? ", for " + left + " more min" : "")));
	}

	/** Some of their colors are too dark to read on a dark background. */
	static int readable(int c) {
		int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255, most = Math.max(r, Math.max(g, b));
		if (most >= 170) return c & 0xFFFFFF;
		double k = 170.0 / Math.max(1, most);
		return (int) Math.min(255, r * k) << 16 | (int) Math.min(255, g * k) << 8 | (int) Math.min(255, b * k);
	}
}
