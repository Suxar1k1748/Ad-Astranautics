package com.ad_astranautics.core.client;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ViewportEvent;
import com.ad_astranautics.core.config.Config;
import com.ad_astranautics.core.orbit.OrbitManager;
import com.ad_astranautics.core.orbit.PlanetFrame;
import com.ad_astranautics.core.util.SpaceUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

@EventBusSubscriber(modid = "ad_astranautics", value = Dist.CLIENT)
public class ClientAtmosphereEvents {

    public static volatile boolean isSeamlessTransition = false;

    @SubscribeEvent
    public static void onComputeFov(ViewportEvent.ComputeFov event) {
        Entity cameraEntity = event.getCamera().getEntity();
        if (cameraEntity == null)
            return;

        if (SpaceUtil.isSpaceLevel(cameraEntity.level())) {
            if (!Config.isHyperspaceEnabled())
                return;
            boolean isSpectator = cameraEntity instanceof Player p && p.isSpectator()
                    && p.getVehicle() == null;
            float speed = SpaceSkyRenderer.getSmoothedSpeed();

            float fovBoost = 0.0f;
            if (isSpectator) {
                if (speed > 500.0f) {
                    if (speed <= 5000.0f) {
                        fovBoost = (speed - 500.0f) / 4500.0f * 5.0f;
                    } else if (speed <= 50000.0f) {
                        fovBoost = 5.0f + (speed - 5000.0f) / 45000.0f * 10.0f;
                    } else {
                        fovBoost = 15.0f + Math.min((speed - 50000.0f) / 450000.0f, 1.0f) * 10.0f;
                    }
                }
            } else {
                if (speed > 400.0f) {
                    fovBoost = Mth.clamp((speed - 400.0f) / 2000.0f, 0.0f, 1.0f) * 10.0f;
                }
            }

            if (fovBoost > 0.0f) {
                event.setFOV(event.getFOV() + fovBoost);
            }
        }
    }

    @SubscribeEvent
    public static void onComputeFogColor(ViewportEvent.ComputeFogColor event) {
        Entity cameraEntity = event.getCamera().getEntity();
        if (cameraEntity == null)
            return;

        double y = cameraEntity.getY();

        String dimStr = cameraEntity.level().dimension().location().toString();
        boolean isSpace = SpaceUtil.isSpaceLevel(cameraEntity.level());

        boolean isPlanet = false;
        double exitY = 2000.0;
        double transitionY = 1200.0;

        OrbitManager.Planet p = OrbitManager
                .getPlanet(dimStr);
        if (p != null) {
            isPlanet = true;
            exitY = PlanetFrame.resolvedVisualEntryY(p);
            transitionY = Math.max(PlanetFrame.surfaceVisualStartY(p), exitY - 800.0);
        }

        if (isSpace || (isPlanet && y >= transitionY)) {
            float rawFactor = isSpace ? 1.0F : (float) Mth.clamp((y - transitionY) / (exitY - transitionY), 0.0, 1.0);
            float fogFactor = (float) Math.pow(rawFactor, 2.0);

            float originalR = event.getRed();
            float originalG = event.getGreen();
            float originalB = event.getBlue();

            float newR = Mth.lerp(fogFactor, originalR, 0.0F);
            float newG = Mth.lerp(fogFactor, originalG, 0.0F);
            float newB = Mth.lerp(fogFactor, originalB, 0.0F);

            event.setRed(newR);
            event.setGreen(newG);
            event.setBlue(newB);
        }
    }

    @SubscribeEvent
    public static void onRenderFog(ViewportEvent.RenderFog event) {
        Entity cameraEntity = event.getCamera().getEntity();
        if (cameraEntity == null)
            return;

        if (!SpaceUtil.isSpaceLevel(cameraEntity.level())) {
            return;
        }

        event.setNearPlaneDistance(9000.0F);
        event.setFarPlaneDistance(10000.0F);
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onRenderGuiPre(RenderGuiEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || !Config.isCustomSkyEnabled()) {
            EarthSkyRenderer.currentSunGaze = 0.0f;
            return;
        }
        if (mc.cameraEntity == null
                || !mc.cameraEntity.level().dimension().equals(Level.OVERWORLD)) {
            EarthSkyRenderer.currentSunGaze = 0.0f;
            return;
        }

        float gaze = EarthSkyRenderer.currentSunGaze;
        if (gaze <= 0.01f)
            return;

        int alpha = (int) (gaze * 12.0f);
        if (alpha <= 0)
            return;

        int color = (alpha << 24) | 0xFFF7E8;
        event.getGuiGraphics().fill(0, 0, event.getGuiGraphics().guiWidth(), event.getGuiGraphics().guiHeight(), color);
    }
}
