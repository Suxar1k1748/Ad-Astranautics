package com.ad_astranautics.core.client;

import com.ad_astranautics.core.AdAstranauticsConstants;
import com.ad_astranautics.core.orbit.OrbitManager;
import com.ad_astranautics.core.orbit.PlanetFrame;
import com.ad_astranautics.core.util.SpaceUtil;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

// куб планеты выровнен по грани входа, чтобы на exitHeight стык с космосом был без скачка
@EventBusSubscriber(modid = AdAstranauticsConstants.MODID, value = Dist.CLIENT)
public final class PlanetSurfaceCubeRenderer {

    private PlanetSurfaceCubeRenderer() {}

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) return;

        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || SpaceUtil.isSpaceLevel(level)) return;

        String dimId = level.dimension().location().toString();
        OrbitManager.Planet planet = OrbitManager.getPlanet(dimId);
        if (planet == null || planet.isStar) return;

        Camera camera = event.getCamera();
        Vec3 camPos = camera.getPosition();
        if (camPos.y < PlanetFrame.SURFACE_VISUAL_START_Y) return;

        double startY = PlanetFrame.SURFACE_VISUAL_START_Y;
        double exitY = PlanetFrame.resolvedVisualExitY(planet);
        double entryY = PlanetFrame.resolvedVisualEntryY(planet);
        double fadeFullY = startY + Math.min(400.0, (exitY - startY) * 0.35);

        float alphaT = (float) Mth.clamp(
                (camPos.y - startY) / Math.max(100.0, fadeFullY - startY),
                0.0, 1.0);
        float fadeAlpha = alphaT * alphaT * (3.0f - 2.0f * alphaT);
        if (fadeAlpha < 0.002f) return;

        float softProgress = (float) Mth.clamp(
                (camPos.y - startY) / Math.max(100.0, entryY - startY),
                0.0, 1.0);
        float atmosSoftness = (float) Math.pow(1.0f - softProgress, 1.35);

        PlanetFrame.FaceState state = PlanetFrame.getClientState(planet);
        Vector3d relCenter = PlanetFrame.renderRelativeCubeCenterInPlanetDim(planet, state, camPos.x, camPos.y, camPos.z);
        Quaterniond cubeRotD = PlanetFrame.renderCubeOrientationInPlanetDim(planet, state.face());
        Quaternionf cubeRot = new Quaternionf((float) cubeRotD.x, (float) cubeRotD.y, (float) cubeRotD.z, (float) cubeRotD.w);

        double trueDist = relCenter.length();
        double scale = 0.05;
        double rx = relCenter.x * scale;
        double ry = relCenter.y * scale;
        double rz = relCenter.z * scale;
        double r = planet.collisionRadius * scale;

        double maxVisualDist = 100.0;
        double dist = Math.sqrt(rx * rx + ry * ry + rz * rz);
        if (dist > maxVisualDist) {
            double factor = maxVisualDist / dist;
            rx *= factor;
            ry *= factor;
            rz *= factor;
            r *= factor;
        }

        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float timeSeconds = (float) (((level.getGameTime() % 240000L) + partialTick) / 20.0);

        float rotationAngle = (float) OrbitManager.getRenderPlanetRotation(planet.name);
        Vector3f lightVec = SpaceSkyRenderer.computeLocalLightDir(
                planet.name,
                OrbitManager.getRenderPlanetX(planet.name),
                planet.surfaceY,
                OrbitManager.getRenderPlanetZ(planet.name),
                rotationAngle,
                (float) planet.tilt,
                (float) planet.yaw,
                (float) planet.roll
        );

        float[] fogColor = RenderSystem.getShaderFogColor();
        float fogR = fogColor.length >= 3 ? fogColor[0] : 0.0f;
        float fogG = fogColor.length >= 3 ? fogColor[1] : 0.0f;
        float fogB = fogColor.length >= 3 ? fogColor[2] : 0.0f;

        Matrix4f frustumMatrix = event.getModelViewMatrix();
        Tesselator tesselator = Tesselator.getInstance();
        Matrix4f savedSystemProj = new Matrix4f(RenderSystem.getProjectionMatrix());
        Matrix4f skyProj = SpaceSkyRenderer.resolveUnbobbedProjectionMatrix(savedSystemProj);
        RenderSystem.setProjectionMatrix(skyProj, VertexSorting.DISTANCE_TO_ORIGIN);

        try {
            SpaceSkyRenderer.forceClearDepthBuffer();
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            GL11.glDepthMask(false);

            SpaceSkyRenderer.renderProceduralPlanetBody(
                    planet.name,
                    true,
                    trueDist,
                    rx, ry, rz,
                    r,
                    cubeRot,
                    lightVec,
                    fadeAlpha,
                    atmosSoftness,
                    fogR, fogG, fogB,
                    0.0f, 0.0f, 0.0f, 0.0f,
                    timeSeconds,
                    frustumMatrix,
                    tesselator
            );
        } finally {
            RenderSystem.setProjectionMatrix(savedSystemProj, VertexSorting.DISTANCE_TO_ORIGIN);
            GL11.glCullFace(GL11.GL_BACK);
            SpaceSkyRenderer.forceClearDepthBuffer();
            RenderSystem.disableBlend();
            RenderSystem.enableCull();
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(true);
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        }
    }
}

