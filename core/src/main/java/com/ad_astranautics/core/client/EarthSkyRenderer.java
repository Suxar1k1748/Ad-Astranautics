package com.ad_astranautics.core.client;

import com.ad_astranautics.core.orbit.OrbitManager;
import com.ad_astranautics.core.orbit.PlanetFrame;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import com.ad_astranautics.core.config.Config;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;

public class EarthSkyRenderer {

    private static VertexBuffer skyDomeBuffer;
    public static float currentSunGaze = 0.0f;
    private static float diurnalSunGaze = 0.0f;
    private static long lastEarthGazeTimeMs = System.currentTimeMillis();

    public static void resetTransientState() {
        currentSunGaze = 0.0f;
        diurnalSunGaze = 0.0f;
        lastEarthGazeTimeMs = System.currentTimeMillis();
    }

    public static void renderSky(Matrix4f frustumMatrix, Matrix4f projectionMatrix, float partialTick, Camera camera, ClientLevel level) {
        double camY = camera.getPosition().y;

        OrbitManager.Planet earthPlanet = OrbitManager.getPlanet("earth");
        double startVisualY = PlanetFrame.surfaceVisualStartY(earthPlanet);
        double entryY = PlanetFrame.resolvedVisualEntryY(earthPlanet);
        double startY = Math.max(startVisualY, entryY - 2200.0);
        float altitudeFactor = (float) Mth.clamp((camY - startY) / Math.max(100.0, entryY - startY), 0.0, 1.0);
        double[] diurnalRange = PlanetFrame.diurnalFadeRange(earthPlanet);
        float diurnalFade = 1.0f - smoothstep(diurnalRange[0], diurnalRange[1], camY);

        // timeOfDay в майнкрафте: 0 рассвет, 0.25 полдень, 0.5 закат, 0.75 полночь
        float celestialAngle = level.getTimeOfDay(partialTick);
        float rainFactor = level.getRainLevel(partialTick);

        boolean vanillaSunMoon = Config.isVanillaSunMoonEnabled();

        // при ванильных солнце и луне эклиптику не наклоняем, чтобы свечение неба совпадало с диском
        float axialTiltDeg = vanillaSunMoon ? 0.0f : 28.0f;
        Vector3f sunDir = computeDiurnalSunDir(level, partialTick, axialTiltDeg);
        Vector3f moonDir = computeDiurnalMoonDir(level, partialTick, !vanillaSunMoon);

        float dayFactor = (float) Mth.clamp((sunDir.y() + 0.15f) / 0.35f, 0.0f, 1.0f);
        float nightFactor = 1.0f - dayFactor;

        // берем проекцию без тряски камеры от ходьбы, иначе небо прыгает
        Matrix4f skyProj = SpaceSkyRenderer.resolveUnbobbedProjectionMatrix(projectionMatrix);
        Matrix4f savedSystemProj = new Matrix4f(RenderSystem.getProjectionMatrix());
        VertexSorting savedSorting = RenderSystem.getVertexSorting();
        RenderSystem.setProjectionMatrix(skyProj, VertexSorting.DISTANCE_TO_ORIGIN);
        Matrix4fStack poseStack = RenderSystem.getModelViewStack();
        boolean pushedPose = false;
        try {
            RenderSystem.clearColor(0.0F, 0.0F, 0.0F, 1.0F);
            RenderSystem.clear(GL11.GL_COLOR_BUFFER_BIT, Minecraft.ON_OSX);

            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableDepthTest();
            RenderSystem.disableCull();
            RenderSystem.depthMask(false);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

            poseStack.pushMatrix();
            pushedPose = true;
            poseStack.set(frustumMatrix);
            RenderSystem.applyModelViewMatrix();

            if (skyDomeBuffer == null) {
                buildSkyDomeBuffer();
            }

            long nowMs = System.currentTimeMillis();
            float gazeDt = 0.0f;
            float rawDt = (nowMs - lastEarthGazeTimeMs) / 1000.0f;
            if (rawDt > 0.0005f) {
                gazeDt = Math.min(rawDt, 0.1f);
                lastEarthGazeTimeMs = nowMs;
            }
            if (vanillaSunMoon) {
                diurnalSunGaze = 0.0f;
            } else {
                Vector3f lookVec = camera.getLookVector();
                float lookSunDot = Mth.clamp(lookVec.x() * sunDir.x() + lookVec.y() * sunDir.y() + lookVec.z() * sunDir.z(), -1.0f, 1.0f);
                float skyLight = (float) level.getBrightness(LightLayer.SKY, camera.getBlockPosition()) / 15.0f;
                float sideGlow = Mth.clamp((lookSunDot - 0.14f) / 0.56f, 0.0f, 1.0f);
                float directGlow = Mth.clamp((lookSunDot - 0.45f) / 0.55f, 0.0f, 1.0f);
                float targetDiurnalGaze = (0.22f * sideGlow * sideGlow + 0.78f * (float) Math.pow(directGlow, 2.0))
                        * dayFactor * (1.0f - rainFactor) * skyLight * diurnalFade;
                diurnalSunGaze = SpaceSkyRenderer.smoothToward(diurnalSunGaze, targetDiurnalGaze, gazeDt, 5.5f, 3.2f);
            }

            PlanetFrame.FaceState hostState = PlanetFrame.getClientState(earthPlanet);
            Vector3f horizonUp = computeHorizonUp(earthPlanet, hostState, camY);

            ShaderInstance atmosShader = ClientShaderRegistry.getAtmosphereSkyShader();
            if (atmosShader != null) {
                RenderSystem.setShader(ClientShaderRegistry::getAtmosphereSkyShader);

                SkyShaderSupport.setMat4(atmosShader, "CustomModelViewMat", frustumMatrix);
                SkyShaderSupport.setMat4(atmosShader, "CustomProjMat", skyProj);
                SkyShaderSupport.setVec3(atmosShader, "SunDir", sunDir.x(), sunDir.y(), sunDir.z());
                SkyShaderSupport.setVec3(atmosShader, "HorizonUp", horizonUp.x(), horizonUp.y(), horizonUp.z());
                SkyShaderSupport.setFloat(atmosShader, "SunElevation", sunDir.y());
                SkyShaderSupport.setFloat(atmosShader, "AltitudeFactor", altitudeFactor);
                SkyShaderSupport.setFloat(atmosShader, "RainFactor", rainFactor);
                SkyShaderSupport.setFloat(atmosShader, "Time", (float) (((level.getGameTime() % 240000L) + partialTick) / 20.0));
                SkyShaderSupport.setFloat(atmosShader, "CelestialAngle", celestialAngle);
                SkyShaderSupport.setFloat(atmosShader, "SunGaze", diurnalSunGaze);

                skyDomeBuffer.bind();
                skyDomeBuffer.drawWithShader(poseStack, skyProj, atmosShader);
                VertexBuffer.unbind();
            }

            float starAlpha = Math.max(nightFactor * (1.0f - rainFactor), altitudeFactor);
            if (starAlpha > 0.01f && (Config.isStarsEnabled() || Config.isSpaceNebulaEnabled())) {
                renderRealStars(frustumMatrix, skyProj, earthPlanet, hostState, level, partialTick, starAlpha);
            }

            float worldVeil = Mth.clamp(Math.max(dayFactor, rainFactor * 0.95f) * (1.0f - altitudeFactor), 0.0f, 1.0f);
            SpaceSkyRenderer.renderPlanetInDimensionSky(
                    earthPlanet,
                    hostState,
                    camera,
                    frustumMatrix,
                    skyProj,
                    worldVeil,
                    (vx, vy, vz, out) -> sampleCustomSkyColor(vx, vy, vz, sunDir, horizonUp, altitudeFactor, rainFactor, diurnalSunGaze, out),
                    level,
                    partialTick
            );

            if (vanillaSunMoon) {
                currentSunGaze = 0.0f;
                SpaceSkyRenderer.renderVanillaSunAndMoon(frustumMatrix, skyProj, level, partialTick, 1.0f, true);
            } else {
                double altDist = PlanetFrame.surfaceVisualAltitudeOffset(earthPlanet, camY);
                float orbitalSunVis = PlanetFrame.celestialVisibilityForAltitude("sun", earthPlanet, altDist);
                currentSunGaze = Mth.clamp(Math.max(diurnalSunGaze, SpaceSkyRenderer.getSpaceYellowSunGaze() * orbitalSunVis), 0.0f, 1.0f);

                // renderPlanetInDimensionSky мог поменять блендинг и глубину, сбрасываем стейт перед 3D светилами
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                RenderSystem.disableDepthTest();
                RenderSystem.disableCull();
                RenderSystem.depthMask(false);

                if (diurnalFade > 0.002f && (sunDir.y() > -0.25f || altitudeFactor > 0.2f)) {
                    render3DSun(poseStack, frustumMatrix, sunDir, level, partialTick, diurnalFade);
                }

                if (diurnalFade > 0.002f && (moonDir.y() > -0.25f || altitudeFactor > 0.2f)) {
                    render3DMoon(poseStack, frustumMatrix, moonDir, sunDir, horizonUp, level, partialTick, dayFactor, altitudeFactor, rainFactor, diurnalSunGaze, diurnalFade, null);
                }
            }
        } finally {
            if (pushedPose) {
                poseStack.popMatrix();
                RenderSystem.applyModelViewMatrix();
            }
            SkyShaderSupport.restoreStandardSkyState();
            RenderSystem.setProjectionMatrix(savedSystemProj, savedSorting != null ? savedSorting : VertexSorting.DISTANCE_TO_ORIGIN);
        }
    }

