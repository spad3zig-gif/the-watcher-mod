package com.doctornowhere.world.gen;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.LadderBlock;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.Heightmap;
import net.minecraft.world.StructureWorldAccess;

import java.util.List;

/** Small helpers shared by the builders. Works the same in world generation and at runtime. */
final class Build {
	final StructureWorldAccess w;
	final Random r;
	final BlockPos.Mutable m = new BlockPos.Mutable();

	Build(StructureWorldAccess w, Random r) {
		this.w = w;
		this.r = r;
	}

	void set(int x, int y, int z, BlockState s) {
		w.setBlockState(m.set(x, y, z), s, Block.NOTIFY_LISTENERS);
	}

	void set(int x, int y, int z, Block b) {
		set(x, y, z, b.getDefaultState());
	}

	BlockState get(int x, int y, int z) {
		return w.getBlockState(m.set(x, y, z));
	}

	/** The first free block above the surface. */
	int ground(int x, int z) {
		return w.getTopY(w instanceof net.minecraft.server.world.ServerWorld ? Heightmap.Type.WORLD_SURFACE : Heightmap.Type.WORLD_SURFACE_WG, x, z);
	}

	boolean wet(int x, int z) {
		int y = ground(x, z) - 1;
		return !w.getFluidState(m.set(x, y, z)).isEmpty() || get(x, y, z).isOf(Blocks.ICE);
	}

	/** Lowest and highest ground in a square; the result is {min, max}. */
	int[] range(int cx, int cz, int radius) {
		int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
		for (int dx = -radius; dx <= radius; dx += Math.max(1, radius / 3)) {
			for (int dz = -radius; dz <= radius; dz += Math.max(1, radius / 3)) {
				int g = ground(cx + dx, cz + dz);
				lo = Math.min(lo, g);
				hi = Math.max(hi, g);
			}
		}
		return new int[]{lo, hi};
	}

	/** Fills down from y until it meets something solid, so nothing floats. */
	void foundation(int x, int y, int z, BlockState s) {
		for (int yy = y; yy > y - 16; yy--) {
			BlockState here = get(x, yy, z);
			if (here.isOpaqueFullCube() && here.getFluidState().isEmpty()) return;
			set(x, yy, z, s);
		}
	}

	void air(int x, int y0, int z, int y1) {
		for (int y = y0; y <= y1; y++) if (!get(x, y, z).isAir()) set(x, y, z, Blocks.AIR);
	}

	BlockState pick(Block... blocks) {
		return blocks[r.nextInt(blocks.length)].getDefaultState();
	}

	void door(int x, int y, int z, Block door, Direction facing) {
		set(x, y, z, door.getDefaultState().with(DoorBlock.FACING, facing).with(DoorBlock.HALF, DoubleBlockHalf.LOWER));
		set(x, y + 1, z, door.getDefaultState().with(DoorBlock.FACING, facing).with(DoorBlock.HALF, DoubleBlockHalf.UPPER));
	}

	void ladder(int x, int y, int z, Direction facing) {
		set(x, y, z, Blocks.LADDER.getDefaultState().with(LadderBlock.FACING, facing));
	}

	void chest(int x, int y, int z, Direction facing, List<ItemStack> items) {
		set(x, y, z, Blocks.CHEST.getDefaultState().with(ChestBlock.FACING, facing));
		if (w.getBlockEntity(m.set(x, y, z)) instanceof ChestBlockEntity c) {
			int slot = 0;
			for (ItemStack s : items) {
				if (s.isEmpty()) continue;
				c.setStack(r.nextInt(27), s);
				if (++slot > 26) break;
			}
		}
	}

	<T extends MobEntity> T spawn(EntityType<T> type, double x, double y, double z) {
		T e = type.create(w.toServerWorld(), SpawnReason.STRUCTURE);
		if (e == null) return null;
		e.refreshPositionAndAngles(x, y, z, r.nextFloat() * 360F, 0);
		e.initialize(w, w.getLocalDifficulty(e.getBlockPos()), SpawnReason.STRUCTURE, null);
		e.setPersistent();
		w.spawnEntityAndPassengers(e);
		return e;
	}
}
