package com.ad_astranautics.fixes.memory;

import com.ad_astranautics.core.util.SpaceUtil;
import com.ad_astranautics.core.world.SpaceDistanceManagerDuck;
import com.ad_astranautics.fixes.FixesMixinPlugin;
import com.ad_astranautics.fixes.freeterraforged.FreeTerraForgedMemoryCompat;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.lang.management.ManagementFactory;
import java.lang.management.MemoryUsage;
import java.util.HashMap;
import java.util.Map;

public final class MemoryCompatManager {

    // отключаем синхронный System.gc() по умолчанию, чтобы не ловить ~0.5с фриз на тик/кадр; кэши FTF и тикеты чистятся без STW-пауз
    private static final boolean SPACE_GC_ENABLED =
            Boolean.parseBoolean(System.getProperty("ad_astranautics.spaceGc", "false"));
    private static final int CHECK_INTERVAL_TICKS = 40;
    private static final int EMPTY_GRACE_TICKS = 40;
    private static final int SPACE_SETTLE_TICKS = 80;
    private static final long EMPTY_TILE_MAX_AGE_MS = 2_000L;
    private static final long ACTIVE_POOL_IDLE_MS = 10_000L;
    private static final long SPACE_ENTER_GC_COOLDOWN_MS = 30_000L;
    private static final long SPACE_PRESSURE_GC_COOLDOWN_MS = 45_000L;
    private static final long SPACE_PRESSURE_MIN_USED_BYTES = 2560L << 20;
    private static final long SPACE_PRESSURE_GROWTH_BYTES = 1024L << 20;
    private static final long SPACE_PRESSURE_SLACK_BYTES = 1024L << 20;

    private static final Map<ResourceKey<Level>, DimensionState> DIMENSION_STATES = new HashMap<>();
    private static long tickCounter;
    private static int spaceOnlyTicks;
    private static boolean hadOccupiedTerrain;
    private static volatile boolean pendingSpaceCompaction;
    private static volatile long lastSpaceGcMs;
    private static volatile long lastPostGcHeapUsedBytes;
    private static boolean registered;

