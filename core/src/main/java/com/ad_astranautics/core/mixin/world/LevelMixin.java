package com.ad_astranautics.core.mixin.world;

import com.ad_astranautics.core.sable.shipyard.ShipyardContext;
import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import com.ad_astranautics.core.util.SpaceUtil;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.TickingBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.EmptyLevelChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.function.Consumer;

@Mixin(value = Level.class, priority = 1100)
public class LevelMixin {

    @Unique
    @Nullable
    private static LevelChunk ad_astranautics$getStoredShipPlotChunk(Level self, BlockPos pos) {
        if (!(self instanceof ServerLevel sl) || sl.getServer() == null || !ShipyardManager.isStoredInShipyard(sl, pos)) {
            return null;
        }
        ServerSubLevel ship = ShipyardManager.resolveSubLevel(sl.getServer(), pos);
        if (ship != null && ship.getPlot() != null) {
            return ship.getPlot().getChunk(ship.getPlot().toLocal(new ChunkPos(pos)));
        }
        return null;
    }

    @Unique
    @Nullable
    private static ServerLevel ad_astranautics$resolveStoredShipyardLevel(Level self, BlockPos pos) {
        if (!(self instanceof ServerLevel sl) || sl.getServer() == null || !ShipyardManager.isStoredInShipyard(sl, pos)) {
            return null;
        }
        return ShipyardManager.getShipyardLevel(sl.getServer());
    }

    // координаты вне сетки плотов в активном контексте корабля уходят в его реальное измерение
    @Unique
    @Nullable
    private static ServerLevel ad_astranautics$resolveGameplayWorldForPos(Level self, BlockPos pos) {
        if (!ShipyardManager.isShipyardLevel(self) || pos == null || ShipyardManager.isShipyardPlotOrCoordinates(pos)) {
            return null;
        }
        ServerLevel gameplayLevel = ShipyardContext.resolveGameplayLevel(self, null);
        return gameplayLevel != self ? gameplayLevel : null;
    }

    @Unique
    @Nullable
    private static ServerLevel ad_astranautics$resolveGameplayForEnv(Level self, boolean requireWeather) {
        if (!ShipyardManager.isShipyardLevel(self)) {
            return null;
        }
        if (requireWeather && !ShipyardContext.shouldDelegateWeather()) {
            return null;
        }
        ServerLevel gameplayLevel = ShipyardContext.resolveGameplayLevel(self, null);
        return gameplayLevel != self ? gameplayLevel : null;
    }

