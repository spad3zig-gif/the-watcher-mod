package com.doctornowhere.world;

import net.minecraft.block.BarrelBlock;
import net.minecraft.block.BedBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.PaneBlock;
import net.minecraft.block.TranslucentBlock;
import net.minecraft.block.enums.BedPart;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;

/** Works out where a player lives by looking at what they put there. Only ever reads blocks. */
public final class Homes {
	/** Seconds somebody has to spend in a furnished place before it counts as theirs. Sleeping there settles it at once. */
	public static final int SETTLED = 90;
	private static final int RADIUS = 12, UP = 6, DOWN = 4;

	/** Glass with a roof on one side and open air on the other. */
	public record Window(BlockPos pos, Direction out) {}

	public static final class Survey {
		public final List<BlockPos> beds = new ArrayList<>();
		public final List<BlockPos> storage = new ArrayList<>();
		public final List<BlockPos> stations = new ArrayList<>();
		public final List<BlockPos> doors = new ArrayList<>();
		public final List<BlockPos> lights = new ArrayList<>();
		public final List<Window> windows = new ArrayList<>();

		public int score() {
			return (beds.isEmpty() ? 0 : 3) + (storage.isEmpty() ? 0 : storage.size() < 3 ? 2 : 3) + (stations.isEmpty() ? 0 : 2) + (doors.isEmpty() ? 0 : 2)
					+ (windows.isEmpty() ? 0 : windows.size() < 4 ? 1 : 2) + (lights.size() < 2 ? 0 : 1);
		}

		/** Somewhere to sleep or keep things, and enough else around it that it was not just dropped there. */
		public boolean livedIn() {
			return (!beds.isEmpty() || !storage.isEmpty()) && score() >= 6;
		}
	}

	private Homes() {}

	public static boolean isGlass(BlockState s) {
		Block b = s.getBlock();
		if (!(b instanceof PaneBlock) && !(b instanceof TranslucentBlock)) return false;
		String id = Registries.BLOCK.getId(b).getPath();
		return id.contains("glass") && !id.startsWith("tinted");
	}

	public static Survey survey(World w, BlockPos middle) {
		Survey s = new Survey();
		for (BlockPos p : BlockPos.iterateOutwards(middle, RADIUS, Math.max(UP, DOWN), RADIUS)) {
			if (p.getY() > middle.getY() + UP || p.getY() < middle.getY() - DOWN || !w.isChunkLoaded(p.getX() >> 4, p.getZ() >> 4)) continue;
			BlockState b = w.getBlockState(p);
			if (b.isAir()) continue;
			Block k = b.getBlock();
			if (k instanceof BedBlock) {
				if (b.get(BedBlock.PART) == BedPart.HEAD) s.beds.add(p.toImmutable());
			} else if (k instanceof ChestBlock || k instanceof BarrelBlock) s.storage.add(p.toImmutable());
			else if (k instanceof DoorBlock) {
				if (b.get(DoorBlock.HALF) == DoubleBlockHalf.LOWER) s.doors.add(p.toImmutable());
			} else if (b.isOf(Blocks.CRAFTING_TABLE) || b.isOf(Blocks.FURNACE) || b.isOf(Blocks.SMOKER) || b.isOf(Blocks.BLAST_FURNACE) || b.isOf(Blocks.ENCHANTING_TABLE) || b.isIn(BlockTags.ANVIL)) s.stations.add(p.toImmutable());
			else if (isGlass(b)) {
				Window v = window(w, p.toImmutable());
				if (v != null) s.windows.add(v);
			} else if (b.getLuminance() > 9 && b.getFluidState().isEmpty()) s.lights.add(p.toImmutable());
		}
		return s;
	}

	public static Window window(World w, BlockPos glass) {
		for (Direction d : Direction.Type.HORIZONTAL) {
			BlockPos out = glass.offset(d), in = glass.offset(d.getOpposite());
			if (passable(w, out) && passable(w, in) && roofed(w, in) && (!roofed(w, out) || !roofed(w, out.offset(d)) && passable(w, out.offset(d)))) return new Window(glass, d);
		}
		return null;
	}

	private static boolean passable(World w, BlockPos p) {
		return w.getBlockState(p).getCollisionShape(w, p).isEmpty();
	}

	/** Leaves do not count as a roof, so a tree in the garden does not hide the window behind it. */
	public static boolean roofed(World w, BlockPos p) {
		return w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, p.getX(), p.getZ()) > p.getY() + 1;
	}

	/** The settled home around a point, or null. */
	public static HorrorSave.Home at(HorrorSave.PlayerData d, World w, BlockPos p, int reach) {
		String dim = w.getRegistryKey().getValue().toString();
		HorrorSave.Home best = null;
		double least = reach * (double) reach;
		for (HorrorSave.Home h : d.homes) {
			if (h.seconds < SETTLED || !h.dimension.equals(dim) || Math.abs(h.y - p.getY()) > Math.max(12, reach / 2)) continue;
			double q = (h.x - p.getX()) * (double) (h.x - p.getX()) + (h.z - p.getZ()) * (double) (h.z - p.getZ());
			if (q <= least) {
				least = q;
				best = h;
			}
		}
		return best;
	}

	/**
	 * Notes that a player is spending time somewhere.
	 *
	 * @return the home if this is the moment it became one, otherwise null
	 */
	public static HorrorSave.Home notice(HorrorSave.PlayerData d, ServerPlayerEntity p, int seconds) {
		World w = p.getEntityWorld();
		Survey s = survey(w, p.getBlockPos());
		if (!s.livedIn()) return null;
		String dim = w.getRegistryKey().getValue().toString();
		BlockPos at = s.beds.isEmpty() ? p.getBlockPos() : s.beds.get(0);
		HorrorSave.Home h = null;
		for (HorrorSave.Home o : d.homes) if (o.dimension.equals(dim) && at.getSquaredDistance(o.x, o.y, o.z) < 24 * 24) h = o;
		if (h == null) {
			h = new HorrorSave.Home(dim, at.getX(), at.getY(), at.getZ());
			d.homes.add(h);
			if (d.homes.size() > 6) d.homes.remove(d.homes.stream().min(java.util.Comparator.comparingLong(o -> o.seconds)).orElseThrow());
		} else if (!s.beds.isEmpty()) {
			h.x = at.getX();
			h.y = at.getY();
			h.z = at.getZ();
		}
		boolean before = h.seconds >= SETTLED;
		h.seconds += seconds;
		return !before && h.seconds >= SETTLED ? h : null;
	}
}
