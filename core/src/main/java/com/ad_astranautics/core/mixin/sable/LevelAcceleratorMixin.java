package com.ad_astranautics.core.mixin.sable;

import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.ryanhcode.sable.util.LevelAccelerator;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.ad_astranautics.core.sable.shipyard.ShipyardConstants;

@Mixin(value = LevelAccelerator.class, remap = false)
public abstract class LevelAcceleratorMixin {

    @Shadow
    @Final
    private Level level;

    @Shadow
    public abstract LevelChunk getChunk(BlockPos pos);

    // плоты лежат в верфи а не в игровом мире, добираем чанки из контейнера,
    // индекса на сервере или кеша верфи
    @Inject(method = "grabChunkFast", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$grabShipyardChunkFast(int chunkX, int chunkZ, long pos,
            CallbackInfoReturnable<LevelChunk> cir) {
        if (this.level == null)
            return;
        boolean isPlot = this.level.isClientSide()
                ? ShipyardConstants.isPlotGridChunk(chunkX, chunkZ)
                : ShipyardManager.isShipyardPlot(chunkX, chunkZ);
        if (isPlot) {
            SubLevelContainer container = SubLevelContainer.getContainer(this.level);
            if (container != null) {
                LevelPlot plot = container.getPlot(chunkX, chunkZ);
                if (plot != null) {
                    PlotChunkHolder holder = plot.getChunkHolder(plot.toLocal(new ChunkPos(chunkX, chunkZ)));
                    if (holder != null && holder.getChunk() != null) {
                        cir.setReturnValue(holder.getChunk());
                        return;
                    }
                }
            }

            if (!this.level.isClientSide()) {
                ServerSubLevel ship = ShipyardManager.getShipForChunk(chunkX, chunkZ);
                if (ship != null && ship.getPlot() != null) {
                    PlotChunkHolder holder = ship.getPlot()
                            .getChunkHolder(ship.getPlot().toLocal(new ChunkPos(chunkX, chunkZ)));
                    if (holder != null && holder.getChunk() != null) {
                        cir.setReturnValue(holder.getChunk());
                        return;
                    }
                }
            }

            if (this.level instanceof ServerLevel sl && sl.getServer() != null) {
                ServerLevel shipyard = ShipyardManager.getShipyardLevel(sl.getServer());
                if (shipyard != null) {
                    LevelChunk sc = shipyard.getChunkSource().getChunkNow(chunkX, chunkZ);
                    if (sc != null) {
                        cir.setReturnValue(sc);
                        return;
                    }
                }
            }
        }
    }

    @Inject(method = "getBlockEntity", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$getShipyardBlockEntity(BlockPos blockPos, CallbackInfoReturnable<BlockEntity> cir) {
        if (ShipyardManager.isShipyardPlot(blockPos)) {
            LevelChunk chunk = this.getChunk(blockPos);
            if (chunk != null) {
                cir.setReturnValue(chunk.getBlockEntity(blockPos));
            }
        }
    }

    @Inject(method = "getBlockState(Lnet/minecraft/world/level/chunk/LevelChunk;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$safeGetBlockState(LevelChunk chunk, BlockPos pos,
            CallbackInfoReturnable<BlockState> cir) {
        if (chunk == null) {
            cir.setReturnValue(Blocks.AIR.defaultBlockState());
        }
    }
}