    public static void renderCustomSunAndMoonOverVanillaSky(
            Matrix4f frustumMatrix,
            Matrix4f projectionMatrix,
            float partialTick,
            Camera camera,
            ClientLevel level
    ) {
        if (level == null || camera == null) return;
        float rainFactor = level.getRainLevel(partialTick);
        float fadeAlpha = Math.max(0.0f, 1.0f - rainFactor * 0.9f);
        if (fadeAlpha <= 0.002f) return;

        Vector3f sunDir = computeDiurnalSunDir(level, partialTick, 0.0f);
        Vector3f moonDir = new Vector3f(-sunDir.x(), -sunDir.y(), -sunDir.z()).normalize();
        float dayFactor = (float) Mth.clamp((sunDir.y() + 0.15f) / 0.35f, 0.0f, 1.0f);

        Vec3 vanillaSky = level.getSkyColor(camera.getPosition(), partialTick);
        Vector3f vanillaSkyRgb = new Vector3f((float) vanillaSky.x, (float) vanillaSky.y, (float) vanillaSky.z);
        Vector3f horizonUp = new Vector3f(0.0f, 1.0f, 0.0f);

        Matrix4f skyProj = SpaceSkyRenderer.resolveUnbobbedProjectionMatrix(projectionMatrix);
        Matrix4f savedSystemProj = new Matrix4f(RenderSystem.getProjectionMatrix());
        VertexSorting savedSorting = RenderSystem.getVertexSorting();
        RenderSystem.setProjectionMatrix(skyProj, VertexSorting.DISTANCE_TO_ORIGIN);
        Matrix4fStack poseStack = RenderSystem.getModelViewStack();
        poseStack.pushMatrix();
        try {
            poseStack.set(frustumMatrix);
            RenderSystem.applyModelViewMatrix();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableDepthTest();
            RenderSystem.disableCull();
            RenderSystem.depthMask(false);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

            if (sunDir.y() > -0.25f) {
                render3DSun(poseStack, frustumMatrix, sunDir, level, partialTick, fadeAlpha);
            }
            if (moonDir.y() > -0.25f) {
                render3DMoon(poseStack, frustumMatrix, moonDir, sunDir, horizonUp, level, partialTick, dayFactor, 0.0f, rainFactor, 0.0f, fadeAlpha, vanillaSkyRgb);
            }
        } finally {
            poseStack.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            GL11.glCullFace(GL11.GL_BACK);
            RenderSystem.enableDepthTest();
            RenderSystem.disableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setProjectionMatrix(savedSystemProj, savedSorting != null ? savedSorting : VertexSorting.DISTANCE_TO_ORIGIN);
        }
    }

