package com.ad_astranautics.fixes.mixin.sodium;

import com.ad_astranautics.fixes.sodium.SodiumCompatHelper;
import dev.ryanhcode.sable.sublevel.render.dispatcher.ReachAroundSubLevelRenderDispatcher;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ReachAroundSubLevelRenderDispatcher.class, remap = false)
public abstract class ReachAroundSubLevelRenderDispatcherMixin {

    @Unique
    private int ad_astranautics$idleEmptyFrames = 0;

    @Inject(method = "preRenderChunks", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$skipIdlePreRenderChunks(Camera camera, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (SodiumCompatHelper.hasNoSubLevels(mc.level)) {
            if (++this.ad_astranautics$idleEmptyFrames > 2) {
                ci.cancel();
            }
        } else {
            this.ad_astranautics$idleEmptyFrames = 0;
        }
    }
}
