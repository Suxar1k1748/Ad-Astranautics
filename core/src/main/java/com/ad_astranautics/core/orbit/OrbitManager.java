package com.ad_astranautics.core.orbit;

import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.util.LinkedHashMap;
import java.util.Map;
import it.unimi.dsi.fastutil.HashCommon;
import java.util.Collection;

public class OrbitManager {

    private static volatile double virtualOrbitTime = 0.0;
    private static volatile double speedMultiplier = 1.0;
    private static volatile int visualSeed = 0;

    private static volatile double renderOrbitTime = 0.0;
    private static volatile long lastRenderClockNanos = 0L;
    private static volatile boolean renderTimeInitialized = false;

    private static volatile double closestPlanetDistance = 999999.0;
    private static volatile String closestPlanetName = "earth";
    
    private static volatile double lastCx = Double.NaN, lastCy = Double.NaN, lastCz = Double.NaN;

    public record PlanetTransform(double x, double z, double rot) {}

    public static class Planet {
        public final String name;
        public final double baseX;
        public final double baseZ;
        public final double orbitRadius;
        public final double initialAngle;
        public final double omega;
        private volatile double effectiveInitialAngle;
        public final double dayLength; 
        public final double surfaceY;
        public final double collisionRadius;
        public final String parentName; 
        public final String dimensionName;
        public final boolean isStar;
        public final boolean isTidallyLocked;
        public final double tilt;
        public final double yaw;
        public final double roll;
        public final double exitHeight;
        public final double entryHeight;

        private volatile PlanetTransform transform = new PlanetTransform(0.0, 0.0, 0.0);
        public volatile double x, y, z, rot;

        public Planet(String name, double staticX, double staticY, double staticZ, double collisionRadius, double dayLength, String dimensionName, double tilt, double yaw, double roll, double exitHeight, double entryHeight) {
            this.name = name;
            this.baseX = staticX;
            this.baseZ = staticZ;
            this.orbitRadius = 0;
            this.initialAngle = 0;
            this.effectiveInitialAngle = 0;
            this.omega = 0;
            this.dayLength = dayLength;
            this.surfaceY = staticY;
            this.y = staticY;
            this.collisionRadius = collisionRadius;
            this.parentName = null;
            this.dimensionName = dimensionName;
            this.isStar = (dimensionName == null);
            this.isTidallyLocked = (dayLength == -1.0);
            this.tilt = tilt;
            this.yaw = yaw;
            this.roll = roll;
            this.exitHeight = exitHeight;
            this.entryHeight = entryHeight;
            
            setTransform(new PlanetTransform(staticX, staticZ, 0.0));
        }

        public Planet(String name, double staticX, double staticY, double staticZ, double collisionRadius, double dayLength, String dimensionName, double tilt, double yaw, double roll) {
            this(name, staticX, staticY, staticZ, collisionRadius, dayLength, dimensionName, tilt, yaw, roll, 2000.0, 1800.0);
        }

        public Planet(String name, double orbitRadius, double initialAngle, double omega, double dayLength, double surfaceY, double collisionRadius, String parentName, String dimensionName, double tilt, double yaw, double roll, double exitHeight, double entryHeight) {
            this.name = name;
            this.baseX = 0;
            this.baseZ = 0;
            this.orbitRadius = orbitRadius;
            this.initialAngle = initialAngle;
            this.effectiveInitialAngle = initialAngle;
            this.omega = omega;
            this.dayLength = dayLength;
            this.surfaceY = surfaceY;
            this.y = surfaceY;
            this.collisionRadius = collisionRadius;
            this.parentName = parentName;
            this.dimensionName = dimensionName;
            this.isStar = (dimensionName == null);
            this.isTidallyLocked = (dayLength == -1.0);
            this.tilt = tilt;
            this.yaw = yaw;
            this.roll = roll;
            this.exitHeight = exitHeight;
            this.entryHeight = entryHeight;
        }

