package com.doctornowhere.block;

import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.VehicleEntity;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.item.ModItems;
import com.doctornowhere.network.Net;
import com.doctornowhere.survival.Cult;
import com.doctornowhere.survival.Injuries;
import com.doctornowhere.survival.Life;
import com.doctornowhere.war.Ballistics;
import com.doctornowhere.war.Blast;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.Nests;
import com.doctornowhere.war.War;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityCollisionHandler;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.BooleanProperty;
import net.minecraft.state.property.EnumProperty;
import net.minecraft.state.property.IntProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;

/** The things people have built to keep each other, and everything else, out. */
public final class WarBlocks {
	private WarBlocks() {}

	private abstract static class Used extends Block {
		Used(Settings s) {
			super(s);
		}

		@Override
		protected ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, BlockHitResult hit) {
			if (player instanceof ServerPlayerEntity p) used(state, (ServerWorld) world, pos, p);
			return ActionResult.SUCCESS;
		}

		abstract void used(BlockState state, ServerWorld w, BlockPos pos, ServerPlayerEntity p);
	}

	public static class TrainBell extends Used {
		public TrainBell(Settings s) {
			super(s);
		}

		@Override
		void used(BlockState state, ServerWorld w, BlockPos pos, ServerPlayerEntity p) {
			Life.callTrain(p, pos);
		}
	}

	public static class Board extends Used {
		public Board(Settings s) {
			super(s);
		}

		@Override
		void used(BlockState state, ServerWorld w, BlockPos pos, ServerPlayerEntity p) {
			Life.board(p);
		}
	}

	/** Still on, though nobody has changed the battery. */
	public static class Radio extends Used {
		private static final VoxelShape WIDE = createCuboidShape(2, 0, 4, 14, 10, 12), DEEP = createCuboidShape(4, 0, 2, 12, 10, 14);

		public Radio(Settings s) {
			super(s);
			setDefaultState(getDefaultState().with(Properties.HORIZONTAL_FACING, Direction.NORTH).with(Properties.LIT, false));
		}

		@Override
		protected void appendProperties(StateManager.Builder<Block, BlockState> b) {
			b.add(Properties.HORIZONTAL_FACING, Properties.LIT);
		}

		@Override
		public BlockState getPlacementState(ItemPlacementContext c) {
			return getDefaultState().with(Properties.HORIZONTAL_FACING, c.getHorizontalPlayerFacing().getOpposite());
		}

		@Override
		protected VoxelShape getOutlineShape(BlockState s, BlockView w, BlockPos p, ShapeContext c) {
			return s.get(Properties.HORIZONTAL_FACING).getAxis() == Direction.Axis.Z ? WIDE : DEEP;
		}

		@Override
		void used(BlockState state, ServerWorld w, BlockPos pos, ServerPlayerEntity p) {
			boolean on = !state.get(Properties.LIT);
			w.setBlockState(pos, state.with(Properties.LIT, on));
			w.playSound(null, pos, net.minecraft.sound.SoundEvents.BLOCK_LEVER_CLICK, net.minecraft.sound.SoundCategory.BLOCKS, 0.6F, on ? 1.2F : 0.8F);
			if (!on && p.getRandom().nextInt(4) == 0) com.doctornowhere.war.Roads.later(20 * (6 + p.getRandom().nextInt(8)), () -> { // it does not care for that
				if (w.getBlockState(pos).isOf(this) && !w.getBlockState(pos).get(Properties.LIT)) w.setBlockState(pos, w.getBlockState(pos).with(Properties.LIT, true));
			});
		}
	}

	public static class GunNest extends Used {
		private static final VoxelShape SHAPE = createCuboidShape(2, 0, 2, 14, 12, 14);

		public GunNest(Settings s) {
			super(s);
		}

		@Override
		protected VoxelShape getOutlineShape(BlockState s, BlockView w, BlockPos p, ShapeContext c) {
			return SHAPE;
		}

		@Override
		void used(BlockState state, ServerWorld w, BlockPos pos, ServerPlayerEntity p) {
			if (!w.getEntitiesByClass(VehicleEntity.class, new net.minecraft.util.math.Box(pos).expand(1), e -> true).isEmpty()) return;
			VehicleEntity v = VehicleEntity.spawn(w, Vec3d.ofBottomCenter(pos).add(0, 0.05, 0), VehicleEntity.Kind.GUN_NEST, Faction.FREE_CAMPS, p.getYaw());
			if (v == null) return;
			v.addCommandTag("block");
			v.interact(p, Hand.MAIN_HAND);
		}
	}

	/** A black doorway beside a shrine. It goes down. */
	public static class CultDoor extends Block {
		public CultDoor(Settings s) {
			super(s);
		}

		@Override
		protected void onEntityCollision(BlockState state, World world, BlockPos pos, Entity entity, EntityCollisionHandler handler, boolean inside) {
			if (entity instanceof ServerPlayerEntity p) Cult.throughDoor(p);
		}
	}

	public static class Payphone extends Used {
		public Payphone(Settings s) {
			super(s);
		}

		@Override
		void used(BlockState state, ServerWorld w, BlockPos pos, ServerPlayerEntity p) {
			Life.phone(p, pos);
		}
	}

	private static class Low extends Block {
		private final VoxelShape shape;

		Low(Settings s, double height) {
			super(s);
			shape = createCuboidShape(1, 0, 1, 15, height, 15);
		}

		@Override
		protected VoxelShape getOutlineShape(BlockState s, BlockView w, BlockPos p, ShapeContext c) {
			return shape;
		}

		@Override
		protected BlockState getStateForNeighborUpdate(BlockState state, net.minecraft.world.WorldView world, net.minecraft.world.tick.ScheduledTickView tick, BlockPos pos, Direction d, BlockPos np, BlockState ns, Random random) {
			return d == Direction.DOWN && !ns.isSideSolidFullSquare(world, np, Direction.UP) ? net.minecraft.block.Blocks.AIR.getDefaultState() : state;
		}
	}

	public static class Wire extends Block {
		public Wire(Settings s) {
			super(s);
		}

		@Override
		protected void onEntityCollision(BlockState state, World world, BlockPos pos, Entity e, EntityCollisionHandler handler, boolean inside) {
			e.slowMovement(state, new Vec3d(0.25, 0.4, 0.25));
			if (world instanceof ServerWorld w && e instanceof LivingEntity l && e.age % 14 == 0 && (Math.abs(e.getX() - e.lastX) > 0.003 || Math.abs(e.getZ() - e.lastZ) > 0.003)) {
				if (l instanceof SoldierEntity s && !s.attacker) return;
				Ballistics.maul(w, l, null, 1.6F);
				if (l instanceof ServerPlayerEntity p && w.getRandom().nextInt(5) == 0) Injuries.bleed(p);
			}
		}
	}

	public static class Mine extends Low {
		public Mine(Settings s) {
			super(s, 2);
		}

		@Override
		protected void onEntityCollision(BlockState state, World world, BlockPos pos, Entity e, EntityCollisionHandler handler, boolean inside) {
			if (!(world instanceof ServerWorld w) || !(e instanceof LivingEntity || e instanceof VehicleEntity) || e instanceof PlayerEntity p && (p.isCreative() || p.isSneaking())) return;
			w.removeBlock(pos, false);
			Blast.at(w, null, Vec3d.ofCenter(pos), 2.6F, false, false);
			if (e instanceof VehicleEntity v) v.hurt(260, null);
		}
	}

	public static class Trap extends Low {
		public static final BooleanProperty SHUT = BooleanProperty.of("shut");

		public Trap(Settings s) {
			super(s, 3);
			setDefaultState(getDefaultState().with(SHUT, false));
		}

		@Override
		protected void appendProperties(StateManager.Builder<Block, BlockState> b) {
			b.add(SHUT);
		}

		@Override
		protected void onEntityCollision(BlockState state, World world, BlockPos pos, Entity e, EntityCollisionHandler handler, boolean inside) {
			if (!(world instanceof ServerWorld w) || !(e instanceof LivingEntity l)) return;
			if (state.get(SHUT)) {
				if (e instanceof ServerPlayerEntity p && !p.isCreative() && p.age % 60 < 40) e.slowMovement(state, new Vec3d(0.05, 0.05, 0.05));
				return;
			}
			if (e instanceof PlayerEntity p && p.isCreative()) return;
			w.setBlockState(pos, state.with(SHUT, true));
			w.scheduleBlockTick(pos, this, 200);
			w.playSound(null, pos, net.minecraft.sound.SoundEvents.BLOCK_IRON_TRAPDOOR_CLOSE, net.minecraft.sound.SoundCategory.BLOCKS, 1.6F, 0.6F);
			Ballistics.maul(w, l, null, 5);
			if (l instanceof ServerPlayerEntity p) Injuries.breakLeg(p);
		}

		@Override
		protected void scheduledTick(BlockState state, ServerWorld world, BlockPos pos, Random random) {
			world.setBlockState(pos, state.with(SHUT, false));
		}
	}

	public static class Generator extends Used {
		public static final IntProperty FUEL = IntProperty.of("fuel", 0, 4);

		public Generator(Settings s) {
			super(s);
			setDefaultState(getDefaultState().with(FUEL, 0));
		}

		@Override
		protected void appendProperties(StateManager.Builder<Block, BlockState> b) {
			b.add(FUEL);
		}

		@Override
		void used(BlockState state, ServerWorld w, BlockPos pos, ServerPlayerEntity p) {
			ItemStack s = p.getMainHandStack();
			if (s.isOf(ModItems.FUEL) && state.get(FUEL) < 4) {
				s.decrementUnlessCreative(1, p);
				w.setBlockState(pos, state.with(FUEL, state.get(FUEL) + 1));
				power(w, pos, true);
				w.scheduleBlockTick(pos, this, 60);
			} else if (s.isOf(ModItems.CAMCORDER) && state.get(FUEL) > 0) {
				com.doctornowhere.item.Attach.put(s, "battery", 180);
				p.sendMessage(Text.literal("Charged."), true);
			} else p.sendMessage(Text.literal(state.get(FUEL) == 0 ? "Empty. It needs fuel." : "Running. " + state.get(FUEL) + " of 4 cans."), true);
		}

		@Override
		protected void scheduledTick(BlockState state, ServerWorld w, BlockPos pos, Random random) {
			if (state.get(FUEL) == 0) return;
			for (ServerPlayerEntity p : w.getPlayers()) if (p.squaredDistanceTo(Vec3d.ofCenter(pos)) < 24 * 24) Net.sound(p, "engine_generator", Vec3d.ofCenter(pos), 1F, 1F);
			com.doctornowhere.war.Noise.make(w, Vec3d.ofCenter(pos), 22, null);
			w.scheduleBlockTick(pos, this, 60);
		}

		@Override
		protected void randomTick(BlockState state, ServerWorld w, BlockPos pos, Random random) {
			if (state.get(FUEL) == 0 || random.nextInt(3) != 0) return;
			w.setBlockState(pos, state.with(FUEL, state.get(FUEL) - 1));
			if (state.get(FUEL) == 1) power(w, pos, false);
		}

		@Override
		protected void onStateReplaced(BlockState state, ServerWorld world, BlockPos pos, boolean moved) {
			super.onStateReplaced(state, world, pos, moved);
			power(world, pos, false);
		}

		private static void power(ServerWorld w, BlockPos pos, boolean on) {
			for (BlockPos p : BlockPos.iterate(pos.add(-14, -8, -14), pos.add(14, 8, 14))) {
				BlockState s = w.getBlockState(p);
				if (s.isOf(ModBlocks.FLOODLIGHT) && s.get(Properties.LIT) != on) w.setBlockState(p, s.with(Properties.LIT, on));
			}
		}
	}

	public static class Floodlight extends Block {
		public Floodlight(Settings s) {
			super(s);
			setDefaultState(getDefaultState().with(Properties.LIT, false).with(Properties.HORIZONTAL_FACING, Direction.NORTH));
		}

		@Override
		protected void appendProperties(StateManager.Builder<Block, BlockState> b) {
			b.add(Properties.LIT, Properties.HORIZONTAL_FACING);
		}

		@Override
		public BlockState getPlacementState(ItemPlacementContext c) {
			boolean near = false;
			for (BlockPos p : BlockPos.iterate(c.getBlockPos().add(-14, -8, -14), c.getBlockPos().add(14, 8, 14))) {
				BlockState s = c.getWorld().getBlockState(p);
				if (s.isOf(ModBlocks.GENERATOR) && s.get(Generator.FUEL) > 0) near = true;
			}
			return getDefaultState().with(Properties.HORIZONTAL_FACING, c.getHorizontalPlayerFacing().getOpposite()).with(Properties.LIT, near);
		}
	}

	/** Rings by itself when something that should not be there comes near. */
	public static class Alarm extends Used {
		public Alarm(Settings s) {
			super(s);
		}

		@Override
		protected void onBlockAdded(BlockState state, World world, BlockPos pos, BlockState old, boolean notify) {
			world.scheduleBlockTick(pos, this, 40);
		}

		@Override
		protected void scheduledTick(BlockState state, ServerWorld w, BlockPos pos, Random random) {
			boolean ring = !w.getEntitiesByClass(LivingEntity.class, new net.minecraft.util.math.Box(pos).expand(18, 8, 18), e -> e instanceof WatcherEntity x && x.isHunting() || e instanceof SoldierEntity s && s.getTarget() instanceof PlayerEntity).isEmpty();
			if (ring) ring(w, pos);
			w.scheduleBlockTick(pos, this, ring ? 25 : 40);
		}

		@Override
		void used(BlockState state, ServerWorld w, BlockPos pos, ServerPlayerEntity p) {
			ring(w, pos);
			w.scheduleBlockTick(pos, this, 40);
		}

		private static void ring(ServerWorld w, BlockPos pos) {
			w.playSound(null, pos, net.minecraft.sound.SoundEvents.BLOCK_BELL_USE, net.minecraft.sound.SoundCategory.BLOCKS, 3F, 1.1F);
		}
	}

	/** Planks nailed over a window. */
	public static class Boards extends Block {
		private static final EnumProperty<Direction> FACING = Properties.HORIZONTAL_FACING;

		public Boards(Settings s) {
			super(s);
			setDefaultState(getDefaultState().with(FACING, Direction.NORTH));
		}

		@Override
		protected void appendProperties(StateManager.Builder<Block, BlockState> b) {
			b.add(FACING);
		}

		@Override
		public BlockState getPlacementState(ItemPlacementContext c) {
			return getDefaultState().with(FACING, c.getHorizontalPlayerFacing().getOpposite());
		}

		private static VoxelShape shape(BlockState s) {
			return switch (s.get(FACING)) {
				case NORTH -> createCuboidShape(0, 0, 13, 16, 16, 16);
				case SOUTH -> createCuboidShape(0, 0, 0, 16, 16, 3);
				case WEST -> createCuboidShape(13, 0, 0, 16, 16, 16);
				default -> createCuboidShape(0, 0, 0, 3, 16, 16);
			};
		}

		@Override
		protected VoxelShape getOutlineShape(BlockState s, BlockView w, BlockPos p, ShapeContext c) {
			return shape(s);
		}

		@Override
		protected VoxelShape getCollisionShape(BlockState s, BlockView w, BlockPos p, ShapeContext c) {
			return shape(s);
		}
	}

	public static class NestFlesh extends Block {
		public NestFlesh(Settings s) {
			super(s);
		}

		@Override
		public void onSteppedOn(World world, BlockPos pos, BlockState state, Entity e) {
			if (world instanceof ServerWorld && e instanceof ServerPlayerEntity p && p.age % 200 == 0) Net.sound(p, "gore", Vec3d.ofCenter(pos), 0.5F, 0.7F);
			super.onSteppedOn(world, pos, state, e);
		}
	}

	/** Break it and the nest dies. It will not lie still for that. */
	public static class NestHeart extends Used {
		public NestHeart(Settings s) {
			super(s);
		}

		@Override
		void used(BlockState state, ServerWorld w, BlockPos pos, ServerPlayerEntity p) {
			Nests.cut(p, pos);
		}

		@Override
		public BlockState onBreak(World world, BlockPos pos, BlockState state, PlayerEntity player) {
			if (player instanceof ServerPlayerEntity p) Nests.killed(p, pos);
			return super.onBreak(world, pos, state, player);
		}
	}

	/** Used by the war to keep an eye on its own gun nests. */
	static boolean near(War war, BlockPos p) {
		return war.map.near(p.getX(), p.getZ(), 0) != null;
	}
}
