package com.ad_astranautics.fixes.sodium;

import com.ad_astranautics.core.util.SpaceUtil;
import com.ad_astranautics.fixes.CompatReflection;
import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.api.sublevel.ClientSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;

public final class SodiumCompatHelper {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final double HIGH_SPEED_GRAPH_MOVE_SQ = 2.25;
    private static final float GRAPH_ROTATION_BYPASS_DEG = 3.0f;
    private static final long HIGH_SPEED_GRAPH_INTERVAL_NS = 33_000_000L;

    private static final double GFNI_MODERATE_MOVE_SQ = 0.25;
    private static final double GFNI_HIGH_SPEED_MOVE_SQ = 4.0;
    private static final long GFNI_THROTTLE_INTERVAL_NS = 120_000_000L;
    private static final long GFNI_HIGH_SPEED_INTERVAL_NS = 500_000_000L;

    private static volatile boolean initialized = false;
    private static volatile boolean available = false;

    private static Field renderSectionManagerField;
    private static MethodHandle getTotalSectionsHandle;
    private static MethodHandle needsUpdateHandle;

    private static java.lang.ref.WeakReference<ClientLevel> activeLevelRef = new java.lang.ref.WeakReference<>(null);
    private static java.lang.ref.WeakReference<Object> activeWorldRendererRef = new java.lang.ref.WeakReference<>(null);
    private static boolean hasPrevCamera = false;
    private static double prevCamX;
    private static double prevCamY;
    private static double prevCamZ;
    private static float prevCamYaw;
    private static float prevCamPitch;

    private static double currentMoveSq = 0.0;
    private static float currentRotDeltaDeg = 0.0f;
    private static boolean inCameraDirtyCheck = false;
    private static int lastKnownTotalSections = -1;
    private static long lastGraphRebuildNs = 0L;
    private static long lastGfniNs = 0L;

    private SodiumCompatHelper() {}

    public static boolean hasNoSubLevels(ClientLevel level) {
        if (level == null) return true;
        ClientSubLevelContainer container = SubLevelContainer.getContainer(level);
        return container == null || container.getAllSubLevels().isEmpty();
    }

    public static boolean shouldCancelDrawChunkLayer(Object worldRenderer, ClientLevel level) {
        if (worldRenderer != null) {
            activeWorldRendererRef = new java.lang.ref.WeakReference<>(worldRenderer);
        }
        if (level == null || !SpaceUtil.isSpaceLevel(level) || !hasNoSubLevels(level)) {
            return false;
        }
        Object rsm = getRenderSectionManager(worldRenderer);
        if (rsm == null) return false;
        return safeGetTotalSections(rsm) == 0;
    }

    public static int getActiveTotalSections() {
        Object wr = activeWorldRendererRef.get();
        if (wr == null) {
            return -1;
        }
        Object rsm = getRenderSectionManager(wr);
        return safeGetTotalSections(rsm);
    }

    public static void beginSetupCameraCheck(Camera camera, ClientLevel level, Object worldRenderer) {
        if (worldRenderer != null) {
            activeWorldRendererRef = new java.lang.ref.WeakReference<>(worldRenderer);
        }
        if (camera == null || level == null) {
            inCameraDirtyCheck = false;
            return;
        }
        if (activeLevelRef.get() != level) {
            activeLevelRef = new java.lang.ref.WeakReference<>(level);
            hasPrevCamera = false;
            lastKnownTotalSections = -1;
            lastGraphRebuildNs = 0L;
            lastGfniNs = 0L;
        }

        Vec3 pos = camera.getPosition();
        float yaw = camera.getYRot();
        float pitch = camera.getXRot();

        if (!hasPrevCamera) {
            currentMoveSq = 0.0;
            currentRotDeltaDeg = 0.0f;
            hasPrevCamera = true;
        } else {
            double dx = pos.x - prevCamX;
            double dy = pos.y - prevCamY;
            double dz = pos.z - prevCamZ;
            currentMoveSq = dx * dx + dy * dy + dz * dz;
            currentRotDeltaDeg = Math.abs(Mth.wrapDegrees(yaw - prevCamYaw)) + Math.abs(pitch - prevCamPitch);
        }

        prevCamX = pos.x;
        prevCamY = pos.y;
        prevCamZ = pos.z;
        prevCamYaw = yaw;
        prevCamPitch = pitch;
        inCameraDirtyCheck = true;
    }

