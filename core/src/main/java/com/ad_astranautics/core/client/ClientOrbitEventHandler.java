package com.ad_astranautics.core.client;

import com.ad_astranautics.core.AdAstranauticsConstants;
import com.ad_astranautics.core.client.light.PlotDynamicLightManager;
import com.ad_astranautics.core.orbit.OrbitManager;
import com.ad_astranautics.core.orbit.PlanetFrame;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import com.ad_astranautics.core.gravity.GravityFieldManager;
import com.ad_astranautics.core.oxygen.OxygenFieldManager;
import net.minecraft.client.multiplayer.ClientLevel;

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
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && !mc.isPaused()) {
            if (mc.getSingleplayerServer() == null) {
                OrbitManager.tick();
            }
            PlotDynamicLightManager.tick(mc.level);
            ClientSpaceDiagnostics.onClientTick(mc.level);
        }
    }

    @SubscribeEvent
    public static void onClientLoggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
        PlotDynamicLightManager.clearAll();
        ClientAtmosphereEvents.isSeamlessTransition = false;
    }

    @SubscribeEvent
    public static void onClientLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        PlotDynamicLightManager.clearAll();
        ClientAtmosphereEvents.isSeamlessTransition = false;
        PlanetFrame.clearClientStates();
        ShipCameraDragHandler.reset();
        ShipSeatCameraState.reset();
        ClientSpaceDiagnostics.cleanUp();
        OxygenFieldManager.cleanUpClient();
        GravityFieldManager.cleanUpClient();
        SpaceSkyRenderer.resetTransientState();
        EarthSkyRenderer.resetTransientState();
        // в сингле OrbitManager сбрасывается позже в OrbitEventHandler.onServerStopped уже после сохранения OrbitSavedData
        if (Minecraft.getInstance().getSingleplayerServer() == null) {
            OrbitManager.resetSession();
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel clientLevel) {
            PlotDynamicLightManager.clearForLevel(clientLevel);
        }
    }
}
