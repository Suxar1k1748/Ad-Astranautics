package com.ad_astranautics.core.server;

import com.ad_astranautics.core.orbit.OrbitManager;
import com.ad_astranautics.core.orbit.OrbitalMechanics;
import com.ad_astranautics.core.orbit.PlanetFrame;
import com.ad_astranautics.core.physics.SpacePhysicsManager;
import com.ad_astranautics.core.space.SpaceChunkStreamer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import com.ad_astranautics.core.util.SpaceUtil;

public final class PlanetApproach {

    public static final double ENTRY_SPEED = 140.0;
    public static final double MAX_ARRIVAL_SPEED = 240.0;

    private static final double TICK = 0.05;

    public record PlanetProfile(
            double zoneRadiusMultiplier,
            double entrySpeed,
            double maxArrivalSpeed,
            double approachDecel
    ) {
        public double approachRadius(@org.jetbrains.annotations.Nullable OrbitManager.Planet planet) {
            double halfExtent = (planet != null && planet.collisionRadius > 0.0) ? planet.collisionRadius : 8_000.0;
            return halfExtent * zoneRadiusMultiplier;
        }
    }

    private static final PlanetProfile DEFAULT_PROFILE = new PlanetProfile(2.00, 130.0, 220.0, 45.0);
    private static final Map<String, PlanetProfile> PROFILES = Map.of(
            "moon", new PlanetProfile(2.40, 100.0, 180.0, 35.0),
            "mercury", new PlanetProfile(2.30, 110.0, 190.0, 38.0),
            "mars", new PlanetProfile(2.10, 120.0, 200.0, 42.0),
            "glacio", new PlanetProfile(1.90, 130.0, 220.0, 48.0),
            "venus", new PlanetProfile(1.90, 130.0, 220.0, 50.0),
            "earth", new PlanetProfile(1.25, 140.0, 240.0, 55.0)
    );

    private static final double MAX_BRAKING_DISTANCE = 10_000.0;

    private static final Map<UUID, Long> LAST_PRELOAD = new ConcurrentHashMap<>();

    private PlanetApproach() {
    }

    public static PlanetProfile profileFor(@org.jetbrains.annotations.Nullable OrbitManager.Planet p) {
        if (p == null || p.name == null) {
            return DEFAULT_PROFILE;
        }
        return PROFILES.getOrDefault(p.name, DEFAULT_PROFILE);
    }

    public static Vector3d computeBrakedVelocity(
            OrbitManager.Planet planet,
            double distance,
            Vector3d velocity,
            Vector3d towardSurfaceDir
    ) {
        return computeBrakedVelocity(planet, distance, velocity, towardSurfaceDir, towardSurfaceDir);
    }

