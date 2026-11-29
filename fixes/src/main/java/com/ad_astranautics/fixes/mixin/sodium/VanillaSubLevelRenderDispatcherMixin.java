package com.ad_astranautics.fixes.mixin.sodium;

import com.ad_astranautics.fixes.sodium.SodiumCompatHelper;
import dev.ryanhcode.sable.sublevel.render.dispatcher.VanillaSubLevelRenderDispatcher;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = VanillaSubLevelRenderDispatcher.class, remap = false)
public abstract class VanillaSubLevelRenderDispatcherMixin {

    @Inject(method = "updateCulling", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$skipEmptyUpdateCulling(CallbackInfo ci) {
        if (SodiumCompatHelper.hasNoSubLevels(Minecraft.getInstance().level)) {
            ci.cancel();
        }
    }

    @Inject(method = "renderSectionLayer", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$skipEmptyRenderSectionLayer(CallbackInfo ci) {
        if (SodiumCompatHelper.hasNoSubLevels(Minecraft.getInstance().level)) {
            ci.cancel();
        }
    }

    @Inject(method = "renderAfterSections", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$skipEmptyRenderAfterSections(CallbackInfo ci) {
        if (SodiumCompatHelper.hasNoSubLevels(Minecraft.getInstance().level)) {
            ci.cancel();
        }
    }

    @Inject(method = "renderBlockEntities", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$skipEmptyRenderBlockEntities(CallbackInfo ci) {
        if (SodiumCompatHelper.hasNoSubLevels(Minecraft.getInstance().level)) {
            ci.cancel();
        }
    }
}
