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

	public void sound(String id, Vec3d at, double volume) {
		Net.sound(player, id, at, (float) volume, 0.92F + random().nextFloat() * 0.16F);
	}

	/** Somewhere behind the player's back, at head height. */
	public Vec3d behind(double distance) {
		return Mc.around(player, 180 + (random().nextDouble() - 0.5) * 70, distance).add(0, 1.4, 0);
	}

	public void effect(String id, int ticks) {
		Net.effect(player, id, ticks);
	}

	public boolean illusion(BlockPos pos, BlockState state, int seconds) {
		return director.illusions().show(player, pos, state, seconds * 20);
	}

	public void later(int ticks, Runnable r) {
		director.later(player.getUuid(), ticks, r);
	}

	/** Plays spoken lines one after another. @return ticks until the last one ends */
	public int recite(Vec3d at, int start, java.util.List<String> lines) {
		int t = start;
		for (String line : lines) {
			later(Math.max(1, t), () -> com.doctornowhere.entity.Voices.play(player, line, at == null ? player.getEyePos() : at, 1F));
			t += com.doctornowhere.entity.Voices.ticks(line) + (line.startsWith("spell.") ? -1 : 8);
		}
		return t;
	}

	public void say(String text) {
		player.sendMessage(Text.literal(text).formatted(Formatting.GRAY, Formatting.ITALIC));
	}

	public void system(String text) {
		player.sendMessage(Text.literal(text).formatted(Formatting.YELLOW));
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
