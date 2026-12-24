package com.doctornowhere.rail;

import com.doctornowhere.block.ModBlocks;
import com.doctornowhere.block.TrackBlock;
import com.doctornowhere.campaign.Growth;
import com.doctornowhere.mission.Estates;
import com.doctornowhere.war.WarMap;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.StairsBlock;
import net.minecraft.block.enums.SlabType;
import net.minecraft.fluid.Fluids;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.Heightmap;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Lays the line into the land, sixteen rails at a time, when all of the ground it needs is there: earth where it is low,
 * timber where it is lower, a cutting where it is high and a tunnel where it is higher. It works in old chunks too, but
 * never through anything somebody may have built.
 */
public final class Works {
	public static final int SECTION = 16;
	/** How far to the side it digs. */
	private static final int WIDE = 9;
	private static final int FLAGS = Block.NOTIFY_LISTENERS | Block.FORCE_STATE;

	private final ServerWorld w;
	private final Line l;
	private final BlockPos.Mutable at = new BlockPos.Mutable();
	/** Old land, where people have been: only what nature has put there may go. */
	private boolean careful;

	Works(ServerWorld w, Line l) {
		this.w = w;
		this.l = l;
	}

	static int sections(Line l) {
		return (l.n + SECTION - 1) / SECTION;
	}

	/** Whether everything this section touches is loaded. */
	boolean ready(int section) {
		for (int i = section * SECTION; i < Math.min(l.n, (section + 1) * SECTION); i += 5) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
			if (!w.isChunkLoaded((l.xs[i] + dx * 18) >> 4, (l.zs[i] + dz * 18) >> 4)) return false;
		int e = Math.min(l.n, (section + 1) * SECTION) - 1;
		return w.isChunkLoaded(l.xs[e] >> 4, l.zs[e] >> 4);
	}

	/** Whether somebody lives here. */
	boolean taken(int section) {
		for (int i = section * SECTION; i < Math.min(l.n, (section + 1) * SECTION); i++) {
			for (int d = -4; d <= 4; d += 4) if (Estates.at(l.xs[i] + d, l.zs[i] + d) != null) return true;
			if (w.getChunk(l.xs[i] >> 4, l.zs[i] >> 4).getInhabitedTime() < 20 * 60 * 25) continue;
			for (int dy = 0; dy < 4; dy++) {
				BlockState s = w.getBlockState(at.set(l.xs[i], l.ys[i] + dy, l.zs[i]));
				if (!free(s) && !s.isOf(ModBlocks.TRACK)) return true;
			}
		}
		return false;
	}

	private static boolean free(BlockState s) {
		return Growth.natural(s) || !s.getFluidState().isEmpty() || s.isReplaceable();
	}

	private void set(int x, int y, int z, BlockState s) {
		BlockState old = w.getBlockState(at.set(x, y, z));
		if (old == s || old.isOf(Blocks.BEDROCK) || careful && !free(old)) return;
		w.setBlockState(at, s, FLAGS);
	}

	private void set(int x, int y, int z, Block b) {
		set(x, y, z, b.getDefaultState());
	}

	private boolean soft(int x, int y, int z) {
		BlockState s = w.getBlockState(at.set(x, y, z));
		return s.isAir() || s.isReplaceable() || s.isIn(BlockTags.LEAVES) || s.isIn(BlockTags.LOGS) || !s.isOpaqueFullCube();
	}

	/** The top of the ground, whatever grows on it. */
	private int ground(int x, int z) {
		int y = w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
		for (int k = 0; k < 40 && soft(x, y, z); k++) y--;
		return y;
	}

	private boolean wet(int x, int y, int z) {
		return w.getFluidState(at.set(x, y, z)).isOf(Fluids.WATER) || w.getFluidState(at).isOf(Fluids.FLOWING_WATER) || w.getBlockState(at).isOf(Blocks.ICE) || w.getBlockState(at).isOf(Blocks.PACKED_ICE);
	}

