package com.ad_astranautics.core.mixin.network;

import com.ad_astranautics.core.sable.ShipVolumeTracker;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Set;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;

@Mixin(value = ServerGamePacketListenerImpl.class, priority = 900)
public abstract class ServerPlayerTeleportShipFrameMixin {

    @Shadow public ServerPlayer player;
    @Shadow private Vec3 awaitingPositionFromClient;

    @Unique private static final double ad_astranautics$HULL_MARGIN = 1.5;
    @Unique private SubLevel ad_astranautics$awaitingTeleportShip;
    @Unique private Vec3 ad_astranautics$awaitingTeleportLocalPos;

    // шлём телепорт в локальных координатах плота, иначе из-за лага позы на высокой скорости игрока выкидывает за борт
    @WrapOperation(
            method = "teleport(DDDFFLjava/util/Set;)V",
            at = @At(value = "NEW", target = "(DDDFFLjava/util/Set;I)Lnet/minecraft/network/protocol/game/ClientboundPlayerPositionPacket;")
    )
    private ClientboundPlayerPositionPacket ad_astranautics$sendInShipFrame(double x, double y, double z, float yRot, float xRot,
                                                                            Set<RelativeMovement> relative, int id,
                                                                            Operation<ClientboundPlayerPositionPacket> original) {
        this.ad_astranautics$awaitingTeleportShip = null;
        this.ad_astranautics$awaitingTeleportLocalPos = null;
        if (!relative.contains(RelativeMovement.X) && !relative.contains(RelativeMovement.Y) && !relative.contains(RelativeMovement.Z)
                && !this.player.isChangingDimension()) {
            SubLevel ship = Sable.HELPER.getTrackingSubLevel(this.player);
            if (ship instanceof ServerSubLevel ssl && !ssl.isRemoved() && ssl.getLevel() == this.player.level()
                    && (ssl.getTrackingPlayers().contains(this.player.getUUID())
                    || ssl.getTrackingPlayers().contains(this.player.getGameProfile().getId()))) {
                Vec3 checkCenter = new Vec3(x, y + this.player.getBbHeight() / 2.0, z);
                Pose3dc matchedPose = null;
                if (ad_astranautics$isAboard(ssl, ssl.logicalPose(), checkCenter)) {
                    matchedPose = ssl.logicalPose();
                } else if (ssl.lastPose() != null && ad_astranautics$isAboard(ssl, ssl.lastPose(), checkCenter)) {
                    matchedPose = ssl.lastPose();
                }
                if (matchedPose != null) {
                    Vec3 local = matchedPose.transformPositionInverse(new Vec3(x, y, z));
                    this.ad_astranautics$awaitingTeleportShip = ssl;
                    this.ad_astranautics$awaitingTeleportLocalPos = local;
                    return original.call(local.x, local.y, local.z, yRot, xRot, relative, id);
                }
            }
        }
        return original.call(x, y, z, yRot, xRot, relative, id);
    }

    @Unique
    private void ad_astranautics$refreshAwaitingTeleportWorldPos() {
        if (this.awaitingPositionFromClient == null) {
            this.ad_astranautics$awaitingTeleportShip = null;
            this.ad_astranautics$awaitingTeleportLocalPos = null;
            return;
        }
        if (this.ad_astranautics$awaitingTeleportShip instanceof ServerSubLevel ssl
                && !ssl.isRemoved()
                && ssl.getLevel() == this.player.level()
                && this.ad_astranautics$awaitingTeleportLocalPos != null) {
            this.awaitingPositionFromClient = ssl.logicalPose().transformPosition(this.ad_astranautics$awaitingTeleportLocalPos);
        }
    }

    @Inject(method = "handleAcceptTeleportPacket", at = @At("HEAD"))
    private void ad_astranautics$updateAwaitingOnAccept(ServerboundAcceptTeleportationPacket packet, CallbackInfo ci) {
        ad_astranautics$refreshAwaitingTeleportWorldPos();
    }

    @Inject(method = "handleAcceptTeleportPacket", at = @At("RETURN"))
    private void ad_astranautics$clearAwaitingIfDone(ServerboundAcceptTeleportationPacket packet, CallbackInfo ci) {
        if (this.awaitingPositionFromClient == null) {
            this.ad_astranautics$awaitingTeleportShip = null;
            this.ad_astranautics$awaitingTeleportLocalPos = null;
        }
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void ad_astranautics$updateAwaitingOnTick(CallbackInfo ci) {
        ad_astranautics$refreshAwaitingTeleportWorldPos();
    }

    @Inject(method = "handleMovePlayer", at = @At("HEAD"))
    private void ad_astranautics$updateAwaitingOnMove(ServerboundMovePlayerPacket packet, CallbackInfo ci) {
        ad_astranautics$refreshAwaitingTeleportWorldPos();
    }

    @Unique
    private static boolean ad_astranautics$isAboard(SubLevel ship, @org.jetbrains.annotations.Nullable Pose3dc pose, Vec3 worldPoint) {
        return ShipVolumeTracker.isPointInShipVolume(ship, pose, worldPoint, ad_astranautics$HULL_MARGIN);
    }
}
