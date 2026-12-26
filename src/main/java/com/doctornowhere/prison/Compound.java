package com.doctornowhere.prison;

import com.doctornowhere.block.ModBlocks;
import com.doctornowhere.campaign.Growth;
import com.doctornowhere.war.Loot;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.LanternBlock;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.StairsBlock;
import net.minecraft.block.entity.LootableContainerBlockEntity;
import net.minecraft.block.enums.BedPart;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * A camp for prisoners, the way they were laid out in the 1940s: huts on short legs so that nobody can dig without being
 * seen, a low wire that nobody steps over, two high fences with a thicket of barbed wire between them, a tower at every
 * corner. East is u, south is v, and the middle of the square where they are counted is the middle of everything.
 */
public final class Compound {
	/** The low wire, the inner fence, the outer fence. */
	public static final int WARN_U = 20, WARN_V = 13, IN_U = 24, IN_V = 17, OUT_U = 28, OUT_V = 21;
	/** Where people dig: under the stove of the first hut. It comes up behind the northern fence. */
	public static final int DIG_U = -13, DIG_V = -8, END_V = -30, DEEP = 5;
	private static final int FLAGS = Block.NOTIFY_LISTENERS | Block.FORCE_STATE;

	/** What is written down about one. */
	public static final class Data {
		public int site, x, y, z;
		public boolean built;
		/** Rails of the tunnel that have been dug, in blocks, and how far the next one is. */
		public int dug;
		public double work;
		/** Boards that hold it up, and bags of earth nobody knows what to do with. */
		public int boards, earth;
		/** The day somebody last came to search the huts. */
		public long searched = -1;
		public boolean open;
	}

	/** How long the tunnel has to be: down, along and up. */
	public static final int LENGTH = DEEP + (DIG_V - END_V) + DEEP;

	public final Data d;
	private final ServerWorld w;
	private final War war;

	public Compound(War war, Data d) {
		this.war = war;
		this.d = d;
		w = war.world;
	}

	/** The flattest dry place near this city that is not in anybody's way. */
	public static Data place(War war, WarMap.Site s) {
		Data d = new Data();
		d.site = s.id();
		double least = 1e9;
		for (int far : new int[]{190, 240, 300, 360}) for (int i = 0; i < 20; i++) {
			double a = i * Math.PI / 10 + far;
			int x = s.x() + (int) (Math.cos(a) * (s.size().radius + far)), z = s.z() + (int) (Math.sin(a) * (s.size().radius + far));
			if (war.map.near(x, z, 90) != null) continue;
			boolean rail = false;
			for (var r : com.doctornowhere.rail.Rails.at(war, s)) rail |= com.doctornowhere.rail.Rails.link(war, r).off(x, z) < 130;
			if (rail) continue;
			List<Integer> all = new ArrayList<>();
			boolean wet = false;
			for (int u = -30; u <= 30; u += 15) for (int v = -30; v <= 30; v += 15) {
				int g = war.map.surface(war.world, x + u, z + v);
				wet |= g <= 63;
				all.add(g);
			}
			if (wet) continue;
			java.util.Collections.sort(all);
			double bad = all.get(all.size() - 1) - all.getFirst() + far * 0.01;
			if (bad >= least) continue;
			least = bad;
			d.x = x;
			d.z = z;
			d.y = all.get(all.size() / 2) + 1;
		}
		return least > 26 ? null : d;
	}

	public BlockPos at(int u, int h, int v) {
		return new BlockPos(d.x + u, d.y + h, d.z + v);
	}

	public Vec3d spot(double u, double h, double v) {
		return new Vec3d(d.x + u + 0.5, d.y + h, d.z + v + 0.5);
	}

	/** Whether somebody is on the wrong side of the low wire, or of all of it. */
	public boolean beyond(double x, double z, int u, int v) {
		return Math.abs(x - d.x - 0.5) > u || Math.abs(z - d.z - 0.5) > v;
	}

	void set(int u, int h, int v, BlockState s) {
		w.setBlockState(at(u, h, v), s, FLAGS);
	}

