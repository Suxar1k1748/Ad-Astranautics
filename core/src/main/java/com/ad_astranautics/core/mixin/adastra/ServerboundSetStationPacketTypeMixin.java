package com.ad_astranautics.core.mixin.adastra;

import com.ad_astranautics.core.sable.plot.PlotGridConstants;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets = "earth.terrarium.adastra.common.network.packets.ServerboundSetStationPacket$Type", remap = false)
public abstract class ServerboundSetStationPacketTypeMixin {

    // В пакете выбора станции Ad Astra проверяет distanceToSqr до pos блока, который на корабле лежит в плоте (~20M)
    @WrapOperation(
            method = "lambda$handle$0",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/player/Player;distanceToSqr(Lnet/minecraft/world/phys/Vec3;)D"
            )
    )
    private double ad_astranautics$transformRadioReachCheck(
            Player player,
            Vec3 blockCenter,
            Operation<Double> original
    ) {
        if (player != null && blockCenter != null && PlotGridConstants.isPlotGridBlock(blockCenter.x, blockCenter.z)) {
            SubLevel sub = Sable.HELPER.getContaining(player.level(), BlockPos.containing(blockCenter));
            if (sub != null && !sub.isRemoved()) {
                Vector3d worldPos = sub.logicalPose().transformPosition(
                        new Vector3d(blockCenter.x, blockCenter.y, blockCenter.z)
                );
                return original.call(player, new Vec3(worldPos.x, worldPos.y, worldPos.z));
            }
        }
        return original.call(player, blockCenter);
    }
}