	/** What a rail looks like here. */
	BlockState track(int i) {
		int a = Math.max(0, i - 1), b = Math.min(l.n - 1, i + 1);
		int ax = a == i ? l.xs[i] - l.xs[b] : l.xs[a] - l.xs[i], az = a == i ? l.zs[i] - l.zs[b] : l.zs[a] - l.zs[i];
		int bx = b == i ? l.xs[i] - l.xs[a] : l.xs[b] - l.xs[i], bz = b == i ? l.zs[i] - l.zs[a] : l.zs[b] - l.zs[i];
		return ModBlocks.TRACK.getDefaultState().with(TrackBlock.SHAPE, TrackBlock.Shape.of(ax, az, bx, bz)).with(TrackBlock.RISE, l.rise[i]);
	}

	void rail(int i) {
		set(l.xs[i], l.ys[i], l.zs[i], track(i));
	}

	/** @param broken where the rails are missing just now */
	void build(int section, java.util.function.IntPredicate broken) {
		int from = section * SECTION, to = Math.min(l.n, from + SECTION);
		careful = false;
		for (int i = from; i < to; i += 5) careful |= w.getChunk(l.xs[i] >> 4, l.zs[i] >> 4).getInhabitedTime() > 20 * 60 * 25;
		deep.clear();
		for (int i = from; i < to; i++) tunnel(i);
		// every column near it, and the rail it belongs to
		Map<Long, double[]> near = new HashMap<>();
		int lo = Math.max(0, from - WIDE), hi = Math.min(l.n, to + WIDE);
		for (int i = lo; i < hi; i++) for (int dx = -WIDE; dx <= WIDE; dx++) for (int dz = -WIDE; dz <= WIDE; dz++) {
			double d = Math.sqrt(dx * dx + dz * dz);
			if (d > WIDE) continue;
			near.merge((long) (l.xs[i] + dx) << 32 | l.zs[i] + dz & 0xFFFFFFFFL, new double[]{d, i}, (p, q) -> q[0] < p[0] ? q : p);
		}
		for (var e : near.entrySet()) {
			int i = (int) e.getValue()[1];
			if (i < from || i >= to) continue; // the neighbors see to it
			column((int) (e.getKey() >> 32), (int) (long) e.getKey(), i, e.getValue()[0]);
		}
		for (int i = from; i < to; i++) {
			int x = l.xs[i], y = l.ys[i], z = l.zs[i], g = Math.min(ground(x, z), y - 1);
			int[] t = l.step(i);
			boolean timber = timber(i);
			if (timber && i % 5 == 0) bent(i, t);
			if (tunnel(i) && i % 6 == 0) frame(i, t);
			if (!broken.test(i)) rail(i);
			else hole(i);
		}
		if (section == 0) station(l.link.a(), false);
		if (section == sections(l) - 1) station(l.link.b(), true);
		for (int i = from; i < to; i++) {
			if (post(i)) blockhouse(i);
			else if (i % 48 == 24 && i > Line.YARD && i < l.n - Line.YARD) pole(i);
		}
	}

	/** No earth is moved here, it stands on legs. */
	boolean timber(int i) {
		return l.timber[i];
	}

	private final Map<Integer, Boolean> deep = new HashMap<>();

	private boolean tunnel(int i) {
		return deep.computeIfAbsent(i, this::roofed);
	}

	private boolean roofed(int i) {
		int x = l.xs[i], y = l.ys[i], z = l.zs[i];
		return !soft(x, y + 6, z) && !soft(x, y + 8, z);
	}

