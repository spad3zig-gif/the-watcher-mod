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
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/** Tears in the world that only one player can see. Walking into one takes them somewhere else. Nothing real is changed. */
public final class Rifts {
	public static final int SECONDS = 75;

	private record Rift(ServerWorld world, BlockPos pos, int endsAt) {}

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
		if (DreamWorld.isIn(p) || open.containsKey(p.getUuid())) return false;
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

	/** Every tick: has anybody stepped in? */
	public void tick(MinecraftServer s) {
		if (open.isEmpty()) return;
		int now = s.getTicks();
		for (Iterator<Map.Entry<UUID, Rift>> it = open.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Rift> e = it.next();
			Rift r = e.getValue();
			ServerPlayerEntity p = s.getPlayerManager().getPlayer(e.getKey());
			if (p == null || now >= r.endsAt || p.getEntityWorld() != r.world || !p.isAlive()) {
				if (p != null && now >= r.endsAt) Net.sound(p, "vanish", Vec3d.ofCenter(r.pos.up()), 0.8F, 0.6F);
				it.remove();
				continue;
			}
			Vec3d c = Vec3d.ofBottomCenter(r.pos);
			if (now % 8 == 0) r.world.spawnParticles(p, ParticleTypes.REVERSE_PORTAL, true, false, c.x, c.y + 1, c.z, 5, 0.2, 0.7, 0.2, 0.02);
			if (now % 60 == 0) Net.sound(p, "dream_hum", c.add(0, 1, 0), 0.5F, 0.7F);
			Box door = new Box(c.x - 0.6, c.y, c.z - 0.6, c.x + 0.6, c.y + 2, c.z + 0.6);
			for (ServerPlayerEntity o : r.world.getPlayers()) {
				if (o != p && o.isAlive() && !o.isSpectator() && o.getBoundingBox().intersects(door) && com.doctornowhere.config.DnConfig.get().multiplayer.sharedScares) DreamWorld.enter(o, null, r.world.getRegistryKey().getValue().toString(), c);
			}
			if (p.getBoundingBox().intersects(door)) {
				it.remove();
				DreamWorld.enter(p, null, r.world.getRegistryKey().getValue().toString(), c);
			}
		}
	}
}
