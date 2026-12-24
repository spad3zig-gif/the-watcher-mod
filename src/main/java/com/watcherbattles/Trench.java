package com.watcherbattles;

import com.doctornowhere.block.ModBlocks;
import com.doctornowhere.item.ModItems;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.WarMap;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.LanternBlock;
import net.minecraft.block.entity.BarrelBlockEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * The ground on one side of a town, dug up. Everything is laid out along an arc round the town: s is how far along it, to the
 * right of the way they come from, and d is how far out from the middle of the front trench, towards them. Only plain ground
 * is ever touched: whatever somebody has built there stays, and the trench goes round it.
 */
public final class Trench {
	/** What is remembered about one, so the next battle there does not dig it all again. */
	public static final class Saved {
		public int site;
		public double from;
		public int half;
		public List<int[]> posts = new ArrayList<>(), covers = new ArrayList<>(), gather = new ArrayList<>(), guns = new ArrayList<>();
		public int[] flag;
		public boolean dug;
	}

	/** How far beyond the wall the front trench is, and how far beyond that the other one. */
	static final double OUT = 26, ACROSS = 38;
	/** How far behind each line the trucks go. */
	static final double TRACK = 14;
	private static final int NONE = 0, FLOOR = 1, STEP = 2, BAG = 3, BACK = 4, ROOM = 5, DOOR = 6;
	private static final int QUIET = Block.NOTIFY_LISTENERS | Block.FORCE_STATE;

	private record Job(BlockPos at, BlockState state, List<ItemStack> inside) {}

	final ServerWorld w;
	final WarMap.Site site;
	final double from, front;
	final int half;
	final boolean both;
	public final Saved saved;
	private final Deque<Job> jobs = new ArrayDeque<>();
	private final Map<Long, Integer> heights = new HashMap<>();
	private final Map<Long, Boolean> trees = new HashMap<>();
	private final Random r;

	Trench(ServerWorld w, WarMap.Site site, double from, int soldiers, Saved saved) {
		this.w = w;
		this.site = site;
		this.from = saved.dug ? saved.from : from;
		this.saved = saved;
		front = site.size().radius + OUT;
		half = saved.dug && saved.half > 0 ? saved.half : site.size() == WarMap.Size.VILLAGE ? 14 : (site.size() == WarMap.Size.CITY ? 28 : 34) + soldiers / 6;
		both = site.size() != WarMap.Size.VILLAGE;
		r = new Random(site.seed() + (long) (this.from * 100));
	}

	// ---------------------------------------------------------------- where things are

