package com.ad_astranautics.core.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

public final class SpaceSkyCache {

    public static final int SURF_TILE_SIZE = 256;
    private static final int SURF_ATLAS_W = SURF_TILE_SIZE * 3;
    private static final int SURF_ATLAS_H = SURF_TILE_SIZE * 2;

    private static final int NEBULA_TILE_SIZE = 640;
    private static final float NEBULA_COMPOSITE_RADIUS = 50.0f;
    private static final float NEBULA_CELL_REFRESH_DIST_SQ = 0.002f * 0.002f;
    private static final float NEBULA_CELL_SNAP_DIST_SQ = 0.025f * 0.025f;

    private static int cloudTileSizeForQuality(int quality) {
        if (quality <= 0) return 0;
        if (quality <= 2) return 128;
        if (quality <= 5) return 256;
        if (quality <= 8) return 384;
        return 512;
    }

    private static float cloudRefreshStepForQuality(int quality) {
        if (quality <= 2) return 0.25f;
        if (quality <= 5) return 0.14f;
        if (quality <= 8) return 0.08f;
        return 0.05f;
    }

    private static final Matrix4f IDENTITY_MAT4 = new Matrix4f().identity();

    // базисы граней должны совпадать с cubeFaceFrame в procedural_planet.fsh в порядке +X -X +Y -Y +Z -Z
    private static final Vector3f[] PLANET_FACE_N = {
            new Vector3f(1, 0, 0), new Vector3f(-1, 0, 0),
            new Vector3f(0, 1, 0), new Vector3f(0, -1, 0),
            new Vector3f(0, 0, 1), new Vector3f(0, 0, -1)
    };
    private static final Vector3f[] PLANET_FACE_U = {
            new Vector3f(0, 0, -1), new Vector3f(0, 0, 1),
            new Vector3f(1, 0, 0), new Vector3f(1, 0, 0),
            new Vector3f(1, 0, 0), new Vector3f(-1, 0, 0)
    };
    private static final Vector3f[] PLANET_FACE_V = {
            new Vector3f(0, 1, 0), new Vector3f(0, 1, 0),
            new Vector3f(0, 0, 1), new Vector3f(0, 0, -1),
            new Vector3f(0, 1, 0), new Vector3f(0, 1, 0)
    };

    private static final Vector3f[] NEBULA_FWD = {
            new Vector3f(1, 0, 0), new Vector3f(-1, 0, 0),
            new Vector3f(0, 1, 0), new Vector3f(0, -1, 0),
            new Vector3f(0, 0, 1), new Vector3f(0, 0, -1)
    };
    private static final Vector3f[] NEBULA_UP = {
            new Vector3f(0, 1, 0), new Vector3f(0, 1, 0),
            new Vector3f(0, 0, 1), new Vector3f(0, 0, -1),
            new Vector3f(0, 1, 0), new Vector3f(0, 1, 0)
    };

    private static boolean cacheDisabled = false;
    private static int sharedBakeFbo = 0;

    private static VertexBuffer[] planetBakeQuads = null;
    private static Matrix4f[] planetBakeModelViews = null;

    private static VertexBuffer[] nebulaBakeQuads = null;
    private static VertexBuffer[] nebulaCompositeQuads = null;
    private static Matrix4f[] nebulaFaceViewMats = null;
    private static Matrix4f nebulaBakeProjMat = null;

    private static int[] nebulaTex = null;
    private static boolean nebulaInitialized = false;
    private static int nebulaDirtyMask = 0;
    private static int nebulaNextFace = 0;
    private static int lastNebulaOctaves = -1;
    private static float lastNebulaSeed = Float.NaN;
    private static float bakeNebulaCellX, bakeNebulaCellY, bakeNebulaCellZ;
    private static float bakeNebulaFracX, bakeNebulaFracY, bakeNebulaFracZ;

    private static final Map<String, PlanetAtlas> PLANET_ATLASES = new HashMap<>();

