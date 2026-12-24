package com.watcherbattles;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.doctornowhere.entity.SoldierEntity;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.command.CommandSource;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Predicate;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

/** How many soldiers each side brings. It has its own number and leaves The Watcher's setting alone, so taking this mod out puts everything back. */
public final class BattlesMod implements ModInitializer {
	public static final Logger LOGGER = LoggerFactory.getLogger("watcher_battles");
	public static final int LEAST = 10, MOST = 1000;
	private static final List<Integer> OFFERED = List.of(30, 50, 75, 100, 250, 500, 1000);

	public static final class Settings {
		int soldiersPerSide = 50;
		/** How many of them may stand there at once, on each side. The others come up as these fall. */
		int onTheGroundPerSide = 100;
		/** Trenches outside the walls, squads that keep their shape, waves and counter-attacks. */
		public boolean trenchesAndFormations = true;
		/** Soldiers shoot at every monster they can see, not only at one that is already after somebody. */
		public boolean soldiersHuntMonsters = true;
		/** Now and then something else turns up in the middle of a battle. */
		public boolean monstersOnTheField = true;
		/** A film before it starts, the question whose side everybody is on, and being taken to the line. Also: nobody can hurt their own side. */
		public boolean introAndSides = true;
		/** Somebody goes back for the wounded, players included. */
		public boolean soldiersRevive = true;
		public int minutesAtLeast = 10, minutesAtMost = 20;
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("watcher_battles.json");
	private static Settings settings = new Settings();

	public static Identifier id(String path) {
		return Identifier.of("watcher_battles", path);
	}

	public static Settings settings() {
		return settings;
	}

	/** Soldiers on each side, in all. */
	public static int army() {
		return Math.max(LEAST, Math.min(MOST, settings.soldiersPerSide));
	}

	/** Soldiers on each side who are really there at the same time. */
	public static int size() {
		return Math.min(army(), ground());
	}

	static int ground() {
		return Math.max(LEAST, Math.min(200, settings.onTheGroundPerSide));
	}

	public static void size(int n) {
		settings.soldiersPerSide = Math.max(LEAST, Math.min(MOST, n));
		save();
	}

	private static void save() {
		try {
			Files.createDirectories(FILE.getParent());
			Files.writeString(FILE, GSON.toJson(settings));
		} catch (IOException e) {
			LOGGER.error("Could not save {}", FILE, e);
		}
	}

