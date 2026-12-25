package com.doctornowhere.block;

import com.doctornowhere.rail.Rails;
import com.mojang.serialization.MapCodec;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.EnumProperty;
import net.minecraft.state.property.IntProperty;
import net.minecraft.util.StringIdentifiable;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;

/** A length of railway: stones, two sleepers, two rails. The stones reach out over the blocks beside it. */
public class TrackBlock extends Block {
	public enum Shape implements StringIdentifiable {
		NS, EW, NE, NW, SE, SW;

		@Override
		public String asString() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}

		/** @param ax where it comes from, as a step from here; @param bx where it goes */
		public static Shape of(int ax, int az, int bx, int bz) {
			if (ax == 0 && bx == 0) return NS;
			if (az == 0 && bz == 0) return EW;
			boolean n = az < 0 || bz < 0, e = ax > 0 || bx > 0;
			return n ? e ? NE : NW : e ? SE : SW;
		}
	}

	public static final EnumProperty<Shape> SHAPE = EnumProperty.of("shape", Shape.class);
	/** Eighths of a block. */
	public static final IntProperty RISE = IntProperty.of("rise", 0, 7);
	private static final VoxelShape[] SHAPES = new VoxelShape[8], FLOORS = new VoxelShape[8];

	static {
		for (int i = 0; i < 8; i++) {
			SHAPES[i] = createCuboidShape(0, 0, 0, 16, i * 2 + 5, 16);
			FLOORS[i] = createCuboidShape(0, 0, 0, 16, i * 2 + 2, 16);
		}
	}

	public TrackBlock(Settings s) {
		super(s);
		setDefaultState(getDefaultState().with(SHAPE, Shape.NS).with(RISE, 0));
	}

	@Override
	protected MapCodec<? extends Block> getCodec() {
		return createCodec(TrackBlock::new);
	}

	@Override
	protected void appendProperties(StateManager.Builder<Block, BlockState> b) {
		b.add(SHAPE, RISE);
	}

	@Override
	protected VoxelShape getOutlineShape(BlockState s, BlockView w, BlockPos p, ShapeContext c) {
		return SHAPES[s.get(RISE)];
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState s, BlockView w, BlockPos p, ShapeContext c) {
		return FLOORS[s.get(RISE)];
	}

	@Override
	public BlockState onBreak(World world, BlockPos pos, BlockState state, PlayerEntity player) {
		if (player instanceof ServerPlayerEntity p) Rails.torn(p, pos);
		return super.onBreak(world, pos, state, player);
	}
}
