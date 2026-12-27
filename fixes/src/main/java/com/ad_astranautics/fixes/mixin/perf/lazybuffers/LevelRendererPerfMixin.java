package com.ad_astranautics.fixes.mixin.perf.lazybuffers;

import net.minecraft.client.renderer.LevelRenderer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// логируем только медленные пересборки LevelRenderer#allChanged (>= 250 мс) без лишнего спама
@Mixin(LevelRenderer.class)
public abstract class LevelRendererPerfMixin {

    @Unique
    private static final Logger AD_ASTRANAUTICS$PERF_LOG = LoggerFactory.getLogger("AdAstranautics/Perf");

    @Shadow
    private int lastViewDistance;

    @Unique
    private long ad_astranautics$allChangedStartNanos;

    @Inject(method = "allChanged", at = @At("HEAD"))
    private void ad_astranautics$startAllChangedTimer(CallbackInfo ci) {
        this.ad_astranautics$allChangedStartNanos = System.nanoTime();
    }

    @Inject(method = "allChanged", at = @At("RETURN"))
    private void ad_astranautics$logSlowAllChanged(CallbackInfo ci) {
        long elapsedMs = (System.nanoTime() - this.ad_astranautics$allChangedStartNanos) / 1_000_000L;
        if (elapsedMs >= 250L) {
            AD_ASTRANAUTICS$PERF_LOG.info(
                    "LevelRenderer#allChanged took {} ms (renderDistance={})",
                    elapsedMs, this.lastViewDistance
            );
        }
    }
}
