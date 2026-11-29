package com.ad_astranautics.core.mixin.network;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Set;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerPlayerTeleportShipFrameMixin {

    @Shadow public ServerPlayer player;

    @Unique private static final double ad_astranautics$HULL_MARGIN = 1.5;

    // шлём телепорт в локальных координатах плота, иначе из-за лага позы на высокой скорости игрока выкидывает за борт
    @WrapOperation(
            method = "teleport(DDDFFLjava/util/Set;)V",
            at = @At(value = "NEW", target = "(DDDFFLjava/util/Set;I)Lnet/minecraft/network/protocol/game/ClientboundPlayerPositionPacket;")
    )
    private ClientboundPlayerPositionPacket ad_astranautics$sendInShipFrame(double x, double y, double z, float yRot, float xRot,
                                                                            Set<RelativeMovement> relative, int id,
                                                                            Operation<ClientboundPlayerPositionPacket> original) {
        if (!relative.contains(RelativeMovement.X) && !relative.contains(RelativeMovement.Y) && !relative.contains(RelativeMovement.Z)
                && !this.player.isChangingDimension()) {
            SubLevel ship = Sable.HELPER.getTrackingSubLevel(this.player);
            if (ship instanceof ServerSubLevel ssl && !ssl.isRemoved() && ssl.getLevel() == this.player.level()
                    && ssl.getTrackingPlayers().contains(this.player.getGameProfile().getId())
                    && ad_astranautics$isAboard(ssl, new Vec3(x, y + this.player.getBbHeight() / 2.0, z))) {
                Vec3 local = ssl.logicalPose().transformPositionInverse(new Vec3(x, y, z));
                return original.call(local.x, local.y, local.z, yRot, xRot, relative, id);
            }
        }
        return original.call(x, y, z, yRot, xRot, relative, id);
    }

    @Unique
    private static boolean ad_astranautics$isAboard(SubLevel ship, Vec3 worldPoint) {
        LevelPlot plot = ship.getPlot();
        if (plot == null || plot.getBoundingBox() == null) return false;
        Vec3 local = ship.logicalPose().transformPositionInverse(worldPoint);
        return plot.getBoundingBox().toAABB().inflate(ad_astranautics$HULL_MARGIN).contains(local);
    }
}
