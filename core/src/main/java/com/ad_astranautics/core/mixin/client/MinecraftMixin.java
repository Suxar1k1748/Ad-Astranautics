package com.ad_astranautics.core.mixin.client;

import com.ad_astranautics.core.client.ClientAtmosphereEvents;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import dev.ryanhcode.sable.mixinterface.player_freezing.PlayerFreezeExtension;

@Mixin(Minecraft.class)
public class MinecraftMixin {

    // при бесшовном перелете handleRespawn открывает экран дважды, гасим оба вызова
    @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$cancelReceivingLevelScreen(Screen pScreen, CallbackInfo ci) {
        if (pScreen instanceof ReceivingLevelScreen) {
            if (ClientAtmosphereEvents.isSeamlessTransition) {
                ci.cancel();
            }
        }
    }

    // без экрана загрузки runTick очистит буфер в черный кадр и упрется в swapBuffers
    @WrapOperation(
            method = "updateScreenAndTick",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;runTick(Z)V")
    )
    private void ad_astranautics$skipForcedBlankRenderDuringSeamlessTransition(
            Minecraft instance,
            boolean renderLevel,
            Operation<Void> original
    ) {
        if (ClientAtmosphereEvents.isSeamlessTransition) {
            return;
        }
        original.call(instance, renderLevel);
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void ad_astranautics$preventClientPlayerFreeze(CallbackInfo ci) {
        Minecraft mc = (Minecraft) (Object) this;
        if (mc.player instanceof PlayerFreezeExtension freezeExt) {
            if (freezeExt.sable$getFrozenToSubLevel() != null) {
                freezeExt.sable$freezeTo(null, null);
            }
        }
    }
}
