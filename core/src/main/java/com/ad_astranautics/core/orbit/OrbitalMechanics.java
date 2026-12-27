package com.ad_astranautics.core.orbit;

import com.ad_astranautics.core.gravity.GravityFieldManager;
import com.ad_astranautics.core.physics.SpacePhysicsManager;
import com.ad_astranautics.core.server.PlanetApproach;
import com.ad_astranautics.core.space.DormantShips;
import com.ad_astranautics.core.util.PhysicsStaffTracker;
import com.ad_astranautics.core.util.SpaceUtil;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

// орбитальная система отсчёта (SOI) и удержание плотов на орбите планет
public final class OrbitalMechanics {

    public static final double MIN_ORBIT_ALTITUDE = 220.0;
    public static final double LOCK_MAX_LIN_SPEED = 6.0;
    public static final double LOCK_MAX_ANG_SPEED = 0.08;
    public static final double RELEASE_LIN_SPEED = 10.0;
    public static final double FORCE_DETACH_DELTA_V = 0.45;
    public static final int LOCK_CALM_TICKS = 20;
    private static final double SOI_FADE_BAND = 4_000.0;

    public record OrbitLock(
            String planetName,
            double offsetX,
            double offsetY,
            double offsetZ,
            boolean explicitStation
    ) {}

    private static final Map<String, double[]> PREV_PLANET_POS = new HashMap<>();
    private static final Map<String, double[]> LAST_PLANET_DELTA = new HashMap<>();
    private static final Map<String, double[]> PREV_PLANET_DELTA = new HashMap<>();
    private static final Map<UUID, OrbitLock> LOCKED_SHIPS = new ConcurrentHashMap<>();
    private static final Map<UUID, Vector3d> LAST_LOCK_VEL = new ConcurrentHashMap<>();
    private static final Map<UUID, Double> EXTERNAL_THRUST_ACCUM = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> REATTACH_COOLDOWN_UNTIL = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> CALM_TICKS = new HashMap<>();
    private static final Set<UUID> WAS_DRAGGED = new HashSet<>();

    private OrbitalMechanics() {}

    public static double maxOrbitAltitude(OrbitManager.Planet planet) {
        if (planet == null) return 4_000.0;
        return Math.max(4_000.0, planet.collisionRadius * 0.75);
    }

    public static boolean isCalmForOrbit(Vector3dc relativeLinearVelocity, Vector3dc angularVelocity) {
        return relativeLinearVelocity.length() < LOCK_MAX_LIN_SPEED
                && angularVelocity.length() < LOCK_MAX_ANG_SPEED;
    }

    public static boolean isOrbitalLocked(@Nullable UUID shipId) {
        return shipId != null && LOCKED_SHIPS.containsKey(shipId);
    }

    @Nullable
    public static OrbitLock getLock(@Nullable UUID shipId) {
        return shipId != null ? LOCKED_SHIPS.get(shipId) : null;
    }

    public static void lockToOrbit(ServerSubLevel ssl, OrbitManager.Planet planet, boolean explicitStation) {
        if (ssl == null || ssl.isRemoved() || planet == null) return;
        Vector3dc pos = ssl.logicalPose().position();
        OrbitLock lock = new OrbitLock(
                planet.name,
                pos.x() - planet.x,
                pos.y() - planet.surfaceY,
                pos.z() - planet.z,
                explicitStation
        );
        LOCKED_SHIPS.put(ssl.getUniqueId(), lock);
        CALM_TICKS.remove(ssl.getUniqueId());
    }

    public static void restoreLock(UUID shipId, String planetName, double offX, double offY, double offZ, boolean explicitStation) {
        if (shipId == null || planetName == null || planetName.isEmpty()) return;
        LOCKED_SHIPS.put(shipId, new OrbitLock(planetName, offX, offY, offZ, explicitStation));
        CALM_TICKS.remove(shipId);
    }

    public static void unlock(@Nullable UUID shipId) {
        if (shipId != null) {
            LOCKED_SHIPS.remove(shipId);
            LAST_LOCK_VEL.remove(shipId);
            CALM_TICKS.remove(shipId);
        }
    }

