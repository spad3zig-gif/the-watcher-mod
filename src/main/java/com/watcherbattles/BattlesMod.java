package com.watcherbattles;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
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
	public static final int LEAST = 10, MOST = 100;
	private static final List<Integer> OFFERED = List.of(30, 50, 75, 100);

	public static final class Settings {
		int soldiersPerSide = 50;
		/** Trenches outside the walls, squads that keep their shape, waves and counter-attacks. */
		public boolean trenchesAndFormations = true;
		/** Soldiers shoot at every monster they can see, not only at one that is already after somebody. */
		public boolean soldiersHuntMonsters = true;
		/** Now and then something else turns up in the middle of a battle. */
		public boolean monstersOnTheField = true;
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("watcher_battles.json");
	private static Settings settings = new Settings();

	public static Settings settings() {
		return settings;
	}

	/** Soldiers on each side. */
	public static int size() {
		return Math.max(LEAST, Math.min(MOST, settings.soldiersPerSide));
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
			Plan.forget();
		});
		ServerTickEvents.END_SERVER_TICK.register(Hunters::tick);
		Predicate<ServerCommandSource> admin = CommandManager.<ServerCommandSource>requirePermissionLevel(CommandManager.GAMEMASTERS_CHECK);
		CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> dispatcher.register(literal("battlesize").requires(admin)
				.executes(c -> {
					c.getSource().sendFeedback(BattlesMod::menu, false);
					return size();
				})
				.then(argument("soldiers", IntegerArgumentType.integer(LEAST, MOST)).suggests((c, b) -> CommandSource.suggestMatching(OFFERED.stream().map(String::valueOf), b)).executes(c -> {
					size(IntegerArgumentType.getInteger(c, "soldiers"));
					c.getSource().sendFeedback(() -> Text.literal("Battles are " + size() + " against " + size() + " now. One that has already started stays the size it was."), true);
					return size();
				}))
				.then(literal("status").executes(c -> {
					Plan p = Plan.latest();
					c.getSource().sendFeedback(() -> Text.literal(p == null ? "There has been no battle since the game was started." : p.describe()).formatted(Formatting.GRAY), false);
					return 1;
				}))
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
		MutableText t = Text.literal("Battles are " + size() + " against " + size() + ". ").formatted(Formatting.GOLD);
		for (int n : OFFERED) t.append(Text.literal("[" + n + "] ").styled(s -> s.withColor(n == size() ? Formatting.GREEN : Formatting.WHITE)
				.withClickEvent(new ClickEvent.RunCommand("/battlesize " + n)).withHoverEvent(new HoverEvent.ShowText(Text.literal(n + " against " + n + (n > 50 ? ", for a strong PC" : ""))))));
		button(t, "trenches", "Trenches and formations", settings.trenchesAndFormations);
		button(t, "hunters", "Soldiers hunt monsters", settings.soldiersHuntMonsters);
		button(t, "monsters", "Monsters turn up in battles", settings.monstersOnTheField);
		return t;
	}
}
