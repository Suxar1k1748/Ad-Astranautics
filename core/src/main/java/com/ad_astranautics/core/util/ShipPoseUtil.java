package com.ad_astranautics.core.util;

import com.ad_astranautics.core.sable.shipyard.ShipyardConstants;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public final class ShipPoseUtil {

    private ShipPoseUtil() {}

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
            if (rotPoint.lengthSquared() < ShipyardConstants.MIN_ROTATION_POINT_LEN_SQ || (dx * dx + dy * dy + dz * dz) > ShipyardConstants.MAX_ROTATION_POINT_OFFSET_SQ) {
                rotPoint.set(targetX, targetY, targetZ);
            }
        }

        if (subLevel.lastPose() instanceof Pose3d lp && lp.rotationPoint() != null) {
            double dx = lp.rotationPoint().x - targetX;
            double dy = lp.rotationPoint().y - targetY;
            double dz = lp.rotationPoint().z - targetZ;
            if (lp.rotationPoint().lengthSquared() < ShipyardConstants.MIN_ROTATION_POINT_LEN_SQ || (dx * dx + dy * dy + dz * dz) > ShipyardConstants.MAX_ROTATION_POINT_OFFSET_SQ) {
                lp.rotationPoint().set(targetX, targetY, targetZ);
            }
        }
    }
}
