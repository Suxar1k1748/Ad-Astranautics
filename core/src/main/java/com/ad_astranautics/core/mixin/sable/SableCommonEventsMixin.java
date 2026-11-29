package com.ad_astranautics.core.mixin.sable;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ryanhcode.sable.SableCommonEvents;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.ad_astranautics.core.sable.shipyard.ShipyardLifecycleHelper;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import net.minecraft.core.BlockPos;

@Mixin(value = SableCommonEvents.class, remap = false)
public abstract class SableCommonEventsMixin {

    // у активного корабля в верфи может быть PlotChunkHolder при null-плоте, пересылаем апдейт в активный мир вручную
    @Inject(method = "handleBlockChange", at = @At("HEAD"), cancellable = true)
    private static void ad_astranautics$guardNullPlotInHandleBlockChange(
            ServerLevel level,
            LevelChunk chunk,
            int x,
            int y,
            int z,
            BlockState oldState,
            BlockState newState,
            CallbackInfo ci
    ) {
        if (level == null || chunk == null) {
            ci.cancel();
            return;
        }
        SubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return;
        }
        ChunkPos chunkPos = chunk.getPos();
        PlotChunkHolder holder = container.getChunkHolder(chunkPos);
        if (holder != null && container.getPlot(chunkPos) == null) {
            int localX = x & 15;
            int localZ = z & 15;
            holder.handleBlockChange(localX, y, localZ, oldState, newState);
            ServerSubLevel activeShip = ShipyardManager.getShipForChunk(chunkPos.x, chunkPos.z);
            if (activeShip != null && !activeShip.isRemoved()
                    && !ShipyardLifecycleHelper.isDisassembling(activeShip)
                    && activeShip.getPlot() != null) {
                BlockPos blockPos = new BlockPos(x, y, z);
                activeShip.getPlot().updateBoundingBox();
                activeShip.getPlot().expandIfNecessary(blockPos);

                if (oldState != newState) {
                    var floatingController = activeShip.getFloatingBlockController();
                    if (floatingController != null) {
                        floatingController.queueRemoveFloatingBlock(oldState, blockPos);
                        floatingController.queueAddFloatingBlock(newState, blockPos);
                    }
                }
                var heatMap = activeShip.getHeatMapManager();
                if (heatMap != null) {
                    if (oldState.isAir() && !newState.isAir()) {
                        heatMap.onSolidAdded(blockPos);
                    } else if (!oldState.isAir() && newState.isAir()) {
                        heatMap.onSolidRemoved(blockPos);
                    }
                }

                Level activeLevel = activeShip.getLevel();
                if (activeLevel instanceof ServerLevel serverActiveLevel) {
                    SubLevelPhysicsSystem activePhysics = SubLevelPhysicsSystem.get(serverActiveLevel);
                    if (activePhysics != null && y >= chunk.getMinBuildHeight() && y < chunk.getMaxBuildHeight()) {
                        int sectionIdx = chunk.getSectionIndex(y);
                        LevelChunkSection section = chunk.getSection(sectionIdx);
                        activePhysics.handleBlockChange(
                                SectionPos.of(chunkPos, SectionPos.blockToSectionCoord(y)),
                                section,
                                localX,
                                y & 15,
                                localZ,
                                oldState,
                                newState
                        );
                    }
                }
            }
            ci.cancel();
        }
    }

    @Inject(
            method = "handleBlockChange",
            at = @At(
                    value = "INVOKE",
                    target = "Ldev/ryanhcode/sable/sublevel/SubLevel;isRemoved()Z"
            )
    )
    private static void ad_astranautics$onSubLevelRemovedDuringBlockBreak(ServerLevel level, LevelChunk chunk, int x, int y, int z, BlockState oldState, BlockState newState, CallbackInfo ci) {
        ChunkPos chunkPos = chunk.getPos();
        SubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container != null) {
            LevelPlot plot = container.getPlot(chunkPos);
            if (plot != null) {
                SubLevel subLevel = plot.getSubLevel();
                if (subLevel instanceof ServerSubLevel serverSubLevel && serverSubLevel.isRemoved()) {
                    Level activeLevel = serverSubLevel.getLevel();
                    ShipyardLifecycleHelper.deferSubLevelRemoval(serverSubLevel, activeLevel);
                }
            }
        }
    }

    // пробрасываем изменение блока из верфи в физику того мира, где сейчас летит корабль
    @WrapOperation(
            method = "handleBlockChange",
            at = @At(
                    value = "INVOKE",
                    target = "Ldev/ryanhcode/sable/sublevel/system/SubLevelPhysicsSystem;handleBlockChange(Lnet/minecraft/core/SectionPos;Lnet/minecraft/world/level/chunk/LevelChunkSection;IIILnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;)V"
            )
    )
    private static void ad_astranautics$routeBlockChangeToActivePhysics(
            SubLevelPhysicsSystem instance,
            SectionPos sectionPos,
            LevelChunkSection section,
            int localX,
            int localY,
            int localZ,
            BlockState oldState,
            BlockState newState,
            Operation<Void> original,
            ServerLevel level,
            LevelChunk chunk,
            int x,
            int y,
            int z
    ) {
        SubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container != null) {
            LevelPlot plot = container.getPlot(new ChunkPos(x >> 4, z >> 4));
            if (plot != null) {
                SubLevel subLevel = plot.getSubLevel();
                if (subLevel != null) {
                    if (subLevel.isRemoved() || ShipyardLifecycleHelper.isDisassembling(subLevel)) {
                        return;
                    }
                    Level activeLevel = subLevel.getLevel();
                    if (activeLevel instanceof ServerLevel serverActiveLevel && serverActiveLevel != level) {
                        SubLevelPhysicsSystem activePhysics = SubLevelPhysicsSystem.get(serverActiveLevel);
                        if (activePhysics != null) {
                            activePhysics.handleBlockChange(sectionPos, section, localX, localY, localZ, oldState, newState);
                            return;
                        }
                    }
                }
            }
        }
        if (!ShipyardManager.isShipyardLevel(level)) {
            original.call(instance, sectionPos, section, localX, localY, localZ, oldState, newState);
        }
    }
}