	@Override
	public void onInitialize() {
		if (Files.exists(FILE)) try {
			Settings s = GSON.fromJson(Files.readString(FILE), Settings.class);
			if (s != null) settings = s;
		} catch (IOException | JsonParseException e) {
			LOGGER.error("Could not read {}; it will be 50 against 50", FILE, e);
		}
		save(); // so that anything new is in the file to be found
		Hunters.register();
		ServerLifecycleEvents.SERVER_STARTING.register(Ground::load);
		ServerLifecycleEvents.SERVER_STOPPED.register(x -> {
			Hunters.clear();
			Fight.forget();
			Kit.clear();
		});
		ServerTickEvents.END_SERVER_TICK.register(Hunters::tick);
		ServerTickEvents.END_SERVER_TICK.register(Kit::tick);
		Kit.register();
		ServerLivingEntityEvents.ALLOW_DEATH.register((e, source, amount) -> !(e instanceof SoldierEntity s) || !Rescue.lives(s, source));
		ServerPlayerEvents.AFTER_RESPAWN.register((old, p, alive) -> {
			if (!alive) Fight.died(p);
		});
		Predicate<ServerCommandSource> admin = CommandManager.<ServerCommandSource>requirePermissionLevel(CommandManager.GAMEMASTERS_CHECK);
		CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> dispatcher.register(literal("battle") // what the buttons say; it does nothing for anybody who has not been asked
				.then(argument("answer", StringArgumentType.word()).executes(c -> c.getSource().getPlayer() != null && Fight.answer(c.getSource().getPlayer(), StringArgumentType.getString(c, "answer")) ? 1 : 0))));
		CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> dispatcher.register(literal("battlesize").requires(admin)
				.executes(c -> {
					c.getSource().sendFeedback(BattlesMod::menu, false);
					return size();
				})
				.then(argument("soldiers", IntegerArgumentType.integer(LEAST, MOST)).suggests((c, b) -> CommandSource.suggestMatching(OFFERED.stream().map(String::valueOf), b)).executes(c -> {
					size(IntegerArgumentType.getInteger(c, "soldiers"));
					c.getSource().sendFeedback(() -> Text.literal("Battles are " + army() + " against " + army() + " now" + (army() > size() ? ", with at most " + size() + " a side on the ground at once. The rest come as they are needed" : "") + ". One that has already started stays the size it was."), true);
					return army();
				}))
				.then(literal("ground").then(argument("soldiers", IntegerArgumentType.integer(LEAST, 200)).executes(c -> {
					settings.onTheGroundPerSide = IntegerArgumentType.getInteger(c, "soldiers");
					save();
					c.getSource().sendFeedback(() -> Text.literal("At most " + ground() + " a side stand there at once now."), true);
					return ground();
				})))
				.then(literal("status").executes(c -> {
					Fight f = Fight.latest();
					c.getSource().sendFeedback(() -> Text.literal(f == null ? "There has been no battle since the game was started." : f.describe()).formatted(Formatting.GRAY), false);
					return 1;
				}))
				.then(literal("kit").executes(c -> {
					Convoy.give(c.getSource().getPlayerOrThrow(), Kit.stack(1));
					return 1;
				}))
				.then(toggle("intro", (o, on) -> o.introAndSides = on))
				.then(toggle("revive", (o, on) -> o.soldiersRevive = on))
				.then(toggle("trenches", (o, on) -> o.trenchesAndFormations = on))
				.then(toggle("hunters", (o, on) -> o.soldiersHuntMonsters = on))
				.then(toggle("monsters", (o, on) -> o.monstersOnTheField = on))));
	}

	private interface Switch {
		void set(Settings o, boolean on);
	}

	private static LiteralArgumentBuilder<ServerCommandSource> toggle(String name, Switch what) {
		LiteralArgumentBuilder<ServerCommandSource> l = literal(name);
		for (boolean on : new boolean[]{true, false}) l.then(literal(on ? "on" : "off").executes(c -> {
			what.set(settings, on);
			save();
			c.getSource().sendFeedback(BattlesMod::menu, false);
			return 1;
		}));
		return l;
	}

	private static void button(MutableText t, String name, String what, boolean on) {
		t.append(Text.literal("\n" + what + ": ").formatted(Formatting.GRAY)).append(Text.literal(on ? "[on]" : "[off]").styled(s -> s.withColor(on ? Formatting.GREEN : Formatting.RED)
				.withClickEvent(new ClickEvent.RunCommand("/battlesize " + name + (on ? " off" : " on"))).withHoverEvent(new HoverEvent.ShowText(Text.literal(on ? "Click to turn it off" : "Click to turn it on")))));
	}

	private static Text menu() {
		MutableText t = Text.literal("Battles are " + army() + " against " + army() + (army() > size() ? ", " + size() + " a side on the ground at once" : "") + ". ").formatted(Formatting.GOLD);
		for (int n : OFFERED) t.append(Text.literal("[" + n + "] ").styled(s -> s.withColor(n == army() ? Formatting.GREEN : Formatting.WHITE)
				.withClickEvent(new ClickEvent.RunCommand("/battlesize " + n)).withHoverEvent(new HoverEvent.ShowText(Text.literal(n + " against " + n + (n > 100 ? ", in waves" : n > 50 ? ", for a strong PC" : ""))))));
		button(t, "intro", "Intro, sides and deployment", settings.introAndSides);
		button(t, "revive", "Soldiers pick up the wounded", settings.soldiersRevive);
		button(t, "trenches", "Trenches and formations", settings.trenchesAndFormations);
		button(t, "hunters", "Soldiers hunt monsters", settings.soldiersHuntMonsters);
		button(t, "monsters", "Monsters turn up in battles", settings.monstersOnTheField);
		return t;
	}
}
