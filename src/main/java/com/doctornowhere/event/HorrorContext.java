package com.doctornowhere.event;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.Creature;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.network.Net;
import com.doctornowhere.util.Mc;
import com.doctornowhere.world.HorrorSave;
import net.minecraft.block.BlockState;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.Heightmap;

import java.util.Optional;

/** Everything an event needs, bound to the one player it is happening to. */
public record HorrorContext(HorrorDirector director, ServerPlayerEntity player, HorrorSave.PlayerData data) {
	public ServerWorld world() {
		return Mc.world(player);
	}

	public Random random() {
		return player.getRandom();
	}

	public int stage() {
		return data.stage();
	}

	/**
	 * Who sees and hears this event: the player it is happening to, and with shared scares on, everyone close by in the same
	 * world who is not in safe mode. Their own events are held back a little so nobody gets everything twice.
	 */
	public java.util.List<ServerPlayerEntity> audience() {
		DnConfig.Multiplayer m = DnConfig.get().multiplayer;
		if (!m.sharedScares) return java.util.List.of(player);
		java.util.List<ServerPlayerEntity> all = new java.util.ArrayList<>();
		all.add(player);
		for (ServerPlayerEntity o : world().getPlayers()) {
			if (o != player && o.isAlive() && !o.isSpectator() && o.squaredDistanceTo(player) < m.shareRadius * (double) m.shareRadius && !director.data(o).safe) all.add(o);
		}
		return all;
	}

	public void sound(String id, Vec3d at, double volume) {
		float pitch = 0.92F + random().nextFloat() * 0.16F;
		for (ServerPlayerEntity p : audience()) Net.sound(p, id, at, (float) volume, pitch);
	}

	/** Somewhere behind the player's back, at head height. */
	public Vec3d behind(double distance) {
		return Mc.around(player, 180 + (random().nextDouble() - 0.5) * 70, distance).add(0, 1.4, 0);
	}

	public void effect(String id, int ticks) {
		for (ServerPlayerEntity p : audience()) Net.effect(p, id, ticks);
	}

	public boolean illusion(BlockPos pos, BlockState state, int seconds) {
		boolean mine = director.illusions().show(player, pos, state, seconds * 20);
		if (mine) for (ServerPlayerEntity p : audience()) if (p != player) director.illusions().show(p, pos, state, seconds * 20);
		return mine;
	}

	public void later(int ticks, Runnable r) {
		director.later(player.getUuid(), ticks, r);
	}

	/** Plays spoken lines one after another. @return ticks until the last one ends */
	public int recite(Vec3d at, int start, java.util.List<String> lines) {
		int t = start;
		for (String line : lines) {
			later(Math.max(1, t), () -> {
				for (ServerPlayerEntity p : audience()) com.doctornowhere.entity.Voices.play(p, line, at == null ? player.getEyePos() : at, 1F);
			});
			t += com.doctornowhere.entity.Voices.ticks(line) + (line.startsWith("spell.") ? -1 : 8);
		}
		return t;
	}

	public void say(String text) {
		for (ServerPlayerEntity p : audience()) p.sendMessage(Text.literal(text).formatted(Formatting.GRAY, Formatting.ITALIC));
	}

	public void system(String text) {
		for (ServerPlayerEntity p : audience()) p.sendMessage(Text.literal(text).formatted(Formatting.YELLOW));
	}

	public String pick(String... options) {
		return options[random().nextInt(options.length)];
	}

	/**
	 * Finds a standable, already loaded spot and spawns a creature there.
	 *
	 * @param angle  relative to where the player is looking; 0 is dead ahead
	 * @param shared true if everyone nearby should see it
	 */
	public WatcherEntity spawn(Creature c, double minDist, double maxDist, double angle, double spread, WatcherEntity.Mode mode, int seconds, boolean shared) {
		if (!director.mayAppear(player, c)) return null;
		double min = Math.max(minDist, DnConfig.get().creature(c).minimumDistanceFromPlayer);
		double max = Math.max(maxDist, min + 2);
		// what is really there comes from somewhere: out of sight, and a good way off
		boolean real = shared && DnConfig.get().monsters.realistic && !com.doctornowhere.dream.DreamWorld.isIn(player) && (mode == WatcherEntity.Mode.WATCH || mode == WatcherEntity.Mode.STALK || mode == WatcherEntity.Mode.HUNT);
		if (real && min > 8) for (int i = 0; i < 40; i++) {
			double far = Mc.isOutside(player) ? Math.max(30, min) + random().nextDouble() * 26 : min + random().nextDouble() * (max - min + 8);
			Vec3d at = Mc.around(player, i < 20 ? angle + (random().nextDouble() * 2 - 1) * (spread + 25) : random().nextInt(360), far);
			if (!world().isChunkLoaded((int) Math.floor(at.x) >> 4, (int) Math.floor(at.z) >> 4)) continue;
			if (Mc.isOutside(player)) at = new Vec3d(at.x, world().getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(at.x), (int) Math.floor(at.z)), at.z);
			if (Math.abs(at.y - player.getY()) > 26) continue;
			Optional<Vec3d> spot = Mc.standNear(world(), at, c.height);
			if (spot.isPresent() && !Mc.watched(world(), spot.get().add(0, c.height * 0.7, 0))) return director.spawn(player, c, spot.get(), mode, seconds * 20, true);
		}
		for (int i = 0; i < 28; i++) {
			Vec3d at = Mc.around(player, angle + (random().nextDouble() * 2 - 1) * spread, min + random().nextDouble() * (max - min));
			if (!world().isChunkLoaded((int) Math.floor(at.x) >> 4, (int) Math.floor(at.z) >> 4)) continue;
			if (Mc.isOutside(player)) {
				int top = world().getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(at.x), (int) Math.floor(at.z));
				if (Math.abs(top - player.getY()) > 20 + maxDist * 0.3) continue;
				at = new Vec3d(at.x, top, at.z);
			}
			Optional<Vec3d> spot = Mc.standNear(world(), at, c.height);
			if (spot.isEmpty() || Math.sqrt(player.squaredDistanceTo(spot.get())) < min - 1) continue;
			return director.spawn(player, c, spot.get(), mode, seconds * 20, shared);
		}
		return null;
	}
}
