package com.doctornowhere.world;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.dream.DreamWorld;
import com.doctornowhere.entity.ForsakenEntity;
import com.doctornowhere.entity.GuardEntity;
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
 * The war going on around the player. The Forsaken raid whatever village or survivor camp the player is standing in;
 * out in the open the player only hears it, or comes across the two sides fighting.
 */
public final class Factions {
	private record Pending(long at, ServerWorld world, Vec3d pos, String sound, float volume) {}

	private static final Map<UUID, Long> NEXT = new HashMap<>();
	private static final List<Pending> SOUNDS = new ArrayList<>();

	private Factions() {}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Factions::tick);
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
			boolean done = home ? raid(p) > 0 : skirmish(p);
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

	/** @return how many came */
	public static int raid(ServerPlayerEntity p) {
		ServerWorld w = Mc.world(p);
		BlockPos at = ground(w, Mc.pos(p), 30, 46);
		if (at == null) return 0;
		int people = w.getPlayers(o -> o.squaredDistanceTo(p) < 64 * 64).size();
		int n = Math.min(DnConfig.get().factions.maxRaiders, 3 + w.getRandom().nextInt(3) + Math.min(3, people - 1));
		int came = 0;
		for (int i = 0; i < n; i++) {
			BlockPos spot = ground(w, Vec3d.ofBottomCenter(at), 0, 4);
			ForsakenEntity f = spawn(ModEntities.FORSAKEN, w, spot == null ? at : spot);
			if (f == null) continue;
			came++;
			MerchantEntity prey = w.getEntitiesByClass(MerchantEntity.class, f.getBoundingBox().expand(64, 16, 64), e -> e.isAlive()).stream()
					.min(java.util.Comparator.comparingDouble(e -> e.squaredDistanceTo(f))).orElse(null);
			f.setTarget(prey != null ? prey : p);
		}
		Vec3d from = Vec3d.ofBottomCenter(at);
		for (ServerPlayerEntity o : w.getPlayers(o -> o.squaredDistanceTo(from) < 128 * 128)) {
			Net.sound(o, "forsaken_horn", from.add(0, 3, 0), 6F, 1F);
			o.sendMessage(Text.translatable("doctor_nowhere.raid").formatted(Formatting.DARK_RED), true);
		}
		later(w, 50, from.add(0, 2, 0), "forsaken_horn", 6F);
		ServerPlayerEntity first = p;
		w.getServer().execute(() -> Voices.play(first, "forsaken.line" + (1 + w.getRandom().nextInt(6)), from.add(0, 2, 0), 3F));
		return came;
	}

	/** Out in the open: the two sides fighting somewhere off in the distance, close enough to find. */
	public static boolean skirmish(ServerPlayerEntity p) {
		ServerWorld w = Mc.world(p);
		BlockPos at = ground(w, Mc.pos(p), 48, 70);
		if (at == null) return false;
		Vec3d c = Vec3d.ofBottomCenter(at);
		for (int i = 0; i < 3; i++) {
			BlockPos s = ground(w, c.add(5, 0, 0), 0, 3);
			if (s != null) spawn(ModEntities.FORSAKEN, w, s);
		}
		for (int i = 0; i < 2; i++) {
			BlockPos s = ground(w, c.add(-5, 0, 0), 0, 3);
			GuardEntity g = s == null ? null : spawn(ModEntities.GUARD, w, s);
			if (g != null) g.setPersistent();
		}
		gunfire(w, c, 6, 20);
		return true;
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
