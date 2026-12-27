package com.ad_astranautics.core.sable.teleport;

import com.ad_astranautics.core.mixin.world.BlockAttachedEntityAccessor;
import com.ad_astranautics.core.physics.SpacePhysicsManager;
import com.ad_astranautics.core.sable.bridge.ShipSeatExtension;
import com.ad_astranautics.core.sable.plot.DirectPlotMigrator;
import com.ad_astranautics.core.sable.plot.PlotLifecycleHelper;
import com.ad_astranautics.core.sable.plot.PlotLightingHelper;
import com.ad_astranautics.core.sable.plot.SpaceShipSavedData;
import com.ad_astranautics.core.sable.plot.SpaceSubLevelTickets;
import com.ad_astranautics.core.server.MovementWarden;
import com.ad_astranautics.core.server.PlanetApproach;
import com.ad_astranautics.core.server.PlayerTeleportHandler;
import com.ad_astranautics.core.server.ShipMobDragHandler;
import com.ad_astranautics.core.server.ShipTeleportHandler;
import com.ad_astranautics.core.util.PhysicsStaffTracker;
import com.ad_astranautics.core.util.SpaceUtil;
import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.physics.PhysicsPipelineBody;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.index.SableTags;
import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.EntityMovementExtension;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class ShipDimensionTeleporter {

    private static final Logger LOGGER = LoggerFactory.getLogger("AdAstranautics/Teleport");

    private record SeatedPassenger(Entity passenger, BlockPos plotPos, Vec3 worldSeatPos, ServerSubLevel subLevel) {}
    private record PendingMount(ServerPlayer player, SeatEntity seat, Vec3 worldSeatPos, @Nullable UUID shipUuid) {}
    private record RetainedPlotEntity(Entity entity, ServerSubLevel subLevel, Vec3 plotPos, @Nullable BlockPos attachedPos) {}

    private static final class MigrationState {
        final Map<UUID, Vector3d> linVelocities = new HashMap<>();
        final Map<UUID, Vector3d> angVelocities = new HashMap<>();
        final Map<UUID, Pose3d> oldPoses = new HashMap<>();
        final List<SeatedPassenger> seatedPassengers = new ArrayList<>();
        final List<PendingMount> pendingMounts = new ArrayList<>();
        final List<RetainedPlotEntity> retainedPlotEntities = new ArrayList<>();
        final List<Entity> standingEntities = new ArrayList<>();
        final Map<UUID, ServerSubLevel> standingEntityShip = new HashMap<>();
        final Set<UUID> handledEntities = new HashSet<>();
        final Set<UUID> draggedShips = new HashSet<>();
        final Map<ServerSubLevel, ServerSubLevel> migratedShips = new LinkedHashMap<>();
    }

    private ShipDimensionTeleporter() {}

    private static boolean isRetainedPlotEntity(Entity entity, ServerSubLevel ssl) {
        if (entity instanceof ServerPlayer || entity instanceof SeatEntity) {
            return false;
        }
        if (ssl == null || ssl.getPlot() == null || !ssl.getPlot().contains(entity.position())) {
            return false;
        }
        return entity instanceof BlockAttachedEntity
                || entity instanceof HangingEntity
                || entity.getClass().getName().contains("GlueEntity")
                || entity.getType().is(SableTags.RETAIN_IN_SUB_LEVEL);
    }

    public static int warpSubLevel(ServerSubLevel subLevel, Level destinationDimension) {
        return warpSubLevel(subLevel, destinationDimension, subLevel.logicalPose().position(), null, true);
    }

    public static int warpSubLevel(ServerSubLevel subLevel, Level destinationDimension, Vector3d position) {
        return warpSubLevel(subLevel, destinationDimension, position, null, true);
    }

    public static int warpSubLevel(ServerSubLevel subLevel, Level destinationDimension, Vector3d position, boolean warpConnected) {
        return warpSubLevel(subLevel, destinationDimension, position, null, warpConnected);
    }

    public static int warpSubLevel(ServerSubLevel subLevel, Level destinationDimension, Vector3d position, Quaterniondc deltaRotation, boolean warpConnected) {
        if (subLevel == null || destinationDimension == null || subLevel.isRemoved()) return 0;

        ServerLevel sourceLevel = (ServerLevel) subLevel.getLevel();
        ServerLevel destLevel = (ServerLevel) destinationDimension;

        if (sourceLevel.dimension().equals(destLevel.dimension())) {
            SubLevelPhysicsSystem physics = SubLevelPhysicsSystem.get(sourceLevel);
            if (physics != null) {
                Quaterniond nextRot = new Quaterniond(subLevel.logicalPose().orientation());
                if (deltaRotation != null) {
                    nextRot.premul(deltaRotation).normalize();
                }
                physics.getPipeline().teleport((PhysicsPipelineBody) subLevel, position, nextRot);
            }
            return 1;
        }

        ServerSubLevelContainer sourceContainer = ServerSubLevelContainer.getContainer(sourceLevel);
        ServerSubLevelContainer destinationContainer = ServerSubLevelContainer.getContainer(destLevel);
        if (sourceContainer == null || destinationContainer == null) return 0;

        Set<ServerSubLevel> subLevels = new HashSet<>();
        if (warpConnected) {
            for (SubLevel s : SubLevelHelper.getConnectedChain(subLevel)) {
                if (s instanceof ServerSubLevel ssl && !ssl.isRemoved()) {
                    subLevels.add(ssl);
                }
            }
        }
        if (subLevels.isEmpty()) {
            subLevels.add(subLevel);
        }

        Vector3d center = new Vector3d(subLevel.logicalPose().position());
        executeSeamlessMigration(subLevels, sourceContainer, destinationContainer, center, position, deltaRotation);
        return subLevels.size();
    }

    public static float[] computeTransformedLook(Entity entity, Pose3dc oldPose, Pose3dc newPose) {
        float rawYaw = entity.getYRot();
        float rawPitch = entity.getXRot();
        if (oldPose == null || newPose == null) {
            return new float[] { rawYaw, rawPitch };
        }
        Vec3 look = entity.getLookAngle();
        Vector3d localLook = oldPose.orientation().transformInverse(new Vector3d(look.x, look.y, look.z), new Vector3d());
        Vector3d destLook = newPose.orientation().transform(localLook, new Vector3d());
        double lenSq = destLook.lengthSquared();
        if (!Double.isFinite(lenSq) || lenSq < 1e-10) {
            return new float[] { rawYaw, rawPitch };
        }
        destLook.div(Math.sqrt(lenSq));
        float newYaw = (float) Math.toDegrees(Math.atan2(-destLook.x, destLook.z));
        float newPitch = (float) Math.clamp(Math.toDegrees(Math.asin(Math.clamp(-destLook.y, -1.0, 1.0))), -89.9, 89.9);
        return new float[] { newYaw, newPitch };
    }

    private static boolean isValidWorldCoord(Vec3 pos, boolean isDestSpace) {
        return Double.isFinite(pos.x) && Double.isFinite(pos.z)
                && (isDestSpace || (Math.abs(pos.x) <= 30_000_000.0 && Math.abs(pos.z) <= 30_000_000.0));
    }

    private static Vec3 transformRelativePos(Vector3d center, Vector3d targetPosition, @Nullable Quaterniond rot, Vec3 pos, boolean isDestSpace) {
        Vector3d rel = new Vector3d(pos.x - center.x, pos.y - center.y, pos.z - center.z);
        if (rot != null) {
            rot.transform(rel);
        }
        Vec3 out = new Vec3(targetPosition.x + rel.x, targetPosition.y + rel.y, targetPosition.z + rel.z);
        return isValidWorldCoord(out, isDestSpace) ? out : new Vec3(targetPosition.x, targetPosition.y + 0.5, targetPosition.z);
    }

    private static void executeSeamlessMigration(
            Collection<ServerSubLevel> compoundSubLevels,
            ServerSubLevelContainer sourceContainer,
            ServerSubLevelContainer destinationContainer,
            Vector3d center,
            Vector3d targetPosition,
            @Nullable Quaterniondc deltaRotation
    ) {
        Quaterniond rot = (deltaRotation != null && Math.abs(deltaRotation.w()) < 0.99999999)
                ? new Quaterniond(deltaRotation).normalize()
                : null;
        ServerLevel sourceLevel = sourceContainer.getLevel();
        ServerLevel destLevel = destinationContainer.getLevel();
        boolean isDestSpace = SpaceUtil.isSpaceLevel(destLevel);

        SubLevelPhysicsSystem sourcePhysics = SubLevelPhysicsSystem.get(sourceLevel);
        SubLevelPhysicsSystem destPhysics = SubLevelPhysicsSystem.get(destLevel);

        // заранее греем чанк прибытия на планете, в космосе не нужно
        if (!isDestSpace) {
            int targetChunkX = Mth.floor(targetPosition.x) >> 4;
            int targetChunkZ = Mth.floor(targetPosition.z) >> 4;
            destLevel.getChunkSource().addRegionTicket(
                    TicketType.PORTAL,
                    new ChunkPos(targetChunkX, targetChunkZ),
                    2,
                    BlockPos.containing(targetPosition.x, targetPosition.y, targetPosition.z)
            );
        }

        MigrationState state = new MigrationState();
        for (ServerSubLevel srcSub : compoundSubLevels) {
            if (PhysicsStaffTracker.isSubLevelBeingDragged(srcSub.getUniqueId())) {
                state.draggedShips.add(srcSub.getUniqueId());
            }
        }
        collectMigrationEntities(compoundSubLevels, sourceLevel, sourcePhysics, center, targetPosition, rot, isDestSpace, state);
        stopStaffDraggingForAboardPlayers(sourceLevel, state);
        transferSubLevels(compoundSubLevels, sourceContainer, destinationContainer, sourceLevel, destLevel, center, targetPosition, rot, isDestSpace, state);
        resubmitMovedShipsPhysics(state.migratedShips.values(), destLevel, destPhysics, isDestSpace, state);
        restoreSeatedPassengers(destLevel, isDestSpace, state);
        restoreStandingEntities(destLevel, center, targetPosition, rot, isDestSpace, state);
        restoreRetainedPlotEntities(destLevel, state);

        for (ServerSubLevel destSsl : state.migratedShips.values()) {
            for (ServerPlayer player : destLevel.players()) {
                destSsl.getTrackingPlayers().remove(player.getGameProfile().getId());
            }
            PlotLifecycleHelper.syncNewSubLevelImmediately(destLevel, destSsl, Collections.emptyList(), null);
        }
        mountSeatedPassengers(destLevel, state);

        LOGGER.debug(
                "[ShipWarp] {} -> {} | ships={}, seated={}, standing={}, retained={}",
                sourceLevel.dimension().location(),
                destLevel.dimension().location(),
                state.migratedShips.size(),
                state.seatedPassengers.size(),
                state.standingEntities.size(),
                state.retainedPlotEntities.size()
        );
    }

    private static void collectMigrationEntities(
            Collection<ServerSubLevel> compoundSubLevels,
            ServerLevel sourceLevel,
            SubLevelPhysicsSystem sourcePhysics,
            Vector3d center,
            Vector3d targetPosition,
            @Nullable Quaterniond rot,
            boolean isDestSpace,
            MigrationState state
    ) {
        for (ServerSubLevel ssl : compoundSubLevels) {
            Vector3d linVel = sourcePhysics.getPipeline().getLinearVelocity((PhysicsPipelineBody) ssl, new Vector3d());
            Vector3d angVel = sourcePhysics.getPipeline().getAngularVelocity((PhysicsPipelineBody) ssl, new Vector3d());
            if (rot != null) {
                rot.transform(linVel);
                rot.transform(angVel);
            }
            state.linVelocities.put(ssl.getUniqueId(), linVel);
            state.angVelocities.put(ssl.getUniqueId(), angVel);
            state.oldPoses.put(ssl.getUniqueId(), new Pose3d((Pose3dc) ssl.logicalPose()));

            List<Entity> candidates = gatherShipCandidateEntities(sourceLevel, ssl);
            for (Entity entity : candidates) {
                if (!state.handledEntities.add(entity.getUUID())) continue;

                if (entity instanceof SeatEntity se) {
                    BlockPos plotPos = ((ShipSeatExtension) se).ad_astranautics$getPlotBlockPos();
                    Vec3 worldSeatPos = transformRelativePos(center, targetPosition, rot, se.position(), isDestSpace);
                    for (Entity passenger : se.getPassengers()) {
                        state.handledEntities.add(passenger.getUUID());
                        passenger.stopRiding();
                        recordPassengerOrStanding(passenger, plotPos, worldSeatPos, ssl, state);
                    }
                    se.discard();
                } else if (entity.getVehicle() instanceof SeatEntity se) {
                    BlockPos plotPos = ((ShipSeatExtension) se).ad_astranautics$getPlotBlockPos();
                    Vec3 worldSeatPos = transformRelativePos(center, targetPosition, rot, se.position(), isDestSpace);
                    entity.stopRiding();
                    se.discard();
                    recordPassengerOrStanding(entity, plotPos, worldSeatPos, ssl, state);
                } else if (isRetainedPlotEntity(entity, ssl)) {
                    BlockPos attachedPos = entity instanceof BlockAttachedEntityAccessor acc ? acc.ad_astranautics$getAttachedPos() : null;
                    state.retainedPlotEntities.add(new RetainedPlotEntity(entity, ssl, entity.position(), attachedPos));
                } else {
                    entity.stopRiding();
                    state.standingEntities.add(entity);
                    SubLevel tracked = Sable.HELPER.getTrackingSubLevel(entity);
                    state.standingEntityShip.put(entity.getUUID(),
                            (tracked instanceof ServerSubLevel trackedSsl && compoundSubLevels.contains(trackedSsl)) ? trackedSsl : ssl);
                }
            }
        }
    }

    private static List<Entity> gatherShipCandidateEntities(ServerLevel sourceLevel, ServerSubLevel ssl) {
        BoundingBox3dc bb = ssl.boundingBox();
        AABB box;
        if (bb != null && Double.isFinite(bb.minX()) && Double.isFinite(bb.maxX())) {
            box = new AABB(bb.minX(), bb.minY(), bb.minZ(), bb.maxX(), bb.maxY(), bb.maxZ()).inflate(2.5, 3.0, 2.5);
        } else {
            Vector3d sslCenter = ssl.logicalPose().position();
            double boxX = bb != null ? bb.width() : 16.0;
            double boxY = bb != null ? bb.height() : 16.0;
            double boxZ = bb != null ? bb.length() : 16.0;
            box = new AABB(
                    -boxX / 2.0 + sslCenter.x, -boxY / 2.0 + sslCenter.y, -boxZ / 2.0 + sslCenter.z,
                    boxX / 2.0 + sslCenter.x, boxY / 2.0 + sslCenter.y, boxZ / 2.0 + sslCenter.z
            ).inflate(2.5, 3.0, 2.5);
        }

        List<Entity> candidates = new ArrayList<>(sourceLevel.getEntities(null, box));
        Set<UUID> seenUuids = new HashSet<>(candidates.size());
        for (Entity existing : candidates) {
            seenUuids.add(existing.getUUID());
        }

        ServerLevelPlot sourcePlot = ssl.getPlot();
        if (sourcePlot != null) {
            int minY = sourceLevel.getMinBuildHeight();
            int maxY = sourceLevel.getMaxBuildHeight();
            for (PlotChunkHolder holder : sourcePlot.getLoadedChunks()) {
                if (holder == null) continue;
                ChunkPos cp = holder.getPos();
                AABB chunkPlotBox = new AABB(
                        cp.getMinBlockX() - 1.0, minY, cp.getMinBlockZ() - 1.0,
                        cp.getMaxBlockX() + 2.0, maxY, cp.getMaxBlockZ() + 2.0
                );
                for (Entity plotEntity : sourceLevel.getEntities(null, chunkPlotBox)) {
                    if (seenUuids.add(plotEntity.getUUID())) {
                        candidates.add(plotEntity);
                    }
                }
            }
        }

        for (ServerPlayer sp : sourceLevel.players()) {
            if (seenUuids.contains(sp.getUUID())) continue;
            if (Sable.HELPER.getTrackingSubLevel(sp) == ssl) {
                seenUuids.add(sp.getUUID());
                candidates.add(sp);
            } else if (sp.getRootVehicle() instanceof SeatEntity se) {
                UUID shipUuid = ((ShipSeatExtension) se).ad_astranautics$getShipUuid();
                if (ssl.getUniqueId().equals(shipUuid)) {
                    seenUuids.add(sp.getUUID());
                    candidates.add(sp);
                    if (seenUuids.add(se.getUUID())) {
                        candidates.add(se);
                    }
                }
            }
        }

        for (Entity entity : sourceLevel.getAllEntities()) {
            if (entity instanceof SeatEntity se && !seenUuids.contains(se.getUUID())) {
                UUID shipUuid = ((ShipSeatExtension) se).ad_astranautics$getShipUuid();
                if (ssl.getUniqueId().equals(shipUuid)) {
                    seenUuids.add(se.getUUID());
                    candidates.add(se);
                }
            }
        }
        return candidates;
    }

    private static void recordPassengerOrStanding(
            Entity passenger,
            @Nullable BlockPos plotPos,
            Vec3 worldSeatPos,
            ServerSubLevel ssl,
            MigrationState state
    ) {
        if (plotPos != null) {
            state.seatedPassengers.add(new SeatedPassenger(passenger, plotPos, worldSeatPos, ssl));
        } else {
            state.standingEntities.add(passenger);
            state.standingEntityShip.put(passenger.getUUID(), ssl);
        }
    }

    private static void transferSubLevels(
            Collection<ServerSubLevel> compoundSubLevels,
            ServerSubLevelContainer sourceContainer,
            ServerSubLevelContainer destinationContainer,
            ServerLevel sourceLevel,
            ServerLevel destLevel,
            Vector3d center,
            Vector3d targetPosition,
            @Nullable Quaterniond rot,
            boolean isDestSpace,
            MigrationState state
    ) {
        for (ServerSubLevel srcSub : compoundSubLevels) {
            Vector3d relativeOffset = new Vector3d(srcSub.logicalPose().position()).sub(center);
            if (rot != null) {
                rot.transform(relativeOffset);
            }
            Vector3d newPos = new Vector3d(targetPosition).add(relativeOffset);
            Quaterniond newRot = new Quaterniond(srcSub.logicalPose().orientation());
            if (rot != null) {
                newRot.premul(rot).normalize();
            }

            Vector3d rotPoint = new Vector3d(srcSub.logicalPose().rotationPoint());
            if (rotPoint.lengthSquared() < 1.0) {
                if (srcSub.getMassTracker() != null && srcSub.getMassTracker().getCenterOfMass() != null) {
                    rotPoint.set(srcSub.getMassTracker().getCenterOfMass());
                } else if (srcSub.getPlot() != null && srcSub.getPlot().getCenterBlock() != null) {
                    BlockPos cb = srcSub.getPlot().getCenterBlock();
                    rotPoint.set(cb.getX() + 0.5, cb.getY() + 0.5, cb.getZ() + 0.5);
                }
            }

            Pose3d newPose = new Pose3d(
                    newPos,
                    newRot,
                    rotPoint,
                    new Vector3d(srcSub.logicalPose().scale())
            );

            UUID shipId = srcSub.getUniqueId();
            PhysicsStaffTracker.untrack(shipId);
            ShipMobDragHandler.forgetShip(shipId);
            PlanetApproach.forget(shipId);

            if (SpaceUtil.isSpaceLevel(sourceLevel) && !isDestSpace) {
                SpaceSubLevelTickets.clearPersistent(sourceLevel, srcSub);
                SpaceShipSavedData.get(sourceLevel).removeShip(shipId);
            }

            ServerSubLevel destSub = DirectPlotMigrator.migrateSubLevel(srcSub, sourceContainer, destinationContainer, newPose);
            state.migratedShips.put(srcSub, destSub);
            ShipTeleportHandler.recordTeleport(destSub.getUniqueId(), destLevel.getGameTime());

            if (isDestSpace) {
                SpaceSubLevelTickets.ensurePersistent(destLevel, destSub);
                SpacePhysicsManager.getInstance().registerShip(
                        destSub, state.linVelocities.get(shipId), state.angVelocities.get(shipId));
                SpaceShipSavedData.get(destLevel).recordShip(destSub);
            }
        }
    }

    private static void resubmitMovedShipsPhysics(
            Collection<ServerSubLevel> movedSubLevels,
            ServerLevel destLevel,
            SubLevelPhysicsSystem destPhysics,
            boolean isDestSpace,
            MigrationState state
    ) {
        PhysicsPipeline destPipeline = destPhysics.getPipeline();
        if (!SubLevelPhysicsSystem.IN_PHYSICS_STEP) {
            destPipeline.tick();
        }
        for (ServerSubLevel ssl : movedSubLevels) {
            PlotLifecycleHelper.submitPlotSections(ssl.getPlot(), destPipeline);
            destPipeline.onStatsChanged(ssl);
            destPipeline.teleport(ssl, ssl.logicalPose().position(), ssl.logicalPose().orientation());
            destPipeline.wakeUp(ssl);
            Vector3d lv = state.linVelocities.get(ssl.getUniqueId());
            Vector3d av = state.angVelocities.get(ssl.getUniqueId());
            boolean wasDragged = state.draggedShips.contains(ssl.getUniqueId());
            if (!isDestSpace) {
                destPipeline.resetVelocity(ssl);
                PlayerTeleportHandler.scheduleShipVelocity(ssl, PlanetApproach.limitArrival(destLevel, lv), av);
            } else {
                if (wasDragged) {
                    lv = clampSpaceExitVelocity(lv, true);
                    av = clampSpaceExitAngularVelocity(av, true);
                }
                if (!state.seatedPassengers.isEmpty()) {
                    // удерживаем скорость корабля на пару тиков пока клиент поднимает ClientLevel и садится в кресло
                    destPipeline.resetVelocity(ssl);
                    SpacePhysicsManager.getInstance().setVelocities(ssl, new Vector3d(), new Vector3d());
                    PlayerTeleportHandler.scheduleShipVelocity(ssl, lv, av, 6);
                } else {
                    SpacePhysicsManager.getInstance().setVelocities(ssl, lv, av);
                }
            }
            ssl.setLastNetworkedStopped(false);
            ssl.updateLastPose();
            if (ssl.lastPose() instanceof Pose3d p3d) {
                p3d.set((Pose3dc) ssl.logicalPose());
            }
            if (ssl.lastNetworkedPose() instanceof Pose3d np) {
                np.set((Pose3dc) ssl.logicalPose());
            }
        }
    }

    private static void restoreSeatedPassengers(
            ServerLevel destLevel,
            boolean isDestSpace,
            MigrationState state
    ) {
        for (SeatedPassenger spInfo : state.seatedPassengers) {
            Entity passenger = spInfo.passenger();
            BlockPos plotPos = spInfo.plotPos();
            ServerSubLevel ssl = state.migratedShips.getOrDefault(spInfo.subLevel(), spInfo.subLevel());
            Vec3 worldSeatPos = spInfo.worldSeatPos();
            if (plotPos != null && ssl != null) {
                Vec3 precisePos = ssl.logicalPose().transformPosition(Vec3.atBottomCenterOf(plotPos));
                if (isValidWorldCoord(precisePos, isDestSpace)) {
                    worldSeatPos = precisePos;
                }
            }

            SeatEntity newSeat = new SeatEntity(destLevel);
            newSeat.setPos(worldSeatPos.x, worldSeatPos.y, worldSeatPos.z);
            if (ssl != null) {
                Vector3d fwd = ssl.logicalPose().orientation().transform(new Vector3d(0, 0, 1), new Vector3d());
                float shipYaw = (float) Math.toDegrees(Math.atan2(-fwd.x, fwd.z));
                newSeat.setYRot(shipYaw);
                newSeat.yRotO = shipYaw;
            }
            ((ShipSeatExtension) newSeat).ad_astranautics$bindToSubLevel(ssl, plotPos);
            destLevel.addFreshEntity(newSeat);

            Pose3d oldPose = spInfo.subLevel() != null ? state.oldPoses.get(spInfo.subLevel().getUniqueId()) : null;
            float[] lookYawPitch = computeTransformedLook(passenger, oldPose, ssl != null ? ssl.logicalPose() : null);
            float newYaw = lookYawPitch[0];
            float newPitch = lookYawPitch[1];

            if (passenger instanceof ServerPlayer sp) {
                if (sp instanceof EntityMovementExtension ext) {
                    ext.sable$setTrackingSubLevel(null);
                }
                PlayerTeleportHandler.cancelPendingRide(sp);
                MovementWarden.resetForDimensionChange(sp);
                sp.teleportTo(destLevel, worldSeatPos.x, worldSeatPos.y, worldSeatPos.z, Set.of(), newYaw, newPitch);
                sp.setPos(worldSeatPos.x, worldSeatPos.y, worldSeatPos.z);
                sp.xo = worldSeatPos.x;
                sp.yo = worldSeatPos.y;
                sp.zo = worldSeatPos.z;
                sp.setYRot(newYaw);
                sp.setYHeadRot(newYaw);
                sp.yRotO = newYaw;
                sp.yHeadRotO = newYaw;
                sp.setXRot(newPitch);
                sp.xRotO = newPitch;
                sp.setDeltaMovement(Vec3.ZERO);
                sp.fallDistance = 0.0f;
                sp.getPersistentData().putLong("ad_astranautics.lastTeleportTime", destLevel.getGameTime());

                state.pendingMounts.add(new PendingMount(
                        sp,
                        newSeat,
                        worldSeatPos,
                        ssl != null ? ssl.getUniqueId() : null
                ));
            } else if (passenger.isAlive()) {
                DimensionTransition transition =
                        new DimensionTransition(destLevel, worldSeatPos, Vec3.ZERO, newYaw, newPitch, DimensionTransition.DO_NOTHING);
                Entity migrated = passenger.changeDimension(transition);
                if (migrated != null && !migrated.startRiding(newSeat, true)) {
                    PlayerTeleportHandler.scheduleEntityRide(migrated.getUUID(), newSeat.getUUID(), worldSeatPos, destLevel);
                }
            }
        }
    }

    private static void mountSeatedPassengers(ServerLevel destLevel, MigrationState state) {
        for (PendingMount mount : state.pendingMounts) {
            ServerPlayer sp = mount.player();
            SeatEntity newSeat = mount.seat();
            if (!sp.isAlive() || !newSeat.isAlive() || sp.level() != destLevel || newSeat.level() != destLevel) {
                continue;
            }
            sp.startRiding(newSeat, true);
            destLevel.getChunkSource().chunkMap.move(sp);
            PlayerTeleportHandler.sendPassengersIfTracked(destLevel, sp, newSeat);
            PlayerTeleportHandler.scheduleRide(sp, newSeat.getUUID(), mount.worldSeatPos(), mount.shipUuid());
        }
    }

    private static void restoreStandingEntities(
            ServerLevel destLevel,
            Vector3d center,
            Vector3d targetPosition,
            @Nullable Quaterniond rot,
            boolean isDestSpace,
            MigrationState state
    ) {
        for (Entity entity : state.standingEntities) {
            Vec3 entityPos = entity.position();
            if (!isValidWorldCoord(entityPos, isDestSpace)) {
                entityPos = new Vec3(center.x, center.y, center.z);
            }
            Vec3 destPos;
            Vec3 localPos = null;
            ServerSubLevel oldSsl = state.standingEntityShip.get(entity.getUUID());
            ServerSubLevel trackedSsl = oldSsl != null ? state.migratedShips.getOrDefault(oldSsl, oldSsl) : null;
            Pose3d oldPose = oldSsl != null ? state.oldPoses.get(oldSsl.getUniqueId()) : null;
            if (oldPose != null && trackedSsl != null) {
                localPos = oldPose.transformPositionInverse(entityPos);
                destPos = trackedSsl.logicalPose().transformPosition(localPos);
            } else {
                destPos = transformRelativePos(center, targetPosition, rot, entityPos, isDestSpace);
            }
            if (!isValidWorldCoord(destPos, isDestSpace)) {
                destPos = new Vec3(targetPosition.x, targetPosition.y + 1.0, targetPosition.z);
                if (trackedSsl != null) {
                    localPos = trackedSsl.logicalPose().transformPositionInverse(destPos);
                }
            }

            float[] lookYawPitch = computeTransformedLook(entity, oldPose, trackedSsl != null ? trackedSsl.logicalPose() : null);
            float newYaw = lookYawPitch[0];
            float newPitch = lookYawPitch[1];

            if (entity instanceof ServerPlayer sp) {
                if (sp instanceof EntityMovementExtension ext) {
                    ext.sable$setTrackingSubLevel(null);
                }
                PlayerTeleportHandler.cancelPendingRide(sp);
                MovementWarden.resetForDimensionChange(sp);

                ServerLevel shipDestLevel = trackedSsl != null ? (ServerLevel) trackedSsl.getLevel() : destLevel;
                sp.teleportTo(shipDestLevel, destPos.x, destPos.y, destPos.z, Set.of(), newYaw, newPitch);
                sp.setPos(destPos.x, destPos.y, destPos.z);
                sp.xo = destPos.x;
                sp.yo = destPos.y;
                sp.zo = destPos.z;
                sp.setYRot(newYaw);
                sp.setYHeadRot(newYaw);
                sp.yRotO = newYaw;
                sp.yHeadRotO = newYaw;
                sp.setXRot(newPitch);
                sp.xRotO = newPitch;
                sp.fallDistance = 0.0f;
                if (trackedSsl != null) {
                    Vector3d shipVel = state.linVelocities.get(trackedSsl.getUniqueId());
                    if (shipVel != null && !isDestSpace) {
                        Vector3d limited = PlanetApproach.limitArrival(shipDestLevel, shipVel);
                        sp.setDeltaMovement(limited.x / 20.0, limited.y / 20.0, limited.z / 20.0);
                    } else if (shipVel != null) {
                        sp.setDeltaMovement(shipVel.x / 20.0, shipVel.y / 20.0, shipVel.z / 20.0);
                    } else {
                        sp.setDeltaMovement(Vec3.ZERO);
                    }
                } else {
                    sp.setDeltaMovement(Vec3.ZERO);
                }
                sp.getPersistentData().putLong("ad_astranautics.lastTeleportTime", shipDestLevel.getGameTime());

                if (trackedSsl != null && localPos != null) {
                    PlayerTeleportHandler.scheduleStandingSync(sp, trackedSsl, localPos);
                }
            } else if (entity.isAlive()) {
                DimensionTransition transition =
                        new DimensionTransition(destLevel, destPos, Vec3.ZERO, newYaw, newPitch, DimensionTransition.DO_NOTHING);
                entity.changeDimension(transition);
            }
        }
    }

    private static void restoreRetainedPlotEntities(ServerLevel destLevel, MigrationState state) {
        for (RetainedPlotEntity rp : state.retainedPlotEntities) {
            Entity entity = rp.entity();
            if (!entity.isAlive()) continue;
            PlotLightingHelper.ensureChunkEntityTicking(destLevel, new ChunkPos(BlockPos.containing(rp.plotPos())));
            if (rp.attachedPos() != null) {
                PlotLightingHelper.ensureChunkEntityTicking(destLevel, new ChunkPos(rp.attachedPos()));
            }
            DimensionTransition transition = new DimensionTransition(
                    destLevel, rp.plotPos(), Vec3.ZERO, entity.getYRot(), entity.getXRot(), DimensionTransition.DO_NOTHING
            );
            Entity migrated = entity.changeDimension(transition);
            if (migrated instanceof BlockAttachedEntityAccessor attached && rp.attachedPos() != null) {
                migrated.setPosRaw(rp.plotPos().x, rp.plotPos().y, rp.plotPos().z);
                attached.ad_astranautics$setAttachedPos(rp.attachedPos());
                attached.ad_astranautics$recalculateBoundingBox();
                migrated.setOldPosAndRot();
            }
        }
    }

    private static void stopStaffDraggingForAboardPlayers(ServerLevel sourceLevel, MigrationState state) {
        if (sourceLevel == null) return;
        PhysicsStaffServerHandler staffHandler = PhysicsStaffServerHandler.get(sourceLevel);
        if (staffHandler == null) return;
        for (SeatedPassenger sp : state.seatedPassengers) {
            if (sp.passenger() instanceof ServerPlayer player) {
                staffHandler.stopDragging(player.getUUID());
            }
        }
        for (Entity entity : state.standingEntities) {
            if (entity instanceof ServerPlayer player) {
                staffHandler.stopDragging(player.getUUID());
            }
        }
    }

    public static Vector3d clampSpaceExitVelocity(@Nullable Vector3d vel, boolean wasDragged) {
        if (vel == null || !Double.isFinite(vel.x) || !Double.isFinite(vel.y) || !Double.isFinite(vel.z)) {
            return new Vector3d();
        }
        if (!wasDragged) {
            return new Vector3d(vel);
        }
        double maxSpeed = 120.0;
        double len = vel.length();
        if (len > maxSpeed) {
            return new Vector3d(vel).mul(maxSpeed / len);
        }
        return new Vector3d(vel);
    }

    public static Vector3d clampSpaceExitAngularVelocity(@Nullable Vector3d ang, boolean wasDragged) {
        if (ang == null || !Double.isFinite(ang.x) || !Double.isFinite(ang.y) || !Double.isFinite(ang.z)) {
            return new Vector3d();
        }
        if (!wasDragged) {
            return new Vector3d(ang);
        }
        double maxAng = 8.0;
        double len = ang.length();
        if (len > maxAng) {
            return new Vector3d(ang).mul(maxAng / len);
        }
        return new Vector3d(ang);
    }
}