        public Planet(String name, double orbitRadius, double initialAngle, double omega, double dayLength, double surfaceY, double collisionRadius, String parentName, String dimensionName, double tilt, double yaw, double roll) {
            this(name, orbitRadius, initialAngle, omega, dayLength, surfaceY, collisionRadius, parentName, dimensionName, tilt, yaw, roll, 2000.0, 1800.0);
        }

        public Planet(String name, double orbitRadius, double initialAngle, double omega, double dayLength, double surfaceY, double collisionRadius, String parentName, String dimensionName) {
            this(name, orbitRadius, initialAngle, omega, dayLength, surfaceY, collisionRadius, parentName, dimensionName, 0.0, 0.0, 0.0);
        }

        public Planet(String name, double staticX, double staticZ, String dimensionName) {
            this(name, staticX, 0.0, staticZ, 0.0, 0.0, dimensionName, 0.0, 0.0, 0.0);
        }

        public double getEffectiveInitialAngle() {
            return this.effectiveInitialAngle;
        }

        private void updateEffectiveInitialAngle(int seed) {
            if (this.orbitRadius > 0.0) {
                this.effectiveInitialAngle = this.initialAngle + seededAngleOffset(this.name, seed);
            } else {
                this.effectiveInitialAngle = this.initialAngle;
            }
        }

        public PlanetTransform getTransform() {
            return this.transform;
        }

        public void setTransform(PlanetTransform t) {
            this.transform = t;
            this.x = t.x();
            this.y = this.surfaceY;
            this.z = t.z();
            this.rot = t.rot();
        }
    }

    private static final Map<String, Planet> PLANETS = new LinkedHashMap<>();

    static {
        PLANETS.put("sun", new Planet("sun", 0.0, 0.0, 0.0, 320000.0, 0.0, null, 7.0, 0.0, 0.0, 10000.0, 10000.0));
        // синее солнце и гласио унесены далеко от желтого, но с запасом до мягкой границы космоса 20M
        PLANETS.put("blue_sun", new Planet("blue_sun", 16900000.0, 3000000.0, 16900000.0, 400000.0, 0.0, null, 12.0, 15.0, 0.0, 10000.0, 10000.0));

        // год земли 4 реальные недели при 72000 тиках в час, остальные орбиты в тех же пропорцяих
        final double realHourTicks = 72_000.0;
        final double earthYearTicks = 672.0 * realHourTicks;
        PLANETS.put("mercury", new Planet("mercury", 2_560_000.0, 0.0, (2.0 * Math.PI) / (162.0 * realHourTicks), 144000.0, 600.0, 6000.0, "sun", "ad_astra:mercury", 2.0, 20.0, 0.0, 1900.0, 1750.0));
        PLANETS.put("venus", new Planet("venus", 6_350_000.0, 0.0, (2.0 * Math.PI) / (414.0 * realHourTicks), 192000.0, -900.0, 14000.0, "sun", "ad_astra:venus", -5.0, 30.0, 2.0, 2600.0, 2400.0));
        PLANETS.put("earth", new Planet("earth", 11_040_000.0, 0.0, (2.0 * Math.PI) / earthYearTicks, 48000.0, 300.0, 16000.0, "sun", "minecraft:overworld", 16.0, 25.0, 5.0, 3000.0, 2800.0));
        PLANETS.put("moon", new Planet("moon", 790_000.0, 0.0, (2.0 * Math.PI) / (54.0 * realHourTicks), -1.0, 1050.0, 5000.0, "earth", "ad_astra:moon", 8.0, 15.0, 0.0, 1700.0, 1550.0));
        PLANETS.put("mars", new Planet("mars", 18_000_000.0, 0.0, (2.0 * Math.PI) / (1264.0 * realHourTicks), 49200.0, 1500.0, 9000.0, "sun", "ad_astra:mars", 25.0, -20.0, -4.0, 2400.0, 2200.0));

        PLANETS.put("glacio", new Planet("glacio", 2_060_000.0, 0.0, (2.0 * Math.PI) / (128.0 * realHourTicks), 28800.0, 3000000.0, 13000.0, "blue_sun", "ad_astra:glacio", 35.0, 40.0, 8.0, 2800.0, 2600.0));

        recomputeSeededAngles();
        updateCachesSync();
    }

