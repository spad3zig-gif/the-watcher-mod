package com.doctornowhere.mission;

import com.doctornowhere.campaign.Growth;
import com.doctornowhere.war.Loot;
import com.doctornowhere.war.War;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.LootableContainerBlockEntity;
import net.minecraft.command.argument.BlockArgumentParser;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Things that are only there for as long as a mission is: tents, crates, a mast. What was there before is written down in
 * the save, and put back when nobody is looking, even if the server has been switched off in between.
 */
public final class Props {
	private static final int FLAGS = Block.NOTIFY_LISTENERS | Block.FORCE_STATE;
	private final War war;
	private final ServerWorld w;
	/** Those that belong to something else than a mission, and stay for as long as it does. */
	private static final List<Props> OTHERS = new ArrayList<>();
	private final java.util.Set<String> mine = new java.util.HashSet<>();
	public final java.util.Random r;

	public Props(War war, long seed) {
		this.war = war;
		w = war.world;
		r = new java.util.Random(seed);
	}

	private static String key(BlockPos p) {
		return p.getX() + " " + p.getY() + " " + p.getZ();
	}

	/** Never through anything that somebody may have put there. */
	public boolean put(BlockPos p, BlockState s) {
		BlockState old = w.getBlockState(p);
		String k = key(p);
		boolean ours = war.save.props.containsKey(k);
		if (!ours && (!Growth.natural(old) || !old.getFluidState().isEmpty())) return false;
		if (!ours) war.save.props.put(k, BlockArgumentParser.stringifyBlockState(old));
		mine.add(k);
		w.setBlockState(p, s, FLAGS);
		return true;
	}

	public boolean put(BlockPos p, Block b) {
		return put(p, b.getDefaultState());
	}

