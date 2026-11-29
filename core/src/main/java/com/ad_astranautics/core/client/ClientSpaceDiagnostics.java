package com.ad_astranautics.core.client;

import com.ad_astranautics.core.diagnostics.SpaceDiagnostics;
import dev.ryanhcode.sable.api.sublevel.ClientSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.network.client.ClientSableInterpolationState;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class ClientSpaceDiagnostics {

    private static final int AUDIT_INTERVAL_TICKS = 20;

    private static final Map<UUID, ClientTracker> TRACKERS = new ConcurrentHashMap<>();
    private static int clientTickCounter = 0;
    private static double prevInterpTickPointer = 0.0;
    private static boolean hasPrevInterpPointer = false;
    private static long lastMissingShipWarnMs = 0L;

    private static final class ClientTracker {
        // пишется прямо из рендера через volatile без аллокаций
        volatile double latestRenderPosX, latestRenderPosY, latestRenderPosZ;
        volatile double latestRenderQuatX, latestRenderQuatY, latestRenderQuatZ, latestRenderQuatW = 1.0;
        volatile int renderFramesSinceAudit;
        volatile long lastRenderFrameMs;

        boolean initialized;
        final Vector3d prevCliLogicalPos = new Vector3d();
        final Quaterniond prevCliLogicalOri = new Quaterniond();
        final Vector3d prevRenderPosePos = new Vector3d();
        final Quaterniond prevRenderPoseOri = new Quaterniond();
        final Vector3d prevProjectedPos = new Vector3d();
        final Quaterniond prevProjectedOri = new Quaterniond();

        long lastWarnMs;
        long lastOkLogMs;
    }

    private ClientSpaceDiagnostics() {}

    public static void recordProjectedRenderPose(UUID shipId, Pose3dc pose) {
        if (!SpaceDiagnostics.ENABLED || shipId == null || pose == null) return;
        ClientTracker t = TRACKERS.computeIfAbsent(shipId, k -> new ClientTracker());
        Vector3dc p = pose.position();
        Quaterniondc q = pose.orientation();
        t.latestRenderPosX = p.x();
        t.latestRenderPosY = p.y();
        t.latestRenderPosZ = p.z();
        t.latestRenderQuatX = q.x();
        t.latestRenderQuatY = q.y();
        t.latestRenderQuatZ = q.z();
        t.latestRenderQuatW = q.w();
        t.renderFramesSinceAudit++;
        t.lastRenderFrameMs = System.currentTimeMillis();
    }

    public static void onClientTick(ClientLevel level) {
        if (!SpaceDiagnostics.ENABLED || level == null) return;
        if (++clientTickCounter % AUDIT_INTERVAL_TICKS != 0) return;

        var rawContainer = SubLevelContainer.getContainer(level);
        if (!(rawContainer instanceof ClientSubLevelContainer container)) return;

        ClientSableInterpolationState interp = container.getInterpolation();
        double tickPointer = interp != null ? interp.getTickPointer() : 0.0;
        double tickPointerDelta = hasPrevInterpPointer ? (tickPointer - prevInterpTickPointer) : 0.0;
        prevInterpTickPointer = tickPointer;
        hasPrevInterpPointer = interp != null;
        boolean interpStopped = interp != null && interp.isStopped();
        double interpDelay = interp != null ? interp.getInterpolationDelay() : -1.0;

        long nowMs = System.currentTimeMillis();
        Set<UUID> seenClientIds = new HashSet<>();
        ResourceLocation clientDim = level.dimension().location();
        Minecraft mc = Minecraft.getInstance();

        for (ClientSubLevel csl : container.getAllSubLevels()) {
            if (csl == null || csl.isRemoved()) continue;
            UUID id = csl.getUniqueId();
            seenClientIds.add(id);

            ClientTracker tracker = TRACKERS.computeIfAbsent(id, k -> new ClientTracker());
            Pose3dc cliLog = csl.logicalPose();
            Vector3dc logPos = cliLog.position();
            Quaterniondc logOri = cliLog.orientation();

            Pose3dc cliRender = csl.renderPose();
            Vector3dc renPos = cliRender != null ? cliRender.position() : logPos;
            Quaterniondc renOri = cliRender != null ? cliRender.orientation() : logOri;

            int renderFrames = tracker.renderFramesSinceAudit;
            tracker.renderFramesSinceAudit = 0;
            Vector3d projPos = new Vector3d(tracker.latestRenderPosX, tracker.latestRenderPosY, tracker.latestRenderPosZ);
            Quaterniond projOri = new Quaterniond(tracker.latestRenderQuatX, tracker.latestRenderQuatY, tracker.latestRenderQuatZ, tracker.latestRenderQuatW);

            double cliLogMove = 0.0;
            double cliLogRotDeg = 0.0;
            double cliRenMove = 0.0;
            double cliRenRotDeg = 0.0;
            double projMove = 0.0;
            double projRotDeg = 0.0;
            if (tracker.initialized) {
                cliLogMove = tracker.prevCliLogicalPos.distance(logPos);
                cliLogRotDeg = Math.toDegrees(SpaceDiagnostics.angleBetweenQuatRad(tracker.prevCliLogicalOri, logOri));
                cliRenMove = tracker.prevRenderPosePos.distance(renPos);
                cliRenRotDeg = Math.toDegrees(SpaceDiagnostics.angleBetweenQuatRad(tracker.prevRenderPoseOri, renOri));
                if (renderFrames > 0) {
                    projMove = tracker.prevProjectedPos.distance(projPos);
                    projRotDeg = Math.toDegrees(SpaceDiagnostics.angleBetweenQuatRad(tracker.prevProjectedOri, projOri));
                }
            }

            tracker.prevCliLogicalPos.set(logPos);
            tracker.prevCliLogicalOri.set(logOri);
            tracker.prevRenderPosePos.set(renPos);
            tracker.prevRenderPoseOri.set(renOri);
            if (renderFrames > 0) {
                tracker.prevProjectedPos.set(projPos);
                tracker.prevProjectedOri.set(projOri);
            }
            tracker.initialized = true;

            int interpBufSize = csl.getInterpolator() != null ? csl.getInterpolator().buffer.size() : -1;
            SpaceDiagnostics.ServerMotionSnapshot srv = SpaceDiagnostics.getServerSnapshot(id);
            boolean srvFresh = srv != null && (nowMs - srv.updatedWallMs()) <= 2500L;
            boolean srvMoved = srvFresh && (srv.move1s() >= 0.02 || srv.rotDeg1s() >= 0.2);
            boolean cliLogMoved = cliLogMove >= 0.005 || cliLogRotDeg >= 0.05;
            boolean visualMoved = (cliRenMove >= 0.005 || cliRenRotDeg >= 0.05)
                    && (renderFrames == 0 || projMove >= 0.005 || projRotDeg >= 0.05);

            String visualBlocker = null;
            if (srvMoved && !cliLogMoved) {
                if (interpStopped || Math.abs(tickPointerDelta) < 0.001) {
                    visualBlocker = "Client interpolation stalled (stopped=" + interpStopped
                            + ", tickPtrDelta=" + fmt(tickPointerDelta) + ", buf=" + interpBufSize + ")";
                } else if (interpBufSize == 0) {
                    visualBlocker = "Client interpolator snapshot buffer empty while server moving";
                } else {
                    visualBlocker = "Server moved (" + fmt(srv.move1s()) + " b) while client logicalPose stayed flat";
                }
            } else if (cliLogMoved && !visualMoved) {
                if (renderFrames == 0 && mc.player != null && mc.player.distanceToSqr(logPos.x(), logPos.y(), logPos.z()) < 256.0 * 256.0) {
                    visualBlocker = "Client logicalPose moved (" + fmt(cliLogMove) + " b) near player with 0 render frames";
                } else {
                    visualBlocker = "Client logicalPose moved (" + fmt(cliLogMove) + " b) while renderPose stayed frozen (projMove=" + fmt(projMove) + ", frames=" + renderFrames + ")";
                }
            } else if (srvFresh && srv.serverBlocker() != null) {
                visualBlocker = "Blocked upstream on server: " + srv.serverBlocker();
            }

            if (visualBlocker != null && (nowMs - tracker.lastWarnMs) >= 1000L) {
                tracker.lastWarnMs = nowMs;
                SpaceDiagnostics.warn("VISUAL_AUDIT", String.format(Locale.ROOT,
                        "Ship[%s] dim=%s | srvMove=%.3fb | cliLogMove=%.3fb/%.2fdeg | cliRenMove=%.3fb | projMove=%.3fb (frames=%d) | interp(stopped=%s,ptrDelta=%.2f,delay=%.2f,buf=%d) | CAUSE: %s",
                        id.toString().substring(0, 8), clientDim,
                        srvFresh ? srv.move1s() : -1.0,
                        cliLogMove, cliLogRotDeg, cliRenMove, projMove, renderFrames,
                        interpStopped, tickPointerDelta, interpDelay, interpBufSize, visualBlocker));
            } else if ((cliLogMoved || srvMoved || (srvFresh && srv.recentIntent())) && (nowMs - tracker.lastOkLogMs) >= 1000L) {
                tracker.lastOkLogMs = nowMs;
                SpaceDiagnostics.infoConsole("1S_VISUAL_MOTION", String.format(Locale.ROOT,
                        "Ship[%s] | srvMove=%.3fb | cliLogMove=%.3fb/%.2fdeg | cliVisMove=%.3fb (frames=%d) | interp(stopped=%s,ptrDelta=%.2f,buf=%d) | OK",
                        id.toString().substring(0, 8),
                        srvFresh ? srv.move1s() : -1.0,
                        cliLogMove, cliLogRotDeg,
                        renderFrames > 0 ? projMove : cliRenMove, renderFrames,
                        interpStopped, tickPointerDelta, interpBufSize));
            }
        }

        // в сингле проверяем, не потерялся ли на клиенте живой серверный корабль поблизости
        if (mc.player != null && (nowMs - lastMissingShipWarnMs) >= 1500L) {
            for (SpaceDiagnostics.ServerMotionSnapshot srv : SpaceDiagnostics.getAllServerSnapshots()) {
                if (srv == null || !srv.dimension().equals(clientDim) || (nowMs - srv.updatedWallMs()) > 2500L) continue;
                if (seenClientIds.contains(srv.shipId())) continue;
                boolean activeOrMoving = srv.move1s() >= 0.02 || srv.recentIntent() || srv.linearSpeed() > 0.05;
                if (!activeOrMoving) continue;
                double distSq = mc.player.distanceToSqr(srv.posX(), srv.posY(), srv.posZ());
                if (distSq <= 512.0 * 512.0) {
                    lastMissingShipWarnMs = nowMs;
                    SpaceDiagnostics.warn("VISUAL_AUDIT", String.format(Locale.ROOT,
                            "Ship[%s] active on server %.0f blocks away (srvMove=%.3fb) but absent from ClientSubLevelContainer",
                            srv.shipId().toString().substring(0, 8), Math.sqrt(distSq), srv.move1s()));
                    break;
                }
            }
        }

        TRACKERS.keySet().retainAll(seenClientIds);
    }

    public static void cleanUp() {
        TRACKERS.clear();
        clientTickCounter = 0;
        prevInterpTickPointer = 0.0;
        hasPrevInterpPointer = false;
        lastMissingShipWarnMs = 0L;
    }

    private static String fmt(double d) {
        return String.format(Locale.ROOT, "%.3f", d);
    }
}
