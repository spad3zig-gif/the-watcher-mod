package com.watcherrelations;

import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.command.CommandSource;
import net.minecraft.command.argument.EntityArgumentType;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.Arrays;
import java.util.Collection;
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
		void on(ServerPlayerEntity p, Faction f);
	}

	private RelationsCommand() {}

	static void register(CommandDispatcher<ServerCommandSource> d) {
		d.register(literal("relations").requires(ADMIN)
				.executes(c -> open(c.getSource(), null))
				.then(literal("menu").then(argument("player", EntityArgumentType.player()).executes(c -> open(c.getSource(), EntityArgumentType.getPlayer(c, "player")))))
				.then(literal("view").then(argument("player", EntityArgumentType.player()).executes(c -> view(c.getSource(), EntityArgumentType.getPlayer(c, "player")))))
				.then(literal("set").then(argument("players", EntityArgumentType.players()).then(faction(true).then(argument("relation", StringArgumentType.word())
						.suggests((c, b) -> CommandSource.suggestMatching(Arrays.stream(Relations.Level.values()).map(l -> l.name().toLowerCase(Locale.ROOT)), b))
						.executes(RelationsCommand::set)))))
				.then(literal("points").then(argument("players", EntityArgumentType.players()).then(faction(true)
						.then(literal("set").then(argument("amount", IntegerArgumentType.integer(-100, 100)).executes(c -> {
							int n = IntegerArgumentType.getInteger(c, "amount");
							return each(c, (p, f) -> Relations.number(p, f, n));
						})))
						.then(literal("add").then(argument("amount", IntegerArgumentType.integer(-200, 200)).executes(c -> {
							int n = IntegerArgumentType.getInteger(c, "amount");
							return each(c, (p, f) -> Relations.number(p, f, Relations.standing(p, f) + n));
						}))))))
				.then(literal("join").then(argument("players", EntityArgumentType.players()).then(faction(false).executes(c -> each(c, Relations::join)))))
				.then(literal("leave").then(argument("players", EntityArgumentType.players()).executes(c -> people(c, Relations::leave, " belongs to nobody now."))))
				.then(literal("forgive").then(argument("players", EntityArgumentType.players()).then(faction(true).executes(c -> each(c, Relations::forgive)))))
				.then(literal("reset").then(argument("players", EntityArgumentType.players()).executes(c -> people(c, Relations::reset, " is a stranger to every faction again.")))));
	}

	private static RequiredArgumentBuilder<ServerCommandSource, String> faction(boolean all) {
		return argument("faction", StringArgumentType.word()).suggests((c, b) -> CommandSource.suggestMatching(Stream.concat(all ? Stream.of("all") : Stream.empty(), Arrays.stream(Faction.ALL).map(f -> f.id)), b));
	}

	private static boolean noWar(ServerCommandSource s) {
		if (War.get() != null) return false;
		s.sendError(Text.literal("There is no war in this world, so there are no factions to get along with."));
		return true;
	}

	private static int open(ServerCommandSource s, ServerPlayerEntity about) throws CommandSyntaxException {
		if (noWar(s)) return 0;
		ServerPlayerEntity p = s.getPlayer();
		if (p == null) {
			s.sendError(Text.literal("The menu needs a player to look at it. Try /relations view or /relations set."));
			return 0;
		}
		RelationsMenu.open(p, about);
		return 1;
	}

	private static int set(CommandContext<ServerCommandSource> c) throws CommandSyntaxException {
		String s = StringArgumentType.getString(c, "relation");
		for (Relations.Level l : Relations.Level.values()) if (l.name().equalsIgnoreCase(s)) return each(c, (p, f) -> Relations.set(p, f, l));
		c.getSource().sendError(Text.literal("\"" + s + "\" is not one of: ally, friendly, neutral, hostile, enemy."));
		return 0;
	}

	private static List<Faction> factions(CommandContext<ServerCommandSource> c) {
		String s = StringArgumentType.getString(c, "faction");
		if (s.equalsIgnoreCase("all")) return List.of(Faction.ALL);
		for (Faction f : Faction.ALL) if (f.id.equalsIgnoreCase(s)) return List.of(f);
		return List.of();
	}

	private static int each(CommandContext<ServerCommandSource> c, Change what) throws CommandSyntaxException {
		ServerCommandSource s = c.getSource();
		if (noWar(s)) return 0;
		Collection<ServerPlayerEntity> all = EntityArgumentType.getPlayers(c, "players");
		List<Faction> f = factions(c);
		if (f.isEmpty()) {
			s.sendError(Text.literal("There is no faction called \"" + StringArgumentType.getString(c, "faction") + "\"."));
			return 0;
		}
		for (ServerPlayerEntity p : all) {
			for (Faction k : f) what.on(p, k);
			s.sendFeedback(() -> f.size() == 1 ? line(p, f.get(0), true) : Text.literal(name(p) + " and every faction: done. /relations view " + name(p) + " shows them all."), true);
		}
		return all.size();
	}

	private static int people(CommandContext<ServerCommandSource> c, java.util.function.Consumer<ServerPlayerEntity> what, String said) throws CommandSyntaxException {
		if (noWar(c.getSource())) return 0;
		Collection<ServerPlayerEntity> all = EntityArgumentType.getPlayers(c, "players");
		for (ServerPlayerEntity p : all) {
			what.accept(p);
			c.getSource().sendFeedback(() -> Text.literal(name(p) + said), true);
		}
		return all.size();
	}

	private static int view(ServerCommandSource s, ServerPlayerEntity p) {
		if (noWar(s)) return 0;
		s.sendFeedback(() -> Text.literal(name(p) + " and the factions:").formatted(Formatting.GOLD), false);
		for (Faction f : Faction.ALL) s.sendFeedback(() -> line(p, f, false), false);
		return 1;
	}

	static String name(ServerPlayerEntity p) {
		return p.getGameProfile().name();
	}

	static MutableText line(ServerPlayerEntity p, Faction f, boolean who) {
		return Text.literal(who ? name(p) + " and " : "").append(Text.literal(War.title(f)).withColor(readable(War.color(f)))).append(Text.literal(": " + Relations.now(p, f) + " (" + Relations.standing(p, f) + ")"));
	}

	/** Some of their colors are too dark to read on a dark background. */
	static int readable(int c) {
		int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255, most = Math.max(r, Math.max(g, b));
		if (most >= 170) return c & 0xFFFFFF;
		double k = 170.0 / Math.max(1, most);
		return (int) Math.min(255, r * k) << 16 | (int) Math.min(255, g * k) << 8 | (int) Math.min(255, b * k);
	}
}
