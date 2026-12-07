package com.ad_astranautics.core.mixin.sable;

import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(value = LevelPlot.class, remap = false)
public interface LevelPlotAccessor {

    @Invoker("newChunk")
    void ad_astranautics$newChunk(ChunkPos chunkPos, LevelChunk chunk, boolean expand);

    @Accessor("biome")
    ResourceKey<Biome> ad_astranautics$getBiome();

    @Accessor("biome")
    void ad_astranautics$setBiome(ResourceKey<Biome> biome);

    @Accessor("logSize")
    int ad_astranautics$getLogSize();
}
