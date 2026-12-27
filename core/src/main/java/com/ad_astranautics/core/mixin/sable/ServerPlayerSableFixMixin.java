package com.ad_astranautics.core.mixin.sable;

import com.ad_astranautics.core.sable.bridge.ShipSeatExtension;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.EntityMovementExtension;
import dev.ryanhcode.sable.mixinterface.player_freezing.PlayerFreezeExtension;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Set;

@Mixin(value = ServerPlayer.class, priority = 1500)
public abstract class ServerPlayerSableFixMixin {

    // сбрасываем залипшую заморозку и трекинг саб-уровня при посадке или смене мира
    @Inject(method = "tick", at = @At("HEAD"))
    private void ad_astranautics$preventSableDeltaExplosion(CallbackInfo ci) {
        ServerPlayer player = (ServerPlayer) (Object) this;
        if (player instanceof PlayerFreezeExtension freezeExt) {
            if (freezeExt.sable$getFrozenToSubLevel() != null) {
                freezeExt.sable$freezeTo(null, null);
            }
        }
        if (player instanceof EntityMovementExtension ext) {
            SubLevel tracking = ext.sable$getTrackingSubLevel();
            if (tracking != null) {
                if (player.isSpectator() || player.noPhysics || player.isPassenger() || tracking.isRemoved() || tracking.getLevel() != player.level()) {
                    ext.sable$setTrackingSubLevel(null);
                    com.ad_astranautics.core.util.ShipPoseUtil.clearServerPlayerLocalFrame(player);
                } else {
                    double jumpSq = tracking.logicalPose().position().distanceSquared(tracking.lastPose().position());
                    if (jumpSq > 100_000.0 * 100_000.0) {
                        // при межпланетном/телепортном скачке выравниваем lastPose, но не режем гиперскорость
                        tracking.updateLastPose();
                    }
                }
            } else {
                com.ad_astranautics.core.util.ShipPoseUtil.clearServerPlayerLocalFrame(player);
            }
        }
    }

    @WrapOperation(
            method = "startRiding",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;teleport(DDDFF)V"
            )
    )
    private void ad_astranautics$bypassSableRidingTeleport(
            ServerGamePacketListenerImpl connection,
            double x, double y, double z, float yaw, float pitch,
            Operation<Void> original
    ) {
        ServerPlayer player = (ServerPlayer) (Object) this;
        Entity vehicle = player.getVehicle();
        if (vehicle instanceof ShipSeatExtension seat && seat.ad_astranautics$isBoundToShip()) {
            // глушим пакет телепорта на координаты плота, иначе клиент улетит за 20 млн блоков и повиснет
            return;
        }
        if (vehicle != null) {
            connection.teleport(x, y, z, yaw, pitch);
            return;
        }
        original.call(connection, x, y, z, yaw, pitch);
    }

    @Inject(method = "dismountTo", at = @At("TAIL"))
    private void ad_astranautics$syncShipFrameAfterDismount(double x, double y, double z, CallbackInfo ci) {
        ServerPlayer player = (ServerPlayer) (Object) this;
        if (player.connection == null || !(player instanceof EntityMovementExtension ext)) {
            return;
        }
        SubLevel tracking = ext.sable$getTrackingSubLevel();
        if (!(tracking instanceof ServerSubLevel ssl) || ssl.isRemoved() || ssl.getLevel() != player.level()) {
            return;
        }
        LevelPlot plot = ssl.getPlot();
        if (plot == null || plot.getBoundingBox() == null) {
            return;
        }
        Vec3 local = ssl.logicalPose().transformPositionInverse(player.getBoundingBox().getCenter());
        if (!plot.getBoundingBox().toAABB().inflate(2.0).contains(local)) {
            return;
        }
        double px = player.getX();
        double py = player.getY();
        double pz = player.getZ();
        player.xo = px;
        player.yo = py;
        player.zo = pz;
        player.xOld = px;
        player.yOld = py;
        player.zOld = pz;
        player.connection.resetPosition();
        player.connection.teleport(px, py, pz, 0.0f, 0.0f, Set.of(RelativeMovement.X_ROT, RelativeMovement.Y_ROT));
    }
}
