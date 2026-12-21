package com.doctornowhere.block;

import com.doctornowhere.dream.DreamWorld;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityCollisionHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/** A doorway full of light. Walk into it and you wake up. */
public class WayOutBlock extends Block {
	public WayOutBlock(Settings settings) {
		super(settings);
	}

	@Override
	protected void onEntityCollision(BlockState state, World world, BlockPos pos, Entity entity, EntityCollisionHandler handler, boolean inside) {
		if (entity instanceof ServerPlayerEntity player) DreamWorld.reachedExit(player);
	}
}