    public static Vector3f computeDiurnalSunDir(ClientLevel level, float partialTick, float axialTiltDeg) {
        if (level == null) return new Vector3f(0.0f, 1.0f, 0.0f);
        float sunAngleRad = level.getTimeOfDay(partialTick) * 2.0f * (float) Math.PI;
        Vector3f sunDir = new Vector3f(-(float) Math.sin(sunAngleRad), (float) Math.cos(sunAngleRad), 0.0f);
        if (Math.abs(axialTiltDeg) > 1e-4f) {
            sunDir.rotateX((float) Math.toRadians(axialTiltDeg));
        }
        return sunDir.normalize();
    }

    public static Vector3f computeDiurnalMoonDir(ClientLevel level, float partialTick) {
        boolean tilted = Config.isCustomSkyEnabled() && !Config.isVanillaSunMoonEnabled();
        return computeDiurnalMoonDir(level, partialTick, tilted);
    }

    private static Vector3f computeDiurnalMoonDir(ClientLevel level, float partialTick, boolean tilted) {
        Vector3f sunDir = computeDiurnalSunDir(level, partialTick, tilted ? 28.0f : 0.0f);
        Vector3f moonDir = new Vector3f(-sunDir.x(), -sunDir.y(), -sunDir.z());
        if (tilted) {
            moonDir.rotateX((float) Math.toRadians(5.14));
        }
        return moonDir.normalize();
    }

