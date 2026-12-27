package com.ad_astranautics.core.space;

import com.ad_astranautics.core.config.Config;
import com.ad_astranautics.core.orbit.OrbitManager;
import com.ad_astranautics.core.orbit.OrbitalMechanics;
import com.ad_astranautics.core.physics.SpacePhysicsManager;
import com.ad_astranautics.core.util.PhysicsStaffTracker;
import com.ad_astranautics.core.util.ShipAerodynamics;
import com.ad_astranautics.core.util.SpaceUtil;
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
    private static final double STOP_LIN_SPEED_SQ = 0.05 * 0.05;
    private static final double STOP_ANG_SPEED_SQ = 0.002 * 0.002;
    private static final int POSE_SYNC_INTERVAL_TICKS = 1;

    private static final class Sleep {
        final Vector3d lin;
        final Vector3d ang;
        final Vector3d pos;
        final Quaterniond rot;
        final double mass;
        long lastTick;
        long lastPoseSyncTick;

        Sleep(Vector3d lin, Vector3d ang, Vector3d pos, Quaterniond rot, double mass, long now) {
            this.lin = lin;
            this.ang = ang;
            this.pos = pos;
            this.rot = rot;
            this.mass = mass;
            this.lastTick = now;
            this.lastPoseSyncTick = now;
        }
    }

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
                advanceSleep(ssl, sleep, now);
                if (mustBeAwake(space, ssl, sleep.pos)) {
                    wake(ssl, sleep, now);
                } else if (now - sleep.lastPoseSyncTick >= POSE_SYNC_INTERVAL_TICKS) {
                    syncDormantPose(ssl, sleep, now);
                }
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
        if (OrbitalMechanics.isOrbitalLocked(ssl.getUniqueId())) return true;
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
        if (OrbitalMechanics.isOrbitalLocked(ssl.getUniqueId())) {
            return false;
        }
        for (OrbitManager.Planet p : OrbitManager.getPlanets()) {
            if (p.dimensionName == null) continue;
            Vec3 local = OrbitManager.getPlanetPositionFromSpace(p.name, pos.x(), pos.y(), pos.z());
            double r = p.collisionRadius + PLANET_AWAKE_DISTANCE;
            if (Math.abs(local.x) < r && Math.abs(local.y) < r && Math.abs(local.z) < r) return true;
        }
        return false;
    }

    // применяем затухание и двигаем спящий плот без Rapier, чтобы метки не замирали и корабль останавливался
    private static void advanceSleep(ServerSubLevel ssl, Sleep s, long now) {
        long elapsedTicks = now - s.lastTick;
        if (elapsedTicks <= 0L) {
            return;
        }
        s.lastTick = now;

        OrbitalMechanics.OrbitLock lock = OrbitalMechanics.getLock(ssl.getUniqueId());
        if (lock != null) {
            OrbitManager.Planet planet = OrbitManager.getPlanet(lock.planetName());
            if (planet != null) {
                s.pos.set(
                        planet.x + lock.offsetX(),
                        planet.surfaceY + lock.offsetY(),
                        planet.z + lock.offsetZ()
                );
                s.lin.zero();
                return;
            }
        }

        double dt = Math.min(0.5, elapsedTicks / 20.0);
        double speedSq = s.lin.lengthSquared();
        if (speedSq > STOP_LIN_SPEED_SQ) {
            double speed = Math.sqrt(speedSq);
            double decelFraction = ShipAerodynamics.computeSpaceLinearDecelFraction(speed, s.mass, dt);
            if (decelFraction > 0.0) {
                s.lin.mul(Math.max(0.0, 1.0 - decelFraction));
            }
            if (s.lin.lengthSquared() <= STOP_LIN_SPEED_SQ) {
                s.lin.zero();
            } else {
                s.pos.fma(dt, s.lin);
                double far = SpaceUtil.SOFT_EDGE_START + SpaceUtil.SOFT_EDGE_DEPTH * 0.5;
                s.pos.set(
                        Math.max(-far, Math.min(far, s.pos.x)),
                        Math.max(-far, Math.min(far, s.pos.y)),
                        Math.max(-far, Math.min(far, s.pos.z))
                );
            }
        } else if (speedSq > 0.0) {
            s.lin.zero();
        }

        double angSq = s.ang.lengthSquared();
        if (angSq > STOP_ANG_SPEED_SQ) {
            double refMass = Math.max(1.0, Config.getEngineReferenceMass());
            double massRatio = refMass / Math.max(1.0, s.mass);
            double massExponent = Config.getSpaceDragMassExponent();
            double angularMassFactor = (massExponent > 0.0)
                    ? Math.clamp(Math.pow(massRatio, massExponent * 0.5), 0.15, 2.0)
                    : 1.0;
            double angularDamping = Math.max(Config.getSpaceAngularDamping(), 0.22) * angularMassFactor;
            if (angularDamping > 0.0) {
                double ka = -Math.expm1(-angularDamping * dt);
                s.ang.mul(Math.max(0.0, 1.0 - ka));
            }
            double w = s.ang.length();
            if (w * w <= STOP_ANG_SPEED_SQ) {
                s.ang.zero();
            } else if (w > 1e-6) {
                new Quaterniond().fromAxisAngleRad(s.ang.x / w, s.ang.y / w, s.ang.z / w, w * dt).mul(s.rot, s.rot);
                s.rot.normalize();
            }
        } else if (angSq > 0.0) {
            s.ang.zero();
        }
    }

    private static void syncDormantPose(ServerSubLevel ssl, Sleep s, long now) {
        s.lastPoseSyncTick = now;
        if (ssl.logicalPose().position().distanceSquared(s.pos) < 1e-4
                && ssl.latestLinearVelocity.lengthSquared() < 1e-6) {
            return;
        }
        ssl.logicalPose().position().set(s.pos);
        ssl.logicalPose().orientation().set(s.rot);
        ssl.updateLastPose();
        ssl.lastNetworkedPose().set((Pose3dc) ssl.logicalPose());
        ssl.latestLinearVelocity.set(s.lin);
        ssl.latestAngularVelocity.set(s.ang);
        if (now % 5 == 0) {
            ssl.updateBoundingBox();
            ssl.forceUpdateGlobalBounds();
        }
    }

    private static void sleep(ServerSubLevel ssl, long now) {
        Vector3d lin = SpacePhysicsManager.getInstance().getLinearVelocity(ssl);
        Vector3d ang = SpacePhysicsManager.getInstance().getAngularVelocity(ssl);
        double mass = Config.getEngineReferenceMass();
        if (ssl.getMassTracker() != null && ssl.getMassTracker().getMass() > 0.0) {
            mass = ssl.getMassTracker().getMass();
        }
        DORMANT.put(ssl.getUniqueId(), new Sleep(
                lin,
                ang,
                new Vector3d(ssl.logicalPose().position()),
                new Quaterniond(ssl.logicalPose().orientation()),
                mass,
                now
        ));
        LONELY_SINCE.remove(ssl.getUniqueId());
        SpacePhysicsManager.getInstance().setVelocities(ssl, new Vector3d(), new Vector3d());
        LOGGER.debug("[Dormant] ship {} sleeps (drift {} b/s)", ssl.getUniqueId(), Math.round(lin.length()));
    }

    private static void wake(ServerSubLevel ssl, Sleep s, long now) {
        DORMANT.remove(ssl.getUniqueId());
        advanceSleep(ssl, s, now);
        ssl.logicalPose().position().set(s.pos);
        ssl.logicalPose().orientation().set(s.rot);
        ssl.updateLastPose();
        ssl.lastNetworkedPose().set((Pose3dc) ssl.logicalPose());
        ssl.updateBoundingBox();
        ssl.forceUpdateGlobalBounds();
        SpacePhysicsManager.getInstance().teleportShip(ssl, s.pos, s.rot);
        SpacePhysicsManager.getInstance().setVelocities(ssl, s.lin, s.ang);
        ssl.setLastNetworkedStopped(s.lin.lengthSquared() <= 1e-6 && s.ang.lengthSquared() <= 1e-6);
        LOGGER.debug("[Dormant] ship {} wakes at ({}, {}, {}), vel {} b/s",
                ssl.getUniqueId(), Math.round(s.pos.x), Math.round(s.pos.y), Math.round(s.pos.z), Math.round(s.lin.length()));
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
