package com.ad_astranautics.core.client;

import com.ad_astranautics.core.config.Config;
import com.ad_astranautics.core.orbit.OrbitManager;
import com.ad_astranautics.core.orbit.PlanetFrame;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import com.ad_astranautics.core.sable.bridge.ShipSeatExtension;
import com.ad_astranautics.core.sable.bridge.SubLevelContainerBridge;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class SpaceSkyRenderer {

    private static final float[][] CUBE_VERTICES = {
        {-1, 1, 1}, {1, 1, 1}, {1, 1, -1}, {-1, 1, -1},
        {-1, -1, -1}, {1, -1, -1}, {1, -1, 1}, {-1, -1, 1},
        {-1, -1, 1}, {1, -1, 1}, {1, 1, 1}, {-1, 1, 1},
        {1, -1, -1}, {-1, -1, -1}, {-1, 1, -1}, {1, 1, -1},
        {-1, -1, -1}, {-1, -1, 1}, {-1, 1, 1}, {-1, 1, -1},
        {1, -1, 1}, {1, -1, -1}, {1, 1, -1}, {1, 1, 1}
    };

    private static final float[][][] ROUNDED_SUN_QUADS = buildRoundedCubeQuads(6, 0.20f);

    private static final float[] SUN_SHELL_SCALES = { 0.9f, 1.05f, 1.15f, 1.25f, 1.4f, 1.6f };
    private static final int[][] YELLOW_SUN_COLORS = {
        {255, 230, 200, 255},
        {255, 180,  50, 150},
        {255, 120,  10,  80},
        {255,  90,   0,  50},
        {255,  60,   0,  30},
        {255,  30,   0,  15}
    };
    private static final int[][] BLUE_SUN_COLORS = {
        {200, 230, 255, 255},
        {100, 180, 255, 150},
        { 50, 120, 255,  80},
        { 20,  80, 255,  50},
        {  0,  40, 255,  30},
        {  0,   0, 255,  15}
    };

    private static final ResourceLocation VANILLA_SUN_LOCATION = ResourceLocation.withDefaultNamespace("textures/environment/sun.png");
    private static final ResourceLocation VANILLA_MOON_LOCATION = ResourceLocation.withDefaultNamespace("textures/environment/moon_phases.png");

    private static final Comparator<PlanetInfo> PLANET_DISTANCE_COMPARATOR =
            (p1, p2) -> Double.compare(p2.trueDist - p2.radius, p1.trueDist - p1.radius);
    private static final Quaterniond IDENTITY_QUAT_D = new Quaterniond();

    private static VertexBuffer unitCubeBuffer;
    private static VertexBuffer unitRoundedSunBuffer;
    private static VertexBuffer dustBuffer;
    private static VertexBuffer meteorBuffer;

    private static float smoothedSpeed = 0.0f;
    private static double dustOriginX = 0.0, dustOriginY = 0.0, dustOriginZ = 0.0;
    private static double rawDustSpeed = 0.0;
    private static Vec3 rawDustMotion = new Vec3(0.0, 0.0, 1.0);
    private static long lastRenderTime = System.currentTimeMillis();
    private static long lastGazeTimeMs = System.currentTimeMillis();
    private static float spaceYellowSunGaze = 0.0f;
    private static float spaceBlueSunGaze = 0.0f;
    private static Matrix4f unbobbedProjectionMatrix;

    private static final List<PlanetInfo> ALL_PLANETS = List.of(
        new PlanetInfo("earth", 300.0, 16000.0, 0.08, true, 16.0f, 25.0f, 5.0f),
        new PlanetInfo("moon", 1050.0, 5000.0, 0.04, true, 8.0f, 15.0f, 0.0f),
        new PlanetInfo("mars", 1500.0, 9000.0, 0.05, true, 25.0f, -20.0f, -4.0f),
        new PlanetInfo("venus", -900.0, 14000.0, 0.07, true, -5.0f, 30.0f, 2.0f),
        new PlanetInfo("mercury", 600.0, 6000.0, 0.035, true, 2.0f, 20.0f, 0.0f),
        new PlanetInfo("sun", 0.0, 160000.0, 0.4, false, 7.0f, 0.0f, 0.0f),
        new PlanetInfo("blue_sun", 3000000.0, 200000.0, 0.4, false, 12.0f, 15.0f, 0.0f),
        new PlanetInfo("glacio", 3000000.0, 13000.0, 0.08, true, 35.0f, 40.0f, 8.0f)
    );
    private static final List<PlanetInfo> RENDER_LIST = new ArrayList<>(ALL_PLANETS.size());

    @FunctionalInterface
    public interface SkyColorSampler {
        void sample(float dirX, float dirY, float dirZ, Vector3f outRgb);
    }

    private static final class PlanetInfo {
        final String name;
        final double minVisualRadius;
        final boolean hasAtmosphere;
        double x, y, z;
        double radius;
        double trueDist;
        float tilt, yaw, roll;

        PlanetInfo(String name, double y, double radius, double minVisualRadius, boolean hasAtmosphere, float tilt, float yaw, float roll) {
            this.name = name;
            this.y = y;
            this.radius = radius;
            this.minVisualRadius = minVisualRadius;
            this.hasAtmosphere = hasAtmosphere;
            this.tilt = tilt;
            this.yaw = yaw;
            this.roll = roll;
        }
    }

    public static float[][][] buildRoundedCubeQuads(int subdivisions, float r) {
        int quadsPerFace = subdivisions * subdivisions;
        float[][][] quads = new float[6 * quadsPerFace][4][3];
        int quadIndex = 0;
        float step = 2.0f / subdivisions;

        for (int face = 0; face < 6; face++) {
            for (int i = 0; i < subdivisions; i++) {
                float u0 = -1.0f + i * step;
                float u1 = u0 + step;
                for (int j = 0; j < subdivisions; j++) {
                    float v0 = -1.0f + j * step;
                    float v1 = v0 + step;

                    float[][] quad = quads[quadIndex++];
                    getFaceVertex(face, u0, v0, r, quad[0]);
                    getFaceVertex(face, u1, v0, r, quad[1]);
                    getFaceVertex(face, u1, v1, r, quad[2]);
                    getFaceVertex(face, u0, v1, r, quad[3]);
                }
            }
        }
        return quads;
    }

    private static void getFaceVertex(int face, float u, float v, float r, float[] out) {
        float x = 0, y = 0, z = 0;
        switch (face) {
            case 0 -> { x =  u; y =  v; z =  1.0f; }
            case 1 -> { x = -u; y =  v; z = -1.0f; }
            case 2 -> { x =  1.0f; y =  v; z = -u; }
            case 3 -> { x = -1.0f; y =  v; z =  u; }
            case 4 -> { x =  u; y =  1.0f; z = -v; }
            case 5 -> { x =  u; y = -1.0f; z =  v; }
        }

        float flatLimit = 1.0f - r;
        float fx = Mth.clamp(x, -flatLimit, flatLimit);
        float fy = Mth.clamp(y, -flatLimit, flatLimit);
        float fz = Mth.clamp(z, -flatLimit, flatLimit);

        float dx = x - fx;
        float dy = y - fy;
        float dz = z - fz;
        float lenSq = dx * dx + dy * dy + dz * dz;

        if (lenSq > 1e-6f) {
            float invLen = r / (float) Math.sqrt(lenSq);
            out[0] = fx + dx * invLen;
            out[1] = fy + dy * invLen;
            out[2] = fz + dz * invLen;
        } else {
            out[0] = x;
            out[1] = y;
            out[2] = z;
        }
    }

    public static void setUnbobbedProjectionMatrix(Matrix4f mat) {
        if (mat == null) {
            unbobbedProjectionMatrix = null;
            return;
        }
        if (unbobbedProjectionMatrix == null) {
            unbobbedProjectionMatrix = new Matrix4f(mat);
        } else {
            unbobbedProjectionMatrix.set(mat);
        }
    }

    public static Matrix4f resolveUnbobbedProjectionMatrix(Matrix4f fallback) {
        return unbobbedProjectionMatrix != null ? unbobbedProjectionMatrix : fallback;
    }

    public static float getSmoothedSpeed() {
        return smoothedSpeed;
    }

    public static float getSpaceYellowSunGaze() {
        return spaceYellowSunGaze;
    }

    public static void resetTransientState() {
        smoothedSpeed = 0.0f;
        rawDustSpeed = 0.0;
        rawDustMotion = new Vec3(0.0, 0.0, 1.0);
        dustOriginX = 0.0;
        dustOriginY = 0.0;
        dustOriginZ = 0.0;
        spaceYellowSunGaze = 0.0f;
        spaceBlueSunGaze = 0.0f;
        lastRenderTime = System.currentTimeMillis();
        lastGazeTimeMs = lastRenderTime;
    }

    public static void renderSky(Matrix4f frustumMatrix, Matrix4f projectionMatrix, float partialTick, Camera camera, ClientLevel level) {
        double gcx = camera.getPosition().x;
        double gcy = camera.getPosition().y;
        double gcz = camera.getPosition().z;

        ClientLevel activeLevel = level != null ? level : Minecraft.getInstance().level;
        double continuousTicks = activeLevel != null ? (double) (activeLevel.getGameTime() % 240000L) + partialTick : partialTick;

        OrbitManager.updateClosestPlanet(gcx, gcy, gcz);
        OrbitManager.Planet nearestPlanet = OrbitManager.getPlanet(OrbitManager.getClosestPlanetName());
        double closestDist = OrbitManager.getClosestPlanetDistance();

        Matrix4f skyProj = resolveUnbobbedProjectionMatrix(projectionMatrix);
        Matrix4f savedSystemProj = new Matrix4f(RenderSystem.getProjectionMatrix());
        VertexSorting savedSorting = RenderSystem.getVertexSorting();
        RenderSystem.setProjectionMatrix(skyProj, VertexSorting.DISTANCE_TO_ORIGIN);
        try {
            RenderSystem.clearColor(0.0F, 0.0F, 0.0F, 1.0F);
            RenderSystem.clear(GL11.GL_COLOR_BUFFER_BIT, Minecraft.ON_OSX);

            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableDepthTest();
            RenderSystem.disableCull();
            RenderSystem.depthMask(false);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

            updateHyperspaceState(camera);
            if (Config.isStarsEnabled() || Config.isSpaceNebulaEnabled()) {
                renderRealStarField(frustumMatrix, skyProj, 1.0f, continuousTicks, true);
            }

            Vector3f lookF = camera.getLookVector();
            Vector3d lookSpace = new Vector3d(lookF.x(), lookF.y(), lookF.z());
            if (lookSpace.lengthSquared() > 1e-8) {
                lookSpace.normalize();
            }

            renderCelestialBodies(
                    null, nearestPlanet, closestDist,
                    gcx, gcy, gcz, lookSpace, IDENTITY_QUAT_D,
                    0.0f, null, frustumMatrix, skyProj, continuousTicks
            );
            renderSpaceDust(frustumMatrix, skyProj, continuousTicks);

            SkyShaderSupport.restoreStandardSkyState();
        } finally {
            RenderSystem.setProjectionMatrix(savedSystemProj, savedSorting != null ? savedSorting : VertexSorting.DISTANCE_TO_ORIGIN);
        }
    }

    public static Vector3f computeHostStarLocalDir(OrbitManager.Planet hostPlanet, PlanetFrame.FaceState hostState, Camera camera) {
        if (hostPlanet == null || camera == null) {
            return new Vector3f(0.0f, 1.0f, 0.0f);
        }
        String starName = "glacio".equals(hostPlanet.name) ? "blue_sun" : "sun";
        OrbitManager.Planet star = OrbitManager.getPlanet(starName);
        if (star == null) {
            return new Vector3f(0.0f, 1.0f, 0.0f);
        }
        Vec3 camPos = camera.getPosition();
        Vector3d virtualCam = PlanetFrame.renderVirtualSpaceCameraPos(hostPlanet, hostState, camPos.x, camPos.y, camPos.z);
        double dx = OrbitManager.getRenderPlanetX(starName) - virtualCam.x;
        double dy = star.surfaceY - virtualCam.y;
        double dz = OrbitManager.getRenderPlanetZ(starName) - virtualCam.z;
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1.0) {
            return new Vector3f(0.0f, 1.0f, 0.0f);
        }
        PlanetFrame.CubeFace face = hostState != null ? hostState.face() : PlanetFrame.CubeFace.TOP;
        Quaterniond frameInv = PlanetFrame.renderFrameRotation(hostPlanet, face).invert(new Quaterniond());
        Vector3d localDir = frameInv.transform(new Vector3d(dx / len, dy / len, dz / len));
        if (localDir.lengthSquared() < 1e-8) {
            return new Vector3f(0.0f, 1.0f, 0.0f);
        }
        localDir.normalize();
        return new Vector3f((float) localDir.x, (float) localDir.y, (float) localDir.z);
    }

    public static void samplePlanetarySkyColor(
            String hostName,
            float dayStrength,
            float altFade,
            Vector3fc sunDirLocal,
            float nx, float ny, float nz,
            Vector3f outRgb
    ) {
        float horizonHaze = (float) Math.exp(-ny * ny * 6.5) * Mth.lerp(altFade, 0.95f, 0.25f);
        float verticalT = Mth.clamp((ny + 0.35f) / 1.05f, 0.0f, 1.0f);
        verticalT = verticalT * verticalT * (3.0f - 2.0f * verticalT);

        float dayZenR, dayZenG, dayZenB, dayHorR, dayHorG, dayHorB;
        float ngtZenR, ngtZenG, ngtZenB, ngtHorR, ngtHorG, ngtHorB;
        float glowR, glowG, glowB, glowStrength;

        switch (hostName != null ? hostName : "") {
            case "mars" -> {
                dayZenR = 0.24f; dayZenG = 0.14f; dayZenB = 0.13f;
                dayHorR = 0.56f; dayHorG = 0.33f; dayHorB = 0.21f;
                ngtZenR = 0.008f; ngtZenG = 0.005f; ngtZenB = 0.009f;
                ngtHorR = 0.048f; ngtHorG = 0.022f; ngtHorB = 0.020f;
                glowR = 0.88f; glowG = 0.54f; glowB = 0.30f;
                glowStrength = 0.26f;
            }
            case "glacio" -> {
                dayZenR = 0.14f; dayZenG = 0.25f; dayZenB = 0.40f;
                dayHorR = 0.40f; dayHorG = 0.62f; dayHorB = 0.78f;
                ngtZenR = 0.004f; ngtZenG = 0.009f; ngtZenB = 0.018f;
                ngtHorR = 0.024f; ngtHorG = 0.046f; ngtHorB = 0.075f;
                glowR = 0.52f; glowG = 0.84f; glowB = 1.00f;
                glowStrength = 0.28f;
            }
            case "venus" -> {
                dayZenR = 0.46f; dayZenG = 0.29f; dayZenB = 0.11f;
                dayHorR = 0.74f; dayHorG = 0.49f; dayHorB = 0.19f;
                ngtZenR = 0.024f; ngtZenG = 0.014f; ngtZenB = 0.008f;
                ngtHorR = 0.075f; ngtHorG = 0.045f; ngtHorB = 0.020f;
                glowR = 0.94f; glowG = 0.70f; glowB = 0.34f;
                glowStrength = 0.22f;
            }
            default -> {
                outRgb.set(0.0f, 0.0f, 0.0f);
                return;
            }
        }

        float dr = Mth.lerp(horizonHaze, Mth.lerp(verticalT, dayHorR * 0.75f, dayZenR), dayHorR);
        float dg = Mth.lerp(horizonHaze, Mth.lerp(verticalT, dayHorG * 0.75f, dayZenG), dayHorG);
        float db = Mth.lerp(horizonHaze, Mth.lerp(verticalT, dayHorB * 0.75f, dayZenB), dayHorB);

        if (sunDirLocal != null) {
            float sunDot = Math.max(0.0f, nx * sunDirLocal.x() + ny * sunDirLocal.y() + nz * sunDirLocal.z());
            float solarScatter = (float) Math.pow(sunDot, 4.0) * glowStrength * (1.0f - altFade * 0.75f);
            dr += glowR * solarScatter;
            dg += glowG * solarScatter;
            db += glowB * solarScatter;
        }

        float nr = Mth.lerp(horizonHaze, ngtZenR, ngtHorR);
        float ng = Mth.lerp(horizonHaze, ngtZenG, ngtHorG);
        float nb = Mth.lerp(horizonHaze, ngtZenB, ngtHorB);

        float r = Mth.lerp(dayStrength, nr, dr);
        float g = Mth.lerp(dayStrength, ng, dg);
        float b = Mth.lerp(dayStrength, nb, db);

        float spaceFade = 1.0f - Mth.clamp(altFade, 0.0f, 1.0f);
        outRgb.set(Mth.clamp(r * spaceFade, 0.0f, 1.0f), Mth.clamp(g * spaceFade, 0.0f, 1.0f), Mth.clamp(b * spaceFade, 0.0f, 1.0f));
    }

    public static void renderPlanetarySkyDome(
            OrbitManager.Planet hostPlanet,
            float dayStrength,
            float altFade,
            Vector3fc sunDirLocal,
            Matrix4f frustumMatrix,
            Matrix4f projectionMatrix
    ) {
        if (hostPlanet == null || frustumMatrix == null || altFade >= 0.995f) return;
        ShaderInstance posColorShader = GameRenderer.getPositionColorShader();
        if (posColorShader == null) return;

        Matrix4f skyProj = resolveUnbobbedProjectionMatrix(projectionMatrix);
        Matrix4fStack poseStack = RenderSystem.getModelViewStack();
        poseStack.pushMatrix();
        try {
            poseStack.set(frustumMatrix);
            RenderSystem.applyModelViewMatrix();

            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.disableBlend();
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

            Tesselator tesselator = Tesselator.getInstance();
            BufferBuilder bb = tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            Vector3f c00 = new Vector3f();
            Vector3f c10 = new Vector3f();
            Vector3f c11 = new Vector3f();
            Vector3f c01 = new Vector3f();

            final int stacks = 12;
            final int slices = 24;
            final float radius = 80.0f;
            for (int i = 0; i < stacks; i++) {
                float phi0 = (float) (-Math.PI * 0.5 + Math.PI * i / stacks);
                float phi1 = (float) (-Math.PI * 0.5 + Math.PI * (i + 1) / stacks);
                float y0 = (float) Math.sin(phi0);
                float r0 = (float) Math.cos(phi0);
                float y1 = (float) Math.sin(phi1);
                float r1 = (float) Math.cos(phi1);

                for (int j = 0; j < slices; j++) {
                    float th0 = (float) (2.0 * Math.PI * j / slices);
                    float th1 = (float) (2.0 * Math.PI * (j + 1) / slices);
                    float x00 = r0 * (float) Math.cos(th0), z00 = r0 * (float) Math.sin(th0);
                    float x10 = r0 * (float) Math.cos(th1), z10 = r0 * (float) Math.sin(th1);
                    float x11 = r1 * (float) Math.cos(th1), z11 = r1 * (float) Math.sin(th1);
                    float x01 = r1 * (float) Math.cos(th0), z01 = r1 * (float) Math.sin(th0);

                    samplePlanetarySkyColor(hostPlanet.name, dayStrength, altFade, sunDirLocal, x00, y0, z00, c00);
                    samplePlanetarySkyColor(hostPlanet.name, dayStrength, altFade, sunDirLocal, x10, y0, z10, c10);
                    samplePlanetarySkyColor(hostPlanet.name, dayStrength, altFade, sunDirLocal, x11, y1, z11, c11);
                    samplePlanetarySkyColor(hostPlanet.name, dayStrength, altFade, sunDirLocal, x01, y1, z01, c01);

                    bb.addVertex(x00 * radius, y0 * radius, z00 * radius).setColor(c00.x, c00.y, c00.z, 1.0f);
                    bb.addVertex(x10 * radius, y0 * radius, z10 * radius).setColor(c10.x, c10.y, c10.z, 1.0f);
                    bb.addVertex(x11 * radius, y1 * radius, z11 * radius).setColor(c11.x, c11.y, c11.z, 1.0f);
                    bb.addVertex(x01 * radius, y1 * radius, z01 * radius).setColor(c01.x, c01.y, c01.z, 1.0f);
                }
            }
            BufferUploader.drawWithShader(bb.buildOrThrow());
        } finally {
            RenderSystem.enableCull();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            poseStack.popMatrix();
            RenderSystem.applyModelViewMatrix();
            if (skyProj != null) {
                RenderSystem.setProjectionMatrix(skyProj, VertexSorting.DISTANCE_TO_ORIGIN);
            }
        }
    }

    public static void renderPlanetInDimensionSky(
            OrbitManager.Planet hostPlanet,
            PlanetFrame.FaceState hostState,
            Camera camera,
            Matrix4f frustumMatrix,
            Matrix4f projectionMatrix,
            float worldVeil,
            SkyColorSampler skySampler,
            ClientLevel level,
            float partialTick
    ) {
        if (hostPlanet == null || camera == null) return;
        projectionMatrix = resolveUnbobbedProjectionMatrix(projectionMatrix);

        PlanetFrame.CubeFace activeFace = hostState != null ? hostState.face() : PlanetFrame.CubeFace.TOP;
        double camX = camera.getPosition().x;
        double camY = camera.getPosition().y;
        double camZ = camera.getPosition().z;

        Vector3d virtualCam = PlanetFrame.renderVirtualSpaceCameraPos(hostPlanet, hostState, camX, camY, camZ);
        double altDist = PlanetFrame.surfaceVisualAltitudeOffset(hostPlanet, camY);

        Quaterniond frameRot = PlanetFrame.renderFrameRotation(hostPlanet, activeFace);
        Quaterniond frameInv = frameRot.invert(new Quaterniond());

        Vector3f lookF = camera.getLookVector();
        Vector3d lookSpace = frameRot.transform(new Vector3d(lookF.x(), lookF.y(), lookF.z()));
        if (lookSpace.lengthSquared() > 1e-8) {
            lookSpace.normalize();
        }

        double continuousTicks = (level != null ? (double) (level.getGameTime() % 240000L) : 0.0) + partialTick;
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

        renderCelestialBodies(
                hostPlanet, hostPlanet, altDist,
                virtualCam.x, virtualCam.y, virtualCam.z,
                lookSpace, frameInv, worldVeil, skySampler,
                frustumMatrix, projectionMatrix, continuousTicks
        );

        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

    public static void renderRealStarField(Matrix4f starModelView, Matrix4f projectionMatrix, float starBrightness, double continuousTicks, boolean inSpace) {
        if (starBrightness <= 0.002f) return;
        boolean drawStars = Config.isStarsEnabled();
        boolean drawNebula = Config.isSpaceNebulaEnabled();
        if (!drawStars && !drawNebula) return;
        projectionMatrix = resolveUnbobbedProjectionMatrix(projectionMatrix);

        Config.GraphicsPreset preset = Config.getPreset();
        boolean allowAtmospherics = preset != Config.GraphicsPreset.ABSURD && preset != Config.GraphicsPreset.POTATO;
        if (allowAtmospherics) {
            if (drawNebula) {
                renderGalacticNebula(starModelView, projectionMatrix, starBrightness, inSpace, preset);
            }
            if (drawStars) {
                renderMeteors(starModelView, projectionMatrix, starBrightness, continuousTicks);
            }
        }
        if (!drawStars) return;

        SkyShaderSupport.drawAdditivePass(
                RealStarCatalog.getOrBuildStarBuffer(),
                starModelView,
                projectionMatrix,
                ClientShaderRegistry::getTwinklingStarsShader,
                true,
                shader -> {
                    SkyShaderSupport.setFloat(shader, "AnimationTime", (float) (continuousTicks / 20.0));
                    SkyShaderSupport.setFloat(shader, "StarBrightness", starBrightness);
                }
        );
    }

    private static void updateHyperspaceState(Camera camera) {
        if (!Config.isHyperspaceEnabled()) {
            smoothedSpeed = 0.0f;
            rawDustSpeed = 0.0;
            lastRenderTime = System.currentTimeMillis();
            return;
        }
        Entity vehicle = camera.getEntity();
        Vec3 motion = resolveCameraWorldMotion(vehicle);

        float targetRealSpeed = (float) (motion.length() * 20.0);
        long currentTime = System.currentTimeMillis();
        float rawDt = (currentTime - lastRenderTime) / 1000.0f;
        float dt = 0.0f;
        if (rawDt > 0.001f) {
            dt = Math.min(rawDt, 0.1f);
            lastRenderTime = currentTime;
        }

        if (dt > 0.0f) {
            float speedAlpha = 1.0f - (float) Math.exp(-3.1f * dt);
            float dustSpeedAlpha = 1.0f - (float) Math.exp(-7.6f * dt);
            float dustDirAlpha = 1.0f - (float) Math.exp(-9.0f * dt);
            smoothedSpeed += (targetRealSpeed - smoothedSpeed) * speedAlpha;
            rawDustSpeed += (targetRealSpeed - rawDustSpeed) * dustSpeedAlpha;
            if (motion.lengthSqr() > 0.0001) {
                Vec3 norm = motion.normalize();
                if (rawDustMotion.lengthSqr() < 0.001) {
                    rawDustMotion = norm;
                } else {
                    Vec3 blended = rawDustMotion.lerp(norm, dustDirAlpha);
                    rawDustMotion = blended.lengthSqr() > 1e-6 ? blended.normalize() : norm;
                }
            }
            if (rawDustSpeed >= 600.0) {
                double dustAdvectSpeed = Math.min(rawDustSpeed, 320.0);
                dustOriginX = wrapMod(dustOriginX + rawDustMotion.x * dustAdvectSpeed * dt, 64.0);
                dustOriginY = wrapMod(dustOriginY + rawDustMotion.y * dustAdvectSpeed * dt, 64.0);
                dustOriginZ = wrapMod(dustOriginZ + rawDustMotion.z * dustAdvectSpeed * dt, 64.0);
            }
        }
    }

    private static Vec3 resolveCameraWorldMotion(Entity vehicle) {
        if (vehicle == null) {
            return Vec3.ZERO;
        }
        Vec3 motion = vehicle.getDeltaMovement();
        if (vehicle.level() == null) {
            return motion;
        }
        SubLevel ship = resolveCameraShip(vehicle);
        if (ship instanceof ClientSubLevel csl && !csl.isRemoved() && csl.getLevel() == vehicle.level()) {
            Pose3d currPose = csl.logicalPose();
            Pose3d prevPose = new Pose3d(csl.lastPose());
            if (prevPose.rotationPoint().lengthSquared() <= 0.0 && currPose.rotationPoint().lengthSquared() > 0.0) {
                prevPose.rotationPoint().set(currPose.rotationPoint());
            }
            Vec3 worldPos = vehicle.position();
            Vec3 localPt = currPose.transformPositionInverse(worldPos);
            Vec3 prevWorld = prevPose.transformPosition(localPt);
            Vec3 shipStep = worldPos.subtract(prevWorld);
            double stepSq = shipStep.lengthSqr();
            if (Double.isFinite(stepSq) && stepSq > 1e-8 && stepSq < 100_000.0 * 100_000.0) {
                motion = motion.add(shipStep);
            }
        }
        return motion;
    }

    private static SubLevel resolveCameraShip(Entity entity) {
        SubLevel ship = Sable.HELPER.getVehicleSubLevel(entity);
        if (ship != null && !ship.isRemoved() && ship.getLevel() == entity.level()) {
            return ship;
        }
        ship = Sable.HELPER.getTrackingSubLevel(entity);
        if (ship != null && !ship.isRemoved() && ship.getLevel() == entity.level()) {
            return ship;
        }
        if (entity instanceof ShipSeatExtension seat && seat.ad_astranautics$isBoundToShip()) {
            var shipUuid = seat.ad_astranautics$getShipUuid();
            if (shipUuid != null) {
                SubLevelContainer container = SubLevelContainer.getContainer(entity.level());
                if (container instanceof SubLevelContainerBridge bridge) {
                    return bridge.ad_astranautics$getSubLevel(shipUuid);
                }
                if (container != null) {
                    return container.getSubLevel(shipUuid);
                }
            }
        }
        return null;
    }

    private static float computeGazeDt() {
        long now = System.currentTimeMillis();
        float raw = (now - lastGazeTimeMs) / 1000.0f;
        if (raw > 0.0005f) {
            lastGazeTimeMs = now;
            return Math.min(raw, 0.1f);
        }
        return 0.0f;
    }

    public static float smoothToward(float current, float target, float dt, float attackSpeed, float releaseSpeed) {
        if (dt <= 0.0f) return current;
        float speed = target >= current ? attackSpeed : releaseSpeed;
        float alpha = 1.0f - (float) Math.exp(-speed * dt);
        return Mth.lerp(alpha, current, target);
    }

    private static void renderCelestialBodies(
            OrbitManager.Planet hostPlanet,
            OrbitManager.Planet nearestPlanet,
            double closestDist,
            double gcx, double gcy, double gcz,
            Vector3d lookSpace,
            Quaterniondc frameInvD,
            float worldVeil,
            SkyColorSampler skySampler,
            Matrix4f frustumMatrix,
            Matrix4f projectionMatrix,
            double continuousTicks
    ) {
        double scale = 0.05;
        Quaternionf frameInvF = new Quaternionf((float) frameInvD.x(), (float) frameInvD.y(), (float) frameInvD.z(), (float) frameInvD.w());
        Matrix4f rotatedFrustum = new Matrix4f(frustumMatrix).rotate(frameInvF);

        // без искусственного подъема к зениту: светила и планеты на поверхности стоят в тех же 3D направлениях, что и в космосе
        double surfaceLiftRad = 0.0;
        Vector3d surfaceZenithSpace = null;

        // лучи рисуем до планет и солнц, чтобы ближние планеты перекрывали их по порядку отрисовки
        float gazeDt = computeGazeDt();
        float timeSeconds = (float) (continuousTicks / 20.0);
        boolean suppressSunMoonBodies = hostPlanet != null && Config.isVanillaSunMoonEnabled();
        if (suppressSunMoonBodies) {
            spaceYellowSunGaze = 0.0f;
            spaceBlueSunGaze = 0.0f;
        } else {
            renderSolarRaysForStar(
                    "sun", true, nearestPlanet, closestDist, gcx, gcy, gcz, lookSpace,
                    worldVeil, gazeDt, timeSeconds, surfaceLiftRad, surfaceZenithSpace, rotatedFrustum, projectionMatrix
            );
            renderSolarRaysForStar(
                    "blue_sun", false, nearestPlanet, closestDist, gcx, gcy, gcz, lookSpace,
                    worldVeil, gazeDt, timeSeconds, surfaceLiftRad, surfaceZenithSpace, rotatedFrustum, projectionMatrix
            );
        }

        RENDER_LIST.clear();
        Vector3d cullDir = new Vector3d();
        for (PlanetInfo p : ALL_PLANETS) {
            if (hostPlanet != null && hostPlanet.name.equals(p.name)) continue;
            if (suppressSunMoonBodies && ("sun".equals(p.name) || "blue_sun".equals(p.name) || "moon".equals(p.name))) continue;
            if (PlanetFrame.celestialVisibilityForAltitude(p.name, nearestPlanet, closestDist) <= 0.002f) continue;

            p.x = OrbitManager.getRenderPlanetX(p.name);
            p.y = OrbitManager.getPlanetSurfaceY(p.name);
            p.z = OrbitManager.getRenderPlanetZ(p.name);
            p.radius = OrbitManager.getPlanetRadius(p.name);
            p.tilt = (float) OrbitManager.getPlanetTilt(p.name);
            p.yaw = (float) OrbitManager.getPlanetYaw(p.name);
            p.roll = (float) OrbitManager.getPlanetRoll(p.name);

            double rx = (p.x - gcx) * scale;
            double ry = (p.y - gcy) * scale;
            double rz = (p.z - gcz) * scale;
            double scaledDist = Math.sqrt(rx * rx + ry * ry + rz * rz);
            p.trueDist = scaledDist / scale;

            if (p.trueDist < p.radius * 3.0) {
                RENDER_LIST.add(p);
                continue;
            }

            double len = Math.max(1e-6, scaledDist);
            cullDir.set(rx / len, ry / len, rz / len);
            liftDirectionTowardZenith(cullDir, surfaceZenithSpace, surfaceLiftRad);
            if (lookSpace.dot(cullDir) >= -0.75) {
                RENDER_LIST.add(p);
            }
        }

        RENDER_LIST.sort(PLANET_DISTANCE_COMPARATOR);

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableCull();
        GL11.glCullFace(GL11.GL_BACK);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        GL11.glDepthMask(false);

        Tesselator tesselator = Tesselator.getInstance();
        try {
            forceClearDepthBuffer();
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            GL11.glDepthMask(false);
            for (PlanetInfo p : RENDER_LIST) {
                float vis = PlanetFrame.celestialVisibilityForAltitude(p.name, nearestPlanet, closestDist);
                drawPlanet(p, vis, timeSeconds, gcx, gcy, gcz, scale, frameInvD, worldVeil, skySampler,
                        surfaceLiftRad, surfaceZenithSpace, rotatedFrustum, projectionMatrix, tesselator);
            }
        } finally {
            GL11.glCullFace(GL11.GL_BACK);
            forceClearDepthBuffer();
        }
    }

    private static void liftDirectionTowardZenith(Vector3d dir, Vector3d zenithSpace, double liftRad) {
        if (liftRad <= 1e-6 || zenithSpace == null) return;
        double elevSin = Mth.clamp(dir.dot(zenithSpace), -1.0, 1.0);
        double elev = Math.asin(elevSin);
        double cosElev = Math.cos(elev);
        if (cosElev < 1e-4) return;
        double newElev = Math.min(Math.PI * 0.48, elev + liftRad * cosElev);
        double rotAngle = newElev - elev;
        if (rotAngle <= 1e-6) return;
        double tx = (zenithSpace.x - elevSin * dir.x) / cosElev;
        double ty = (zenithSpace.y - elevSin * dir.y) / cosElev;
        double tz = (zenithSpace.z - elevSin * dir.z) / cosElev;
        double c = Math.cos(rotAngle);
        double s = Math.sin(rotAngle);
        dir.set(dir.x * c + tx * s, dir.y * c + ty * s, dir.z * c + tz * s).normalize();
    }

    private static void renderSolarRaysForStar(
            String sunName,
            boolean isYellowSun,
            OrbitManager.Planet nearestPlanet,
            double closestDist,
            double gcx, double gcy, double gcz,
            Vector3d lookSpace,
            float worldVeil,
            float gazeDt,
            float timeSeconds,
            double surfaceLiftRad,
            Vector3d surfaceZenithSpace,
            Matrix4f rotatedFrustum,
            Matrix4f projectionMatrix
    ) {
        OrbitManager.Planet star = OrbitManager.getPlanet(sunName);
        if (star == null) return;

        float vis = PlanetFrame.celestialVisibilityForAltitude(sunName, nearestPlanet, closestDist);
        if (vis <= 0.002f) {
            if (isYellowSun) {
                spaceYellowSunGaze = smoothToward(spaceYellowSunGaze, 0.0f, gazeDt, 5.5f, 3.2f);
            } else {
                spaceBlueSunGaze = smoothToward(spaceBlueSunGaze, 0.0f, gazeDt, 5.5f, 3.2f);
            }
            return;
        }

        double dx = OrbitManager.getRenderPlanetX(sunName) - gcx;
        double dy = star.surfaceY - gcy;
        double dz = OrbitManager.getRenderPlanetZ(sunName) - gcz;
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1.0) return;

        Vector3d sunDir = new Vector3d(dx / len, dy / len, dz / len);
        liftDirectionTowardZenith(sunDir, surfaceZenithSpace, surfaceLiftRad);
        float lookSunDot = (float) Mth.clamp(lookSpace.dot(sunDir), -1.0, 1.0);
        float sideGlow = Mth.clamp((lookSunDot - 0.14f) / 0.56f, 0.0f, 1.0f);
        float directGlow = Mth.clamp((lookSunDot - 0.50f) / 0.50f, 0.0f, 1.0f);
        float targetGaze = (0.28f * sideGlow * sideGlow + 0.72f * (float) Math.pow(directGlow, 1.85))
                * computePlanetEclipseOcclusion(sunName, gcx, gcy, gcz);

        float currentGaze;
        if (isYellowSun) {
            spaceYellowSunGaze = smoothToward(spaceYellowSunGaze, targetGaze, gazeDt, 5.5f, 3.2f);
            currentGaze = spaceYellowSunGaze;
        } else {
            spaceBlueSunGaze = smoothToward(spaceBlueSunGaze, targetGaze, gazeDt, 5.5f, 3.2f);
            currentGaze = spaceBlueSunGaze;
        }

        double farStarT = !isYellowSun ? Mth.clamp((len - 6_000_000.0) / 14_000_000.0, 0.0, 1.0) : 0.0;
        float farRayScale = Mth.lerp((float) farStarT, 1.0f, 0.25f);
        float rayIntensity = vis * farRayScale * (1.0f - Mth.clamp(worldVeil, 0.0f, 1.0f) * 0.75f);
        if (rayIntensity <= 0.002f || currentGaze <= 0.004f) return;

        float finalIntensity = isYellowSun ? rayIntensity : rayIntensity * 0.90f;
        float innerR = isYellowSun ? 1.00f : 0.93f;
        float innerG = isYellowSun ? 0.96f : 0.96f;
        float innerB = isYellowSun ? 0.86f : 1.00f;
        float outerR = isYellowSun ? 1.00f : 0.68f;
        float outerG = isYellowSun ? 0.86f : 0.84f;
        float outerB = isYellowSun ? 0.62f : 1.00f;

        SkyShaderSupport.drawAdditivePass(
                EarthSkyRenderer.getSkyDomeBuffer(),
                rotatedFrustum,
                projectionMatrix,
                ClientShaderRegistry::getSunRaysShader,
                false,
                shader -> {
                    SkyShaderSupport.setVec3(shader, "SunDir", (float) sunDir.x, (float) sunDir.y, (float) sunDir.z);
                    SkyShaderSupport.setFloat(shader, "SunGaze", currentGaze);
                    SkyShaderSupport.setFloat(shader, "Time", timeSeconds);
                    SkyShaderSupport.setFloat(shader, "RayIntensity", finalIntensity);
                    SkyShaderSupport.setVec3(shader, "InnerColor", innerR, innerG, innerB);
                    SkyShaderSupport.setVec3(shader, "OuterColor", outerR, outerG, outerB);
                }
        );
    }

    private static final Vector3d ECLIPSE_DIR = new Vector3d();
    private static final Vector3d ECLIPSE_REF = new Vector3d();
    private static final Vector3d ECLIPSE_U_AXIS = new Vector3d();
    private static final Vector3d ECLIPSE_V_AXIS = new Vector3d();
    private static final Vector3d ECLIPSE_LOCAL_CAM = new Vector3d();
    private static final Vector3d ECLIPSE_LOCAL_DIR = new Vector3d();
    private static final Quaterniond ECLIPSE_INV_ORIENT = new Quaterniond();
    private static final Vector3d[] ECLIPSE_SAMPLE_DIRS = {
            new Vector3d(), new Vector3d(), new Vector3d(), new Vector3d(), new Vector3d()
    };
    private static final boolean[] ECLIPSE_BLOCKED = new boolean[5];
    private static final double[] ECLIPSE_OFFSETS_U = { 0.0, 1.0, -1.0, 0.0, 0.0 };
    private static final double[] ECLIPSE_OFFSETS_V = { 0.0, 0.0, 0.0, 1.0, -1.0 };

    // затмение солнца планетами по 5 лучам к краям и центру диска
    private static float computePlanetEclipseOcclusion(String sunName, double cx, double cy, double cz) {
        OrbitManager.Planet sun = OrbitManager.getPlanet(sunName);
        if (sun == null) return 1.0f;

        double sx = OrbitManager.getRenderPlanetX(sunName) - cx;
        double sy = sun.surfaceY - cy;
        double sz = OrbitManager.getRenderPlanetZ(sunName) - cz;
        double dSun = Math.sqrt(sx * sx + sy * sy + sz * sz);
        if (dSun < 1.0) return 1.0f;

        Vector3d dir = ECLIPSE_DIR.set(sx / dSun, sy / dSun, sz / dSun);
        double angR = Math.min(0.18, Math.atan2(sun.collisionRadius * 0.9, dSun));

        Vector3d ref = Math.abs(dir.y) > 0.9 ? ECLIPSE_REF.set(1, 0, 0) : ECLIPSE_REF.set(0, 1, 0);
        Vector3d uAxis = ref.cross(dir, ECLIPSE_U_AXIS).normalize();
        Vector3d vAxis = dir.cross(uAxis, ECLIPSE_V_AXIS).normalize();

        for (int i = 0; i < 5; i++) {
            ECLIPSE_SAMPLE_DIRS[i].set(dir)
                    .fma(ECLIPSE_OFFSETS_U[i] * angR, uAxis)
                    .fma(ECLIPSE_OFFSETS_V[i] * angR, vAxis)
                    .normalize();
            ECLIPSE_BLOCKED[i] = false;
        }
        int blockedCount = 0;

        for (OrbitManager.Planet other : OrbitManager.getPlanets()) {
            if (other.isStar || other.collisionRadius <= 0.0) continue;
            double ox = OrbitManager.getRenderPlanetX(other.name) - cx;
            double oy = other.surfaceY - cy;
            double oz = OrbitManager.getRenderPlanetZ(other.name) - cz;

            double proj = ox * dir.x + oy * dir.y + oz * dir.z;
            if (proj <= 0.0 || proj >= dSun) continue;

            double distSq = ox * ox + oy * oy + oz * oz;
            double perpSq = distSq - proj * proj;
            double bound = other.collisionRadius * 1.9 + dSun * angR;
            if (perpSq > bound * bound) continue;

            Quaterniond invOrient = PlanetFrame.renderPlanetOrientation(other).invert(ECLIPSE_INV_ORIENT);
            invOrient.transform(ECLIPSE_LOCAL_CAM.set(-ox, -oy, -oz));
            for (int i = 0; i < 5; i++) {
                if (ECLIPSE_BLOCKED[i]) continue;
                invOrient.transform(ECLIPSE_LOCAL_DIR.set(ECLIPSE_SAMPLE_DIRS[i]));
                if (rayIntersectsCube(ECLIPSE_LOCAL_CAM, ECLIPSE_LOCAL_DIR, other.collisionRadius, dSun)) {
                    ECLIPSE_BLOCKED[i] = true;
                    blockedCount++;
                    if (blockedCount == 5) return 0.0f;
                }
            }
        }
        return (5 - blockedCount) / 5.0f;
    }

    private static boolean rayIntersectsCube(Vector3d origin, Vector3d dir, double halfExtent, double maxDist) {
        double tMin = 0.0;
        double tMax = maxDist;
        for (int axis = 0; axis < 3; axis++) {
            double o = origin.get(axis);
            double d = dir.get(axis);
            if (Math.abs(d) < 1e-9) {
                if (o < -halfExtent || o > halfExtent) return false;
            } else {
                double invD = 1.0 / d;
                double t1 = (-halfExtent - o) * invD;
                double t2 = (halfExtent - o) * invD;
                if (t1 > t2) {
                    double tmp = t1;
                    t1 = t2;
                    t2 = tmp;
                }
                tMin = Math.max(tMin, t1);
                tMax = Math.min(tMax, t2);
                if (tMin > tMax) return false;
            }
        }
        return tMax > 0.0;
    }

    private static void drawPlanet(
            PlanetInfo p,
            float visibility,
            float timeSeconds,
            double cx, double cy, double cz,
            double scale,
            Quaterniondc frameInvD,
            float worldVeil,
            SkyColorSampler skySampler,
            double surfaceLiftRad,
            Vector3d surfaceZenithSpace,
            Matrix4f frustumMatrix,
            Matrix4f projectionMatrix,
            Tesselator tesselator
    ) {
        double rx = (p.x - cx) * scale;
        double ry = (p.y - cy) * scale;
        double rz = (p.z - cz) * scale;
        double r = p.radius * scale;

        double dist = Math.sqrt(rx * rx + ry * ry + rz * rz);
        if (dist > 1e-6 && surfaceLiftRad > 1e-6 && surfaceZenithSpace != null) {
            Vector3d liftedDir = new Vector3d(rx / dist, ry / dist, rz / dist);
            liftDirectionTowardZenith(liftedDir, surfaceZenithSpace, surfaceLiftRad);
            rx = liftedDir.x * dist;
            ry = liftedDir.y * dist;
            rz = liftedDir.z * dist;
        }

        boolean isBlueSun = "blue_sun".equals(p.name);
        double distantBlueT = isBlueSun ? Mth.clamp((p.trueDist - 6_000_000.0) / 14_000_000.0, 0.0, 1.0) : 0.0;
        float effectiveVisibility = isBlueSun ? visibility * Mth.lerp((float) distantBlueT, 1.0f, 0.45f) : visibility;

        if (dist > 100.0) {
            double factor = 100.0 / dist;
            rx *= factor;
            ry *= factor;
            rz *= factor;
            double minR = isBlueSun ? Mth.lerp(distantBlueT, p.minVisualRadius, 0.22) : p.minVisualRadius;
            double radiusScale = isBlueSun ? Mth.lerp(distantBlueT, 1.0, 0.50) : 1.0;
            r = Math.max(r * factor * radiusScale, minR);
        }

        float rotationAngle = (float) OrbitManager.getRenderPlanetRotation(p.name);
        if ("sun".equals(p.name) || isBlueSun) {
            drawStarBody(p, isBlueSun, rx, ry, rz, r, rotationAngle, effectiveVisibility, frustumMatrix, projectionMatrix);
            return;
        }

        Quaternionf cubeRot = new Quaternionf()
                .rotateZ((float) Math.toRadians(p.roll))
                .rotateX((float) Math.toRadians(p.tilt))
                .rotateY((float) Math.toRadians(p.yaw) + rotationAngle);
        Vector3f lightVec = computeLocalLightDir(p.name, p.x, p.y, p.z, rotationAngle, p.tilt, p.yaw, p.roll);

        float bgR = 0.0f, bgG = 0.0f, bgB = 0.0f, bodySkyVeil = 0.0f;
        if (worldVeil > 0.001f && skySampler != null) {
            Vector3d dirDim = frameInvD.transform(new Vector3d(rx, ry, rz));
            if (dirDim.lengthSquared() > 1e-8) {
                dirDim.normalize();
            } else {
                dirDim.set(0.0, 1.0, 0.0);
            }
            Vector3f bg = new Vector3f();
            skySampler.sample((float) dirDim.x, (float) dirDim.y, (float) dirDim.z, bg);
            bgR = bg.x();
            bgG = bg.y();
            bgB = bg.z();
            bodySkyVeil = worldVeil;
        }

        renderProceduralPlanetBody(
                p.name, p.hasAtmosphere, p.trueDist,
                rx, ry, rz, r, cubeRot, lightVec,
                visibility, 0.0f, 0.0f, 0.0f, 0.0f,
                bgR, bgG, bgB, bodySkyVeil,
                timeSeconds, frustumMatrix, projectionMatrix, tesselator
        );
    }

    private static void drawStarBody(
            PlanetInfo p,
            boolean isBlueSun,
            double rx, double ry, double rz, double r,
            float rotationAngle,
            float visibility,
            Matrix4f frustumMatrix,
            Matrix4f projectionMatrix
    ) {
        Matrix4fStack poseStack = RenderSystem.getModelViewStack();
        poseStack.pushMatrix();
        try {
            poseStack.set(frustumMatrix);
            poseStack.translate((float) rx, (float) ry, (float) rz);
            poseStack.rotateZ((float) Math.toRadians(p.roll));
            poseStack.rotateX((float) Math.toRadians(p.tilt));
            poseStack.rotateY((float) Math.toRadians(p.yaw) + rotationAngle);

            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(
                    GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE,
                    GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE
            );
            RenderSystem.depthMask(false);
            RenderSystem.enableCull();
            GL11.glCullFace(GL11.GL_BACK);

            Matrix4f proj = projectionMatrix != null ? projectionMatrix : RenderSystem.getProjectionMatrix();
            int maxLayers = p.trueDist > 1_000_000.0 ? 1 : 4;
            SkyShaderSupport.drawLayeredRoundedSun(
                    poseStack, proj, getOrBuildRoundedSunBuffer(),
                    r, maxLayers, 3, SUN_SHELL_SCALES,
                    isBlueSun ? BLUE_SUN_COLORS : YELLOW_SUN_COLORS, visibility
            );
        } finally {
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.defaultBlendFunc();
            poseStack.popMatrix();
            RenderSystem.applyModelViewMatrix();
        }
    }

    public static Vector3f computeLocalLightDir(String planetName, double pX, double pY, double pZ, float rotationAngle, float tiltDeg, float yawDeg, float rollDeg) {
        String lightSource = "glacio".equals(planetName) ? "blue_sun" : "sun";
        double lx = OrbitManager.getRenderPlanetX(lightSource) - pX;
        double ly = OrbitManager.getPlanetSurfaceY(lightSource) - pY;
        double lz = OrbitManager.getRenderPlanetZ(lightSource) - pZ;
        double len = Math.sqrt(lx * lx + ly * ly + lz * lz);
        if (len > 0.0) {
            lx /= len;
            ly /= len;
            lz /= len;
        }

        Vector3f lightVec = new Vector3f((float) lx, (float) ly, (float) lz);
        lightVec.rotateZ(-(float) Math.toRadians(rollDeg));
        lightVec.rotateX(-(float) Math.toRadians(tiltDeg));
        lightVec.rotateY(-((float) Math.toRadians(yawDeg) + rotationAngle));
        return lightVec;
    }

    public static void renderProceduralPlanetBody(
            String planetName,
            boolean hasAtmosphere,
            double trueDist,
            double rx, double ry, double rz,
            double visualRadius,
            Quaternionfc cubeOrientation,
            Vector3fc localLightDir,
            float fadeAlpha,
            float atmosSoftness,
            float fogR, float fogG, float fogB,
            float skyBgR, float skyBgG, float skyBgB,
            float skyVeil,
            float timeSeconds,
            Matrix4f frustumMatrix,
            Tesselator tesselator
    ) {
        renderProceduralPlanetBody(
                planetName, hasAtmosphere, trueDist,
                rx, ry, rz, visualRadius, cubeOrientation, localLightDir,
                fadeAlpha, atmosSoftness, fogR, fogG, fogB,
                skyBgR, skyBgG, skyBgB, skyVeil,
                timeSeconds, frustumMatrix, RenderSystem.getProjectionMatrix(), tesselator
        );
    }

    public static void renderProceduralPlanetBody(
            String planetName,
            boolean hasAtmosphere,
            double trueDist,
            double rx, double ry, double rz,
            double visualRadius,
            Quaternionfc cubeOrientation,
            Vector3fc localLightDir,
            float fadeAlpha,
            float atmosSoftness,
            float fogR, float fogG, float fogB,
            float skyBgR, float skyBgG, float skyBgB,
            float skyVeil,
            float timeSeconds,
            Matrix4f frustumMatrix,
            Matrix4f projectionMatrix,
            Tesselator tesselator
    ) {
        ShaderInstance procShader = ClientShaderRegistry.getProceduralPlanetShader();
        VertexBuffer cubeBuf = getOrBuildUnitCubeBuffer();
        if (procShader == null || cubeBuf == null) return;

        float seedVal = OrbitManager.getVisualSeed() / 1000.0f;
        int planetType = switch (planetName) {
            case "earth" -> 0;
            case "moon" -> 1;
            case "mars" -> 2;
            case "venus" -> 3;
            case "mercury" -> 4;
            case "glacio" -> 5;
            default -> Math.floorMod(planetName.hashCode(), 6);
        };

        int octaves = Config.getPlanetQuality();
        int cloudOctaves = Config.getCloudQuality();
        boolean drawClouds = hasAtmosphere && cloudOctaves > 0 && (trueDist < 900000.0 || visualRadius > 0.35)
                && Config.getPreset() != Config.GraphicsPreset.ABSURD
                && Config.isCloudsEnabled();

        SpaceSkyCache.PlanetAtlas atlas = SpaceSkyCache.preparePlanetAtlas(
                planetName, planetType, seedVal, octaves, cloudOctaves, drawClouds, timeSeconds, procShader
        );

        Matrix4fStack poseStack = RenderSystem.getModelViewStack();
        poseStack.pushMatrix();
        try {
            poseStack.set(frustumMatrix);
            poseStack.translate((float) rx, (float) ry, (float) rz);
            poseStack.rotate(cubeOrientation);
            poseStack.scale((float) visualRadius, (float) visualRadius, (float) visualRadius);
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setShader(ClientShaderRegistry::getProceduralPlanetShader);

            SkyShaderSupport.setFloat(procShader, "Seed", seedVal);
            SkyShaderSupport.setInt(procShader, "PlanetType", planetType);
            SkyShaderSupport.setFloat(procShader, "Time", timeSeconds);
            SkyShaderSupport.setInt(procShader, "Octaves", octaves);
            SkyShaderSupport.setInt(procShader, "CloudOctaves", cloudOctaves);
            SkyShaderSupport.setVec3(procShader, "LightDir", localLightDir.x(), localLightDir.y(), localLightDir.z());
            SkyShaderSupport.setFloat(procShader, "AtmosSoftness", atmosSoftness);
            SkyShaderSupport.setVec3(procShader, "AtmosFogColor", fogR, fogG, fogB);
            SkyShaderSupport.setFloat(procShader, "PlanetAlpha", fadeAlpha);
            SkyShaderSupport.setVec3(procShader, "SkyBackdropColor", skyBgR, skyBgG, skyBgB);
            SkyShaderSupport.setFloat(procShader, "SkyVeil", skyVeil);
            SkyShaderSupport.setInt(procShader, "BakeMode", 0);

            Matrix4f proj = projectionMatrix != null ? projectionMatrix : RenderSystem.getProjectionMatrix();
            cubeBuf.bind();

            // слой 0 - поверхность, глубину не пишем т.к. сортировка идет сзади наперед
            SkyShaderSupport.setInt(procShader, "LayerType", 0);
            SkyShaderSupport.setFloat(procShader, "LayerScale", 1.0f);
            bindPlanetAtlasOrProcedural(procShader, atlas != null && atlas.surfValid,
                    atlas != null ? atlas.surf0Tex : 0, atlas != null ? atlas.surf1Tex : 0, SpaceSkyCache.SURF_TILE_SIZE);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.enableCull();
            GL11.glCullFace(GL11.GL_BACK);
            RenderSystem.depthMask(false);
            cubeBuf.drawWithShader(poseStack, proj, procShader);

            if (drawClouds) {
                SkyShaderSupport.setInt(procShader, "LayerType", 1);
                SkyShaderSupport.setFloat(procShader, "LayerScale", 1.0028f);
                bindPlanetAtlasOrProcedural(procShader, atlas != null && atlas.hasCloudsReady(),
                        atlas != null ? atlas.cloudTex : 0, 0, atlas != null ? atlas.cloudTileSize : 0);
                RenderSystem.enableBlend();
                RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
                GL11.glCullFace(GL11.GL_BACK);
                cubeBuf.drawWithShader(poseStack, proj, procShader);
            }

            // слой 2 - ореол атмосферы, рисуем внутренние грани через GL_FRONT и аддитивный бленд
            if (hasAtmosphere && Config.getPreset() != Config.GraphicsPreset.ABSURD) {
                SkyShaderSupport.setInt(procShader, "LayerType", 2);
                SkyShaderSupport.setFloat(procShader, "LayerScale", 1.28f);
                bindPlanetAtlasOrProcedural(procShader, false, 0, 0, 0);
                SkyShaderSupport.setFloat(procShader, "PlanetAlpha", 0.90f * fadeAlpha);
                RenderSystem.enableBlend();
                RenderSystem.blendFuncSeparate(
                        GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE,
                        GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE
                );
                GL11.glCullFace(GL11.GL_FRONT);
                try {
                    cubeBuf.drawWithShader(poseStack, proj, procShader);
                } finally {
                    GL11.glCullFace(GL11.GL_BACK);
                }
            }

            VertexBuffer.unbind();
        } finally {
            SkyShaderSupport.setInt(procShader, "UseAtlas", 0);
            SkyShaderSupport.setInt(procShader, "BakeMode", 0);
            RenderSystem.setShaderTexture(0, 0);
            RenderSystem.setShaderTexture(1, 0);
            SkyShaderSupport.setFloat(procShader, "LayerScale", 1.0f);
            SkyShaderSupport.setFloat(procShader, "AtmosSoftness", 0.0f);
            SkyShaderSupport.setFloat(procShader, "SkyVeil", 0.0f);
            RenderSystem.defaultBlendFunc();
            RenderSystem.enableCull();
            GL11.glCullFace(GL11.GL_BACK);

            poseStack.popMatrix();
            RenderSystem.applyModelViewMatrix();
        }
    }

    private static void bindPlanetAtlasOrProcedural(ShaderInstance shader, boolean useAtlas, int tex0, int tex1, int tileSize) {
        if (useAtlas) {
            SkyShaderSupport.setInt(shader, "UseAtlas", 1);
            SkyShaderSupport.setFloat(shader, "AtlasTileSize", (float) tileSize);
            RenderSystem.setShaderTexture(0, tex0);
            RenderSystem.setShaderTexture(1, tex1);
        } else {
            SkyShaderSupport.setInt(shader, "UseAtlas", 0);
            RenderSystem.setShaderTexture(0, 0);
            RenderSystem.setShaderTexture(1, 0);
        }
    }

    // чистим буфер глубины без scissor test, иначе небесные тела режет по области экрана
    public static void forceClearDepthBuffer() {
        boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        if (scissor) {
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
        }
        RenderSystem.depthMask(true);
        GL11.glDepthMask(true);
        GL11.glClearDepth(1.0);
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
        if (scissor) {
            GL11.glEnable(GL11.GL_SCISSOR_TEST);
        }
    }

    public static VertexBuffer getOrBuildUnitCubeBuffer() {
        if (unitCubeBuffer == null) {
            unitCubeBuffer = SkyShaderSupport.uploadStaticBuffer(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION, bb -> {
                for (float[] v : CUBE_VERTICES) {
                    bb.addVertex(v[0], v[1], v[2]);
                }
            });
        }
        return unitCubeBuffer;
    }

    public static VertexBuffer getOrBuildRoundedSunBuffer() {
        if (unitRoundedSunBuffer == null) {
            unitRoundedSunBuffer = SkyShaderSupport.uploadStaticBuffer(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR, bb -> {
                for (float[][] quad : ROUNDED_SUN_QUADS) {
                    for (float[] v : quad) {
                        bb.addVertex(v[0], v[1], v[2]).setColor(255, 255, 255, 255);
                    }
                }
            });
        }
        return unitRoundedSunBuffer;
    }

    private static double wrapMod(double val, double period) {
        double r = val % period;
        return r < 0.0 ? r + period : r;
    }

    private static void renderGalacticNebula(
            Matrix4f domeModelView,
            Matrix4f projectionMatrix,
            float starBrightness,
            boolean inSpace,
            Config.GraphicsPreset preset
    ) {
        ShaderInstance nebulaShader = ClientShaderRegistry.getSpaceNebulaShader();
        VertexBuffer domeBuf = EarthSkyRenderer.getSkyDomeBuffer();
        if (nebulaShader == null || domeBuf == null) return;

        int octaves = switch (preset) {
            case MINIMAL -> 2;
            case MEDIUM -> 3;
            default -> 4;
        };
        float presetScale = switch (preset) {
            case MINIMAL -> 0.85f;
            case MEDIUM -> 0.96f;
            default -> 1.05f;
        };
        float rawIntensity = Mth.clamp(starBrightness * presetScale, 0.0f, 1.35f);
        if (rawIntensity <= 0.002f) return;

        double px = 0.0, py = 0.0, pz = 0.0;
        Minecraft mc = Minecraft.getInstance();
        if (inSpace) {
            Camera cam = mc.gameRenderer != null ? mc.gameRenderer.getMainCamera() : null;
            if (cam != null) {
                Vec3 pos = cam.getPosition();
                px = pos.x;
                py = pos.y;
                pz = pos.z;
            }
        } else if (mc.level != null) {
            OrbitManager.Planet host = OrbitManager.getPlanet(mc.level.dimension().location().toString());
            if (host != null) {
                px = OrbitManager.getRenderPlanetX(host.name);
                py = host.surfaceY;
                pz = OrbitManager.getRenderPlanetZ(host.name);

                Camera cam = mc.gameRenderer != null ? mc.gameRenderer.getMainCamera() : null;
                double camY = cam != null ? cam.getPosition().y : 64.0;
                double startVisualY = PlanetFrame.surfaceVisualStartY(host);
                double entryY = PlanetFrame.resolvedVisualEntryY(host);
                double altT = Mth.clamp(
                        (camY - startVisualY) / Math.max(100.0, entryY - startVisualY),
                        0.0, 1.0
                );
                float altSmooth = (float) (altT * altT * (3.0 - 2.0 * altT));
                boolean airless = "moon".equals(host.name) || "mercury".equals(host.name);
                float surfaceVis = "earth".equals(host.name) ? 0.105f : (airless ? 0.90f : 0.22f);
                rawIntensity *= Mth.lerp(altSmooth, surfaceVis, 1.0f);
            } else {
                rawIntensity *= 0.105f;
            }
        }
        float intensity = rawIntensity;
        if (intensity <= 0.002f) return;

        final double nebulaCellSize = 48_000.0;
        double cellX = Math.floor(px / nebulaCellSize);
        double cellY = Math.floor(py / nebulaCellSize);
        double cellZ = Math.floor(pz / nebulaCellSize);
        float fracX = (float) ((px - cellX * nebulaCellSize) / nebulaCellSize);
        float fracY = (float) ((py - cellY * nebulaCellSize) / nebulaCellSize);
        float fracZ = (float) ((pz - cellZ * nebulaCellSize) / nebulaCellSize);
        float nebSeed = (float) (((OrbitManager.getVisualSeed() * 0.137) % 100.0) + 17.3);

        if (SpaceSkyCache.renderCachedNebula(
                domeModelView, projectionMatrix,
                (float) cellX, (float) cellY, (float) cellZ,
                fracX, fracY, fracZ,
                nebSeed, intensity, octaves, nebulaShader
        )) {
            return;
        }

        SkyShaderSupport.drawAdditivePass(
                domeBuf,
                domeModelView,
                projectionMatrix,
                ClientShaderRegistry::getSpaceNebulaShader,
                true,
                shader -> {
                    SkyShaderSupport.setVec3(shader, "SectorCell", (float) cellX, (float) cellY, (float) cellZ);
                    SkyShaderSupport.setVec3(shader, "SectorFrac", fracX, fracY, fracZ);
                    SkyShaderSupport.setFloat(shader, "NebulaSeed", nebSeed);
                    SkyShaderSupport.setFloat(shader, "NebulaIntensity", intensity);
                    SkyShaderSupport.setInt(shader, "QualityOctaves", octaves);
                }
        );
    }

    private static VertexBuffer getOrBuildMeteorBuffer() {
        if (meteorBuffer == null) {
            meteorBuffer = SkyShaderSupport.uploadStaticBuffer(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR, bb -> {
                RandomSource rand = RandomSource.create(741852L);
                for (int i = 0; i < 8; i++) {
                    float phi = rand.nextFloat() * (float) (Math.PI * 2.0);
                    float cosTheta = (rand.nextFloat() * 2.0f - 1.0f) * 0.85f;
                    float periodSeconds = 95.0f + rand.nextFloat() * 65.0f;
                    float phaseOffset01 = rand.nextFloat();
                    float azim01 = rand.nextFloat();
                    float temp01 = rand.nextFloat();
                    float durSeed01 = 0.08f + rand.nextFloat() * 0.92f;
                    addSkyParticleQuad(bb, phi, cosTheta, periodSeconds, phaseOffset01, azim01, temp01, durSeed01);
                }
            });
        }
        return meteorBuffer;
    }

    private static void renderMeteors(Matrix4f starModelView, Matrix4f projectionMatrix, float starBrightness, double continuousTicks) {
        if (starBrightness <= 0.05f) return;
        SkyShaderSupport.drawAdditivePass(
                getOrBuildMeteorBuffer(),
                starModelView,
                projectionMatrix,
                ClientShaderRegistry::getSpaceMeteorsShader,
                true,
                shader -> {
                    SkyShaderSupport.setFloat(shader, "Time", (float) (continuousTicks / 20.0));
                    SkyShaderSupport.setFloat(shader, "MeteorAlpha", Mth.clamp(starBrightness, 0.0f, 1.0f));
                }
        );
    }

    private static VertexBuffer getOrBuildDustBuffer() {
        if (dustBuffer == null) {
            dustBuffer = SkyShaderSupport.uploadStaticBuffer(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR, bb -> {
                RandomSource rand = RandomSource.create(918273L);
                for (int i = 0; i < 256; i++) {
                    float px = rand.nextFloat() * 64.0f;
                    float py = rand.nextFloat() * 64.0f;
                    float pz = rand.nextFloat() * 64.0f;
                    float seed = rand.nextFloat();
                    float palettePick = rand.nextFloat();
                    float r, g, b;
                    if (palettePick < 0.40f) {
                        r = 0.72f; g = 0.88f; b = 1.00f;
                    } else if (palettePick < 0.80f) {
                        r = 0.90f; g = 0.94f; b = 0.99f;
                    } else {
                        r = 1.00f; g = 0.90f; b = 0.74f;
                    }
                    addSkyParticleQuad(bb, px, py, pz, r, g, b, seed);
                }
            });
        }
        return dustBuffer;
    }

    private static void addSkyParticleQuad(BufferBuilder bb, float x, float y, float z, float r, float g, float b, float a) {
        bb.addVertex(x, y, z).setUv(0.0f, 0.0f).setColor(r, g, b, a);
        bb.addVertex(x, y, z).setUv(1.0f, 0.0f).setColor(r, g, b, a);
        bb.addVertex(x, y, z).setUv(1.0f, 1.0f).setColor(r, g, b, a);
        bb.addVertex(x, y, z).setUv(0.0f, 1.0f).setColor(r, g, b, a);
    }

    public static void renderVanillaSunAndMoon(
            Matrix4f frustumMatrix,
            Matrix4f projectionMatrix,
            ClientLevel level,
            float partialTick,
            float alphaScale,
            boolean includeMoon
    ) {
        if (level == null || alphaScale <= 0.002f) return;
        float alpha = (1.0f - level.getRainLevel(partialTick)) * alphaScale;
        if (alpha <= 0.002f) return;

        ShaderInstance texShader = GameRenderer.getPositionTexShader();
        if (texShader == null) return;

        Matrix4f skyProj = resolveUnbobbedProjectionMatrix(projectionMatrix);
        Matrix4f savedSystemProj = new Matrix4f(RenderSystem.getProjectionMatrix());
        VertexSorting savedSorting = RenderSystem.getVertexSorting();
        RenderSystem.setProjectionMatrix(skyProj, VertexSorting.DISTANCE_TO_ORIGIN);

        Matrix4fStack poseStack = RenderSystem.getModelViewStack();
        poseStack.pushMatrix();
        try {
            poseStack.set(frustumMatrix);
            poseStack.rotateY((float) Math.toRadians(-90.0f));
            poseStack.rotateX((float) Math.toRadians(level.getTimeOfDay(partialTick) * 360.0f));
            RenderSystem.applyModelViewMatrix();

            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(
                    GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE,
                    GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO
            );
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.setShader(GameRenderer::getPositionTexShader);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, alpha);

            Tesselator tesselator = Tesselator.getInstance();

            float sunSize = 30.0f;
            RenderSystem.setShaderTexture(0, VANILLA_SUN_LOCATION);
            BufferBuilder sunBuilder = tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            sunBuilder.addVertex(-sunSize, 100.0f, -sunSize).setUv(0.0f, 0.0f);
            sunBuilder.addVertex( sunSize, 100.0f, -sunSize).setUv(1.0f, 0.0f);
            sunBuilder.addVertex( sunSize, 100.0f,  sunSize).setUv(1.0f, 1.0f);
            sunBuilder.addVertex(-sunSize, 100.0f,  sunSize).setUv(0.0f, 1.0f);
            BufferUploader.drawWithShader(sunBuilder.buildOrThrow());

            if (includeMoon) {
                float moonSize = 20.0f;
                RenderSystem.setShaderTexture(0, VANILLA_MOON_LOCATION);
                int phase = level.getMoonPhase();
                int uIdx = phase % 4;
                int vIdx = (phase / 4) % 2;
                float u0 = (float) uIdx / 4.0f;
                float v0 = (float) vIdx / 2.0f;
                float u1 = (float) (uIdx + 1) / 4.0f;
                float v1 = (float) (vIdx + 1) / 2.0f;
                BufferBuilder moonBuilder = tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
                moonBuilder.addVertex(-moonSize, -100.0f,  moonSize).setUv(u1, v1);
                moonBuilder.addVertex( moonSize, -100.0f,  moonSize).setUv(u0, v1);
                moonBuilder.addVertex( moonSize, -100.0f, -moonSize).setUv(u0, v0);
                moonBuilder.addVertex(-moonSize, -100.0f, -moonSize).setUv(u1, v0);
                BufferUploader.drawWithShader(moonBuilder.buildOrThrow());
            }
        } finally {
            RenderSystem.setShaderTexture(0, 0);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.defaultBlendFunc();
            RenderSystem.enableCull();
            poseStack.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(savedSystemProj, savedSorting != null ? savedSorting : VertexSorting.DISTANCE_TO_ORIGIN);
        }
    }

    private static void renderSpaceDust(Matrix4f frustumMatrix, Matrix4f projectionMatrix, double continuousTicks) {
        if (!Config.isHyperspaceEnabled() || rawDustSpeed < 600.0) return;
        Config.GraphicsPreset preset = Config.getPreset();
        if (preset == Config.GraphicsPreset.ABSURD || preset == Config.GraphicsPreset.POTATO) return;

        float dustAlpha = switch (preset) {
            case MINIMAL -> 0.70f;
            case MEDIUM -> 0.88f;
            default -> 1.0f;
        };

        SkyShaderSupport.drawAdditivePass(
                getOrBuildDustBuffer(),
                frustumMatrix,
                projectionMatrix,
                ClientShaderRegistry::getSpaceDustShader,
                true,
                shader -> {
                    SkyShaderSupport.setVec3(shader, "DustOrigin", (float) dustOriginX, (float) dustOriginY, (float) dustOriginZ);
                    SkyShaderSupport.setVec3(shader, "FlowDir", (float) rawDustMotion.x, (float) rawDustMotion.y, (float) rawDustMotion.z);
                    SkyShaderSupport.setFloat(shader, "Speed", (float) rawDustSpeed);
                    SkyShaderSupport.setFloat(shader, "DustAlpha", dustAlpha);
                    SkyShaderSupport.setFloat(shader, "Time", (float) (continuousTicks / 20.0));
                }
        );
    }

    public static void releaseBuffers() {
        unitCubeBuffer = closeBuffer(unitCubeBuffer);
        unitRoundedSunBuffer = closeBuffer(unitRoundedSunBuffer);
        dustBuffer = closeBuffer(dustBuffer);
        meteorBuffer = closeBuffer(meteorBuffer);
        RealStarCatalog.releaseBuffer();
        EarthSkyRenderer.releaseBuffers();
        SpaceSkyCache.release();
    }

    private static VertexBuffer closeBuffer(VertexBuffer buf) {
        if (buf != null) {
            buf.close();
        }
        return null;
    }
}
