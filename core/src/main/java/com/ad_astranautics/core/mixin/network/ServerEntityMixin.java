package com.ad_astranautics.core.mixin.network;

import com.ad_astranautics.core.sable.bridge.ShipSeatExtension;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.VecDeltaCodec;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.network.bundle.PacketAndPayloadAcceptor;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerEntity.class)
public abstract class ServerEntityMixin {

    @Shadow @Final private Entity entity;
    @Shadow @Final private VecDeltaCodec positionCodec;

    // у SeatEntity из Create updateInterval максимальный и positionCodec залипает на точке спавна, обновляем базу вручную
    @Inject(method = "sendPairingData", at = @At("HEAD"))
    private void ad_astranautics$syncSeatBaseBeforePair(
            ServerPlayer player,
            PacketAndPayloadAcceptor<ClientGamePacketListener> acceptor,
            CallbackInfo ci
    ) {
        if (this.entity instanceof ShipSeatExtension seat && seat.ad_astranautics$isBoundToShip()) {
            this.positionCodec.setBase(this.entity.trackingPosition());
        }
    }

    @Inject(method = "sendChanges", at = @At("HEAD"))
    private void ad_astranautics$syncSeatBaseOnTick(CallbackInfo ci) {
        if (this.entity instanceof ShipSeatExtension seat && seat.ad_astranautics$isBoundToShip()) {
            this.positionCodec.setBase(this.entity.trackingPosition());
        }
    }
}
