package com.ad_astranautics.core.mixin.client;

import com.ad_astranautics.core.sable.plot.PlotGridConstants;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import earth.terrarium.adastra.client.radio.audio.StaticRadioSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = StaticRadioSoundInstance.class, remap = false)
public abstract class StaticRadioSoundInstanceMixin {

    // StaticRadioSoundInstance считает громкость от позиции игрока в мире до координат блока в плоте (~20M) и даёт 0.0f
    @WrapOperation(
            method = "getVolume",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/phys/Vec3;distanceToSqr(Lnet/minecraft/world/phys/Vec3;)D"
            )
    )
    private double ad_astranautics$transformRadioDistanceOnShip(
            Vec3 playerPos,
            Vec3 sourcePos,
            Operation<Double> original
    ) {
        if (sourcePos != null && PlotGridConstants.isPlotGridBlock(sourcePos.x, sourcePos.z)) {
            SubLevel sub = Sable.HELPER.getContainingClient(BlockPos.containing(sourcePos));
            if (sub instanceof ClientSubLevel clientSub && !clientSub.isRemoved()) {
                Pose3dc pose = clientSub.renderPose();
                if (pose == null) {
                    pose = clientSub.logicalPose();
                }
                if (pose != null) {
                    Vector3d worldSource = pose.transformPosition(
                            new Vector3d(sourcePos.x, sourcePos.y, sourcePos.z)
                    );
                    return original.call(playerPos, new Vec3(worldSource.x, worldSource.y, worldSource.z));
                }
            }
        }
        return original.call(playerPos, sourcePos);
    }
}
