package com.ad_astranautics.core.mixin.network;

import com.ad_astranautics.core.sable.bridge.ShipSeatExtension;
import com.ad_astranautics.core.util.SpaceUtil;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import dev.ryanhcode.sable.Sable;

@Mixin(ServerGamePacketListenerImpl.class)
public class VehicleMovementMixin {

    @Shadow
    public ServerPlayer player;

    @Shadow
    private boolean clientVehicleIsFloating;

    @Shadow
    private boolean clientIsFloating;

    // false означает что опора есть, иначе сервер начнёт кикать за полёт в космосе и на креслах
    @Inject(method = "noBlocksAround", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$bypassNoBlocksAround(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (entity != null && entity.level() != null) {
            if (entity.getY() > 320.0 || entity.getY() < -64.0
                    || SpaceUtil.isSpaceLevel(entity.level())
                    || entity instanceof ShipSeatExtension
                    || (entity.isPassenger() && entity.getVehicle() instanceof ShipSeatExtension)) {
                cir.setReturnValue(false);
            }
        }
    }

    // перехватываем isSingleplayerOwner только в движении, чтобы убрать кик за скорость корабля и не сломать остальные проверки
    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(
            method = {"handleMovePlayer", "handleMoveVehicle"},
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;isSingleplayerOwner()Z"),
            require = 2
    )
    private boolean ad_astranautics$noSpeedLimitAboardShips(ServerGamePacketListenerImpl listener,
            com.llamalad7.mixinextras.injector.wrapoperation.Operation<Boolean> original) {
        if (original.call(listener)) return true;
        ServerPlayer p = listener.player;
        if (p == null || p.level() == null) return false;
        return p.isSpectator() || p.isCreative() || p.getAbilities().flying
                || SpaceUtil.isSpaceLevel(p.level())
                || Sable.HELPER.getTrackingSubLevel(p) != null
                || Sable.HELPER.getVehicleSubLevel(p) != null;
    }

    @Inject(method = "handleMoveVehicle", at = @At("HEAD"))
    private void ad_astranautics$resetFloatingOnVehicleMove(ServerboundMoveVehiclePacket packet, CallbackInfo ci) {
        if (this.player == null || this.player.server == null || !this.player.server.isSameThread()) return;
        if (this.player.level() != null && (SpaceUtil.isSpaceLevel(this.player.level())
                || this.player.getY() > 320.0 || this.player.getY() < -64.0)) {
            this.clientVehicleIsFloating = false;
        }
    }

    @Inject(method = "handleMovePlayer", at = @At("HEAD"))
    private void ad_astranautics$resetFloatingOnPlayerMove(ServerboundMovePlayerPacket packet, CallbackInfo ci) {
        if (this.player == null || this.player.server == null || !this.player.server.isSameThread()) return;
        if (this.player.level() != null && (SpaceUtil.isSpaceLevel(this.player.level())
                || this.player.getY() > 320.0 || this.player.getY() < -64.0)) {
            this.clientIsFloating = false;
        }
    }
}