	private void column(int x, int z, int i, double d) {
		if (d > 1.5 && (i <= 33 || i >= l.n - 34)) return; // the station has its own ground, and a house on it
		int y = l.ys[i], g = ground(x, z), bed = y - 1;
		boolean timber = timber(i);
		if (tunnel(i) && g > y + 7) {
			if (d <= 2.3) for (int k = y; k <= y + (d <= 1.5 ? 4 : 3); k++) set(x, k, z, Blocks.AIR);
			if (d <= 1.5) set(x, bed, z, Blocks.GRAVEL);
			return;
		}
		// cut away: steep at the foot, and wider above
		int floor = y + (d <= 2.9 ? 0 : (int) Math.ceil((d - 2.9) * 1.6));
		if (d <= 3.6 || g >= floor) {
			int top = Math.max(g, y + 4);
			BlockState turf = w.getBlockState(at.set(x, g, z));
			boolean cut = g >= floor && d > 1.5;
			for (int k = top; k >= floor; k--) if (k > bed) set(x, k, z, Blocks.AIR);
			if (d <= 3.6) for (int k = top + 1; k < top + 22; k++) { // and the trees over it
				BlockState s = w.getBlockState(at.set(x, k, z));
				if (s.isIn(BlockTags.LOGS) || s.isIn(BlockTags.LEAVES) || s.isIn(BlockTags.SNOW) || s.isReplaceable() && !s.isAir()) set(x, k, z, Blocks.AIR);
			}
			if (cut && !soft(x, floor - 1, z) && turf.isIn(BlockTags.DIRT)) set(x, floor - 1, z, d < 4 ? Blocks.COARSE_DIRT.getDefaultState() : turf);
			g = Math.min(g, floor - 1);
		}
		if (timber) {
			if (d <= 1.5) set(x, bed, z, d < 0.5 ? Blocks.SPRUCE_PLANKS : Blocks.SPRUCE_PLANKS);
			return;
		}
		// thrown up
		int level = d <= 1.5 ? bed : bed - (int) Math.ceil(d - 1.5);
		if (g >= level) {
			if (d <= 1.5) set(x, bed, z, Blocks.GRAVEL);
			return;
		}
		if (bed - level > 7) return;
		BlockState top = w.getBlockState(at.set(x, g, z));
		if (!top.isIn(BlockTags.DIRT) && !top.isIn(BlockTags.SAND)) top = Blocks.COARSE_DIRT.getDefaultState();
		for (int k = g; k < level; k++) set(x, k, z, Blocks.DIRT);
		set(x, level, z, d <= 1.5 ? Blocks.GRAVEL.getDefaultState() : top.isIn(BlockTags.SAND) ? Blocks.COARSE_DIRT.getDefaultState() : top);
		if (d > 1.5) for (int k = level + 1; k < level + 3; k++) if (w.getBlockState(at.set(x, k, z)).isReplaceable() && !w.getBlockState(at).isAir()) set(x, k, z, Blocks.AIR);
	}

	/** Four legs, leaning, and what holds them together. */
	private void bent(int i, int[] t) {
		int px = -t[1], pz = t[0], y = l.ys[i] - 2;
		if (px != 0 && pz != 0) pz = 0;
		BlockState log = Blocks.STRIPPED_SPRUCE_LOG.getDefaultState(), beam = log.with(Properties.AXIS, px != 0 ? Direction.Axis.X : Direction.Axis.Z);
		for (int s = -2; s <= 2; s++) set(l.xs[i] + px * s, y, l.zs[i] + pz * s, beam);
		for (int s : new int[]{-1, 1}) for (int k = y - 1, out = 0; k > y - 60; k--, out++) {
			int off = s * (1 + out / 6), x = l.xs[i] + px * off, z = l.zs[i] + pz * off;
			if (!soft(x, k, z) && !wet(x, k, z)) break;
			set(x, k, z, log);
			if (out % 6 == 5) for (int m = -Math.abs(off); m <= Math.abs(off); m++) set(l.xs[i] + px * m, k, l.zs[i] + pz * m, beam);
		}
	}

	private void frame(int i, int[] t) {
		int px = -t[1], pz = t[0], y = l.ys[i];
		if (px != 0 && pz != 0) return;
		for (int k = y; k <= y + 4; k++) for (int s : new int[]{-3, 3}) set(l.xs[i] + px * s, k, l.zs[i] + pz * s, Blocks.SPRUCE_LOG);
		for (int s = -3; s <= 3; s++) set(l.xs[i] + px * s, y + 5, l.zs[i] + pz * s, Blocks.SPRUCE_PLANKS);
		if (i % 18 == 0) set(l.xs[i] + px * 2, y + 4, l.zs[i] + pz * 2, Blocks.LANTERN.getDefaultState().with(Properties.HANGING, true));
	}

	/** Telegraph. */
	private void pole(int i) {
		int[] t = l.step(i);
		if (t[0] != 0 && t[1] != 0 || timber(i) || tunnel(i)) return;
		int x = l.xs[i] - t[1] * 4, z = l.zs[i] + t[0] * 4, g = ground(x, z);
		if (Math.abs(g - l.ys[i]) > 5) return;
		for (int k = 1; k <= 7; k++) set(x, g + k, z, Blocks.SPRUCE_FENCE);
		for (int s = -1; s <= 1; s += 2) set(x - t[1] * s, g + 7, z + t[0] * s, Blocks.SPRUCE_FENCE);
	}

