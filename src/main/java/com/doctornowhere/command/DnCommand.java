package com.doctornowhere.command;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.Creature;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.event.HorrorContext;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.event.HorrorEvent;
import com.doctornowhere.event.HorrorEvents;
import com.doctornowhere.world.HorrorSave;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.command.CommandSource;
import net.minecraft.command.argument.EntityArgumentType;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;

import java.util.Arrays;
import java.util.Locale;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

public final class DnCommand {
	private DnCommand() {}

	public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
		var op = CommandManager.<ServerCommandSource>requirePermissionLevel(CommandManager.GAMEMASTERS_CHECK);
		var admin = CommandManager.<ServerCommandSource>requirePermissionLevel(CommandManager.ADMINS_CHECK);
		dispatcher.register(literal("squad").executes(c -> squad(c.getSource(), "")).then(literal("leave").executes(c -> squad(c.getSource(), "leave")))
				.then(literal("invite").then(argument("player", StringArgumentType.word()).suggests((c, b) -> net.minecraft.command.CommandSource.suggestMatching(c.getSource().getPlayerNames(), b)).executes(c -> squad(c.getSource(), "invite " + StringArgumentType.getString(c, "player")))))
				.then(literal("join").then(argument("player", StringArgumentType.word()).suggests((c, b) -> net.minecraft.command.CommandSource.suggestMatching(c.getSource().getPlayerNames(), b)).executes(c -> squad(c.getSource(), "join " + StringArgumentType.getString(c, "player")))))
				.then(literal("role").executes(c -> squad(c.getSource(), "role")).then(argument("role", StringArgumentType.word()).suggests((c, b) -> net.minecraft.command.CommandSource.suggestMatching(java.util.List.of("medic", "engineer", "scout", "gunner", "breacher", "leader", "none"), b)).executes(c -> squad(c.getSource(), "role " + StringArgumentType.getString(c, "role")))))
				.then(literal("order").then(argument("order", StringArgumentType.word()).suggests((c, b) -> net.minecraft.command.CommandSource.suggestMatching(java.util.List.of("follow", "hold", "attack"), b)).executes(c -> {
					com.doctornowhere.mission.Missions.order(c.getSource().getPlayerOrThrow(), StringArgumentType.getString(c, "order"));
					return 1;
				}))));
		dispatcher.register(literal("land").executes(c -> land(c.getSource(), "")).then(literal("sell").executes(c -> land(c.getSource(), "sell")))
				.then(literal("trust").then(argument("player", StringArgumentType.word()).suggests((c, b) -> net.minecraft.command.CommandSource.suggestMatching(c.getSource().getPlayerNames(), b)).executes(c -> land(c.getSource(), "trust " + StringArgumentType.getString(c, "player"))))));
		dispatcher.register(literal("ransom").then(argument("player", StringArgumentType.word()).suggests((c, b) -> net.minecraft.command.CommandSource.suggestMatching(c.getSource().getPlayerNames(), b)).executes(c -> {
			ServerPlayerEntity who = c.getSource().getServer().getPlayerManager().getPlayer(StringArgumentType.getString(c, "player"));
			if (who != null) com.doctornowhere.prison.Captivity.ransom(c.getSource().getPlayerOrThrow(), who);
			return 1;
		})));
		dispatcher.register(literal("goals").executes(c -> {
			com.doctornowhere.story.Story.page(c.getSource().getPlayerOrThrow());
			return 1;
		}));
		dispatcher.register(literal("skills").executes(c -> {
			com.doctornowhere.mission.Skills.page(c.getSource().getPlayerOrThrow());
			return 1;
		}));
		dispatcher.register(literal("dn")
				.then(literal("status").requires(op).executes(c -> status(c.getSource())))
				.then(literal("debug").requires(op).executes(c -> debug(c.getSource())))
				.then(literal("event").requires(op).then(argument("event_id", StringArgumentType.word())
						.suggests((c, b) -> CommandSource.suggestMatching(HorrorEvents.ALL.keySet(), b))
						.executes(c -> event(c.getSource(), StringArgumentType.getString(c, "event_id")))))
				.then(literal("spawn").requires(op).then(argument("entity", StringArgumentType.word())
						.suggests((c, b) -> CommandSource.suggestMatching(Arrays.stream(Creature.values()).map(k -> k.id), b))
						.executes(c -> spawn(c.getSource(), StringArgumentType.getString(c, "entity")))))
				.then(literal("corruption").requires(op).then(argument("amount", DoubleArgumentType.doubleArg(0, 100))
						.executes(c -> {
							HorrorSave.PlayerData d = HorrorDirector.get().data(c.getSource().getPlayerOrThrow());
							d.corruption = DoubleArgumentType.getDouble(c, "amount");
							d.nextEventSeconds = -1;
							return ok(c.getSource(), String.format(Locale.ROOT, "Corruption set to %.1f (stage %d).", d.corruption, d.stage()));
						})))
				.then(literal("stop").requires(op).executes(c -> {
					HorrorDirector.get().stopAll();
					return ok(c.getSource(), "Stopped every active horror event.");
				}))
				.then(literal("reset").requires(op).executes(c -> {
					HorrorDirector.get().reset();
					return ok(c.getSource(), "Horror progression reset for this world.");
				}))
				.then(literal("reload").requires(op).executes(c -> {
					if (DnConfig.load()) return ok(c.getSource(), "Reloaded config/doctor_nowhere.json.");
					c.getSource().sendError(Text.literal("doctor_nowhere.json is not valid JSON. Kept the previous settings; details are in the log."));
					return 0;
				}))
				.then(literal("patrol").requires(op).executes(c -> {
					int n = com.doctornowhere.world.Factions.patrol(c.getSource().getPlayerOrThrow());
					return n > 0 ? ok(c.getSource(), n + " Collectors are looking for you.") : 0;
				}))
				.then(literal("intake").requires(op).executes(c -> com.doctornowhere.dream.DreamWorld.enter(c.getSource().getPlayerOrThrow(), com.doctornowhere.dream.DreamWorld.INTAKE, null, null)
						? ok(c.getSource(), "Taken to the Intake. /dn dream wakes you up.") : 0))
				.then(literal("raid").requires(op).then(literal("collectors").executes(c -> {
					int n = com.doctornowhere.world.Factions.raid(c.getSource().getPlayerOrThrow(), com.doctornowhere.world.Factions.Side.COLLECTORS);
					return n > 0 ? ok(c.getSource(), n + " Collectors are coming.") : 0;
				})).executes(c -> {
					int n = com.doctornowhere.world.Factions.raid(c.getSource().getPlayerOrThrow(), com.doctornowhere.world.Factions.Side.FORSAKEN);
					if (n == 0) {
						c.getSource().sendError(Text.literal("Nowhere for them to come from."));
						return 0;
					}
					return ok(c.getSource(), n + " Forsaken are coming.");
				}))
				.then(literal("skirmish").requires(op).executes(c -> com.doctornowhere.world.Factions.skirmish(c.getSource().getPlayerOrThrow()) ? ok(c.getSource(), "A fight has started somewhere nearby.") : 0))
				.then(literal("build").requires(op).then(argument("what", StringArgumentType.word()).suggests((c, b) -> CommandSource.suggestMatching(java.util.List.of("camp", "village", "city", "outpost"), b))
						.executes(c -> build(c.getSource(), StringArgumentType.getString(c, "what")))))
				.then(literal("seen").executes(c -> { // the film is over: only means something while one is running
					com.doctornowhere.dream.Friend.seen(c.getSource().getPlayerOrThrow());
					return 1;
				}))
				.then(literal("friend").requires(op).executes(c -> {
					ServerPlayerEntity p = c.getSource().getPlayerOrThrow();
					ServerPlayerEntity like = c.getSource().getServer().getPlayerManager().getPlayerList().stream().filter(o -> o != p).findAny().orElse(p);
					if (com.doctornowhere.util.Mc.world(p).getRegistryKey() != com.doctornowhere.dream.DreamWorld.KEY) return ok(c.getSource(), "Only in the halls: /dn dream first.");
					return ok(c.getSource(), com.doctornowhere.dream.Friend.start(p, like, true) ? "Somebody is coming." : "No room for him here. Walk a little.");
				}))
				.then(literal("dream").requires(op).executes(c -> {
					ServerPlayerEntity p = c.getSource().getPlayerOrThrow();
					if (com.doctornowhere.dream.DreamWorld.isIn(p)) {
						com.doctornowhere.dream.DreamWorld.wake(p, "dream.wake1");
						return ok(c.getSource(), "Woke up.");
					}
					return com.doctornowhere.dream.DreamWorld.enter(p) ? ok(c.getSource(), "Went to sleep. Run it again to wake up.") : 0;
				}))
				.then(literal("home").requires(op).executes(c -> {
					ServerPlayerEntity p = c.getSource().getPlayerOrThrow();
					HorrorSave.PlayerData d = HorrorDirector.get().data(p);
					com.doctornowhere.world.Homes.Survey s = com.doctornowhere.world.Homes.survey(p.getEntityWorld(), p.getBlockPos());
					line(c.getSource(), "Here: " + s.beds.size() + " bed(s), " + s.storage.size() + " chest(s), " + s.stations.size() + " workstation(s), " + s.doors.size() + " door(s), " + s.windows.size() + " window pane(s). " + (s.livedIn() ? "Looks lived in." : "Does not look like a home yet."));
					if (d.homes.isEmpty()) line(c.getSource(), "It does not know where you live.");
					for (HorrorSave.Home h : d.homes) line(c.getSource(), (h.seconds >= com.doctornowhere.world.Homes.SETTLED ? "Home" : "Maybe a home") + " at " + h.x + " " + h.y + " " + h.z + ", " + h.seconds / 60 + " minutes spent there");
					return 1;
				}).then(literal("learn").executes(c -> {
					ServerPlayerEntity p = c.getSource().getPlayerOrThrow();
					HorrorDirector.get().learnHome(p, com.doctornowhere.world.Homes.SETTLED);
					boolean known = com.doctornowhere.world.Homes.at(HorrorDirector.get().data(p), p.getEntityWorld(), p.getBlockPos(), 18) != null;
					return known ? ok(c.getSource(), "It knows you live here.") : ok(c.getSource(), "This does not look like a home. Add a bed or chest, a door, windows and some light.");
				})))
				// Out of a prison camp, or away from the cult, at once and with everything they had.
				.then(literal("free").requires(op).executes(c -> free(c.getSource(), java.util.List.of(c.getSource().getPlayerOrThrow())))
						.then(argument("players", EntityArgumentType.players()).executes(c -> free(c.getSource(), EntityArgumentType.getPlayers(c, "players")))))
				.then(literal("safe").executes(c -> {
					ServerPlayerEntity p = c.getSource().getPlayerOrThrow();
					HorrorSave.PlayerData d = HorrorDirector.get().data(p);
					d.safe = !d.safe;
					if (d.safe) HorrorDirector.get().stop(p);
					c.getSource().sendFeedback(() -> Text.literal(d.safe ? "Safe mode on. Nothing will happen to you." : "Safe mode off."), false);
					return 1;
				}))
				// What a player picks in a conversation. Everything is checked again on this side.
				.then(literal("act").then(argument("choice", StringArgumentType.greedyString()).executes(c -> com.doctornowhere.survival.Acts.act(c.getSource().getPlayerOrThrow(), StringArgumentType.getString(c, "choice")) ? 1 : 0)))
				.then(WarCommand.tree(op))
				// A real moderation command. Nothing else in the mod calls it.
				.then(literal("kick").requires(admin).then(argument("player", EntityArgumentType.player()).executes(c -> {
					ServerPlayerEntity target = EntityArgumentType.getPlayer(c, "player");
					String name = target.getGameProfile().name();
					target.networkHandler.disconnect(Text.literal("Kicked by an operator"));
					c.getSource().sendFeedback(() -> Text.literal("Kicked " + name + "."), true);
					return 1;
				}))));
	}

	private static int land(ServerCommandSource s, String line) throws CommandSyntaxException {
		com.doctornowhere.mission.Estates.act(s.getPlayerOrThrow(), line);
		return 1;
	}

	private static int squad(ServerCommandSource s, String line) throws CommandSyntaxException {
		com.doctornowhere.mission.Squads.act(s.getPlayerOrThrow(), line);
		return 1;
	}

	private static int ok(ServerCommandSource s, String text) {
		s.sendFeedback(() -> Text.literal(text), true);
		return 1;
	}

	private static void line(ServerCommandSource s, String text) {
		s.sendFeedback(() -> Text.literal(text), false);
	}

	private static int status(ServerCommandSource s) {
		HorrorDirector dir = HorrorDirector.get();
		line(s, String.format(Locale.ROOT, "Speed %.2fx, %d creature(s) present", DnConfig.get().progression.slowBurnSpeed, dir.watchers().size()));
		for (ServerPlayerEntity p : s.getServer().getPlayerManager().getPlayerList()) {
			HorrorSave.PlayerData d = dir.data(p);
			line(s, String.format(Locale.ROOT, "%s: corruption %.1f, stage %d%s%s, encounters %d", d.name, d.corruption, d.stage(),
					d.safe ? ", SAFE" : "", d.chain == null ? "" : ", story " + d.chain + " step " + d.chainStep, d.encounters));
		}
		for (WatcherEntity w : dir.watchers()) {
			line(s, String.format(Locale.ROOT, "  %s [%s] at %d %d %d%s", w.creature.displayName, w.mode(), (int) w.getX(), (int) w.getY(), (int) w.getZ(), w.onlyVisibleTo() == null ? "" : " (private)"));
		}
		return 1;
	}

	private static int debug(ServerCommandSource s) throws CommandSyntaxException {
		ServerPlayerEntity p = s.getPlayerOrThrow();
		HorrorDirector dir = HorrorDirector.get();
		HorrorSave.PlayerData d = dir.data(p);
		line(s, String.format(Locale.ROOT, "Next event in %.0fs, scheduled steps %d, illusions %d", d.nextEventSeconds / DnConfig.get().progression.slowBurnSpeed, dir.pendingTasks(), dir.illusions().count(p.getUuid())));
		line(s, "Rooms remembered " + d.rooms.size() + ", regions explored " + d.regions.size() + ", seconds played " + d.secondsPlayed);
		line(s, "Recent: " + String.join(", ", d.history.subList(Math.max(0, d.history.size() - 8), d.history.size())));
		return 1;
	}

	private static int event(ServerCommandSource s, String id) throws CommandSyntaxException {
		HorrorEvent e = HorrorEvents.ALL.get(id);
		if (e == null) {
			s.sendError(Text.literal("Unknown event: " + id));
			return 0;
		}
		if (HorrorDirector.get().run(s.getPlayerOrThrow(), e)) return ok(s, "Triggered " + id + ".");
		s.sendError(Text.literal(id + " needs different surroundings (for example a door, crops, daylight or open sky), or its creature is disabled."));
		return 0;
	}

	private static int spawn(ServerCommandSource s, String id) throws CommandSyntaxException {
		Creature c = Creature.byId(id);
		if (c == null) {
			s.sendError(Text.literal("Unknown creature: " + id));
			return 0;
		}
		ServerPlayerEntity p = s.getPlayerOrThrow();
		HorrorDirector dir = HorrorDirector.get();
		double distance = c == Creature.SKYBOUND ? 32 : 12;
		if (new HorrorContext(dir, p, dir.data(p)).spawn(c, distance, distance + 6, 0, 25, WatcherEntity.Mode.WATCH, 120, true) != null) return ok(s, "Spawned the " + c.displayName + ".");
		s.sendError(Text.literal("No room in front of you, or that creature is disabled or you are in safe mode."));
		return 0;
	}

	/** Builds a survivor camp, an abandoned village or a 3 by 3 chunk piece of city in front of you. */
	private static int build(ServerCommandSource s, String what) throws CommandSyntaxException {
		ServerPlayerEntity p = s.getPlayerOrThrow();
		net.minecraft.server.world.ServerWorld w = (net.minecraft.server.world.ServerWorld) p.getEntityWorld();
		net.minecraft.util.math.Vec3d f = p.getRotationVec(1F).multiply(1, 0, 1).normalize();
		int ax = (int) Math.floor(p.getX() + f.x * 24), az = (int) Math.floor(p.getZ() + f.z * 24);
		net.minecraft.util.math.BlockPos at = new net.minecraft.util.math.BlockPos(ax, w.getTopY(net.minecraft.world.Heightmap.Type.WORLD_SURFACE, ax, az), az);
		boolean done = switch (what) {
			case "camp" -> com.doctornowhere.world.gen.CampFeature.build(w, at, w.getRandom(), true);
			case "village" -> com.doctornowhere.world.gen.RuinFeature.build(w, at, w.getRandom(), true);
			case "outpost" -> com.doctornowhere.world.gen.OutpostFeature.build(w, at, w.getRandom(), true);
			case "city" -> {
				int cx = (ax >> 4) << 4, cz = (az >> 4) << 4;
				for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) com.doctornowhere.world.gen.CityFeature.block(w, cx + i * 16, cz + j * 16, w.getRandom(), 0.8 - 0.2 * (Math.abs(i) + Math.abs(j)));
				yield true;
			}
			default -> false;
		};
		if (!done) {
			s.sendError(Text.literal("Build camp, village, city or outpost."));
			return 0;
		}
		return ok(s, "Built a " + what + " at " + at.getX() + " " + at.getY() + " " + at.getZ() + ".");
	}

	private static int free(net.minecraft.server.command.ServerCommandSource s, java.util.Collection<ServerPlayerEntity> all) {
		int n = 0;
		for (ServerPlayerEntity p : all) {
			boolean out = com.doctornowhere.prison.Captivity.release(p) | com.doctornowhere.survival.Cult.release(p);
			if (out) n++;
			s.sendFeedback(() -> Text.literal(p.getGameProfile().name() + (out ? " is free." : " is not locked up anywhere.")), false);
		}
		return n;
	}
}
