package com.ad_astranautics.core.mixin.sable;

import com.ad_astranautics.core.sable.shipyard.PlotLightingHelper;
import com.ad_astranautics.core.sable.shipyard.ShipyardLifecycleHelper;
import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.lighting.LevelLightEngine;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import dev.ryanhcode.sable.Sable;

@Mixin(value = ServerLevelPlot.class, remap = false)
public abstract class ServerLevelPlotMixin {

    @Shadow
    @Final
    protected LevelLightEngine lightEngine;

    @Shadow
    public abstract ServerSubLevel getSubLevel();

    // не даем случайно стереть все блоки живого корабля, если он не в процессе разборки
    // (кроме безмассовых осколков при split(), которые сам Sable удаляет сразу после сборки)
    @Inject(method = "destroyAllBlocks", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$guardDestroyAllBlocks(CallbackInfo ci) {
        ServerSubLevel ssl = this.getSubLevel();
        if (ssl != null) {
            if (ShipyardManager.getRegisteredShips().contains(ssl) && !ShipyardLifecycleHelper.isDisassembling(ssl)) {
                var massTracker = ssl.getSelfMassTracker();
                boolean massless = massTracker == null || massTracker.getCenterOfMass() == null || massTracker.getMass() <= 0.0;
                if (massless) {
                    ShipyardManager.unregisterShip(ssl);
                    return;
                }
                Sable.LOGGER.warn("[AdAstranautics] Guarded and prevented destroyAllBlocks for active registered ship: {}", ssl.getUniqueId());
                ci.cancel();
            }
        }
    }

    // Sable пропускает пустые секции при init, принудительно включаем свет для всех секций плота
    @Inject(method = "initializeLight", at = @At("TAIL"))
    private void ad_astranautics$ensurePlotLightInitialized(LevelChunk chunk, CallbackInfo ci) {
        PlotLightingHelper.initializeChunkLight(this.lightEngine, chunk);
    }

    // сразу сливаем очередь света до отправки чанка клиетам, чтобы не было черных пятен
    @Inject(method = "correctLight", at = @At("RETURN"))
    private void ad_astranautics$drainPlotLightAfterCorrect(LevelChunk chunk, CallbackInfo ci) {
        PlotLightingHelper.drainLightUpdates((ServerLevelPlot) (Object) this);
    }
}