    public static double getVirtualTime() {
        return virtualOrbitTime;
    }

    public static void setVirtualTime(double time) {
        virtualOrbitTime = time;
        updateCachesSync();
        if (!renderTimeInitialized || Math.abs(time - renderOrbitTime) > 20.0) {
            renderOrbitTime = time;
            lastRenderClockNanos = System.nanoTime();
            renderTimeInitialized = true;
        }
    }

    // плавно догоняем серверное время в рендере с мертвой зоной, чтобы не дергать орбиты на лагах
    public static void stepRenderTime(boolean paused) {
        long now = System.nanoTime();
        double targetBase = virtualOrbitTime;
        if (!renderTimeInitialized) {
            renderOrbitTime = targetBase;
            lastRenderClockNanos = now;
            renderTimeInitialized = true;
            return;
        }
        double dt = Math.max(0.0, Math.min(0.05, (now - lastRenderClockNanos) * 1.0e-9));
        lastRenderClockNanos = now;
        if (paused || dt <= 0.0) {
            return;
        }
        double speed = speedMultiplier;
        renderOrbitTime += dt * 20.0 * speed;

        if (Math.abs(speed) < 1e-6) {
            double err = targetBase - renderOrbitTime;
            if (Math.abs(err) > 20.0) {
                renderOrbitTime = targetBase;
            } else {
                renderOrbitTime += err * (1.0 - Math.exp(-6.0 * dt));
            }
            return;
        }

        double targetMid = targetBase + 0.5 * speed;
        double error = targetMid - renderOrbitTime;
        double absErr = Math.abs(error);
        if (absErr > 20.0) {
            renderOrbitTime = targetBase;
        } else {
            double deadband = Math.max(0.05, 0.75 * Math.abs(speed));
            if (absErr > deadband) {
                double excess = error - Math.copySign(deadband, error);
                renderOrbitTime += excess * (1.0 - Math.exp(-3.5 * dt));
            }
        }
    }

    public static double getRenderTime() {
        return renderTimeInitialized ? renderOrbitTime : virtualOrbitTime;
    }

    public static void resetRenderClock() {
        renderTimeInitialized = false;
        renderOrbitTime = virtualOrbitTime;
        lastRenderClockNanos = 0L;
    }

    public static double getSpeedMultiplier() {
        return speedMultiplier;
    }

    public static void setSpeedMultiplier(double speed) {
        speedMultiplier = speed;
    }

    public static int getVisualSeed() {
        return visualSeed;
    }

    private static double seededAngleOffset(String planetName, int seed) {
        long nameMix = planetName.hashCode() * 0xBF58476D1CE4E5B9L;
        long seedMix = Integer.toUnsignedLong(seed) * 0x9E3779B97F4A7C15L;
        long h = HashCommon.murmurHash3(seedMix ^ nameMix ^ 0x94D049BB133111EBL);
        double unit = (h >>> 11) * 0x1.0p-53;
        return unit * (2.0 * Math.PI);
    }

    private static void recomputeSeededAngles() {
        int seed = visualSeed;
        for (Planet p : PLANETS.values()) {
            p.updateEffectiveInitialAngle(seed);
        }
    }

    public static void setVisualSeed(int seed) {
        visualSeed = seed;
        recomputeSeededAngles();
        updateCachesSync();
    }

