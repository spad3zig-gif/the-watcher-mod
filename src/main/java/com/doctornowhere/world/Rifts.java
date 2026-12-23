package com.doctornowhere.world;

import com.doctornowhere.block.ModBlocks;
import com.doctornowhere.dream.DreamWorld;
import com.doctornowhere.event.HorrorContext;
import com.doctornowhere.network.Net;
import com.doctornowhere.util.Mc;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Tears in the world that only one player can see. Walking into one takes them somewhere else. Nothing real is changed. */
public final class Rifts {
	public static final int SECONDS = 75;

	private record Rift(ServerWorld world, BlockPos pos, int endsAt) {}

	/** Left where somebody died. Anyone else who walks in wakes up next to them. */
	private record Trail(ServerWorld world, BlockPos pos, Direction facing, int endsAt, UUID dreamer) {}

	private final Map<UUID, Trail> trails = new HashMap<>();

	private final Map<UUID, Rift> open = new HashMap<>();

	public BlockPos of(UUID player) {
		Rift r = open.get(player);
		return r == null ? null : r.pos;
	}

	public void clear(UUID player) {
		open.remove(player);
	}

	/** Opens one a little way in front of the player, somewhere they can see and reach. */
	public boolean open(HorrorContext x) {
		ServerPlayerEntity p = x.player();
		if (DreamWorld.isIn(p) || com.doctornowhere.survival.Cult.isIn(p) || open.containsKey(p.getUuid())) return false;
		for (int i = 0; i < 40; i++) {
			Vec3d aim = Mc.around(p, (x.random().nextDouble() - 0.5) * 60, 7 + x.random().nextInt(6));
			var spot = Mc.standNear(x.world(), aim, 2.2F);
			if (spot.isEmpty() || Math.abs(spot.get().y - p.getY()) > 3) continue;
			BlockPos b = BlockPos.ofFloored(spot.get());
			if (!x.world().getBlockState(b).isAir() || !x.world().getBlockState(b.up()).isAir() || !Mc.clearLine(p, Vec3d.ofCenter(b.up()))) continue;
			Vec3d to = p.getEyePos().subtract(Vec3d.ofCenter(b));
			Direction facing = Direction.getFacing(to.x, 0, to.z);
			if (!x.illusion(b, ModBlocks.rift(facing, 0), SECONDS) || !x.illusion(b.up(), ModBlocks.rift(facing, 1), SECONDS)) continue;
			open.put(p.getUuid(), new Rift(x.world(), b, x.world().getServer().getTicks() + SECONDS * 20));
			x.sound("way_out", Vec3d.ofCenter(b.up()), 0.6);
			x.sound("whisper", Vec3d.ofCenter(b.up()), 0.7);
			return true;
		}
		return false;
	}

	/** Opens a way after somebody who has just gone into a death world, for the players who were near them. */
	public void follow(ServerWorld world, BlockPos near, ServerPlayerEntity dreamer) {
		var spot = Mc.standNear(world, Vec3d.ofBottomCenter(near), 2.2F);
		if (spot.isEmpty()) return;
		BlockPos b = BlockPos.ofFloored(spot.get());
		if (!world.getBlockState(b).isAir() || !world.getBlockState(b.up()).isAir()) return;
		trails.put(dreamer.getUuid(), new Trail(world, b, Direction.Type.HORIZONTAL.random(dreamer.getRandom()), world.getServer().getTicks() + SECONDS * 20, dreamer.getUuid()));
		showTrail(trails.get(dreamer.getUuid()), world.getServer().getTicks());
	}

	public boolean hasTrail(UUID dreamer) {
		return trails.containsKey(dreamer);
	}