	void set(int u, int h, int v, Block b) {
		set(u, h, v, b.getDefaultState());
	}

	private BlockState get(int u, int h, int v) {
		return w.getBlockState(at(u, h, v));
	}

	/** One strip of it at a time. @return whether it stands */
	public boolean build(int step) {
		int from = -34 + step * 6;
		if (from <= 34) {
			for (int u = from; u < from + 6; u++) for (int v = -34; v <= 34; v++) ground(u, v);
			return false;
		}
		switch (step - 12) {
			case 0 -> fences();
			case 1 -> {
				hut(-19, -12, 14, true);
				hut(-2, -12, 14, false);
			}
			case 2 -> kitchen();
			case 3 -> infirmary();
			case 4 -> cells();
			case 5 -> gate();
			case 6 -> {
				office();
				quarry();
			}
			default -> {
				d.built = true;
				// what is already dug
				int n = d.dug;
				for (d.dug = 0; d.dug < n; ) dig();
				return true;
			}
		}
		return false;
	}

	private void ground(int u, int v) {
		int x = d.x + u, z = d.z + v, out = Math.max(Math.abs(u) - 30, Math.abs(v) - 32);
		w.getChunk(x >> 4, z >> 4);
		int g = w.getTopY(Heightmap.Type.WORLD_SURFACE, x, z);
		for (int y = Math.max(g, d.y) + 1; y >= d.y + Math.max(0, out * 2); y--) if (!w.getBlockState(new BlockPos(x, y, z)).isAir()) w.setBlockState(new BlockPos(x, y, z), Blocks.AIR.getDefaultState(), FLAGS);
		for (int y = d.y - 2; y > d.y - 30; y--) {
			BlockPos p = new BlockPos(x, y, z);
			BlockState s = w.getBlockState(p);
			if (!s.isAir() && s.getFluidState().isEmpty() && !s.isReplaceable() && !s.isIn(BlockTags.LEAVES) && !s.isIn(BlockTags.LOGS)) break;
			w.setBlockState(p, Blocks.DIRT.getDefaultState(), FLAGS);
		}
		int k = (int) Math.floorMod(WarMap.mix(83, x, z) >>> 11, 11L);
		boolean square = Math.abs(u) <= 9 && v >= -3 && v <= 9, road = Math.abs(u) <= 2 && v > 9;
		boolean inside = Math.abs(u) <= OUT_U && Math.abs(v) <= OUT_V;
		w.setBlockState(new BlockPos(x, d.y - 1, z), (square || road ? k < 3 ? Blocks.GRAVEL : k < 7 ? Blocks.PACKED_MUD : Blocks.COARSE_DIRT : inside ? k < 6 ? Blocks.COARSE_DIRT : k < 9 ? Blocks.DIRT_PATH : Blocks.MUD : k < 3 ? Blocks.COARSE_DIRT : Blocks.GRASS_BLOCK).getDefaultState(), FLAGS);
	}

	private void fence(int fu, int fv, boolean outer) {
		for (int u = -fu; u <= fu; u++) for (int v = -fv; v <= fv; v++) {
			if (Math.abs(u) != fu && Math.abs(v) != fv) continue;
			if (v == fv && Math.abs(u) <= 1) continue; // the gate
			boolean post = (Math.abs(v) == fv ? u : v) % 4 == 0 || Math.abs(u) == fu && Math.abs(v) == fv;
			for (int h = 0; h < 4; h++) set(u, h, v, post ? Blocks.SPRUCE_FENCE : h < 3 ? Blocks.IRON_BARS : ModBlocks.BARBED_WIRE);
			if (post) set(u, 4, v, ModBlocks.BARBED_WIRE);
		}
		for (int u = -fu; u <= fu; u++) for (int v = -fv; v <= fv; v++) if (Math.abs(u) == fu || Math.abs(v) == fv) for (int h = 0; h < 3; h++) {
			BlockPos p = at(u, h, v);
			BlockState s = w.getBlockState(p);
			if (s.isOf(Blocks.IRON_BARS) || s.isOf(Blocks.SPRUCE_FENCE)) w.setBlockState(p, Block.postProcessState(s, w, p), FLAGS);
		}
	}

