package com.doctornowhere.war;

import net.minecraft.block.*;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.block.entity.SignBlockEntity;
import net.minecraft.block.enums.BedPart;
import net.minecraft.block.enums.BlockHalf;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.block.enums.SlabType;
import net.minecraft.fluid.Fluids;
import net.minecraft.item.ItemStack;
import net.minecraft.state.property.Properties;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.Heightmap;
import net.minecraft.world.StructureWorldAccess;

import java.util.List;

/**
 * Draws blocks, but only inside one window. A town is drawn whole for every chunk it touches and each chunk keeps its own
 * part, so nothing drawn may depend on what is already in the world.
 */
public final class Paint {
	public final StructureWorldAccess w;
	private final BlockPos.Mutable m = new BlockPos.Mutable();
	private final int x0, z0, x1, z1;
	/** What it should look like, kept aside until {@link #finish}; null when drawing straight into the world. */
	private final java.util.Map<BlockPos, BlockState> wanted;
	/** What goes into chests and onto signs once they are there; null when that is nobody's business. */
	private java.util.List<Runnable> after;

	public Paint(StructureWorldAccess w, int x0, int z0, int x1, int z1) {
		this(w, x0, z0, x1, z1, false);
	}

	/** @param mend only fill what is missing, and only once it is all known */
	public Paint(StructureWorldAccess w, int x0, int z0, int x1, int z1, boolean mend) {
		wanted = mend ? new java.util.HashMap<>() : null;
		this.w = w;
		this.x0 = x0;
		this.z0 = z0;
		this.x1 = x1;
		this.z1 = z1;
	}

	public boolean in(int x, int z) {
		return x >= x0 && x <= x1 && z >= z0 && z <= z1;
	}

	/** Whether any of a rectangle shows in this window. */
	public boolean touches(int ax, int az, int bx, int bz) {
		return bx >= x0 && ax <= x1 && bz >= z0 && az <= z1;
	}

