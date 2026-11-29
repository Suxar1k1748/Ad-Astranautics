package com.ad_astranautics.core.mixin.world;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(BlockAttachedEntity.class)
public interface BlockAttachedEntityAccessor {

    @Accessor("pos")
    BlockPos ad_astranautics$getAttachedPos();

    @Accessor("pos")
    void ad_astranautics$setAttachedPos(BlockPos pos);

    @Invoker("recalculateBoundingBox")
    void ad_astranautics$recalculateBoundingBox();
}
