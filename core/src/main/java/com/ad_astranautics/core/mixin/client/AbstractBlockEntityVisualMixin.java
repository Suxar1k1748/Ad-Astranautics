package com.ad_astranautics.core.mixin.client;

import com.ad_astranautics.core.sable.plot.PlotGridConstants;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Position;
import net.minecraft.core.Vec3i;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets = "dev.engine_room.flywheel.lib.visual.AbstractBlockEntityVisual", remap = false)
public class AbstractBlockEntityVisualMixin {

    // Не подменяем pos на мировые координаты в relight: Sable сам читает локальный свет в плоте (в т.ч. светящийся камень)
    // Но для проверки дистанции до камеры переводим центр блока из координат плота в мировые
    @WrapOperation(
            method = "doDistanceLimitThisFrame",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/core/BlockPos;distToCenterSqr(Lnet/minecraft/core/Position;)D"
            )
    )
    private double ad_astranautics$shipVisualDistanceSqr(
            BlockPos pos,
            Position cameraPos,
            Operation<Double> original
    ) {
        if (pos != null && cameraPos != null && PlotGridConstants.isPlotGridBlock(pos.getX(), pos.getZ())) {
            SubLevel sub = Sable.HELPER.getContainingClient((Vec3i) pos);
            if (sub instanceof ClientSubLevel clientSub) {
                Pose3dc renderPose = clientSub.renderPose();
                if (renderPose != null) {
                    Vector3d world = renderPose.transformPosition(new Vector3d(
                            pos.getX() + 0.5,
                            pos.getY() + 0.5,
                            pos.getZ() + 0.5
                    ));
                    double dx = world.x - cameraPos.x();
                    double dy = world.y - cameraPos.y();
                    double dz = world.z - cameraPos.z();
                    return dx * dx + dy * dy + dz * dz;
                }
            }
        }
        return original.call(pos, cameraPos);
    }
}