    public static void endSetupCameraCheck() {
        inCameraDirtyCheck = false;
    }

    public static void endSetupTerrain() {
        inCameraDirtyCheck = false;
        currentMoveSq = 0.0;
        currentRotDeltaDeg = 0.0f;
    }

    public static boolean shouldSkipMarkGraphDirty(Object rsm) {
        if (!inCameraDirtyCheck || rsm == null) {
            return false;
        }
        ensureInitialized();
        if (!available) return false;

        ClientLevel activeLevel = activeLevelRef.get();
        int totalSections = safeGetTotalSections(rsm);
        if (activeLevel != null && SpaceUtil.isSpaceLevel(activeLevel) && totalSections == 0) {
            if (lastKnownTotalSections == 0 && !safeNeedsUpdate(rsm)) {
                return true;
            }
            lastKnownTotalSections = 0;
            return false;
        }

        lastKnownTotalSections = totalSections;
        long now = System.nanoTime();
        if (totalSections > 0
                && currentMoveSq > HIGH_SPEED_GRAPH_MOVE_SQ
                && currentRotDeltaDeg < GRAPH_ROTATION_BYPASS_DEG
                && (now - lastGraphRebuildNs) < HIGH_SPEED_GRAPH_INTERVAL_NS) {
            return true;
        }

        lastGraphRebuildNs = now;
        return false;
    }

    public static boolean shouldSkipGFNI(Object rsm) {
        if (rsm == null) return false;
        ensureInitialized();
        if (!available) return false;

        int totalSections = safeGetTotalSections(rsm);
        if (totalSections == 0) {
            return true;
        }

        long now = System.nanoTime();
        if (currentMoveSq > GFNI_HIGH_SPEED_MOVE_SQ && (now - lastGfniNs) < GFNI_HIGH_SPEED_INTERVAL_NS) {
            return true;
        }
        if (currentMoveSq > GFNI_MODERATE_MOVE_SQ && (now - lastGfniNs) < GFNI_THROTTLE_INTERVAL_NS) {
            return true;
        }

        lastGfniNs = now;
        return false;
    }

    private static Object getRenderSectionManager(Object worldRenderer) {
        ensureInitialized();
        if (!available || worldRenderer == null) return null;
        try {
            return renderSectionManagerField.get(worldRenderer);
        } catch (IllegalAccessException e) {
            return null;
        }
    }

    private static int safeGetTotalSections(Object rsm) {
        ensureInitialized();
        if (!available || rsm == null) return -1;
        try {
            return (int) getTotalSectionsHandle.invoke(rsm);
        } catch (Throwable t) {
            return -1;
        }
    }

    private static boolean safeNeedsUpdate(Object rsm) {
        ensureInitialized();
        if (!available || rsm == null) return true;
        try {
            return (boolean) needsUpdateHandle.invoke(rsm);
        } catch (Throwable t) {
            return true;
        }
    }

    private static void ensureInitialized() {
        if (initialized) return;
        synchronized (SodiumCompatHelper.class) {
            if (initialized) return;
            try {
                Class<?> rendererCls = Class.forName("net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer");
                Class<?> rsmCls = Class.forName("net.caffeinemc.mods.sodium.client.render.chunk.RenderSectionManager");
                renderSectionManagerField = CompatReflection.findField(rendererCls, "renderSectionManager", rsmCls);
                if (renderSectionManagerField == null) {
                    throw new NoSuchFieldException("renderSectionManager");
                }

                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                getTotalSectionsHandle = lookup.findVirtual(rsmCls, "getTotalSections", MethodType.methodType(int.class));
                needsUpdateHandle = lookup.findVirtual(rsmCls, "needsUpdate", MethodType.methodType(boolean.class));
                available = true;
            } catch (ReflectiveOperationException | LinkageError e) {
                LOGGER.debug("[AdAstranautics] Sodium compat helper inactive: {}", e.toString());
                available = false;
            } finally {
                initialized = true;
            }
        }
    }
}
