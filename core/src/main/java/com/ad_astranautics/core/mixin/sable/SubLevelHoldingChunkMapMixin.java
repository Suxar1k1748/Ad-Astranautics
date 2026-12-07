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
        if (this.level != null && SpaceUtil.isSpaceLevel(this.level)) {
            ci.cancel();
        }
    }

    // выкидываем старую holding-копию, если корабль уже есть в контейнере или верфи, иначе аллокация плота упадет
    @Inject(method = "loadHoldingSubLevel", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$skipAlreadyLoadedHolding(HoldingSubLevel holding, CallbackInfo ci) {
        if (holding == null) return;
        UUID uuid = holding.data().uuid();
        SubLevel live = this.container != null ? this.container.getSubLevel(uuid) : null;
        if (live == null && this.level != null) live = PlotLifecycleHelper.getShip(this.level.getServer(), uuid);
        // даже removed корабль ещё держит плот
        if (live != null) {
            this.allHoldingSubLevels.remove(uuid);
            if (holding.pointer() != null && this.queuedDeletion != null) {
                this.queuedDeletion.add(holding.pointer());
            }
            LOGGER.warn("[AdAstranautics] Dropping stale holding copy of sub-level {} in {}: the ship is already loaded.",
                    uuid, this.level != null ? this.level.dimension().location() : "?");
            ci.cancel();
        }
    }
}
