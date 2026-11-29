package com.ad_astranautics.fixes.mixin.adastra;

import earth.terrarium.adastra.common.blocks.SlidingDoorBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SlidingDoorBlock.class)
public class SlidingDoorBlockMixin {

    @Inject(method = "getCollisionShape", at = @At("HEAD"), cancellable = true)
    private void onGetCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context, CallbackInfoReturnable<VoxelShape> cir) {
        if (state.hasProperty(SlidingDoorBlock.OPEN) && state.getValue(SlidingDoorBlock.OPEN)) {
            cir.setReturnValue(Shapes.empty());
        }
        else if (state.hasProperty(SlidingDoorBlock.POWERED) && state.getValue(SlidingDoorBlock.POWERED)) {
            cir.setReturnValue(Shapes.empty());
        }
    }
}
