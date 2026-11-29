package com.ad_astranautics.fixes.mixin.createaddition;

import com.ad_astranautics.fixes.createaddition.CreateAdditionCompatHelper;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.mrh0.createaddition.network.ServerPayloadHandler", remap = false)
public abstract class ServerPayloadHandlerMixin {

    @Inject(method = "sendUpdate", at = @At("HEAD"), cancellable = true)
    private static void ad_astranautics$resolveCrossDimObserve(
            @Coerce Object payload,
            ServerPlayer player,
            CallbackInfo ci
    ) {
        if (CreateAdditionCompatHelper.tryHandleCrossDimObserve(payload, player)) {
            ci.cancel();
        }
    }
}
