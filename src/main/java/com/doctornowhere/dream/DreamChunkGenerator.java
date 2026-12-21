package com.doctornowhere.dream;

import com.doctornowhere.config.DnConfig;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.block.BlockState;
import net.minecraft.registry.RegistryEntryLookup;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.RegistryOps;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.ChunkRegion;
import net.minecraft.world.HeightLimitView;
import net.minecraft.world.Heightmap;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.source.BiomeAccess;
import net.minecraft.world.biome.source.FixedBiomeSource;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.gen.StructureAccessor;
import net.minecraft.world.gen.chunk.Blender;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.minecraft.world.gen.chunk.VerticalBlockSample;
import net.minecraft.world.gen.noise.NoiseConfig;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Copies {@link DreamLayout} into chunks. */
public class DreamChunkGenerator extends ChunkGenerator {
	public static final RegistryKey<Biome> BIOME = RegistryKey.of(RegistryKeys.BIOME, com.doctornowhere.DoctorNowhereMod.id("dream"));
	public static final MapCodec<DreamChunkGenerator> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(RegistryOps.getEntryLookupCodec(RegistryKeys.BIOME)).apply(i, i.stable(DreamChunkGenerator::new)));

	public DreamChunkGenerator(RegistryEntryLookup<Biome> biomes) {
		super(new FixedBiomeSource(biomes.getOrThrow(BIOME)));
	}

	@Override
	protected MapCodec<? extends ChunkGenerator> getCodec() {
		return CODEC;
	}

	protected BlockState block(int x, int y, int z, boolean gore) {
		return DreamLayout.at(x, y, z, gore);
	}

	protected int lowest() {
		return DreamLayout.LOWEST;
	}

	protected int highest() {
		return DreamLayout.HIGHEST;
	}

	@Override
	public CompletableFuture<Chunk> populateNoise(Blender blender, NoiseConfig noise, StructureAccessor structures, Chunk chunk) {
		boolean gore = DnConfig.get().environment.bloodLikeEffects;
		BlockPos.Mutable at = new BlockPos.Mutable();
		int x0 = chunk.getPos().getStartX(), z0 = chunk.getPos().getStartZ();
		for (int x = x0; x < x0 + 16; x++) {
			for (int z = z0; z < z0 + 16; z++) {
				for (int y = lowest(); y <= highest(); y++) {
					BlockState s = block(x, y, z, gore);
					if (!s.isAir()) chunk.setBlockState(at.set(x, y, z), s);
				}
			}
		}
		return CompletableFuture.completedFuture(chunk);
	}

	@Override
	public void carve(ChunkRegion region, long seed, NoiseConfig noise, BiomeAccess biomes, StructureAccessor structures, Chunk chunk) { }

	@Override
	public void buildSurface(ChunkRegion region, StructureAccessor structures, NoiseConfig noise, Chunk chunk) { }

	@Override
	public void populateEntities(ChunkRegion region) { }

	@Override
	public int getWorldHeight() {
		return 128;
	}

	@Override
	public int getSeaLevel() {
		return 0;
	}

	@Override
	public int getMinimumY() {
		return 0;
	}

	@Override
	public int getHeight(int x, int z, Heightmap.Type type, HeightLimitView world, NoiseConfig noise) {
		return highest() + 1;
	}

	@Override
	public VerticalBlockSample getColumnSample(int x, int z, HeightLimitView world, NoiseConfig noise) {
		BlockState[] column = new BlockState[highest() + 1];
		for (int y = 0; y < column.length; y++) column[y] = block(x, y, z, true);
		return new VerticalBlockSample(0, column);
	}

	@Override
	public void appendDebugHudText(List<String> text, NoiseConfig noise, BlockPos pos) { }
}
