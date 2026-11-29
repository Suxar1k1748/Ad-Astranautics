package com.ad_astranautics.core.mixin.sable;

import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = LevelPlot.class, remap = false)
public abstract class LevelPlotMixin {

    // не вызываем обычный getBlockEntity внутри onBlockChange, чтобы не словить синхронную подгрузку чанка и дедлок
    @Redirect(
            method = "onBlockChange",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;getBlockEntity(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/entity/BlockEntity;"
            )
    )
    private BlockEntity ad_astranautics$redirectGetBlockEntity(Level instance, BlockPos pos) {
        LevelPlot plot = (LevelPlot) (Object) this;
        ChunkPos chunkPos = new ChunkPos(pos);
        PlotChunkHolder holder = plot.getChunkHolder(plot.toLocal(chunkPos));
        if (holder != null && holder.getChunk() != null) {
            return holder.getChunk().getBlockEntity(pos);
        }
        if (instance == null) {
            return null;
        }
        if (ShipyardManager.isShipyardPlot(pos) && instance.getServer() != null) {
            ServerLevel shipyard = ShipyardManager.getShipyardLevel(instance.getServer());
            if (shipyard != null) {
                LevelChunk chunk = shipyard.getChunkSource().getChunkNow(chunkPos.x, chunkPos.z);
                return chunk != null ? chunk.getBlockEntity(pos) : null;
            }
            return null;
        }
        LevelChunk chunk = instance.getChunkSource().getChunkNow(chunkPos.x, chunkPos.z);
        return chunk != null ? chunk.getBlockEntity(pos) : null;
    }
}
