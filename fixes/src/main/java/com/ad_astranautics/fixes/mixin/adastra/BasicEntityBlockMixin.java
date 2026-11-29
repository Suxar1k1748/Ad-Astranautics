package com.ad_astranautics.fixes.mixin.adastra;

import com.ad_astranautics.core.flag.FlagWaypointManager;
import earth.terrarium.adastra.common.blocks.FlagBlock;
import earth.terrarium.adastra.common.blocks.base.BasicEntityBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BasicEntityBlock.class)
public abstract class BasicEntityBlockMixin {

    @Inject(method = "onRemove", at = @At("HEAD"))
    private void ad_astranautics$cleanupFlagWaypoint(
            BlockState state,
            Level level,
            BlockPos pos,
            BlockState newState,
            boolean movedByPiston,
            CallbackInfo ci
    ) {
        if (!level.isClientSide() && (Object) this instanceof FlagBlock && !state.is(newState.getBlock())) {
            BlockPos upperPos = state.getValue(FlagBlock.HALF) == DoubleBlockHalf.LOWER ? pos.above() : pos;
            FlagWaypointManager.onFlagRemoved(level, upperPos);
        }
    }
}
