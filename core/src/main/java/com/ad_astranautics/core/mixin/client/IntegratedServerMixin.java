package com.ad_astranautics.core.mixin.client;

import com.ad_astranautics.core.orbit.PreJoinAbortAware;
import net.minecraft.client.server.IntegratedServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(IntegratedServer.class)
public class IntegratedServerMixin {

    @Inject(
            method = "initServer",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/neoforged/neoforge/server/ServerLifecycleHooks;handleServerStarting(Lnet/minecraft/server/MinecraftServer;)V"
            ),
            cancellable = true
    )
    private void ad_astranautics$skipServerStartingIfAborted(CallbackInfoReturnable<Boolean> cir) {
        if (this instanceof PreJoinAbortAware abortAware && abortAware.ad_astranautics$isAbortedPreJoinHeight()) {
            cir.setReturnValue(true);
        }
    }
}