	/** Somewhere on the field, at the height of whatever is on the ground there. */
	public Vec3d at(double s, double d) {
		double a = from + s / front, q = front + d;
		int x = MathHelper.floor(site.x() + 0.5 + Math.cos(a) * q), z = MathHelper.floor(site.z() + 0.5 + Math.sin(a) * q);
		return new Vec3d(x + 0.5, w.isChunkLoaded(x >> 4, z >> 4) ? w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z) : 64, z + 0.5);
	}

	/** Along the arc, and out from the front trench. */
	public double[] where(double x, double z) {
		double dx = x - site.x() - 0.5, dz = z - site.z() - 0.5;
		return new double[]{MathHelper.wrapDegrees(Math.toDegrees(Math.atan2(dz, dx) - from)) * Math.PI / 180 * front, Math.hypot(dx, dz) - front};
	}

	/** Two sandbags, and a gap. */
	private static boolean bag(int along) {
		return Math.floorMod(along, 3) != 0;
	}

	private static double zig(double s) {
		return Math.floorMod((int) Math.floor((s + 200) / 8), 2) == 0 ? 0 : 3;
	}

	/** What the trench is at a point: e runs from its back edge to the side they fire over. */
	private static int section(double s, double d, double half, boolean ways) {
		if (Math.abs(s) > half) return NONE;
		double u = (s + 200) % 8, bend = Math.min(u, 8 - u);
		if (bend < 1.0 && d >= 0 && d < 5) return FLOOR;
		double e = d - zig(s);
		int along = MathHelper.floor(s);
		if (e >= 0 && e < 2) return FLOOR;
		if (bend < 1.0) return d >= 5 && d < 6 ? BAG : d >= -1 && d < 0 ? BACK : NONE;
		if (e >= 2 && e < 3) return STEP;
		if (e >= 3 && e < 4) return BAG;
		if (e >= -1 && e < 0) return ways && Math.floorMod(along, 12) == 5 ? STEP : BACK;
		return NONE;
	}

	private int kind(double s, double d) {
		int k = section(s, d, half, true);
		if (k == FLOOR || k == STEP) return k;
		if (both) {
			for (int side = -1; side <= 1; side += 2) { // ways back towards town, never straight
				double c = side * 12 + 1.6 * Math.sin(d * 0.55);
				if (Math.abs(s - c) < 1.0 && d < 0.5 && d > -8) return d < -7 ? STEP : FLOOR;
				double room = side * half * 0.62;
				if (Math.abs(s - room) < 0.75 && d < zig(s) && d >= -1.6) return DOOR;
				if (Math.abs(s - room) < 2.6 && d < -1.4 && d >= -5.8) return ROOM;
			}
			int m = section(s, ACROSS - d, half * 0.8, true); // theirs faces the other way
			if (m != NONE) return m;
		}
		return k;
	}

	// ---------------------------------------------------------------- the ground

	private static boolean plain(BlockState s) {
		return s.isIn(BlockTags.DIRT) || s.isIn(BlockTags.SAND) || s.isIn(BlockTags.BASE_STONE_OVERWORLD) || s.isIn(BlockTags.TERRACOTTA) || s.isOf(Blocks.GRAVEL) || s.isOf(Blocks.CLAY) || s.isOf(Blocks.SNOW_BLOCK) || s.isOf(Blocks.SANDSTONE) || s.isOf(Blocks.RED_SANDSTONE) || s.isOf(Blocks.MUD) || s.isOf(Blocks.MOSS_BLOCK);
	}

	private static boolean loose(BlockState s) {
		return s.isAir() || s.isReplaceable() && s.getFluidState().isEmpty() || s.isIn(BlockTags.FLOWERS) || leaf(s) || s.isOf(Blocks.SNOW) || s.isIn(BlockTags.SAPLINGS) || s.isOf(Blocks.BROWN_MUSHROOM) || s.isOf(Blocks.RED_MUSHROOM) || s.isOf(Blocks.SWEET_BERRY_BUSH) || s.isOf(Blocks.SUGAR_CANE) || s.isOf(Blocks.CACTUS);
	}

	private static boolean leaf(BlockState s) {
		return s.isIn(BlockTags.LEAVES) && !(s.contains(Properties.PERSISTENT) && s.get(Properties.PERSISTENT)); // the others were put there by somebody
	}

	/** Whether that is a tree, and not the corner of a log cabin. */
	private boolean tree(int x, int z) {
		return trees.computeIfAbsent((long) x << 32 ^ z & 0xFFFFFFFFL, k -> {
			for (int i = -2; i <= 2; i++) for (int j = -2; j <= 2; j++) {
				if (!w.isChunkLoaded(x + i >> 4, z + j >> 4)) continue;
				BlockPos.Mutable p = new BlockPos.Mutable(x + i, w.getTopY(Heightmap.Type.MOTION_BLOCKING, x + i, z + j) - 1, z + j);
				for (int n = 0; n < 14; n++, p.move(0, -1, 0)) if (leaf(w.getBlockState(p))) return true;
			}
			return false;
		});
	}

	private boolean gone(BlockState s, int x, int z) {
		return loose(s) || s.isIn(BlockTags.LOGS) && tree(x, z);
	}

	/** The highest block of plain ground, or a very low number where nobody should dig. */
	private int ground(int x, int z) {
		return heights.computeIfAbsent((long) x << 32 ^ z & 0xFFFFFFFFL, k -> {
			BlockPos.Mutable p = new BlockPos.Mutable(x, w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z), z);
			for (int i = 0; i < 26; i++) {
				BlockState s = w.getBlockState(p);
				if (plain(s)) return p.getY();
				if (!gone(s, x, z)) return -999; // water, a road, or something that belongs to somebody
				p.move(0, -1, 0);
			}
			return -999;
		});
	}

	/** A place for the camera with nothing between it and what it is looking at, straight up from where it was meant to be. */
	static Vec3d eye(ServerWorld w, Vec3d at, Vec3d look) {
		for (int up = 0; up <= 18; up += 2) {
			Vec3d v = at.add(0, up, 0);
			BlockPos b = BlockPos.ofFloored(v);
			if (!w.isChunkLoaded(b.getX() >> 4, b.getZ() >> 4)) return at;
			if (!w.getBlockState(b).isAir() || !w.getBlockState(b.up()).isAir()) continue;
			Vec3d d = look.subtract(v);
			Vec3d to = v.add(d.multiply(Math.min(1, 16 / Math.max(1, d.length())))); // only what would fill the picture
			if (w.raycast(new net.minecraft.world.RaycastContext(v, to, net.minecraft.world.RaycastContext.ShapeType.VISUAL, net.minecraft.world.RaycastContext.FluidHandling.NONE, net.minecraft.block.ShapeContext.absent())).getType() == net.minecraft.util.hit.HitResult.Type.MISS) return v;
		}
		return at.add(0, 10, 0);
	}

	/** Whether every bit of it is loaded. */
	boolean ready() {
		for (double s = -half - 14; s <= half + 14; s += 8) for (double d = -18; d <= (both ? ACROSS : 30) + 18; d += 8) {
			double a = from + s / front, q = front + d;
			if (!w.isChunkLoaded((int) Math.floor(site.x() + Math.cos(a) * q) >> 4, (int) Math.floor(site.z() + Math.sin(a) * q) >> 4)) return false;
		}
		return true;
	}

	/** How good the ground is on this side of town, from 0 to 1. */
	double score() {
		if (saved.dug) return stands() ? 2 : 0;
		if (!ready()) return 0;
		double bad = 0, all = 0, sum = 0;
		List<Integer> hs = new ArrayList<>();
		for (double d : both ? new double[]{-TRACK, -5, 0, 2, 5, 11, 17, 24, 31, ACROSS - 2, ACROSS + 1, ACROSS + TRACK} : new double[]{-TRACK, 0, 2, 5, 11, 17, 24, 30, 30 + TRACK}) {
			int last = -999;
			for (double s = -half; s <= half; s += 2) {
				double a = from + s / front, q = front + d;
				int g = ground(MathHelper.floor(site.x() + 0.5 + Math.cos(a) * q), MathHelper.floor(site.z() + 0.5 + Math.sin(a) * q));
				double k = d >= 0 && d < 5 ? 2 : 1; // the trench itself matters most
				all += k;
				if (g < -900) bad += k;
				else {
					hs.add(g);
					sum += g;
					if (last > -900 && Math.abs(g - last) > 2) bad += k * 0.7;
				}
				last = g;
			}
		}
		if (hs.isEmpty()) return 0;
		double mean = sum / hs.size(), off = 0;
		for (int g : hs) off += Math.max(0, Math.abs(g - mean) - 4);
		return Math.max(0, 1 - bad / all - off / hs.size() * 0.06);
	}

	private void set(int x, int y, int z, BlockState s) {
		jobs.add(new Job(new BlockPos(x, y, z), s, null));
	}

	/** Takes away what is above the ground there: grass, and the odd tree. */
	private void clear(int x, int g, int z) {
		int top = Math.min(g + 26, w.getTopY(Heightmap.Type.WORLD_SURFACE, x, z)); // with the snow on the leaves
		for (int y = g + 1; y < Math.max(g + 2, top); y++) {
			BlockState s = w.getBlockState(new BlockPos(x, y, z));
			if (s.isAir()) continue;
			if (!gone(s, x, z)) break;
			set(x, y, z, Blocks.AIR.getDefaultState());
		}
	}

	// ---------------------------------------------------------------- digging

	/** Works out every block. @return false if the ground is no good for it */
	boolean survey(Faction defender) {
		if (saved.dug) {
			flag(defender);
			return true;
		}
		for (List<int[]> l : List.of(saved.posts, saved.covers, saved.gather, saved.guns)) l.clear(); // it may have been filled in
		Map<Long, int[]> cells = new HashMap<>();
		int good = 0, bad = 0;
		double far = both ? ACROSS + 7 : 8;
		int reach = (int) Math.ceil(front + far);
		for (int x = site.x() - reach; x <= site.x() + reach; x++) for (int z = site.z() - reach; z <= site.z() + reach; z++) {
			double[] q = where(x + 0.5, z + 0.5);
			if (Math.abs(q[0]) > half + 2 || q[1] < -9 || q[1] > far) continue;
			int k = kind(q[0], q[1]);
			if (k == NONE) continue;
			int g = ground(x, z);
			if (k == FLOOR || k == STEP) {
				if (g < -900) bad++;
				else good++;
			}
			if (g > -900) cells.put((long) x << 32 ^ z & 0xFFFFFFFFL, new int[]{x, z, k, g, (int) Math.floor(q[0] * 10), (int) Math.floor(q[1] * 10)});
		}
		for (int[] c : cells.values()) if (c[2] == FLOOR) { // nobody digs a trench up a cliff
			int[] n = cells.get((long) (c[0] + 1) << 32 ^ c[1] & 0xFFFFFFFFL), o = cells.get((long) c[0] << 32 ^ (c[1] + 1) & 0xFFFFFFFFL);
			if (n != null && Math.abs(n[3] - c[3]) > 1 || o != null && Math.abs(o[3] - c[3]) > 1) bad++;
		}
		if (good < 40 || bad > good * 0.45) return false;
		saved.from = from;
		saved.half = half;
		Set<Integer> manned = new HashSet<>(), kept = new HashSet<>();
		List<int[]> covered = new ArrayList<>(), open = new ArrayList<>();
		BlockState slab = Blocks.SPRUCE_SLAB.getDefaultState(), air = Blocks.AIR.getDefaultState(), plank = Blocks.SPRUCE_PLANKS.getDefaultState(), post = Blocks.SPRUCE_LOG.getDefaultState();
		for (int[] c : cells.values()) {
			int x = c[0], z = c[1], k = c[2], g = c[3];
			double s = c[4] / 10.0, d = c[5] / 10.0;
			int along = MathHelper.floor(s);
			boolean theirs = d > ACROSS / 2;
			if (k != BAG && k != BACK) clear(x, g, z);
			switch (k) {
				case FLOOR, DOOR -> {
					set(x, g, z, air);
					set(x, g - 1, z, k == FLOOR ? slab : air); // half a block, so that the step above it can be higher
					if (k == DOOR) set(x, g - 2, z, d < -0.8 ? air : Blocks.COARSE_DIRT.getDefaultState());
					set(x, g - (k == DOOR && d < -0.8 ? 3 : 2), z, Math.floorMod(along, 4) < 3 ? plank : Blocks.COARSE_DIRT.getDefaultState());
					if (k == FLOOR && kept.add((theirs ? 1000 : 0) + Math.floorDiv(along, 2))) (theirs ? saved.gather : saved.covers).add(new int[]{x, g - 1, z, along});
				}
				case STEP -> {
					set(x, g, z, slab); // their eyes are just over the sandbags, and not much else is
					set(x, g + 1, z, air);
					set(x, g - 1, z, r.nextInt(3) == 0 ? Blocks.COARSE_DIRT.getDefaultState() : plank);
					double e = (theirs ? ACROSS - d : d) - zig(s);
					if (!theirs && e >= 2) {
						double a = Math.atan2(z - site.z(), x - site.x());
						int[] o = cells.get((long) (x + (int) Math.round(Math.cos(a))) << 32 ^ z + (int) Math.round(Math.sin(a)) & 0xFFFFFFFFL);
						(o != null && o[2] == BAG && bag(MathHelper.floor(o[4] / 10.0)) ? covered : open).add(new int[]{x, g, z, along});
					}
				}
				case BAG -> {
					clear(x, g, z);
					if (bag(along)) set(x, g + 1, z, ModBlocks.SANDBAGS.getDefaultState());
				}
				case BACK -> {
					if (Math.floorMod(along, 14) == 3) {
						clear(x, g, z);
						if (kept.add(5000 + (theirs ? 1000 : 0) + Math.floorDiv(along, 14))) set(x, g + 1, z, Blocks.LANTERN.getDefaultState());
					} else if (r.nextInt(5) == 0) {
						clear(x, g, z);
						set(x, g + 1, z, ModBlocks.SANDBAGS.getDefaultState());
					}
				}
				case ROOM -> {
					set(x, g, z, plank);
					set(x, g + 1, z, r.nextInt(4) == 0 ? air : ModBlocks.SANDBAGS.getDefaultState());
					set(x, g - 1, z, air);
					set(x, g - 2, z, air);
					set(x, g - 3, z, plank);
				}
				default -> { }
			}
			// boards to keep the sides from falling in
			if (k == FLOOR || k == ROOM || k == DOOR) for (int i = 0; i < 4; i++) {
				int nx = x + (i == 0 ? 1 : i == 1 ? -1 : 0), nz = z + (i == 2 ? 1 : i == 3 ? -1 : 0);
				int[] n = cells.get((long) nx << 32 ^ nz & 0xFFFFFFFFL);
				if (n != null && n[2] != BAG && n[2] != BACK) continue;
				int ng = ground(nx, nz);
				if (ng < -900) continue;
				BlockState b = Math.floorMod(nx + nz, 4) == 0 ? post : plank;
				for (int y = g - (k == FLOOR ? 1 : 2); y <= Math.min(ng, g - (k == ROOM ? 1 : 0)); y++) if (plain(w.getBlockState(new BlockPos(nx, y, nz)))) set(nx, y, nz, b);
			}
		}
		for (List<int[]> l : List.of(covered, open)) for (int[] p : l) if (manned.add(Math.floorDiv(p[3], 2))) saved.posts.add(p); // behind a sandbag wherever there is one
		saved.posts.sort((a, b) -> Integer.compare(Math.abs(a[3]), Math.abs(b[3])));
		if (both) furnish(cells);
		// a gun at each end of the middle, where two of the riflemen would have stood
		for (int side = -1; side <= 1; side += 2) {
			int[] best = null;
			for (int[] p : saved.posts) if (best == null || Math.abs(p[3] - side * half * 0.35) < Math.abs(best[3] - side * half * 0.35)) best = p;
			if (best != null && saved.posts.size() > 6) {
				saved.posts.remove(best);
				saved.guns.add(best);
			}
		}
		Vec3d f = at(0, -2.5);
		int fg = ground((int) Math.floor(f.x), (int) Math.floor(f.z));
		if (fg > -900) {
			saved.flag = new int[]{(int) Math.floor(f.x), fg + 1, (int) Math.floor(f.z)};
			for (int i = 0; i < 6; i++) set(saved.flag[0], fg + 1 + i, saved.flag[2], Blocks.SPRUCE_FENCE.getDefaultState());
			flag(defender);
		}
		field();
		road(-TRACK);
		road((both ? ACROSS : 30) + TRACK);
		return true;
	}

	private void furnish(Map<Long, int[]> cells) {
		for (int side = -1; side <= 1; side += 2) {
			double room = side * half * 0.62;
			int[] a = null, b = null;
			for (int[] c : cells.values()) if (c[2] == ROOM) {
				double s = c[4] / 10.0 - room, d = c[5] / 10.0;
				if (Math.abs(s) > 3) continue;
				if (a == null || s * 1.0 - d > a[4] / 10.0 - room - a[5] / 10.0) a = c;
				if (b == null || -s - d > -(b[4] / 10.0 - room) - b[5] / 10.0) b = c;
			}
			if (a == null || b == null) continue;
			List<ItemStack> in = new ArrayList<>(List.of(new ItemStack(ModItems.ROUNDS, 8 + r.nextInt(16)), new ItemStack(ModItems.BANDAGE, 1 + r.nextInt(3)), new ItemStack(Items.BREAD, 2 + r.nextInt(4))));
			if (r.nextBoolean()) in.add(new ItemStack(ModItems.PAINKILLERS));
			if (r.nextInt(3) == 0) in.add(new ItemStack(ModItems.SPLINT));
			jobs.add(new Job(new BlockPos(a[0], a[3] - 2, a[1]), Blocks.BARREL.getDefaultState(), in));
			set(b[0], b[3] - 1, b[1], Blocks.LANTERN.getDefaultState().with(LanternBlock.HANGING, true));
		}
	}

	/** Between the two lines: wire, holes, and what is left of the trees. */
	private void field() {
		int end = both ? 30 : 26;
		// what shells leave of a wood
		int reach = (int) Math.ceil(front + end + 31);
		for (int x = site.x() - reach; x <= site.x() + reach; x++) for (int z = site.z() - reach; z <= site.z() + reach; z++) {
			double[] q = where(x + 0.5, z + 0.5);
			if (Math.abs(q[0]) > half + 9 || q[1] < -TRACK - 5 || q[1] > end + 30) continue;
			int g = ground(x, z);
			if (g < -900) continue;
			int top = Math.min(g + 30, w.getTopY(Heightmap.Type.WORLD_SURFACE, x, z));
			if (top <= g + 2 || !tree(x, z)) continue;
			boolean trunk = w.getBlockState(new BlockPos(x, g + 1, z)).isIn(BlockTags.LOGS);
			boolean between = q[1] > 6 && q[1] < (both ? ACROSS - 6 : end);
			int keep = trunk ? !between ? r.nextInt(2) : r.nextInt(3) == 0 ? 3 + r.nextInt(4) : r.nextInt(3) : 0;
			for (int y = g + 1 + keep; y < top; y++) {
				BlockState s = w.getBlockState(new BlockPos(x, y, z));
				if (leaf(s) || s.isIn(BlockTags.LOGS) || s.isOf(Blocks.VINE) || s.isOf(Blocks.SNOW) && y > g + 1) set(x, y, z, Blocks.AIR.getDefaultState());
			}
		}
		for (double d : new double[]{9.5, 12}) for (double s = -half - 3; s <= half + 3; s += 0.7) {
			if (Math.floorMod(MathHelper.floor(s), 11) < 2 || r.nextInt(7) == 0) continue; // they leave ways through, for themselves
			Vec3d p = at(s, d);
			int x = MathHelper.floor(p.x), z = MathHelper.floor(p.z), g = ground(x, z);
			if (g > -900 && loose(w.getBlockState(new BlockPos(x, g + 1, z)))) set(x, g + 1, z, ModBlocks.BARBED_WIRE.getDefaultState());
		}
		for (int i = 0, n = half / 2; i < n; i++) {
			Vec3d c = at(r.nextDouble() * 2 * half - half, 15 + r.nextDouble() * (end - 15));
			double size = 1.7 + r.nextDouble() * 1.6;
			for (int x = (int) Math.floor(c.x - size); x <= c.x + size; x++) for (int z = (int) Math.floor(c.z - size); z <= c.z + size; z++) {
				double q = Math.hypot(x + 0.5 - c.x, z + 0.5 - c.z) / size;
				int g = ground(x, z);
				if (q > 1 || g < -900) continue;
				int deep = (int) Math.round((size > 2.4 ? 2.3 : 1.4) * (1 - q * q));
				if (deep > 0) clear(x, g, z);
				for (int k = 0; k < deep; k++) set(x, g - k, z, Blocks.AIR.getDefaultState());
				BlockState bottom = (r.nextInt(5) == 0 ? Blocks.GRAVEL : r.nextInt(3) == 0 ? Blocks.ROOTED_DIRT : Blocks.COARSE_DIRT).getDefaultState();
				if (!bottom.isOf(Blocks.GRAVEL) || w.getBlockState(new BlockPos(x, g - deep - 1, z)).isOpaqueFullCube()) set(x, g - deep, z, bottom);
			}
		}
		for (int i = 0; i < 5; i++) {
			Vec3d c = at(r.nextDouble() * 2 * half - half, 14 + r.nextDouble() * (end - 14));
			int x = MathHelper.floor(c.x), z = MathHelper.floor(c.z), g = ground(x, z), tall = 2 + r.nextInt(3);
			if (g < -900 || !loose(w.getBlockState(new BlockPos(x, g + 1, z))) || tree(x, z)) continue;
			for (int k = 1; k <= tall; k++) set(x, g + k, z, Blocks.STRIPPED_DARK_OAK_LOG.getDefaultState());
		}
	}

	/** Ruts, where the trucks have been. */
	private void road(double d) {
		Set<Long> seen = new HashSet<>();
		for (double s = -48; s <= 48; s += 0.5) for (double e = -4; e <= 4; e += 0.5) {
			Vec3d p = at(s, d + e);
			int x = MathHelper.floor(p.x), z = MathHelper.floor(p.z), g = ground(x, z);
			if (g < -900 || !seen.add((long) x << 32 ^ z & 0xFFFFFFFFL)) continue;
			clear(x, g, z);
			double k = Math.abs(e);
			if (k <= 2 && r.nextInt(6) > 0) set(x, g, z, (k > 0.4 && k < 1.6 ? r.nextInt(4) == 0 ? Blocks.PACKED_MUD : Blocks.COARSE_DIRT : r.nextInt(3) == 0 ? Blocks.ROOTED_DIRT : Blocks.COARSE_DIRT).getDefaultState());
		}
	}

	/** The place in a list that is nearest to s, or a spot on open ground when there is none. */
	Vec3d near(List<int[]> places, double s, double d) {
		int[] best = null;
		for (int[] p : places) if (best == null || Math.abs(p[3] - s) < Math.abs(best[3] - s)) best = p;
		return best == null ? at(s, d) : new Vec3d(best[0] + 0.5, best[1] + 0.5, best[2] + 0.5);
	}

	/** Whose trench it is, for anybody who can see the pole. */
	void flag(Faction f) {
		if (saved.flag == null) return;
		BlockState cloth = f.style.cloth().getDefaultState();
		Vec3d o = at(1.5, -2.5);
		int dx = Math.abs(o.x - saved.flag[0] - 0.5) > Math.abs(o.z - saved.flag[2] - 0.5) ? (int) Math.signum(o.x - saved.flag[0] - 0.5) : 0, dz = dx != 0 ? 0 : o.z > saved.flag[2] + 0.5 ? 1 : -1;
		for (int i = 1; i <= 2; i++) for (int k = 4; k <= 5; k++) set(saved.flag[0] + dx * i, saved.flag[1] + k, saved.flag[2] + dz * i, cloth);
	}

	/** Puts down so many blocks. @return whether that was the last of it */
	boolean dig(int most) {
		for (int i = 0; i < most && !jobs.isEmpty(); i++) {
			Job j = jobs.poll();
			if (!w.isChunkLoaded(j.at.getX() >> 4, j.at.getZ() >> 4)) continue;
			if (w.getBlockState(j.at) != j.state) w.setBlockState(j.at, j.state, QUIET);
			if (j.inside != null && w.getBlockEntity(j.at) instanceof BarrelBlockEntity b) for (int k = 0; k < j.inside.size(); k++) b.setStack(k * 5 + 2, j.inside.get(k));
		}
		if (jobs.isEmpty()) saved.dug = true;
		return jobs.isEmpty();
	}

	/** Has anybody filled it in, or built over it? */
	boolean stands() {
		int open = 0, all = 0;
		for (int[] p : saved.posts) {
			all++;
			BlockPos b = new BlockPos(p[0], p[1], p[2]);
			if (!w.getBlockState(b).isOpaqueFullCube() && w.getBlockState(b.up()).getCollisionShape(w, b.up()).isEmpty()) open++;
		}
		return all > 3 && open > all * 0.6;
	}
}
