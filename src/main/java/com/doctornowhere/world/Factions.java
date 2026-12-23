package com.doctornowhere.world;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.dream.DreamWorld;
import com.doctornowhere.entity.CollectorEntity;
import com.doctornowhere.entity.ForsakenEntity;
import com.doctornowhere.entity.ModEntities;
import com.doctornowhere.entity.SurvivorEntity;
import com.doctornowhere.entity.Voices;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.network.Net;
import com.doctornowhere.util.Mc;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.MerchantEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The war going on around the player: survivors, Forsaken and Collectors. The last two raid whatever village or survivor camp
 * the player is standing in; out in the open the player hears it, comes across a fight, or is hunted by a Collector patrol.
 */
public final class Factions {
	private record Pending(long at, ServerWorld world, Vec3d pos, String sound, float volume) {}

	private static final Map<UUID, Long> NEXT = new HashMap<>();
	private static final List<Pending> SOUNDS = new ArrayList<>();

	private Factions() {}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> com.doctornowhere.util.Guard.run("faction war", () -> tick(server)));
	}

	private static void tick(MinecraftServer server) {
		long now = server.getTicks();
		if (!SOUNDS.isEmpty()) {
			SOUNDS.removeIf(s -> {
				if (s.at > now) return false;
				for (ServerPlayerEntity o : s.world.getPlayers()) if (Mc.pos(o).squaredDistanceTo(s.pos) < 160 * 160) Net.sound(o, s.sound, s.pos, s.volume, 0.9F + o.getRandom().nextFloat() * 0.2F);
				return true;
			});
		}
		if (now % 20 != 0) return;
		DnConfig.Factions cfg = DnConfig.get().factions;
		if (!cfg.enabled) return;
		for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
			if (p.isSpectator() || p.isCreative() || DreamWorld.isIn(p) || HorrorDirector.get().data(p).safe) continue;
			ServerWorld w = Mc.world(p);
			if (w.getRegistryKey() != World.OVERWORLD) continue;
			long next = NEXT.computeIfAbsent(p.getUuid(), k -> now + 20L * 60 * 4);
			if (now < next) continue;
			boolean home = inVillage(p);
			double chance = home ? (cfg.raids ? 1 / 150.0 : 0) : (cfg.skirmishes ? 1 / 700.0 : 0);
			if (w.isNight()) chance *= 2;
			if (p.getRandom().nextDouble() >= chance) continue;
			boolean hunted = cfg.collectors && HorrorDirector.get().data(p).corruption > 20 && p.getRandom().nextInt(4) == 0;
			boolean done = home ? attack(p) > 0 : hunted ? patrol(p) > 0 : skirmish(p);
			if (done) NEXT.put(p.getUuid(), now + 20L * 60 * Math.max(1, cfg.minutesBetweenRaids));
		}
	}

	/** A village with people in it, or a survivor camp. */
	public static boolean inVillage(ServerPlayerEntity p) {
		ServerWorld w = Mc.world(p);
		return !w.getEntitiesByClass(MerchantEntity.class, p.getBoundingBox().expand(40, 16, 40), e -> e.isAlive()).isEmpty() && (w.isNearOccupiedPointOfInterest(p.getBlockPos())
				|| !w.getEntitiesByClass(SurvivorEntity.class, p.getBoundingBox().expand(40, 16, 40), e -> true).isEmpty());
	}

	private static BlockPos ground(ServerWorld w, Vec3d around, double min, double max) {
		var r = w.getRandom();
		for (int i = 0; i < 24; i++) {
			double a = r.nextDouble() * Math.PI * 2, d = min + r.nextDouble() * (max - min);
			int x = (int) Math.floor(around.x + Math.cos(a) * d), z = (int) Math.floor(around.z + Math.sin(a) * d);
			if (!w.getChunkManager().isChunkLoaded(x >> 4, z >> 4)) continue;
			BlockPos at = new BlockPos(x, w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z), z);
			if (!w.getFluidState(at.down()).isEmpty() || !w.getBlockState(at.down()).isSolidBlock(w, at.down())) continue;
			if (!w.getBlockState(at).getCollisionShape(w, at).isEmpty() || !w.getBlockState(at.up()).getCollisionShape(w, at.up()).isEmpty()) continue;
			return at;
		}
		return null;
	}

	private static <T extends MobEntity> T spawn(EntityType<T> type, ServerWorld w, BlockPos at) {
		T e = type.create(w, SpawnReason.EVENT);
		if (e == null) return null;
		e.refreshPositionAndAngles(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, w.getRandom().nextFloat() * 360F, 0);
		e.initialize(w, w.getLocalDifficulty(at), SpawnReason.EVENT, null);
		w.spawnEntity(e);
		return e;
	}

	public enum Side { FORSAKEN, COLLECTORS }

	private static int crowd(ServerWorld w, Vec3d at) {
		return w.getEntitiesByClass(net.minecraft.entity.mob.ZombieEntity.class, new net.minecraft.util.math.Box(at.x - 80, at.y - 40, at.z - 80, at.x + 80, at.y + 40, at.z + 80), e -> e instanceof ForsakenEntity || e instanceof CollectorEntity).size();
	}

	private static MobEntity one(Side side, ServerWorld w, BlockPos at) {
		return side == Side.COLLECTORS ? spawn(ModEntities.COLLECTOR, w, at) : spawn(ModEntities.FORSAKEN, w, at);
	}

	/** Either side may come; both do, now and then, and then they fight each other over you. */
	private static int attack(ServerPlayerEntity p) {
		boolean collectors = DnConfig.get().factions.collectors;
		int r = p.getRandom().nextInt(10);
		if (collectors && r == 0) return raid(p, Side.FORSAKEN) + raid(p, Side.COLLECTORS);
		return raid(p, collectors && r < 5 ? Side.COLLECTORS : Side.FORSAKEN);
	}

	/** @return how many came */
	public static int raid(ServerPlayerEntity p, Side side) {
		ServerWorld w = Mc.world(p);
		if (crowd(w, Mc.pos(p)) > 14) return 0; // enough of them about already
		BlockPos at = ground(w, Mc.pos(p), 30, 46);
		if (at == null) return 0;
		int people = w.getPlayers(o -> o.squaredDistanceTo(p) < 64 * 64).size();
		int n = side == Side.COLLECTORS ? 2 + w.getRandom().nextInt(2) + Math.min(3, people - 1) : 3 + w.getRandom().nextInt(3) + Math.min(3, people - 1);
		n = Math.min(DnConfig.get().performance.lowEnd ? Math.min(4, DnConfig.get().factions.maxRaiders) : DnConfig.get().factions.maxRaiders, n);
		int came = 0;
		for (int i = 0; i < n; i++) {
			BlockPos spot = ground(w, Vec3d.ofBottomCenter(at), 0, 4);
			MobEntity f = one(side, w, spot == null ? at : spot);
			if (f == null) continue;
			came++;
			MerchantEntity prey = w.getEntitiesByClass(MerchantEntity.class, f.getBoundingBox().expand(64, 16, 64), e -> e.isAlive() && !e.getCommandTags().contains(CollectorEntity.CAPTIVE)).stream()
					.min(java.util.Comparator.comparingDouble(e -> e.squaredDistanceTo(f))).orElse(null);
			if (prey != null) f.setTarget(prey);
			else if (!p.isCreative()) f.setTarget(p);
		}
		Vec3d from = Vec3d.ofBottomCenter(at);
		String call = side == Side.COLLECTORS ? "collector_siren" : "forsaken_horn";
		for (ServerPlayerEntity o : w.getPlayers(o -> o.squaredDistanceTo(from) < 128 * 128)) {
			Net.sound(o, call, from.add(0, 3, 0), 6F, 1F);
			o.sendMessage(Text.translatable(side == Side.COLLECTORS ? "doctor_nowhere.raid_collectors" : "doctor_nowhere.raid").formatted(Formatting.DARK_RED), true);
		}
		later(w, 50, from.add(0, 2, 0), call, 6F);
		String line = side == Side.COLLECTORS ? "collector.notice" + (1 + w.getRandom().nextInt(4)) : "forsaken.line" + (1 + w.getRandom().nextInt(6));
		w.getServer().execute(() -> {
			for (ServerPlayerEntity o : w.getPlayers(o -> o.squaredDistanceTo(from) < 96 * 96)) Voices.play(o, line, from.add(0, 2, 0), 3F);
		});
		return came;
	}

	/** Out in the open: two or three sides fighting somewhere off in the distance, close enough to find. */
	public static boolean skirmish(ServerPlayerEntity p) {
		ServerWorld w = Mc.world(p);
		if (crowd(w, Mc.pos(p)) > 14) return false;
		BlockPos at = ground(w, Mc.pos(p), 48, 70);
		if (at == null) return false;
		Vec3d c = Vec3d.ofBottomCenter(at);
		var r = w.getRandom();
		boolean collectors = DnConfig.get().factions.collectors && r.nextInt(3) != 0;
		boolean survivors = !collectors || r.nextBoolean();
		boolean forsaken = !collectors || !survivors || r.nextInt(3) == 0;
		int made = 0;
		if (forsaken) for (int i = 0; i < 3; i++) if (squad(ModEntities.FORSAKEN, w, c.add(6, 0, 0))) made++;
		if (collectors) for (int i = 0; i < 2; i++) if (squad(ModEntities.COLLECTOR, w, c.add(-3, 0, 6))) made++;
		if (survivors) for (int i = 0; i < 2; i++) if (squad(ModEntities.GUARD, w, c.add(-6, 0, -4))) made++;
		gunfire(w, c, 6, 20);
		return made > 0;
	}

	private static boolean squad(EntityType<? extends MobEntity> type, ServerWorld w, Vec3d around) {
		BlockPos s = ground(w, around, 0, 3);
		return s != null && spawn(type, w, s) != null;
	}

	/** Collectors who have been told where you are. They come for you, on foot, from some way off. */
	public static int patrol(ServerPlayerEntity p) {
		ServerWorld w = Mc.world(p);
		if (crowd(w, Mc.pos(p)) > 14) return 0;
		BlockPos at = ground(w, Mc.pos(p), 40, 56);
		if (at == null) return 0;
		int came = 0;
		for (int i = 0, n = 2 + w.getRandom().nextInt(2); i < n; i++) {
			BlockPos s = ground(w, Vec3d.ofBottomCenter(at), 0, 4);
			CollectorEntity e = spawn(ModEntities.COLLECTOR, w, s == null ? at : s);
			if (e == null) continue;
			came++;
			if (!p.isCreative()) e.setTarget(p);
		}
		Vec3d from = Vec3d.ofBottomCenter(at).add(0, 2, 0);
		Voices.play(p, "collector.notice" + (1 + w.getRandom().nextInt(4)), from, 4F);
		return came;
	}

	/** One or two of them on their rounds in the Intake, out of sight round a corner. */
	public static int guards(ServerPlayerEntity p) {
		ServerWorld w = Mc.world(p);
		if (crowd(w, Mc.pos(p)) >= 3) return 0;
		int came = 0, n = 1 + w.getRandom().nextInt(2);
		for (int i = 0; i < 60 && came < n; i++) {
			var at = Mc.standNear(w, Mc.around(p, w.getRandom().nextDouble() * 360, 14 + w.getRandom().nextInt(14)), 2F);
			if (at.isEmpty() || Math.abs(at.get().y - p.getY()) > 2 || Mc.clearLine(p, at.get().add(0, 1.5, 0))) continue;
			if (spawn(ModEntities.COLLECTOR, w, BlockPos.ofFloored(at.get())) != null) came++;
		}
		return came;
	}

	/** Shots heard from somewhere else. */
	public static void gunfire(ServerWorld w, Vec3d at, int shots, int start) {
		var r = w.getRandom();
		int t = start;
		for (int i = 0; i < shots; i++) {
			t += 6 + r.nextInt(30);
			later(w, t, at.add(r.nextDouble() * 6 - 3, 1.5, r.nextDouble() * 6 - 3), r.nextInt(3) == 0 ? "gun_shotgun" : r.nextBoolean() ? "gun_rifle" : "gun_pistol", 7F);
		}
	}

	public static void later(ServerWorld w, int ticks, Vec3d at, String sound, float volume) {
		SOUNDS.add(new Pending(w.getServer().getTicks() + ticks, w, at, sound, volume));
	}

	public static void forget(ServerPlayerEntity p) {
		NEXT.remove(p.getUuid());
	}
}