    // берем максимум сближения к ближайшей грани и к центру куба в системе отсчёта планеты
    public static Vector3d computeBrakedVelocity(
            OrbitManager.Planet planet,
            double distance,
            Vector3d velocity,
            @org.jetbrains.annotations.Nullable Vector3d towardSurfaceDir,
            @org.jetbrains.annotations.Nullable Vector3d towardCenterDir
    ) {
        Vector3d result = new Vector3d(velocity);
        if (planet == null || velocity == null) {
            return result;
        }
        PlanetProfile profile = profileFor(planet);
        double R = profile.approachRadius(planet);
        if (distance > R || distance < 1.0) {
            return result;
        }

        Vector3d planetVel = OrbitalMechanics.getPlanetVelocity(planet.name);
        Vector3d relVel = new Vector3d(velocity).sub(planetVel);

        double speed = relVel.length();
        double targetEntry = profile.entrySpeed();
        if (speed <= targetEntry || speed < 1e-6) {
            return result;
        }

        double surfaceClosing = towardSurfaceDir != null ? relVel.dot(towardSurfaceDir) : 0.0;
        double centerClosing = towardCenterDir != null ? relVel.dot(towardCenterDir) : surfaceClosing;
        double approachClosing = Math.max(surfaceClosing, centerClosing);
        if (approachClosing <= 0.0) {
            return result;
        }

        double brakingDist = Math.max(0.0, distance - PlanetFrame.ENTRY_ALTITUDE_OFFSET);
        double a = profile.approachDecel();

        // целевая скорость растет с дистанцией чтобы вдали корабли не ползли, а у ~10000 блоков гасились жестче
        double localTarget = Math.sqrt(targetEntry * targetEntry + 2.0 * a * brakingDist);
        if (speed <= localTarget) {
            return result;
        }

        double outerProximity = 1.0 - Mth.clamp(brakingDist / R, 0.0, 1.0);
        double fadeT = Mth.clamp(outerProximity / 0.12, 0.0, 1.0);
        double edgeFade = fadeT * fadeT * (3.0 - 2.0 * fadeT);

        double innerRadius = Math.min(MAX_BRAKING_DISTANCE, R * 0.70);
        double innerProximity = 1.0 - Mth.clamp(brakingDist / innerRadius, 0.0, 1.0);

        double capZone = Math.min(3_500.0, Math.max(1_800.0, planet.collisionRadius * 0.35));
        double alignment = Mth.clamp(approachClosing / speed, 0.0, 1.0);
        if (distance <= capZone && approachClosing > speed * 0.35) {
            alignment = 1.0;
        } else if (alignment < 0.05) {
            // не тормозим касательный и уходящий от планеты орбитальный разгон
            return result;
        }

        double excessAboveCurve = speed - localTarget;
        double outerWeight = 0.08 + 0.32 * outerProximity;
        double innerBoost = 2.6 * innerProximity * innerProximity;
        double progressiveRate = 0.06 + 1.8 * innerProximity * innerProximity;
        double progressiveDecel = (a * (outerWeight + innerBoost) + excessAboveCurve * progressiveRate)
                * edgeFade * alignment;

        double kinRefSpeed = distance <= capZone ? speed : Math.max(approachClosing, localTarget);
        double kinematicDecel = 0.0;
        if (kinRefSpeed > targetEntry) {
            kinematicDecel = ((kinRefSpeed * kinRefSpeed - targetEntry * targetEntry)
                    / (2.0 * Math.max(brakingDist, 8.0))) * edgeFade;
        }

        double decel = Math.max(progressiveDecel, kinematicDecel);
        if (distance <= capZone) {
            double capTarget = Math.min(profile.maxArrivalSpeed(), MAX_ARRIVAL_SPEED) * 0.92;
            if (speed > capTarget) {
                double capProx = 1.0 - Mth.clamp(brakingDist / capZone, 0.0, 1.0);
                double capExcess = speed - capTarget;
                double capDecel = a * (0.4 + 2.5 * capProx) + capExcess * (0.4 + 3.5 * capProx * capProx);
                double capKin = (speed * speed - capTarget * capTarget) / (2.0 * Math.max(brakingDist, 8.0));
                decel = Math.max(decel, Math.max(capDecel, capKin));
            }
        }

        double maxSlowdown = speed - targetEntry;
        double dv = Math.min(maxSlowdown, decel * TICK);
        if (dv > 1e-4) {
            relVel.mul((speed - dv) / speed);
            result.set(planetVel).add(relVel);
        }
        return result;
    }

