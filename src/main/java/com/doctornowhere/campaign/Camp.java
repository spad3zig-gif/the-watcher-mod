package com.doctornowhere.campaign;

import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Faction;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.LanternBlock;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * What a base of players looks like once people have come to it: tents round the flag, one for every few of them, and the
 * people themselves. Tents only go up on bare, flat, wild ground, and never closer than two blocks to anything somebody has built.
 */
public final class Camp {
	public static final int MOST = 8;

	private record Step(BlockPos at, BlockState is) {}

	private final Campaign c;
	private final ServerWorld w;
	private final Map<Integer, List<SoldierEntity>> here = new HashMap<>();
	private final ArrayDeque<Step> todo = new ArrayDeque<>();
	/** Sides that found nowhere to put another one, until this second. */
	private final Map<Integer, Long> full = new HashMap<>();

	Camp(Campaign c) {
		this.c = c;
		w = c.world;
	}

	/** x, y, z, which way it opens, and whether it is finished. */
	private static List<Step> steps(CampaignSave.Own o, int[] t) {
		List<Step> out = new ArrayList<>();
		BlockState cloth = Blocks.WHITE_WOOL.getDefaultState(), ridge = net.minecraft.registry.Registries.BLOCK.get(net.minecraft.util.Identifier.ofVanilla(PlayerFactions.dye(o).getId() + "_wool")).getDefaultState();
		for (int v = -2; v <= 2; v++) for (int u : new int[]{-2, 2}) out.add(new Step(at(t, u, 0, v), cloth));
		for (int k = 0; k < 2; k++) out.add(new Step(at(t, 0, k, -2), cloth));
		for (int u : new int[]{-1, 1}) out.add(new Step(at(t, u, 0, -2), cloth));
		for (int v = -2; v <= 2; v++) for (int u : new int[]{-1, 1}) out.add(new Step(at(t, u, 1, v), cloth));
		for (int v = -2; v <= 2; v++) out.add(new Step(at(t, 0, 2, v), ridge));
		out.add(new Step(at(t, 2, 0, 3), Blocks.SPRUCE_FENCE.getDefaultState()));
		out.add(new Step(at(t, 2, 1, 3), Blocks.LANTERN.getDefaultState().with(LanternBlock.HANGING, false)));
		return out;
	}

	private static BlockPos at(int[] t, int u, int up, int v) {
		return switch (t[3]) {
			case 0 -> new BlockPos(t[0] + u, t[1] + up, t[2] + v);
			case 1 -> new BlockPos(t[0] + v, t[1] + up, t[2] + u);
			case 2 -> new BlockPos(t[0] - u, t[1] + up, t[2] - v);
			default -> new BlockPos(t[0] - v, t[1] + up, t[2] - u);
		};
	}

	private boolean loaded(double x, double z) {
		for (int a = -6; a <= 6; a += 12) for (int b = -6; b <= 6; b += 12) if (!w.isChunkLoaded((int) Math.floor(x + a) >> 4, (int) Math.floor(z + b) >> 4)) return false;
		return true;
	}

	/** Bare ground as flat as a table, and nothing of anybody's near it. @return the level to build on, or MIN_VALUE */
	private int bare(int x, int z) {
		int y = c.ground(x, z);
		if (y == Integer.MIN_VALUE) return y;
		BlockPos.Mutable m = new BlockPos.Mutable();
		for (int a = -5; a <= 5; a++) for (int b = -5; b <= 5; b++) {
			boolean under = Math.abs(a) <= 3 && Math.abs(b) <= 3;
			if (under && c.ground(x + a, z + b) != y) return Integer.MIN_VALUE;
			for (int k = under ? -1 : -2; k < 5; k++) {
				BlockState s = w.getBlockState(m.set(x + a, y + k, z + b));
				if (!s.getFluidState().isEmpty() || !Growth.natural(s) || under && k >= 0 && (s.isIn(BlockTags.LOGS) || s.isIn(BlockTags.LEAVES) || s.isOpaqueFullCube())) return Integer.MIN_VALUE;
			}
		}
		return y;
	}

	void second() {
		if (c.save.own.isEmpty() || !c.settings().playerFactions || !c.settings().baseTents) return;
		for (CampaignSave.Own o : c.save.own) if (o.base) look(o);
		here.entrySet().removeIf(e -> {
			CampaignSave.Own o = PlayerFactions.by(c, Faction.at(e.getKey()));
			if (o != null && o.base) return false;
			e.getValue().forEach(SoldierEntity::discard);
			return true;
		});
	}