    private MemoryCompatManager() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        NeoForge.EVENT_BUS.addListener(MemoryCompatManager::onServerTick);
        NeoForge.EVENT_BUS.addListener(MemoryCompatManager::onServerStopping);
    }

    private static void onServerTick(ServerTickEvent.Post event) {
        if ((++tickCounter % CHECK_INTERVAL_TICKS) != 0) {
            return;
        }
        MinecraftServer server = event.getServer();
        boolean ftfLoaded = FixesMixinPlugin.isModLoaded("freeterraforged");
        long nowMs = System.currentTimeMillis();
        boolean anyTerrainDimensionOccupied = false;
        boolean anySpaceOccupied = false;

        for (ServerLevel level : server.getAllLevels()) {
            if (SpaceUtil.isSpaceLevel(level)) {
                if (!level.players().isEmpty()) {
                    anySpaceOccupied = true;
                }
                continue;
            }
            DimensionState state = DIMENSION_STATES.computeIfAbsent(level.dimension(), ignored -> new DimensionState());
            if (!level.players().isEmpty()) {
                state.emptyTicks = 0;
                state.cleanedWhileEmpty = false;
                anyTerrainDimensionOccupied = true;
                continue;
            }
            state.emptyTicks += CHECK_INTERVAL_TICKS;
            if (state.emptyTicks < EMPTY_GRACE_TICKS) {
                continue;
            }
            boolean purgedTickets = false;
            if (!state.cleanedWhileEmpty) {
                if (level.getChunkSource().chunkMap.getDistanceManager() instanceof SpaceDistanceManagerDuck duck) {
                    duck.ad_astranautics$purgeStaleTickets();
                    purgedTickets = true;
                }
                state.cleanedWhileEmpty = true;
            }
            int removedTiles = 0;
            if (ftfLoaded) {
                removedTiles = FreeTerraForgedMemoryCompat.trimEmptyLevel(level, nowMs, EMPTY_TILE_MAX_AGE_MS);
            }
            if (purgedTickets || removedTiles > 0) {
                pendingSpaceCompaction = true;
            }
        }

        if (ftfLoaded) {
            FreeTerraForgedMemoryCompat.trimIdlePools(nowMs, ACTIVE_POOL_IDLE_MS, anyTerrainDimensionOccupied);
        }

        updateSpaceHeapTrim(anySpaceOccupied, anyTerrainDimensionOccupied, nowMs);
    }

    private static void updateSpaceHeapTrim(boolean anySpaceOccupied, boolean anyTerrainOccupied, long nowMs) {
        if (anyTerrainOccupied) {
            hadOccupiedTerrain = true;
            spaceOnlyTicks = 0;
            return;
        }
        if (!anySpaceOccupied) {
            spaceOnlyTicks = 0;
            return;
        }
        if (hadOccupiedTerrain) {
            pendingSpaceCompaction = true;
            hadOccupiedTerrain = false;
        }
        spaceOnlyTicks += CHECK_INTERVAL_TICKS;
        if (!SPACE_GC_ENABLED || spaceOnlyTicks < SPACE_SETTLE_TICKS) {
            return;
        }
        MemoryUsage heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
        String reason = evaluateSpaceTrimReason(
                pendingSpaceCompaction,
                nowMs,
                lastSpaceGcMs,
                heap.getUsed(),
                heap.getCommitted(),
                lastPostGcHeapUsedBytes
        );
        if (reason != null) {
            executeSpaceTrim("Server", reason, nowMs);
        }
    }

    public static void triggerClientSpaceTrim(String reason) {
        if (!SPACE_GC_ENABLED) {
            return;
        }
        long nowMs = System.currentTimeMillis();
        if (lastSpaceGcMs > 0L && (nowMs - lastSpaceGcMs) < SPACE_ENTER_GC_COOLDOWN_MS) {
            return;
        }
        executeSpaceTrim("Client", reason, nowMs);
    }

    private static void executeSpaceTrim(String origin, String reason, long nowMs) {
        System.gc();
        long postUsed = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed();
        lastSpaceGcMs = nowMs;
        lastPostGcHeapUsedBytes = Math.max(0L, postUsed);
        pendingSpaceCompaction = false;
    }

    public static String evaluateSpaceTrimReason(
            boolean enterPending,
            long nowMs,
            long lastGcMs,
            long heapUsedBytes,
            long heapCommittedBytes,
            long lastPostGcUsedBytes
    ) {
        long elapsedMs = lastGcMs > 0L ? (nowMs - lastGcMs) : Long.MAX_VALUE;
        if (enterPending && elapsedMs >= SPACE_ENTER_GC_COOLDOWN_MS) {
            return "SPACE_ENTER_SETTLE";
        }
        if (elapsedMs < SPACE_PRESSURE_GC_COOLDOWN_MS) {
            return null;
        }
        long growthLimit = lastPostGcUsedBytes > 0L
                ? Math.max(SPACE_PRESSURE_MIN_USED_BYTES, lastPostGcUsedBytes + SPACE_PRESSURE_GROWTH_BYTES)
                : SPACE_PRESSURE_MIN_USED_BYTES;
        if (heapUsedBytes >= growthLimit) {
            return "SPACE_IDLE_GROWTH";
        }
        if ((heapCommittedBytes - heapUsedBytes) >= SPACE_PRESSURE_SLACK_BYTES
                && heapUsedBytes >= (1536L << 20)) {
            return "SPACE_IDLE_COMMIT_SLACK";
        }
        return null;
    }

    private static void onServerStopping(ServerStoppingEvent event) {
        DIMENSION_STATES.clear();
        tickCounter = 0L;
        spaceOnlyTicks = 0;
        hadOccupiedTerrain = false;
        pendingSpaceCompaction = false;
        lastPostGcHeapUsedBytes = 0L;
        FreeTerraForgedMemoryCompat.clearTracking();
    }

    private static final class DimensionState {
        int emptyTicks;
        boolean cleanedWhileEmpty;
    }
}
