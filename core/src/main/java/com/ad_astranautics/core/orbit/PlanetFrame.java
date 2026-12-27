package com.ad_astranautics.core.orbit;

import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class PlanetFrame {

    public static final String NBT_ROOT = "ad_astranautics.planetFrames";
    private static final ConcurrentHashMap<String, FaceState> CLIENT_STATES = new ConcurrentHashMap<>();
    private static volatile long clientTeleportMuteUntilMs = 0L;
    public static final double SPAWN_ALTITUDE_OFFSET = 450.0;
    public static final double ENTRY_ALTITUDE_OFFSET = 140.0;
    public static final double SURFACE_VISUAL_START_Y = 480.0;
    public static final double SURFACE_VISUAL_CLOSE_ALTITUDE = 45.0;
    public static final double MAX_FACE_UV_FRACTION = 0.90;
    public static final double WORLD_BORDER_SAFE_LIMIT = 29_999_000.0;

    private PlanetFrame() {}

    public enum CubeFace {
        TOP("top", 0.0, 1.0, 0.0, true),
        BOTTOM("bottom", 0.0, -1.0, 0.0, true),
        EAST("east", 1.0, 0.0, 0.0, false),
        WEST("west", -1.0, 0.0, 0.0, false),
        SOUTH("south", 0.0, 0.0, 1.0, false),
        NORTH("north", 0.0, 0.0, -1.0, false);

        private final String id;
        public final double normalX;
        public final double normalY;
        public final double normalZ;
        private final boolean vertical;

        CubeFace(String id, double normalX, double normalY, double normalZ, boolean vertical) {
            this.id = id;
            this.normalX = normalX;
            this.normalY = normalY;
            this.normalZ = normalZ;
            this.vertical = vertical;
        }

        public String id() {
            return id;
        }

        public boolean isVertical() {
            return vertical;
        }

        public static CubeFace fromId(String id) {
            if (id != null) {
                for (CubeFace face : values()) {
                    if (face.id.equalsIgnoreCase(id)) {
                        return face;
                    }
                }
            }
            return TOP;
        }

        public Quaterniond faceRotation() {
            // в JOML 1.10.5 rotationX битый, пишет sin 0 cos 0, поэтому крутим единичный кватернион через rotateX/rotateZ
            return switch (this) {
                case TOP -> new Quaterniond();
                case BOTTOM -> new Quaterniond().rotateX(Math.PI);
                case EAST -> new Quaterniond().rotateZ(-Math.PI / 2.0);
                case WEST -> new Quaterniond().rotateZ(Math.PI / 2.0);
                case SOUTH -> new Quaterniond().rotateX(Math.PI / 2.0);
                case NORTH -> new Quaterniond().rotateX(-Math.PI / 2.0);
            };
        }

        public static CubeFace detect(Vec3 localPos) {
            if (localPos == null) return TOP;
            double ax = Math.abs(localPos.x);
            double ay = Math.abs(localPos.y);
            double az = Math.abs(localPos.z);
            if (ay >= ax && ay >= az) {
                return localPos.y >= 0.0 ? TOP : BOTTOM;
            }
            if (ax >= ay && ax >= az) {
                return localPos.x >= 0.0 ? EAST : WEST;
            }
            return localPos.z >= 0.0 ? SOUTH : NORTH;
        }

        public double[] projectUV(Vec3 localPos) {
            Vector3d v = faceRotation().transformInverse(new Vector3d(localPos.x, localPos.y, localPos.z));
            return new double[] { v.x, v.z };
        }

        public Vector3d pointAtAltitude(double collisionRadius, double faceU, double faceV, double altitudeOffset) {
            return faceRotation().transform(new Vector3d(faceU, collisionRadius + altitudeOffset, faceV));
        }
    }

    public record FaceState(
            CubeFace face,
            double faceU,
            double faceV,
            double anchorX,
            double anchorZ,
            boolean hasAnchor,
            double departureX,
            double departureZ,
            boolean hasDeparture
    ) {
        public static final FaceState DEFAULT = new FaceState(CubeFace.TOP, 0.0, 0.0, 0.0, 0.0, false, 0.0, 0.0, false);

        public FaceState withDeparture(CubeFace face, double faceU, double faceV, double anchorX, double anchorZ, double depX, double depZ) {
            return new FaceState(face, faceU, faceV, anchorX, anchorZ, true, depX, depZ, true);
        }

        public FaceState withArrival(CubeFace face, double faceU, double faceV, double anchorX, double anchorZ) {
            return new FaceState(face, faceU, faceV, anchorX, anchorZ, true, this.departureX, this.departureZ, this.hasDeparture);
        }

        public CompoundTag toTag() {
            CompoundTag tag = new CompoundTag();
            tag.putString("face", face.id());
            tag.putDouble("faceU", faceU);
            tag.putDouble("faceV", faceV);
            tag.putDouble("anchorX", anchorX);
            tag.putDouble("anchorZ", anchorZ);
            tag.putBoolean("hasAnchor", hasAnchor);
            tag.putDouble("departureX", departureX);
            tag.putDouble("departureZ", departureZ);
            tag.putBoolean("hasDeparture", hasDeparture);
            return tag;
        }

        public static FaceState fromTag(CompoundTag tag) {
            if (tag == null || tag.isEmpty()) return DEFAULT;
            return new FaceState(
                    CubeFace.fromId(tag.getString("face")),
                    tag.getDouble("faceU"),
                    tag.getDouble("faceV"),
                    tag.getDouble("anchorX"),
                    tag.getDouble("anchorZ"),
                    tag.getBoolean("hasAnchor"),
                    tag.getDouble("departureX"),
                    tag.getDouble("departureZ"),
                    tag.getBoolean("hasDeparture")
            );
        }
    }

    public static double planetSpinRad(OrbitManager.Planet planet) {
        return spinRad(planet, false);
    }

    public static double renderPlanetSpinRad(OrbitManager.Planet planet) {
        return spinRad(planet, true);
    }

    private static double spinRad(OrbitManager.Planet planet, boolean render) {
        if (planet == null) return 0.0;
        double rot = render ? OrbitManager.getRenderPlanetRotation(planet.name) : OrbitManager.getPlanetRotation(planet.name);
        return Math.toRadians(planet.yaw) + rot;
    }

    // порядок поворота куба в космосе: Rz roll, затем Rx tilt, затем Ry yaw и spin
    public static Quaterniond planetOrientation(OrbitManager.Planet planet) {
        return orientationForSpin(planet, spinRad(planet, false));
    }

    public static Quaterniond renderPlanetOrientation(OrbitManager.Planet planet) {
        return orientationForSpin(planet, spinRad(planet, true));
    }

    private static Quaterniond orientationForSpin(OrbitManager.Planet planet, double spinRad) {
        if (planet == null) return new Quaterniond();
        return new Quaterniond()
                .rotateZ(Math.toRadians(planet.roll))
                .rotateX(Math.toRadians(planet.tilt))
                .rotateY(spinRad);
    }

    // боковые грани крутятся вместе с планетой по Y, чтобы взлет всегда уводил строго наружу от грани
    public static Quaterniond frameRotation(OrbitManager.Planet planet, CubeFace face) {
        return frameRotationForSpin(face, planet, spinRad(planet, false));
    }

    public static Quaterniond renderFrameRotation(OrbitManager.Planet planet, CubeFace face) {
        return frameRotationForSpin(face, planet, spinRad(planet, true));
    }

    private static Quaterniond frameRotationForSpin(CubeFace face, OrbitManager.Planet planet, double spinRad) {
        CubeFace safeFace = face != null ? face : CubeFace.TOP;
        if (safeFace == CubeFace.TOP && planet != null && "moon".equals(planet.name)) {
            return new Quaterniond()
                    .rotateZ(Math.toRadians(planet.roll))
                    .rotateX(Math.toRadians(planet.tilt))
                    .mul(safeFace.faceRotation());
        }
        if (safeFace.isVertical() || planet == null) {
            return safeFace.faceRotation();
        }
        return new Quaterniond().rotateY(spinRad).mul(safeFace.faceRotation());
    }

    public static double maxFaceUV(OrbitManager.Planet planet) {
        double r = planet != null ? planet.collisionRadius : 5000.0;
        return Math.max(1.0, r * MAX_FACE_UV_FRACTION);
    }

    public static double clampToFace(double coord, double limit) {
        if (!Double.isFinite(coord)) return 0.0;
        return Mth.clamp(coord, -limit, limit);
    }

    // треугольная свертка: в пределах грани 1 к 1, а далекие координаты плавно заворачиваются обратно
    public static double foldToFaceRange(double coord, double limit) {
        if (!Double.isFinite(coord) || limit <= 0.0) return 0.0;
        if (Math.abs(coord) <= limit) return coord;
        double period = 4.0 * limit;
        double phase = ((coord + limit) % period + period) % period;
        return phase <= 2.0 * limit ? phase - limit : 3.0 * limit - phase;
    }

    public static double clampToWorldBorder(double coord) {
        if (!Double.isFinite(coord)) return 0.0;
        return Mth.clamp(coord, -WORLD_BORDER_SAFE_LIMIT, WORLD_BORDER_SAFE_LIMIT);
    }

    public static double[] resolveLiveFaceUV(OrbitManager.Planet planet, FaceState state, double worldX, double worldZ) {
        double limit = maxFaceUV(planet);
        if (state != null && state.hasAnchor()) {
            double u = clampToFace(state.faceU() + (worldX - state.anchorX()), limit);
            double v = clampToFace(state.faceV() + (worldZ - state.anchorZ()), limit);
            return new double[] { u, v };
        }
        return new double[] { foldToFaceRange(worldX, limit), foldToFaceRange(worldZ, limit) };
    }

    public static Vec3 computeSpaceExitPos(OrbitManager.Planet planet, CubeFace face, double faceU, double faceV, double altitudeOffset) {
        if (planet == null) return new Vec3(faceU, altitudeOffset, faceV);
        CubeFace safeFace = face != null ? face : CubeFace.TOP;
        double limit = maxFaceUV(planet);
        Vector3d cubePoint = safeFace.pointAtAltitude(
                planet.collisionRadius,
                clampToFace(faceU, limit),
                clampToFace(faceV, limit),
                altitudeOffset
        );
        Vector3d rotated = planetOrientation(planet).transform(cubePoint);
        return new Vec3(
                OrbitManager.getPlanetX(planet.name) + rotated.x,
                planet.surfaceY + rotated.y,
                OrbitManager.getPlanetZ(planet.name) + rotated.z
        );
    }

    public static double surfaceDistanceToCube(OrbitManager.Planet planet, Vec3 localPos) {
        if (localPos == null) return Double.MAX_VALUE;
        double r = planet != null ? planet.collisionRadius : 5000.0;
        double dx = Math.max(0.0, Math.abs(localPos.x) - r);
        double dy = Math.max(0.0, Math.abs(localPos.y) - r);
        double dz = Math.max(0.0, Math.abs(localPos.z) - r);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    public static double surfaceVisualStartY(@Nullable OrbitManager.Planet planet) {
        return planet != null ? Math.max(SURFACE_VISUAL_START_Y, planet.visualStartY) : SURFACE_VISUAL_START_Y;
    }

    public static double[] diurnalFadeRange(@Nullable OrbitManager.Planet planet) {
        double startVisualY = surfaceVisualStartY(planet);
        double entryY = resolvedVisualEntryY(planet);
        double fadeStart = Math.max(startVisualY + 200.0, entryY - 1200.0);
        double fadeEnd = Math.max(fadeStart + 200.0, entryY - 400.0);
        return new double[] { fadeStart, fadeEnd };
    }

    public static double resolvedVisualEntryY(OrbitManager.Planet planet) {
        double startY = surfaceVisualStartY(planet);
        double exitY = resolvedVisualExitY(planet);
        return planet != null ? Mth.clamp(planet.entryHeight, startY + 200.0, exitY - 50.0) : 1800.0;
    }

    public static double resolvedVisualExitY(OrbitManager.Planet planet) {
        double startY = surfaceVisualStartY(planet);
        return planet != null ? Math.max(startY + 400.0, planet.exitHeight) : 2000.0;
    }

    public static double surfaceVisualAltitudeOffset(OrbitManager.Planet planet, double camY) {
        double startY = surfaceVisualStartY(planet);
        double exitY = resolvedVisualExitY(planet);
        double entryY = resolvedVisualEntryY(planet);
        if (camY <= entryY) {
            double t = Mth.clamp((camY - startY) / Math.max(1.0, entryY - startY), 0.0, 1.0);
            return Mth.lerp(t, SURFACE_VISUAL_CLOSE_ALTITUDE, ENTRY_ALTITUDE_OFFSET);
        }
        double t = Mth.clamp((camY - entryY) / Math.max(1.0, exitY - entryY), 0.0, 1.0);
        return Mth.lerp(t, ENTRY_ALTITUDE_OFFSET, SPAWN_ALTITUDE_OFFSET);
    }

    public static double effectiveExitHeight(OrbitManager.Planet planet, @Nullable LevelHeightAccessor level) {
        double base = resolvedVisualExitY(planet);
        if (level != null && !OrbitManager.isSessionIgnoreHeightClamp()) {
            return Math.max(base, level.getMaxBuildHeight() + 256.0);
        }
        return base;
    }

    // подбираем Y входа в измерении так, чтобы размер куба планеты совпал с космосом без скачка
    public static double planetArrivalY(OrbitManager.Planet planet, double entrySurfaceDist) {
        return planetArrivalY(planet, entrySurfaceDist, null);
    }

    public static double planetArrivalY(OrbitManager.Planet planet, double entrySurfaceDist, @Nullable LevelHeightAccessor destLevel) {
        double startY = surfaceVisualStartY(planet);
        double entryY = resolvedVisualEntryY(planet);
        if (!Double.isFinite(entrySurfaceDist)) {
            return destLevel != null && !OrbitManager.isSessionIgnoreHeightClamp()
                    ? Math.max(entryY, destLevel.getMaxBuildHeight() + 128.0)
                    : entryY;
        }
        double d = Mth.clamp(entrySurfaceDist, SURFACE_VISUAL_CLOSE_ALTITUDE, ENTRY_ALTITUDE_OFFSET);
        double t = (d - SURFACE_VISUAL_CLOSE_ALTITUDE) / Math.max(1.0, ENTRY_ALTITUDE_OFFSET - SURFACE_VISUAL_CLOSE_ALTITUDE);
        double solvedY = Mth.lerp(t, startY, entryY);
        double clamped = Mth.clamp(solvedY, Math.max(startY + 200.0, entryY - 120.0), entryY);
        return destLevel != null && !OrbitManager.isSessionIgnoreHeightClamp()
                ? Math.max(clamped, destLevel.getMaxBuildHeight() + 128.0)
                : clamped;
    }

    public static Vector3d relativeCubeCenterInPlanetDim(OrbitManager.Planet planet, FaceState state, double camX, double camY, double camZ) {
        return relativeCubeCenter(planet, state, camX, camY, camZ, false);
    }

    public static Vector3d renderRelativeCubeCenterInPlanetDim(OrbitManager.Planet planet, FaceState state, double camX, double camY, double camZ) {
        return relativeCubeCenter(planet, state, camX, camY, camZ, true);
    }

    private static Vector3d relativeCubeCenter(OrbitManager.Planet planet, FaceState state, double camX, double camY, double camZ, boolean render) {
        CubeFace face = state != null ? state.face() : CubeFace.TOP;
        double[] uv = resolveLiveFaceUV(planet, state, camX, camZ);
        double h = surfaceVisualAltitudeOffset(planet, camY);
        Vector3d cubePoint = face.pointAtAltitude(planet.collisionRadius, uv[0], uv[1], h);
        double spin = spinRad(planet, render);
        Vector3d spaceOffset = orientationForSpin(planet, spin).transform(cubePoint);
        return frameRotationForSpin(face, planet, spin).transformInverse(spaceOffset.negate());
    }

    public static Quaterniond cubeOrientationInPlanetDim(OrbitManager.Planet planet, CubeFace face) {
        CubeFace safeFace = face != null ? face : CubeFace.TOP;
        return frameRotation(planet, safeFace).invert(new Quaterniond()).mul(planetOrientation(planet));
    }

    public static Quaterniond renderCubeOrientationInPlanetDim(OrbitManager.Planet planet, CubeFace face) {
        CubeFace safeFace = face != null ? face : CubeFace.TOP;
        return renderFrameRotation(planet, safeFace).invert(new Quaterniond()).mul(renderPlanetOrientation(planet));
    }

    // виртуальная позиция камеры в космосе, на высотах входа и выхода совпадает с computeSpaceExitPos
    public static Vector3d virtualSpaceCameraPos(OrbitManager.Planet planet, FaceState state, double camX, double camY, double camZ) {
        return virtualSpaceCameraPos(planet, state, camX, camY, camZ, false);
    }

    public static Vector3d renderVirtualSpaceCameraPos(OrbitManager.Planet planet, FaceState state, double camX, double camY, double camZ) {
        return virtualSpaceCameraPos(planet, state, camX, camY, camZ, true);
    }

    private static Vector3d virtualSpaceCameraPos(OrbitManager.Planet planet, FaceState state, double camX, double camY, double camZ, boolean render) {
        if (planet == null) return new Vector3d(camX, camY, camZ);
        CubeFace face = state != null ? state.face() : CubeFace.TOP;
        double[] uv = resolveLiveFaceUV(planet, state, camX, camZ);
        double h = surfaceVisualAltitudeOffset(planet, camY);
        Vector3d cubePoint = face.pointAtAltitude(planet.collisionRadius, uv[0], uv[1], h);
        Vector3d spaceOffset = orientationForSpin(planet, spinRad(planet, render)).transform(cubePoint);
        double px = render ? OrbitManager.getRenderPlanetX(planet.name) : OrbitManager.getPlanetX(planet.name);
        double pz = render ? OrbitManager.getRenderPlanetZ(planet.name) : OrbitManager.getPlanetZ(planet.name);
        return new Vector3d(
                px + spaceOffset.x,
                planet.surfaceY + spaceOffset.y,
                pz + spaceOffset.z
        );
    }

    public static boolean isYellowSunHost(OrbitManager.Planet planet) {
        if (planet == null) return true;
        if ("blue_sun".equals(planet.name)) return false;
        if ("sun".equals(planet.name)) return true;
        OrbitManager.Planet yellow = OrbitManager.getPlanet("sun");
        OrbitManager.Planet blue = OrbitManager.getPlanet("blue_sun");
        if (yellow == null || blue == null) {
            return !"glacio".equals(planet.name);
        }
        double px = OrbitManager.getPlanetX(planet.name);
        double py = planet.surfaceY;
        double pz = OrbitManager.getPlanetZ(planet.name);
        double dxY = px - OrbitManager.getPlanetX("sun");
        double dyY = py - yellow.surfaceY;
        double dzY = pz - OrbitManager.getPlanetZ("sun");
        double dxB = px - OrbitManager.getPlanetX("blue_sun");
        double dyB = py - blue.surfaceY;
        double dzB = pz - OrbitManager.getPlanetZ("blue_sun");
        return (dxY * dxY + dyY * dyY + dzY * dzY) <= (dxB * dxB + dyB * dyB + dzB * dzB);
    }

    // общая кривая видимости светил и луны для атмосферы и космоса
    public static float celestialVisibilityForAltitude(String bodyName, OrbitManager.Planet nearestPlanet, double altitudeDist) {
        if (bodyName == null || nearestPlanet == null) return 1.0f;
        if ("moon".equals(bodyName) && "earth".equals(nearestPlanet.name)) {
            return smoothstep(240.0, 1500.0, altitudeDist);
        }
        boolean yellowHost = isYellowSunHost(nearestPlanet);
        if ("earth".equals(nearestPlanet.name)) {
            if ("sun".equals(bodyName)) {
                return smoothstep(125.0, 650.0, altitudeDist);
            }
            if ("blue_sun".equals(bodyName)) {
                return smoothstep(280.0, 2800.0, altitudeDist);
            }
            return 1.0f;
        }
        // для всех остальных планет главное светило синхронизировано в 3D до самой поверхности
        if ("sun".equals(bodyName)) {
            return yellowHost ? 1.0f : Mth.lerp(smoothstep(280.0, 2800.0, altitudeDist), 0.55f, 1.0f);
        }
        if ("blue_sun".equals(bodyName)) {
            return !yellowHost ? 1.0f : Mth.lerp(smoothstep(280.0, 2800.0, altitudeDist), 0.45f, 1.0f);
        }
        return 1.0f;
    }

    private static float smoothstep(double edge0, double edge1, double x) {
        if (edge1 <= edge0) return x >= edge1 ? 1.0f : 0.0f;
        double t = Mth.clamp((x - edge0) / (edge1 - edge0), 0.0, 1.0);
        return (float) (t * t * (3.0 - 2.0 * t));
    }

    public static Map<String, FaceState> readMap(CompoundTag containerTag) {
        if (containerTag == null || !containerTag.contains(NBT_ROOT, Tag.TAG_COMPOUND)) {
            return Map.of();
        }
        CompoundTag root = containerTag.getCompound(NBT_ROOT);
        Map<String, FaceState> map = new LinkedHashMap<>();
        for (String key : root.getAllKeys()) {
            if (root.contains(key, Tag.TAG_COMPOUND)) {
                map.put(key, FaceState.fromTag(root.getCompound(key)));
            }
        }
        return map.isEmpty() ? Map.of() : Collections.unmodifiableMap(map);
    }

    public static FaceState getFromTag(CompoundTag containerTag, OrbitManager.Planet planet) {
        if (planet == null) return FaceState.DEFAULT;
        if (containerTag != null && containerTag.contains(NBT_ROOT, Tag.TAG_COMPOUND)) {
            CompoundTag root = containerTag.getCompound(NBT_ROOT);
            if (root.contains(planet.name, Tag.TAG_COMPOUND)) {
                return FaceState.fromTag(root.getCompound(planet.name));
            }
        }
        // запасной разбор старого формата координат вылета у игрока
        if (containerTag != null && planet.dimensionName != null) {
            String legacyDim = containerTag.getString("ad_astranautics.departureDimension");
            if (planet.dimensionName.equals(legacyDim)) {
                double depX = containerTag.getDouble("ad_astranautics.departureX");
                double depZ = containerTag.getDouble("ad_astranautics.departureZ");
                if ((depX != 0.0 || depZ != 0.0) && Math.abs(depX) < WORLD_BORDER_SAFE_LIMIT && Math.abs(depZ) < WORLD_BORDER_SAFE_LIMIT) {
                    double limit = maxFaceUV(planet);
                    return new FaceState(CubeFace.TOP, foldToFaceRange(depX, limit), foldToFaceRange(depZ, limit), depX, depZ, true, depX, depZ, true);
                }
            }
        }
        return FaceState.DEFAULT;
    }

    public static void putToTag(CompoundTag containerTag, OrbitManager.Planet planet, FaceState state) {
        if (containerTag == null || planet == null || state == null) return;
        CompoundTag root = containerTag.contains(NBT_ROOT, Tag.TAG_COMPOUND)
                ? containerTag.getCompound(NBT_ROOT)
                : new CompoundTag();
        root.put(planet.name, state.toTag());
        containerTag.put(NBT_ROOT, root);
    }

    public static FaceState getPlayerState(ServerPlayer player, OrbitManager.Planet planet) {
        if (player == null) return FaceState.DEFAULT;
        return getFromTag(player.getPersistentData(), planet);
    }

    public static void setPlayerState(ServerPlayer player, OrbitManager.Planet planet, FaceState state) {
        if (player == null) return;
        putToTag(player.getPersistentData(), planet, state);
    }

    public static FaceState getShipState(ServerSubLevel ssl, OrbitManager.Planet planet) {
        if (ssl == null) return FaceState.DEFAULT;
        return getFromTag(ssl.getUserDataTag(), planet);
    }

    public static void setShipState(ServerSubLevel ssl, OrbitManager.Planet planet, FaceState state) {
        if (ssl == null || planet == null || state == null) return;
        CompoundTag userData = ssl.getUserDataTag();
        if (userData == null) {
            userData = new CompoundTag();
        }
        putToTag(userData, planet, state);
        ssl.setUserDataTag(userData);
    }

    public static Map<String, FaceState> collectPlayerStates(ServerPlayer player) {
        if (player == null) return Map.of();
        Map<String, FaceState> result = new LinkedHashMap<>(readMap(player.getPersistentData()));
        for (OrbitManager.Planet p : OrbitManager.getPlanets()) {
            if (p.dimensionName != null && !result.containsKey(p.name)) {
                FaceState state = getFromTag(player.getPersistentData(), p);
                if (state != FaceState.DEFAULT) {
                    result.put(p.name, state);
                }
            }
        }
        return result;
    }

    public static void markClientTeleportSync() {
        clientTeleportMuteUntilMs = System.currentTimeMillis() + 4000L;
    }

    public static boolean isClientTeleportSoundMuted() {
        return System.currentTimeMillis() < clientTeleportMuteUntilMs;
    }

    public static void setClientStates(Map<String, FaceState> states) {
        CLIENT_STATES.clear();
        if (states != null) {
            CLIENT_STATES.putAll(states);
        }
        markClientTeleportSync();
    }

    public static void clearClientStates() {
        CLIENT_STATES.clear();
        clientTeleportMuteUntilMs = 0L;
    }

    public static FaceState getClientState(OrbitManager.Planet planet) {
        if (planet == null) return FaceState.DEFAULT;
        return CLIENT_STATES.getOrDefault(planet.name, FaceState.DEFAULT);
    }
}
