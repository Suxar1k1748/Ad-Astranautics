package com.ad_astranautics.core.mixin.client;

import com.ad_astranautics.core.client.ClientAtmosphereEvents;
import com.ad_astranautics.core.client.notice.HeightWarningScreen;
import com.ad_astranautics.core.orbit.OrbitManager;
import com.ad_astranautics.core.orbit.PlanetTransitionReloader;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.WorldStem;
import net.minecraft.server.level.progress.StoringChunkProgressListener;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import dev.ryanhcode.sable.mixinterface.player_freezing.PlayerFreezeExtension;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

@Mixin(Minecraft.class)
public abstract class MinecraftMixin {

    @Shadow
    @Nullable
    private IntegratedServer singleplayerServer;

    @Shadow
    private boolean isLocalServer;

    @Shadow
    private void runTick(boolean renderLevel) {
        throw new AssertionError();
    }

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

    @Unique
    private boolean ad_astranautics$doWorldLoadHeightChecked = false;

    @Unique
    private boolean ad_astranautics$abortedPreJoinDuringLoad = false;

    @Unique
    @Nullable
    private Screen ad_astranautics$preJoinReturnScreen = null;

    @Inject(method = "doWorldLoad", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$guardHeightBeforeWorldLoad(
            LevelStorageSource.LevelStorageAccess levelStorage,
            PackRepository packRepository,
            WorldStem worldStem,
            boolean newWorld,
            CallbackInfo ci
    ) {
        Minecraft mc = (Minecraft) (Object) this;
        Screen returnScreen = mc.screen != null && !(mc.screen instanceof GenericMessageScreen)
                ? mc.screen
                : new SelectWorldScreen(new TitleScreen());
        this.ad_astranautics$preJoinReturnScreen = returnScreen;
        this.ad_astranautics$abortedPreJoinDuringLoad = false;

        if (this.ad_astranautics$doWorldLoadHeightChecked) {
            this.ad_astranautics$doWorldLoadHeightChecked = false;
            return;
        }
        if (OrbitManager.isPreJoinHeightCheckHandled()) {
            return;
        }
        Registry<LevelStem> stems = worldStem.registries().compositeAccess().registryOrThrow(Registries.LEVEL_STEM);
        List<OrbitManager.HeightWarning> warnings = OrbitManager.evaluateWarningsForWorld(stems, worldStem.resourceManager());
        if (warnings.isEmpty()) {
            return;
        }
        ci.cancel();
        HeightWarningScreen.openPreJoin(mc, warnings, decision -> {
            if (decision == HeightWarningScreen.Decision.CANCEL) {
                mc.getDownloadedPackSource().popAll();
                worldStem.close();
                levelStorage.safeClose();
                PlanetTransitionReloader.clearOverrides();
                OrbitManager.clearPendingPreJoinChatMessage();
                mc.setScreen(returnScreen);
                return;
            }
            OrbitManager.handlePreJoinDecision(decision == HeightWarningScreen.Decision.AUTO_ADJUST, warnings);
            this.ad_astranautics$doWorldLoadHeightChecked = true;
            mc.doWorldLoad(levelStorage, packRepository, worldStem, newWorld);
        });
    }

    @WrapOperation(
            method = "doWorldLoad",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/concurrent/atomic/AtomicReference;get()Ljava/lang/Object;",
                    ordinal = 0
            )
    )
    private Object ad_astranautics$awaitServerHeightGate(AtomicReference<?> ref, Operation<Object> original) {
        Object listener = original.call(ref);
        if (listener != null) {
            return listener;
        }
        Minecraft mc = (Minecraft) (Object) this;
        OrbitManager.PendingServerHeightGate gate = OrbitManager.getPendingServerHeightGate();
        if (gate != null && !gate.decisionFuture().isDone()) {
            Screen returnScreen = this.ad_astranautics$preJoinReturnScreen != null
                    ? this.ad_astranautics$preJoinReturnScreen
                    : new SelectWorldScreen(new TitleScreen());
            HeightWarningScreen.openPreJoin(mc, gate.warnings(), decision -> {
                OrbitManager.PreJoinHeightDecision mapped = switch (decision) {
                    case AUTO_ADJUST -> OrbitManager.PreJoinHeightDecision.AUTO_ADJUST;
                    case CONTINUE -> OrbitManager.PreJoinHeightDecision.CONTINUE;
                    case CANCEL -> OrbitManager.PreJoinHeightDecision.CANCEL;
                };
                gate.decisionFuture().complete(mapped);
            });
            while (!gate.decisionFuture().isDone()) {
                if (!mc.isRunning()) {
                    gate.decisionFuture().complete(OrbitManager.PreJoinHeightDecision.CANCEL);
                    break;
                }
                this.runTick(false);
                try {
                    Thread.sleep(16L);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    gate.decisionFuture().complete(OrbitManager.PreJoinHeightDecision.CANCEL);
                    break;
                }
            }
            if (gate.decisionFuture().join() == OrbitManager.PreJoinHeightDecision.CANCEL) {
                this.ad_astranautics$abortedPreJoinDuringLoad = true;
                IntegratedServer srv = this.singleplayerServer;
                if (srv != null) {
                    try {
                        srv.getRunningThread().join(5000L);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
                this.singleplayerServer = null;
                this.isLocalServer = false;
                mc.setScreen(returnScreen);
                return StoringChunkProgressListener.createFromGameruleRadius(0);
            }
            mc.forceSetScreen(new GenericMessageScreen(Component.translatable("selectWorld.resource_load")));
        }
        IntegratedServer srv = this.singleplayerServer;
        if (srv != null && srv.getRunningThread().getState() == Thread.State.TERMINATED && original.call(ref) == null) {
            this.ad_astranautics$abortedPreJoinDuringLoad = true;
            this.singleplayerServer = null;
            this.isLocalServer = false;
            mc.setScreen(this.ad_astranautics$preJoinReturnScreen != null
                    ? this.ad_astranautics$preJoinReturnScreen
                    : new SelectWorldScreen(new TitleScreen()));
            return StoringChunkProgressListener.createFromGameruleRadius(0);
        }
        return original.call(ref);
    }

    @Inject(
            method = "doWorldLoad",
            at = @At(
                    value = "NEW",
                    target = "net/minecraft/client/gui/screens/LevelLoadingScreen"
            ),
            cancellable = true
    )
    private void ad_astranautics$cancelLevelLoadingIfAborted(CallbackInfo ci) {
        if (this.ad_astranautics$abortedPreJoinDuringLoad) {
            this.ad_astranautics$abortedPreJoinDuringLoad = false;
            this.ad_astranautics$preJoinReturnScreen = null;
            ci.cancel();
        }
    }

    @WrapOperation(
            method = "doWorldLoad",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;disconnect()V")
    )
    private void ad_astranautics$preservePreJoinDecisionAcrossDisconnect(
            Minecraft instance,
            Operation<Void> original
    ) {
        if (!OrbitManager.isPreJoinHeightCheckHandled()) {
            original.call(instance);
            return;
        }
        OrbitManager.setSuppressLogoutPreJoinClear(true);
        try {
            original.call(instance);
        } finally {
            OrbitManager.setSuppressLogoutPreJoinClear(false);
        }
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