	private void fences() {
		fence(IN_U, IN_V, false);
		fence(OUT_U, OUT_V, true);
		Random r = new Random(d.x * 31L + d.z);
		for (int u = -OUT_U + 1; u < OUT_U; u++) for (int v = -OUT_V + 1; v < OUT_V; v++) {
			boolean strip = Math.abs(u) > IN_U || Math.abs(v) > IN_V;
			if (strip && !(v > 0 && Math.abs(u) <= 2) && r.nextInt(5) < 3) set(u, 0, v, ModBlocks.BARBED_WIRE);
			// the low one: knee high, and nobody needs to be told twice
			if ((Math.abs(u) == WARN_U && Math.abs(v) <= WARN_V || Math.abs(v) == WARN_V && Math.abs(u) <= WARN_U) && !(v > 0 && Math.abs(u) <= 2))
				set(u, 0, v, (Math.abs(u) == WARN_U ? v : u) % 5 == 0 ? Blocks.SPRUCE_FENCE.getDefaultState() : Blocks.TRIPWIRE.getDefaultState());
		}
		for (int su : new int[]{-1, 1}) for (int sv : new int[]{-1, 1}) tower(su * 26, sv * 19);
		for (int u = -18; u <= 18; u += 12) for (int v : new int[]{-IN_V, IN_V}) if (Math.abs(u) > 2) {
			set(u, 5, v, Blocks.SPRUCE_FENCE);
			set(u, 6, v, Blocks.LANTERN);
		}
	}

	private void tower(int cu, int cv) {
		for (int u = -2; u <= 2; u++) for (int v = -2; v <= 2; v++) {
			boolean corner = Math.abs(u) == 2 && Math.abs(v) == 2, edge = Math.abs(u) == 2 || Math.abs(v) == 2;
			for (int h = 0; h < 8; h++) set(cu + u, h, cv + v, corner || h > 0 && h % 3 == 0 && edge && (u + v & 1) == 0 ? Blocks.SPRUCE_LOG.getDefaultState() : Blocks.AIR.getDefaultState());
			set(cu + u, 8, cv + v, Blocks.SPRUCE_PLANKS);
			for (int h = 9; h < 12; h++) set(cu + u, h, cv + v, corner ? Blocks.SPRUCE_FENCE : edge && h == 9 ? Blocks.SPRUCE_PLANKS : Blocks.AIR);
			set(cu + u, 12, cv + v, Blocks.DARK_OAK_SLAB.getDefaultState());
		}
		int in = cu > 0 ? -1 : 1;
		for (int h = 0; h <= 8; h++) set(cu, h, cv, Blocks.LADDER.getDefaultState().with(Properties.HORIZONTAL_FACING, in > 0 ? Direction.EAST : Direction.WEST));
		for (int h = 0; h < 8; h++) set(cu - in, h, cv, Blocks.SPRUCE_LOG);
		set(cu + in * 2, 10, cv + (cv > 0 ? -1 : 1), ModBlocks.FLOODLIGHT.getDefaultState().with(Properties.LIT, true));
	}

