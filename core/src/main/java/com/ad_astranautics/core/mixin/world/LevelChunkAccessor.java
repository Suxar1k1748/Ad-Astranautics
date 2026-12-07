package com.ad_astranautics.core.mixin.world;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(LevelChunk.class)
public interface LevelChunkAccessor {

    @Invoker("removeBlockEntityTicker")
    void ad_astranautics$removeBlockEntityTicker(BlockPos pos);

    @Invoker("removeGameEventListener")
    <T extends BlockEntity> void ad_astranautics$removeGameEventListener(T blockEntity, ServerLevel level);
}
