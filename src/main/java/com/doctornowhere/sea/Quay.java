package com.doctornowhere.sea;

import com.doctornowhere.block.ModBlocks;
import com.doctornowhere.campaign.Growth;
import com.doctornowhere.mission.Estates;
import com.doctornowhere.war.Loot;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.StairsBlock;
import net.minecraft.block.entity.LootableContainerBlockEntity;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.block.enums.SlabType;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;

import java.util.List;
import java.util.Random;

/** Stone where the land ends, a pier, a crane, a shed that smells of fish, a light, and a path to the gate. */
final class Quay {
	private static final int FLAGS = Block.NOTIFY_LISTENERS | Block.FORCE_STATE, Y = Waters.LEVEL;
	static final int PARTS = 9;

	final Waters.Harbor h;
	private final ServerWorld w;
	private final War war;
	private final Random r;
	private final BlockPos.Mutable at = new BlockPos.Mutable();

	Quay(War war, Waters.Harbor h) {
		this.war = war;
		this.h = h;
		w = war.world;
		r = new Random(WarMap.mix(war.map.seed + 811, h.x(), h.z()));
	}

	/** u: out along the pier, v: across it, to the side where the ships lie. */
	BlockPos pos(int u, int up, int v) {
		return new BlockPos(h.x() + h.dx() * u - h.dz() * v * h.side(), Y + 1 + up, h.z() + h.dz() * u + h.dx() * v * h.side());
	}

	Vec3d spot(double u, double up, double v) {
		return new Vec3d(h.px(u, v), Y + 1 + up, h.pz(u, v));
	}

	private void set(int u, int up, int v, BlockState s) {
		w.setBlockState(pos(u, up, v), s, FLAGS);
	}

	private void set(int u, int up, int v, Block b) {
		set(u, up, v, b.getDefaultState());
	}

	/** Out to sea, or across to the ships. */
	private Direction out() {
		return Direction.getFacing(h.dx(), 0, h.dz());
	}

	private Direction ships() {
		return Direction.getFacing(-h.dz() * h.side(), 0, h.dx() * h.side());
	}

	boolean ready() {
		for (int u = -40; u <= h.length() + 10; u += 10) for (int v = -20; v <= 20; v += 10) {
			BlockPos p = pos(u, 0, v);
			if (!w.isChunkLoaded(p.getX() >> 4, p.getZ() >> 4)) return false;
		}
		return true;
	}

	/** Whether somebody has already built here. */
	boolean taken() {
		int odd = 0;
		for (int u = -18; u <= h.length(); u += 4) for (int v = -12; v <= 12; v += 4) {
			BlockPos p = pos(u, 0, v);
			if (Estates.at(p.getX(), p.getZ()) != null) return true;
			if (w.getChunk(p.getX() >> 4, p.getZ() >> 4).getInhabitedTime() < 20 * 60 * 25) continue;
			for (int k = -1; k < 6; k++) {
				BlockState s = w.getBlockState(p.up(k));
				if (!s.isAir() && s.getFluidState().isEmpty() && !Growth.natural(s)) odd++;
			}
		}
		return odd > 4;
	}

	private boolean soft(BlockState s) {
		return s.isAir() || s.isReplaceable() || !s.getFluidState().isEmpty() || s.isIn(BlockTags.LEAVES) || s.isIn(BlockTags.LOGS) || !s.isOpaqueFullCube();
	}

	private void legs(int u, int v, Block b) {
		for (int k = -2; k > -40; k--) {
			BlockPos p = pos(u, k, v);
			if (!soft(w.getBlockState(p))) break;
			w.setBlockState(p, b.getDefaultState(), FLAGS);
		}
	}

	/** One part at a time. */
	void build(int part) {
		switch (part) {
			case 0, 1 -> ground(part == 0 ? -20 : -9, part == 0 ? -10 : 0);
			case 2 -> pier();
			case 3 -> crane();
			case 4 -> shed();
			case 5 -> light();
			case 6 -> yard();
			case 7 -> path();
			default -> office();
		}
	}