    private static void renderRealStars(
            Matrix4f frustumMatrix,
            Matrix4f projectionMatrix,
            OrbitManager.Planet hostPlanet,
            PlanetFrame.FaceState hostState,
            ClientLevel level,
            float partialTick,
            float starAlpha
    ) {
        PlanetFrame.CubeFace activeFace = hostState != null ? hostState.face() : PlanetFrame.CubeFace.TOP;
        Quaterniond frameInvD = PlanetFrame.renderFrameRotation(hostPlanet, activeFace).invert(new Quaterniond());
        Quaternionf frameInvF = new Quaternionf((float) frameInvD.x, (float) frameInvD.y, (float) frameInvD.z, (float) frameInvD.w);
        Matrix4f starModelView = new Matrix4f(frustumMatrix).rotate(frameInvF);
        double continuousTicks = (double) (level.getGameTime() % 240000L) + partialTick;
        SpaceSkyRenderer.renderRealStarField(starModelView, projectionMatrix, starAlpha, continuousTicks, false);
    }

    private static float smoothstep(double edge0, double edge1, double x) {
        if (edge1 <= edge0) return x >= edge1 ? 1.0f : 0.0f;
        float t = (float) Mth.clamp((x - edge0) / (edge1 - edge0), 0.0, 1.0);
        return t * t * (3.0f - 2.0f * t);
    }

    // с высотой плавно гнем вектор верха горизонта от +Y к нормали текущей грани куба
    private static Vector3f computeHorizonUp(OrbitManager.Planet planet, PlanetFrame.FaceState hostState, double camY) {
        double startVisualY = PlanetFrame.surfaceVisualStartY(planet);
        if (planet == null || camY <= startVisualY) {
            return new Vector3f(0.0f, 1.0f, 0.0f);
        }
        float tiltBlend = smoothstep(
                startVisualY,
                startVisualY + 550.0,
                camY
        );
        if (tiltBlend <= 0.0001f) {
            return new Vector3f(0.0f, 1.0f, 0.0f);
        }
        PlanetFrame.CubeFace activeFace = hostState != null ? hostState.face() : PlanetFrame.CubeFace.TOP;
        Quaterniond cubeRot = PlanetFrame.cubeOrientationInPlanetDim(planet, activeFace);
        Vector3d faceNormal = cubeRot.transform(new Vector3d(activeFace.normalX, activeFace.normalY, activeFace.normalZ));
        if (faceNormal.lengthSquared() < 1e-8) {
            return new Vector3f(0.0f, 1.0f, 0.0f);
        }
        faceNormal.normalize();
        double ux = Mth.lerp(tiltBlend, 0.0, faceNormal.x);
        double uy = Mth.lerp(tiltBlend, 1.0, faceNormal.y);
        double uz = Mth.lerp(tiltBlend, 0.0, faceNormal.z);
        double len = Math.sqrt(ux * ux + uy * uy + uz * uz);
        if (len < 1e-6) {
            return new Vector3f(0.0f, 1.0f, 0.0f);
        }
        return new Vector3f((float) (ux / len), (float) (uy / len), (float) (uz / len));
    }

