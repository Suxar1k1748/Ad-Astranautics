package com.ad_astranautics.core.mixin.core;

import com.ad_astranautics.core.orbit.OrbitManager;
import com.ad_astranautics.core.orbit.PreJoinAbortAware;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.dimension.LevelStem;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Stream;

@Mixin(MinecraftServer.class)
public abstract class MinecraftServerMixin implements PreJoinAbortAware {

    @Shadow
    @Final
    private static Logger LOGGER;

    @Shadow
    private volatile boolean running;

    @Unique
    private long ad_astranautics$stopServerStartNanos = 0L;

    @Unique
    private volatile boolean ad_astranautics$abortedPreJoinHeight = false;

    @Override
    public boolean ad_astranautics$isAbortedPreJoinHeight() {
        return this.ad_astranautics$abortedPreJoinHeight;
    }

    // проверка после ServerAboutToStartEvent (там Tectonic/Lithostitched меняют высоту мира), до createLevels
    @Inject(method = "loadLevel", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$checkHeightBeforeLevelLoad(CallbackInfo ci) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        MinecraftServer server = (MinecraftServer) (Object) this;
        if (!server.isSingleplayer() || server.isDedicatedServer()) {
            return;
        }
        Registry<LevelStem> stems = server.registryAccess().registry(Registries.LEVEL_STEM).orElse(null);
        List<OrbitManager.HeightWarning> warnings = OrbitManager.evaluateWarningsForWorld(stems, server.getResourceManager());
        if (warnings.isEmpty() || !OrbitManager.hasUnhandledHeightWarning(warnings)) {
            return;
        }
        OrbitManager.PendingServerHeightGate gate = OrbitManager.publishServerHeightGate(warnings);
        OrbitManager.PreJoinHeightDecision decision;
        try {
            decision = gate.decisionFuture().join();
        } finally {
            OrbitManager.clearPendingServerHeightGate();
        }
        if (decision == OrbitManager.PreJoinHeightDecision.CANCEL) {
            this.ad_astranautics$abortedPreJoinHeight = true;
            this.running = false;
            OrbitManager.clearPendingPreJoinChatMessage();
            ci.cancel();
            return;
        }
        OrbitManager.handlePreJoinDecision(decision == OrbitManager.PreJoinHeightDecision.AUTO_ADJUST, warnings);
        OrbitManager.recomputeResolvedHeights(server);
    }

    @Inject(
            method = "runServer",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/neoforged/neoforge/server/ServerLifecycleHooks;handleServerStarted(Lnet/minecraft/server/MinecraftServer;)V"
            ),
            cancellable = true
    )
    private void ad_astranautics$skipServerStartedIfAborted(CallbackInfo ci) {
        if (this.ad_astranautics$abortedPreJoinHeight) {
            ci.cancel();
        }
    }

    @Inject(method = "saveAllChunks", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$skipSaveAllChunksIfAborted(
            boolean suppressLog,
            boolean flush,
            boolean forced,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (this.ad_astranautics$abortedPreJoinHeight) {
            cir.setReturnValue(false);
        }
    }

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
