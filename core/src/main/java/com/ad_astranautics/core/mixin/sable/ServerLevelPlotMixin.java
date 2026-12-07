package com.ad_astranautics.core.mixin.sable;

import com.ad_astranautics.core.sable.plot.PlotLightingHelper;
import dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.lighting.LevelLightEngine;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ServerLevelPlot.class, remap = false)
public abstract class ServerLevelPlotMixin {

    @Shadow
    @Final
    protected LevelLightEngine lightEngine;

    // Sable пропускает пустые секции при init, принудительно включаем свет для всех секций плота
    @Inject(method = "initializeLight", at = @At("TAIL"))
    private void ad_astranautics$ensurePlotLightInitialized(LevelChunk chunk, CallbackInfo ci) {
        PlotLightingHelper.initializeChunkLight(this.lightEngine, chunk);
    }

    // сразу сливаем очередь света до отправки чанка клиентам, чтобы не было черных пятен
    @Inject(method = "correctLight", at = @At("RETURN"))
    private void ad_astranautics$drainPlotLightAfterCorrect(LevelChunk chunk, CallbackInfo ci) {
        PlotLightingHelper.drainLightUpdates((ServerLevelPlot) (Object) this);
    }
}
