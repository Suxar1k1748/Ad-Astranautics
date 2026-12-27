package com.ad_astranautics.core.mixin.client;

import com.ad_astranautics.core.client.ShipSeatCameraState;
import com.ad_astranautics.core.client.SpaceSkyRenderer;
import com.ad_astranautics.core.client.SoundEngineFreshCameraSync;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {

    @Shadow @Final private Minecraft minecraft;
    @Shadow @Final private Camera mainCamera;

    @Unique
    private boolean ad_astranautics$captureLevelProj = false;

    // включаем определение корабля для sable$setupCamera (Sable вызывает getContaining от мировой позиции кресла)
    @Inject(
            method = "renderLevel",
            order = 500,
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/Camera;setup(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/world/entity/Entity;ZZF)V",
                    shift = At.Shift.BEFORE
            )
    )
    private void ad_astranautics$beginSeatCameraLookup(DeltaTracker deltaTracker, CallbackInfo ci) {
        ShipSeatCameraState.beginSeatLookup();
    }

    @Inject(
            method = "renderLevel",
            order = 1500,
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/Camera;setup(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/world/entity/Entity;ZZF)V",
                    shift = At.Shift.AFTER
            )
    )
    private void ad_astranautics$endSeatCameraLookup(DeltaTracker deltaTracker, CallbackInfo ci) {
        ShipSeatCameraState.endSeatLookup();
        if (this.minecraft != null && this.minecraft.level != null && !this.minecraft.isPaused()
                && this.minecraft.getSoundManager() instanceof SoundManagerAccessor accessor
                && accessor.ad_astranautics$getSoundEngine() instanceof SoundEngineFreshCameraSync sync) {
            sync.ad_astranautics$syncFromFreshCamera(this.mainCamera);
        }
    }

    // берем чистую матрицу проекции до bobHurt и bobView чтобы небо не качалось при ходьбе
    @Inject(
            method = "renderLevel",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/GameRenderer;getProjectionMatrix(D)Lorg/joml/Matrix4f;",
                    ordinal = 0
            )
    )
    private void ad_astranautics$armProjCapture(DeltaTracker deltaTracker, CallbackInfo ci) {
        this.ad_astranautics$captureLevelProj = true;
    }

    @Inject(method = "getProjectionMatrix(D)Lorg/joml/Matrix4f;", at = @At("RETURN"))
    private void ad_astranautics$captureUnbobbedProj(double fov, CallbackInfoReturnable<Matrix4f> cir) {
        if (this.ad_astranautics$captureLevelProj) {
            this.ad_astranautics$captureLevelProj = false;
            SpaceSkyRenderer.setUnbobbedProjectionMatrix(cir.getReturnValue());
        }
    }

    @Inject(method = "renderLevel", at = @At("RETURN"))
    private void ad_astranautics$resetProjCaptureFlag(DeltaTracker deltaTracker, CallbackInfo ci) {
        this.ad_astranautics$captureLevelProj = false;
        ShipSeatCameraState.clearSeatLookup();
    }
}
