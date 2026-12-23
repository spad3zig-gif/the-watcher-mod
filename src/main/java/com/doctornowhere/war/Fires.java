package com.doctornowhere.war;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.SoldierEntity.Role;
import com.doctornowhere.network.Net;
import com.doctornowhere.util.Mc;
import net.minecraft.block.AbstractFireBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;

/** What happens after something is set alight: people with buckets, and if they are too late, the roof. */
public final class Fires {
	private static final int LASTS = 20 * 120, REACH = 6;

	private static final class Burn {
		final BlockPos at;
		final long since;
		int out;

		Burn(BlockPos at, long since) {
			this.at = at;
			this.since = since;
		}
	}

	private static final List<Burn> BURNS = new ArrayList<>();

	private Fires() {}

	public static void clear() {
		BURNS.clear();
	}

	/** Somebody, or something, set fire to this. */
	public static void lit(ServerWorld w, BlockPos at) {
		War war = War.get();
		if (war == null || w != war.world || !DnConfig.get().war.blockDamage || !DnConfig.get().war.fireSpreads) return;
		for (Burn b : BURNS) if (b.at.isWithinDistance(at, 9)) return;
		if (BURNS.size() < 24) BURNS.add(new Burn(at.toImmutable(), w.getTime()));
	}

	private static List<BlockPos> flames(ServerWorld w, BlockPos at) {
		List<BlockPos> out = new ArrayList<>();
		for (BlockPos p : BlockPos.iterate(at.add(-REACH, -3, -REACH), at.add(REACH, 9, REACH))) if (w.getBlockState(p).getBlock() instanceof AbstractFireBlock) out.add(p.toImmutable());
		return out;
	}

	static void second(War war) {
		if (BURNS.isEmpty()) return;
		ServerWorld w = war.world;
		BURNS.removeIf(b -> {
			if (!w.isChunkLoaded(b.at.getX() >> 4, b.at.getZ() >> 4)) return true;
			List<BlockPos> f = flames(w, b.at);
			if (f.size() < 3) return ++b.out > 10;
			b.out = 0;
			Vec3d c = Vec3d.ofCenter(b.at);
			w.spawnParticles(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, c.x, c.y + 5, c.z, 2, 2, 1, 2, 0.02);
			WarMap.Site s = war.map.near(c.x, c.z, 0);
			if (s != null && !war.battles.containsKey(s.id()) && !war.town(s).overrun) buckets(w, f, c);
			if (w.getTime() - b.since < LASTS || f.size() < 6) return false;
			collapse(w, b.at, s);
			return true;
		});
	}

	/** Whoever is nearest runs for water. */
	private static void buckets(ServerWorld w, List<BlockPos> f, Vec3d c) {
		int n = 0;
		for (SoldierEntity e : w.getEntitiesByClass(SoldierEntity.class, new net.minecraft.util.math.Box(BlockPos.ofFloored(c)).expand(44, 12, 44), e -> e.isAlive() && e.getTarget() == null && e.stance() != SoldierEntity.DOWN && (e.role() == Role.CIVILIAN || e.role() == Role.MILITIA))) {
			if (n++ >= 6) break;
			BlockPos to = f.get(w.getRandom().nextInt(f.size()));
			if (!e.getEquippedStack(EquipmentSlot.OFFHAND).isOf(Items.WATER_BUCKET)) e.equipStack(EquipmentSlot.OFFHAND, new ItemStack(Items.WATER_BUCKET));
			e.orders = Vec3d.ofBottomCenter(to);
			if (e.squaredDistanceTo(Vec3d.ofCenter(to)) > 36) continue;
			e.swingHand(net.minecraft.util.Hand.OFF_HAND);
			w.spawnParticles(ParticleTypes.SPLASH, to.getX() + 0.5, to.getY() + 0.6, to.getZ() + 0.5, 24, 0.5, 0.3, 0.5, 0.1);
			w.playSound(null, to, net.minecraft.sound.SoundEvents.ITEM_BUCKET_EMPTY, net.minecraft.sound.SoundCategory.NEUTRAL, 0.8F, 1F);
			for (BlockPos p : BlockPos.iterate(to.add(-1, -1, -1), to.add(1, 1, 1))) if (w.getBlockState(p).getBlock() instanceof AbstractFireBlock) w.setBlockState(p, Blocks.AIR.getDefaultState());
		}
	}

