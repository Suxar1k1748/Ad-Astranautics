package com.ad_astranautics.core.mixin.adastra;

import com.ad_astranautics.core.sable.plot.PlotGridConstants;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.teamresourceful.resourcefullib.common.network.Network;
import com.teamresourceful.resourcefullib.common.network.Packet;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import earth.terrarium.adastra.common.blockentities.RadioBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = RadioBlockEntity.class, remap = false)
public abstract class RadioBlockEntityMixin {

    // Радио рассылает ClientboundPlayStationPacket игрокам в радиусе от pos: для плота ищем игроков вокруг мировой позиции корабля
    @WrapOperation(
            method = "setRadioUrl",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/teamresourceful/resourcefullib/common/network/Network;sendToPlayersInRange(Lcom/teamresourceful/resourcefullib/common/network/Packet;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;D)V"
            )
    )
    private void ad_astranautics$sendStationPacketInWorldRange(
            Network channel,
            Packet<?> packet,
            Level level,
            BlockPos pos,
            double rangeSq,
            Operation<Void> original
    ) {
        BlockEntity self = (BlockEntity) (Object) this;
        if (pos != null && PlotGridConstants.isPlotGridBlock(pos.getX(), pos.getZ())) {
            SubLevel sub = Sable.HELPER.getContaining(self);
            if (sub != null && !sub.isRemoved()) {
                Vector3d worldPos = sub.logicalPose().transformPosition(
                        new Vector3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5)
                );
                original.call(channel, packet, level, BlockPos.containing(worldPos.x, worldPos.y, worldPos.z), rangeSq);
                return;
            }
        }
        original.call(channel, packet, level, pos, rangeSq);
    }
}