    @Inject(method = "isRaining", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$stopRainInSpace(CallbackInfoReturnable<Boolean> cir) {
        Level level = (Level) (Object) this;
        if (SpaceUtil.isSpaceLevel(level)) {
            cir.setReturnValue(false);
            return;
        }
        ServerLevel gameplayLevel = ad_astranautics$resolveGameplayForEnv(level, true);
        if (gameplayLevel != null && ShipyardContext.enterDelegation()) {
            try {
                cir.setReturnValue(gameplayLevel.isRaining());
            } finally {
                ShipyardContext.exitDelegation();
            }
        }
    }

    @Inject(method = "getRainLevel", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$stopRainLevelInSpace(float partialTicks, CallbackInfoReturnable<Float> cir) {
        Level level = (Level) (Object) this;
        if (SpaceUtil.isSpaceLevel(level)) {
            cir.setReturnValue(0.0f);
            return;
        }
        ServerLevel gameplayLevel = ad_astranautics$resolveGameplayForEnv(level, true);
        if (gameplayLevel != null && ShipyardContext.enterDelegation()) {
            try {
                cir.setReturnValue(gameplayLevel.getRainLevel(partialTicks));
            } finally {
                ShipyardContext.exitDelegation();
            }
        }
    }

    @Inject(method = "isThundering", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$delegateShipyardThundering(CallbackInfoReturnable<Boolean> cir) {
        Level level = (Level) (Object) this;
        ServerLevel gameplayLevel = ad_astranautics$resolveGameplayForEnv(level, true);
        if (gameplayLevel != null && ShipyardContext.enterDelegation()) {
            try {
                cir.setReturnValue(gameplayLevel.isThundering());
            } finally {
                ShipyardContext.exitDelegation();
            }
        }
    }

    @Inject(method = "getThunderLevel", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$delegateShipyardThunderLevel(float partialTicks, CallbackInfoReturnable<Float> cir) {
        Level level = (Level) (Object) this;
        ServerLevel gameplayLevel = ad_astranautics$resolveGameplayForEnv(level, true);
        if (gameplayLevel != null && ShipyardContext.enterDelegation()) {
            try {
                cir.setReturnValue(gameplayLevel.getThunderLevel(partialTicks));
            } finally {
                ShipyardContext.exitDelegation();
            }
        }
    }

    @Inject(method = "isRainingAt", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$delegateShipyardRainingAt(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        Level level = (Level) (Object) this;
        if (pos == null) {
            return;
        }
        ServerLevel gameplayLevel = ad_astranautics$resolveGameplayForEnv(level, true);
        if (gameplayLevel == null) {
            return;
        }
        BlockPos lookupPos = pos;
        if (ShipyardManager.isShipyardPlot(pos)) {
            ServerSubLevel ship = ShipyardManager.resolveSubLevel(level, pos);
            if (ship != null && !ship.isRemoved()) {
                lookupPos = BlockPos.containing(ship.logicalPose().transformPosition(Vec3.atCenterOf(pos)));
            }
        }
        if (ShipyardContext.enterDelegation()) {
            try {
                cir.setReturnValue(gameplayLevel.isRainingAt(lookupPos));
            } finally {
                ShipyardContext.exitDelegation();
            }
        }
    }

    @Inject(method = "getDayTime", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$delegateShipyardDayTime(CallbackInfoReturnable<Long> cir) {
        Level level = (Level) (Object) this;
        ServerLevel gameplayLevel = ad_astranautics$resolveGameplayForEnv(level, false);
        if (gameplayLevel != null && ShipyardContext.enterDelegation()) {
            try {
                cir.setReturnValue(gameplayLevel.getDayTime());
            } finally {
                ShipyardContext.exitDelegation();
            }
        }
    }

    @Inject(method = "isDay", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$delegateShipyardIsDay(CallbackInfoReturnable<Boolean> cir) {
        Level level = (Level) (Object) this;
        ServerLevel gameplayLevel = ad_astranautics$resolveGameplayForEnv(level, false);
        if (gameplayLevel != null && ShipyardContext.enterDelegation()) {
            try {
                cir.setReturnValue(gameplayLevel.isDay());
            } finally {
                ShipyardContext.exitDelegation();
            }
        }
    }

    @Inject(method = "isNight", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$delegateShipyardIsNight(CallbackInfoReturnable<Boolean> cir) {
        Level level = (Level) (Object) this;
        ServerLevel gameplayLevel = ad_astranautics$resolveGameplayForEnv(level, false);
        if (gameplayLevel != null && ShipyardContext.enterDelegation()) {
            try {
                cir.setReturnValue(gameplayLevel.isNight());
            } finally {
                ShipyardContext.exitDelegation();
            }
        }
    }

    @Inject(method = "getSkyDarken", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$delegateShipyardSkyDarken(CallbackInfoReturnable<Integer> cir) {
        Level level = (Level) (Object) this;
        ServerLevel gameplayLevel = ad_astranautics$resolveGameplayForEnv(level, false);
        if (gameplayLevel != null && ShipyardContext.enterDelegation()) {
            try {
                cir.setReturnValue(gameplayLevel.getSkyDarken());
            } finally {
                ShipyardContext.exitDelegation();
            }
        }
    }

    @Inject(method = "getBlockState", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$delegateShipyardBlockState(BlockPos pos, CallbackInfoReturnable<BlockState> cir) {
        Level self = (Level) (Object) this;
        if (ShipyardManager.isShipyardLevel(self)) {
            ServerLevel gameplayLevel = ad_astranautics$resolveGameplayWorldForPos(self, pos);
            if (gameplayLevel != null && ShipyardContext.enterDelegation()) {
                try {
                    cir.setReturnValue(gameplayLevel.getBlockState(pos));
                } finally {
                    ShipyardContext.exitDelegation();
                }
            }
            return;
        }

        LevelChunk plotChunk = ad_astranautics$getStoredShipPlotChunk(self, pos);
        if (plotChunk != null) {
            cir.setReturnValue(plotChunk.getBlockState(pos));
            return;
        }
        ServerLevel shipyard = ad_astranautics$resolveStoredShipyardLevel(self, pos);
        if (shipyard != null) {
            cir.setReturnValue(shipyard.getBlockState(pos));
            return;
        }

        if (SpaceUtil.isSablePlotChunk(self, pos)) {
            return;
        }

        if (SpaceUtil.isSpaceLevel(self)) {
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
    }

    @Inject(method = "getBlockEntity", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$delegateShipyardBlockEntity(BlockPos pos, CallbackInfoReturnable<BlockEntity> cir) {
        Level self = (Level) (Object) this;
        if (ShipyardManager.isShipyardLevel(self)) {
            ServerLevel gameplayLevel = ad_astranautics$resolveGameplayWorldForPos(self, pos);
            if (gameplayLevel != null && ShipyardContext.enterDelegation()) {
                try {
                    cir.setReturnValue(gameplayLevel.getBlockEntity(pos));
                } finally {
                    ShipyardContext.exitDelegation();
                }
            }
            return;
        }

        LevelChunk plotChunk = ad_astranautics$getStoredShipPlotChunk(self, pos);
        if (plotChunk != null) {
            cir.setReturnValue(plotChunk.getBlockEntity(pos));
            return;
        }
        ServerLevel shipyard = ad_astranautics$resolveStoredShipyardLevel(self, pos);
        if (shipyard != null) {
            cir.setReturnValue(shipyard.getBlockEntity(pos));
            return;
        }

        if (SpaceUtil.isSablePlotChunk(self, pos)) {
            return;
        }

        if (SpaceUtil.isSpaceLevel(self)) {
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
    }

    @Inject(method = "getFluidState", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$spaceVirtualVoidFluid(BlockPos pos, CallbackInfoReturnable<FluidState> cir) {
        Level self = (Level) (Object) this;
        if (ShipyardManager.isShipyardLevel(self)) {
            ServerLevel gameplayLevel = ad_astranautics$resolveGameplayWorldForPos(self, pos);
            if (gameplayLevel != null && ShipyardContext.enterDelegation()) {
                try {
                    cir.setReturnValue(gameplayLevel.getFluidState(pos));
                } finally {
                    ShipyardContext.exitDelegation();
                }
            }
            return;
        }

        LevelChunk plotChunk = ad_astranautics$getStoredShipPlotChunk(self, pos);
        if (plotChunk != null) {
            cir.setReturnValue(plotChunk.getFluidState(pos));
            return;
        }
        ServerLevel shipyard = ad_astranautics$resolveStoredShipyardLevel(self, pos);
        if (shipyard != null) {
            cir.setReturnValue(shipyard.getFluidState(pos));
            return;
        }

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
    private void ad_astranautics$delegateShipyardSetBlock(BlockPos pos, BlockState state, int flags, int recursionLeft, CallbackInfoReturnable<Boolean> cir) {
        Level self = (Level) (Object) this;
        if (ShipyardManager.isShipyardLevel(self)) {
            ServerLevel gameplayLevel = ad_astranautics$resolveGameplayWorldForPos(self, pos);
            if (gameplayLevel != null && ShipyardContext.enterDelegation()) {
                try {
                    cir.setReturnValue(gameplayLevel.setBlock(pos, state, flags, recursionLeft));
                } finally {
                    ShipyardContext.exitDelegation();
                }
            }
            return;
        }

        ServerLevel shipyard = ad_astranautics$resolveStoredShipyardLevel(self, pos);
        if (shipyard != null) {
            cir.setReturnValue(shipyard.setBlock(pos, state, flags, recursionLeft));
            return;
        }

        if (SpaceUtil.isSablePlotChunk(self, pos)) {
            return;
        }

        if (SpaceUtil.isSpaceLevel(self)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "destroyBlock", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$delegateShipyardDestroyBlock(BlockPos pos, boolean dropBlock, Entity entity, int recursionLeft, CallbackInfoReturnable<Boolean> cir) {
        Level self = (Level) (Object) this;
        if (ShipyardManager.isShipyardLevel(self)) {
            ServerLevel gameplayLevel = ad_astranautics$resolveGameplayWorldForPos(self, pos);
            if (gameplayLevel != null && ShipyardContext.enterDelegation()) {
                try {
                    cir.setReturnValue(gameplayLevel.destroyBlock(pos, dropBlock, entity, recursionLeft));
                } finally {
                    ShipyardContext.exitDelegation();
                }
            }
            return;
        }

        ServerLevel shipyard = ad_astranautics$resolveStoredShipyardLevel(self, pos);
        if (shipyard != null) {
            cir.setReturnValue(shipyard.destroyBlock(pos, dropBlock, entity, recursionLeft));
        }
    }

    // Ванильный isLoaded режет всё за пределами -64..320 из-за чего сущности на высоте сразу замирают
    @Inject(method = "isLoaded", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$unlimitedSpaceIsLoaded(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        Level self = (Level) (Object) this;
        if (ShipyardManager.isShipyardPlotOrCoordinates(pos)) {
            cir.setReturnValue(true);
            return;
        }
        if (ShipyardManager.isShipyardLevel(self)) {
            ServerLevel gameplayLevel = ad_astranautics$resolveGameplayWorldForPos(self, pos);
            if (gameplayLevel != null && ShipyardContext.enterDelegation()) {
                try {
                    cir.setReturnValue(gameplayLevel.isLoaded(pos));
                } finally {
                    ShipyardContext.exitDelegation();
                }
                return;
            }
        }
        if (SpaceUtil.isSpaceLevel(self)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "isInWorldBounds", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$unlimitedSpaceWorldBounds(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        Level self = (Level) (Object) this;
        if (ShipyardManager.isShipyardPlotOrCoordinates(pos)) {
            cir.setReturnValue(!self.isOutsideBuildHeight(pos));
            return;
        }
        if (ShipyardManager.isShipyardLevel(self)) {
            ServerLevel gameplayLevel = ad_astranautics$resolveGameplayWorldForPos(self, pos);
            if (gameplayLevel != null && ShipyardContext.enterDelegation()) {
                try {
                    cir.setReturnValue(gameplayLevel.isInWorldBounds(pos));
                } finally {
                    ShipyardContext.exitDelegation();
                }
                return;
            }
        }
        if (SpaceUtil.isSpaceLevel(self)) {
            cir.setReturnValue(true);
        }
    }

    // Снимаем отсечку по высоте -64..320 в проверке области чанков
    public boolean hasChunksAt(int fromX, int fromY, int fromZ, int toX, int toY, int toZ) {
        Level self = (Level) (Object) this;
        boolean plotCoords = ShipyardManager.isShipyardPlotOrCoordinates(fromX >> 4, fromZ >> 4)
                && ShipyardManager.isShipyardPlotOrCoordinates(toX >> 4, toZ >> 4);
        if (SpaceUtil.isSpaceLevel(self) || plotCoords) {
            return true;
        }
        if (ShipyardManager.isShipyardLevel(self)) {
            ServerLevel gameplayLevel = ad_astranautics$resolveGameplayForEnv(self, false);
            if (gameplayLevel != null && ShipyardContext.enterDelegation()) {
                try {
                    return gameplayLevel.hasChunksAt(fromX, fromY, fromZ, toX, toY, toZ);
                } finally {
                    ShipyardContext.exitDelegation();
                }
            }
        }
        if (fromY >= self.getMaxBuildHeight() && self.hasChunksAt(fromX, fromZ, toX, toZ)) {
            return true;
        }
        return toY >= self.getMinBuildHeight() && fromY < self.getMaxBuildHeight() && self.hasChunksAt(fromX, fromZ, toX, toZ);
    }

    @WrapOperation(
            method = "tickBlockEntities",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/ArrayList;forEach(Ljava/util/function/Consumer;)V"
            )
    )
    private void ad_astranautics$wrapFreshBlockEntitiesOnLoad(
            ArrayList<BlockEntity> list,
            Consumer<BlockEntity> action,
            Operation<Void> original
    ) {
        Level self = (Level) (Object) this;
        if (!ShipyardManager.isShipyardLevel(self)) {
            original.call(list, action);
            return;
        }
        original.call(list, (Consumer<BlockEntity>) be -> {
            ServerSubLevel ship = ShipyardManager.resolveSubLevel(self, be.getBlockPos());
            ShipyardContext.withShipTick(ship, true, () -> action.accept(be));
        });
    }

    @WrapOperation(
            method = "tickBlockEntities",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/block/entity/TickingBlockEntity;tick()V"
            )
    )
    private void ad_astranautics$wrapBlockEntityTick(TickingBlockEntity ticker, Operation<Void> original) {
        Level self = (Level) (Object) this;
        if (!ShipyardManager.isShipyardLevel(self)) {
            original.call(ticker);
            return;
        }
        BlockPos pos = ticker.getPos();
        ServerSubLevel ship = pos != null ? ShipyardManager.resolveSubLevel(self, pos) : null;
        ShipyardContext.withShipTick(ship, true, () -> original.call(ticker));
    }

}