    public static void notifyExternalThrust(@Nullable UUID shipId, double deltaVPerTick, long gameTime) {
        if (shipId == null) return;
        if (deltaVPerTick > 0.0 && Double.isFinite(deltaVPerTick)) {
            EXTERNAL_THRUST_ACCUM.merge(shipId, deltaVPerTick, Double::sum);
        }
        REATTACH_COOLDOWN_UNTIL.put(shipId, gameTime + 40L);
    }

    public static double[] getPlanetDelta(String planetName) {
        double[] d = LAST_PLANET_DELTA.get(planetName);
        return d != null ? d : new double[] { 0.0, 0.0 };
    }

    public static Vector3d getPlanetVelocity(String planetName) {
        double[] d = LAST_PLANET_DELTA.get(planetName);
        if (d == null) return new Vector3d();
        return new Vector3d(d[0] * 20.0, 0.0, d[1] * 20.0);
    }

    public static Vector3d computeSoiVelocity(Vec3 pos) {
        double[] drift = computeSoiDrift(pos);
        return new Vector3d(drift[0] * 20.0, 0.0, drift[1] * 20.0);
    }

    public static double[] computeSoiDrift(Vec3 pos) {
        if (pos == null) return new double[] { 0.0, 0.0 };
        OrbitManager.Planet bestPlanet = null;
        double bestDist = Double.MAX_VALUE;
        for (OrbitManager.Planet p : OrbitManager.getPlanets()) {
            if (p.isStar || p.orbitRadius <= 0.0 || p.dimensionName == null) continue;
            Vec3 local = OrbitManager.getPlanetPositionFromSpace(p.name, pos.x, pos.y, pos.z);
            double d = PlanetFrame.surfaceDistanceToCube(p, local);
            if (d < bestDist) {
                bestDist = d;
                bestPlanet = p;
            }
        }
        if (bestPlanet == null) return new double[] { 0.0, 0.0 };
        double soiRadius = PlanetApproach.profileFor(bestPlanet).approachRadius(bestPlanet);
        if (bestDist > soiRadius) return new double[] { 0.0, 0.0 };

        double[] delta = OrbitManager.getPlanetTickDelta(bestPlanet.name);
        if (delta[0] == 0.0 && delta[1] == 0.0) return new double[] { 0.0, 0.0 };

        double t = Mth.clamp((soiRadius - bestDist) / SOI_FADE_BAND, 0.0, 1.0);
        double alpha = t * t * (3.0 - 2.0 * t);
        return new double[] { delta[0] * alpha, delta[1] * alpha };
    }

