package com.ad_astranautics.core.mixin.sable;

import com.ad_astranautics.core.sable.plot.PlotLifecycleHelper;
import com.ad_astranautics.core.util.SpaceUtil;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.storage.HoldingSubLevel;
import dev.ryanhcode.sable.sublevel.storage.holding.SubLevelHoldingChunkMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Collection;
import dev.ryanhcode.sable.sublevel.storage.holding.GlobalSavedSubLevelPointer;
import it.unimi.dsi.fastutil.objects.ObjectSet;

@Mixin(value = SubLevelHoldingChunkMap.class, remap = false)
public abstract class SubLevelHoldingChunkMapMixin {

    private static final Logger LOGGER = LoggerFactory.getLogger("AdAstranautics/Holding");

    @Shadow
    @Final
    private ServerLevel level;

    @Shadow
    @Final
    private ServerSubLevelContainer container;

    @Shadow
    @Final
    private Object2ObjectMap<UUID, HoldingSubLevel> allHoldingSubLevels;

    @Shadow
    @Final
    private ObjectSet<GlobalSavedSubLevelPointer> queuedDeletion;

    @Inject(method = "processUnload", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$cancelSpaceProcessUnload(ChunkPos chunkPos, Collection<ServerSubLevel> forceLoaded, CallbackInfo ci) {
        if (this.level != null && SpaceUtil.isSpaceLevel(this.level)) {
            ci.cancel();
        }
    }

    @Inject(method = "moveToUnloaded", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$cancelSpaceMoveToUnloaded(ServerSubLevel subLevel, ChunkPos pos, CallbackInfo ci) {
        if (this.level != null && SpaceUtil.isSpaceLevel(this.level)) {
            ci.cancel();
        }
    }

    @Inject(method = "updateChunkStatus", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$cancelSpaceUpdateChunkStatus(ChunkPos chunkPos, boolean loaded, CallbackInfo ci) {
        // блокируем только выгрузку в космосе, иначе недогруженные плоты застрянут на диске
        if (!loaded && this.level != null && SpaceUtil.isSpaceLevel(this.level)) {
            ci.cancel();
        }
    }

    // sable 2.0.7 уже проверяет текущий контейнер, здесь добиваем копии кораблей из других измерений
    @Inject(method = "loadHoldingSubLevel", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$skipAlreadyLoadedHolding(HoldingSubLevel holding, CallbackInfo ci) {
        if (holding == null || this.level == null) return;
        UUID uuid = holding.data().uuid();
        SubLevel live = PlotLifecycleHelper.getShip(this.level.getServer(), uuid);
        if (live != null && live.getLevel() != this.level) {
            this.allHoldingSubLevels.remove(uuid);
            if (holding.pointer() != null && this.queuedDeletion != null) {
                this.queuedDeletion.add(holding.pointer());
            }
            LOGGER.warn("Dropping stale holding copy of sub-level {} in {}: already loaded in another dimension.",
                    uuid, this.level.dimension().location());
            ci.cancel();
        }
    }
}
