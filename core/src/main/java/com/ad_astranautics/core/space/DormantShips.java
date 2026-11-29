package com.ad_astranautics.core.space;

import com.ad_astranautics.core.orbit.OrbitManager;
import com.ad_astranautics.core.physics.SpacePhysicsManager;
import com.ad_astranautics.core.util.SpaceUtil;
import com.ad_astranautics.core.util.PhysicsStaffTracker;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import net.neoforged.neoforge.event.level.LevelEvent;

// брошенные корабли в невесомости не тормозят, поэтому Rapier сам их не усыпляет и жрет тики
// гасим скорость в физике и считаем дрейф аналитически, пока кто-то не подлетит ближе
@EventBusSubscriber(modid = "ad_astranautics")
public final class DormantShips {

    private static final Logger LOGGER = LoggerFactory.getLogger("AdAstranautics/Dormant");

    private static final double SLEEP_DISTANCE = 1024.0;
    private static final double WAKE_DISTANCE = 768.0;
    private static final int SLEEP_AFTER_TICKS = 100;
    private static final double PLANET_AWAKE_DISTANCE = 30_000.0;
    private static final double EDGE_AWAKE_MARGIN = 20_000.0;

    private record Sleep(Vector3d lin, Vector3d ang, Vector3d pos, Quaterniond rot, long since) {}

    private static final Map<UUID, Sleep> DORMANT = new HashMap<>();
    private static final Map<UUID, Long> LONELY_SINCE = new HashMap<>();

    private DormantShips() {}

    public static boolean isDormant(ServerSubLevel ssl) {
        return ssl != null && DORMANT.containsKey(ssl.getUniqueId());
    }


    public static void tick(MinecraftServer server) {
        ServerLevel space = server.getLevel(SpaceUtil.SPACE);
        if (space == null) return;
        ServerSubLevelContainer container = ServerSubLevelContainer.getContainer(space);
        if (container == null) return;
        long now = space.getGameTime();

        for (ServerSubLevel ssl : new ArrayList<>(container.getAllSubLevels())) {
            if (ssl == null || ssl.isRemoved()) continue;
            UUID id = ssl.getUniqueId();
            Sleep sleep = DORMANT.get(id);
            if (sleep != null) {
                Vector3d predicted = predictedPosition(ssl, sleep, now);
                if (mustBeAwake(space, ssl, predicted)) wake(ssl, sleep, now);
                continue;
            }
            if (mustBeAwake(space, ssl, ssl.logicalPose().position())
                    || nearestPlayerDistance(space, ssl.logicalPose().position()) < SLEEP_DISTANCE) {
                LONELY_SINCE.remove(id);
                continue;
            }
            long since = LONELY_SINCE.computeIfAbsent(id, k -> now);
            if (now - since >= SLEEP_AFTER_TICKS) sleep(ssl, now);
        }
        DORMANT.keySet().removeIf(id -> !(container.getSubLevel(id) instanceof ServerSubLevel s) || s.isRemoved() || s.getLevel() != space);
        LONELY_SINCE.keySet().removeIf(id -> !(container.getSubLevel(id) instanceof ServerSubLevel s) || s.isRemoved() || s.getLevel() != space);
    }

    private static boolean mustBeAwake(ServerLevel space, ServerSubLevel ssl, Vector3dc pos) {
        if (!ssl.getTrackingPlayers().isEmpty()) return true;
        if (PhysicsStaffTracker.isSubLevelBeingDragged(ssl.getUniqueId())) return true;
        if (nearestPlayerDistance(space, pos) < WAKE_DISTANCE) return true;
        if (nearEdge(pos)) return true;
        return nearPlanet(space, ssl, pos);
    }

    // у края мира корабль должен тормозить активной физикой, спящим он пролетит сквозь буфер
    private static boolean nearEdge(Vector3dc pos) {
        double limit = SpaceUtil.SOFT_EDGE_START - EDGE_AWAKE_MARGIN;
        return Math.abs(pos.x()) > limit || Math.abs(pos.y()) > limit || Math.abs(pos.z()) > limit;
    }

    private static double nearestPlayerDistance(ServerLevel space, Vector3dc pos) {
        double best = Double.MAX_VALUE;
        for (ServerPlayer p : space.players()) {
            best = Math.min(best, Math.sqrt(p.distanceToSqr(pos.x(), pos.y(), pos.z())));
        }
        return best;
    }

