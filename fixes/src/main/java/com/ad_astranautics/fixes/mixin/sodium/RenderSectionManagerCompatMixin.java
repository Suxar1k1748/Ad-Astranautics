package com.ad_astranautics.fixes.mixin.sodium;

import com.ad_astranautics.fixes.sodium.SodiumCompatHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.RenderSectionManager", priority = 1100, remap = false)
public abstract class RenderSectionManagerCompatMixin {

    @Inject(method = "markGraphDirty", at = @At("HEAD"), cancellable = true, require = 0)
    private void ad_astranautics$skipEmptyOrThrottledGraphDirty(CallbackInfo ci) {
        if (SodiumCompatHelper.shouldSkipMarkGraphDirty(this)) {
            ci.cancel();
        }
    }

    @Inject(method = "processGFNIMovement", at = @At("HEAD"), cancellable = true, require = 0)
    private void ad_astranautics$throttleHighSpeedGfni(CallbackInfo ci) {
        if (SodiumCompatHelper.shouldSkipGFNI(this)) {
            ci.cancel();
        }
    }
}
