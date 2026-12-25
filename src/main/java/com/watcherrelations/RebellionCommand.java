package com.watcherrelations;

import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.command.CommandSource;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

/** /rebellion. On its own it shows what can be clicked. */
final class RebellionCommand {
	private RebellionCommand() {}

	static void register(CommandDispatcher<ServerCommandSource> d) {
		d.register(literal("rebellion").requires(RelationsCommand.ADMIN)
				.executes(c -> menu(c.getSource(), here(c.getSource())))
				.then(literal("start").executes(c -> start(c.getSource(), here(c.getSource()), null))
						.then(faction().executes(c -> start(c.getSource(), here(c.getSource()), StringArgumentType.getString(c, "faction"))).then(how(c -> here(c.getSource())))))
				.then(literal("in").then(town().executes(c -> start(c.getSource(), town(c), null))
						.then(faction().executes(c -> start(c.getSource(), town(c), StringArgumentType.getString(c, "faction"))).then(how(RebellionCommand::town)))))
				.then(literal("menu").then(town().executes(c -> menu(c.getSource(), town(c)))
						.then(argument("strength", StringArgumentType.word()).suggests(STRENGTHS).then(argument("spreads", BoolArgumentType.bool()).executes(c -> menu(c.getSource(), town(c), plan(c)))))))
				.then(literal("calm").executes(c -> {
					int n = Rebellion.calm();
					c.getSource().sendFeedback(() -> Text.literal(n == 0 ? "It was not going to spread any further." : "It will not spread any further."), true);
					return 1;
				}))
				.then(literal("win").executes(c -> end(c.getSource(), Rebellion.End.WON)))
				.then(literal("lose").executes(c -> end(c.getSource(), Rebellion.End.LOST)))
				.then(literal("stop").executes(c -> end(c.getSource(), Rebellion.End.OFF))));
	}

	private static final SuggestionProvider<ServerCommandSource> STRENGTHS = (c, b) -> CommandSource.suggestMatching(Arrays.stream(Rebellion.Strength.values()).map(k -> k.name().toLowerCase(Locale.ROOT)), b);

	private interface Where {
		WarMap.Site of(CommandContext<ServerCommandSource> c);
	}

	private static RequiredArgumentBuilder<ServerCommandSource, String> how(Where where) {
		return argument("strength", StringArgumentType.word()).suggests(STRENGTHS).executes(c -> start(c.getSource(), where.of(c), StringArgumentType.getString(c, "faction"), plan(c)))
				.then(argument("spreads", BoolArgumentType.bool()).executes(c -> start(c.getSource(), where.of(c), StringArgumentType.getString(c, "faction"), plan(c))));
	}

	private static Rebellion.Plan plan(CommandContext<ServerCommandSource> c) {
		boolean spreads = false;
		for (var n : c.getNodes()) if (n.getNode().getName().equals("spreads")) spreads = BoolArgumentType.getBool(c, "spreads");
		for (Rebellion.Strength k : Rebellion.Strength.values()) if (k.name().equalsIgnoreCase(StringArgumentType.getString(c, "strength"))) return new Rebellion.Plan(k, spreads, 0);
		return new Rebellion.Plan(Rebellion.Strength.NORMAL, spreads, 0);
	}

	private static RequiredArgumentBuilder<ServerCommandSource, String> faction() {
		return argument("faction", StringArgumentType.word()).suggests((c, b) -> CommandSource.suggestMatching(Arrays.stream(Faction.ALL).map(f -> f.id), b));
	}

	private static RequiredArgumentBuilder<ServerCommandSource, String> town() {
		return argument("town", StringArgumentType.string()).suggests((c, b) -> CommandSource.suggestMatching(close(c.getSource(), 60).stream().map(s -> StringArgumentType.escapeIfRequired(s.name())), b));
	}

	/** The nearest towns first. */
	static List<WarMap.Site> close(ServerCommandSource s, int most) {
		if (War.get() == null) return List.of();
		Vec3d p = s.getPosition();
		List<WarMap.Site> l = new ArrayList<>(War.get().map.sites);
		l.sort(Comparator.comparingDouble(t -> t.distance(p.x, p.z)));
		return l.subList(0, Math.min(most, l.size()));
	}

	private static WarMap.Site here(ServerCommandSource s) {
		List<WarMap.Site> l = close(s, 1);
		return l.isEmpty() ? null : l.get(0);
	}

	/** Two towns can have the same name; then it is the nearer one. */
	private static WarMap.Site town(CommandContext<ServerCommandSource> c) {
		String n = StringArgumentType.getString(c, "town");
		for (WarMap.Site s : close(c.getSource(), Integer.MAX_VALUE)) if (s.name().equalsIgnoreCase(n)) return s;
		return null;
	}

	private static boolean nowhere(ServerCommandSource s, WarMap.Site t) {
		if (War.get() == null) s.sendError(Text.literal("There is no war in this world, so there is nobody to rebel against."));
		else if (t == null) s.sendError(Text.literal("There is no town by that name."));
		else return false;
		return true;
	}

	private static int start(ServerCommandSource s, WarMap.Site t, String faction) {
		return start(s, t, faction, Rebellion.Plan.USUAL);
	}