    public static void tick(MinecraftServer server) {
        updatePlanetDeltas();

        ServerLevel space = server.getLevel(SpaceUtil.SPACE);
        if (space == null) return;
        ServerSubLevelContainer container = ServerSubLevelContainer.getContainer(space);
        if (container == null) return;

        long now = space.getGameTime();
        for (ServerSubLevel ssl : new ArrayList<>(container.getAllSubLevels())) {
            if (ssl == null || ssl.isRemoved()) continue;
            UUID id = ssl.getUniqueId();

            if (DormantShips.isDormant(ssl)) {
                LAST_LOCK_VEL.remove(id);
                EXTERNAL_THRUST_ACCUM.remove(id);
                continue;
            }

            Vector3dc pos = ssl.logicalPose().position();
            Vector3d linVel = SpacePhysicsManager.getInstance().getLinearVelocity(ssl);
            Vector3d angVel = SpacePhysicsManager.getInstance().getAngularVelocity(ssl);
            boolean dragged = PhysicsStaffTracker.isSubLevelBeingDragged(id);
            Double extObj = EXTERNAL_THRUST_ACCUM.remove(id);
            double extAccum = extObj != null ? extObj : 0.0;

            OrbitLock lock = LOCKED_SHIPS.get(id);
            if (lock != null) {
                OrbitManager.Planet planet = OrbitManager.getPlanet(lock.planetName());
                if (planet == null) {
                    LOCKED_SHIPS.remove(id);
                    LAST_LOCK_VEL.remove(id);
                    continue;
                }
                Vector3d planetVel = getPlanetVelocity(planet.name);
                double[] prevDelta = PREV_PLANET_DELTA.get(planet.name);
                Vector3d prevPlanetVel = prevDelta != null
                        ? new Vector3d(prevDelta[0] * 20.0, 0.0, prevDelta[1] * 20.0)
                        : planetVel;
                // проверяем отрыв относительно скорости планеты с прошлого тика, чтобы резкая смена /orbit speed не отцепляла станцию
                boolean orbitSpeedChanged = planetVel.distanceSquared(prevPlanetVel) > 1.0;
                Vector3d relVel = new Vector3d(linVel).sub(prevPlanetVel);
                Vector3d expectedPrev = LAST_LOCK_VEL.get(id);
                double externalDeltaV = (expectedPrev != null && !orbitSpeedChanged) ? linVel.distance(expectedPrev) : 0.0;
                if (dragged
                        || (!orbitSpeedChanged && relVel.length() >= RELEASE_LIN_SPEED)
                        || (extAccum > 0.01 && relVel.length() >= LOCK_MAX_LIN_SPEED)
                        || extAccum >= FORCE_DETACH_DELTA_V
                        || externalDeltaV >= FORCE_DETACH_DELTA_V) {
                    LOCKED_SHIPS.remove(id);
                    LAST_LOCK_VEL.remove(id);
                    CALM_TICKS.remove(id);
                    REATTACH_COOLDOWN_UNTIL.put(id, now + 40L);
                    continue;
                }
                // пока действует слабая внешняя тяга/сила, не затираем накопленный импульс плота
                if (extAccum > 0.01 || externalDeltaV >= 0.03) {
                    LAST_LOCK_VEL.put(id, new Vector3d(linVel));
                    REATTACH_COOLDOWN_UNTIL.put(id, now + 40L);
                    continue;
                }
                Vector3d targetPos = new Vector3d(
                        planet.x + lock.offsetX(),
                        planet.surfaceY + lock.offsetY(),
                        planet.z + lock.offsetZ()
                );
                Vector3d err = new Vector3d(targetPos).sub(pos.x(), pos.y(), pos.z());
                double errSq = err.lengthSquared();
                if (errSq > 256.0 || orbitSpeedChanged) {
                    // при большом рассинхроне (>16 блоков) или скачке /orbit speed переносим корабль вместе с сущностями
                    Vector3d shift = new Vector3d(targetPos).sub(pos.x(), pos.y(), pos.z());
                    if (errSq > 256.0) {
                        SpacePhysicsManager.getInstance().teleportShip(ssl, targetPos, ssl.logicalPose().orientation());
                        for (Entity e : space.getAllEntities()) {
                            if (e != null && e.isAlive() && !e.isPassenger() && Sable.HELPER.getTrackingSubLevel(e) == ssl) {
                                e.setPos(e.getX() + shift.x, e.getY() + shift.y, e.getZ() + shift.z);
                                e.xo = e.getX();
                                e.yo = e.getY();
                                e.zo = e.getZ();
                            }
                        }
                        ssl.updateLastPose();
                    }
                    SpacePhysicsManager.getInstance().setVelocities(ssl, planetVel, angVel.lengthSquared() > 1e-6 ? new Vector3d() : null);
                    LAST_LOCK_VEL.put(id, new Vector3d(planetVel));
                } else {
                    Vector3d corr = new Vector3d();
                    if (errSq > 1e-6) {
                        corr.set(err).mul(2.0);
                        double maxCorr = Math.max(4.0, planetVel.length() * 0.25);
                        double corrLen = corr.length();
                        if (corrLen > maxCorr) {
                            corr.mul(maxCorr / corrLen);
                        }
                    }
                    Vector3d targetVel = new Vector3d(planetVel).add(corr);
                    SpacePhysicsManager.getInstance().setVelocities(
                            ssl,
                            targetVel,
                            angVel.lengthSquared() > 1e-6 ? new Vector3d() : null
                    );
                    LAST_LOCK_VEL.put(id, targetVel);
                }
                continue;
            }

            OrbitManager.Planet bestPlanet = null;
            double bestDist = Double.MAX_VALUE;
            for (OrbitManager.Planet p : OrbitManager.getPlanets()) {
                if (p.isStar || p.orbitRadius <= 0.0 || p.dimensionName == null) continue;
                Vec3 local = OrbitManager.getPlanetPositionFromSpace(p.name, pos.x(), pos.y(), pos.z());
                double d = PlanetFrame.surfaceDistanceToCube(p, local);
                if (d < bestDist) {
                    bestDist = d;
                    bestPlanet = p;
                }
            }
            if (bestPlanet == null) {
                CALM_TICKS.remove(id);
                continue;
            }

            Vector3d planetVel = getPlanetVelocity(bestPlanet.name);
            Vector3d relVel = new Vector3d(linVel).sub(planetVel);
            double maxAlt = maxOrbitAltitude(bestPlanet);

            if (dragged) {
                WAS_DRAGGED.add(id);
                CALM_TICKS.remove(id);
                continue;
            }
            boolean justReleasedFromStaff = WAS_DRAGGED.remove(id);
            if (justReleasedFromStaff
                    && bestDist >= MIN_ORBIT_ALTITUDE
                    && bestDist <= maxAlt
                    && relVel.length() < RELEASE_LIN_SPEED) {
                // при отпускании физ-стаффом на орбите сразу переводим плот в систему отсчёта планеты
                SpacePhysicsManager.getInstance().setVelocities(ssl, planetVel, angVel.lengthSquared() > 1e-6 ? new Vector3d() : null);
                lockToOrbit(ssl, bestPlanet, false);
                continue;
            }

            boolean onCooldown = now < REATTACH_COOLDOWN_UNTIL.getOrDefault(id, 0L);
            if (!onCooldown
                    && bestDist >= MIN_ORBIT_ALTITUDE
                    && bestDist <= maxAlt
                    && isCalmForOrbit(relVel, angVel)) {
                int calm = CALM_TICKS.getOrDefault(id, 0) + 1;
                if (calm >= LOCK_CALM_TICKS) {
                    SpacePhysicsManager.getInstance().setVelocities(ssl, planetVel, angVel.lengthSquared() > 1e-6 ? new Vector3d() : null);
                    lockToOrbit(ssl, bestPlanet, false);
                    continue;
                }
                CALM_TICKS.put(id, calm);
            } else {
                CALM_TICKS.remove(id);
            }

            double soiRadius = PlanetApproach.profileFor(bestPlanet).approachRadius(bestPlanet);
            if (bestDist <= soiRadius) {
                double[] delta = LAST_PLANET_DELTA.get(bestPlanet.name);
                if (delta != null && (delta[0] != 0.0 || delta[1] != 0.0)) {
                    double[] prevDelta = PREV_PLANET_DELTA.get(bestPlanet.name);
                    if (prevDelta != null) {
                        double t = Mth.clamp((soiRadius - bestDist) / SOI_FADE_BAND, 0.0, 1.0);
                        double alpha = t * t * (3.0 - 2.0 * t);
                        Vector3d frameJump = new Vector3d(
                                (delta[0] - prevDelta[0]) * 20.0 * alpha,
                                0.0,
                                (delta[1] - prevDelta[1]) * 20.0 * alpha
                        );
                        if (frameJump.lengthSquared() > 1e-4) {
                            SpacePhysicsManager.getInstance().setVelocities(ssl, new Vector3d(linVel).add(frameJump), null);
                        }
                    }
                    // скорость SOI вносится через относительное затухание в ServerSubLevelPhysicsMixin, будим тело чтобы Rapier не засыпал
                    SpacePhysicsManager.getInstance().wakeUp(ssl);
                }
            }
        }

        LOCKED_SHIPS.keySet().removeIf(id -> !(container.getSubLevel(id) instanceof ServerSubLevel s) || s.isRemoved() || s.getLevel() != space);
        LAST_LOCK_VEL.keySet().removeIf(id -> !LOCKED_SHIPS.containsKey(id));
        EXTERNAL_THRUST_ACCUM.keySet().removeIf(id -> !(container.getSubLevel(id) instanceof ServerSubLevel s) || s.isRemoved() || s.getLevel() != space);
        REATTACH_COOLDOWN_UNTIL.keySet().removeIf(id -> !(container.getSubLevel(id) instanceof ServerSubLevel s) || s.isRemoved() || s.getLevel() != space);
        CALM_TICKS.keySet().removeIf(id -> !(container.getSubLevel(id) instanceof ServerSubLevel s) || s.isRemoved() || s.getLevel() != space);
        WAS_DRAGGED.removeIf(id -> !(container.getSubLevel(id) instanceof ServerSubLevel s) || s.isRemoved() || s.getLevel() != space);

        for (Entity entity : space.getAllEntities()) {
            if (entity == null || !entity.isAlive() || entity.isPassenger()) continue;
            if (entity instanceof ServerPlayer sp && sp.isChangingDimension()) continue;
            if (Sable.HELPER.getContaining(entity) != null) continue;
            if (Sable.HELPER.getTrackingSubLevel(entity) != null) continue;
            GravityFieldManager.GravityFieldResult grav = GravityFieldManager.getGravityFieldAt(space, entity.position());
            if (grav.isArtificial()) {
                if (grav.sourceSubLevel() != null && !grav.sourceSubLevel().isRemoved()) {
                    var sPos = grav.sourceSubLevel().logicalPose().position();
                    var sLast = grav.sourceSubLevel().lastPose().position();
                    double sdx = sPos.x() - sLast.x();
                    double sdy = sPos.y() - sLast.y();
                    double sdz = sPos.z() - sLast.z();
                    if (sdx != 0.0 || sdy != 0.0 || sdz != 0.0) {
                        entity.setPos(entity.getX() + sdx, entity.getY() + sdy, entity.getZ() + sdz);
                        entity.xo += sdx;
                        entity.yo += sdy;
                        entity.zo += sdz;
                    }
                }
                continue;
            }
            double[] drift = computeSoiDrift(entity.position());
            if (drift[0] != 0.0 || drift[1] != 0.0) {
                entity.setPos(entity.getX() + drift[0], entity.getY(), entity.getZ() + drift[1]);
                entity.xo += drift[0];
                entity.zo += drift[1];
            }
        }
    }

