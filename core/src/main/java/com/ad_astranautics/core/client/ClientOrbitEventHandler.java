package com.ad_astranautics.core.client;

import com.ad_astranautics.core.AdAstranauticsConstants;
import com.ad_astranautics.core.CorePhysicsBridge;
import com.ad_astranautics.core.client.notice.HeightWarningScreen;
import com.ad_astranautics.core.client.scanner.PlanetScannerClient;
import com.ad_astranautics.core.event.OrbitEventHandler;
import com.ad_astranautics.core.flag.client.FlagWaypointRenderer;
import com.ad_astranautics.core.gravity.GravityFieldManager;
import com.ad_astranautics.core.orbit.OrbitManager;
import com.ad_astranautics.core.orbit.OrbitalMechanics;
import com.ad_astranautics.core.orbit.PlanetFrame;
import com.ad_astranautics.core.oxygen.OxygenFieldManager;
import com.ad_astranautics.core.util.SpaceUtil;
import dev.ryanhcode.sable.Sable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

@EventBusSubscriber(modid = AdAstranauticsConstants.MODID, value = Dist.CLIENT)
public final class ClientOrbitEventHandler {

    private ClientOrbitEventHandler() {}

    @SubscribeEvent
    public static void onRenderFramePre(RenderFrameEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        OrbitManager.stepRenderTime(mc.level == null || mc.isPaused());
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        // если handleRespawn оборвался до TAIL, не оставляем seamless-флаг заблокировавшим рендер навсегда
        ClientAtmosphereEvents.isSeamlessTransition = false;
        Minecraft mc = Minecraft.getInstance();
        HeightWarningScreen.tickClientOpen(mc);
        if (mc.level != null && !mc.isPaused()) {
            if (mc.getSingleplayerServer() == null) {
                OrbitManager.tick();
            }
            if (SpaceUtil.isSpaceLevel(mc.level)) {
                if (mc.player != null
                        && !mc.player.isPassenger()
                        && Sable.HELPER.getTrackingSubLevel(mc.player) == null) {
                    applyOrbitalFrameDrift(mc.level, mc.player, false);
                }
                // повторяем орбитальный снос для выпавших предметов, чтобы не дёргались между пакетами
                for (Entity entity : mc.level.entitiesForRendering()) {
                    if (!(entity instanceof ItemEntity item) || !item.isAlive() || item.isPassenger()) continue;
                    if (Sable.HELPER.getContaining(item) != null) continue;
                    if (Sable.HELPER.getTrackingSubLevel(item) != null) continue;
                    applyOrbitalFrameDrift(mc.level, item, true);
                }
            }
        }
    }

    private static void applyOrbitalFrameDrift(ClientLevel level, Entity entity, boolean shiftOldPos) {
        double dx = 0.0;
        double dy = 0.0;
        double dz = 0.0;
        GravityFieldManager.GravityFieldResult grav = GravityFieldManager.getGravityFieldAt(level, entity.position());
        if (grav.isArtificial()) {
            if (grav.sourceSubLevel() != null && !grav.sourceSubLevel().isRemoved()) {
                var sPos = grav.sourceSubLevel().logicalPose().position();
                var sLast = grav.sourceSubLevel().lastPose().position();
                dx = sPos.x() - sLast.x();
                dy = sPos.y() - sLast.y();
                dz = sPos.z() - sLast.z();
            }
        } else {
            double[] drift = OrbitalMechanics.computeSoiDrift(entity.position());
            dx = drift[0];
            dz = drift[1];
        }
        if (dx != 0.0 || dy != 0.0 || dz != 0.0) {
            entity.setPos(entity.getX() + dx, entity.getY() + dy, entity.getZ() + dz);
            if (shiftOldPos) {
                entity.xo += dx;
                entity.yo += dy;
                entity.zo += dz;
            }
        }
    }

    @SubscribeEvent
    public static void onClientLoggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
        ClientAtmosphereEvents.isSeamlessTransition = false;
    }

    @SubscribeEvent
    public static void onClientLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientAtmosphereEvents.isSeamlessTransition = false;
        PlanetFrame.clearClientStates();
        ShipCameraDragHandler.reset();
        ShipSeatCameraState.reset();
        SpaceSkyRenderer.resetTransientState();
        EarthSkyRenderer.resetTransientState();
        SpaceSkyCache.release();
        OxygenFieldManager.cleanUpClient();
        GravityFieldManager.cleanUpClient();
        CorePhysicsBridge.cleanUp();
        FlagWaypointRenderer.clearCache();
        PlanetScannerClient.reset();
        OrbitalNoticeHud.clear();
        HeightWarningScreen.clearPending();
        if (!OrbitManager.isSuppressLogoutPreJoinClear()) {
            OrbitManager.clearPendingPreJoinChatMessage();
        }
        // в сингле/SPS OrbitManager сбрасывается позже в OrbitEventHandler.onServerStopped уже после сохранения OrbitSavedData
        if (Minecraft.getInstance().getSingleplayerServer() == null
                && !OrbitEventHandler.isServerRunning()
                && ServerLifecycleHooks.getCurrentServer() == null) {
            OrbitManager.resetSession();
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel clientLevel) {
            OxygenFieldManager.onLevelUnload(clientLevel);
            GravityFieldManager.onLevelUnload(clientLevel);
        }
    }
}