    static void tick(ServerLevel space, ServerSubLevel ssl, Vec3 shipPos, long now) {
        OrbitManager.Planet best = null;
        double bestD = Double.MAX_VALUE;
        Vec3 bestSurface = null;
        Vec3 bestLocal = null;
        for (OrbitManager.Planet p : OrbitManager.getPlanets()) {
            if (p.dimensionName == null || p.collisionRadius <= 0.0)
                continue;
            double r = p.collisionRadius;
            Vec3 local = OrbitManager.getPlanetPositionFromSpace(p.name, shipPos.x, shipPos.y, shipPos.z);
            Vec3 closestLocal = new Vec3(Mth.clamp(local.x, -r, r), Mth.clamp(local.y, -r, r),
                    Mth.clamp(local.z, -r, r));
            Vec3 surface = OrbitManager.getSpacePositionFromPlanet(p.name, closestLocal.x, closestLocal.y,
                    closestLocal.z);
            double d = surface.distanceTo(shipPos);
            if (d < bestD) {
                bestD = d;
                best = p;
                bestSurface = surface;
                bestLocal = local;
            }
        }
        if (best == null || bestD < 1.0)
            return;

        PlanetProfile profile = profileFor(best);
        double zoneR = profile.approachRadius(best);
        if (bestD > zoneR)
            return;

        Vector3d v = SpacePhysicsManager.getInstance().getLinearVelocity(ssl);
        Vector3d dirSurface = new Vector3d(
                bestSurface.x - shipPos.x,
                bestSurface.y - shipPos.y,
                bestSurface.z - shipPos.z
        ).div(bestD);

        Vector3d dirCenter = new Vector3d(
                best.x - shipPos.x,
                best.surfaceY - shipPos.y,
                best.z - shipPos.z
        );
        double centerLen = dirCenter.length();
        if (centerLen > 1.0) {
            dirCenter.div(centerLen);
        } else {
            dirCenter.set(dirSurface);
        }

        Vector3d planetVel = OrbitalMechanics.getPlanetVelocity(best.name);
        Vector3d relV = new Vector3d(v).sub(planetVel);
        double approachClosing = Math.max(relV.dot(dirSurface), relV.dot(dirCenter));
        if (approachClosing <= 0.0)
            return;

        Vector3d newV = computeBrakedVelocity(best, bestD, v, dirSurface, dirCenter);
        if (newV.distanceSquared(v) > 1e-6) {
            SpacePhysicsManager.getInstance().setVelocities(ssl, newV, null);
        }

        if (bestD <= Math.min(12_000.0, zoneR) && approachClosing > 5.0) {
            ServerLevel planetLevel = space.getServer()
                    .getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(best.dimensionName)));
            preloadLanding(space, planetLevel, best, bestLocal, bestD, ssl, now);
        }
    }

    // греем чанки посадки раз в секунду, расширяя радиус ближе к планете
    private static void preloadLanding(ServerLevel space, ServerLevel planetLevel, OrbitManager.Planet p, Vec3 local,
            double distance, ServerSubLevel ssl, long now) {
        if (planetLevel == null)
            return;
        Long last = LAST_PRELOAD.get(ssl.getUniqueId());
        if (last != null && now - last < 20L)
            return;
        LAST_PRELOAD.put(ssl.getUniqueId(), now);
        int radius = distance < 600 ? 3 : distance < 2500 ? 2 : 1;
        double[] landingXZ = PlanetTransit.previewLandingXZ(space, p, local, ssl, null);
        int cx = Mth.floor(landingXZ[0]) >> 4;
        int cz = Mth.floor(landingXZ[1]) >> 4;
        planetLevel.getChunkSource().addRegionTicket(SpaceChunkStreamer.SPACE_SHIP_CHUNKS, new ChunkPos(cx, cz), radius,
                ssl.getUniqueId());
    }

    public static Vector3d limitArrival(Level destination, Vector3d velocity) {
        if (velocity == null || SpaceUtil.isSpaceLevel(destination))
            return velocity;
        OrbitManager.Planet planet = destination != null
                ? OrbitManager.getPlanet(destination.dimension().location().toString())
                : null;
        double cap = Math.min(MAX_ARRIVAL_SPEED, profileFor(planet).maxArrivalSpeed());
        double s = velocity.length();
        return s > cap ? new Vector3d(velocity).mul(cap / s) : velocity;
    }

    public static void forget(UUID ship) {
        if (ship != null) {
            LAST_PRELOAD.remove(ship);
        }
    }

    public static void cleanUp() {
        LAST_PRELOAD.clear();
    }
}