    private static boolean nearPlanet(ServerLevel space, ServerSubLevel ssl, Vector3dc pos) {
        for (OrbitManager.Planet p : OrbitManager.getPlanets()) {
            if (p.dimensionName == null) continue;
            Vec3 local = OrbitManager.getPlanetPositionFromSpace(p.name, pos.x(), pos.y(), pos.z());
            double r = p.collisionRadius + PLANET_AWAKE_DISTANCE;
            if (Math.abs(local.x) < r && Math.abs(local.y) < r && Math.abs(local.z) < r) return true;
        }
        return false;
    }

    // ограничиваем расчетный дрейф серединой буфера мягкой границы
    private static Vector3d predictedPosition(ServerSubLevel ssl, Sleep s, long now) {
        double t = Math.max(0.0, (now - s.since) / 20.0);
        Vector3d p = new Vector3d(s.lin).mul(t).add(s.pos);
        double far = SpaceUtil.SOFT_EDGE_START + SpaceUtil.SOFT_EDGE_DEPTH * 0.5;
        p.set(Math.max(-far, Math.min(far, p.x)), Math.max(-far, Math.min(far, p.y)), Math.max(-far, Math.min(far, p.z)));
        return p;
    }

    private static void sleep(ServerSubLevel ssl, long now) {
        Vector3d lin = new Vector3d(ssl.latestLinearVelocity);
        Vector3d ang = new Vector3d(ssl.latestAngularVelocity);
        DORMANT.put(ssl.getUniqueId(), new Sleep(lin, ang, new Vector3d(ssl.logicalPose().position()),
                new Quaterniond(ssl.logicalPose().orientation()), now));
        LONELY_SINCE.remove(ssl.getUniqueId());
        SpacePhysicsManager.getInstance().setVelocities(ssl, new Vector3d(), new Vector3d());
        LOGGER.debug("[Dormant] ship {} sleeps (drift {} b/s)", ssl.getUniqueId(), Math.round(lin.length()));
    }

    private static Quaterniond rotationAt(Sleep s, long now) {
        double t = (now - s.since) / 20.0;
        Quaterniond rot = new Quaterniond(s.rot);
        double w = s.ang.length();
        if (w > 1e-6) {
            new Quaterniond().fromAxisAngleRad(s.ang.x / w, s.ang.y / w, s.ang.z / w, w * t).mul(rot, rot);
            rot.normalize();
        }
        return rot;
    }

    private static void wake(ServerSubLevel ssl, Sleep s, long now) {
        DORMANT.remove(ssl.getUniqueId());
        double t = (now - s.since) / 20.0;
        Vector3d pos = predictedPosition(ssl, s, now);
        Quaterniond rot = rotationAt(s, now);
        ssl.logicalPose().position().set(pos);
        ssl.logicalPose().orientation().set(rot);
        ssl.updateLastPose();
        ssl.lastNetworkedPose().set((Pose3dc) ssl.logicalPose());
        ssl.updateBoundingBox();
        ssl.forceUpdateGlobalBounds();
        SpacePhysicsManager.getInstance().teleportShip(ssl, pos, rot);
        SpacePhysicsManager.getInstance().setVelocities(ssl, s.lin, s.ang);
        ssl.setLastNetworkedStopped(false);
        LOGGER.debug("[Dormant] ship {} wakes after {} s, drifted {} blocks", ssl.getUniqueId(), Math.round(t), Math.round(s.lin.length() * t));
    }

    public static void wakeAll(MinecraftServer server) {
        ServerLevel space = server.getLevel(SpaceUtil.SPACE);
        ServerSubLevelContainer container = space != null ? ServerSubLevelContainer.getContainer(space) : null;
        if (container != null) {
            long now = space.getGameTime();
            for (Map.Entry<UUID, Sleep> e : new ArrayList<>(DORMANT.entrySet())) {
                if (container.getSubLevel(e.getKey()) instanceof ServerSubLevel ssl && !ssl.isRemoved()) {
                    wake(ssl, e.getValue(), now);
                }
            }
        }
        DORMANT.clear();
        LONELY_SINCE.clear();
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        wakeAll(event.getServer());
    }

    // перед сейвом будим все корабли, чтобы Sable записал актуальные координаты и скорость
    @SubscribeEvent
    public static void onLevelSave(LevelEvent.Save event) {
        if (event.getLevel() instanceof ServerLevel level && SpaceUtil.isSpaceLevel(level) && !DORMANT.isEmpty()) {
            wakeAll(level.getServer());
        }
    }

    public static void cleanUp() {
        DORMANT.clear();
        LONELY_SINCE.clear();
    }
}
