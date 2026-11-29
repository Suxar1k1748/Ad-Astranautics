package com.ad_astranautics.fixes.client;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

public final class ClientPoseHelper {

    private ClientPoseHelper() {}

    public static boolean transformParticleWithRenderPose(SubLevel sub, Vector3d pos, Vector3d vel) {
        if (sub instanceof ClientSubLevel clientSub) {
            Pose3dc pose = clientSub.renderPose();
            if (pose != null) {
                pose.transformPosition(pos);
                pose.orientation().transform(vel);
                return true;
            }
        }
        return false;
    }

    @Nullable
    public static Vec3 transformPlotPosOnClient(BlockPos plotPos, Vec3 localPos, float partialTick) {
        ClientSubLevel cSubLevel = Sable.HELPER.getContainingClient(plotPos.getX() >> 4, plotPos.getZ() >> 4);
        if (cSubLevel != null && !cSubLevel.isRemoved()) {
            Pose3dc pose = cSubLevel.renderPose(partialTick);
            if (pose != null) {
                return pose.transformPosition(localPos);
            }
        }
        return null;
    }
}