	/** A hut for thirty people. @param stove whether something is under it */
	private void hut(int u0, int v0, int len, boolean stove) {
		for (int u = u0; u < u0 + len; u++) for (int v = v0; v < v0 + 7; v++) {
			int a = u - u0, b = v - v0;
			boolean side = a == 0 || a == len - 1 || b == 0 || b == 6, corner = (a == 0 || a == len - 1) && (b == 0 || b == 6);
			set(u, 0, v, Blocks.SPRUCE_PLANKS);
			for (int h = 1; h <= 3; h++) set(u, h, v, corner ? Blocks.SPRUCE_LOG : side ? h == 2 && (b == 0 || b == 6) && a % 4 == 2 ? Blocks.GLASS_PANE : Blocks.SPRUCE_PLANKS : Blocks.AIR);
			int top = 4 + Math.min(b, 6 - b);
			for (int h = 4; h <= top; h++) set(u, h, v, h == top ? Blocks.DARK_OAK_PLANKS : a == 0 || a == len - 1 ? Blocks.SPRUCE_PLANKS : Blocks.AIR);
		}
		for (int a = 2; a < len - 1; a += 3) if (a < 5 || a > 8) for (int b : new int[]{1, 5}) bunk(u0 + a, v0 + b);
		// the door looks at the square, with a step
		int du = u0 + 7;
		door(du, v0 + 6, Direction.NORTH, false);
		set(du, 0, v0 + 7, Blocks.SPRUCE_STAIRS.getDefaultState().with(StairsBlock.FACING, Direction.NORTH));
		set(du, 3, v0 + 3, Blocks.LANTERN.getDefaultState().with(LanternBlock.HANGING, true));
		set(du - 1, 1, v0 + 1, Blocks.BARREL);
		fill(at(du - 1, 1, v0 + 1), 0);
		set(u0 + 6, 1, v0 + 4, Blocks.FURNACE.getDefaultState().with(Properties.HORIZONTAL_FACING, Direction.SOUTH));
		for (int h = 2; h < 8; h++) set(u0 + 6, h, v0 + 4, h < 4 ? Blocks.IRON_BARS : Blocks.BRICKS);
		panes(u0, v0, len, 7);
	}

