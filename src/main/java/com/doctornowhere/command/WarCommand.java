package com.doctornowhere.command;

import com.doctornowhere.entity.CorpseEntity;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.VehicleEntity;
import com.doctornowhere.survival.Cult;
import com.doctornowhere.survival.Injuries;
import com.doctornowhere.survival.Opening;
import com.doctornowhere.survival.Scenes;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Battle;
import com.doctornowhere.war.Convoys;
import com.doctornowhere.war.Dawn;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.Horde;
import com.doctornowhere.war.Nests;
import com.doctornowhere.war.Paint;
import com.doctornowhere.war.Roads;
import com.doctornowhere.war.Ruins;
import com.doctornowhere.war.Sky;
import com.doctornowhere.war.Tracks;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.doctornowhere.war.WarSave;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.command.CommandSource;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.TeleportTarget;

import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

/** /dn war: for trying things out without waiting for them. */
final class WarCommand {
	private WarCommand() {}

	private static final List<String> DO = List.of("deep", "hangar", "helicopter", "status", "ruin", "trail", "ride", "front", "shrine", "sing", "follow", "tracks", "torch", "mend", "battle", "win", "lose", "truce", "moon", "capture", "nest", "convoy", "refugees", "deserters", "hitchhiker", "opening", "dawn", "crash", "overrun", "hurt", "heal", "marks", "hunt", "discover", "winter", "bigcity", "bullet", "down", "replay", "bunker", "old", "raidnest", "pack", "siege", "siegewon", "siegelost", "steeple", "ditcher", "drop", "wreck", "wrecktank", "jail", "jailfree", "tunnel");