    // cpu-копия atmosphere_sky.fsh, чтобы далекие планеты растворялись ровно в цвете неба
    public static void sampleCustomSkyColor(
            float vx, float vy, float vz,
            Vector3f sunDir,
            Vector3f horizonUp,
            float altitudeFactor,
            float rainFactor,
            float sunGaze,
            Vector3f outRgb
    ) {
        float vLen = Mth.sqrt(vx * vx + vy * vy + vz * vz);
        if (vLen < 1e-6f) {
            outRgb.set(0.0f, 0.0f, 0.0f);
            return;
        }
        float nx = vx / vLen;
        float ny = vy / vLen;
        float nz = vz / vLen;

        float hx = 0.0f, hy = 1.0f, hz = 0.0f;
        if (horizonUp != null) {
            float hLen = Mth.sqrt(horizonUp.x() * horizonUp.x() + horizonUp.y() * horizonUp.y() + horizonUp.z() * horizonUp.z());
            if (hLen > 1e-5f) {
                hx = horizonUp.x() / hLen;
                hy = horizonUp.y() / hLen;
                hz = horizonUp.z() / hLen;
            }
        }
        float h = nx * hx + ny * hy + nz * hz;
        float alt = Mth.clamp(altitudeFactor, 0.0f, 1.0f);

        float sy = sunDir.y();
        float dayFactor = smoothstep(-0.25, 0.15, sy);
        float s1 = (float) Mth.clamp((sy - 0.35f) / (-0.05f - 0.35f), 0.0f, 1.0f);
        s1 = s1 * s1 * (3.0f - 2.0f * s1);
        float s2 = smoothstep(-0.30, 0.05, sy);
        float sunsetFactor = s1 * s2;

        float verticalT = smoothstep(-0.65, 0.72, h);
        float horizonWidth = Mth.lerp(alt, 7.0f, 2.8f);
        float horizonHaze = (float) Math.exp(-h * h * horizonWidth) * Mth.lerp(alt, 0.95f, 0.25f);

        float dr = Mth.lerp(horizonHaze, Mth.lerp(verticalT, 0.22f, 0.10f), 0.50f);
        float dg = Mth.lerp(horizonHaze, Mth.lerp(verticalT, 0.42f, 0.44f), 0.82f);
        float db = Mth.lerp(horizonHaze, Mth.lerp(verticalT, 0.58f, 0.76f), 0.96f);

        float sunDot = Math.max(0.0f, nx * sunDir.x() + ny * sunDir.y() + nz * sunDir.z());
        float solarGlow = (float) Math.pow(sunDot, 4.0) * 0.18f * (1.0f - altitudeFactor * 0.7f);
        dr += 0.98f * solarGlow;
        dg += 0.92f * solarGlow;
        db += 0.75f * solarGlow;

        if (sunGaze > 0.01f && dayFactor > 0.05f) {
            float gazeHalo = (float) Math.pow(sunDot, 5.0) * sunGaze * 0.12f;
            float ambientVeil = sunGaze * 0.04f;
            float hFactor = (gazeHalo + ambientVeil) * dayFactor * (1.0f - rainFactor * 0.85f);
            dr += 1.0f * hFactor;
            dg += 0.96f * hFactor;
            db += 0.88f * hFactor;
        }

        float tx = nx - hx * h;
        float ty = ny - hy * h;
        float tz = nz - hz * h;
        float tLen = Mth.sqrt(tx * tx + ty * ty + tz * tz);
        float hvx, hvy, hvz;
        if (tLen > 0.0005f) {
            hvx = tx / tLen;
            hvy = ty / tLen;
            hvz = tz / tLen;
        } else {
            float fx = Math.abs(hx) > 0.9f ? 0.0f : 1.0f;
            float fy = Math.abs(hx) > 0.9f ? 1.0f : 0.0f;
            float fz = 0.0f;
            float cx = hy * fz - hz * fy;
            float cy = hz * fx - hx * fz;
            float cz = hx * fy - hy * fx;
            float cLen = Math.max(1e-6f, Mth.sqrt(cx * cx + cy * cy + cz * cz));
            hvx = cx / cLen;
            hvy = cy / cLen;
            hvz = cz / cLen;
        }

        float sh = sunDir.x() * hx + sunDir.y() * hy + sunDir.z() * hz;
        float sxp = sunDir.x() - hx * sh;
        float syp = sunDir.y() - hy * sh;
        float szp = sunDir.z() - hz * sh;
        float sLen = Mth.sqrt(sxp * sxp + syp * syp + szp * szp);
        float hsx = sLen > 0.0005f ? sxp / sLen : hvx;
        float hsy = sLen > 0.0005f ? syp / sLen : hvy;
        float hsz = sLen > 0.0005f ? szp / sLen : hvz;

        float sunsetAzimuth = Math.max(0.0f, hvx * hsx + hvy * hsy + hvz * hsz);
        float azPow2 = sunsetAzimuth * sunsetAzimuth;
        float azPow15 = (float) Math.pow(sunsetAzimuth, 1.5);
        float scR = Mth.lerp(azPow2, 1.00f, 1.00f);
        float scG = Mth.lerp(azPow2, 0.38f, 0.82f);
        float scB = Mth.lerp(azPow2, 0.12f, 0.35f);
        float sunsetFade = (float) Math.exp(-h * h * Mth.lerp(alt, 9.0f, 4.5f));
        float sgR = Mth.lerp(azPow15, 0.28f, scR) * sunsetFade * sunsetFactor;
        float sgG = Mth.lerp(azPow15, 0.18f, scG) * sunsetFade * sunsetFactor;
        float sgB = Mth.lerp(azPow15, 0.42f, scB) * sunsetFade * sunsetFactor;

        float lr = Mth.lerp(sunsetFactor, dr, dr * 0.4f + sgR * 1.5f);
        float lg = Mth.lerp(sunsetFactor, dg, dg * 0.4f + sgG * 1.5f);
        float lb = Mth.lerp(sunsetFactor, db, db * 0.4f + sgB * 1.5f);

        float nightVerticalT = smoothstep(-0.55, 0.70, h);
        float nightHorizon = (float) Math.exp(-h * h * 6.0) * Mth.lerp(alt, 0.90f, 0.25f);
        float nr = Mth.lerp(nightHorizon, Mth.lerp(nightVerticalT, 0.002f, 0.003f), 0.008f);
        float ng = Mth.lerp(nightHorizon, Mth.lerp(nightVerticalT, 0.004f, 0.006f), 0.016f);
        float nb = Mth.lerp(nightHorizon, Mth.lerp(nightVerticalT, 0.010f, 0.015f), 0.035f);

        float er = Mth.lerp(dayFactor, nr, lr);
        float eg = Mth.lerp(dayFactor, ng, lg);
        float eb = Mth.lerp(dayFactor, nb, lb);

        if (rainFactor > 0.0f) {
            float rainScale = 0.2f + 0.8f * dayFactor;
            er = Mth.lerp(rainFactor * 0.85f, er, 0.22f * rainScale);
            eg = Mth.lerp(rainFactor * 0.85f, eg, 0.25f * rainScale);
            eb = Mth.lerp(rainFactor * 0.85f, eb, 0.30f * rainScale);
        }

        float spaceBlend = smoothstep(0.0, 0.92, alt);
        outRgb.set(
                Mth.clamp(Mth.lerp(spaceBlend, er, 0.0005f), 0.0f, 1.0f),
                Mth.clamp(Mth.lerp(spaceBlend, eg, 0.0010f), 0.0f, 1.0f),
                Mth.clamp(Mth.lerp(spaceBlend, eb, 0.0020f), 0.0f, 1.0f)
        );
    }