    private static void updatePlanetDeltas() {
        for (OrbitManager.Planet p : OrbitManager.getPlanets()) {
            if (p.isStar || p.orbitRadius <= 0.0) continue;
            double[] prev = PREV_PLANET_POS.get(p.name);
            if (prev == null) {
                PREV_PLANET_POS.put(p.name, new double[] { p.x, p.z });
                LAST_PLANET_DELTA.put(p.name, new double[] { 0.0, 0.0 });
                PREV_PLANET_DELTA.put(p.name, new double[] { 0.0, 0.0 });
            } else {
                double[] curDelta = LAST_PLANET_DELTA.get(p.name);
                if (curDelta != null) {
                    PREV_PLANET_DELTA.put(p.name, new double[] { curDelta[0], curDelta[1] });
                }
                double dx = p.x - prev[0];
                double dz = p.z - prev[1];
                prev[0] = p.x;
                prev[1] = p.z;
                LAST_PLANET_DELTA.put(p.name, new double[] { dx, dz });
            }
        }
    }

    public static void cleanUp() {
        PREV_PLANET_POS.clear();
        LAST_PLANET_DELTA.clear();
        PREV_PLANET_DELTA.clear();
        LOCKED_SHIPS.clear();
        LAST_LOCK_VEL.clear();
        EXTERNAL_THRUST_ACCUM.clear();
        REATTACH_COOLDOWN_UNTIL.clear();
        CALM_TICKS.clear();
        WAS_DRAGGED.clear();
    }
}
