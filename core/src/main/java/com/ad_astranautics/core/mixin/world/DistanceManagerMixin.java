package com.ad_astranautics.core.mixin.world;

import com.ad_astranautics.core.sable.plot.PlotGridConstants;
import com.ad_astranautics.core.util.SpaceUtil;
import com.ad_astranautics.core.world.SpaceDistanceManagerDuck;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.Ticket;
import net.minecraft.util.SortedArraySet;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;

@Mixin(DistanceManager.class)
public abstract class DistanceManagerMixin implements SpaceDistanceManagerDuck {

    @Unique
    private boolean ad_astranautics$isSpaceDistanceManager = false;

    @Shadow
    @Final
    Long2ObjectOpenHashMap<SortedArraySet<Ticket<?>>> tickets;

    @Shadow
    @Final
    private Long2ObjectOpenHashMap<SortedArraySet<Ticket<?>>> forcedTickets;

    @Shadow
    protected abstract void purgeStaleTickets();

    @Override
    public void ad_astranautics$markSpaceIfNeeded(ServerLevel level) {
        if (level != null && SpaceUtil.isSpaceLevel(level)) {
            this.ad_astranautics$isSpaceDistanceManager = true;
        }
    }

    @Override
    public boolean ad_astranautics$isSpace() {
        return this.ad_astranautics$isSpaceDistanceManager;
    }

    @Override
    public void ad_astranautics$purgeStaleTickets() {
        this.purgeStaleTickets();
    }

    @Override
    public int ad_astranautics$getTicketChunkCount() {
        return this.tickets != null ? this.tickets.size() : 0;
    }

    @Override
    public int ad_astranautics$getForcedTicketChunkCount() {
        return this.forcedTickets != null ? this.forcedTickets.size() : 0;
    }

    @Inject(method = "runAllUpdates", at = @At("HEAD"))
    private void ad_astranautics$initSpaceFlag(ChunkMap chunkMap, CallbackInfoReturnable<Boolean> cir) {
        if (!this.ad_astranautics$isSpaceDistanceManager && chunkMap instanceof ChunkMapAccessor accessor) {
            this.ad_astranautics$markSpaceIfNeeded(accessor.ad_astranautics$getLevel());
        }
    }

    @Inject(method = "addPlayer", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$skipSpaceAddPlayer(SectionPos sectionPos, ServerPlayer player, CallbackInfo ci) {
        if (this.ad_astranautics$isSpaceDistanceManager) {
            ci.cancel();
        }
    }

    @Inject(method = "removePlayer", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$skipSpaceRemovePlayer(SectionPos sectionPos, ServerPlayer player, CallbackInfo ci) {
        if (this.ad_astranautics$isSpaceDistanceManager) {
            ci.cancel();
        }
    }

    // Без билетов в космосе ChunkMap всё равно проверяет inEntityTickingRange перед рассылкой пакетов сущностей
    @Inject(method = "inEntityTickingRange", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$alwaysEntityTickingInSpace(long chunkPosLong, CallbackInfoReturnable<Boolean> cir) {
        int cx = ChunkPos.getX(chunkPosLong);
        int cz = ChunkPos.getZ(chunkPosLong);
        if (this.ad_astranautics$isSpaceDistanceManager
                || PlotGridConstants.isPlotGridChunk(cx, cz)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "inBlockTickingRange", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$alwaysBlockTickingInPlotGrid(long chunkPosLong, CallbackInfoReturnable<Boolean> cir) {
        int cx = ChunkPos.getX(chunkPosLong);
        int cz = ChunkPos.getZ(chunkPosLong);
        if (PlotGridConstants.isPlotGridChunk(cx, cz)) {
            cir.setReturnValue(true);
        }
    }
}