	public void set(int x, int y, int z, BlockState s) {
		if (!in(x, z)) return;
		if (wanted != null) wanted.put(new BlockPos(x, y, z), s);
		else w.setBlockState(m.set(x, y, z), s, Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
	}

	/** Everything is only noted down, to be built later by {@link #steps}, chests and signs included. */
	public void remember() {
		after = new java.util.ArrayList<>();
	}

	/** All of it, when it is only being thought about. */
	public java.util.Map<BlockPos, BlockState> plan() {
		return wanted;
	}

	/** What has to change, in the order somebody would do it: clear the ground, then from the bottom up, walls before what hangs on them. */
	public java.util.List<java.util.Map.Entry<BlockPos, BlockState>> steps() {
		java.util.List<java.util.Map.Entry<BlockPos, BlockState>> out = new java.util.ArrayList<>();
		if (wanted == null) return out;
		for (var e : wanted.entrySet()) if (w.getBlockState(e.getKey()) != e.getValue()) out.add(java.util.Map.entry(e.getKey(), e.getValue()));
		out.sort(java.util.Comparator.comparingInt((java.util.Map.Entry<BlockPos, BlockState> e) -> e.getValue().isAir() ? -1000 - e.getKey().getY() : e.getKey().getY() * 2 + (e.getValue().isOpaqueFullCube() ? 0 : 1))
				.thenComparingInt(e -> e.getKey().getX() + e.getKey().getZ()).thenComparingInt(e -> e.getKey().getX()));
		return out;
	}

	/** Fills the chests and writes the signs that stand by now. */
	public void settle() {
		if (after == null) return;
		after.forEach(Runnable::run);
		after.clear();
	}

	/** Puts back what is gone. Anything that is there now stays, whoever put it there. */
	public int finish() {
		int n = 0;
		if (wanted != null) for (var e : wanted.entrySet()) {
			BlockState is = w.getBlockState(e.getKey());
			if (e.getValue().isAir() || !is.isAir() && !(is.getBlock() instanceof net.minecraft.block.AbstractFireBlock)) continue;
			w.setBlockState(e.getKey(), e.getValue(), Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
			n++;
		}
		return n;
	}

	public void set(int x, int y, int z, Block b) {
		set(x, y, z, b.getDefaultState());
	}

	public BlockState get(int x, int y, int z) {
		BlockState s = wanted == null ? null : wanted.get(new BlockPos(x, y, z));
		return s != null ? s : w.getBlockState(m.set(x, y, z));
	}

	/** First free block above the bare ground, before trees; for a finished world, above whatever is there. */
	public int ground(int x, int z) {
		return w.getTopY(w instanceof net.minecraft.server.world.ServerWorld ? Heightmap.Type.WORLD_SURFACE : Heightmap.Type.WORLD_SURFACE_WG, x, z);
	}

	public int top(int x, int z) {
		return w.getTopY(Heightmap.Type.WORLD_SURFACE, x, z);
	}

	public void box(int ax, int ay, int az, int bx, int by, int bz, Block b) {
		BlockState s = b.getDefaultState();
		for (int x = Math.max(ax, x0); x <= Math.min(bx, x1); x++) for (int z = Math.max(az, z0); z <= Math.min(bz, z1); z++) for (int y = ay; y <= by; y++) set(x, y, z, s);
	}

	/** Down from y until something solid, so nothing hangs in the air or stands in water. */
	public void fill(int x, int y, int z, BlockState s) {
		if (!in(x, z)) return;
		for (int yy = y; yy > y - 60 && yy > w.getBottomY(); yy--) {
			BlockState here = get(x, yy, z);
			if (here.isOpaqueFullCube() && here.getFluidState().isEmpty()) return;
			set(x, yy, z, s);
		}
	}

	public void clear(int x, int y, int z) {
		if (!in(x, z)) return;
		for (int yy = y, t = Math.max(top(x, z), y + 1); yy <= t; yy++) if (!get(x, yy, z).isAir()) set(x, yy, z, Blocks.AIR);
	}

	public void stairs(int x, int y, int z, Block b, Direction up) {
		set(x, y, z, b.getDefaultState().with(StairsBlock.FACING, up));
	}

	public void stairsTop(int x, int y, int z, Block b, Direction up) {
		set(x, y, z, b.getDefaultState().with(StairsBlock.FACING, up).with(StairsBlock.HALF, BlockHalf.TOP));
	}

	public void slab(int x, int y, int z, Block b, boolean top) {
		set(x, y, z, b.getDefaultState().with(SlabBlock.TYPE, top ? SlabType.TOP : SlabType.BOTTOM));
	}

	public void door(int x, int y, int z, Block door, Direction facing) {
		set(x, y, z, door.getDefaultState().with(DoorBlock.FACING, facing).with(DoorBlock.HALF, DoubleBlockHalf.LOWER));
		set(x, y + 1, z, door.getDefaultState().with(DoorBlock.FACING, facing).with(DoorBlock.HALF, DoubleBlockHalf.UPPER));
	}

	public void ladder(int x, int y, int z, Direction facing) {
		set(x, y, z, Blocks.LADDER.getDefaultState().with(LadderBlock.FACING, facing));
	}

	/** @param head the way the pillow points */
	public void bed(int x, int y, int z, Block bed, Direction head) {
		set(x, y, z, bed.getDefaultState().with(BedBlock.FACING, head).with(BedBlock.PART, BedPart.FOOT));
		set(x + head.getOffsetX(), y, z + head.getOffsetZ(), bed.getDefaultState().with(BedBlock.FACING, head).with(BedBlock.PART, BedPart.HEAD));
	}

	public void light(int x, int y, int z, Block b, boolean hanging) {
		BlockState s = b.getDefaultState();
		if (s.contains(Properties.HANGING)) s = s.with(Properties.HANGING, hanging);
		if (s.contains(Properties.LIT)) s = s.with(Properties.LIT, true);
		set(x, y, z, s);
	}

	/** Turns the block if it can be turned. */
	public void facing(int x, int y, int z, Block b, Direction d) {
		BlockState s = b.getDefaultState();
		if (s.contains(Properties.HORIZONTAL_FACING)) s = s.with(Properties.HORIZONTAL_FACING, d);
		else if (s.contains(Properties.FACING)) s = s.with(Properties.FACING, d);
		set(x, y, z, s);
	}

	/** Panes and fences, joined up along a wall. */
	public void pane(int x, int y, int z, Block b, boolean alongX) {
		BlockState s = b.getDefaultState();
		if (s.contains(Properties.NORTH)) s = s.with(Properties.NORTH, !alongX).with(Properties.SOUTH, !alongX).with(Properties.EAST, alongX).with(Properties.WEST, alongX);
		set(x, y, z, s);
	}

	public void leaves(int x, int y, int z, Block b) {
		set(x, y, z, b.getDefaultState().with(LeavesBlock.PERSISTENT, true));
	}

	public void water(int x, int y, int z) {
		set(x, y, z, Blocks.WATER);
		if (in(x, z)) w.scheduleFluidTick(new BlockPos(x, y, z), Fluids.WATER, 0);
	}

	public void chest(int x, int y, int z, Direction facing, List<ItemStack> items, java.util.Random r) {
		int[] slots = new int[items.size()];
		for (int i = 0; i < slots.length; i++) slots[i] = r.nextInt(27); // taken whether or not it is drawn here
		if (!in(x, z)) return;
		set(x, y, z, Blocks.CHEST.getDefaultState().with(ChestBlock.FACING, facing));
		if (after != null) after.add(() -> stock(x, y, z, slots, items));
		else if (wanted == null) stock(x, y, z, slots, items);
	}

	private void stock(int x, int y, int z, int[] slots, List<ItemStack> items) {
		if (w.getBlockEntity(m.set(x, y, z)) instanceof ChestBlockEntity c && c.isEmpty()) {
			for (int i = 0; i < slots.length; i++) {
				int s = slots[i];
				while (!c.getStack(s).isEmpty()) s = (s + 1) % 27;
				if (!items.get(i).isEmpty()) c.setStack(s, items.get(i));
			}
		}
	}

	/** @param rotation sixteenths of a turn */
	public void sign(int x, int y, int z, int rotation, String... lines) {
		if (!in(x, z)) return;
		set(x, y, z, Blocks.SPRUCE_SIGN.getDefaultState().with(SignBlock.ROTATION, rotation & 15));
		text(x, y, z, lines);
	}

	public void wallSign(int x, int y, int z, Direction facing, String... lines) {
		if (!in(x, z)) return;
		set(x, y, z, Blocks.SPRUCE_WALL_SIGN.getDefaultState().with(WallSignBlock.FACING, facing));
		text(x, y, z, lines);
	}

	private void text(int x, int y, int z, String... lines) {
		if (after != null) after.add(() -> write(x, y, z, lines));
		else if (wanted == null) write(x, y, z, lines);
	}

	private void write(int x, int y, int z, String... lines) {
		if (!(w.getBlockEntity(m.set(x, y, z)) instanceof SignBlockEntity s)) return;
		// written as saved data: while a chunk is being made a sign does not yet know which world it is in
		var t = s.getText(true);
		for (int i = 0; i < Math.min(4, lines.length); i++) t = t.withMessage(i, Text.literal(lines[i]));
		var ops = w.getRegistryManager().getOps(net.minecraft.nbt.NbtOps.INSTANCE);
		net.minecraft.nbt.NbtCompound n = new net.minecraft.nbt.NbtCompound();
		net.minecraft.block.entity.SignText.CODEC.encodeStart(ops, t).result().ifPresent(e -> {
			n.put("front_text", e);
			n.put("back_text", e.copy());
		});
		n.putBoolean("is_waxed", true);
		s.read(net.minecraft.storage.NbtReadView.create(net.minecraft.util.ErrorReporter.EMPTY, w.getRegistryManager(), n));
	}
}
