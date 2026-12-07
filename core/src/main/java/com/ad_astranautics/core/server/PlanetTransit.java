package com.ad_astranautics.core.server;

import com.ad_astranautics.core.network.PlanetFrameSyncPayload;
import com.ad_astranautics.core.orbit.OrbitManager;
import com.ad_astranautics.core.orbit.PlanetFrame;
import com.ad_astranautics.core.sable.bridge.ShipSeatExtension;
import com.ad_astranautics.core.sable.plot.PlotLifecycleHelper;
import com.ad_astranautics.core.sable.teleport.ShipDimensionTeleporter;
import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class PlanetTransit {

    private PlanetTransit() {}

    public record EntryPlan(
            PlanetFrame.CubeFace face,
            double faceU,
            double faceV,
            double targetX,
            double targetY,
            double targetZ,
            Quaterniond deltaRotation
    ) {}

    public record ExitPlan(
            PlanetFrame.CubeFace face,
            double faceU,
            double faceV,
            double refX,
            double refZ,
            Vec3 spacePos,
            Quaterniond deltaRotation,
            PlanetFrame.FaceState nextState
    ) {}

    public static ServerSubLevel resolvePlayerControlledShip(ServerPlayer player) {
        if (player == null || player.isSpectator()) return null;

        Entity vehicle = player.getRootVehicle();
        SubLevel tracking = Sable.HELPER.getTrackingSubLevel(player);
        if (tracking == null && vehicle != null && vehicle != player) {
            tracking = Sable.HELPER.getTrackingSubLevel(vehicle);
        }
        if (tracking == null && vehicle instanceof SeatEntity se) {
            UUID shipUuid = ((ShipSeatExtension) se).ad_astranautics$getShipUuid();
            if (shipUuid != null) {
                tracking = PlotLifecycleHelper.getShip(player.server, shipUuid);
            }
            if (tracking == null) {
                tracking = ((ShipSeatExtension) se).ad_astranautics$getSubLevel();
            }
        }
        if (tracking instanceof ServerSubLevel ssl && !ssl.isRemoved()) {
            if (vehicle != null && vehicle != player) {
                return ssl;
            }
            if (ShipTeleportHandler.isPlayerOnShip(player, ssl)) {
                return ssl;
            }
        }
        return null;
    }

    public static List<ServerPlayer> collectAboardPlayers(ServerLevel level, ServerSubLevel primaryShip) {
        if (level == null || primaryShip == null) return List.of();
        List<ServerSubLevel> chain = new ArrayList<>();
        for (SubLevel s : SubLevelHelper.getConnectedChain(primaryShip)) {
            if (s instanceof ServerSubLevel ssl && !ssl.isRemoved()) {
                chain.add(ssl);
            }
        }
        if (chain.isEmpty()) {
            chain.add(primaryShip);
        }

        List<ServerPlayer> aboard = new ArrayList<>();
        for (ServerPlayer sp : level.players()) {
            for (ServerSubLevel ssl : chain) {
                if (ShipTeleportHandler.isPlayerOnShip(sp, ssl)) {
                    aboard.add(sp);
                    break;
                }
            }
        }
        return aboard;
    }

    public static ServerPlayer pickPrimaryAboard(ServerLevel level, ServerSubLevel primaryShip) {
        return pickPrimaryPlayer(collectAboardPlayers(level, primaryShip), primaryShip);
    }

    private static ServerPlayer pickPrimaryPlayer(List<ServerPlayer> aboard, ServerSubLevel primaryShip) {
        for (ServerPlayer sp : aboard) {
            if (sp.isSpectator()) continue;
            if (sp.getRootVehicle() instanceof SeatEntity se) {
                UUID shipId = ((ShipSeatExtension) se).ad_astranautics$getShipUuid();
                if (primaryShip != null && primaryShip.getUniqueId().equals(shipId)) {
                    return sp;
                }
            }
        }
        for (ServerPlayer sp : aboard) {
            if (!sp.isSpectator()) return sp;
        }
        return aboard.isEmpty() ? null : aboard.get(0);
    }

    private static double safePlanetCoord(double c) {
        if (!Double.isFinite(c) || Math.abs(c) >= 29_999_999.0) {
            return 0.0;
        }
        return PlanetFrame.clampToWorldBorder(c);
    }

    private static boolean hasValidDeparture(PlanetFrame.FaceState state) {
        return state != null
                && state.hasDeparture()
                && Math.abs(state.departureX()) < 29_999_999.0
                && Math.abs(state.departureZ()) < 29_999_999.0;
    }

    private static double[] resolveDepartureXZ(@org.jetbrains.annotations.Nullable ServerPlayer pilot, @org.jetbrains.annotations.Nullable ServerSubLevel ship, OrbitManager.Planet planet, double fallbackX, double fallbackZ) {
        if (pilot != null && !pilot.isSpectator()) {
            PlanetFrame.FaceState ps = PlanetFrame.getPlayerState(pilot, planet);
            if (hasValidDeparture(ps)) {
                return new double[] { ps.departureX(), ps.departureZ() };
            }
        }
        if (ship != null && (pilot == null || !pilot.isSpectator())) {
            PlanetFrame.FaceState ss = PlanetFrame.getShipState(ship, planet);
            if (hasValidDeparture(ss)) {
                return new double[] { ss.departureX(), ss.departureZ() };
            }
        }
        return new double[] { fallbackX, fallbackZ };
    }

    public static double[] previewLandingXZ(ServerLevel spaceLevel, OrbitManager.Planet planet, Vec3 entryLocalPos, ServerSubLevel ship, ServerPlayer explicitPlayer) {
        PlanetFrame.CubeFace enteredFace = PlanetFrame.CubeFace.detect(entryLocalPos);
        double[] uv = enteredFace.projectUV(entryLocalPos);
        double limit = PlanetFrame.maxFaceUV(planet);
        double faceU = PlanetFrame.clampToFace(uv[0], limit);
        double faceV = PlanetFrame.clampToFace(uv[1], limit);

        ServerPlayer pilot = explicitPlayer;
        if (pilot == null && ship != null && spaceLevel != null) {
            pilot = pickPrimaryPlayer(collectAboardPlayers(spaceLevel, ship), ship);
        }
        return resolveDepartureXZ(pilot, ship, planet,
                PlanetFrame.clampToWorldBorder(faceU), PlanetFrame.clampToWorldBorder(faceV));
    }

    // При входе в планету принимаем любую из 6 граней 3D-куба
    public static EntryPlan resolveEntryPlan(OrbitManager.Planet planet, Vec3 entryLocalPos, ServerPlayer pilot, ServerSubLevel ship) {
        return resolveEntryPlan(planet, entryLocalPos, pilot, ship, null);
    }

    public static EntryPlan resolveEntryPlan(OrbitManager.Planet planet, Vec3 entryLocalPos, ServerPlayer pilot, ServerSubLevel ship, ServerLevel destLevel) {
        PlanetFrame.CubeFace enteredFace = PlanetFrame.CubeFace.detect(entryLocalPos);
        double[] uv = enteredFace.projectUV(entryLocalPos);
        double limit = PlanetFrame.maxFaceUV(planet);
        double faceU = PlanetFrame.clampToFace(uv[0], limit);
        double faceV = PlanetFrame.clampToFace(uv[1], limit);

        double[] target = resolveDepartureXZ(pilot, ship, planet,
                PlanetFrame.clampToWorldBorder(faceU), PlanetFrame.clampToWorldBorder(faceV));
        double targetY = PlanetFrame.planetArrivalY(planet, PlanetFrame.surfaceDistanceToCube(planet, entryLocalPos), destLevel);
        Quaterniond deltaRot = PlanetFrame.frameRotation(planet, enteredFace).invert(new Quaterniond());
        return new EntryPlan(enteredFace, faceU, faceV, target[0], targetY, target[1], deltaRot);
    }

    // При выходе из планеты всегда выходим через верхнюю грань (CubeFace.TOP) 3D-планеты в космосе
    public static ExitPlan resolveExitPlan(OrbitManager.Planet planet, double refX, double refZ, ServerPlayer pilot, ServerSubLevel ship) {
        double safeX = safePlanetCoord(refX);
        double safeZ = safePlanetCoord(refZ);

        PlanetFrame.FaceState activeState = PlanetFrame.FaceState.DEFAULT;
        if (pilot != null) {
            PlanetFrame.FaceState ps = PlanetFrame.getPlayerState(pilot, planet);
            if (ps.hasAnchor() || ps.hasDeparture() || ps.face() != PlanetFrame.CubeFace.TOP) {
                activeState = ps;
            } else if (ship != null) {
                activeState = PlanetFrame.getShipState(ship, planet);
            }
        } else if (ship != null) {
            activeState = PlanetFrame.getShipState(ship, planet);
        }

        PlanetFrame.CubeFace face = PlanetFrame.CubeFace.TOP;
        double[] uv;
        if (activeState.face() == PlanetFrame.CubeFace.TOP && activeState.hasAnchor()) {
            uv = PlanetFrame.resolveLiveFaceUV(planet, activeState, safeX, safeZ);
        } else {
            double limit = PlanetFrame.maxFaceUV(planet);
            uv = new double[] { PlanetFrame.foldToFaceRange(safeX, limit), PlanetFrame.foldToFaceRange(safeZ, limit) };
        }
        double shipClearance = 0.0;
        if (ship != null && ship.getPlot() != null && ship.getPlot().getBoundingBox() != null) {
            var bb = ship.getPlot().getBoundingBox();
            double maxExtent = Math.max(bb.width(), Math.max(bb.height(), bb.length()));
            if (Double.isFinite(maxExtent) && maxExtent > 0.0) {
                shipClearance = Math.min(250.0, maxExtent * 0.5);
            }
        }
        Vec3 spacePos = PlanetFrame.computeSpaceExitPos(planet, face, uv[0], uv[1], PlanetFrame.SPAWN_ALTITUDE_OFFSET + shipClearance);
        Quaterniond deltaRot = PlanetFrame.frameRotation(planet, face);
        PlanetFrame.FaceState nextState = activeState.withDeparture(face, uv[0], uv[1], safeX, safeZ, safeX, safeZ);
        return new ExitPlan(face, uv[0], uv[1], safeX, safeZ, spacePos, deltaRot, nextState);
    }

    private static void saveAndSyncShipFrame(ServerSubLevel primaryShip, List<ServerPlayer> aboardPlayers, OrbitManager.Planet planet, boolean isEntry, EntryPlan entryPlan, ExitPlan exitPlan, long now) {
        for (SubLevel s : SubLevelHelper.getConnectedChain(primaryShip)) {
            if (s instanceof ServerSubLevel ssl && !ssl.isRemoved()) {
                if (isEntry) {
                    PlanetFrame.FaceState prev = PlanetFrame.getShipState(ssl, planet);
                    PlanetFrame.setShipState(ssl, planet, prev.withArrival(entryPlan.face(), entryPlan.faceU(), entryPlan.faceV(), entryPlan.targetX(), entryPlan.targetZ()));
                } else {
                    PlanetFrame.setShipState(ssl, planet, exitPlan.nextState());
                }
                ShipTeleportHandler.recordTeleport(ssl.getUniqueId(), now);
            }
        }

        for (ServerPlayer sp : aboardPlayers) {
            sp.getPersistentData().putLong("ad_astranautics.lastTeleportTime", now);
            if (!sp.isSpectator()) {
                if (isEntry) {
                    PlanetFrame.FaceState prev = PlanetFrame.getPlayerState(sp, planet);
                    PlanetFrame.FaceState updated = prev.withArrival(entryPlan.face(), entryPlan.faceU(), entryPlan.faceV(), entryPlan.targetX(), entryPlan.targetZ());
                    PlanetFrame.setPlayerState(sp, planet, updated);
                } else {
                    PlanetFrame.setPlayerState(sp, planet, exitPlan.nextState());
                    sp.getPersistentData().putDouble("ad_astranautics.departureX", exitPlan.refX());
                    sp.getPersistentData().putDouble("ad_astranautics.departureZ", exitPlan.refZ());
                    if (planet.dimensionName != null) {
                        sp.getPersistentData().putString("ad_astranautics.departureDimension", planet.dimensionName);
                    }
                }
            } else if (isEntry) {
                // спектаторам обновляем только грань и якорь неба, точку взлета не трогаем
                PlanetFrame.FaceState prev = PlanetFrame.getPlayerState(sp, planet);
                PlanetFrame.setPlayerState(sp, planet, prev.withArrival(entryPlan.face(), entryPlan.faceU(), entryPlan.faceV(), entryPlan.targetX(), entryPlan.targetZ()));
            }
        }
    }

    public static void warpShipSpaceToPlanet(ServerLevel spaceLevel, ServerSubLevel ship, ServerLevel destLevel, OrbitManager.Planet planet, Vec3 entryLocalPos, ServerPlayer triggerPlayer) {
        if (ship == null || spaceLevel == null || destLevel == null || planet == null || ship.isRemoved() || ship.getLevel() != spaceLevel) return;

        List<ServerPlayer> aboard = collectAboardWithTrigger(spaceLevel, ship, triggerPlayer);
        ServerPlayer pilot = pickTransitPilot(aboard, ship, triggerPlayer);

        EntryPlan plan = resolveEntryPlan(planet, entryLocalPos, pilot, ship, destLevel);
        saveAndSyncShipFrame(ship, aboard, planet, true, plan, null, destLevel.getGameTime());

        Vector3d newCenter = new Vector3d(plan.targetX(), plan.targetY(), plan.targetZ());
        ShipDimensionTeleporter.warpSubLevel(ship, destLevel, newCenter, plan.deltaRotation(), true);
        syncPlayersAfterWarp(aboard);
    }

    public static void warpShipPlanetToSpace(ServerLevel planetLevel, ServerSubLevel ship, ServerLevel spaceLevel, OrbitManager.Planet planet, ServerPlayer triggerPlayer) {
        if (ship == null || planetLevel == null || spaceLevel == null || planet == null || ship.isRemoved() || ship.getLevel() != planetLevel) return;

        List<ServerPlayer> aboard = collectAboardWithTrigger(planetLevel, ship, triggerPlayer);
        ServerPlayer pilot = pickTransitPilot(aboard, ship, triggerPlayer);

        Vector3d shipPos = ship.logicalPose().position();
        ExitPlan plan = resolveExitPlan(planet, shipPos.x(), shipPos.z(), pilot, ship);
        saveAndSyncShipFrame(ship, aboard, planet, false, null, plan, spaceLevel.getGameTime());

        Vector3d newCenter = new Vector3d(plan.spacePos().x, plan.spacePos().y, plan.spacePos().z);
        ShipDimensionTeleporter.warpSubLevel(ship, spaceLevel, newCenter, plan.deltaRotation(), true);
        syncPlayersAfterWarp(aboard);
    }

    private static List<ServerPlayer> collectAboardWithTrigger(ServerLevel level, ServerSubLevel ship, ServerPlayer triggerPlayer) {
        Set<ServerPlayer> aboardSet = new LinkedHashSet<>(collectAboardPlayers(level, ship));
        if (triggerPlayer != null && triggerPlayer.level() == level) {
            aboardSet.add(triggerPlayer);
        }
        return new ArrayList<>(aboardSet);
    }

    private static ServerPlayer pickTransitPilot(List<ServerPlayer> aboard, ServerSubLevel ship, ServerPlayer triggerPlayer) {
        return (triggerPlayer != null && !triggerPlayer.isSpectator())
                ? triggerPlayer
                : pickPrimaryPlayer(aboard, ship);
    }

    private static void syncPlayersAfterWarp(List<ServerPlayer> aboard) {
        for (ServerPlayer sp : aboard) {
            sp.xo = sp.getX();
            sp.yo = sp.getY();
            sp.zo = sp.getZ();
            PlanetFrameSyncPayload.sendTo(sp);
        }
    }

    public static void warpSoloPlayerSpaceToPlanet(ServerPlayer player, ServerLevel destLevel, OrbitManager.Planet planet, Vec3 entryLocalPos) {
        if (player == null || destLevel == null || planet == null) return;

        EntryPlan plan = resolveEntryPlan(planet, entryLocalPos, player, null, destLevel);
        PlanetFrame.FaceState prev = PlanetFrame.getPlayerState(player, planet);
        PlanetFrame.setPlayerState(player, planet, prev.withArrival(plan.face(), plan.faceU(), plan.faceV(), plan.targetX(), plan.targetZ()));
        PlanetFrameSyncPayload.sendTo(player);

        teleportSoloEntity(player, destLevel, plan.targetX(), plan.targetY(), plan.targetZ());
    }

    public static void warpSoloPlayerPlanetToSpace(ServerPlayer player, ServerLevel spaceLevel, OrbitManager.Planet planet) {
        if (player == null || spaceLevel == null || planet == null) return;

        ExitPlan plan = resolveExitPlan(planet, player.getX(), player.getZ(), player, null);
        if (!player.isSpectator()) {
            PlanetFrame.setPlayerState(player, planet, plan.nextState());
            player.getPersistentData().putDouble("ad_astranautics.departureX", plan.refX());
            player.getPersistentData().putDouble("ad_astranautics.departureZ", plan.refZ());
            if (planet.dimensionName != null) {
                player.getPersistentData().putString("ad_astranautics.departureDimension", planet.dimensionName);
            }
        } else {
            PlanetFrame.FaceState prev = PlanetFrame.getPlayerState(player, planet);
            PlanetFrame.setPlayerState(player, planet, prev.withArrival(plan.face(), plan.faceU(), plan.faceV(), plan.refX(), plan.refZ()));
        }
        PlanetFrameSyncPayload.sendTo(player);

        teleportSoloEntity(player, spaceLevel, plan.spacePos().x, plan.spacePos().y, plan.spacePos().z);
    }

    private static void teleportSoloEntity(ServerPlayer player, ServerLevel destLevel, double targetX, double targetY, double targetZ) {
        if (player.isSpectator()) {
            player.stopRiding();
            player.setCamera(player);
            player.setDeltaMovement(Vec3.ZERO);
            player.teleportTo(destLevel, targetX, targetY, targetZ, Set.of(), player.getYRot(), player.getXRot());
            player.xo = targetX;
            player.yo = targetY;
            player.zo = targetZ;
            player.getPersistentData().putLong("ad_astranautics.lastTeleportTime", destLevel.getGameTime());
            return;
        }

        Entity vehicle = player.getRootVehicle();
        if (vehicle != null && vehicle != player) {
            Vec3 targetPos = new Vec3(targetX, targetY, targetZ);
            player.getPersistentData().putLong("ad_astranautics.lastTeleportTime", destLevel.getGameTime());
            DimensionTransition transition = new DimensionTransition(destLevel, targetPos, Vec3.ZERO, vehicle.getYRot(), vehicle.getXRot(), DimensionTransition.DO_NOTHING);
            vehicle.changeDimension(transition);
            player.xo = targetX;
            player.yo = targetY;
            player.zo = targetZ;
            return;
        }

        player.stopRiding();
        player.getPersistentData().putLong("ad_astranautics.lastTeleportTime", destLevel.getGameTime());
        player.teleportTo(destLevel, targetX, targetY, targetZ, Set.of(), player.getYRot(), player.getXRot());
        player.xo = targetX;
        player.yo = targetY;
        player.zo = targetZ;
    }
}