	static int start(ServerCommandSource s, WarMap.Site t, String faction, Rebellion.Plan plan) {
		if (nowhere(s, t)) return 0;
		War war = War.get();
		Faction f = faction == null ? Rebellion.backer(war, t) : null;
		if (faction != null) for (Faction k : Faction.ALL) if (k.id.equalsIgnoreCase(faction)) f = k;
		if (f == null) {
			s.sendError(Text.literal("There is no faction called \"" + faction + "\"."));
			return 0;
		}
		String no = Rebellion.obstacle(war, t, f);
		if (no != null) {
			s.sendError(Text.literal(no));
			return 0;
		}
		Faction by = f, was = war.owner(t);
		History.note(s.getName(), "A rebellion in " + t.name() + " against " + War.title(was) + ", with " + War.title(by) + " behind it");
		if (Rebellion.start(war, t, by, plan)) s.sendFeedback(() -> Text.literal("A rebellion is starting in " + t.name() + ", against " + War.title(was) + ". " + War.title(by) + " are behind it."), true);
		else s.sendFeedback(() -> Text.literal("Nobody was close enough to see it. " + (war.owner(t) == by ? "The rebels won: " + t.name() + " belongs to " + War.title(by) + " now." : War.title(was) + " put it down and still have " + t.name() + ".")), true);
		return 1;
	}

	static int end(ServerCommandSource s, Rebellion.End how) {
		if (War.get() != null) for (WarMap.Site t : close(s, Integer.MAX_VALUE)) {
			Rebellion r = Rebellion.at(t.id());
			if (r == null) continue;
			if (how == Rebellion.End.OFF) Rebellion.calm();
			r.finish(how);
			s.sendFeedback(() -> Text.literal(how == Rebellion.End.WON ? "The rebels have " + t.name() + "." : how == Rebellion.End.LOST ? "The rebellion in " + t.name() + " has been put down." : "The rebellion in " + t.name() + " is called off. Nothing has changed."), true);
			return 1;
		}
		s.sendError(Text.literal("Nobody is rebelling anywhere just now."));
		return 0;
	}

	static MutableText button(String says, int color, String command, String tip) {
		return Text.literal("[" + says + "] ").styled(x -> x.withColor(color).withClickEvent(new ClickEvent.RunCommand(command)).withHoverEvent(new HoverEvent.ShowText(Text.literal(tip))));
	}

	private static int menu(ServerCommandSource s, WarMap.Site t) {
		return menu(s, t, Rebellion.Plan.USUAL);
	}

	private static int menu(ServerCommandSource s, WarMap.Site t, Rebellion.Plan plan) {
		if (nowhere(s, t)) return 0;
		War war = War.get();
		Rebellion r = Rebellion.at(t.id());
		if (r != null) {
			MutableText m = Text.literal(r.describe() + "\n").formatted(Formatting.GOLD);
			m.append(button("The rebels win", 0x55FF55, "/rebellion win", "It ends now, and the town changes hands")).append(button("They are put down", 0xFF5555, "/rebellion lose", "It ends now, and the town stays as it is"))
					.append(button("Call it off", 0xAAAAAA, "/rebellion stop", "Everybody goes home"));
			s.sendFeedback(() -> m, false);
			return 1;
		}
		String name = StringArgumentType.escapeIfRequired(t.name());
		Faction likely = Rebellion.backer(war, t);
		MutableText m = Text.literal("Rebellion in " + t.name() + ", against ").formatted(Formatting.GOLD).append(Text.literal(War.title(war.owner(t))).withColor(RelationsCommand.readable(War.color(war.owner(t))))).append(Text.literal(". Who is behind it?\n").formatted(Formatting.GOLD));
		String more = " " + plan.strength().name().toLowerCase(Locale.ROOT) + " " + plan.spreads();
		m.append(button("Start it", 0x55FF55, "/rebellion in " + name + " " + likely.id + more, War.title(likely) + ", who are nearest"));
		for (Faction f : Faction.ALL) if (f != war.owner(t)) m.append(button(War.title(f).replaceFirst("^The ", ""), RelationsCommand.readable(War.color(f)), "/rebellion in " + name + " " + f.id + more, "Start it with " + War.title(f) + " behind it"));
		m.append(Text.literal("\nHow many: ").formatted(Formatting.GRAY));
		for (Rebellion.Strength k : Rebellion.Strength.values()) m.append(button(k.title, k == plan.strength() ? 0xFFE08A : 0x888888, "/rebellion menu " + name + " " + k.name().toLowerCase(Locale.ROOT) + " " + plan.spreads(), k == plan.strength() ? "This is how it is now" : "Click to change it"));
		m.append(button(plan.spreads() ? "It can spread" : "It stays here", plan.spreads() ? 0xFFE08A : 0x888888, "/rebellion menu " + name + " " + plan.strength().name().toLowerCase(Locale.ROOT) + " " + !plan.spreads(), "Whether towns nearby rise, too, when this one wins"));
		m.append(Text.literal("\nSomewhere else: ").formatted(Formatting.GRAY));
		for (WarMap.Site o : close(s, 6)) if (o != t) m.append(button(o.name(), 0xFFFFFF, "/rebellion menu " + StringArgumentType.escapeIfRequired(o.name()), War.title(war.owner(o)) + ", " + o.size().title + ", " + Math.round(o.distance(s.getPosition().x, s.getPosition().z)) + " blocks"));
		s.sendFeedback(() -> m, false);
		return 1;
	}
}
