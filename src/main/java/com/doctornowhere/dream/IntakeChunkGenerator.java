package com.doctornowhere.dream;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.block.BlockState;
import net.minecraft.registry.RegistryEntryLookup;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.RegistryOps;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.gen.chunk.ChunkGenerator;

/** Copies {@link IntakeLayout} into chunks. */
public class IntakeChunkGenerator extends DreamChunkGenerator {
	public static final MapCodec<IntakeChunkGenerator> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(RegistryOps.getEntryLookupCodec(RegistryKeys.BIOME)).apply(i, i.stable(IntakeChunkGenerator::new)));

	public IntakeChunkGenerator(RegistryEntryLookup<Biome> biomes) {
		super(biomes);
	}

	@Override
	protected MapCodec<? extends ChunkGenerator> getCodec() {
		return CODEC;
	}

	@Override
	protected BlockState block(int x, int y, int z, boolean gore) {
		return IntakeLayout.at(x, y, z, gore);
	}

	@Override
	protected int lowest() {
		return IntakeLayout.LOWEST;
	}

	@Override
	protected int highest() {
		return IntakeLayout.HIGHEST;
	}
}