	/** Two beds, one above the other, and hardly any boards left in them. */
	private void bunk(int u, int v) {
		for (int h : new int[]{1, 2}) for (int k = 0; k < 2; k++) set(u + k, h, v, h == 1 ? Blocks.BROWN_BED.getDefaultState().with(Properties.HORIZONTAL_FACING, Direction.EAST).with(Properties.BED_PART, k == 0 ? BedPart.FOOT : BedPart.HEAD) : Blocks.SPRUCE_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.TOP));
	}

	private void door(int u, int v, Direction f, boolean iron) {
		BlockState s = (iron ? Blocks.IRON_DOOR : Blocks.SPRUCE_DOOR).getDefaultState().with(Properties.HORIZONTAL_FACING, f);
		set(u, 1, v, s);
		set(u, 2, v, s.with(Properties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
	}

	private void panes(int u0, int v0, int len, int wide) {
		for (int u = u0; u < u0 + len; u++) for (int v = v0; v < v0 + wide; v++) for (int h = 1; h < 5; h++) {
			BlockPos p = at(u, h, v);
			BlockState s = w.getBlockState(p);
			if (s.isOf(Blocks.GLASS_PANE) || s.isOf(Blocks.IRON_BARS)) w.setBlockState(p, Block.postProcessState(s, w, p), FLAGS);
		}
	}

	/** Four walls and a flat roof. */
	private void box(int u0, int v0, int lu, int lv, int tall, Block wall, Block floor) {
		for (int u = u0; u < u0 + lu; u++) for (int v = v0; v < v0 + lv; v++) {
			boolean side = u == u0 || u == u0 + lu - 1 || v == v0 || v == v0 + lv - 1;
			set(u, 0, v, floor);
			for (int h = 1; h <= tall; h++) set(u, h, v, side ? wall : Blocks.AIR);
			set(u, tall + 1, v, side ? Blocks.DARK_OAK_PLANKS : Blocks.DARK_OAK_SLAB);
		}
	}

	private void kitchen() {
		box(13, -12, 7, 8, 3, Blocks.SPRUCE_PLANKS, Blocks.STONE_BRICKS);
		door(13, -8, Direction.EAST, false);
		set(12, 0, -8, Blocks.SPRUCE_SLAB);
		for (int v = -11; v <= -9; v++) set(18, 1, v, v == -10 ? Blocks.SMOKER : Blocks.CAULDRON);
		for (int h = 2; h < 8; h++) set(18, h, -10, h < 4 ? Blocks.IRON_BARS : Blocks.BRICKS);
		set(14, 1, -11, Blocks.BARREL);
		fill(at(14, 1, -11), 1);
		set(16, 3, -8, Blocks.LANTERN.getDefaultState().with(LanternBlock.HANGING, true));
		for (int v = -7; v <= -6; v++) set(16, 1, v, Blocks.SPRUCE_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.TOP));
	}

	private void infirmary() {
		box(13, 2, 7, 8, 3, Blocks.WHITE_TERRACOTTA, Blocks.SPRUCE_PLANKS);
		door(13, 5, Direction.EAST, false);
		set(12, 0, 5, Blocks.SPRUCE_SLAB);
		for (int v : new int[]{3, 6, 8}) for (int k = 0; k < 2; k++) set(17 + k, 1, v, Blocks.WHITE_BED.getDefaultState().with(Properties.HORIZONTAL_FACING, Direction.EAST).with(Properties.BED_PART, k == 0 ? BedPart.FOOT : BedPart.HEAD));
		set(14, 1, 8, Blocks.BARREL);
		fill(at(14, 1, 8), 2);
		set(15, 3, 5, Blocks.LANTERN.getDefaultState().with(LanternBlock.HANGING, true));
		set(16, 5, 5, Blocks.RED_WOOL);
	}

	/** Stone, one bed each, and a door without a handle. */
	private void cells() {
		box(-20, 3, 8, 7, 3, Blocks.STONE_BRICKS, Blocks.STONE);
		for (int v = 4; v <= 8; v++) for (int h = 1; h <= 3; h++) set(-16, h, v, v == 6 ? Blocks.STONE_BRICKS : Blocks.STONE_BRICKS);
		for (int u = -19; u <= -14; u++) for (int h = 1; h <= 3; h++) set(u, h, 6, Blocks.STONE_BRICKS);
		door(-18, 3, Direction.SOUTH, true);
		door(-14, 3, Direction.SOUTH, true);
		set(-18, 1, 5, Blocks.GRAY_CARPET);
		set(-14, 1, 5, Blocks.GRAY_CARPET);
		set(-19, 3, 4, Blocks.IRON_BARS);
	}

	private void gate() {
		for (int v : new int[]{IN_V, OUT_V}) {
			for (int u : new int[]{-2, 2}) for (int h = 0; h < 6; h++) set(u, h, v, Blocks.SPRUCE_LOG);
			for (int u = -2; u <= 2; u++) set(u, 5, v, Blocks.SPRUCE_PLANKS);
			for (int u = -1; u <= 1; u++) for (int h = 3; h < 5; h++) set(u, h, v, Blocks.IRON_BARS);
		}
		gate(false);
		// the hut of the watch, outside
		box(4, 23, 6, 5, 3, Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_PLANKS);
		door(4, 25, Direction.EAST, false);
		set(6, 3, 25, Blocks.LANTERN.getDefaultState().with(LanternBlock.HANGING, true));
		set(8, 1, 26, ModBlocks.OLD_RADIO);
	}

	/** Both gates. */
	public void gate(boolean open) {
		d.open = open;
		for (int v : new int[]{IN_V, OUT_V}) for (int u = -1; u <= 1; u++) for (int h = 0; h < 3; h++) set(u, h, v, open ? Blocks.AIR : Blocks.IRON_BARS);
		if (!open) panesFlat();
		if (d.built) w.playSound(null, at(0, 1, IN_V), open ? net.minecraft.sound.SoundEvents.BLOCK_IRON_DOOR_OPEN : net.minecraft.sound.SoundEvents.BLOCK_IRON_DOOR_CLOSE, net.minecraft.sound.SoundCategory.BLOCKS, 2F, 0.6F);
	}

	private void panesFlat() {
		for (int v : new int[]{IN_V, OUT_V}) for (int u = -2; u <= 2; u++) for (int h = 0; h < 5; h++) {
			BlockPos p = at(u, h, v);
			BlockState s = w.getBlockState(p);
			if (s.isOf(Blocks.IRON_BARS)) w.setBlockState(p, Block.postProcessState(s, w, p), FLAGS);
		}
	}

	/** Where the commandant sits, and where everything is that you had on you. */
	private void office() {
		box(-13, 23, 9, 7, 3, Blocks.STONE_BRICKS, Blocks.DARK_OAK_PLANKS);
		door(-5, 26, Direction.WEST, false);
		set(-12, 1, 24, Blocks.CHEST.getDefaultState().with(Properties.HORIZONTAL_FACING, Direction.EAST));
		set(-10, 1, 27, Blocks.DARK_OAK_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.TOP));
		set(-9, 1, 27, Blocks.LECTERN);
		set(-8, 3, 26, Blocks.LANTERN.getDefaultState().with(LanternBlock.HANGING, true));
		for (int h = 0; h < 9; h++) set(-4, h, 31, Blocks.SPRUCE_FENCE);
	}

	/** Two hundred steps down the road, stone that somebody wants broken. */
	private void quarry() {
		Random r = new Random(d.z * 13L + d.x);
		for (int i = 0; i < 44; i++) {
			int u = -9 + r.nextInt(19), v = 48 + r.nextInt(13), x = d.x + u, z = d.z + v;
			int y = w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);
			w.getChunk(x >> 4, z >> 4);
			BlockPos p = new BlockPos(x, y, z);
			if (Growth.natural(w.getBlockState(p.down())) && w.getBlockState(p).isReplaceable()) w.setBlockState(p, (i % 3 == 0 ? Blocks.STONE : i % 3 == 1 ? Blocks.COBBLESTONE : Blocks.ANDESITE).getDefaultState(), FLAGS);
		}
	}

	/** On the ground, wherever that is out there. */
	public Vec3d quarrySpot(double du, double dv) {
		double x = d.x + du + 0.5, z = d.z + 54 + dv + 0.5;
		return new Vec3d(x, w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z)), z);
	}

	private void fill(BlockPos p, int what) {
		if (!(w.getBlockEntity(p) instanceof LootableContainerBlockEntity b)) return;
		Random r = new Random(p.asLong());
		List<ItemStack> in = new ArrayList<>();
		if (what == 2) in.addAll(Loot.town(Loot.Kind.CLINIC, r).stream().limit(2).toList());
		else {
			in.add(new ItemStack(net.minecraft.item.Items.BREAD, 1 + r.nextInt(3)));
			if (r.nextInt(3) == 0) in.add(new ItemStack(net.minecraft.item.Items.CANDLE, 2));
			if (what == 1 && r.nextInt(3) == 0) in.add(new ItemStack(com.doctornowhere.item.ModItems.PLIERS));
			if (r.nextInt(2) == 0) in.add(new ItemStack(net.minecraft.item.Items.STRING, 2));
		}
		for (int i = 0; i < in.size(); i++) b.setStack(3 + i * 5 % 22, in.get(i));
	}

	/** Once a day somebody forgets something somewhere. */
	public void restock() {
		for (BlockPos p : new BlockPos[]{at(-13, 1, -11), at(4, 1, -11), at(14, 1, -11), at(14, 1, 8)}) if (w.isChunkLoaded(p.getX() >> 4, p.getZ() >> 4) && w.getBlockEntity(p) instanceof LootableContainerBlockEntity b && b.isEmpty()) fill(p, p.equals(at(14, 1, 8)) ? 2 : p.equals(at(14, 1, -11)) ? 1 : 0);
	}

	// ---------------------------------------------------------------- the way under it

	/** Where block number i of the tunnel is: down, along, and up again. */
	public BlockPos tunnel(int i) {
		if (i < DEEP) return at(DIG_U, -i, DIG_V);
		int along = DIG_V - END_V;
		if (i < DEEP + along) return at(DIG_U, -DEEP, DIG_V - (i - DEEP));
		return at(DIG_U, -DEEP + 1 + (i - DEEP - along), END_V + 1);
	}

	/** One more block of it. */
	public void dig() {
		int i = d.dug++;
		BlockPos p = tunnel(i);
		boolean shaft = i < DEEP || i >= DEEP + DIG_V - END_V;
		if (i == 0) {
			w.setBlockState(p.up(), Blocks.AIR.getDefaultState(), FLAGS);
			w.setBlockState(p, Blocks.SPRUCE_TRAPDOOR.getDefaultState().with(Properties.BLOCK_HALF, net.minecraft.block.enums.BlockHalf.TOP).with(Properties.HORIZONTAL_FACING, Direction.SOUTH), FLAGS);
			return;
		}
		if (i == LENGTH - 1) return; // the last one is left until it is time
		w.setBlockState(p, shaft ? Blocks.LADDER.getDefaultState().with(Properties.HORIZONTAL_FACING, i < DEEP ? Direction.NORTH : Direction.SOUTH) : Blocks.AIR.getDefaultState(), FLAGS);
		BlockPos behind = p.offset(i < DEEP ? Direction.SOUTH : Direction.NORTH);
		if (shaft && !w.getBlockState(behind).isOpaqueFullCube()) w.setBlockState(behind, Blocks.DIRT.getDefaultState(), FLAGS);
		if (!shaft) {
			if (i > DEEP) w.setBlockState(p.up(), Blocks.AIR.getDefaultState(), FLAGS);
			for (BlockPos q : new BlockPos[]{p.down(), p.up(2), p.east(), p.west(), p.up().east(), p.up().west()}) if ((i > DEEP || q.getY() < p.getY() + 2) && !w.getBlockState(q).isOpaqueFullCube()) w.setBlockState(q, Blocks.DIRT.getDefaultState(), FLAGS);
			if (i % 4 == 0) { // boards from the beds
				w.setBlockState(p.up(2), Blocks.SPRUCE_PLANKS.getDefaultState(), FLAGS);
				w.setBlockState(p.down(), Blocks.SPRUCE_PLANKS.getDefaultState(), FLAGS);
			}
			if (i % 9 == 0) w.setBlockState(p.down(), Blocks.OCHRE_FROGLIGHT.getDefaultState(), FLAGS);
		}
	}

	/** The last spadeful is grass. */
	public void through() {
		BlockPos p = tunnel(LENGTH - 1);
		w.setBlockState(p, Blocks.LADDER.getDefaultState().with(Properties.HORIZONTAL_FACING, Direction.SOUTH), FLAGS);
		for (int k = 1; k < 4; k++) w.setBlockState(p.up(k), Blocks.AIR.getDefaultState(), FLAGS);
	}

	/** Somebody has found it. */
	public void fillIn() {
		for (int i = 0; i < d.dug; i++) {
			BlockPos p = tunnel(i);
			w.setBlockState(p, i == 0 ? Blocks.SPRUCE_PLANKS.getDefaultState() : Blocks.GRAVEL.getDefaultState(), FLAGS);
			if (i >= DEEP && i < DEEP + DIG_V - END_V) w.setBlockState(p.up(), Blocks.GRAVEL.getDefaultState(), FLAGS);
		}
		d.dug = 0;
		d.work = 0;
		d.earth = 0;
	}

	/** A hole in both fences, big enough to crawl through. */
	public void cut(BlockPos p) {
		for (int k = 0; k < 2; k++) if (w.getBlockState(p.up(k)).isOf(Blocks.IRON_BARS)) w.setBlockState(p.up(k), Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
	}

	/** Everything that has been cut or blown open is closed again. */
	public void mend() {
		fences();
		gate(d.open);
	}

	/** The door of one of the two cells. */
	public void cell(int n, boolean open) {
		int u = n == 0 ? -18 : -14;
		for (int h = 1; h < 3; h++) {
			BlockState s = get(u, h, 3);
			if (s.isOf(Blocks.IRON_DOOR) && s.get(Properties.OPEN) != open) set(u, h, 3, s.with(Properties.OPEN, open));
		}
	}

	/** The doors of the huts after dark. */
	public void huts(boolean open) {
		for (int u : new int[]{-12, 5}) for (int h = 1; h < 3; h++) {
			BlockState s = get(u, h, -6);
			if (s.isOf(Blocks.SPRUCE_DOOR)) set(u, h, -6, s.with(Properties.OPEN, open));
		}
	}
}
