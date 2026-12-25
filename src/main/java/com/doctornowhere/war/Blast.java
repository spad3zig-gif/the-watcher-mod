package com.doctornowhere.war;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.network.Net;
import com.doctornowhere.survival.Survival;
import net.minecraft.block.AbstractFireBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.LightBlock;
import net.minecraft.entity.AreaEffectCloudEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Explosions, fire, gas and the light of flares. */
public final class Blast {
	private record Glow(ServerWorld world, BlockPos at, java.util.List<BlockPos> low) {
		void out(BlockPos p) {
			if (world.getBlockState(p).isOf(Blocks.LIGHT)) world.setBlockState(p, Blocks.AIR.getDefaultState());
		}

		void out() {
			out(at);
			low.forEach(this::out);
		}
	}

	private static final Map<UUID, Glow> LIGHTS = new HashMap<>();

	private Blast() {}

	/** What somebody has built on land of his own stays where it is. */
	private static final net.minecraft.world.explosion.ExplosionBehavior SPARING = new net.minecraft.world.explosion.ExplosionBehavior() {
		@Override
		public boolean canDestroyBlock(net.minecraft.world.explosion.Explosion explosion, net.minecraft.world.BlockView world, BlockPos pos, BlockState state, float power) {
			return !com.doctornowhere.mission.Estates.spared(pos) && super.canDestroyBlock(explosion, world, pos, state, power);
		}
	};

	/** All of the noise and none of the holes: whoever calls this sees to those. */
	static void against(ServerWorld w, Vec3d at, float power) {
		at(w, null, at, power, false, false, false);
	}

	/** @param shell whether it is the kind that leaves nothing standing where it lands */
	public static void at(ServerWorld w, Entity owner, Vec3d at, float power, boolean shell, boolean fire) {
		Siegeworks.felt(w, owner, at, power);
		at(w, owner, at, power, shell, fire, DnConfig.get().war.blockDamage);
	}

