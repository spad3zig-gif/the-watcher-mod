package com.doctornowhere.dream;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.block.BlockState;
import net.minecraft.registry.RegistryEntryLookup;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.RegistryOps;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.gen.chunk.ChunkGenerator;

/** Copies {@link ElsewhereLayout} into chunks. */
public class ElsewhereChunkGenerator extends DreamChunkGenerator {
	public static final MapCodec<ElsewhereChunkGenerator> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(RegistryOps.getEntryLookupCodec(RegistryKeys.BIOME)).apply(i, i.stable(ElsewhereChunkGenerator::new)));

	public ElsewhereChunkGenerator(RegistryEntryLookup<Biome> biomes) {
		super(biomes);
	}

	@Override
	protected MapCodec<? extends ChunkGenerator> getCodec() {
		return CODEC;
	}

	@Override
	protected BlockState block(int x, int y, int z, boolean gore) {
		return ElsewhereLayout.at(x, y, z);
	}

	@Override
	protected int lowest() {
		return ElsewhereLayout.LOWEST;
	}

	@Override
	protected int highest() {
		return ElsewhereLayout.HIGHEST;
	}
}
