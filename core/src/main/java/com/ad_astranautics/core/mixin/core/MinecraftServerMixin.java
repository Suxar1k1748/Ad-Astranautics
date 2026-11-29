package com.ad_astranautics.core.mixin.core;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Predicate;
import java.util.stream.Stream;

@Mixin(MinecraftServer.class)
public abstract class MinecraftServerMixin {

    @Shadow
    @Final
    private static Logger LOGGER;

    @Unique
    private long ad_astranautics$stopServerStartNanos = 0L;

    @Inject(method = "stopServer", at = @At("HEAD"))
    private void ad_astranautics$resetStopServerWaitTicks(CallbackInfo ci) {
        this.ad_astranautics$stopServerStartNanos = System.nanoTime();
    }

    // если chunkMap.hasWork зависает на выходе дольше 3 сек из-за плотов, рвём цикл, чтобы сервер смог сохраниться и выйти
    @WrapOperation(
            method = "stopServer",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/stream/Stream;anyMatch(Ljava/util/function/Predicate;)Z"
            )
    )
    private boolean ad_astranautics$watchdogStopServerAnyMatch(Stream<?> instance, Predicate<?> predicate, Operation<Boolean> original) {
        long start = this.ad_astranautics$stopServerStartNanos;
        if (start != 0L && (System.nanoTime() - start) > 3_000_000_000L) {
            LOGGER.warn("[Ad Astranautics] Server closing chunkMap.hasWork() loop exceeded 3s. Breaking loop to allow clean shutdown!");
            return false;
        }
        return original.call(instance, predicate);
    }
}