    private static boolean irisChecked = false;
    private static Method irisGetInstanceMethod = null;
    private static Method irisIsShaderPackInUseMethod = null;

    public static final class PlanetAtlas {
        public int surf0Tex;
        public int surf1Tex;
        public int cloudTex;
        public boolean surfValid;
        public boolean cloudValid;

        int planetType = -1;
        float seed = Float.NaN;
        int octaves = -1;
        int cloudOctaves = -1;
        public int cloudTileSize = 0;

        float cloudSnapTime = Float.NaN;
        float cloudTargetTime = Float.NaN;
        int cloudDirtyMask = 0;
        int cloudNextFace = 0;

        public boolean hasCloudsReady() {
            return cloudValid && cloudTex > 0 && cloudTileSize > 0;
        }

        void releaseTextures() {
            deleteTexture(surf0Tex);
            deleteTexture(surf1Tex);
            deleteTexture(cloudTex);
            surf0Tex = 0;
            surf1Tex = 0;
            cloudTex = 0;
            surfValid = false;
            cloudValid = false;
            cloudTileSize = 0;
        }
    }

    private SpaceSkyCache() {
    }

    public static int getCachedAtlasCount() {
        return PLANET_ATLASES.size();
    }

    public static int getCachedCloudAtlasCount() {
        int count = 0;
        for (PlanetAtlas atlas : PLANET_ATLASES.values()) {
            if (atlas != null && atlas.hasCloudsReady()) {
                count++;
            }
        }
        return count;
    }

    public static boolean isNebulaInitialized() {
        return nebulaInitialized;
    }

    public static boolean isIrisShaderPackActive() {
        if (!irisChecked) {
            irisChecked = true;
            try {
                Class<?> apiCls = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                irisGetInstanceMethod = apiCls.getMethod("getInstance");
                irisIsShaderPackInUseMethod = apiCls.getMethod("isShaderPackInUse");
            } catch (ClassNotFoundException | NoSuchMethodException ignored) {
                irisGetInstanceMethod = null;
                irisIsShaderPackInUseMethod = null;
            }
        }
        if (irisGetInstanceMethod == null || irisIsShaderPackInUseMethod == null) {
            return false;
        }
        try {
            Object instance = irisGetInstanceMethod.invoke(null);
            return instance != null && Boolean.TRUE.equals(irisIsShaderPackInUseMethod.invoke(instance));
        } catch (ReflectiveOperationException ignored) {
            return false;
        }
    }

    public static boolean renderCachedNebula(
            Matrix4f domeModelView,
            Matrix4f projectionMatrix,
            float cellX, float cellY, float cellZ,
            float fracX, float fracY, float fracZ,
            float seed,
            float intensity,
            int octaves,
            ShaderInstance nebulaShader
    ) {
        if (cacheDisabled || nebulaShader == null || isIrisShaderPackActive()) {
            return false;
        }
        ShaderInstance posTex = GameRenderer.getPositionTexShader();
        if (posTex == null) {
            return false;
        }
        if (!ensureNebulaResources()) {
            return false;
        }

        boolean coldOrConfigChanged = !nebulaInitialized
                || octaves != lastNebulaOctaves
                || Float.compare(seed, lastNebulaSeed) != 0;

        float dx = (cellX - bakeNebulaCellX) + (fracX - bakeNebulaFracX);
        float dy = (cellY - bakeNebulaCellY) + (fracY - bakeNebulaFracY);
        float dz = (cellZ - bakeNebulaCellZ) + (fracZ - bakeNebulaFracZ);
        float distSq = dx * dx + dy * dy + dz * dz;

        if (coldOrConfigChanged || distSq > NEBULA_CELL_SNAP_DIST_SQ) {
            bakeNebulaCellX = cellX;
            bakeNebulaCellY = cellY;
            bakeNebulaCellZ = cellZ;
            bakeNebulaFracX = fracX;
            bakeNebulaFracY = fracY;
            bakeNebulaFracZ = fracZ;
            lastNebulaOctaves = octaves;
            lastNebulaSeed = seed;
            nebulaDirtyMask = 0x3F;
            nebulaInitialized = true;
            bakeNebulaFaces(true, seed, octaves, nebulaShader);
        } else if (distSq > NEBULA_CELL_REFRESH_DIST_SQ && nebulaDirtyMask == 0) {
            bakeNebulaCellX = cellX;
            bakeNebulaCellY = cellY;
            bakeNebulaCellZ = cellZ;
            bakeNebulaFracX = fracX;
            bakeNebulaFracY = fracY;
            bakeNebulaFracZ = fracZ;
            nebulaDirtyMask = 0x3F;
            bakeNebulaFaces(false, seed, octaves, nebulaShader);
        } else if (nebulaDirtyMask != 0) {
            bakeNebulaFaces(false, seed, octaves, nebulaShader);
        }

        if (cacheDisabled) {
            return false;
        }

        Matrix4fStack poseStack = RenderSystem.getModelViewStack();
        poseStack.pushMatrix();
        poseStack.set(domeModelView);
        RenderSystem.applyModelViewMatrix();

        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderColor(intensity, intensity, intensity, 1.0f);
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE,
                GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE
        );
        RenderSystem.depthMask(false);
        RenderSystem.disableDepthTest();
        RenderSystem.disableCull();