	public int ground(int x, int z) {
		return w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);
	}

	private BlockPos top(double x, double z) {
		int a = (int) Math.floor(x), b = (int) Math.floor(z);
		return new BlockPos(a, ground(a, b), b);
	}

	/** Trees come down before a camp goes up. The ones at the edge stay. */
	public void clearing(double x, double z, int radius) {
		int cx = (int) Math.floor(x), cz = (int) Math.floor(z);
		for (int a = -radius; a <= radius; a++) for (int b = -radius; b <= radius; b++) {
			if (a * a + b * b > radius * radius) continue;
			int g = ground(cx + a, cz + b), top = w.getTopY(Heightmap.Type.WORLD_SURFACE, cx + a, cz + b);
			for (int y = top; y >= g - 26 && y > w.getBottomY(); y--) { // the ground is under the trunks
				BlockPos p = new BlockPos(cx + a, y, cz + b);
				BlockState s = w.getBlockState(p);
				if (s.isAir()) continue;
				boolean log = s.isIn(net.minecraft.registry.tag.BlockTags.LOGS), leaf = s.isIn(net.minecraft.registry.tag.BlockTags.LEAVES);
				if (!log && !leaf && !s.isReplaceable()) break;
				if (log && w.getBlockState(p.down()).isIn(net.minecraft.registry.tag.BlockTags.DIRT) && r.nextInt(3) > 0) break; // a stump
				if (log || leaf) put(p, Blocks.AIR);
			}
		}
	}

	/** On whatever ground there is just here. */
	public BlockPos on(double x, double z, BlockState s) {
		BlockPos p = top(x, z);
		put(p, s);
		return p;
	}

	/** Cloth over a ridge, open at one end, three wide and five long. */
	public void tent(double x, double z, Direction open, Block cloth) {
		BlockPos c = top(x, z);
		Direction side = open.rotateYClockwise();
		for (int v = -2; v <= 2; v++) {
			for (int u : new int[]{-2, 2}) put(c.offset(open, v).offset(side, u), cloth);
			for (int u : new int[]{-1, 1}) put(c.offset(open, v).offset(side, u).up(), cloth);
			put(c.offset(open, v).up(2), cloth);
			for (int u = -1; u <= 1; u++) put(c.offset(open, v).offset(side, u), v == -2 ? cloth : Blocks.AIR);
		}
		put(c.offset(open, -2).up(), cloth);
		put(c.offset(open, -1).offset(side), Blocks.BROWN_CARPET);
	}

	/** Barrels and boxes, one on the other. @return where to stand to do something about them */
	public BlockPos crates(double x, double z, int n) {
		BlockPos c = top(x, z);
		Block[] of = {Blocks.BARREL, Blocks.SPRUCE_PLANKS, Blocks.BARREL, Blocks.STRIPPED_SPRUCE_LOG};
		for (int i = 0; i < n; i++) {
			BlockPos p = c.add(i % 3 - 1, 0, i / 3 % 2);
			if (i >= 6) p = p.up();
			put(p, of[r.nextInt(of.length)]);
		}
		return c;
	}

	public BlockPos barrel(double x, double z, Loot.Kind kind) {
		BlockPos p = on(x, z, Blocks.BARREL.getDefaultState());
		if (w.getBlockEntity(p) instanceof LootableContainerBlockEntity c) {
			List<ItemStack> in = Loot.town(kind, r);
			for (int i = 0; i < in.size() && i < 27; i++) c.setStack(r.nextInt(27), in.get(i));
		}
		return p;
	}

	/** A low wall all the way round, with a way in on one side. */
	public void ring(double x, double z, double radius, Block of, double gap) {
		for (int i = 0; i < radius * 7; i++) {
			double a = i / (radius * 7) * Math.PI * 2;
			if (Math.abs(Math.IEEEremainder(a - gap, Math.PI * 2)) < 1.3 / radius) continue;
			BlockPos p = top(x + Math.cos(a) * radius, z + Math.sin(a) * radius);
			if (!w.getBlockState(p.down()).isOf(of) || of == Blocks.SPRUCE_FENCE) put(p, of);
		}
	}

	public void fire(double x, double z) {
		on(x, z, Blocks.CAMPFIRE.getDefaultState());
	}

	public void lamp(double x, double z) {
		BlockPos p = top(x, z);
		put(p, Blocks.SPRUCE_FENCE);
		put(p.up(), Blocks.SPRUCE_FENCE);
		put(p.up(2), Blocks.LANTERN);
	}

	/** Four legs of iron, and a light on top. */
	public BlockPos mast(double x, double z, int tall) {
		BlockPos c = top(x, z);
		for (int k = 0; k < tall; k++) {
			int in = k < tall / 2 ? 1 : 0;
			for (int[] q : in == 0 ? new int[][]{{0, 0}} : new int[][]{{-1, -1}, {1, -1}, {-1, 1}, {1, 1}}) put(c.add(q[0], k, q[1]), k % 4 == 3 && in > 0 ? Blocks.IRON_BLOCK : Blocks.IRON_BARS);
			if (in > 0) put(c.up(k), Blocks.IRON_CHAIN);
		}
		put(c.up(tall), Blocks.REDSTONE_LAMP);
		return c;
	}

	public BlockPos pole(double x, double z) {
		BlockPos p = top(x, z);
		for (int k = 0; k < 6; k++) put(p.up(k), Blocks.STRIPPED_SPRUCE_LOG);
		put(p.up(5).north(), Blocks.SPRUCE_FENCE);
		put(p.up(5).south(), Blocks.SPRUCE_FENCE);
		return p;
	}

	/** Walls, a roof, and one door. Nothing inside. */
	public BlockPos hut(BlockPos c, int half, int tall, Block wall, Block roof, boolean windows) {
		for (int a = -half; a <= half; a++) for (int b = -half; b <= half; b++) {
			boolean edge = Math.abs(a) == half || Math.abs(b) == half, corner = Math.abs(a) == half && Math.abs(b) == half;
			for (int k = 1; k < 4; k++) if (w.getBlockState(c.add(a, -k, b)).isAir()) put(c.add(a, -k, b), Blocks.COBBLESTONE);
			put(c.add(a, -1, b), Blocks.SPRUCE_PLANKS);
			for (int k = 0; k < tall; k++) {
				boolean door = b == half && a == 0 && k < 2, glass = windows && edge && !corner && k == 1 && (a + b) % 3 == 0;
				put(c.add(a, k, b), door || !edge ? Blocks.AIR : corner ? Blocks.STRIPPED_SPRUCE_LOG : glass ? Blocks.AIR : r.nextInt(24) == 0 && k > 0 ? Blocks.COBWEB : wall);
			}
			if (r.nextInt(30) > 0) put(c.add(a, tall, b), roof);
		}
		return c;
	}

	public boolean put(Vec3d at, BlockState s) {
		return put(BlockPos.ofFloored(at), s);
	}

	/** Leaves it all to {@link #tidy}. */
	public void let() {
		mine.clear();
		OTHERS.remove(this);
	}

	/** For something that is not a mission. */
	public Props keep() {
		OTHERS.add(this);
		return this;
	}

	public static void forget() {
		OTHERS.clear();
	}

	boolean owns(String k) {
		return mine.contains(k);
	}

	/** Once a second: whatever no mission needs any more goes back to what it was, when nobody is near enough to see it. */
	static void tidy(War war, List<Props> used) {
		if (war.save.props.isEmpty()) return;
		int n = 0;
		Map<Long, Boolean> seen = new HashMap<>();
		for (Map.Entry<String, String> e : new ArrayList<>(war.save.props.entrySet())) {
			if (n >= 160) return;
			if (used.stream().anyMatch(p -> p.owns(e.getKey())) || OTHERS.stream().anyMatch(p -> p.owns(e.getKey()))) continue;
			String[] q = e.getKey().split(" ");
			BlockPos p = new BlockPos(Integer.parseInt(q[0]), Integer.parseInt(q[1]), Integer.parseInt(q[2]));
			if (!war.world.isChunkLoaded(p.getX() >> 4, p.getZ() >> 4)) continue;
			if (seen.computeIfAbsent(net.minecraft.util.math.ChunkPos.toLong(p), k -> war.world.isPlayerInRange(p.getX(), p.getY(), p.getZ(), 48))) continue;
			n++;
			war.save.props.remove(e.getKey());
			try {
				war.world.removeBlockEntity(p);
				war.world.setBlockState(p, BlockArgumentParser.block(Registries.BLOCK, e.getValue(), false).blockState(), FLAGS);
			} catch (com.mojang.brigadier.exceptions.CommandSyntaxException x) {
				war.world.setBlockState(p, Blocks.AIR.getDefaultState(), FLAGS);
			}
		}
	}
}
