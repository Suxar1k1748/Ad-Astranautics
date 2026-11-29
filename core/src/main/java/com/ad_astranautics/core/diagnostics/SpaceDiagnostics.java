package com.ad_astranautics.core.diagnostics;

import com.ad_astranautics.core.mixin.world.ChunkMapAccessor;
import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import com.ad_astranautics.core.space.DormantShips;
import com.ad_astranautics.core.util.PhysicsStaffTracker;
import com.ad_astranautics.core.util.SpaceUtil;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.Nullable;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

public final class SpaceDiagnostics {

    public static final boolean ENABLED = Boolean.parseBoolean(System.getProperty("ad_astranautics.diagnostics", "false"));

    private static final Logger DIAG_LOGGER = LoggerFactory.getLogger("AdAstranautics/Diagnostics");
    private static final Logger PERF_LOGGER = LoggerFactory.getLogger("AdAstranautics/Perf");

    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    private static final Object FILE_LOCK = new Object();
    private static final long SLOW_TICK_NANOS = 80_000_000L;
    private static final long STALL_WATCHDOG_MS = 1000L;
    private static final long BETWEEN_TICK_STALL_MS = 2000L;
    private static final int MOTION_AUDIT_INTERVAL_TICKS = 20;

    private static PrintWriter logWriter = null;
    private static volatile boolean fileInitialized = false;

    private static long lastUsedMemoryMb = 0;
    private static long lastSnapshotTimeMs = 0;
    private static final Map<UUID, Vec3> LAST_PLAYER_POS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_PLAYER_TIME = new ConcurrentHashMap<>();

    private static final AtomicLong IN_TICK_START_NS = new AtomicLong(0L);
    private static final AtomicLong BETWEEN_TICK_START_NS = new AtomicLong(0L);
    private static final AtomicLong LAST_WATCHDOG_DUMP_MS = new AtomicLong(0L);
    private static volatile String currentServerPhase = "Idle";
    private static volatile Thread serverThreadRef = null;
    private static volatile boolean serverActive = false;
    private static volatile Thread watchdogThread = null;

    private static final Map<ResourceLocation, StepStats> STEP_STATS = new ConcurrentHashMap<>();

    private static final Map<UUID, MotionIntent> MOTION_INTENTS = new ConcurrentHashMap<>();
    private static final Map<UUID, ServerShipTracker> SERVER_TRACKERS = new ConcurrentHashMap<>();
    private static final Map<UUID, ServerMotionSnapshot> SERVER_SNAPSHOTS = new ConcurrentHashMap<>();

    private static final class StepStats {
        final AtomicInteger windowSteps = new AtomicInteger();
        final AtomicLong windowMaxStepNs = new AtomicLong();
        volatile long totalSteps;
    }

    public static final class MotionIntent {
        public volatile String sourceFile;
        public volatile long tickStamp;
        public volatile long wallMs;
        public volatile double linearMag;
        public volatile double angularMag;
    }

    public record ServerMotionSnapshot(
            UUID shipId,
            ResourceLocation dimension,
            long updatedWallMs,
            int serverTick,
            double posX, double posY, double posZ,
            double linearSpeed,
            double angularSpeed,
            double move1s,
            double rotDeg1s,
            double netMove1s,
            double netRotDeg1s,
            int trackers,
            boolean netStopped,
            boolean dormant,
            boolean dragging,
            boolean removed,
            boolean handleValid,
            double handleLinSpeed,
            double handleAngSpeed,
            int physicsSteps1s,
            @Nullable String recentIntentSource,
            boolean recentIntent,
            @Nullable String serverBlocker
    ) {}

    private static final class ServerShipTracker {
        final Vector3d prevPos = new Vector3d();
        final Quaterniond prevOri = new Quaterniond();
        final Vector3d prevNetPos = new Vector3d();
        final Quaterniond prevNetOri = new Quaterniond();
        boolean initialized;
        int lastAuditTick = -1;
        long lastStallLogMs = 0L;
        long lastOkLogMs = 0L;
    }

    private SpaceDiagnostics() {}

    public static boolean isEnabled() {
        return ENABLED;
    }