        try {
            for (int f = 0; f < 6; f++) {
                RenderSystem.setShaderTexture(0, nebulaTex[f]);
                nebulaCompositeQuads[f].bind();
                nebulaCompositeQuads[f].drawWithShader(poseStack, projectionMatrix, posTex);
            }
            VertexBuffer.unbind();
        } finally {
            RenderSystem.setShaderTexture(0, 0);
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            RenderSystem.defaultBlendFunc();
            RenderSystem.enableCull();
            poseStack.popMatrix();
            RenderSystem.applyModelViewMatrix();
        }
        return true;
    }

    public static PlanetAtlas preparePlanetAtlas(
            String planetName,
            int planetType,
            float seed,
            int octaves,
            int cloudOctaves,
            boolean cloudsActive,
            float timeSeconds,
            ShaderInstance procShader
    ) {
        if (cacheDisabled || procShader == null || isIrisShaderPackActive()) {
            return null;
        }
        if (procShader.safeGetUniform("UseAtlas") == null
                || procShader.safeGetUniform("BakeMode") == null
                || procShader.safeGetUniform("AtlasTileSize") == null) {
            return null;
        }
        if (!ensurePlanetGeometryAndFbo()) {
            return null;
        }

        PlanetAtlas entry = PLANET_ATLASES.get(planetName);
        if (entry == null) {
            entry = new PlanetAtlas();
            entry.surf0Tex = createRgbaTexture(SURF_ATLAS_W, SURF_ATLAS_H, GL11.GL_NEAREST);
            entry.surf1Tex = createRgbaTexture(SURF_ATLAS_W, SURF_ATLAS_H, GL11.GL_NEAREST);
            entry.cloudNextFace = Math.floorMod(planetName.hashCode(), 6);
            PLANET_ATLASES.put(planetName, entry);
        }

        boolean needSurfBake = !entry.surfValid
                || entry.planetType != planetType
                || Float.compare(entry.seed, seed) != 0
                || entry.octaves != octaves;

        boolean needFullCloudBake = false;
        boolean needIncrementalCloud = false;
        int targetCloudTileSize = cloudsActive ? cloudTileSizeForQuality(cloudOctaves) : 0;
        if (cloudsActive && targetCloudTileSize > 0) {
            if (entry.cloudTex != 0 && entry.cloudTileSize != targetCloudTileSize) {
                deleteTexture(entry.cloudTex);
                entry.cloudTex = 0;
                entry.cloudValid = false;
                entry.cloudTileSize = 0;
            }
            if (entry.cloudTex == 0) {
                entry.cloudTex = createRgbaTexture(targetCloudTileSize * 3, targetCloudTileSize * 2, GL11.GL_NEAREST);
                entry.cloudTileSize = targetCloudTileSize;
            }
            float refreshStep = cloudRefreshStepForQuality(cloudOctaves);
            if (!entry.cloudValid
                    || needSurfBake
                    || entry.cloudOctaves != cloudOctaves) {
                needFullCloudBake = true;
            } else if (entry.cloudDirtyMask != 0) {
                needIncrementalCloud = true;
            } else if (Float.isNaN(entry.cloudSnapTime)
                    || Math.abs(timeSeconds - entry.cloudSnapTime) >= refreshStep) {
                entry.cloudTargetTime = timeSeconds;
                entry.cloudDirtyMask = 0x3F;
                needIncrementalCloud = true;
            }
        } else if (entry.cloudTex != 0) {
            deleteTexture(entry.cloudTex);
            entry.cloudTex = 0;
            entry.cloudValid = false;
            entry.cloudTileSize = 0;
            entry.cloudDirtyMask = 0;
        }

        if (!needSurfBake && !needFullCloudBake && !needIncrementalCloud) {
            return entry;
        }

        FboBackup prev = captureFboAndGlState();
        try {
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, sharedBakeFbo);
            if (prev.scissorEnabled) {
                GlStateManager._disableScissorTest();
            }
            RenderSystem.disableBlend();
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.setShaderTexture(0, 0);
            RenderSystem.setShaderTexture(1, 0);

            setUniformsForPlanetBake(procShader, seed, planetType, octaves, cloudOctaves);

            if (needSurfBake) {
                long t0 = System.nanoTime();
                bakeAllPlanetFacesToAtlas(entry.surf0Tex, 0, 1, SURF_ATLAS_W, SURF_ATLAS_H, SURF_TILE_SIZE, 0.0f, procShader);
                bakeAllPlanetFacesToAtlas(entry.surf1Tex, 0, 2, SURF_ATLAS_W, SURF_ATLAS_H, SURF_TILE_SIZE, 0.0f, procShader);
                long ms = (System.nanoTime() - t0) / 1_000_000L;
                if (ms > 100L) {
                    org.slf4j.LoggerFactory.getLogger("AdAstranautics/Perf")
                            .info("Initial surface atlas bake for '{}' took {} ms", planetName, ms);
                }
                if (!cacheDisabled) {
                    entry.surfValid = true;
                    entry.planetType = planetType;
                    entry.seed = seed;
                    entry.octaves = octaves;
                }
            }

            if (needFullCloudBake && !cacheDisabled) {
                // печём грани облаков по одной за кадр, чтобы не фризить первый кадр в космосе
                float phaseOffset = Math.floorMod(planetName.hashCode(), 6) * 0.008f;
                entry.cloudOctaves = cloudOctaves;
                entry.cloudTargetTime = timeSeconds;
                entry.cloudSnapTime = timeSeconds - phaseOffset;
                entry.cloudDirtyMask = 0x3F;
                entry.cloudValid = false;
                needIncrementalCloud = true;
            }
            if (needIncrementalCloud && !cacheDisabled) {
                int face = pickNextDirtyFace(entry.cloudDirtyMask, entry.cloudNextFace);
                if (face >= 0) {
                    bakeSinglePlanetFaceToAtlas(
                            entry.cloudTex, face, 1, 3, targetCloudTileSize, entry.cloudTargetTime, procShader, false
                    );
                    entry.cloudDirtyMask &= ~(1 << face);
                    entry.cloudNextFace = (face + 1) % 6;
                    if (entry.cloudDirtyMask == 0) {
                        entry.cloudValid = true;
                        entry.cloudSnapTime = entry.cloudTargetTime;
                    }
                }
            }

            VertexBuffer.unbind();
        } finally {
            setUniformInt(procShader, "BakeMode", 0);
            setUniformInt(procShader, "UseAtlas", 0);
            restoreFboAndGlState(prev);
        }

        return entry.surfValid && !cacheDisabled ? entry : null;
    }

    public static void release() {
        if (!RenderSystem.isOnRenderThread()) {
            RenderSystem.recordRenderCall(SpaceSkyCache::release);
            return;
        }

        if (nebulaTex != null) {
            for (int i = 0; i < nebulaTex.length; i++) {
                deleteTexture(nebulaTex[i]);
                nebulaTex[i] = 0;
            }
            nebulaTex = null;
        }
        nebulaInitialized = false;
        nebulaDirtyMask = 0;
        lastNebulaOctaves = -1;
        lastNebulaSeed = Float.NaN;

        for (PlanetAtlas atlas : PLANET_ATLASES.values()) {
            atlas.releaseTextures();
        }
        PLANET_ATLASES.clear();

        closeBufferArray(planetBakeQuads);
        planetBakeQuads = null;
        planetBakeModelViews = null;

        closeBufferArray(nebulaBakeQuads);
        nebulaBakeQuads = null;
        closeBufferArray(nebulaCompositeQuads);
        nebulaCompositeQuads = null;
        nebulaFaceViewMats = null;
        nebulaBakeProjMat = null;

        if (sharedBakeFbo != 0) {
            GL30.glDeleteFramebuffers(sharedBakeFbo);
            sharedBakeFbo = 0;
        }
        cacheDisabled = false;
    }

    private static boolean ensureSharedFbo() {
        if (sharedBakeFbo == 0) {
            sharedBakeFbo = GL30.glGenFramebuffers();
            if (sharedBakeFbo == 0) {
                cacheDisabled = true;
                return false;
            }
        }
        return true;
    }

    private static boolean ensurePlanetGeometryAndFbo() {
        if (!ensureSharedFbo()) {
            return false;
        }
        if (planetBakeQuads == null) {
            planetBakeQuads = new VertexBuffer[6];
            planetBakeModelViews = new Matrix4f[6];
            for (int f = 0; f < 6; f++) {
                Vector3f n = PLANET_FACE_N[f];
                Vector3f u = PLANET_FACE_U[f];
                Vector3f v = PLANET_FACE_V[f];
                planetBakeQuads[f] = buildStaticBuffer(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION, bb -> {
                    addPos(bb, n, u, v, -1.0f, -1.0f);
                    addPos(bb, n, u, v,  1.0f, -1.0f);
                    addPos(bb, n, u, v,  1.0f,  1.0f);
                    addPos(bb, n, u, v, -1.0f,  1.0f);
                });
                // матрица укладывает позицию на грани куба сразу в NDC от -1 до 1
                planetBakeModelViews[f] = new Matrix4f()
                        .zero()
                        .setRow(0, new Vector4f(u.x, u.y, u.z, 0.0f))
                        .setRow(1, new Vector4f(v.x, v.y, v.z, 0.0f))
                        .setRow(2, new Vector4f(n.x, n.y, n.z, -1.0f))
                        .setRow(3, new Vector4f(0.0f, 0.0f, 0.0f, 1.0f));
            }
        }
        return true;
    }

    private static boolean ensureNebulaResources() {
        if (!ensureSharedFbo()) {
            return false;
        }
        if (nebulaTex == null) {
            nebulaTex = new int[6];
            for (int f = 0; f < 6; f++) {
                nebulaTex[f] = createRgbaTexture(NEBULA_TILE_SIZE, NEBULA_TILE_SIZE, GL11.GL_LINEAR);
            }
        }
        if (nebulaBakeQuads == null) {
            nebulaBakeQuads = new VertexBuffer[6];
            nebulaCompositeQuads = new VertexBuffer[6];
            nebulaFaceViewMats = new Matrix4f[6];

            float halfExtent = (float) NEBULA_TILE_SIZE / (float) (NEBULA_TILE_SIZE - 1);
            float near = 0.1f;
            float far = 10.0f;
            nebulaBakeProjMat = new Matrix4f().frustum(
                    -near * halfExtent, near * halfExtent,
                    -near * halfExtent, near * halfExtent,
                    near, far
            );

            float uvPad = 0.5f / (float) NEBULA_TILE_SIZE;
            float uvMin = uvPad;
            float uvMax = 1.0f - uvPad;

            for (int f = 0; f < 6; f++) {
                Vector3f fwd = NEBULA_FWD[f];
                Vector3f up = NEBULA_UP[f];
                Vector3f right = new Vector3f(fwd).cross(up);
                nebulaFaceViewMats[f] = new Matrix4f().lookAt(
                        0.0f, 0.0f, 0.0f,
                        fwd.x, fwd.y, fwd.z,
                        up.x, up.y, up.z
                );

                // запекаем квад чуть шире halfExtent, иначе на углах граней остаются щели в крайних текселях
                float bakeSpan = halfExtent + 0.08f;
                nebulaBakeQuads[f] = buildStaticBuffer(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION, bb -> {
                    addPos(bb, fwd, right, up, -bakeSpan, -bakeSpan);
                    addPos(bb, fwd, right, up,  bakeSpan, -bakeSpan);
                    addPos(bb, fwd, right, up,  bakeSpan,  bakeSpan);
                    addPos(bb, fwd, right, up, -bakeSpan,  bakeSpan);
                });

                nebulaCompositeQuads[f] = buildStaticBuffer(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX, bb -> {
                    addPosTex(bb, fwd, right, up, -1.0f, -1.0f, NEBULA_COMPOSITE_RADIUS, uvMin, uvMin);
                    addPosTex(bb, fwd, right, up,  1.0f, -1.0f, NEBULA_COMPOSITE_RADIUS, uvMax, uvMin);
                    addPosTex(bb, fwd, right, up,  1.0f,  1.0f, NEBULA_COMPOSITE_RADIUS, uvMax, uvMax);
                    addPosTex(bb, fwd, right, up, -1.0f,  1.0f, NEBULA_COMPOSITE_RADIUS, uvMin, uvMax);
                });
            }
        }
        return true;
    }

    private static void bakeNebulaFaces(boolean bakeAll, float seed, int octaves, ShaderInstance nebulaShader) {
        FboBackup prev = captureFboAndGlState();
        try {
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, sharedBakeFbo);
            if (prev.scissorEnabled) {
                GlStateManager._disableScissorTest();
            }
            GlStateManager._viewport(0, 0, NEBULA_TILE_SIZE, NEBULA_TILE_SIZE);
            RenderSystem.disableBlend();
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.setShaderTexture(0, 0);
            RenderSystem.setShaderTexture(1, 0);

            SkyShaderSupport.setMat4(nebulaShader, "CustomProjMat", nebulaBakeProjMat);
            SkyShaderSupport.setVec3(nebulaShader, "SectorCell", bakeNebulaCellX, bakeNebulaCellY, bakeNebulaCellZ);
            SkyShaderSupport.setVec3(nebulaShader, "SectorFrac", bakeNebulaFracX, bakeNebulaFracY, bakeNebulaFracZ);
            SkyShaderSupport.setFloat(nebulaShader, "NebulaSeed", seed);
            SkyShaderSupport.setFloat(nebulaShader, "NebulaIntensity", 1.0f);
            SkyShaderSupport.setInt(nebulaShader, "QualityOctaves", octaves);

            if (bakeAll) {
                long t0 = System.nanoTime();
                for (int f = 0; f < 6; f++) {
                    if (!bakeSingleNebulaFace(f, nebulaShader)) {
                        break;
                    }
                }
                long ms = (System.nanoTime() - t0) / 1_000_000L;
                if (ms > 100L) {
                    org.slf4j.LoggerFactory.getLogger("AdAstranautics/Perf")
                            .info("Initial nebula cubemap bake took {} ms", ms);
                }
                nebulaDirtyMask = 0;
            } else {
                int face = pickNextDirtyFace(nebulaDirtyMask, nebulaNextFace);
                if (face >= 0 && bakeSingleNebulaFace(face, nebulaShader)) {
                    nebulaDirtyMask &= ~(1 << face);
                    nebulaNextFace = (face + 1) % 6;
                }
            }

            VertexBuffer.unbind();
        } finally {
            restoreFboAndGlState(prev);
        }
    }

    private static boolean bakeSingleNebulaFace(int face, ShaderInstance nebulaShader) {
        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, nebulaTex[face], 0);
        if (GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
            cacheDisabled = true;
            return false;
        }
        RenderSystem.clearColor(0.0f, 0.0f, 0.0f, 0.0f);
        RenderSystem.clear(GL11.GL_COLOR_BUFFER_BIT, Minecraft.ON_OSX);
        if (nebulaShader.safeGetUniform("CustomModelViewMat") != null) {
            nebulaShader.safeGetUniform("CustomModelViewMat").set(nebulaFaceViewMats[face]);
        }
        nebulaBakeQuads[face].bind();
        nebulaBakeQuads[face].drawWithShader(nebulaFaceViewMats[face], nebulaBakeProjMat, nebulaShader);
        return true;
    }

    private static void bakeAllPlanetFacesToAtlas(
            int texId,
            int layerType,
            int bakeMode,
            int atlasW,
            int atlasH,
            int tileSize,
            float timeSeconds,
            ShaderInstance procShader
    ) {
        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, texId, 0);
        if (GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
            cacheDisabled = true;
            return;
        }
        GlStateManager._viewport(0, 0, atlasW, atlasH);
        RenderSystem.clearColor(0.0f, 0.0f, 0.0f, 0.0f);
        RenderSystem.clear(GL11.GL_COLOR_BUFFER_BIT, Minecraft.ON_OSX);

        setUniformInt(procShader, "LayerType", layerType);
        setUniformInt(procShader, "BakeMode", bakeMode);
        setUniformInt(procShader, "UseAtlas", 0);
        if (procShader.safeGetUniform("Time") != null) {
            procShader.safeGetUniform("Time").set(timeSeconds);
        }

        for (int f = 0; f < 6; f++) {
            int col = f % 3;
            int row = f / 3;
            GlStateManager._viewport(col * tileSize, row * tileSize, tileSize, tileSize);
            planetBakeQuads[f].bind();
            planetBakeQuads[f].drawWithShader(planetBakeModelViews[f], IDENTITY_MAT4, procShader);
        }
    }

    private static void bakeSinglePlanetFaceToAtlas(
            int texId,
            int face,
            int layerType,
            int bakeMode,
            int tileSize,
            float timeSeconds,
            ShaderInstance procShader,
            boolean alreadyAttached
    ) {
        if (!alreadyAttached) {
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, texId, 0);
            if (GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
                cacheDisabled = true;
                return;
            }
        }
        setUniformInt(procShader, "LayerType", layerType);
        setUniformInt(procShader, "BakeMode", bakeMode);
        setUniformInt(procShader, "UseAtlas", 0);
        if (procShader.safeGetUniform("Time") != null) {
            procShader.safeGetUniform("Time").set(timeSeconds);
        }

        int col = face % 3;
        int row = face / 3;
        GlStateManager._viewport(col * tileSize, row * tileSize, tileSize, tileSize);
        planetBakeQuads[face].bind();
        planetBakeQuads[face].drawWithShader(planetBakeModelViews[face], IDENTITY_MAT4, procShader);
    }

    private static void setUniformsForPlanetBake(
            ShaderInstance procShader,
            float seed,
            int planetType,
            int octaves,
            int cloudOctaves
    ) {
        SkyShaderSupport.setFloat(procShader, "Seed", seed);
        setUniformInt(procShader, "PlanetType", planetType);
        setUniformInt(procShader, "Octaves", octaves);
        setUniformInt(procShader, "CloudOctaves", cloudOctaves);
        SkyShaderSupport.setFloat(procShader, "LayerScale", 1.0f);
        SkyShaderSupport.setFloat(procShader, "PlanetAlpha", 1.0f);
        SkyShaderSupport.setFloat(procShader, "AtmosSoftness", 0.0f);
        SkyShaderSupport.setFloat(procShader, "SkyVeil", 0.0f);
    }

    private static void setUniformInt(ShaderInstance shader, String name, int value) {
        SkyShaderSupport.setInt(shader, name, value);
    }

    private static int pickNextDirtyFace(int dirtyMask, int startFace) {
        for (int i = 0; i < 6; i++) {
            int f = (startFace + i) % 6;
            if ((dirtyMask & (1 << f)) != 0) {
                return f;
            }
        }
        return -1;
    }

    private static int createRgbaTexture(int width, int height, int filter) {
        int tex = GlStateManager._genTexture();
        RenderSystem.bindTexture(tex);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, filter);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, filter);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_BASE_LEVEL, 0);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 0);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, width, height, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
        RenderSystem.bindTexture(0);
        return tex;
    }

    private static void deleteTexture(int texId) {
        if (texId != 0) {
            GlStateManager._deleteTexture(texId);
        }
    }

    private static void closeBufferArray(VertexBuffer[] buffers) {
        if (buffers == null) return;
        for (int i = 0; i < buffers.length; i++) {
            if (buffers[i] != null) {
                buffers[i].close();
                buffers[i] = null;
            }
        }
    }

    private static VertexBuffer buildStaticBuffer(VertexFormat.Mode mode, VertexFormat format, Consumer<BufferBuilder> fill) {
        VertexBuffer vb = new VertexBuffer(VertexBuffer.Usage.STATIC);
        BufferBuilder bb = Tesselator.getInstance().begin(mode, format);
        fill.accept(bb);
        vb.bind();
        vb.upload(bb.buildOrThrow());
        VertexBuffer.unbind();
        return vb;
    }

    private static void addPos(BufferBuilder bb, Vector3f origin, Vector3f axisA, Vector3f axisB, float a, float b) {
        bb.addVertex(
                origin.x + axisA.x * a + axisB.x * b,
                origin.y + axisA.y * a + axisB.y * b,
                origin.z + axisA.z * a + axisB.z * b
        );
    }

    private static void addPosTex(
            BufferBuilder bb, Vector3f origin, Vector3f axisA, Vector3f axisB,
            float a, float b, float radius, float u, float v
    ) {
        bb.addVertex(
                (origin.x + axisA.x * a + axisB.x * b) * radius,
                (origin.y + axisA.y * a + axisB.y * b) * radius,
                (origin.z + axisA.z * a + axisB.z * b) * radius
        ).setUv(u, v);
    }

    private record FboBackup(
            int drawFbo, int readFbo, int vpX, int vpY, int vpW, int vpH,
            boolean scissorEnabled, boolean blendEnabled, boolean depthTestEnabled, boolean depthMask, boolean cullEnabled
    ) {
    }

    private static FboBackup captureFboAndGlState() {
        int drawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int readFbo = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int[] vp = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, vp);
        boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean depthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        return new FboBackup(drawFbo, readFbo, vp[0], vp[1], vp[2], vp[3], scissor, blend, depthTest, depthMask, cull);
    }

    private static void restoreFboAndGlState(FboBackup prev) {
        if (prev.drawFbo == prev.readFbo) {
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, prev.drawFbo);
        } else {
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, prev.drawFbo);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, prev.readFbo);
        }
        GlStateManager._viewport(prev.vpX, prev.vpY, prev.vpW, prev.vpH);
        if (prev.scissorEnabled) {
            GlStateManager._enableScissorTest();
        }
        if (prev.blendEnabled) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
        if (prev.depthTestEnabled) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
        RenderSystem.depthMask(prev.depthMask);
        if (prev.cullEnabled) RenderSystem.enableCull(); else RenderSystem.disableCull();
        RenderSystem.setShaderTexture(0, 0);
        RenderSystem.setShaderTexture(1, 0);
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        GL11.glCullFace(GL11.GL_BACK);
    }
}
