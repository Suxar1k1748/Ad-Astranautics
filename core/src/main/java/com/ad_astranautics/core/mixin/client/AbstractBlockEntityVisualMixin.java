package com.ad_astranautics.core.mixin.client;

import com.ad_astranautics.core.sable.shipyard.ShipyardConstants;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(targets = "dev.engine_room.flywheel.lib.visual.AbstractBlockEntityVisual", remap = false)
public class AbstractBlockEntityVisualMixin {

    // flywheel берет свет по локальным координатам в плоте и детали чернеют, переводим в мир
    @ModifyVariable(
            method = "relight(Lnet/minecraft/core/BlockPos;[Ldev/engine_room/flywheel/lib/instance/FlatLit;)V",
            at = @At("HEAD"),
            argsOnly = true
    )
    private BlockPos ad_astranautics$relightWorldPos(BlockPos pos) {
        if (pos != null && ShipyardConstants.isPlotGridBlock(pos.getX(), pos.getZ())) {
            SubLevel sub = Sable.HELPER.getContainingClient((Vec3i) pos);
            if (sub instanceof ClientSubLevel clientSub) {
                Pose3dc renderPose = clientSub.renderPose();
                if (renderPose != null) {
                    Vector3d world = renderPose.transformPosition(
                            new Vector3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5),
                            new Vector3d()
                    );
                    return BlockPos.containing(world.x, world.y, world.z);
                }
            }
        }
        return pos;
    }
}
