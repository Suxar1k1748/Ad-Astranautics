package com.ad_astranautics.core.mixin.world;

import com.ad_astranautics.core.sable.plot.PlotGridConstants;
import com.ad_astranautics.core.util.SpaceUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.EmptyLevelChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Level.class, priority = 1100)
public class LevelMixin {

    @Inject(method = "isRaining", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$stopRainInSpace(CallbackInfoReturnable<Boolean> cir) {
        Level level = (Level) (Object) this;
        if (SpaceUtil.isSpaceLevel(level)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "getRainLevel", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$stopRainLevelInSpace(float partialTicks, CallbackInfoReturnable<Float> cir) {
        Level level = (Level) (Object) this;
        if (SpaceUtil.isSpaceLevel(level)) {
            cir.setReturnValue(0.0f);
        }
    }

    @Inject(method = "getBlockState", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$spaceVirtualVoidBlockState(BlockPos pos, CallbackInfoReturnable<BlockState> cir) {
        Level self = (Level) (Object) this;
        if (!SpaceUtil.isSpaceLevel(self) || SpaceUtil.isSablePlotChunk(self, pos)) {
            return;
        }
        if (self.isOutsideBuildHeight(pos)) {
            cir.setReturnValue(Blocks.AIR.defaultBlockState());
            return;
        }
        LevelChunk existing = self.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (existing == null || existing instanceof EmptyLevelChunk) {
            cir.setReturnValue(Blocks.AIR.defaultBlockState());
        } else {
            cir.setReturnValue(existing.getBlockState(pos));
        }
    }

    @Inject(method = "getBlockEntity", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$spaceVirtualVoidBlockEntity(BlockPos pos, CallbackInfoReturnable<BlockEntity> cir) {
        Level self = (Level) (Object) this;
        if (!SpaceUtil.isSpaceLevel(self) || SpaceUtil.isSablePlotChunk(self, pos)) {
            return;
        }
        if (self.isOutsideBuildHeight(pos)) {
            cir.setReturnValue(null);
            return;
        }
        LevelChunk existing = self.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (existing == null || existing instanceof EmptyLevelChunk) {
            cir.setReturnValue(null);
        } else {
            cir.setReturnValue(existing.getBlockEntity(pos));
        }
    }

    @Inject(method = "getFluidState", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$spaceVirtualVoidFluid(BlockPos pos, CallbackInfoReturnable<FluidState> cir) {
        Level self = (Level) (Object) this;
        if (!SpaceUtil.isSpaceLevel(self) || SpaceUtil.isSablePlotChunk(self, pos)) {
            return;
        }
        if (self.isOutsideBuildHeight(pos)) {
            cir.setReturnValue(Fluids.EMPTY.defaultFluidState());
            return;
        }
        LevelChunk existing = self.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (existing == null || existing instanceof EmptyLevelChunk) {
            cir.setReturnValue(Fluids.EMPTY.defaultFluidState());
        } else {
            cir.setReturnValue(existing.getFluidState(pos));
        }
    }

    @Inject(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$blockSetBlockOutsideSpacePlots(BlockPos pos, BlockState state, int flags, int recursionLeft, CallbackInfoReturnable<Boolean> cir) {
        Level self = (Level) (Object) this;
        if (SpaceUtil.isSpaceLevel(self) && !SpaceUtil.isSablePlotChunk(self, pos)) {
            cir.setReturnValue(false);
        }
    }

    // Ванильный isLoaded режет всё за пределами -64..320 из-за чего сущности на высоте сразу замирают
    @Inject(method = "isLoaded", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$unlimitedSpaceIsLoaded(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        Level self = (Level) (Object) this;
        if (PlotGridConstants.isPlotGridBlock(pos.getX(), pos.getZ())) {
            cir.setReturnValue(true);
            return;
        }
        if (SpaceUtil.isSpaceLevel(self)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "isInWorldBounds", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$unlimitedSpaceWorldBounds(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        Level self = (Level) (Object) this;
        if (PlotGridConstants.isPlotGridBlock(pos.getX(), pos.getZ())) {
            cir.setReturnValue(!self.isOutsideBuildHeight(pos));
            return;
        }
        if (SpaceUtil.isSpaceLevel(self)) {
            cir.setReturnValue(true);
        }
    }

    // Снимаем отсечку по высоте -64..320 в проверке области чанков
    public boolean hasChunksAt(int fromX, int fromY, int fromZ, int toX, int toY, int toZ) {
        Level self = (Level) (Object) this;
        boolean plotCoords = PlotGridConstants.isPlotGridChunk(fromX >> 4, fromZ >> 4)
                && PlotGridConstants.isPlotGridChunk(toX >> 4, toZ >> 4);
        if (SpaceUtil.isSpaceLevel(self) || plotCoords) {
            return true;
        }
        if (fromY >= self.getMaxBuildHeight() && self.hasChunksAt(fromX, fromZ, toX, toZ)) {
            return true;
        }
        return toY >= self.getMinBuildHeight() && fromY < self.getMaxBuildHeight() && self.hasChunksAt(fromX, fromZ, toX, toZ);
    }
}
