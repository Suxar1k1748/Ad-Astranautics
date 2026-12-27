package com.ad_astranautics.fixes.mixin.perf;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.Util;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.thread.ReentrantBlockableEventLoop;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;

// снижаем холостой спин-вейт CPU между тиками (как в MC-183518), при ModernFix выключен
@Mixin(MinecraftServer.class)
public abstract class ServerSpinWaitMixin extends ReentrantBlockableEventLoop<Runnable> {

    @Shadow
    private long nextTickTimeNanos;

    @Unique
    private boolean ad_astranautics$waitingForNextTick;

    protected ServerSpinWaitMixin(String name) {
        super(name);
    }

    @WrapOperation(
            method = "waitUntilNextTick",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/MinecraftServer;managedBlock(Ljava/util/function/BooleanSupplier;)V"
            )
    )
    private void ad_astranautics$markTickWait(
            MinecraftServer server,
            BooleanSupplier condition,
            Operation<Void> original
    ) {
        this.ad_astranautics$waitingForNextTick = true;
        try {
            original.call(server, condition);
        } finally {
            this.ad_astranautics$waitingForNextTick = false;
        }
    }

    @Inject(method = "waitForTasks", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$parkCleanlyUntilNextTick(CallbackInfo ci) {
        if (!this.ad_astranautics$waitingForNextTick) {
            return;
        }
        long remainingNanos = this.nextTickTimeNanos - Util.getNanos();
        if (remainingNanos > 200_000L) {
            long parkNanos = Math.min(remainingNanos - 100_000L, 1_000_000L);
            LockSupport.parkNanos(this, parkNanos);
            ci.cancel();
        }
    }
}