	static LiteralArgumentBuilder<ServerCommandSource> tree(Predicate<ServerCommandSource> op) {
		return literal("war").requires(op)
				.then(literal("do").then(argument("what", StringArgumentType.word()).suggests((c, b) -> CommandSource.suggestMatching(DO, b)).executes(c -> run(c.getSource(), StringArgumentType.getString(c, "what")))))
				.then(literal("end").then(argument("what", StringArgumentType.word()).suggests((c, b) -> {
					for (String k : List.of("ready", "trust", "won", "peace", "quiet", "rise", "question", "again")) if (k.startsWith(b.getRemaining())) b.suggest(k);
					return b.buildFuture();
				}).executes(c -> {
					String t = com.doctornowhere.story.Ending.test(War.get(), c.getSource().getPlayerOrThrow(), StringArgumentType.getString(c, "what"));
					c.getSource().sendFeedback(() -> net.minecraft.text.Text.literal(t), false);
					return 1;
				})))
				.then(literal("mission").then(argument("kind", StringArgumentType.word()).suggests((c, b) -> CommandSource.suggestMatching(Arrays.stream(com.doctornowhere.mission.Missions.Kind.values()).map(k -> k.name().toLowerCase(java.util.Locale.ROOT)), b)).executes(c -> {
					String wrong = War.get() == null ? "There is no war here." : com.doctornowhere.mission.Missions.test(War.get(), c.getSource().getPlayerOrThrow(), StringArgumentType.getString(c, "kind"));
					if (wrong != null) c.getSource().sendError(net.minecraft.text.Text.literal(wrong));
					return wrong == null ? 1 : 0;
				})))
				.then(literal("sea").then(argument("what", StringArgumentType.word()).suggests((c, b) -> CommandSource.suggestMatching(com.doctornowhere.sea.Sea.WHAT, b)).executes(c -> {
					String said = War.get() == null ? "There is no war here." : com.doctornowhere.sea.Sea.run(War.get(), c.getSource().getPlayerOrThrow(), StringArgumentType.getString(c, "what"));
					c.getSource().sendFeedback(() -> net.minecraft.text.Text.literal(said), false);
					return 1;
				})))
				.then(literal("rail").then(argument("what", StringArgumentType.word()).suggests((c, b) -> CommandSource.suggestMatching(com.doctornowhere.rail.RailCommand.ALL, b)).executes(c -> {
					String said = War.get() == null ? "There is no war here." : com.doctornowhere.rail.RailCommand.run(War.get(), c.getSource().getPlayerOrThrow(), StringArgumentType.getString(c, "what"));
					c.getSource().sendFeedback(() -> net.minecraft.text.Text.literal(said), false);
					return 1;
				})))
				.then(literal("goto").then(argument("size", StringArgumentType.word()).suggests((c, b) -> CommandSource.suggestMatching(List.of("village", "city", "big"), b)).executes(c -> go(c.getSource(), StringArgumentType.getString(c, "size"), null))
						.then(argument("faction", StringArgumentType.word()).suggests((c, b) -> CommandSource.suggestMatching(Arrays.stream(Faction.ALL).map(f -> f.id), b)).executes(c -> go(c.getSource(), StringArgumentType.getString(c, "size"), Faction.byId(StringArgumentType.getString(c, "faction")))))))
				.then(literal("soldier").then(argument("faction", StringArgumentType.word()).suggests((c, b) -> CommandSource.suggestMatching(Arrays.stream(Faction.ALL).map(f -> f.id), b))
						.then(argument("role", StringArgumentType.word()).suggests((c, b) -> CommandSource.suggestMatching(Arrays.stream(SoldierEntity.Role.values()).map(r -> r.name().toLowerCase(java.util.Locale.ROOT)), b)).executes(c -> soldier(c.getSource(), StringArgumentType.getString(c, "faction"), StringArgumentType.getString(c, "role"))))))
				.then(literal("vehicle").then(argument("kind", StringArgumentType.word()).suggests((c, b) -> CommandSource.suggestMatching(Arrays.stream(VehicleEntity.Kind.values()).map(r -> r.name().toLowerCase(java.util.Locale.ROOT)), b)).executes(c -> vehicle(c.getSource(), StringArgumentType.getString(c, "kind")))))
				.then(literal("sky").then(argument("weather", StringArgumentType.word()).suggests((c, b) -> CommandSource.suggestMatching(List.of("auto", "clear", "ash", "black", "fog", "snow"), b)).executes(c -> {
					Sky.force(StringArgumentType.getString(c, "weather"));
					return 1;
				})))
				.then(literal("sanity").then(argument("amount", IntegerArgumentType.integer(0, 100)).executes(c -> {
					War.get().person(c.getSource().getPlayerOrThrow()).sanity = IntegerArgumentType.getInteger(c, "amount");
					return 1;
				})))
				.then(literal("draw").executes(c -> {
					ServerPlayerEntity p = c.getSource().getPlayerOrThrow();
					BlockPos b = p.getBlockPos();
					int x0 = (b.getX() & ~15) - 48, z0 = (b.getZ() & ~15) - 48;
					com.doctornowhere.world.gen.WarFeature.draw(new Paint(Mc.world(p), x0, z0, x0 + 111, z0 + 111), Mc.world(p), x0, z0, x0 + 111, z0 + 111);
					return 1;
				}));
	}

	private static int ok(ServerCommandSource s, String t) {
		s.sendFeedback(() -> Text.literal(t), true);
		return 1;
	}

	private static int soldier(ServerCommandSource s, String f, String r) throws CommandSyntaxException {
		ServerPlayerEntity p = s.getPlayerOrThrow();
		Vec3d at = Mc.standNear(p.getEntityWorld(), Mc.around(p, 0, 4), 2F).orElse(Mc.pos(p));
		SoldierEntity e = SoldierEntity.spawn(Mc.world(p), at, Faction.byId(f), SoldierEntity.Role.valueOf(r.toUpperCase(java.util.Locale.ROOT)), -1);
		return e == null ? 0 : 1;
	}

	private static int vehicle(ServerCommandSource s, String k) throws CommandSyntaxException {
		ServerPlayerEntity p = s.getPlayerOrThrow();
		VehicleEntity.Kind kind = VehicleEntity.Kind.valueOf(k.toUpperCase(java.util.Locale.ROOT));
		Vec3d at = Mc.around(p, 0, 9).add(0, kind == VehicleEntity.Kind.HELICOPTER || kind == VehicleEntity.Kind.PLANE ? 14 : 0.5, 0);
		VehicleEntity v = VehicleEntity.spawn(Mc.world(p), at, kind, Faction.NINTH_DIVISION, p.getYaw() + 90);
		if (v != null) v.orders = Mc.around(p, 0, 40);
		return v == null ? 0 : 1;
	}