    private static void initFileWriter() {
        if (fileInitialized) return;
        synchronized (FILE_LOCK) {
            if (fileInitialized) return;
            try {
                File logsDir = new File("logs");
                if (!logsDir.exists()) {
                    logsDir.mkdirs();
                }
                File logFile = new File(logsDir, "ad_astranautics_debug.log");
                logWriter = new PrintWriter(new BufferedWriter(new FileWriter(logFile, true)), true);
                fileInitialized = true;
                logWriter.println("================================================================================");
                logWriter.println("=== Ad Astranautics Diagnostics Initialized at " + LocalDateTime.now().format(FORMATTER) + " ===");
                logWriter.println("================================================================================");
                logWriter.flush();
            } catch (IOException e) {
                fileInitialized = true;
                DIAG_LOGGER.error("Failed to initialize SpaceDiagnostics log file: {}", e.getMessage(), e);
            }
        }
    }

    private static void writeRaw(String line) {
        if (!ENABLED) return;
        if (!fileInitialized) {
            initFileWriter();
        }
        synchronized (FILE_LOCK) {
            if (logWriter != null) {
                logWriter.println(line);
                logWriter.flush();
            }
        }
    }

    public static void log(String category, String level, String message) {
        if (!ENABLED) return;

        String timestamp = LocalDateTime.now().format(FORMATTER);
        String thread = Thread.currentThread().getName();
        String formatted = String.format("[%s] [%s] [%s/%s]: %s", timestamp, category, thread, level, message);

        writeRaw(formatted);

        if ("ERROR".equalsIgnoreCase(level)) {
            DIAG_LOGGER.error("[{}] {}", category, message);
        } else if ("WARN".equalsIgnoreCase(level)) {
            DIAG_LOGGER.warn("[{}] {}", category, message);
        } else if ("INFO".equalsIgnoreCase(level)) {
            DIAG_LOGGER.info("[{}] {}", category, message);
        } else {
            DIAG_LOGGER.debug("[{}] {}", category, message);
        }
    }

    public static void info(String category, String message) {
        log(category, "DEBUG", message);
    }

    public static void infoConsole(String category, String message) {
        log(category, "INFO", message);
    }

    public static void warn(String category, String message) {
        log(category, "WARN", message);
    }

    public static void error(String category, String message, Throwable t) {
        if (!ENABLED) return;
        String details = message;
        if (t != null) {
            StringWriter sw = new StringWriter();
            t.printStackTrace(new PrintWriter(sw));
            details = message + "\nException: " + sw;
        }
        log(category, "ERROR", details);
    }

    public static void logSeatAction(String action, Object player, Object seat, Object ship, String details) {
        if (!ENABLED) return;
        info("SEAT", String.format("Action=%s | Player=%s | Seat=%s | Ship=%s | %s",
                action, player, seat, ship, details != null ? details : ""));
    }

    public static void logTeleport(String event, Object subLevel, Object fromDim, Object toDim, Object pos, String details) {
        if (!ENABLED) return;
        info("TELEPORT", String.format("Event=%s | SubLevel=%s | From=%s -> To=%s | Pos=%s | %s",
                event,
                subLevel,
                fromDim != null ? fromDim : "unknown",
                toDim != null ? toDim : "unknown",
                pos != null ? pos : "none",
                details != null ? details : ""));
    }

    public static void logPhysicsStaff(String action, String details) {
        if (!ENABLED) return;
        info("STAFF", String.format("Action=%s | %s", action, details != null ? details : ""));
    }

    public static void logPhysicsStaff(String action, Object player, Object subLevel, Object anchor, Object velocity, String details) {
        if (!ENABLED) return;
        info("STAFF", String.format("Action=%s | Player=%s | SubLevel=%s | Anchor=%s | Vel=%s | %s",
                action,
                player,
                subLevel,
                anchor != null ? anchor : "none",
                velocity != null ? velocity : "none",
                details != null ? details : ""));
    }

    public static void logTracking(String event, Object subLevel, Object player, String details) {
        if (!ENABLED) return;
        info("TRACKING", String.format("Event=%s | SubLevel=%s | Player=%s | %s",
                event, subLevel, player, details != null ? details : ""));
    }

    public static void logPhysics(String event, Object subLevel, String details) {
        if (!ENABLED) return;
        info("PHYSICS", String.format("Event=%s | SubLevel=%s | %s",
                event, subLevel, details != null ? details : ""));
    }

    public static void onServerStarted() {
        if (!ENABLED) return;
        serverActive = true;
        ensureWatchdogStarted();
        infoConsole("LIFECYCLE", "SpaceDiagnostics armed (1s physics/visual audit + freeze watchdog active). Log: logs/ad_astranautics_debug.log");
    }