	private static void at(ServerWorld w, Entity owner, Vec3d at, float power, boolean shell, boolean fire, boolean breaks) {
		DnConfig.War cfg = DnConfig.get().war;
		w.createExplosion(owner, Ballistics.source(w, Ballistics.SHELL, owner), SPARING, at.x, at.y, at.z, power, fire && breaks && cfg.fireSpreads, breaks ? World.ExplosionSourceType.TNT : World.ExplosionSourceType.NONE);
		if (breaks && shell) { // stone, iron, obsidian: it makes no difference
			int r = Math.max(1, Math.round(power * 0.5F));
			BlockPos c = BlockPos.ofFloored(at);
			for (BlockPos p : BlockPos.iterate(c.add(-r, -r, -r), c.add(r, r, r))) {
				if (p.getSquaredDistance(c) > r * r + 0.5) continue;
				BlockState s = w.getBlockState(p);
				if (!s.isAir() && s.getHardness(w, p) >= 0 && s.getFluidState().isEmpty() && !com.doctornowhere.mission.Estates.spared(p)) w.setBlockState(p, Blocks.AIR.getDefaultState());
			}
		}
		if (fire) Fires.lit(w, BlockPos.ofFloored(at));
		if (breaks) hole(w, at);
		boolean low = DnConfig.get().performance.lowEnd;
		w.spawnParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y + 1, at.z, low ? 8 : 40, power * 0.4, power * 0.3, power * 0.4, 0.04);
		w.spawnParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, at.x, at.y + 1, at.z, low ? 2 : 10, 0.6, 0.4, 0.6, 0.03);
		w.spawnParticles(ParticleTypes.LAVA, at.x, at.y + 0.5, at.z, low ? 4 : 16, 0.5, 0.3, 0.5, 0);
		for (ServerPlayerEntity p : w.getPlayers()) {
			double d = Math.sqrt(p.squaredDistanceTo(at));
			if (d < 90) Net.data(p, "blast", "{\"x\":" + at.x + ",\"y\":" + at.y + ",\"z\":" + at.z + ",\"p\":" + power + "}");
			if (d < 220) Net.sound(p, d > 45 ? "blast_far" : "blast", at, d > 45 ? 14F : 6F, 0.9F + p.getRandom().nextFloat() * 0.2F);
			if (d < 14 && !Survival.untouchable(p)) {
				Net.effect(p, "shellshock", (int) (200 * (1 - d / 14)) + 40);
				Survival.sanity(p, -4 * (1 - d / 14));
			} else if (d < 40) Net.effect(p, "shake", 8);
		}
		Noise.make(w, at, 110, owner instanceof LivingEntity l ? l : null);
	}

	public static void fire(ServerWorld w, Vec3d at, int radius, LivingEntity by) {
		BlockPos c = BlockPos.ofFloored(at);
		w.spawnParticles(ParticleTypes.FLAME, at.x, at.y + 0.3, at.z, 40, radius * 0.4, 0.2, radius * 0.4, 0.05);
		for (ServerPlayerEntity p : w.getPlayers()) if (p.squaredDistanceTo(at) < 48 * 48) Net.sound(p, "minecraft:item.firecharge.use", at, 1.4F, 0.8F);
		for (LivingEntity e : w.getEntitiesByClass(LivingEntity.class, new net.minecraft.util.math.Box(c).expand(radius), LivingEntity::isAlive)) e.setOnFireFor(6);
		if (!DnConfig.get().war.blockDamage) return;
		Fires.lit(w, c);
		for (BlockPos p : BlockPos.iterate(c.add(-radius, -1, -radius), c.add(radius, 1, radius))) {
			if (p.getSquaredDistance(c) <= radius * radius && w.getRandom().nextInt(3) > 0 && w.getBlockState(p).isAir() && AbstractFireBlock.canPlaceAt(w, p, Direction.UP) && !com.doctornowhere.mission.Estates.spared(p)) w.setBlockState(p, AbstractFireBlock.getState(w, p));
		}
	}

	/** The town will have to put this right. */
	static void hole(ServerWorld w, Vec3d at) {
		War war = War.get();
		if (war == null || w != war.world) return;
		WarMap.Site s = war.map.near(at.x, at.z, 62); // and the newer houses outside the walls
		if (s != null) war.town(s).wrecked = war.day();
	}

	public static void gas(ServerWorld w, Vec3d at, LivingEntity by) {
		AreaEffectCloudEntity c = new AreaEffectCloudEntity(w, at.x, at.y, at.z);
		if (by != null) c.setOwner(by);
		c.setRadius(4.5F);
		c.setDuration(220);
		c.setWaitTime(8);
		c.setRadiusGrowth(-0.01F);
		c.addEffect(new StatusEffectInstance(StatusEffects.POISON, 100, 1));
		c.addEffect(new StatusEffectInstance(StatusEffects.NAUSEA, 160, 0));
		w.spawnEntity(c);
	}

	/** Moves the light of a flare along with it. What falls on the ground under it stays where it is. */
	public static void light(ServerWorld w, Vec3d at, Entity of) {
		Glow g = LIGHTS.get(of.getUuid());
		BlockPos p = BlockPos.ofFloored(at);
		if (g != null && g.at.equals(p)) return;
		if (g != null) g.out(g.at);
		if (!w.getBlockState(p).isAir()) return;
		w.setBlockState(p, Blocks.LIGHT.getDefaultState().with(LightBlock.LEVEL_15, 15));
		java.util.List<BlockPos> low = g == null ? new java.util.ArrayList<>() : g.low;
		if (g == null) for (int[] o : DnConfig.get().performance.lowEnd ? new int[][]{{0, 0}} : new int[][]{{0, 0}, {12, 0}, {-12, 0}, {0, 12}, {0, -12}}) {
			int x = p.getX() + o[0], z = p.getZ() + o[1];
			if (!w.isChunkLoaded(x >> 4, z >> 4)) continue;
			BlockPos q = new BlockPos(x, w.getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z) + 4, z);
			if (q.getY() > p.getY() + 8 || p.getY() - q.getY() > 40 || !w.getBlockState(q).isAir()) continue;
			w.setBlockState(q, Blocks.LIGHT.getDefaultState().with(LightBlock.LEVEL_15, 14));
			low.add(q);
		}
		LIGHTS.put(of.getUuid(), new Glow(w, p, low));
	}

	public static void dark(Entity of) {
		Glow g = LIGHTS.remove(of.getUuid());
		if (g != null) g.out();
	}

	public static void allDark() {
		for (Glow g : LIGHTS.values()) g.out();
		LIGHTS.clear();
	}
}
