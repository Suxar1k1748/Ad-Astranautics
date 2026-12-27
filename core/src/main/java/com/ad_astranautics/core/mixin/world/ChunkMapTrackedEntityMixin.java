package com.ad_astranautics.core.mixin.world;

import com.ad_astranautics.core.orbit.OrbitalMissionRocket;
import com.ad_astranautics.core.util.SpaceUtil;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerPlayerConnection;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.ad_astranautics.core.sable.bridge.TrackedEntityBridge;
import com.ad_astranautics.core.sable.plot.PlotGridConstants;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;

import java.util.Set;

@Mixin(targets = "net.minecraft.server.level.ChunkMap$TrackedEntity")
public abstract class ChunkMapTrackedEntityMixin implements TrackedEntityBridge {

    private static final int SPACE_ENTITY_VIEW_DISTANCE_CHUNKS = 32;

    @Shadow @Final Entity entity;
    @Shadow @Final private Set<ServerPlayerConnection> seenBy;

    @Shadow public abstract void updatePlayer(ServerPlayer player);

    @Override
    public boolean ad_astranautics$ensureTrackedAndCheck(ServerPlayer player) {
        if (player == null || player.connection == null) {
            return false;
        }
        if (!this.seenBy.contains(player.connection)) {
            this.updatePlayer(player);
        }
        return this.seenBy.contains(player.connection);
    }

    @Inject(method = "getEffectiveRange()I", at = @At("RETURN"), cancellable = true)
    private void ad_astranautics$expandOrbitalMissionRocketRange(CallbackInfoReturnable<Integer> cir) {
        if (this.entity instanceof OrbitalMissionRocket omr && omr.ad_astranautics$isOrbitalMission()) {
            cir.setReturnValue(Math.max(cir.getReturnValue(), 4096));
        }
    }

    // расширяем видимость сущностей в космосе до 32 чанков, хотя рельеф зажат до 2
    @WrapOperation(
            method = "updatePlayer(Lnet/minecraft/server/level/ServerPlayer;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/level/ChunkMap;getPlayerViewDistance(Lnet/minecraft/server/level/ServerPlayer;)I"
            )
    )
    private int ad_astranautics$expandSpaceEntityViewDistance(
            ChunkMap chunkMap,
            ServerPlayer player,
            Operation<Integer> original
    ) {
        int base = original.call(chunkMap, player);
        if (player != null && (SpaceUtil.isSpaceLevel(player.serverLevel())
                || (this.entity instanceof OrbitalMissionRocket omr && omr.ad_astranautics$isOrbitalMission()))) {
            return Math.max(SPACE_ENTITY_VIEW_DISTANCE_CHUNKS, base);
        }
        return base;
    }

    // разрешаем трекать сущности без загруженного чанка, на плотах по отслеживанию корабля, в космосе в радиусе 32 чанков
    @WrapOperation(
            method = "updatePlayer(Lnet/minecraft/server/level/ServerPlayer;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/level/ChunkMap;isChunkTracked(Lnet/minecraft/server/level/ServerPlayer;II)Z"
            )
    )
    private boolean ad_astranautics$allowSpaceEntityTrackingWithoutChunk(
            ChunkMap chunkMap,
            ServerPlayer player,
            int chunkX,
            int chunkZ,
            Operation<Boolean> original
    ) {
        if (original.call(chunkMap, player, chunkX, chunkZ)) {
            return true;
        }
        if (player != null && PlotGridConstants.isPlotGridChunk(chunkX, chunkZ)) {
            ServerSubLevelContainer container = ServerSubLevelContainer.getContainer(player.serverLevel());
            var plot = container != null ? container.getPlot(chunkX, chunkZ) : null;
            if (plot != null && plot.getSubLevel() instanceof ServerSubLevel ship && !ship.isRemoved()) {
                var tracking = ship.getTrackingPlayers();
                return tracking.contains(player.getUUID()) || tracking.contains(player.getGameProfile().getId());
            }
        }
        if (player != null && SpaceUtil.isSpaceLevel(player.serverLevel())) {
            int dx = Math.abs(chunkX - player.chunkPosition().x);
            int dz = Math.abs(chunkZ - player.chunkPosition().z);
            return dx <= SPACE_ENTITY_VIEW_DISTANCE_CHUNKS && dz <= SPACE_ENTITY_VIEW_DISTANCE_CHUNKS;
        }
        return false;
    }
}
