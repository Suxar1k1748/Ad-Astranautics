package com.ad_astranautics.core.mixin.world;

import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import com.ad_astranautics.core.util.SpaceUtil;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;

@Mixin(DistanceManager.class)
public abstract class DistanceManagerMixin {

    @Unique
    private boolean ad_astranautics$isSpaceDistanceManager = false;

    @Inject(method = "runAllUpdates", at = @At("HEAD"))
    private void ad_astranautics$initSpaceFlag(ChunkMap chunkMap, CallbackInfoReturnable<Boolean> cir) {
        if (!this.ad_astranautics$isSpaceDistanceManager && chunkMap instanceof ChunkMapAccessor accessor) {
            ServerLevel lvl = accessor.ad_astranautics$getLevel();
            if (lvl != null && SpaceUtil.isSpaceLevel(lvl)) {
                this.ad_astranautics$isSpaceDistanceManager = true;
            }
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
                || ShipyardManager.isShipyardPlotOrCoordinates(cx, cz)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "inBlockTickingRange", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$alwaysBlockTickingInShipyard(long chunkPosLong, CallbackInfoReturnable<Boolean> cir) {
        int cx = ChunkPos.getX(chunkPosLong);
        int cz = ChunkPos.getZ(chunkPosLong);
        if (ShipyardManager.isShipyardPlotOrCoordinates(cx, cz)) {
            cir.setReturnValue(true);
        }
    }
}