	/** Takes you to the nearest town of a size, and optionally of a side. */
	private static int go(ServerCommandSource s, String size, Faction f) throws CommandSyntaxException {
		ServerPlayerEntity p = s.getPlayerOrThrow();
		War war = War.get();
		WarMap.Size z = size.equals("big") ? WarMap.Size.BIG : size.equals("city") ? WarMap.Size.CITY : WarMap.Size.VILLAGE;
		WarMap.Site best = null;
		for (WarMap.Site t : war.map.sites) if (t.size() == z && (f == null || t.home() == f) && (best == null || t.distance(p.getX(), p.getZ()) < best.distance(p.getX(), p.getZ()))) best = t;
		if (best == null) {
			s.sendError(Text.literal("There is no such town in this world."));
			return 0;
		}
		war.world.getChunk(best.x() >> 4, best.z() >> 4);
		p.teleportTo(new TeleportTarget(war.world, new Vec3d(best.x() + 8.5, war.map.height(war.world, best), best.z() + 8.5), Vec3d.ZERO, 0F, 0F, TeleportTarget.NO_OP));
		return ok(s, best.name() + ", " + War.title(war.owner(best)) + ", at " + best.x() + " " + best.z() + ".");
	}

	private static int at(ServerPlayerEntity p, War war, double x, double z) {
		war.world.getChunk((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4);
		p.teleportTo(new TeleportTarget(war.world, new Vec3d(x, war.world.getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z)) + 1, z), Vec3d.ZERO, p.getYaw(), 0F, TeleportTarget.NO_OP));
		return 1;
	}

	private static int run(ServerCommandSource s, String what) throws CommandSyntaxException {
		ServerPlayerEntity p = s.getPlayerOrThrow();
		War war = War.get();
		WarSave.Person me = war.person(p);
		WarMap.Site here = war.siteAt(p);
		switch (what) {
			case "status" -> {
				WarMap.Site n = war.map.nearest(p.getX(), p.getZ());
				return ok(s, "Day " + war.day() + ", nearest " + n.name() + " (" + (int) n.distance(p.getX(), p.getZ()) + " blocks, " + War.title(war.owner(n)) + ", strength " + (int) war.town(n).strength + "). Sanity " + (int) me.sanity + ", hunted " + (int) Nests.pressureOf(p) + ". Truce on day " + war.save.truceDay + ", moon on day " + war.save.moonDay + ", winter on day " + war.save.winterDay + ". Battles now: " + war.battles.size()
						+ ". Soldiers here: " + war.world.getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(120), e -> true).size() + ", bodies " + war.world.getEntitiesByClass(CorpseEntity.class, p.getBoundingBox().expand(120), e -> true).size() + ".");
			}
			case "ruin" -> {
				Ruins.Ruin r = null;
				for (int reach = 1; reach < 9 && r == null; reach++) r = Ruins.near(war.world, war.map, p.getX() + p.getRandom().nextInt(400 * reach) - 200 * reach, p.getZ() + p.getRandom().nextInt(400 * reach) - 200 * reach, 420);
				if (r == null) return 0;
				at(p, war, r.x() + 7, r.z() + 7);
				return ok(s, r.kind().title + ", at " + r.x() + " " + r.z() + ".");
			}
			case "trail" -> {
				String t = Tracks.find(war, p, p.getRandom().nextInt(100));
				return ok(s, t == null ? "No room for one here." : "A trail: " + t + ".");
			}
			case "ride" -> {
				WarMap.Site to = null;
				for (WarMap.Site t : war.map.sites) if (here != null && t.id() != here.id() && t.distance(p.getX(), p.getZ()) < 1500 && (to == null || p.getRandom().nextInt(4) == 0)) to = t;
				String wrong = to == null ? "Stand in a town first." : Convoys.start(war, p, null, to.id(), true);
				return ok(s, wrong != null ? wrong : "To " + to.name() + ".");
			}
			case "battle" -> {
				if (here == null) return 0;
				Battle b = war.startBattle(here, null);
				return ok(s, War.title(b.attacker) + " are attacking " + here.name() + ".");
			}
			case "win", "lose" -> {
				Battle b = here == null ? null : war.battles.get(here.id());
				if (b == null) return 0;
				b.end(what.equals("lose"));
			}
			case "truce" -> {
				war.save.truceDay = war.day();
				Scenes.bells(p);
			}
			case "moon" -> {
				war.save.moonDay = war.day();
				Scenes.eye(p);
			}
			case "winter" -> war.save.winterDay = war.day();
			case "capture" -> Cult.take(p);
			case "nest" -> {
				WarSave.Nest n = new WarSave.Nest();
				n.id = war.save.nests.size() + 1;
				Vec3d at = Mc.around(p, 0, 26);
				n.x = (int) at.x;
				n.z = (int) at.z;
				n.age = 8;
				n.stage = 3;
				war.save.nests.add(n);
			}
			case "old" -> {
				com.doctornowhere.entity.WatcherEntity m = com.doctornowhere.war.Legends.now(war, p);
				return m == null ? 0 : ok(s, m.named().replaceFirst("\\|.*", "") + ", " + m.creature.displayName + ".");
			}
			case "raidnest" -> {
				WarSave.Nest n = Nests.near(war, p.getX(), p.getZ(), 400);
				if (n == null) return ok(s, "There is no nest near here. /dn war do nest makes one.");
				return com.doctornowhere.war.NestRaid.start(war, p, n) ? ok(s, "They are on their way to " + (int) com.doctornowhere.war.NestRaid.current().rally().x + " " + (int) com.doctornowhere.war.NestRaid.current().rally().z + ".") : ok(s, "Nobody near here would go.");
			}
			case "drop" -> {
				return com.doctornowhere.mission.Drops.start(war, p) ? ok(s, "Look up.") : ok(s, "There is nowhere for it to come down here.");
			}
			case "wreck", "wrecktank" -> {
				com.doctornowhere.entity.VehicleEntity.hulk(war.world, com.doctornowhere.util.Mc.around(p, 0, 6), what.equals("wreck") ? com.doctornowhere.entity.VehicleEntity.Kind.HULK : com.doctornowhere.entity.VehicleEntity.Kind.HULK_TANK, com.doctornowhere.war.Faction.NINTH_DIVISION, p.getYaw(), 6);
				return ok(s, "There.");
			}
			case "deep", "hangar" -> {
				var d = com.doctornowhere.war.Deep.nearest(war, p.getX(), p.getZ(), 3, what.equals("hangar"));
				if (d == null) return ok(s, "There is none anywhere near.");
				war.world.getChunk(d.x - 20 >> 4, d.z >> 4);
				BlockPos b = com.doctornowhere.war.Deep.entry(war, d);
				p.teleportTo(new TeleportTarget(war.world, new Vec3d(b.getX() + 0.5 + (what.equals("hangar") ? 40 : 0), b.getY() + 1, b.getZ() + 0.5), Vec3d.ZERO, -90F, 0F, TeleportTarget.NO_OP));
				return ok(s, d.ready ? "There." : "It takes a few seconds before it is there.");
			}
			case "helicopter" -> {
				var v = com.doctornowhere.entity.VehicleEntity.spawn(war.world, com.doctornowhere.util.Mc.around(p, 0, 7), com.doctornowhere.entity.VehicleEntity.Kind.HELICOPTER, Faction.FREE_CAMPS, p.getYaw());
				if (v == null) return 0;
				v.grounded(1);
				v.fuel(2400);
				return ok(s, "It is yours.");
			}
			case "jail" -> {
				com.doctornowhere.war.WarMap.Site t = null;
				for (var x : war.map.sites) if (x.size() != com.doctornowhere.war.WarMap.Size.VILLAGE && war.owner(x) != Faction.FORSAKEN && !war.owner(x).id.equals(war.person(p).faction) && (t == null || x.distance(p.getX(), p.getZ()) < t.distance(p.getX(), p.getZ()))) t = x;
				if (t == null || !com.doctornowhere.prison.Captivity.take(p, war.owner(t))) return ok(s, "They have nowhere to put you.");
			}
			case "jailfree" -> {
				if (!com.doctornowhere.prison.Captivity.held(p)) return ok(s, "You are free.");
				war.person(p).jailDay = -1000;
				return ok(s, "Your name is on the list. Wait for the morning.");
			}
			case "tunnel" -> {
				var k = com.doctornowhere.prison.Captivity.compound(p);
				if (k == null) return ok(s, "You are not in a camp.");
				while (k.d.dug < com.doctornowhere.prison.Compound.LENGTH - 1) k.dig();
				return ok(s, "It is almost there. One more night, under the stove of the first hut.");
			}
			case "siege" -> {
				if (here == null) return ok(s, "Stand in a town first.");
				return Horde.start(war, here, 5) ? ok(s, "They are coming for " + here.name() + ".") : ok(s, "Not here, not now: a battle, a truce, or it is over already.");
			}
			case "siegewon", "siegelost" -> {
				if (Horde.current() == null) return 0;
				Horde.current().finish(what.equals("siegewon"));
			}
			case "steeple", "ditcher" -> {
				com.doctornowhere.entity.GiantEntity g = com.doctornowhere.entity.ModEntities.giant(what.equals("steeple") ? com.doctornowhere.entity.GiantEntity.Kind.THE_STEEPLE : com.doctornowhere.entity.GiantEntity.Kind.THE_DITCHER).create(war.world, net.minecraft.entity.SpawnReason.EVENT);
				Vec3d at = Mc.around(p, 0, 34);
				g.refreshPositionAndAngles(at.x, war.world.getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) at.x, (int) at.z), at.z, p.getYaw() + 180, 0);
				g.setBodyYaw(p.getYaw() + 180);
				war.world.spawnEntity(g);
				return ok(s, g.kind.title + ".");
			}
			case "pack" -> {
				return ok(s, Nests.hunt(p, war, 1) + " of them.");
			}
			case "convoy" -> Roads.convoy(war, Mc.standNear(war.world, Mc.around(p, 0, 24), 3F).orElse(Mc.around(p, 0, 24)));
			case "refugees" -> Roads.refugees(war, Mc.around(p, 0, 12), false);
			case "deserters" -> Roads.deserters(war, Mc.around(p, 0, 16), p);
			case "hitchhiker" -> SoldierEntity.spawn(war.world, Mc.standNear(war.world, Mc.around(p, 0, 6), 2F).orElse(Mc.pos(p)), Faction.PALE_ROAD, SoldierEntity.Role.HITCHHIKER, -1);
			case "opening" -> {
				me.scenes.remove("opening");
				war.save.begun = false;
				war.world.setTimeOfDay(1000);
				Opening.force(p);
			}
			case "replay" -> {
				return com.doctornowhere.war.Wilds.replay(war, p) ? 1 : 0;
			}
			case "bunker" -> {
				BlockPos best = null;
				int c = com.doctornowhere.war.Wilds.BUNKERS, cx = Math.floorDiv(p.getBlockX(), c), cz = Math.floorDiv(p.getBlockZ(), c);
				for (int i = -3; i <= 3; i++) for (int j = -3; j <= 3; j++) {
					BlockPos b = com.doctornowhere.war.Wilds.bunkerIn(war.map, cx + i, cz + j);
					if (b != null && war.map.surface(war.world, b.getX() - 6, b.getZ() - 5) >= 66 && (best == null || b.getSquaredDistance(p.getX(), 0, p.getZ()) < best.getSquaredDistance(p.getX(), 0, p.getZ()))) best = b;
				}
				if (best == null) return 0;
				int g = war.map.surface(war.world, best.getX() - 6, best.getZ() - 5);
				war.world.getChunk(best.getX() >> 4, best.getZ() >> 4);
				p.teleportTo(new TeleportTarget(war.world, new Vec3d(best.getX() + 2.5, g - 11, best.getZ() + 0.5), Vec3d.ZERO, 90F, 0F, TeleportTarget.NO_OP));
			}
			case "front" -> {
				double[] best = null;
				for (WarMap.Road r : war.map.roads) if (com.doctornowhere.world.gen.WarFeature.front(war.map, r)) {
					double[] m = r.at(0.5);
					if (best == null || Math.hypot(m[0] - p.getX(), m[1] - p.getZ()) < Math.hypot(best[0] - p.getX(), best[1] - p.getZ())) best = m;
				}
				if (best == null) return 0;
				return at(p, war, best[0], best[1]);
			}
			case "shrine" -> {
				int cx = p.getBlockX() >> 4, cz = p.getBlockZ() >> 4;
				for (int r = 0; r < 90; r++) for (int i = -r; i <= r; i++) for (int j = -r; j <= r; j += Math.abs(i) == r ? 1 : Math.max(1, 2 * r)) {
					BlockPos b = com.doctornowhere.survival.Deeds.shrineIn(war.map, cx + i, cz + j);
					if (b == null) continue;
					war.world.getChunk(b.getX() >> 4, b.getZ() >> 4);
					if (war.world.getFluidState(new BlockPos(b.getX() + 4, war.world.getTopY(net.minecraft.world.Heightmap.Type.WORLD_SURFACE, b.getX() + 4, b.getZ() + 4) - 1, b.getZ() + 4)).isEmpty()) return at(p, war, b.getX() + 0.5, b.getZ() + 4.5);
				}
				return 0;
			}
			case "sing" -> {
				return com.doctornowhere.survival.Deeds.sing(p, war, Mc.around(p, 0, 7)) ? 1 : 0;
			}
			case "follow" -> {
				return com.doctornowhere.survival.Deeds.follow(p, war, war.map.nearest(p.getX(), p.getZ())) ? 1 : 0;
			}
			case "tracks" -> {
				return com.doctornowhere.survival.Deeds.tracks(p, war.world) ? 1 : 0;
			}
			case "torch" -> com.doctornowhere.war.Blast.fire(war.world, Mc.around(p, 0, 4), 4, null);
			case "mend" -> {
				if (here == null) return 0;
				war.town(here).wrecked = war.day() - 3;
			}
			case "dawn" -> Dawn.show(war);
			case "crash" -> {
				VehicleEntity v = VehicleEntity.spawn(war.world, Mc.around(p, 0, 26).add(0, 24, 0), VehicleEntity.Kind.HELICOPTER, Faction.COLLECTORS, 0);
				if (v != null) v.hurt(9999, null);
			}
			case "overrun" -> {
				if (here == null) return 0;
				war.overrun(here);
			}
			case "hurt" -> {
				me.bleeding = me.brokenArm = me.brokenLeg = me.deepWound = true;
				me.bullets = 1;
			}
			case "bullet" -> {
				me.bullets = 1;
				Injuries.pliers(p, p);
			}
			case "heal" -> Injuries.cure(p);
			case "marks" -> me.doorMarks = 3;
			case "hunt" -> {
				return Nests.hunt(p, war, 2);
			}
			case "discover" -> {
				for (WarMap.Site t : war.map.sites) if (t.distance(p.getX(), p.getZ()) < 2600) {
					me.heard.add(t.id());
					if (t.distance(p.getX(), p.getZ()) < 1600) me.seen.add(t.id());
				}
			}
			case "bigcity" -> {
				if (here != null) Scenes.bigCity(p, here, war.map.height(war.world, here));
			}
			case "down" -> p.damage(Mc.world(p), com.doctornowhere.war.Ballistics.source(Mc.world(p), com.doctornowhere.war.Ballistics.SHELL, null), 100F);
			default -> {
				return 0;
			}
		}
		return 1;
	}
}