	private void look(CampaignSave.Own o) {
		List<SoldierEntity> people = here.computeIfAbsent(o.slot, k -> new ArrayList<>());
		boolean seen = c.nearest(o.x, o.z) < 96 && loaded(o.x, o.z);
		for (SoldierEntity s : List.copyOf(people)) {
			if (!s.isAlive() || s.isRemoved()) {
				if (s.getHealth() <= 0) o.folk = Math.max(0, o.folk - 1); // there are only so many of them
				people.remove(s);
			} else if (!seen) {
				s.discard();
				people.remove(s);
			}
		}
		if (!seen) return;
		boolean war = false;
		for (Engagement e : c.save.fights) war |= !e.over && Math.hypot(e.x - o.x, e.z - o.z) < 110;
		if (todo.isEmpty() && !war && c.save.clock % 3 == 0) {
			int[] left = o.tents.stream().filter(t -> t[4] == 0).findFirst().orElse(null);
			if (left != null) {
				if (loaded(left[0], left[2])) {
					List<Step> l = steps(o, left);
					l.removeIf(s -> w.getBlockState(s.at) == s.is || !free(s.at));
					todo.addAll(l);
					left[4] = 1;
				}
			} else if (o.tents.size() < Math.min(MOST, (o.folk + soldiers(o) + 3) / 5) && full.getOrDefault(o.slot, 0L) <= c.save.clock) {
				int[] t = place(o);
				if (t != null) o.tents.add(t);
				else full.put(o.slot, c.save.clock + 120);
			}
		}
		int want = Math.min(Math.min(8, (o.folk + 1) / 2), c.load.level() >= 3 ? 2 : 8);
		if (people.size() < want && !war && c.save.clock % 2 == 0) {
			int[] t = o.tents.isEmpty() ? null : o.tents.get(people.size() % o.tents.size());
			BlockPos b = t == null ? BlockPos.ofFloored(o.x, o.y, o.z + 3) : at(t, 0, 0, people.size() % 2);
			Mc.standNear(w, Vec3d.ofBottomCenter(b), 1.9F).ifPresent(v -> {
				SoldierEntity s = SoldierEntity.spawn(w, v, Faction.at(o.slot), SoldierEntity.Role.CIVILIAN, SoldierEntity.CAMPAIGN);
				if (s != null) people.add(s);
			});
		}
	}

	private int soldiers(CampaignSave.Own o) {
		int n = 0;
		for (Army a : c.save.armies) if (a.faction == o.slot && a.engagement < 0 && Math.hypot(a.x - o.x, a.z - o.z) < 60) n += a.size();
		return n;
	}

	private boolean free(BlockPos at) {
		BlockState s = w.getBlockState(at);
		return s.isAir() || s.isReplaceable() && s.getFluidState().isEmpty();
	}

	private int[] place(CampaignSave.Own o) {
		Random r = new Random(o.slot * 31L + o.tents.size() * 7L + c.war.day());
		double turn = r.nextDouble() * Math.PI * 2;
		for (int far = 11; far <= 36; far += 3) for (int k = 0; k < 14; k++) {
			double a = turn + k * Math.PI / 7;
			int x = (int) Math.floor(o.x + Math.cos(a) * far), z = (int) Math.floor(o.z + Math.sin(a) * far);
			if (!loaded(x, z) || o.tents.stream().anyMatch(t -> Math.hypot(t[0] - x, t[2] - z) < 9)) continue;
			int y = bare(x, z);
			if (y == Integer.MIN_VALUE || Math.abs(y - o.y) > 9) continue;
			double dx = o.x - x, dz = o.z - z; // they open towards the flag
			return new int[]{x, y, z, Math.abs(dz) > Math.abs(dx) ? dz > 0 ? 0 : 2 : dx > 0 ? 1 : 3, 0};
		}
		return null;
	}

	void tick(long ticks) {
		if (todo.isEmpty() || ticks % 5 != 0) return;
		Step s = todo.poll();
		if (!w.isChunkLoaded(s.at.getX() >> 4, s.at.getZ() >> 4) || !free(s.at)) return;
		w.setBlockState(s.at, s.is);
		w.playSound(null, s.at, s.is.getSoundGroup().getPlaceSound(), SoundCategory.BLOCKS, 0.7F, 0.9F);
	}

	/** Whatever is still to do is done, before the world is closed. */
	void stop() {
		while (!todo.isEmpty()) {
			Step s = todo.poll();
			if (w.isChunkLoaded(s.at.getX() >> 4, s.at.getZ() >> 4) && free(s.at)) w.setBlockState(s.at, s.is);
		}
		here.values().forEach(l -> l.forEach(SoldierEntity::discard));
		here.clear();
	}

	/** Pulls some of them down. Only cloth, and only where it still is what was put there. @param all because they are moving */
	void tear(CampaignSave.Own o, boolean all) {
		int n = all ? o.tents.size() : (o.tents.size() + 1) / 2;
		todo.clear();
		for (int i = 0; i < n; i++) {
			int[] t = o.tents.remove(o.tents.size() - 1);
			if (!loaded(t[0], t[2])) continue;
			for (Step s : steps(o, t)) if (w.getBlockState(s.at).isOf(s.is.getBlock())) w.setBlockState(s.at, Blocks.AIR.getDefaultState());
			if (!all) w.spawnParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, t[0] + 0.5, t[1] + 1, t[2] + 0.5, 14, 1.4, 0.6, 1.4, 0.02);
		}
		for (int[] t : o.tents) t[4] = 0; // whatever was not finished
	}

	public int people(int slot) {
		return here.getOrDefault(slot, List.of()).size();
	}
}
