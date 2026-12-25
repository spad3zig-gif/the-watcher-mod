package com.doctornowhere.dream;

import com.doctornowhere.DoctorNowhereMod;
import com.doctornowhere.block.ModBlocks;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.Creature;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.event.HorrorContext;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.util.Mc;
import com.doctornowhere.world.HorrorSave;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.TeleportTarget;
import net.minecraft.world.World;

import java.util.List;
import java.util.UUID;

/** Where you go when you die. You cannot die there: you only start again somewhere else, until you find the door. */
public final class DreamWorld {
	public static final RegistryKey<World> KEY = RegistryKey.of(RegistryKeys.WORLD, DoctorNowhereMod.id("dream"));
	/** The other one: never the same twice. */
	public static final RegistryKey<World> ELSEWHERE = RegistryKey.of(RegistryKeys.WORLD, DoctorNowhereMod.id("elsewhere"));

	/** Where the Collectors take you. */
	public static final RegistryKey<World> INTAKE = RegistryKey.of(RegistryKeys.WORLD, DoctorNowhereMod.id("intake"));

	private DreamWorld() {}

	public static void register() {
		Registry.register(Registries.CHUNK_GENERATOR, DoctorNowhereMod.id("dream"), DreamChunkGenerator.CODEC);
		Registry.register(Registries.CHUNK_GENERATOR, DoctorNowhereMod.id("elsewhere"), ElsewhereChunkGenerator.CODEC);
		Registry.register(Registries.CHUNK_GENERATOR, DoctorNowhereMod.id("intake"), IntakeChunkGenerator.CODEC);
		ServerPlayerEvents.AFTER_RESPAWN.register((old, player, alive) -> {
			if (alive || isIn(player)) return;
			UUID id = player.getUuid();
			Death where = DEATHS.remove(id);
			HorrorDirector.get().later(id, 2, () -> {
				ServerPlayerEntity p = Mc.world(player).getServer().getPlayerManager().getPlayer(id);
				if (p == null || !p.isAlive() || p.isSpectator() || !shouldDream(p) || !enter(p, where != null && where.collected && DnConfig.get().dream.intake ? INTAKE : null, null, null)) return;
				// Friends who were close can go after them, for a little while.
				if (where != null && DnConfig.get().multiplayer.followIntoDream) {
					ServerWorld w = p.getEntityWorld().getServer().getWorld(where.world);
					if (w != null && w.getPlayers().stream().anyMatch(o -> o != p && o.squaredDistanceTo(Vec3d.ofCenter(where.pos)) < 64 * 64)) HorrorDirector.get().rifts().follow(w, where.pos, p);
				}
			});
		});
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
			if (!(entity instanceof ServerPlayerEntity p) || !isIn(p)) return true;
			startOver(p);
			return false;
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayerEntity p && !isIn(p)) DEATHS.put(p.getUuid(), new Death(p.getEntityWorld().getRegistryKey(), p.getBlockPos(), source.getAttacker() instanceof com.doctornowhere.entity.CollectorEntity));
			if (entity instanceof ServerPlayerEntity p) leaveRemains(p);
		});
	}

	private record Death(RegistryKey<World> world, BlockPos pos, boolean collected) {}

	private static final java.util.Map<UUID, Death> DEATHS = new java.util.HashMap<>();

	/** Goes after a friend into the place they woke up in, and comes out wherever the way in was. */
	public static void join(ServerPlayerEntity p, ServerPlayerEntity dreamer, String returnDimension, Vec3d returnTo) {
		if (isIn(p) || !isIn(dreamer)) return;
		ServerWorld there = Mc.world(dreamer);
		HorrorDirector director = HorrorDirector.get();
		director.stop(p);
		HorrorSave.PlayerData d = director.data(p);
		d.dreamSeconds = 0;
		d.dreamLoops = 0;
		d.dreams++;
		d.returnDimension = returnDimension;
		d.returnX = returnTo.x;
		d.returnY = returnTo.y;
		d.returnZ = returnTo.z;
		Vec3d at = Mc.pos(dreamer);
		for (int i = 0; i < 30; i++) {
			var s = Mc.standNear(there, Mc.pos(dreamer).add(p.getRandom().nextInt(13) - 6, 0, p.getRandom().nextInt(13) - 6), 2F);
			if (s.isPresent() && s.get().distanceTo(Mc.pos(dreamer)) > 2) {
				at = s.get();
				break;
			}
		}
		p.teleportTo(new TeleportTarget(there, at, Vec3d.ZERO, p.getYaw(), 0F, TeleportTarget.NO_OP));
		HorrorContext c = new HorrorContext(director, p, d);
		c.effect("wake", 60);
		c.recite(null, 40, List.of("dream.enter2"));
		dreamer.sendMessage(net.minecraft.text.Text.literal(d.name + " came after you.").formatted(net.minecraft.util.Formatting.GRAY, net.minecraft.util.Formatting.ITALIC));
	}

	public static boolean isIn(ServerPlayerEntity p) {
		var k = p.getEntityWorld().getRegistryKey();
		return k.equals(KEY) || k.equals(ELSEWHERE) || k.equals(INTAKE);
	}

	public static boolean isElsewhere(ServerPlayerEntity p) {
		return p.getEntityWorld().getRegistryKey().equals(ELSEWHERE);
	}

	public static boolean isIntake(ServerPlayerEntity p) {
		return p.getEntityWorld().getRegistryKey().equals(INTAKE);
	}

	/** The nearest way out of whichever of the three this player is in. */
	public static BlockPos exit(ServerPlayerEntity p) {
		int x = p.getBlockX(), z = p.getBlockZ();
		return isIntake(p) ? IntakeLayout.nearestExit(x, z) : isElsewhere(p) ? ElsewhereLayout.nearestExit(x, z) : DreamLayout.nearestExit(x, z);
	}

	/** Which of the three it is this time. */
	private static RegistryKey<World> any(ServerPlayerEntity p) {
		List<RegistryKey<World>> all = new java.util.ArrayList<>(List.of(KEY));
		if (DnConfig.get().dream.elsewhere) all.add(ELSEWHERE);
		if (DnConfig.get().dream.intake) all.add(INTAKE);
		return all.get(p.getRandom().nextInt(all.size()));
	}

	private static boolean shouldDream(ServerPlayerEntity p) {
		DnConfig.Dream cfg = DnConfig.get().dream;
		return cfg.enabled && !HorrorDirector.get().data(p).safe && p.getRandom().nextDouble() < cfg.chance;
	}

	public static boolean enter(ServerPlayerEntity p) {
		return enter(p, null, null, null);
	}

	/**
	 * @param which      KEY, ELSEWHERE, or null to let chance decide
	 * @param returnTo   where to put them back afterwards, instead of their spawn point; null after a death
	 */
	public static boolean enter(ServerPlayerEntity p, RegistryKey<World> which, String returnDimension, Vec3d returnTo) {
		return enter(p, which, returnDimension, returnTo, null);
	}

	/** Rifts open onto the houses on the hills and the other dreamcore places, never the flesh. */
	public static boolean enterRift(ServerPlayerEntity p, String returnDimension, Vec3d returnTo) {
		if (DnConfig.get().dream.intake && p.getRandom().nextInt(9) == 0) return enter(p, INTAKE, returnDimension, returnTo); // now and then, somewhere nobody meant to leave open
		ElsewhereLayout.Theme[] good = {ElsewhereLayout.Theme.HOUSES, ElsewhereLayout.Theme.HOUSES, ElsewhereLayout.Theme.HOUSES, ElsewhereLayout.Theme.FIELD, ElsewhereLayout.Theme.POOLS,
				ElsewhereLayout.Theme.PLAYGROUND, ElsewhereLayout.Theme.MALL, ElsewhereLayout.Theme.CLOUDS};
		return enter(p, ELSEWHERE, returnDimension, returnTo, good[p.getRandom().nextInt(good.length)]);
	}

	public static boolean enter(ServerPlayerEntity p, RegistryKey<World> which, String returnDimension, Vec3d returnTo, ElsewhereLayout.Theme theme) {
		if (which == null) which = any(p);
		ServerWorld dream = Mc.world(p).getServer().getWorld(which);
		if (dream == null) {
			DoctorNowhereMod.LOGGER.error("The dream dimension {} is missing, so {} was left where they were", which.getValue(), p.getGameProfile().name());
			return false;
		}
		HorrorDirector director = HorrorDirector.get();
		director.stop(p);
		HorrorSave.PlayerData d = director.data(p);
		d.dreamSeconds = 0;
		d.dreamLoops = 0;
		d.dreams++;
		d.returnDimension = returnTo == null ? null : returnDimension;
		if (returnTo != null) {
			d.returnX = returnTo.x;
			d.returnY = returnTo.y;
			d.returnZ = returnTo.z;
		}
		if (which == INTAKE) placeIntake(p, dream, null);
		else if (which == ELSEWHERE) placeElsewhere(p, dream, theme);
		else place(p, dream, null);
		HorrorContext c = new HorrorContext(director, p, d);
		c.effect("wake", 70);
		c.recite(null, 50, List.of(which == INTAKE ? "intake.enter" + (1 + p.getRandom().nextInt(2)) : "dream.enter" + (1 + Math.min(2, d.dreams - 1) % 2)));
		return true;
	}

	/** @param zone null for anywhere that is not the worst part */
	public static void place(ServerPlayerEntity p, ServerWorld dream, DreamLayout.Zone zone) {
		boolean gore = DnConfig.get().environment.bloodLikeEffects;
		int x = 9, z = 9;
		for (int i = 0; i < 4000; i++) {
			int tx = p.getRandom().nextInt(DreamLayout.PERIOD), tz = p.getRandom().nextInt(DreamLayout.PERIOD);
			DreamLayout.Zone here = DreamLayout.zone(tx, tz, gore);
			if ((zone == null ? here == DreamLayout.Zone.FLESH : here != zone) || !DreamLayout.standable(tx, tz, gore)) continue;
			BlockPos exit = DreamLayout.nearestExit(tx, tz);
			if (zone == null && exit.getSquaredDistance(tx, DreamLayout.FLOOR + 1, tz) < 45 * 45) continue;
			x = tx;
			z = tz;
			break;
		}
		p.teleportTo(new TeleportTarget(dream, new Vec3d(x + 0.5, DreamLayout.FLOOR + 1, z + 0.5), Vec3d.ZERO, DreamLayout.openView(x, z, gore) * 90F, 0F, TeleportTarget.NO_OP));
	}

	/** Somewhere new every time, far from the last. @param theme null for any */
	public static void placeElsewhere(ServerPlayerEntity p, ServerWorld world, ElsewhereLayout.Theme theme) {
		int x = 9, z = 9;
		int bx = 0, bz = 0;
		for (int i = 0; i < 6000; i++) {
			if (i % 300 == 0) {
				bx = (p.getRandom().nextInt(6000) - 3000) * 2 * ElsewhereLayout.REGION;
				bz = (p.getRandom().nextInt(6000) - 3000) * 2 * ElsewhereLayout.REGION;
			}
			int tx = bx + p.getRandom().nextInt(2 * ElsewhereLayout.REGION), tz = bz + p.getRandom().nextInt(2 * ElsewhereLayout.REGION);
			if (theme != null && ElsewhereLayout.theme(tx, tz) != theme || !ElsewhereLayout.standable(tx, tz)) continue;
			double far = Math.sqrt(ElsewhereLayout.nearestExit(tx, tz).getSquaredDistance(tx, ElsewhereLayout.FLOOR + 1, tz));
			if (theme == null && (far < 40 || far > 110) || far < 14) continue;
			x = tx;
			z = tz;
			break;
		}
		p.teleportTo(new TeleportTarget(world, new Vec3d(x + 0.5, ElsewhereLayout.FLOOR + 1, z + 0.5), Vec3d.ZERO, p.getRandom().nextInt(4) * 90F, 0F, TeleportTarget.NO_OP));
	}

	/** Somewhere new in the Intake. @param wing null for any */
	public static void placeIntake(ServerPlayerEntity p, ServerWorld world, IntakeLayout.Wing wing) {
		int x = 1, z = 1, bx = 0, bz = 0;
		for (int i = 0; i < 6000; i++) {
			if (i % 200 == 0) {
				bx = (p.getRandom().nextInt(8000) - 4000) * IntakeLayout.REGION;
				bz = (p.getRandom().nextInt(8000) - 4000) * IntakeLayout.REGION;
			}
			int tx = bx + p.getRandom().nextInt(IntakeLayout.REGION), tz = bz + p.getRandom().nextInt(IntakeLayout.REGION);
			if (wing != null && IntakeLayout.wing(tx, tz) != wing || !IntakeLayout.standable(tx, tz)) continue;
			double far = Math.sqrt(IntakeLayout.nearestExit(tx, tz).getSquaredDistance(tx, IntakeLayout.FLOOR + 1, tz));
			if (far < 22) continue;
			// most people come round in a cell
			if (wing == null && i < 3000 && IntakeLayout.room(tx, tz) != IntakeLayout.Room.CELLS) continue;
			x = tx;
			z = tz;
			break;
		}
		p.teleportTo(new TeleportTarget(world, new Vec3d(x + 0.5, IntakeLayout.FLOOR + 1, z + 0.5), Vec3d.ZERO, p.getRandom().nextInt(4) * 90F, 0F, TeleportTarget.NO_OP));
	}

	/** Dying in the dream only moves you. */
	static void startOver(ServerPlayerEntity p) {
		heal(p);
		HorrorDirector director = HorrorDirector.get();
		HorrorSave.PlayerData d = director.data(p);
		d.dreamLoops++;
		UUID id = p.getUuid();
		director.stop(p);
		// Moving somebody in the middle of being hurt is asking for trouble, so wait a tick.
		director.later(id, 1, () -> {
			if (p.isRemoved() || !isIn(p)) return;
			if (isIntake(p)) placeIntake(p, Mc.world(p), null);
			else if (isElsewhere(p)) placeElsewhere(p, Mc.world(p), null);
			else place(p, Mc.world(p), null);
			HorrorContext c = new HorrorContext(director, p, d);
			c.effect("wake", 60);
			c.effect("blood", 120);
			c.sound("sting", p.getEyePos(), 1);
			c.recite(null, 30, List.of("dream.loop" + (1 + (d.dreamLoops - 1) % 3)));
		});
	}

	public static void reachedExit(ServerPlayerEntity p) {
		if (!isIn(p)) return;
		HorrorDirector director = HorrorDirector.get();
		HorrorSave.PlayerData d = director.data(p);
		if (d.dreamSeconds < 0) return; // already on the way out
		d.dreamSeconds = -1;
		director.later(p.getUuid(), 1, () -> wake(p, "dream.wake1"));
	}

	public static void wake(ServerPlayerEntity p, String line) {
		if (p.isRemoved() || !isIn(p)) return;
		com.doctornowhere.story.Story.did(p, "halls");
		HorrorDirector director = HorrorDirector.get();
		director.stop(p);
		heal(p);
		HorrorSave.PlayerData d = director.data(p);
		ServerWorld back = d.returnDimension == null ? null : Mc.world(p).getServer().getWorld(RegistryKey.of(RegistryKeys.WORLD, net.minecraft.util.Identifier.of(d.returnDimension)));
		d.returnDimension = null;
		if (back != null) p.teleportTo(new TeleportTarget(back, new Vec3d(d.returnX, d.returnY, d.returnZ), Vec3d.ZERO, p.getYaw(), 0F, TeleportTarget.NO_OP));
		else p.teleportTo(p.getRespawnTarget(true, TeleportTarget.NO_OP));
		d.dreamSeconds = 0;
		d.nextEventSeconds = -1; // a quiet stretch afterwards
		HorrorContext c = new HorrorContext(director, p, d);
		c.effect("wake", 60);
		if (line != null) c.recite(null, 30, List.of(line));
	}

	private static void heal(ServerPlayerEntity p) {
		p.setHealth(p.getMaxHealth());
		p.extinguish();
		p.clearStatusEffects();
		p.getHungerManager().setFoodLevel(Math.max(12, p.getHungerManager().getFoodLevel()));
		p.fallDistance = 0;
	}

	/** Once a second for everybody inside. */
	public static void second(ServerPlayerEntity p, HorrorSave.PlayerData d) {
		DnConfig cfg = DnConfig.get();
		if (!cfg.dream.enabled || d.safe) {
			wake(p, null);
			return;
		}
		if (d.dreamSeconds < 0) d.dreamSeconds = 0;
		int t = ++d.dreamSeconds;
		if (t >= cfg.dream.maximumMinutes * 60) {
			wake(p, "dream.wake2");
			return;
		}
		HorrorDirector director = HorrorDirector.get();
		HorrorContext c = new HorrorContext(director, p, d);
		// Something hums where the way out is. It is the only honest thing in here.
		if (t % 9 == 0) {
			BlockPos exit = exit(p);
			Vec3d to = Vec3d.ofCenter(exit).subtract(p.getEyePos());
			double far = to.length();
			c.sound("way_out", p.getEyePos().add(to.normalize().multiply(Math.min(far, 9))), Math.max(0.25, 1.1 - far / 110));
		}
		if (t % 6 == 0) c.sound("dream_hum", p.getEyePos(), 0.5);
		if (t % 47 == 30) c.recite(c.behind(12), 1, List.of((isIntake(p) ? "intake.idle" : "dream.idle") + (1 + p.getRandom().nextInt(3))));
		if (t % 38 == 20) lampsDie(c);
		int every = Math.max(28, 62 - d.dreamLoops * 6);
		if (cfg.dream.creatures && t > 25 && t % every == 0 && !Friend.with(p)) visit(c);
		Friend.second(p, director, t);
	}

	private static void lampsDie(HorrorContext c) {
		int n = 0;
		for (BlockPos b : Mc.find(c.player(), 13, 7, s -> s.isOf(ModBlocks.LAMP) || s.isOf(net.minecraft.block.Blocks.LANTERN))) {
			if (n++ > 60) break;
			int delay = 1 + n;
			boolean lamp = c.world().getBlockState(b).isOf(ModBlocks.LAMP);
			c.later(delay, () -> c.illusion(b, (lamp ? ModBlocks.LAMP_OFF : net.minecraft.block.Blocks.AIR).getDefaultState(), 9));
		}
		if (n > 0) c.sound("creak", c.behind(6), 0.6);
	}

	/** Whatever belongs in this part of the dream. */
	private static void visit(HorrorContext c) {
		ServerPlayerEntity p = c.player();
		for (WatcherEntity w : c.director().watchers()) if (w.getEntityWorld() == p.getEntityWorld() && w.squaredDistanceTo(p) < 60 * 60) return;
		if (isIntake(p) && DnConfig.get().factions.collectors && c.random().nextInt(5) < 2) {
			com.doctornowhere.world.Factions.guards(p);
			return;
		}
		Creature k = isIntake(p) ? switch (IntakeLayout.wing(p.getBlockX(), p.getBlockZ())) {
			case WHITE -> c.random().nextBoolean() ? Creature.THE_STITCHER : Creature.THE_TENANT;
			case ALARM -> c.random().nextBoolean() ? Creature.THE_STITCHER : Creature.THE_MAW;
			case DARK -> c.random().nextBoolean() ? Creature.THE_MOURNER : Creature.THE_TENANT;
			case ROTTEN -> c.random().nextBoolean() ? Creature.THE_MOURNER : Creature.HOLLOW_SWARM;
		} : isElsewhere(p) ? switch (ElsewhereLayout.theme(p.getBlockX(), p.getBlockZ())) {
			case FIELD -> c.random().nextBoolean() ? Creature.PALE_WITNESS : Creature.SKYBOUND;
			case HOUSES -> c.random().nextBoolean() ? Creature.THE_TENANT : Creature.THE_REMNANT;
			case POOLS -> c.random().nextBoolean() ? Creature.THE_REMNANT : Creature.PALE_WITNESS;
			case MALL -> c.random().nextBoolean() ? Creature.THE_TENANT : Creature.THE_CHOIR;
			case PLAYGROUND -> c.random().nextBoolean() ? Creature.THE_REMNANT : Creature.THE_TENANT;
			case WARD -> c.random().nextBoolean() ? Creature.THE_STITCHER : Creature.THE_MAW;
			case CLOUDS -> c.random().nextBoolean() ? Creature.DAYSTAR : Creature.PALE_WITNESS;
			case TRUNKS -> c.random().nextBoolean() ? Creature.SKYBOUND : Creature.PALE_WITNESS;
			case CHAPEL -> c.random().nextBoolean() ? Creature.THE_CHOIR : Creature.THE_MOURNER;
		} : switch (DreamLayout.zone(p.getBlockX(), p.getBlockZ(), true)) {
			case HALLS -> c.random().nextInt(3) == 0 ? Creature.THE_REMNANT : c.random().nextBoolean() ? Creature.THE_TENANT : Creature.PALE_WITNESS;
			case POOLS -> c.random().nextBoolean() ? Creature.PALE_WITNESS : Creature.THE_REMNANT;
			case LAWN -> Creature.SKYBOUND;
			case PLAYROOM -> Creature.THE_TENANT;
			case FLESH -> c.random().nextBoolean() ? Creature.THE_MAW : Creature.THE_CHOIR;
		};
		c.spawn(k, k == Creature.SKYBOUND ? 26 : 10, k == Creature.SKYBOUND ? 38 : 24, 0, 180, k == Creature.PALE_WITNESS ? WatcherEntity.Mode.STALK : WatcherEntity.Mode.WATCH, 45, true);
	}

	/** Whoever is nearby sees what is left. Like every other mark in the ordinary world, it is not really there. */
	private static void leaveRemains(ServerPlayerEntity dead) {
		if (!DnConfig.get().environment.bloodLikeEffects) return;
		HorrorDirector director = HorrorDirector.get();
		for (ServerPlayerEntity p : Mc.world(dead).getPlayers()) {
			if (p == dead || p.squaredDistanceTo(dead) > 64 * 64 || director.data(p).safe) continue;
			com.doctornowhere.event.Gore.scene(new HorrorContext(director, p, director.data(p)), dead.getBlockPos(), 120);
		}
	}
}