    public static void setServerPhase(String phase) {
        if (!ENABLED) return;
        currentServerPhase = phase;
    }

    public static void beginServerTick() {
        if (!ENABLED) return;
        serverThreadRef = Thread.currentThread();
        serverActive = true;
        BETWEEN_TICK_START_NS.set(0L);
        IN_TICK_START_NS.set(System.nanoTime());
        currentServerPhase = "ServerTick";
        ensureWatchdogStarted();
    }

    public static void endServerTick() {
        if (!ENABLED) return;
        IN_TICK_START_NS.set(0L);
        currentServerPhase = "BetweenTicks/WorldOrNet";
        BETWEEN_TICK_START_NS.set(System.nanoTime());
    }

    private static void ensureWatchdogStarted() {
        if (watchdogThread != null) return;
        synchronized (FILE_LOCK) {
            if (watchdogThread != null) return;
            Thread t = new Thread(() -> {
                while (!Thread.currentThread().isInterrupted()) {
                    try {
                        Thread.sleep(250L);
                        if (!ENABLED || !serverActive) continue;
                        long nowNs = System.nanoTime();
                        long inStart = IN_TICK_START_NS.get();
                        long betweenStart = BETWEEN_TICK_START_NS.get();
                        long stallMs = 0L;
                        String kind = null;
                        if (inStart > 0L) {
                            long ms = (nowNs - inStart) / 1_000_000L;
                            if (ms >= STALL_WATCHDOG_MS) {
                                stallMs = ms;
                                kind = "IN_TICK";
                            }
                        } else if (betweenStart > 0L) {
                            long ms = (nowNs - betweenStart) / 1_000_000L;
                            if (ms >= BETWEEN_TICK_STALL_MS) {
                                stallMs = ms;
                                kind = "BETWEEN_TICKS";
                            }
                        }
                        if (kind != null) {
                            long nowMs = System.currentTimeMillis();
                            long prev = LAST_WATCHDOG_DUMP_MS.get();
                            if (nowMs - prev >= 2500L && LAST_WATCHDOG_DUMP_MS.compareAndSet(prev, nowMs)) {
                                dumpServerStall(kind, stallMs);
                            }
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    } catch (RuntimeException e) {
                        DIAG_LOGGER.debug("SpaceDiagnostics watchdog tick failed: {}", e.toString());
                    }
                }
            }, "AdAstranautics-DiagnosticsWatchdog");
            t.setDaemon(true);
            t.start();
            watchdogThread = t;
        }
    }

    private static void dumpServerStall(String kind, long stallMs) {
        Thread st = serverThreadRef;
        if (st != null && "BETWEEN_TICKS".equals(kind) && st.getState() == Thread.State.TIMED_WAITING) {
            for (StackTraceElement el : st.getStackTrace()) {
                if ("waitUntilNextTick".equals(el.getMethodName())) {
                    // одиночка просто на паузе в меню esc, не считаем это зависанием
                    return;
                }
            }
        }
        StringBuilder sb = new StringBuilder(512);
        sb.append(String.format(Locale.ROOT,
                "[FREEZE-WATCHDOG] Server thread stalled %d ms (%s) at phase=%s",
                stallMs, kind, currentServerPhase));
        if (st != null) {
            sb.append(" | state=").append(st.getState());
            StackTraceElement[] trace = st.getStackTrace();
            StackTraceElement modFrame = null;
            for (StackTraceElement el : trace) {
                String cls = el.getClassName();
                if (cls.startsWith("com.ad_astranautics.") || cls.startsWith("dev.ryanhcode.sable.")
                        || cls.startsWith("dev.simulated_team.") || cls.startsWith("com.simibubi.create.")
                        || cls.startsWith("earth.terrarium.adastra.")) {
                    modFrame = el;
                    break;
                }
            }
            if (modFrame != null) {
                sb.append(" | suspect=").append(modFrame);
            }
            int limit = Math.min(trace.length, 32);
            for (int i = 0; i < limit; i++) {
                sb.append("\n    at ").append(trace[i]);
            }
        }
        warn("WATCHDOG", sb.toString());
    }

    public static void onPhysicsStepBegin(ServerLevel level) {
        if (!ENABLED || level == null) return;
        currentServerPhase = "RapierPhysics(" + level.dimension().location() + ")";
    }

    public static void onPhysicsStepEnd(ServerLevel level, long startNs) {
        if (!ENABLED || level == null) return;
        currentServerPhase = "ServerTick";
        long elapsed = Math.max(0L, System.nanoTime() - startNs);
        StepStats stats = STEP_STATS.computeIfAbsent(level.dimension().location(), k -> new StepStats());
        stats.windowSteps.incrementAndGet();
        stats.totalSteps++;
        stats.windowMaxStepNs.accumulateAndGet(elapsed, Math::max);
    }

    public static void recordMotionIntent(@Nullable UUID shipId, String sourceFile, double linearMag, double angularMag) {
        if (!ENABLED || shipId == null) return;
        MotionIntent intent = MOTION_INTENTS.computeIfAbsent(shipId, k -> new MotionIntent());
        intent.sourceFile = sourceFile;
        intent.wallMs = System.currentTimeMillis();
        intent.linearMag = linearMag;
        intent.angularMag = angularMag;
        if (Math.max(linearMag, angularMag) > 0.001) {
            intent.tickStamp = System.nanoTime();
        }
    }

    @Nullable
    public static ServerMotionSnapshot getServerSnapshot(@Nullable UUID shipId) {
        return shipId != null ? SERVER_SNAPSHOTS.get(shipId) : null;
    }

    public static Collection<ServerMotionSnapshot> getAllServerSnapshots() {
        return SERVER_SNAPSHOTS.values();
    }

    public static void tick(MinecraftServer server, long shipyardNanos, long spaceNanos) {
        if (!ENABLED || server == null) return;
        tickSlowServer(server, shipyardNanos, spaceNanos);
        auditServerShipMotion(server);
        tickPerformance(server);
    }

    public static void onPlayerLoggedOut(UUID playerUuid) {
        if (!ENABLED || playerUuid == null) return;
        LAST_PLAYER_POS.remove(playerUuid);
        LAST_PLAYER_TIME.remove(playerUuid);
    }

    public static void cleanUp() {
        serverActive = false;
        IN_TICK_START_NS.set(0L);
        BETWEEN_TICK_START_NS.set(0L);
        currentServerPhase = "Stopped";
        LAST_PLAYER_POS.clear();
        LAST_PLAYER_TIME.clear();
        STEP_STATS.clear();
        MOTION_INTENTS.clear();
        SERVER_TRACKERS.clear();
        SERVER_SNAPSHOTS.clear();
        lastUsedMemoryMb = 0;
        lastSnapshotTimeMs = 0;
        synchronized (FILE_LOCK) {
            if (logWriter != null) {
                logWriter.flush();
                logWriter.close();
                logWriter = null;
            }
            fileInitialized = false;
        }
    }

    private static void auditServerShipMotion(MinecraftServer server) {
        if (server.getTickCount() % MOTION_AUDIT_INTERVAL_TICKS != 0) return;

        long nowMs = System.currentTimeMillis();
        Set<ServerSubLevel> ships = new LinkedHashSet<>(ShipyardManager.getRegisteredShips());
        for (ServerLevel lvl : server.getAllLevels()) {
            if (ShipyardManager.isShipyardLevel(lvl)) continue;
            var container = ServerSubLevelContainer.getContainer(lvl);
            if (container != null) {
                ships.addAll(container.getAllSubLevels());
            }
        }

        Map<ResourceLocation, Integer> dimSteps1s = new ConcurrentHashMap<>();
        for (Map.Entry<ResourceLocation, StepStats> e : STEP_STATS.entrySet()) {
            dimSteps1s.put(e.getKey(), e.getValue().windowSteps.getAndSet(0));
            e.getValue().windowMaxStepNs.set(0L);
        }

        Set<UUID> seenIds = new LinkedHashSet<>();
        for (ServerSubLevel ssl : ships) {
            if (ssl == null || !(ssl.getLevel() instanceof ServerLevel lvl)) continue;
            UUID id = ssl.getUniqueId();
            seenIds.add(id);

            ResourceLocation dimLoc = lvl.dimension().location();
            int steps1s = dimSteps1s.getOrDefault(dimLoc, 0);

            Pose3dc logPose = ssl.logicalPose();
            Vector3dc logPos = logPose.position();
            Quaterniondc logOri = logPose.orientation();
            Pose3dc netPose = ssl.lastNetworkedPose();
            Vector3dc netPos = netPose != null ? netPose.position() : logPos;
            Quaterniondc netOri = netPose != null ? netPose.orientation() : logOri;

            ServerShipTracker tracker = SERVER_TRACKERS.computeIfAbsent(id, k -> new ServerShipTracker());
            double move1s = 0.0;
            double rotDeg1s = 0.0;
            double netMove1s = 0.0;
            double netRotDeg1s = 0.0;
            if (tracker.initialized) {
                move1s = tracker.prevPos.distance(logPos);
                rotDeg1s = Math.toDegrees(angleBetweenQuatRad(tracker.prevOri, logOri));
                netMove1s = tracker.prevNetPos.distance(netPos);
                netRotDeg1s = Math.toDegrees(angleBetweenQuatRad(tracker.prevNetOri, netOri));
            }
            tracker.prevPos.set(logPos);
            tracker.prevOri.set(logOri);
            tracker.prevNetPos.set(netPos);
            tracker.prevNetOri.set(netOri);
            tracker.initialized = true;
            tracker.lastAuditTick = server.getTickCount();

            double linSpeed = ssl.latestLinearVelocity.length();
            double angSpeed = ssl.latestAngularVelocity.length();
            int trackers = ssl.getTrackingPlayers().size();
            boolean netStopped = ssl.getLastNetworkedStopped();
            boolean dormant = DormantShips.isDormant(ssl);
            boolean dragging = PhysicsStaffTracker.isSubLevelBeingDragged(id);
            boolean removed = ssl.isRemoved();

            boolean handleValid = false;
            double handleLin = 0.0;
            double handleAng = 0.0;
            SubLevelPhysicsSystem ps = SubLevelPhysicsSystem.get(lvl);
            RigidBodyHandle handle = ps != null ? ps.getPhysicsHandle(ssl) : null;
            if (handle != null && handle.isValid()) {
                handleValid = true;
                handleLin = handle.getLinearVelocity(new Vector3d()).length();
                handleAng = handle.getAngularVelocity(new Vector3d()).length();
            }

            MotionIntent intent = MOTION_INTENTS.get(id);
            boolean recentIntent = intent != null && (nowMs - intent.wallMs) <= 1500L;
            String intentSrc = intent != null ? intent.sourceFile : null;

            boolean attemptedMotion = recentIntent || dragging
                    || linSpeed > 0.05 || angSpeed > 0.05
                    || handleLin > 0.05 || handleAng > 0.05;
            boolean movedOnServer = move1s >= 0.005 || rotDeg1s >= 0.05;

            String blocker = null;
            if (!isFinite(logPos) || !isFinite(ssl.latestLinearVelocity) || !isFinite(ssl.latestAngularVelocity)) {
                blocker = "Non-finite pose or velocity in physics step";
            } else if (attemptedMotion && !movedOnServer) {
                if (removed) {
                    blocker = "SubLevel marked removed while motion was attempted";
                } else if (dormant) {
                    blocker = "Ship remained dormant despite motion intent";
                } else if (steps1s == 0 && !lvl.players().isEmpty()) {
                    blocker = "Physics pipeline ran 0 ticks over the last second";
                } else if (!handleValid) {
                    blocker = "RigidBodyHandle missing or invalid";
                } else if (ssl.getPlot() != null && ssl.getPlot().plotPos != null) {
                    ServerLevel shipyard = ShipyardManager.getShipyardLevel(server);
                    ChunkPos plotPos = ssl.getPlot().plotPos;
                    if (shipyard != null && !ShipyardManager.isShipyardPlotChunkActive(shipyard, plotPos.x << 7, plotPos.z << 7)) {
                        blocker = "Shipyard plot chunk is inactive";
                    } else if (handleLin > 0.05 || handleAng > 0.05) {
                        blocker = "Rapier body has velocity (" + fmt(handleLin) + " b/s) while logicalPose remained flat";
                    } else if (dragging) {
                        blocker = "Physics Staff drag active with zero Rapier velocity";
                    } else {
                        blocker = "Motion intent (" + (intentSrc != null ? intentSrc : "unknown") + ") produced zero Rapier displacement";
                    }
                } else {
                    blocker = "Zero displacement despite velocity or intent";
                }
            } else if (movedOnServer && trackers > 0 && netMove1s < 0.002 && netRotDeg1s < 0.05 && !netStopped) {
                blocker = "Server pose moved (" + fmt(move1s) + " b) while networked pose stayed frozen";
            } else if (movedOnServer && trackers == 0 && hasPlayerWithin(lvl, logPos, 512.0)) {
                blocker = "Ship moved near player but trackingPlayers is empty";
            }

            if (blocker != null && (nowMs - tracker.lastStallLogMs) >= 1000L) {
                tracker.lastStallLogMs = nowMs;
                warn("PHYSICS_STALL", String.format(Locale.ROOT,
                        "Ship[%s] dim=%s | intent=%s | srvVel=%.2fb/s (ang=%.2f) | handleVel=%.2fb/s (valid=%s) | srvMove1s=%.3fb/%.2fdeg | netMove1s=%.3fb | trackers=%d | steps1s=%d | BLOCKER: %s",
                        shortId(id), dimLoc, intentSrc != null ? intentSrc : "none",
                        linSpeed, angSpeed, handleLin, handleValid,
                        move1s, rotDeg1s, netMove1s, trackers, steps1s, blocker));
            } else if ((attemptedMotion || movedOnServer) && (nowMs - tracker.lastOkLogMs) >= 1000L) {
                tracker.lastOkLogMs = nowMs;
                infoConsole("1S_SERVER_MOTION", String.format(Locale.ROOT,
                        "Ship[%s] dim=%s | intent=%s | srvVel=%.2fb/s | handleVel=%.2fb/s | srvMove1s=%.3fb/%.2fdeg | netMove1s=%.3fb | trackers=%d | steps1s=%d",
                        shortId(id), dimLoc, intentSrc != null ? intentSrc : "coast",
                        linSpeed, handleLin, move1s, rotDeg1s, netMove1s, trackers, steps1s));
            }

            SERVER_SNAPSHOTS.put(id, new ServerMotionSnapshot(
                    id, dimLoc, nowMs, server.getTickCount(),
                    logPos.x(), logPos.y(), logPos.z(),
                    linSpeed, angSpeed, move1s, rotDeg1s, netMove1s, netRotDeg1s,
                    trackers, netStopped, dormant, dragging, removed,
                    handleValid, handleLin, handleAng, steps1s,
                    intentSrc, recentIntent, blocker
            ));
        }

        SERVER_TRACKERS.keySet().retainAll(seenIds);
        SERVER_SNAPSHOTS.keySet().retainAll(seenIds);
        MOTION_INTENTS.entrySet().removeIf(e -> !seenIds.contains(e.getKey()) && (nowMs - e.getValue().wallMs) > 5000L);
    }

    private static boolean hasPlayerWithin(ServerLevel level, Vector3dc pos, double dist) {
        double maxSq = dist * dist;
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(pos.x(), pos.y(), pos.z()) <= maxSq) {
                return true;
            }
        }
        return false;
    }

    public static double angleBetweenQuatRad(Quaterniondc a, Quaterniondc b) {
        double dot = Math.abs(a.x() * b.x() + a.y() * b.y() + a.z() * b.z() + a.w() * b.w());
        dot = Math.min(1.0, Math.max(-1.0, dot));
        return 2.0 * Math.acos(dot);
    }

    private static boolean isFinite(Vector3dc v) {
        return Double.isFinite(v.x()) && Double.isFinite(v.y()) && Double.isFinite(v.z());
    }

    private static String shortId(UUID id) {
        return id != null ? id.toString().substring(0, 8) : "null";
    }

    private static String fmt(double d) {
        return String.format(Locale.ROOT, "%.3f", d);
    }

    private static void tickSlowServer(MinecraftServer server, long shipyardNanos, long spaceNanos) {
        long[] times = server.getTickTimesNanos();
        if (times == null || times.length == 0) return;
        long last = times[(server.getTickCount() + times.length - 1) % times.length];
        if (last < SLOW_TICK_NANOS && spaceNanos + shipyardNanos < 15_000_000L) return;
        ServerLevel space = server.getLevel(SpaceUtil.SPACE);
        int spaceChunks = space == null ? -1 : space.getChunkSource().getLoadedChunksCount();
        warn("SLOW_TICK", String.format(Locale.ROOT,
                "Slow server tick %d: tick=%s ms | shipyard=%s ms | space(dormant+edge)=%s ms | loadedChunks(space)=%d",
                server.getTickCount(), formatMs(last), formatMs(shipyardNanos), formatMs(spaceNanos), spaceChunks));
    }

    private static void tickPerformance(MinecraftServer server) {
        if (server.getTickCount() % 100 != 0) return;

        ServerLevel spaceLevel = server.getLevel(SpaceUtil.SPACE);
        if (spaceLevel == null) return;

        List<ServerPlayer> spacePlayers = spaceLevel.players();
        List<ServerSubLevel> spaceShips = ShipyardManager.getRegisteredShips().stream()
                .filter(ssl -> ssl != null && !ssl.isRemoved() && ssl.getLevel() == spaceLevel)
                .toList();

        if (spacePlayers.isEmpty() && spaceShips.isEmpty()) return;

        long[] tickTimes = server.getTickTimesNanos();
        double avgMspt = 0.0;
        double maxMspt = 0.0;
        if (tickTimes != null && tickTimes.length > 0) {
            long sum = 0;
            long max = 0;
            for (long t : tickTimes) {
                sum += t;
                if (t > max) max = t;
            }
            avgMspt = (sum / (double) tickTimes.length) / 1_000_000.0;
            maxMspt = max / 1_000_000.0;
        }
        double tps = Math.min(20.0, 1000.0 / Math.max(1.0, avgMspt));

        Runtime runtime = Runtime.getRuntime();
        long totalMb = runtime.totalMemory() / (1024 * 1024);
        long freeMb = runtime.freeMemory() / (1024 * 1024);
        long maxMb = runtime.maxMemory() / (1024 * 1024);
        long usedMb = totalMb - freeMb;
        double heapPct = (maxMb > 0) ? (((double) usedMb / (double) maxMb) * 100.0) : 0.0;

        long now = System.currentTimeMillis();
        double allocRateMbPerSec = 0.0;
        if (lastSnapshotTimeMs > 0 && now > lastSnapshotTimeMs) {
            double elapsedSec = (now - lastSnapshotTimeMs) / 1000.0;
            long deltaMb = usedMb - lastUsedMemoryMb;
            if (deltaMb > 0 && elapsedSec > 0) {
                allocRateMbPerSec = deltaMb / elapsedSec;
            }
        }
        lastUsedMemoryMb = usedMb;
        lastSnapshotTimeMs = now;

        int loadedSpaceChunks = spaceLevel.getChunkSource().chunkMap.size();
        int fullSpaceChunks = 0;
        for (ChunkHolder h : ((ChunkMapAccessor) spaceLevel.getChunkSource().chunkMap)
                .ad_astranautics$getUpdatingChunkMap().values()) {
            if (h.getLatestChunk() instanceof LevelChunk) fullSpaceChunks++;
        }
        int freePlayers = 0;
        for (ServerPlayer p : spacePlayers) if (!p.isPassenger() && !p.isSpectator()) freePlayers++;
        int expectedFull = Math.max(49, spaceShips.size() * 289 + freePlayers * 49);

        StringBuilder sb = new StringBuilder(1024);
        sb.append(String.format("\n==================== [SPACE PERFORMANCE MONITOR @ Tick %d] ====================\n", server.getTickCount()));

        sb.append("[PLAYERS IN SPACE: ").append(spacePlayers.size()).append("]\n");
        if (spacePlayers.isEmpty()) {
            sb.append("  (No players directly in space; active ships present)\n");
        } else {
            for (ServerPlayer player : spacePlayers) {
                int ping = player.connection.latency();
                Vec3 pPos = player.position();

                double speed = 0.0;
                Vec3 lastPos = LAST_PLAYER_POS.put(player.getUUID(), pPos);
                Long lastTime = LAST_PLAYER_TIME.put(player.getUUID(), now);
                if (lastPos != null && lastTime != null && now > lastTime) {
                    double dtSec = (now - lastTime) / 1000.0;
                    if (dtSec > 0.0) {
                        speed = pPos.distanceTo(lastPos) / dtSec;
                    }
                }
                if (speed == 0.0) {
                    speed = player.getDeltaMovement().length() * 20.0;
                }

                String vehicleDesc = "none";
                Entity vehicle = player.getVehicle();
                if (vehicle != null) {
                    vehicleDesc = vehicle.getType().toString();
                }
                SubLevel tracking = Sable.HELPER.getTrackingSubLevel(player);
                if (tracking instanceof ServerSubLevel ssl) {
                    vehicleDesc = "Ship [" + ssl.getUniqueId().toString().substring(0, 8) + "]";
                    speed = Math.max(speed, ssl.latestLinearVelocity.length());
                }

                sb.append(String.format("  * %s | Ping: %d ms | Speed: %.1f b/s | Pos: [%.1f, %.1f, %.1f] | Riding: %s\n",
                        player.getScoreboardName(), ping, speed, pPos.x, pPos.y, pPos.z, vehicleDesc));
            }
        }

        sb.append("[ACTIVE SPACE SHIPS: ").append(spaceShips.size()).append("]\n");
        for (ServerSubLevel ssl : spaceShips) {
            double shipSpeed = ssl.latestLinearVelocity.length();
            var shipPos = ssl.logicalPose().position();
            boolean isDrift = DormantShips.isDormant(ssl);
            sb.append(String.format("  * Ship [%s] | Speed: %.1f b/s | Pos: [%.0f, %.0f, %.0f] | Drift: %s | Trackers: %d\n",
                    ssl.getUniqueId().toString().substring(0, 8),
                    shipSpeed,
                    shipPos.x(), shipPos.y(), shipPos.z(),
                    isDrift ? "YES (passive)" : "NO (full physics)",
                    ssl.getTrackingPlayers().size()));
        }

        sb.append("[SERVER TICK & CHUNKS]\n");
        sb.append(String.format("  * MSPT: avg=%.1f ms, max=%.1f ms | TPS: %.1f / 20.0 (Target: <= 50.0 ms)\n", avgMspt, maxMspt, tps));
        sb.append(String.format("  * Space chunks: %d fully loaded (budget %d), %d holders incl. generation halo\n",
                fullSpaceChunks, expectedFull, loadedSpaceChunks));

        sb.append("[JVM HEAP & RAM]\n");
        sb.append(String.format("  * Memory Used: %d MB / %d MB (%.1f%% of %d MB max) | Free: %d MB | Rate: ~%.1f MB/s\n",
                usedMb, totalMb, heapPct, maxMb, freeMb, allocRateMbPerSec));

        sb.append("[DIAGNOSTIC BOTTLENECK ANALYSIS]\n");
        boolean hasBottleneck = false;
        if (fullSpaceChunks > expectedFull * 2) {
            hasBottleneck = true;
            sb.append(String.format("  [!] CHUNK OVERFLOW: %d full chunks loaded in space, budget %d.\n", fullSpaceChunks, expectedFull));
        }
        if (avgMspt > 50.0) {
            hasBottleneck = true;
            sb.append(String.format("  [!] TICK BUDGET EXCEEDED: Server is spending avg %.1f ms per tick (target <= 50 ms).\n", avgMspt));
        } else if (maxMspt > 50.0) {
            hasBottleneck = true;
            sb.append(String.format("  [!] TICK SPIKE DETECTED: Max MSPT spiked to %.1f ms (target <= 50 ms).\n", maxMspt));
        }
        if (allocRateMbPerSec > 80.0) {
            hasBottleneck = true;
            sb.append(String.format("  [!] RAPID ALLOCATION RATE: ~%.1f MB/s allocated. High object creation churn.\n", allocRateMbPerSec));
        }
        if (heapPct > 85.0) {
            hasBottleneck = true;
            sb.append(String.format("  [!] HIGH HEAP PRESSURE: Heap utilization at %.1f%% of %d MB max.\n", heapPct, maxMb));
        }
        for (ServerPlayer player : spacePlayers) {
            if (player.connection.latency() > 80) {
                hasBottleneck = true;
                sb.append(String.format("  [!] HIGH PING for %s (%d ms). Check network buffer or packet rate.\n",
                        player.getScoreboardName(), player.connection.latency()));
            }
        }
        if (!hasBottleneck) {
            sb.append("  [OK] All space subsystems healthy. Zero bottlenecks detected (MSPT < 50ms, Chunks bounded, Memory stable).\n");
        }
        sb.append("================================================================================");

        String message = sb.toString();
        info("PERF_MONITOR", message);

        if (hasBottleneck) {
            PERF_LOGGER.warn(message);
        } else {
            PERF_LOGGER.info(message);
        }
    }

    private static String formatMs(long nanos) {
        return String.format(Locale.ROOT, "%.2f", nanos / 1_000_000.0);
    }
}
