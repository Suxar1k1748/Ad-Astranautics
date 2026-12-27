package com.ad_astranautics.core.util;

import com.ad_astranautics.core.physics.SpacePhysicsManager;
import com.ad_astranautics.core.sable.bridge.ShipSeatExtension;
import com.ad_astranautics.core.sable.plot.PlotGridConstants;
import com.ad_astranautics.core.sable.plot.PlotLifecycleHelper;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class ShipPoseUtil {

    private record LocalFrameRecord(UUID shipUuid, Vec3 localPos, long gameTime) {}

    private static final Map<UUID, LocalFrameRecord> SERVER_LOCAL_FRAMES = new ConcurrentHashMap<>();

    private ShipPoseUtil() {}

    public static void recordServerPlayerLocalFrame(@Nullable ServerPlayer player, @Nullable SubLevel ship, @Nullable Vec3 localPos) {
        if (player == null || ship == null || localPos == null || ship.isRemoved() || player.level() == null) {
            return;
        }
        SERVER_LOCAL_FRAMES.put(player.getUUID(), new LocalFrameRecord(
                ship.getUniqueId(), localPos, player.level().getGameTime()));
    }

    public static void clearServerPlayerLocalFrame(@Nullable Player player) {
        if (player != null) {
            SERVER_LOCAL_FRAMES.remove(player.getUUID());
        }
    }

    // проверка дистанции в локальных координатах плота с запасом под скорость; null вне плотов
    public static @Nullable Boolean isPlayerInPlotInteractionRange(
            @Nullable Player player,
            @Nullable AABB localTargetBox,
            @Nullable BlockPos samplePlotPos,
            double reach
    ) {
        if (player == null || localTargetBox == null || samplePlotPos == null) {
            return null;
        }
        if (!SpaceUtil.isSablePlotChunk(player.level(), samplePlotPos)) {
            return null;
        }

        SubLevel subLevel = null;
        if (player.getServer() != null) {
            subLevel = Sable.HELPER.getContaining(player.level(), samplePlotPos);
            if (subLevel == null) {
                subLevel = PlotLifecycleHelper.resolveSubLevel(player.getServer(), samplePlotPos);
            }
        } else if (player.level().isClientSide()) {
            SubLevelContainer container = SubLevelContainer.getContainer(player.level());
            if (container != null) {
                ChunkPos chunkPos = new ChunkPos(samplePlotPos);
                for (SubLevel s : container.getAllSubLevels()) {
                    if (s.getPlot() != null && s.getPlot().contains(chunkPos)) {
                        subLevel = s;
                        break;
                    }
                }
            }
            if (subLevel == null) {
                subLevel = Sable.HELPER.getContainingClient(samplePlotPos);
            }
        }

        if (subLevel == null || subLevel.isRemoved() || subLevel.getLevel() != player.level()) {
            return null;
        }

        // сидящего в кресле проверяем по локальным координатам сиденья, работает на любой скорости
        if (player.getVehicle() instanceof ShipSeatExtension seat
                && seat.ad_astranautics$isBoundToShip()
                && subLevel.getUniqueId().equals(seat.ad_astranautics$getShipUuid())) {
            BlockPos seatPlotPos = seat.ad_astranautics$getPlotBlockPos();
            if (seatPlotPos != null) {
                Vec3 localEye = new Vec3(
                        seatPlotPos.getX() + 0.5,
                        seatPlotPos.getY() + 0.25 + player.getEyeHeight(),
                        seatPlotPos.getZ() + 0.5
                );
                double seatReach = reach + 1.5;
                if (localTargetBox.distanceToSqr(localEye) <= seatReach * seatReach) {
                    return Boolean.TRUE;
                }
            }
        }

        double speedPadding = 1.5;
        double speedPerTick = 0.0;
        boolean trackedOnServer = false;
        if (subLevel instanceof ServerSubLevel ssl) {
            speedPerTick = ssl.latestLinearVelocity.length() * 0.05;
            if (SpaceUtil.isSpaceLevel(player.level())) {
                double spaceSpeed = SpacePhysicsManager.getInstance().getLinearVelocity(ssl).length() * 0.05;
                if (spaceSpeed > speedPerTick) {
                    speedPerTick = spaceSpeed;
                }
            }
            if (ssl.lastPose() != null) {
                double poseStep = ssl.logicalPose().position().distance(ssl.lastPose().position());
                if (poseStep > speedPerTick) {
                    speedPerTick = poseStep;
                }
            }
            if (player instanceof ServerPlayer sp) {
                SubLevel tracked = Sable.HELPER.getTrackingSubLevel(sp);
                trackedOnServer = ssl.equals(tracked) || ssl.getTrackingPlayers().contains(sp.getUUID());
                LocalFrameRecord rec = SERVER_LOCAL_FRAMES.get(sp.getUUID());
                if (rec != null && ssl.getUniqueId().equals(rec.shipUuid()) && trackedOnServer) {
                    double localReach = reach + 2.5;
                    double localReachSq = localReach * localReach;
                    Vector3d rotEye = ssl.logicalPose().orientation()
                            .transformInverse(new Vector3d(0.0, sp.getEyeHeight(), 0.0));
                    Vec3 rotatedEyePos = rec.localPos().add(rotEye.x, rotEye.y, rotEye.z);
                    Vec3 uprightEyePos = rec.localPos().add(0.0, sp.getEyeHeight(), 0.0);
                    if (localTargetBox.distanceToSqr(rotatedEyePos) <= localReachSq
                            || localTargetBox.distanceToSqr(uprightEyePos) <= localReachSq) {
                        return Boolean.TRUE;
                    }
                }
            }
            // учитываем смещение плота между keepalive-пакетами LocalPlayer
            double leverArm = targetCenterDistFromPivot(ssl, localTargetBox.getCenter());
            double rotStep = ssl.latestAngularVelocity.length() * 0.05 * leverArm;
            double effectiveStep = speedPerTick + rotStep;
            if (trackedOnServer) {
                speedPadding += Math.min(1_000_000.0, effectiveStep * 30.0);
            } else {
                speedPadding += Math.min(4096.0, effectiveStep * 6.0);
            }
        } else {
            double step = subLevel.lastPose() != null
                    ? subLevel.logicalPose().position().distance(subLevel.lastPose().position())
                    : 0.0;
            speedPerTick = step;
            speedPadding += Math.min(4096.0, step * 4.0);
        }

        double effectiveReach = reach + speedPadding;
        double effectiveReachSq = effectiveReach * effectiveReach;
        Vec3 worldEye = player.getEyePosition();
        Vec3 localEye = subLevel.logicalPose().transformPositionInverse(worldEye);
        if (localTargetBox.distanceToSqr(localEye) <= effectiveReachSq) {
            return Boolean.TRUE;
        }
        if (subLevel.lastPose() != null) {
            Vec3 prevLocalEye = subLevel.lastPose().transformPositionInverse(worldEye);
            if (localTargetBox.distanceToSqr(prevLocalEye) <= effectiveReachSq) {
                return Boolean.TRUE;
            }
        }
        return Boolean.FALSE;
    }

    private static double targetCenterDistFromPivot(SubLevel subLevel, Vec3 localPoint) {
        Vector3dc pivot = subLevel.logicalPose().rotationPoint();
        if (pivot == null) {
            return 0.0;
        }
        double dx = localPoint.x - pivot.x();
        double dy = localPoint.y - pivot.y();
        double dz = localPoint.z - pivot.z();
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    // иначе корабль начнет крутиться вокруг 0, 0, 0 при плоте на координатах ~20.48M
    public static void ensureRotationPoint(SubLevel subLevel) {
        if (subLevel == null || subLevel.isRemoved()) return;

        var plot = subLevel.getPlot();
        if (plot == null) return;

        BlockPos centerBlock = plot.getCenterBlock();
        if (centerBlock == null) return;

        Vector3dc com = null;
        if (subLevel instanceof ServerSubLevel ssl) {
            if (ssl.getMassTracker() != null) {
                com = ssl.getMassTracker().getCenterOfMass();
            }
            if (com == null && ssl.getSelfMassTracker() != null) {
                com = ssl.getSelfMassTracker().getCenterOfMass();
            }
        }

        double targetX = com != null ? com.x() : (centerBlock.getX() + 0.5);
        double targetY = com != null ? com.y() : (centerBlock.getY() + 0.5);
        double targetZ = com != null ? com.z() : (centerBlock.getZ() + 0.5);

        Vector3d rotPoint = subLevel.logicalPose().rotationPoint();
        if (rotPoint != null) {
            double dx = rotPoint.x - targetX;
            double dy = rotPoint.y - targetY;
            double dz = rotPoint.z - targetZ;
            if (rotPoint.lengthSquared() < PlotGridConstants.MIN_ROTATION_POINT_LEN_SQ || (dx * dx + dy * dy + dz * dz) > PlotGridConstants.MAX_ROTATION_POINT_OFFSET_SQ) {
                rotPoint.set(targetX, targetY, targetZ);
            }
        }

        if (subLevel.lastPose() instanceof Pose3d lp && lp.rotationPoint() != null) {
            double dx = lp.rotationPoint().x - targetX;
            double dy = lp.rotationPoint().y - targetY;
            double dz = lp.rotationPoint().z - targetZ;
            if (lp.rotationPoint().lengthSquared() < PlotGridConstants.MIN_ROTATION_POINT_LEN_SQ || (dx * dx + dy * dy + dz * dz) > PlotGridConstants.MAX_ROTATION_POINT_OFFSET_SQ) {
                lp.rotationPoint().set(targetX, targetY, targetZ);
            }
        }
    }
}
