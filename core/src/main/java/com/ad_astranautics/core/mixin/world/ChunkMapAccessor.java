package com.ad_astranautics.core.mixin.world;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;
import net.minecraft.server.level.ServerLevel;

@Mixin(ChunkMap.class)
public interface ChunkMapAccessor {

    @Accessor("updatingChunkMap")
    Long2ObjectLinkedOpenHashMap<ChunkHolder> ad_astranautics$getUpdatingChunkMap();

    @Accessor("level")
    ServerLevel ad_astranautics$getLevel();

    @Mutable
    @Accessor("modified")
    void ad_astranautics$setModified(boolean modified);

    @Invoker("promoteChunkMap")
    boolean ad_astranautics$promoteChunkMap();
}