    private static void render3DSun(Matrix4fStack poseStack, Matrix4f frustumMatrix, Vector3f sunDir, ClientLevel level, float partialTick, float fadeAlpha) {
        if (fadeAlpha <= 0.002f) return;
        float sunDist = 95.0f;
        float sx = sunDir.x() * sunDist;
        float sy = sunDir.y() * sunDist;
        float sz = sunDir.z() * sunDist;

        float sunRadius = 2.45f;

        poseStack.pushMatrix();
        poseStack.set(frustumMatrix);
        poseStack.translate(sx, sy, sz);

        float sunRot = (float) (((level.getGameTime() % 24000L) + partialTick) / 30.0);
        poseStack.rotateZ((float) Math.toRadians(32.0));
        poseStack.rotateX((float) Math.toRadians(22.0));
        poseStack.rotateY((float) Math.toRadians(sunRot));

        RenderSystem.applyModelViewMatrix();

        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO, GL11.GL_ONE);
        RenderSystem.depthMask(false);

        float[] scales = { 0.92f, 1.05f, 1.15f, 1.25f, 1.40f, 1.58f };
        int[][] colors = {
            {255, 248, 225, 255},
            {255, 205, 120, 150},
            {255, 150,  40,  90},
            {255,  90,  10,  55},
            {255,  50,   0,  30},
            {255,  25,   0,  15}
        };