    public static void resetSession() {
        virtualOrbitTime = 0.0;
        speedMultiplier = 1.0;
        visualSeed = 0;
        renderTimeInitialized = false;
        renderOrbitTime = 0.0;
        lastRenderClockNanos = 0L;
        closestPlanetDistance = 999999.0;
        closestPlanetName = "earth";
        lastCx = Double.NaN;
        lastCy = Double.NaN;
        lastCz = Double.NaN;
        recomputeSeededAngles();
        updateCachesSync();
    }
    
    public static Collection<Planet> getPlanets() {
        return PLANETS.values();
    }

    public static void tick() {
        virtualOrbitTime += speedMultiplier;
        updateCachesSync();
    }

    public static void updateCachesSync() {
        double time = virtualOrbitTime;

        for (Planet p : PLANETS.values()) {
            if (p.isStar) {
                continue;
            }
            p.setTransform(evaluateTransformAtTime(p, time));
        }
    }

    private static PlanetTransform evaluateTransformAtTime(Planet p, double time) {
        if (p.isStar) {
            return p.getTransform();
        }
        double newX = p.baseX;
        double newZ = p.baseZ;

        if (p.orbitRadius > 0.0) {
            double parentX = 0.0;
            double parentZ = 0.0;

            if (p.parentName != null) {
                Planet parent = PLANETS.get(p.parentName);
                if (parent != null) {
                    PlanetTransform pt = evaluateTransformAtTime(parent, time);
                    parentX = pt.x();
                    parentZ = pt.z();
                }
            }

            double angle = p.getEffectiveInitialAngle() + p.omega * time;
            newX = parentX + p.orbitRadius * Math.cos(angle);
            newZ = parentZ + p.orbitRadius * Math.sin(angle);
        }

        double newRot;
        if (p.isTidallyLocked) {
            newRot = p.getEffectiveInitialAngle() + p.omega * time;
        } else if (p.dayLength > 0.0) {
            newRot = ((time % p.dayLength) / p.dayLength) * 2.0 * Math.PI;
        } else {
            newRot = 0.0;
        }
        return new PlanetTransform(newX, newZ, newRot);
    }

    public static double getPlanetX(String planetName) {
        Planet p = PLANETS.get(planetName);
        return p != null ? p.getTransform().x() : 0.0;
    }

    public static double getPlanetZ(String planetName) {
        Planet p = PLANETS.get(planetName);
        return p != null ? p.getTransform().z() : 0.0;
    }

    public static double getPlanetRotation(String planetName) {
        Planet p = PLANETS.get(planetName);
        return p != null ? p.getTransform().rot() : 0.0;
    }

    public static double getRenderPlanetX(String planetName) {
        Planet p = PLANETS.get(planetName);
        if (p == null) return 0.0;
        return p.orbitRadius > 0.0 ? evaluateTransformAtTime(p, getRenderTime()).x() : p.getTransform().x();
    }

    public static double getRenderPlanetZ(String planetName) {
        Planet p = PLANETS.get(planetName);
        if (p == null) return 0.0;
        return p.orbitRadius > 0.0 ? evaluateTransformAtTime(p, getRenderTime()).z() : p.getTransform().z();
    }

    public static double getRenderPlanetRotation(String planetName) {
        Planet p = PLANETS.get(planetName);
        if (p == null) return 0.0;
        return (p.isTidallyLocked || p.dayLength > 0.0) ? evaluateTransformAtTime(p, getRenderTime()).rot() : p.getTransform().rot();
    }

    public static double getPlanetSurfaceY(String planetName) {
        Planet p = PLANETS.get(planetName);
        return p != null ? p.surfaceY : 0.0;
    }

    public static double getPlanetY(String planetName) {
        Planet p = PLANETS.get(planetName);
        return p != null ? p.surfaceY : 0.0;
    }

    public static double getPlanetRadius(String planetName) {
        Planet p = PLANETS.get(planetName);
        return p != null ? p.collisionRadius : 0.0;
    }

