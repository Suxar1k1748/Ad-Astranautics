package com.ad_astranautics.core.mixin.network;

import com.ad_astranautics.core.server.MovementWarden;
import com.ad_astranautics.core.util.ShipPoseUtil;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import com.ad_astranautics.core.sable.plot.PlotGridConstants;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.EntityMovementExtension;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class MovementWardenMixin {

    @Shadow public ServerPlayer player;
    @Shadow private Vec3 awaitingPositionFromClient;

    // проверяем позицию до Sable, иначе она сама привяжет игрока к плоту по кривым координатам
    @WrapMethod(method = "handleMovePlayer")
    private void ad_astranautics$judgeMove(ServerboundMovePlayerPacket packet, Operation<Void> original) {
        ServerPlayer p = this.player;
        if (p != null && p.server.isSameThread() && this.awaitingPositionFromClient == null && packet.hasPosition()) {
            double px = packet.getX(p.getX());
            double py = packet.getY(p.getY());
            double pz = packet.getZ(p.getZ());
            if (p.isSpectator() && p instanceof EntityMovementExtension ext && ext.sable$getTrackingSubLevel() != null) {
                ext.sable$setTrackingSubLevel(null);
            }
            SubLevel claimed = Sable.HELPER.getContaining(p.level(), px, pz);
            // если пакет пришёл с координатами пустого плота без корабля, сбрасываем трекинг и откатываем назад
            if (PlotGridConstants.isPlotGridBlock(px, pz) && claimed == null) {
                ShipPoseUtil.clearServerPlayerLocalFrame(p);
                if (p instanceof EntityMovementExtension ext) {
                    ext.sable$setTrackingSubLevel(null);
                }
                if (!p.isSpectator() || !PlotGridConstants.isPlotGridBlock(p.getX(), p.getZ())) {
                    ((ServerGamePacketListenerImpl) (Object) this).teleport(p.getX(), p.getY(), p.getZ(), p.getYRot(), p.getXRot());
                    return;
                }
            }
            if (!MovementWarden.allows(p, px, py, pz)) {
                ((ServerGamePacketListenerImpl) (Object) this).teleport(p.getX(), p.getY(), p.getZ(), p.getYRot(), p.getXRot());
                return;
            }
            if (claimed != null && !claimed.isRemoved() && claimed.getLevel() == p.level()) {
                ShipPoseUtil.recordServerPlayerLocalFrame(p, claimed, new Vec3(px, py, pz));
            } else {
                ShipPoseUtil.clearServerPlayerLocalFrame(p);
            }
        }
        original.call(packet);
    }
}