	private void ground(int from, int to) {
		for (int u = from; u <= to; u++) for (int v = -14; v <= 14; v++) {
			boolean edge = u < -17 || Math.abs(v) > 12;
			BlockPos p = pos(u, 0, v);
			int g = w.getTopY(Heightmap.Type.WORLD_SURFACE, p.getX(), p.getZ());
			int over = edge ? Math.max(0, Math.max(-17 - u, Math.abs(v) - 12) * 2 - 1) : 0;
			for (int y = Math.max(g, Y) + 2; y > Y + over; y--) {
				at.set(p.getX(), y, p.getZ());
				if (!w.getBlockState(at).isAir()) w.setBlockState(at, Blocks.AIR.getDefaultState(), FLAGS);
			}
			for (int k = -2; k > -30; k--) {
				BlockPos q = pos(u, k, v);
				if (!soft(w.getBlockState(q))) break;
				w.setBlockState(q, (u > -2 ? Blocks.STONE_BRICKS : Blocks.STONE).getDefaultState(), FLAGS);
			}
			int k = (int) Math.floorMod(WarMap.mix(5, p.getX(), p.getZ()) >>> 9, 13L);
			set(u, -1, v, edge ? Blocks.GRASS_BLOCK : u == 0 ? Blocks.POLISHED_ANDESITE : k < 5 ? Blocks.STONE_BRICKS : k < 7 ? Blocks.CRACKED_STONE_BRICKS : k < 11 ? Blocks.COBBLESTONE : Blocks.GRAVEL);
			if (u == 0 && (v == -12 || v == 12 || Math.abs(v) == 7)) set(u, 0, v, Blocks.POLISHED_DEEPSLATE_WALL);
		}
	}

	private void pier() {
		for (int u = 1; u <= h.length(); u++) for (int v = -2; v <= 2; v++) {
			set(u, -1, v, (u * 7 + v * 3) % 17 == 0 ? Blocks.DARK_OAK_PLANKS : Blocks.SPRUCE_PLANKS);
			for (int k = 0; k < 6; k++) if (!w.getBlockState(pos(u, k, v)).isAir()) set(u, k, v, Blocks.AIR);
			if (u % 5 == 0 && Math.abs(v) == 2) {
				legs(u, v, Blocks.SPRUCE_LOG);
				if (u % 10 == 0) {
					set(u, 0, v, Blocks.SPRUCE_LOG); // to tie something to
					if (v == -2) {
						set(u, 1, v, Blocks.SPRUCE_FENCE);
						set(u, 2, v, Blocks.LANTERN);
					}
				}
			}
		}
		set(h.length(), 0, 0, Blocks.SPRUCE_FENCE);
		set(h.length(), 1, 0, Blocks.SPRUCE_FENCE);
		set(h.length(), 2, 0, Blocks.LANTERN);
		for (int k = -2; k > -5; k--) set(h.length() + 1, k, 1, Blocks.LADDER.getDefaultState().with(Properties.HORIZONTAL_FACING, out()).with(Properties.WATERLOGGED, k < -1));
		set(h.length() + 1, -1, 1, Blocks.LADDER.getDefaultState().with(Properties.HORIZONTAL_FACING, out()));
	}

	/** It has not lifted anything in a while, but it is always about to. */
	private void crane() {
		int u = Math.max(5, h.length() - 8);
		for (int k = 0; k < 9; k++) set(u, k, -1, k < 2 ? Blocks.IRON_BLOCK : Blocks.STRIPPED_SPRUCE_LOG);
		BlockState beam = Blocks.STRIPPED_SPRUCE_LOG.getDefaultState().with(Properties.AXIS, ships().getAxis());
		for (int v = -2; v <= 4; v++) set(u, 8, v, beam);
		set(u, 7, 0, Blocks.SPRUCE_FENCE);
		set(u, 7, -2, Blocks.IRON_BLOCK);
		for (int k = 7; k > 3; k--) set(u, k, 4, Blocks.IRON_CHAIN);
		set(u, 3, 4, Blocks.BARREL);
		for (int[] c : new int[][]{{-3, 0, -2}, {-3, 0, -1}, {-3, 1, -2}, {3, 0, -2}, {4, 0, -2}}) set(u + c[0], c[1], c[2], r.nextInt(3) == 0 ? Blocks.HAY_BLOCK : Blocks.BARREL);
	}

	private void fill(int u, int up, int v, Loot.Kind kind, int most) {
		set(u, up, v, Blocks.BARREL);
		if (!(w.getBlockEntity(pos(u, up, v)) instanceof LootableContainerBlockEntity c)) return;
		List<ItemStack> in = Loot.town(kind, r);
		for (int i = 0; i < Math.min(most, in.size()); i++) c.setStack((i * 7 + 2) % 27, in.get(i));
	}

