package com.doctornowhere.world;

import net.minecraft.block.BlockState;
import net.minecraft.network.packet.s2c.play.BlockUpdateS2CPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Block changes that exist only on one player's screen. The real world is never edited, so nothing a player built can be
 * damaged, two players in the same room can see different things, and a crash cannot leave anything behind.
 */
public final class Illusions {
	private record Fake(BlockPos pos, ServerWorld world, int endsAt) {}

	private final Map<UUID, Map<BlockPos, Fake>> active = new HashMap<>();

	public boolean show(ServerPlayerEntity p, BlockPos pos, BlockState fake, int ticks) {
		ServerWorld world = (ServerWorld) p.getEntityWorld();
		Map<BlockPos, Fake> mine = active.computeIfAbsent(p.getUuid(), k -> new HashMap<>());
		if (mine.containsKey(pos) || mine.size() > 400 || !world.isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)) return false;
		mine.put(pos.toImmutable(), new Fake(pos.toImmutable(), world, world.getServer().getTicks() + ticks));
		p.networkHandler.sendPacket(new BlockUpdateS2CPacket(pos, fake));
		return true;
	}

	public void tick(MinecraftServer server) {
		int now = server.getTicks();
		for (Map.Entry<UUID, Map<BlockPos, Fake>> e : active.entrySet()) {
			ServerPlayerEntity p = server.getPlayerManager().getPlayer(e.getKey());
			for (Iterator<Fake> it = e.getValue().values().iterator(); it.hasNext(); ) {
				Fake f = it.next();
				if (now >= f.endsAt) {
					it.remove();
					restore(p, f);
				}
			}
		}
		active.values().removeIf(Map::isEmpty);
	}

	public void clear(ServerPlayerEntity p) {
		Map<BlockPos, Fake> mine = active.remove(p.getUuid());
		if (mine != null) mine.values().forEach(f -> restore(p, f));
	}

	public void forget(UUID player) {
		active.remove(player);
	}

	public int count(UUID player) {
		return active.getOrDefault(player, Map.of()).size();
	}

	private static void restore(ServerPlayerEntity p, Fake f) {
		if (p != null && p.getEntityWorld() == f.world && f.world.isChunkLoaded(f.pos.getX() >> 4, f.pos.getZ() >> 4)) {
			p.networkHandler.sendPacket(new BlockUpdateS2CPacket(f.world, f.pos));
		}
	}
}