	/** After somebody has been here with a charge or a crowbar. */
	void hole(int i) {
		int x = l.xs[i], y = l.ys[i], z = l.zs[i];
		if (w.getBlockState(at.set(x, y, z)).isOf(ModBlocks.TRACK)) set(x, y, z, Blocks.AIR);
	}

	/** Lifts the deck of a bridge as well. */
	void deck(int i, boolean there) {
		int[] t = l.step(i);
		for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
			int x = l.xs[i] + dx, z = l.zs[i] + dz, y = l.ys[i] - 1;
			BlockState s = w.getBlockState(at.set(x, y, z));
			if (there && soft(x, y, z)) set(x, y, z, Blocks.SPRUCE_PLANKS);
			else if (!there && s.isOf(Blocks.SPRUCE_PLANKS)) set(x, y, z, Blocks.AIR);
		}
	}

	// ---------------------------------------------------------------- what stands beside it

	/** Which rails have a guard post beside them: as far apart as two of them can still help each other. */
	public static boolean post(Line l, int i) {
		return i % 176 == 104 && i > Line.YARD + 20 && i < l.n - Line.YARD - 20;
	}

	boolean post(int i) {
		int[] t = l.step(i);
		return post(l, i) && (t[0] == 0 || t[1] == 0);
	}

	/** The middle of the post that belongs to this rail. */
	public static BlockPos post(ServerWorld w, Line l, int i) {
		int[] t = l.step(i);
		return new BlockPos(l.xs[i] + t[1] * 8, l.ys[i], l.zs[i] - t[0] * 8);
	}

	/** Stone below, iron above, a slit in every wall, wire all round: the Boer war built eight thousand of them. */
	private void blockhouse(int i) {
		BlockPos c = post(w, l, i);
		int g = ground(c.getX(), c.getZ()), y = Math.max(g + 1, 64);
		if (Math.abs(g - l.ys[i]) > 7 || wet(c.getX(), g + 1, c.getZ())) return;
		for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
			int x = c.getX() + dx, z = c.getZ() + dz, a = Math.max(Math.abs(dx), Math.abs(dz));
			for (int k = y; k <= y + 8; k++) set(x, k, z, Blocks.AIR);
			for (int k = y - 1; k > y - 7 && (k == y - 1 || soft(x, k, z)); k--) set(x, k, z, a <= 2 ? Blocks.COBBLESTONE : Blocks.COARSE_DIRT);
			if (a == 3) {
				if ((dx + dz & 1) == 0 && !(dx == 0 || dz == 0)) set(x, y, z, ModBlocks.BARBED_WIRE);
				continue;
			}
			if (a == 2) for (int k = 0; k < 4; k++) {
				boolean slit = k == 2 && (dx == 0 || dz == 0), corner = Math.abs(dx) == 2 && Math.abs(dz) == 2;
				if (!slit) set(x, y + k, z, corner ? Blocks.STONE_BRICKS : k == 3 ? Blocks.CRACKED_STONE_BRICKS : (dx * 7 + dz * 3 + k & 3) == 0 ? Blocks.MOSSY_COBBLESTONE : Blocks.COBBLESTONE);
			}
			set(x, y + 4, z, a == 2 ? ModBlocks.SANDBAGS.getDefaultState() : Blocks.SPRUCE_PLANKS.getDefaultState());
		}
		// the door is on the side of the line
		int[] t = l.step(i);
		int sx = -t[1], sz = t[0], x = c.getX() + sx * 2, z = c.getZ() + sz * 2;
		Direction f = Direction.getFacing(sx, 0, sz);
		set(x, y + 2, z, Blocks.COBBLESTONE);
		set(x, y, z, Blocks.SPRUCE_DOOR.getDefaultState().with(Properties.HORIZONTAL_FACING, f.getOpposite()));
		set(x, y + 1, z, Blocks.SPRUCE_DOOR.getDefaultState().with(Properties.HORIZONTAL_FACING, f.getOpposite()).with(Properties.DOUBLE_BLOCK_HALF, net.minecraft.block.enums.DoubleBlockHalf.UPPER));
		// up to the roof
		int bx = c.getX() - sx + sz, bz = c.getZ() - sz + sx;
		for (int k = 0; k <= 4; k++) set(bx, y + k, bz, Blocks.LADDER.getDefaultState().with(Properties.HORIZONTAL_FACING, f));
		set(c.getX() - sx - sz, y, c.getZ() - sz - sx, Blocks.BARREL);
		set(c.getX(), y + 3, c.getZ(), Blocks.LANTERN.getDefaultState().with(Properties.HANGING, true));
		for (int s = -2; s <= 2; s += 4) set(c.getX() + s, y + 5, c.getZ() + s, ModBlocks.SANDBAGS);
	}

	// ---------------------------------------------------------------- stations

	/** A platform, a house with a stove, water for the engine, and a path to the gate. */
	private void station(WarMap.Site s, boolean end) {
		boolean along = l.link.along();
		int dir = end ? -1 : 1, base = end ? l.n - 1 : 0, y = l.ys[base];
		int ou = along ? l.xs[base] : l.zs[base], ov = along ? l.zs[base] : l.xs[base];
		Yard k = new Yard(ou, ov, dir, y, along);
		Block wall = Blocks.SPRUCE_PLANKS, beam = Blocks.SPRUCE_LOG, stone = Blocks.STONE_BRICKS;
		// level ground under all of it, and nothing over it
		for (int u = -4; u <= 33; u++) for (int v = -7; v <= 15; v++) {
			if (Math.abs(v) <= 1 && u >= 0) continue;
			boolean floor = v >= 2 && v <= 5 && u >= 3 && u <= 31 || v >= 6 && v <= 13 && u >= 8 && u <= 21;
			int edge = Math.max(Math.max(-3 - u, u - 32), Math.max(-6 - v, v - 14));
			k.level(u, v, floor ? stone.getDefaultState() : edge > 0 ? null : Blocks.COARSE_DIRT.getDefaultState());
		}
		for (int u = 3; u <= 31; u++) for (int v = 2; v <= 5; v++) k.set(u, 0, v, v == 2 ? Blocks.SMOOTH_STONE : (u + v) % 7 == 0 ? Blocks.CRACKED_STONE_BRICKS : stone);
		for (int v = 2; v <= 5; v++) for (int u : new int[]{2, 32}) k.stairs(u, 0, v, Blocks.STONE_BRICK_STAIRS, u == 2 ? 1 : -1);
		// the roof over the platform
		for (int u = 5; u <= 29; u += 6) {
			for (int h = 1; h <= 4; h++) k.set(u, h, 5, Blocks.SPRUCE_FENCE);
			k.set(u, 4, 4, Blocks.LANTERN.getDefaultState().with(Properties.HANGING, true));
		}
		for (int u = 4; u <= 30; u++) for (int v = 2; v <= 6; v++) k.set(u, 5, v, Blocks.DARK_OAK_SLAB.getDefaultState().with(SlabBlock.TYPE, v >= 4 ? SlabType.TOP : SlabType.BOTTOM));
		// the house
		for (int u = 8; u <= 21; u++) for (int v = 6; v <= 13; v++) {
			boolean side = u == 8 || u == 21 || v == 6 || v == 13, corner = (u == 8 || u == 21) && (v == 6 || v == 13);
			k.set(u, 0, v, Blocks.SPRUCE_PLANKS);
			for (int h = 1; h <= 4; h++) {
				boolean window = (h == 2 || h == 3) && ((v == 6 || v == 13) && (u == 10 || u == 11 || u == 18 || u == 19) || (u == 8 || u == 21) && (v == 9 || v == 10));
				k.set(u, h, v, corner ? beam.getDefaultState() : !side ? Blocks.AIR.getDefaultState() : window ? Blocks.GLASS_PANE.getDefaultState() : h == 1 ? stone.getDefaultState() : wall.getDefaultState());
			}
			k.set(u, 5, v, Blocks.SPRUCE_PLANKS);
			int h = 6 + Math.min(v - 6, 13 - v);
			for (int q = 6; q <= h; q++) k.set(u, q, v, q == h ? Blocks.DARK_OAK_PLANKS : u == 8 || u == 21 ? wall : Blocks.AIR);
		}
		k.connect(8, 21, 2, 3, 6, 13);
		k.door(14, 6, true);
		k.door(15, 13, false);
		for (int u : new int[]{10, 11, 12, 17, 18, 19}) k.stairs(u, 1, 12, Blocks.SPRUCE_STAIRS, 0);
		k.set(9, 1, 7, Blocks.FURNACE);
		for (int h = 2; h <= 11; h++) k.set(9, h, 7, h < 5 ? Blocks.IRON_BARS : Blocks.BRICKS);
		k.set(20, 1, 7, Blocks.BARREL);
		k.set(20, 1, 8, Blocks.LECTERN);
		k.set(14, 4, 9, Blocks.LANTERN.getDefaultState().with(Properties.HANGING, true));
		k.set(13, 3, 5, ModBlocks.TOWN_BOARD);
		k.set(13, 2, 5, Blocks.SPRUCE_FENCE);
		k.set(13, 1, 5, Blocks.SPRUCE_FENCE);
		k.set(26, 1, 4, Blocks.BARREL);
		k.set(27, 1, 4, Blocks.BARREL);
		k.set(27, 2, 4, Blocks.BARREL);
		for (int u : new int[]{7, 23}) k.stairs(u, 1, 4, Blocks.OAK_STAIRS, 0);
		// water for the engine, and coal
		for (int u : new int[]{26, 29}) for (int v : new int[]{-3, -6}) for (int h = 0; h <= 5; h++) k.set(u, h, v, beam);
		for (int u = 25; u <= 30; u++) for (int v = -7; v <= -2; v++) for (int h = 6; h <= 9; h++) {
			boolean side = u == 25 || u == 30 || v == -7 || v == -2;
			boolean corner = (u == 25 || u == 30) && (v == -7 || v == -2);
			k.set(u, h, v, corner ? Blocks.STRIPPED_SPRUCE_LOG : h == 6 || side ? Blocks.SPRUCE_PLANKS : h == 9 ? Blocks.AIR : Blocks.WATER);
		}
		k.set(27, 5, -2, Blocks.IRON_CHAIN);
		k.set(27, 4, -2, Blocks.IRON_CHAIN);
		for (int u = 18; u <= 22; u++) for (int v = -6; v <= -3; v++) if (u == 18 || u == 22 || v == -6) k.set(u, 0, v, Blocks.SPRUCE_PLANKS);
		else k.set(u, 0, v, Blocks.COAL_BLOCK);
		// where it ends
		for (int v = -1; v <= 1; v++) {
			k.set(-2, 0, v, Blocks.SPRUCE_LOG);
			k.set(-2, 1, v, v == 0 ? Blocks.RED_WOOL : Blocks.WHITE_WOOL);
		}
		path(s);
	}

	/** Trodden, from the platform to the nearest wall. */
	private void path(WarMap.Site s) {
		boolean first = s.id() == l.link.a().id();
		int i = first ? 0 : l.n - 1;
		double x = l.xs[i], z = l.zs[i], len = Math.hypot(s.x() - x, s.z() - z) - s.size().radius - 7;
		double dx = (s.x() - x) / (len + s.size().radius + 7), dz = (s.z() - z) / (len + s.size().radius + 7);
		for (double d = 5; d < len; d += 0.5) for (double o = -1; o <= 1; o++) {
			int px = (int) Math.floor(x + dx * d - dz * o), pz = (int) Math.floor(z + dz * d + dx * o);
			if (!w.isChunkLoaded(px >> 4, pz >> 4)) continue;
			int g = ground(px, pz);
			BlockState b = w.getBlockState(at.set(px, g, pz));
			if (!b.isIn(BlockTags.DIRT) && !b.isIn(BlockTags.SAND)) continue;
			boolean grown = w.getBlockState(at.set(px, g + 1, pz)).isReplaceable() && w.getFluidState(at).isEmpty();
			if (!grown) continue;
			set(px, g + 1, pz, Blocks.AIR);
			set(px, g, pz, (px * 31 + pz * 17 & 7) < 2 ? Blocks.COARSE_DIRT : Blocks.DIRT_PATH);
			if (o == 1 && d % 16 < 0.5) {
				int qx = (int) Math.floor(x + dx * d - dz * 3), qz = (int) Math.floor(z + dz * d + dx * 3), h = ground(qx, qz);
				set(qx, h + 1, qz, Blocks.SPRUCE_FENCE);
				set(qx, h + 2, qz, Blocks.SPRUCE_FENCE);
				set(qx, h + 3, qz, Blocks.LANTERN);
			}
		}
	}

	/** The corner of a station: u along the line and away from the end, v to the side, h up from the rails. */
	private final class Yard {
		private final int ou, ov, dir, y;
		private final boolean along;

		Yard(int ou, int ov, int dir, int y, boolean along) {
			this.ou = ou;
			this.ov = ov;
			this.dir = dir;
			this.y = y;
			this.along = along;
		}

		int x(int u, int v) {
			return along ? ou + u * dir : ov + v;
		}

		int z(int u, int v) {
			return along ? ov + v : ou + u * dir;
		}

		void set(int u, int h, int v, BlockState s) {
			Works.this.set(x(u, v), y + h, z(u, v), s);
		}

		void set(int u, int h, int v, Block b) {
			set(u, h, v, b.getDefaultState());
		}

		void level(int u, int v, BlockState top) {
			int px = x(u, v), pz = z(u, v), g = ground(px, pz);
			if (top == null) { // the edge: only what hangs over
				for (int k = g; k > y + 1; k--) Works.this.set(px, k, pz, Blocks.AIR);
				return;
			}
			for (int k = Math.max(g, y) + 20; k >= y; k--) if (!w.getBlockState(at.set(px, k, pz)).isAir()) Works.this.set(px, k, pz, Blocks.AIR);
			for (int k = y - 2; k > y - 24 && (soft(px, k, pz) || wet(px, k, pz)); k--) Works.this.set(px, k, pz, Blocks.DIRT);
			Works.this.set(px, y - 1, pz, top);
		}

		/** The direction that points along v. */
		private Direction side(int v) {
			return along ? v > 0 ? Direction.SOUTH : Direction.NORTH : v > 0 ? Direction.EAST : Direction.WEST;
		}

		private Direction away(int u) {
			return along ? u * dir > 0 ? Direction.EAST : Direction.WEST : u * dir > 0 ? Direction.SOUTH : Direction.NORTH;
		}

		/** @param up which way it climbs along the line, or 0 for a bench that looks at it */
		void stairs(int u, int h, int v, Block b, int up) {
			set(u, h, v, b.getDefaultState().with(StairsBlock.FACING, up == 0 ? side(1) : away(up)));
		}

		void door(int u, int v, boolean front) {
			BlockState d = Blocks.SPRUCE_DOOR.getDefaultState().with(Properties.HORIZONTAL_FACING, side(front ? 1 : -1));
			set(u, 1, v, d);
			set(u, 2, v, d.with(Properties.DOUBLE_BLOCK_HALF, net.minecraft.block.enums.DoubleBlockHalf.UPPER));
			set(u, 3, v, Blocks.SPRUCE_PLANKS);
		}

		/** Panes know their neighbors. */
		void connect(int u0, int u1, int h0, int h1, int v0, int v1) {
			for (int u = u0; u <= u1; u++) for (int v = v0; v <= v1; v++) for (int h = h0; h <= h1; h++) {
				BlockPos p = new BlockPos(x(u, v), y + h, z(u, v));
				BlockState s = w.getBlockState(p);
				if (s.isOf(Blocks.GLASS_PANE)) w.setBlockState(p, Block.postProcessState(s, w, p), FLAGS);
			}
		}
	}

	/** Where people wait. */
	static List<BlockPos> platform(Line l, boolean end) {
		List<BlockPos> out = new ArrayList<>();
		int dir = end ? -1 : 1, base = end ? l.n - 1 : 0;
		boolean along = l.link.along();
		for (int u = 6; u <= 28; u += 2) out.add(along ? new BlockPos(l.xs[base] + u * dir, l.ys[base] + 1, l.zs[base] + 3) : new BlockPos(l.xs[base] + 3, l.ys[base] + 1, l.zs[base] + u * dir));
		return out;
	}
}
