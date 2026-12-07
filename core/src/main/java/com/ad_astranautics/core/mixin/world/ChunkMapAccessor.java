package com.ad_astranautics.core.mixin.world;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ChunkMap.class)
public interface ChunkMapAccessor {

    @Accessor("updatingChunkMap")
    Long2ObjectLinkedOpenHashMap<ChunkHolder> ad_astranautics$getUpdatingChunkMap();

    @Accessor("pendingUnloads")
    Long2ObjectLinkedOpenHashMap<ChunkHolder> ad_astranautics$getPendingUnloads();

    @Accessor("visibleChunkMap")
    Long2ObjectLinkedOpenHashMap<ChunkHolder> ad_astranautics$getVisibleChunkMap();

    @Accessor("level")
    ServerLevel ad_astranautics$getLevel();

    @Mutable
    @Accessor("modified")
    void ad_astranautics$setModified(boolean modified);

    @Invoker("promoteChunkMap")
    boolean ad_astranautics$promoteChunkMap();

    @Accessor("entityMap")
    Int2ObjectMap<Object> ad_astranautics$getEntityMap();

    @Invoker("onFullChunkStatusChange")
    void ad_astranautics$onFullChunkStatusChange(ChunkPos chunkPos, FullChunkStatus fullChunkStatus);
}
