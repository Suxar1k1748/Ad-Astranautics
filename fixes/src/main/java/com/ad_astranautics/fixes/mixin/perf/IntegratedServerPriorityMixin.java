package com.ad_astranautics.fixes.mixin.perf;

import net.minecraft.client.server.IntegratedServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// чуть понижаем приоритет потока встроенного сервера, чтобы смена миров не фризила рендер (при ModernFix выключен)
@Mixin(IntegratedServer.class)
public abstract class IntegratedServerPriorityMixin {

    @Inject(method = "initServer", at = @At("HEAD"))
    private void ad_astranautics$lowerIntegratedServerPriority(CallbackInfoReturnable<Boolean> cir) {
        Thread serverThread = Thread.currentThread();
        int target = Math.max(Thread.MIN_PRIORITY + 1, Thread.NORM_PRIORITY - 1);
        if (serverThread.getPriority() > target) {
            serverThread.setPriority(target);
        }
    }
}
