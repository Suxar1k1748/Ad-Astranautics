package com.ad_astranautics.fixes.mixin.sodium;

import com.ad_astranautics.fixes.sodium.SodiumCompatHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer", priority = 1100, remap = false)
public abstract class SodiumWorldRendererCompatMixin {

    @Shadow
    private ClientLevel level;

    @Inject(method = "drawChunkLayer", at = @At("HEAD"), cancellable = true, require = 0)
    private void ad_astranautics$skipEmptySpaceDrawChunkLayer(CallbackInfo ci) {
        if (SodiumCompatHelper.shouldCancelDrawChunkLayer(this, this.level)) {
            ci.cancel();
        }
    }

    @Inject(
            method = "setupTerrain",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/caffeinemc/mods/sodium/client/render/SodiumWorldRenderer;processChunkEvents()V",
                    shift = At.Shift.AFTER
            ),
            require = 0
    )
    private void ad_astranautics$beginSetupCameraCheck(CallbackInfo ci) {
        SodiumCompatHelper.beginSetupCameraCheck(
                Minecraft.getInstance().gameRenderer.getMainCamera(),
                this.level,
                this
        );
    }

    @Inject(
            method = "setupTerrain",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/RenderSectionManager;prepareFrame(Lorg/joml/Vector3dc;)V"
            ),
            require = 0
    )
    private void ad_astranautics$endSetupCameraCheck(CallbackInfo ci) {
        SodiumCompatHelper.endSetupCameraCheck();
    }

    @Inject(method = "setupTerrain", at = @At("RETURN"), require = 0)
    private void ad_astranautics$endSetupTerrain(CallbackInfo ci) {
        SodiumCompatHelper.endSetupTerrain();
    }
}
