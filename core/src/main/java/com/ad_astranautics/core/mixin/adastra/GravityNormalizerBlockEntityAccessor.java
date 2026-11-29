package com.ad_astranautics.core.mixin.adastra;

import earth.terrarium.adastra.common.blockentities.machines.GravityNormalizerBlockEntity;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Set;

@Mixin(GravityNormalizerBlockEntity.class)
public interface GravityNormalizerBlockEntityAccessor {
    @Accessor(value = "lastDistributedBlocks", remap = false)
    Set<BlockPos> getLastDistributedBlocks();
}