	private void shed() {
		for (int u = -16; u <= -6; u++) for (int v = -12; v <= -4; v++) {
			boolean a = u == -16 || u == -6, b = v == -12 || v == -4, door = v == -4 && u >= -12 && u <= -10;
			set(u, -1, v, Blocks.SPRUCE_PLANKS);
			for (int k = 0; k < 5; k++) set(u, k, v, door && k < 3 ? Blocks.AIR : a && b ? Blocks.SPRUCE_LOG : a || b ? k == 0 ? Blocks.BRICKS : k == 3 && (u + v) % 4 == 0 ? Blocks.GLASS : Blocks.SPRUCE_PLANKS : Blocks.AIR);
			int roof = 5 + Math.min(v + 12, -4 - v) / 2;
			boolean half = (Math.min(v + 12, -4 - v) & 1) == 0;
			set(u, roof, v, Blocks.DARK_OAK_SLAB.getDefaultState().with(SlabBlock.TYPE, half ? SlabType.BOTTOM : SlabType.TOP));
			if (a) for (int k = 5; k < roof; k++) set(u, k, v, Blocks.SPRUCE_PLANKS);
		}
		set(-11, 4, -8, Blocks.LANTERN.getDefaultState().with(Properties.HANGING, true));
		set(-11, 5, -8, Blocks.SPRUCE_PLANKS);
		for (int u = -15; u <= -7; u += 2) for (int k = 0; k < 2; k++) if (r.nextInt(3) > 0) set(u, k, -11, r.nextInt(4) == 0 ? Blocks.HAY_BLOCK : r.nextInt(3) == 0 ? Blocks.DRIED_KELP_BLOCK : Blocks.BARREL);
		fill(-15, 0, -8, Loot.Kind.CONVOY, 5);
		fill(-7, 0, -8, Loot.Kind.WORKSHOP, 4);
		fill(-7, 0, -9, Loot.Kind.MARKET, 4);
	}

	/** So that nobody finds the rocks before he finds the town. */
	private void light() {
		for (int u = -5; u <= -1; u++) for (int v = 8; v <= 12; v++) {
			boolean wall = u == -5 || u == -1 || v == 8 || v == 12, corner = (u == -5 || u == -1) && (v == 8 || v == 12);
			for (int k = 0; k < 15; k++) set(u, k, v, corner && k > 1 ? Blocks.AIR : wall ? k % 6 == 5 || k == 0 ? Blocks.BRICKS : Blocks.WHITE_CONCRETE : Blocks.AIR);
			set(u, 14, v, corner ? Blocks.SPRUCE_SLAB : Blocks.SPRUCE_PLANKS);
			if (wall && !corner) set(u, 15, v, Blocks.SPRUCE_FENCE);
			boolean in = !wall;
			for (int k = 15; k < 18; k++) if (in) set(u, k, v, u == -3 && v == 10 ? k == 16 ? Blocks.SEA_LANTERN : Blocks.IRON_BLOCK : Blocks.GLASS);
			if (in) set(u, 18, v, Blocks.DARK_OAK_PLANKS);
		}
		set(-3, 19, 10, Blocks.LIGHTNING_ROD);
		for (int k = 0; k < 15; k++) set(-3, k, 11, Blocks.LADDER.getDefaultState().with(Properties.HORIZONTAL_FACING, ships().getOpposite()));
		set(-3, 14, 11, Blocks.SPRUCE_TRAPDOOR.getDefaultState().with(Properties.HORIZONTAL_FACING, ships().getOpposite()).with(Properties.BLOCK_HALF, net.minecraft.block.enums.BlockHalf.TOP));
		door(-3, 8, ships().getOpposite());
	}

