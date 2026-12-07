package com.ad_astranautics.core.mixin.world;

import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.BooleanSupplier;
import com.ad_astranautics.core.sable.bridge.ShipSeatExtension;
import com.ad_astranautics.core.sable.plot.PlotGridConstants;
import com.ad_astranautics.core.util.SpaceUtil;
import com.ad_astranautics.core.world.SpaceDistanceManagerDuck;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChunkMap.class)
public abstract class ChunkMapMixin {

    @Shadow
    @Final
    ServerLevel level;

    @Shadow
    @Final
    private Long2ObjectLinkedOpenHashMap<ChunkHolder> pendingUnloads;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ad_astranautics$initSpaceDistanceManager(CallbackInfo ci) {
        if (((ChunkMap) (Object) this).getDistanceManager() instanceof SpaceDistanceManagerDuck duck) {
            duck.ad_astranautics$markSpaceIfNeeded(this.level);
        }
    }


    // в космосе сливаем всю очередь выгрузки за тик, иначе на скорости она раздувается до тысяч чанков
    @Redirect(
            method = "processUnloads",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/function/BooleanSupplier;getAsBoolean()Z"
            )
    )
    private boolean ad_astranautics$alwaysDrainSpaceUnloads(BooleanSupplier hasMoreTime) {
        if (SpaceUtil.isSpaceLevel(this.level)) {
            return true;
        }
        return hasMoreTime.getAsBoolean();
    }

    // PlotChunkHolder возвращает isReadyForSaving = false, из-за чего ваниль вечно крутит его в pendingUnloads и вешает stopServer
    @Inject(method = "scheduleUnload", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$cancelPlotChunkUnload(long chunkPos, ChunkHolder chunkHolder, CallbackInfo ci) {
        if (chunkHolder instanceof PlotChunkHolder) {
            this.pendingUnloads.remove(chunkPos, chunkHolder);
            ci.cancel();
        }
    }

    // застрявшие PlotChunkHolder не должны держать hasWork = true при сохранении и остановке
    @Redirect(
            method = "hasWork",
            at = @At(
                    value = "INVOKE",
                    target = "Lit/unimi/dsi/fastutil/longs/Long2ObjectLinkedOpenHashMap;isEmpty()Z",
                    ordinal = 0,
                    remap = false
            )
    )
    private boolean ad_astranautics$ignorePlotChunksInPendingUnloads(Long2ObjectLinkedOpenHashMap<ChunkHolder> map) {
        if (map.isEmpty()) return true;
        for (ChunkHolder chunkHolder : map.values()) {
            if (!(chunkHolder instanceof PlotChunkHolder)) {
                return false;
            }
        }
        return true;
    }

    // пустые чанки вакуума без блоков и тайлов в .mca не пишем
    @Inject(method = "save", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$smartSpaceChunkSave(ChunkAccess chunk, CallbackInfoReturnable<Boolean> cir) {
        if (SpaceUtil.isSpaceLevel(this.level)) {
            if (ad_astranautics$isChunkEmptyVoid(chunk)) {
                chunk.setUnsaved(false);
                cir.setReturnValue(true);
            }
        }
    }

    private static boolean ad_astranautics$isChunkEmptyVoid(ChunkAccess chunk) {
        if (chunk == null) return true;
        if (!chunk.getBlockEntitiesPos().isEmpty()) {
            return false;
        }
        for (LevelChunkSection section : chunk.getSections()) {
            if (section != null && !section.hasOnlyAir()) {
                return false;
            }
        }
        if (chunk instanceof LevelChunk levelChunk) {
            if (!levelChunk.getBlockEntities().isEmpty()) {
                return false;
            }
        }
        return true;
    }

    // отключаем ванильные тикеты чанков вокруг игрока в космосе, чтобы на скорости не плодить лишние ChunkHolder
    @Inject(method = "skipPlayer", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$skipPlayerTicketInSpace(ServerPlayer player, CallbackInfoReturnable<Boolean> cir) {
        if (SpaceUtil.isSpaceLevel(this.level)) {
            cir.setReturnValue(true);
        }
    }

    // рельефные чанки в космосе жмем до 2, видимость сущностей отдельно поднята в ChunkMapTrackedEntityMixin
    @Inject(method = "getPlayerViewDistance", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$spaceEntityVisibilityDistance(ServerPlayer player, CallbackInfoReturnable<Integer> cir) {
        if (SpaceUtil.isSpaceLevel(this.level)) {
            cir.setReturnValue(2);
        }
    }

    // на скорости выше 0.6 блока за тик не перестраиваем окно чанков, чтобы не лагало
    @Inject(method = "updateChunkTracking", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$throttleSpaceChunkTracking(ServerPlayer player, CallbackInfo ci) {
        if (SpaceUtil.isSpaceLevel(this.level)) {
            ChunkTrackingView view = player.getChunkTrackingView();
            if (view == ChunkTrackingView.EMPTY) {
                return;
            }
            double dx = player.getX() - player.xOld;
            double dy = player.getY() - player.yOld;
            double dz = player.getZ() - player.zOld;
            double speedSqPerTick = dx * dx + dy * dy + dz * dz;
            if (speedSqPerTick > 0.36) {
                ci.cancel();
                return;
            }
            if (view instanceof ChunkTrackingView.Positioned positioned
                    && positioned.viewDistance() == 2
                    && positioned.center().equals(player.chunkPosition())) {
                ci.cancel();
            }
        }
    }

    @Inject(method = "isChunkTracked", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$isChunkTrackedInSpaceOrShipyard(ServerPlayer player, int x, int z, CallbackInfoReturnable<Boolean> cir) {
        if (player == null) {
            return;
        }
        if (PlotGridConstants.isPlotGridChunk(x, z)) {
            ServerSubLevelContainer container = ServerSubLevelContainer.getContainer(this.level);
            var plot = container != null ? container.getPlot(x, z) : null;
            if (plot != null && plot.getSubLevel() instanceof ServerSubLevel ship && !ship.isRemoved()) {
                var tracking = ship.getTrackingPlayers();
                cir.setReturnValue(tracking.contains(player.getUUID()) || tracking.contains(player.getGameProfile().getId()));
                return;
            }
        }
        if (SpaceUtil.isSpaceLevel(this.level)) {
            if (player.serverLevel() != this.level) {
                cir.setReturnValue(false);
                return;
            }
            int maxRange = Math.max(24, player.requestedViewDistance() + 4);
            int px = player.chunkPosition().x;
            int pz = player.chunkPosition().z;
            if (Math.abs(x - px) <= maxRange && Math.abs(z - pz) <= maxRange) {
                cir.setReturnValue(true);
                return;
            }
            if (player.getVehicle() != null) {
                int vx = player.getVehicle().chunkPosition().x;
                int vz = player.getVehicle().chunkPosition().z;
                if (Math.abs(x - vx) <= maxRange && Math.abs(z - vz) <= maxRange) {
                    cir.setReturnValue(true);
                    return;
                }
            }
            // чанки вокруг видимых игроку кораблей в космосе
            ServerSubLevelContainer spaceContainer = ServerSubLevelContainer.getContainer(this.level);
            if (spaceContainer != null) {
                for (ServerSubLevel ssl : spaceContainer.getAllSubLevels()) {
                    if (ssl != null && !ssl.isRemoved()) {
                        if (ssl.getTrackingPlayers().contains(player.getUUID())) {
                            int sx = Mth.floor(ssl.logicalPose().position().x()) >> 4;
                            int sz = Mth.floor(ssl.logicalPose().position().z()) >> 4;
                            if (Math.abs(x - sx) <= maxRange && Math.abs(z - sz) <= maxRange) {
                                cir.setReturnValue(true);
                                return;
                            }
                        }
                    }
                }
            }
            cir.setReturnValue(false);
        } else if (player != null && player.serverLevel() == this.level
                && player.getVehicle() instanceof ShipSeatExtension seat
                && seat.ad_astranautics$isBoundToShip()) {
            // на планетах держим 3x3 вокруг сиденья игрока, иначе при лаге генерации кресло отвяжется
            int vx = player.getVehicle().chunkPosition().x;
            int vz = player.getVehicle().chunkPosition().z;
            if (Math.abs(x - vx) <= 1 && Math.abs(z - vz) <= 1) {
                cir.setReturnValue(true);
            }
        }
    }
}