	/** Without waiting two minutes for it. */
	public static void fall(ServerWorld w, BlockPos at) {
		collapse(w, at, War.get().map.near(at.getX(), at.getZ(), 0));
	}

	/** The beams go, then everything they were holding up. */
	private static void collapse(ServerWorld w, BlockPos at, WarMap.Site s) {
		int x0 = at.getX() - REACH, x1 = at.getX() + REACH, z0 = at.getZ() - REACH, z1 = at.getZ() + REACH, floor = at.getY();
		if (s != null) for (TownPlan.Lot l : TownPlan.of(s).lots) if (l.kind().building() && at.getX() >= l.x0() - 2 && at.getX() <= l.x1() + 2 && at.getZ() >= l.z0() - 2 && at.getZ() <= l.z1() + 2) {
			x0 = l.x0();
			x1 = l.x1();
			z0 = l.z0();
			z1 = l.z1();
			floor = War.get().map.height(w, s);
		}
		int ax = x0, bx = x1, az = z0, bz = z1, base = floor;
		Vec3d c = new Vec3d((ax + bx) / 2.0, base + 3, (az + bz) / 2.0);
		for (ServerPlayerEntity p : w.getPlayers()) {
			double d = p.squaredDistanceTo(c);
			if (d < 100 * 100) Net.sound(p, "blast_far", c, 6F, 0.6F);
			if (d < 30 * 30) Net.effect(p, "shake", 24);
			if (d < 50 * 50) p.sendMessage(Text.literal("The roof is going.").formatted(Formatting.GRAY, Formatting.ITALIC), true);
		}
		int top = base;
		for (int x = ax; x <= bx; x += 3) for (int z = az; z <= bz; z += 3) top = Math.max(top, w.getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING, x, z));
		top = Math.min(top, base + 26);
		int most = DnConfig.get().performance.lowEnd ? 40 : 130;
		int[] made = {0};
		for (int y = base + 2, i = 0; y <= top; y++, i++) {
			int h = y;
			Roads.later(10 + i * 3, () -> {
				for (int x = ax; x <= bx; x++) for (int z = az; z <= bz; z++) {
					BlockPos p = new BlockPos(x, h, z);
					BlockState q = w.getBlockState(p);
					if (q.isAir() || q.getHardness(w, p) < 0 || !q.getFluidState().isEmpty()) continue;
					boolean edge = x == ax || x == bx || z == az || z == bz;
					if (edge && h < base + 4 && w.getRandom().nextInt(3) > 0) continue; // some of the walls are left standing
					if (made[0] < most && q.isFullCube(w, p) && w.getBlockEntity(p) == null && w.getRandom().nextInt(4) == 0) {
						made[0]++;
						FallingBlockEntity f = FallingBlockEntity.spawnFromBlock(w, p, w.getRandom().nextInt(3) == 0 ? Blocks.COARSE_DIRT.getDefaultState() : q);
						f.setVelocity((w.getRandom().nextDouble() - 0.5) * 0.25, 0, (w.getRandom().nextDouble() - 0.5) * 0.25);
						f.dropItem = false;
					} else w.setBlockState(p, Blocks.AIR.getDefaultState());
				}
				w.spawnParticles(ParticleTypes.LARGE_SMOKE, c.x, h, c.z, 24, (bx - ax) * 0.3, 0.4, (bz - az) * 0.3, 0.02);
				w.spawnParticles(ParticleTypes.LAVA, c.x, h, c.z, 6, (bx - ax) * 0.3, 0.4, (bz - az) * 0.3, 0);
			});
		}
		for (net.minecraft.entity.LivingEntity e : w.getEntitiesByClass(net.minecraft.entity.LivingEntity.class, new net.minecraft.util.math.Box(ax, base - 1, az, bx + 1, base + 8, bz + 1), net.minecraft.entity.LivingEntity::isAlive)) Roads.later(24, () -> {
			if (e.isAlive()) e.damage(w, w.getDamageSources().fallingBlock(e), 9F);
		});
		Blast.hole(w, c);
		Noise.make(w, c, 70, null);
	}

	public static int burning() {
		return BURNS.size();
	}
}