	private void door(int u, int v, Direction f) {
		BlockState d = Blocks.SPRUCE_DOOR.getDefaultState().with(Properties.HORIZONTAL_FACING, f.getOpposite());
		set(u, 0, v, d);
		set(u, 1, v, d.with(Properties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
	}

	/** Nets, ropes, and whatever nobody has called for. */
	private void yard() {
		for (int i = 0; i < 9; i++) {
			int u = -15 + r.nextInt(12), v = 1 + r.nextInt(5);
			if (!w.getBlockState(pos(u, 0, v)).isAir()) continue;
			set(u, 0, v, switch (r.nextInt(4)) {
				case 0 -> Blocks.HAY_BLOCK;
				case 1 -> Blocks.DRIED_KELP_BLOCK;
				default -> Blocks.BARREL;
			});
			if (r.nextInt(3) == 0) set(u, 1, v, Blocks.BARREL);
		}
		fill(-4, 0, -9, Loot.Kind.CONVOY, 4);
		for (int u = -4; u <= -2; u++) for (int v = -7; v <= -5; v++) set(u, 0, v, (u + v & 1) == 0 ? Blocks.BROWN_CARPET : Blocks.GRAY_CARPET);
		for (int v : new int[]{-3, 3}) {
			set(-2, 0, v, Blocks.SPRUCE_FENCE);
			set(-2, 1, v, Blocks.SPRUCE_FENCE);
			set(-2, 2, v, Blocks.LANTERN);
		}
		// what sails, and when
		set(-3, 0, 4, Blocks.SPRUCE_FENCE);
		set(-3, 1, 4, Blocks.SPRUCE_FENCE);
		set(-3, 2, 4, ModBlocks.TOWN_BOARD);
		set(-5, 0, 4, Blocks.OAK_STAIRS.getDefaultState().with(StairsBlock.FACING, out().getOpposite()));
		set(-5, 0, 5, Blocks.OAK_STAIRS.getDefaultState().with(StairsBlock.FACING, out().getOpposite()));
	}

	private void office() {
		for (int u = -16; u <= -11; u++) for (int v = 7; v <= 12; v++) {
			boolean a = u == -16 || u == -11, b = v == 7 || v == 12;
			set(u, -1, v, Blocks.SPRUCE_PLANKS);
			for (int k = 0; k < 4; k++) set(u, k, v, a && b ? Blocks.SPRUCE_LOG : a || b ? k == 0 ? Blocks.STONE_BRICKS : k == 1 && (u == -13 || v == 10) ? Blocks.GLASS : Blocks.SPRUCE_PLANKS : Blocks.AIR);
			set(u, 4, v, Blocks.DARK_OAK_SLAB);
		}
		door(-14, 7, ships().getOpposite());
		set(-12, 0, 11, Blocks.LECTERN.getDefaultState().with(Properties.HORIZONTAL_FACING, ships().getOpposite()));
		set(-15, 0, 11, Blocks.FURNACE.getDefaultState().with(Properties.HORIZONTAL_FACING, ships().getOpposite()));
		set(-15, 0, 10, Blocks.OAK_STAIRS.getDefaultState().with(StairsBlock.FACING, ships()));
		set(-14, 3, 10, Blocks.LANTERN.getDefaultState().with(Properties.HANGING, true));
	}

	/** Trodden, from here to the nearest wall. */
	private void path() {
		WarMap.Site s = war.map.byId(h.site());
		double x = h.px(-18, 0), z = h.pz(-18, 0), all = Math.hypot(s.x() - x, s.z() - z), len = all - s.size().radius - 6, dx = (s.x() - x) / all, dz = (s.z() - z) / all;
		for (double d = 0; d < len; d += 0.5) for (double o = -1; o <= 1; o++) {
			int px = (int) Math.floor(x + dx * d - dz * o), pz = (int) Math.floor(z + dz * d + dx * o);
			if (!w.isChunkLoaded(px >> 4, pz >> 4)) continue;
			int g = w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, px, pz) - 1;
			for (int k = 0; k < 30 && soft(w.getBlockState(at.set(px, g, pz))) && w.getFluidState(at).isEmpty(); k++) g--;
			BlockState b = w.getBlockState(at.set(px, g, pz));
			if (!w.getFluidState(at).isEmpty()) {
				w.setBlockState(new BlockPos(px, g + (b.isOf(Blocks.WATER) ? 1 : 0), pz), Blocks.SPRUCE_PLANKS.getDefaultState(), FLAGS);
				continue;
			}
			if (!b.isIn(BlockTags.DIRT) && !b.isIn(BlockTags.SAND)) continue;
			if (!w.getBlockState(at.set(px, g + 1, pz)).isReplaceable()) continue;
			w.setBlockState(at, Blocks.AIR.getDefaultState(), FLAGS);
			w.setBlockState(at.set(px, g, pz), ((px * 31 + pz * 17 & 7) < 2 ? Blocks.COARSE_DIRT : Blocks.DIRT_PATH).getDefaultState(), FLAGS);
		}
	}
}
