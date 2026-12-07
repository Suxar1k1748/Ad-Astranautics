package com.ad_astranautics.core.mixin.sable;

import com.ad_astranautics.core.sable.bridge.ShipSeatExtension;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.EntityMovementExtension;
import dev.ryanhcode.sable.mixinterface.player_freezing.PlayerFreezeExtension;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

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
                } else {
                    double jumpSq = tracking.logicalPose().position().distanceSquared(tracking.lastPose().position());
                    if (jumpSq > 256.0 * 256.0) {
                        // при скачке больше 256 блоков выравниваем lastPose, иначе игрока выкинет дельтой
                        tracking.updateLastPose();
                    }
                }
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
}