	private static void showTrail(Trail t, int now) {
		int left = Math.max(1, (t.endsAt - now) / 20);
		for (ServerPlayerEntity o : t.world.getPlayers()) {
			if (o.getUuid().equals(t.dreamer) || o.squaredDistanceTo(Vec3d.ofCenter(t.pos)) > 64 * 64 || com.doctornowhere.event.HorrorDirector.get().data(o).safe) continue;
			var ill = com.doctornowhere.event.HorrorDirector.get().illusions();
			if (ill.show(o, t.pos, ModBlocks.rift(t.facing, 0), left * 20)) {
				ill.show(o, t.pos.up(), ModBlocks.rift(t.facing, 1), left * 20);
				Net.sound(o, "whisper", Vec3d.ofCenter(t.pos.up()), 0.8F, 0.8F);
			}
		}
	}

	private void tickTrails(MinecraftServer s, int now) {
		// Copies throughout: stepping through one moves a player out of the very list being walked.
		for (Trail t : List.copyOf(trails.values())) {
			ServerPlayerEntity dreamer = s.getPlayerManager().getPlayer(t.dreamer);
			if (now >= t.endsAt || dreamer == null || !DreamWorld.isIn(dreamer)) {
				trails.remove(t.dreamer);
				continue;
			}
			if (now % 100 == 0) showTrail(t, now); // also for anyone who has only just come close
			Vec3d c = Vec3d.ofBottomCenter(t.pos);
			Box door = new Box(c.x - 0.6, c.y, c.z - 0.6, c.x + 0.6, c.y + 2, c.z + 0.6);
			for (ServerPlayerEntity o : List.copyOf(t.world.getPlayers())) {
				if (o == dreamer || !o.isAlive() || o.isSpectator() || com.doctornowhere.event.HorrorDirector.get().data(o).safe) continue;
				if (now % 8 == 0 && o.squaredDistanceTo(c) < 48 * 48) t.world.spawnParticles(o, ParticleTypes.REVERSE_PORTAL, true, false, c.x, c.y + 1, c.z, 5, 0.2, 0.7, 0.2, 0.02);
				if (o.getBoundingBox().intersects(door)) DreamWorld.join(o, dreamer, t.world.getRegistryKey().getValue().toString(), c);
			}
		}
	}

	/** Every tick: has anybody stepped in? */
	public void tick(MinecraftServer s) {
		int now = s.getTicks();
		if (!trails.isEmpty()) tickTrails(s, now);
		if (open.isEmpty()) return;
		for (Map.Entry<UUID, Rift> e : List.copyOf(Map.copyOf(open).entrySet())) {
			Rift r = e.getValue();
			if (open.get(e.getKey()) != r) continue; // closed by somebody else going through a moment ago
			ServerPlayerEntity p = s.getPlayerManager().getPlayer(e.getKey());
			if (p == null || now >= r.endsAt || p.getEntityWorld() != r.world || !p.isAlive()) {
				if (p != null && now >= r.endsAt) Net.sound(p, "vanish", Vec3d.ofCenter(r.pos.up()), 0.8F, 0.6F);
				open.remove(e.getKey());
				continue;
			}
			Vec3d c = Vec3d.ofBottomCenter(r.pos);
			if (now % 8 == 0) r.world.spawnParticles(p, ParticleTypes.REVERSE_PORTAL, true, false, c.x, c.y + 1, c.z, 5, 0.2, 0.7, 0.2, 0.02);
			if (now % 60 == 0) Net.sound(p, "dream_hum", c.add(0, 1, 0), 0.5F, 0.7F);
			Box door = new Box(c.x - 0.6, c.y, c.z - 0.6, c.x + 0.6, c.y + 2, c.z + 0.6);
			for (ServerPlayerEntity o : List.copyOf(r.world.getPlayers())) {
				if (o != p && o.isAlive() && !o.isSpectator() && o.getBoundingBox().intersects(door) && com.doctornowhere.config.DnConfig.get().multiplayer.sharedScares) DreamWorld.enterRift(o, r.world.getRegistryKey().getValue().toString(), c);
			}
			if (p.getBoundingBox().intersects(door)) {
				open.remove(e.getKey());
				DreamWorld.enterRift(p, r.world.getRegistryKey().getValue().toString(), c);
			}
		}
	}
}
