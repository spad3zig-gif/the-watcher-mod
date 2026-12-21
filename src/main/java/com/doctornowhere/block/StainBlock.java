package com.doctornowhere.block;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.EnumProperty;
import net.minecraft.state.property.IntProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;

/** Blood and remains on the floor. Purely something to look at. */
public class StainBlock extends Block {
	public static final IntProperty VARIANT = IntProperty.of("variant", 0, 3);
	private static final VoxelShape FLAT = Block.createCuboidShape(0, 0, 0, 16, 1, 16);

	public StainBlock(Settings settings) {
		super(settings);
		setDefaultState(getDefaultState().with(VARIANT, 0));
	}

	@Override
	protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
		builder.add(VARIANT);
	}

	@Override
	protected VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
		return FLAT;
	}

	/** The same, on a wall. */
	public static class Wall extends Block {
		public static final EnumProperty<Direction> FACING = Properties.HORIZONTAL_FACING;
		public static final IntProperty MARK = IntProperty.of("variant", 0, 7);

		public Wall(Settings settings) {
			super(settings);
			setDefaultState(getDefaultState().with(FACING, Direction.NORTH).with(MARK, 0));
		}

		@Override
		protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
			builder.add(FACING, MARK);
		}

		@Override
		protected VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
			return switch (state.get(FACING)) {
				case SOUTH -> Block.createCuboidShape(0, 0, 0, 16, 16, 1);
				case EAST -> Block.createCuboidShape(0, 0, 0, 1, 16, 16);
				case WEST -> Block.createCuboidShape(15, 0, 0, 16, 16, 16);
				default -> Block.createCuboidShape(0, 0, 15, 16, 16, 16);
			};
		}
	}
}