        float sunElev = sunDir.y();
        if (sunElev < 0.25f && sunElev > -0.2f) {
            float sunsetT = 1.0f - (sunElev + 0.2f) / 0.45f;
            for (int i = 0; i < colors.length; i++) {
                colors[i][1] = (int) Mth.lerp(sunsetT, colors[i][1], colors[i][1] * 0.55f);
                colors[i][2] = (int) Mth.lerp(sunsetT, colors[i][2], colors[i][2] * 0.20f);
            }
        }

        VertexBuffer sunBuf = SpaceSkyRenderer.getOrBuildRoundedSunBuffer();
        SkyShaderSupport.drawLayeredRoundedSun(
                poseStack, RenderSystem.getProjectionMatrix(), sunBuf,
                sunRadius, scales.length - 2, 2, scales, colors, fadeAlpha
        );

        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.defaultBlendFunc();
        poseStack.popMatrix();
        RenderSystem.applyModelViewMatrix();
    }

    private static void render3DMoon(
            Matrix4fStack poseStack,
            Matrix4f frustumMatrix,
            Vector3f moonDir,
            Vector3f sunDir,
            Vector3f horizonUp,
            ClientLevel level,
            float partialTick,
            float dayFactor,
            float altitudeFactor,
            float rainFactor,
            float diurnalSunGaze,
            float fadeAlpha,
            Vector3f backdropOverride
    ) {
        if (fadeAlpha <= 0.002f) return;
        float moonDist = 95.0f;
        float mx = moonDir.x() * moonDist;
        float my = moonDir.y() * moonDist;
        float mz = moonDir.z() * moonDist;

        float moonRadius = 1.8f;

        ShaderInstance procShader = ClientShaderRegistry.getProceduralPlanetShader();
        if (procShader == null) return;
        VertexBuffer cubeBuf = SpaceSkyRenderer.getOrBuildUnitCubeBuffer();
        if (cubeBuf == null) return;

        poseStack.pushMatrix();
        poseStack.set(frustumMatrix);
        poseStack.translate(mx, my, mz);

        poseStack.rotateZ((float) Math.toRadians(8.0));
        poseStack.rotateX((float) Math.toRadians(15.0));
        poseStack.scale(moonRadius, moonRadius, moonRadius);

        RenderSystem.applyModelViewMatrix();

        RenderSystem.setShader(ClientShaderRegistry::getProceduralPlanetShader);

        float seedVal = OrbitManager.getVisualSeed() / 1000.0f;
        float timeVal = (float) (((level.getGameTime() % 240000L) + partialTick) / 20.0);

        SkyShaderSupport.setFloat(procShader, "Seed", seedVal);
        SkyShaderSupport.setInt(procShader, "PlanetType", 1);
        SkyShaderSupport.setFloat(procShader, "Time", timeVal);
        SkyShaderSupport.setInt(procShader, "Octaves", Config.getPlanetQuality());
        SkyShaderSupport.setInt(procShader, "CloudOctaves", 1);
        SkyShaderSupport.setInt(procShader, "LayerType", 0);
        SkyShaderSupport.setFloat(procShader, "LayerScale", 1.0f);
        SkyShaderSupport.setInt(procShader, "UseAtlas", 0);
        SkyShaderSupport.setInt(procShader, "BakeMode", 0);

        Vector3f lightVec = new Vector3f(sunDir.x() - moonDir.x(), sunDir.y() - moonDir.y(), sunDir.z() - moonDir.z());
        lightVec.normalize();

        // обратный поворот к rotateZ +8 и rotateX +15 идет в обратном порядке, сначала Z потом X
        lightVec.rotateZ(-(float) Math.toRadians(8.0));
        lightVec.rotateX(-(float) Math.toRadians(15.0));

        SkyShaderSupport.setVec3(procShader, "LightDir", lightVec.x(), lightVec.y(), lightVec.z());

        // днем подмешиваем цвет неба на теневую сторону луны, чтобы серп не был черной дырой
        float moonSkyVeil = dayFactor * (1.0f - altitudeFactor) * 0.35f;
        Vector3f moonBg = new Vector3f();
        if (moonSkyVeil > 0.001f) {
            if (backdropOverride != null) {
                moonBg.set(backdropOverride);
            } else {
                sampleCustomSkyColor(moonDir.x(), moonDir.y(), moonDir.z(), sunDir, horizonUp, altitudeFactor, rainFactor, diurnalSunGaze, moonBg);
            }
        }

        float moonOpacity = Mth.lerp(dayFactor * (1.0f - altitudeFactor), 0.90f, 0.52f) * fadeAlpha;
        SkyShaderSupport.setFloat(procShader, "AtmosSoftness", 0.0f);
        SkyShaderSupport.setVec3(procShader, "SkyBackdropColor", moonBg.x(), moonBg.y(), moonBg.z());
        SkyShaderSupport.setFloat(procShader, "SkyVeil", moonSkyVeil);
        SkyShaderSupport.setFloat(procShader, "PlanetAlpha", moonOpacity);

        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        RenderSystem.enableCull();
        GL11.glCullFace(GL11.GL_BACK);
        RenderSystem.depthMask(false);

        cubeBuf.bind();
        cubeBuf.drawWithShader(poseStack, RenderSystem.getProjectionMatrix(), procShader);
        VertexBuffer.unbind();

        SkyShaderSupport.setFloat(procShader, "SkyVeil", 0.0f);
        RenderSystem.defaultBlendFunc();
        poseStack.popMatrix();
        RenderSystem.applyModelViewMatrix();
    }

    private static void buildSkyDomeBuffer() {
        if (skyDomeBuffer != null) {
            skyDomeBuffer.close();
        }
        skyDomeBuffer = new VertexBuffer(VertexBuffer.Usage.STATIC);

        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder builder = tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);

        int rings = 32;
        int sectors = 48;
        float radius = 100.0f;

        for (int r = 0; r < rings; r++) {
            float phi1 = -((float) Math.PI / 2.0f) + (float) r * ((float) Math.PI / (float) rings);
            float phi2 = -((float) Math.PI / 2.0f) + (float) (r + 1) * ((float) Math.PI / (float) rings);

            float y1 = radius * (float) Math.sin(phi1);
            float r1 = radius * (float) Math.cos(phi1);
            float y2 = radius * (float) Math.sin(phi2);
            float r2 = radius * (float) Math.cos(phi2);

            for (int s = 0; s < sectors; s++) {
                float theta1 = (float) s * (2.0f * (float) Math.PI / (float) sectors);
                float theta2 = (float) (s + 1) * (2.0f * (float) Math.PI / (float) sectors);

                float x11 = r1 * (float) Math.cos(theta1);
                float z11 = r1 * (float) Math.sin(theta1);
                float x12 = r1 * (float) Math.cos(theta2);
                float z12 = r1 * (float) Math.sin(theta2);

                float x21 = r2 * (float) Math.cos(theta1);
                float z21 = r2 * (float) Math.sin(theta1);
                float x22 = r2 * (float) Math.cos(theta2);
                float z22 = r2 * (float) Math.sin(theta2);

                builder.addVertex(x11, y1, z11);
                builder.addVertex(x12, y1, z12);
                builder.addVertex(x22, y2, z22);
                builder.addVertex(x21, y2, z21);
            }
        }

        MeshData meshData = builder.buildOrThrow();
        skyDomeBuffer.bind();
        skyDomeBuffer.upload(meshData);
        VertexBuffer.unbind();
    }

    public static VertexBuffer getSkyDomeBuffer() {
        if (skyDomeBuffer == null) {
            buildSkyDomeBuffer();
        }
        return skyDomeBuffer;
    }

    public static void releaseBuffers() {
        if (skyDomeBuffer != null) {
            skyDomeBuffer.close();
            skyDomeBuffer = null;
        }
    }
}
