package com.watcherbattles;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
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

	private static final class Settings {
		int soldiersPerSide = 50;
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("watcher_battles.json");
	private static Settings settings = new Settings();

	/** Soldiers on each side. */
	public static int size() {
		return Math.max(LEAST, Math.min(MOST, settings.soldiersPerSide));
	}

	public static void size(int n) {
		settings.soldiersPerSide = Math.max(LEAST, Math.min(MOST, n));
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
		else size(size());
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
				}))));
	}

	private static Text menu() {
		MutableText t = Text.literal("Battles are " + size() + " against " + size() + ". ").formatted(Formatting.GOLD);
		for (int n : OFFERED) t.append(Text.literal("[" + n + "] ").styled(s -> s.withColor(n == size() ? Formatting.GREEN : Formatting.WHITE)
				.withClickEvent(new ClickEvent.RunCommand("/battlesize " + n)).withHoverEvent(new HoverEvent.ShowText(Text.literal(n + " against " + n + (n > 50 ? ", for a strong PC" : ""))))));
		return t;
	}
}