    public static Planet getPlanet(String nameOrDim) {
        if (nameOrDim == null) return null;
        Planet p = PLANETS.get(nameOrDim);
        if (p != null) return p;
        for (Planet candidate : PLANETS.values()) {
            if (candidate.dimensionName != null && (candidate.dimensionName.equals(nameOrDim) || candidate.dimensionName.endsWith(":" + nameOrDim))) {
                return candidate;
            }
        }
        return null;
    }

    public static double getExitHeight(String nameOrDim) {
        Planet p = getPlanet(nameOrDim);
        return p != null ? p.exitHeight : 2000.0;
    }

    public static double getEntryHeight(String nameOrDim) {
        Planet p = getPlanet(nameOrDim);
        return p != null ? p.entryHeight : 1800.0;
    }

    public static double getPlanetTilt(String planetName) {
        Planet p = PLANETS.get(planetName);
        return p != null ? p.tilt : 0.0;
    }

    public static double getPlanetYaw(String planetName) {
        Planet p = PLANETS.get(planetName);
        return p != null ? p.yaw : 0.0;
    }

    public static double getPlanetRoll(String planetName) {
        Planet p = PLANETS.get(planetName);
        return p != null ? p.roll : 0.0;
    }

    public static Vec3 getSpacePositionFromPlanet(String planetName, double localX, double localY, double localZ) {
        Planet p = PLANETS.get(planetName);
        if (p == null) return new Vec3(localX, localY, localZ);
        PlanetTransform t = p.getTransform();
        
        Vector3d v = new Vector3d(localX, localY, localZ); // двойная точность обязательна на космических расстояниях в миллионы блоков
        v.rotateY(Math.toRadians(p.yaw) + t.rot());
        v.rotateX(Math.toRadians(p.tilt));
        v.rotateZ(Math.toRadians(p.roll));
        
        return new Vec3(t.x() + v.x(), p.surfaceY + v.y(), t.z() + v.z());
    }
    
    public static Vec3 getPlanetPositionFromSpace(String planetName, double spaceX, double spaceY, double spaceZ) {
        Planet p = PLANETS.get(planetName);
        if (p == null) return new Vec3(spaceX, spaceY, spaceZ);
        PlanetTransform t = p.getTransform();
        
        double dx = spaceX - t.x();
        double dy = spaceY - p.surfaceY;
        double dz = spaceZ - t.z();
        
        Vector3d v = new Vector3d(dx, dy, dz);
        v.rotateZ(-Math.toRadians(p.roll));
        v.rotateX(-Math.toRadians(p.tilt));
        v.rotateY(-(Math.toRadians(p.yaw) + t.rot()));
        
        return new Vec3(v.x(), v.y(), v.z());
    }

    public static void updateClosestPlanet(double cx, double cy, double cz) {
        if (cx == lastCx && cy == lastCy && cz == lastCz) return;
        lastCx = cx; lastCy = cy; lastCz = cz;
        
        closestPlanetDistance = Double.MAX_VALUE;
        closestPlanetName = "earth";

        for (Planet p : PLANETS.values()) {
            if (p.isStar) continue; 
            
            double dist = getSurfaceDistance(cx, cy, cz, p.name);
            if (dist < closestPlanetDistance) {
                closestPlanetDistance = dist;
                closestPlanetName = p.name;
            }
        }
    }

    public static double getClosestPlanetDistance() {
        return closestPlanetDistance;
    }

    public static String getClosestPlanetName() {
        return closestPlanetName;
    }

    public static double getSurfaceDistance(double cx, double cy, double cz, String planetName) {
        Planet p = PLANETS.get(planetName);
        if (p == null) return Double.MAX_VALUE;
        Vec3 local = getPlanetPositionFromSpace(planetName, cx, cy, cz);
        double r = p.collisionRadius;
        double dx = Math.max(0, Math.abs(local.x) - r);
        double dy = Math.max(0, Math.abs(local.y) - r);
        double dz = Math.max(0, Math.abs(local.z) - r);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
