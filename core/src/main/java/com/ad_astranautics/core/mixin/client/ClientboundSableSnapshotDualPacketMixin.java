package com.ad_astranautics.core.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ryanhcode.sable.network.packets.ClientboundSableSnapshotDualPacket;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = ClientboundSableSnapshotDualPacket.class, remap = false)
public abstract class ClientboundSableSnapshotDualPacketMixin {

    @WrapOperation(
            method = "handleClient(Lnet/minecraft/world/level/Level;Ldev/ryanhcode/sable/network/packets/PacketReceiveMode;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lorg/slf4j/Logger;error(Ljava/lang/String;)V"
            )
    )
    private void ad_astranautics$suppressMissingSubLevelError(Logger instance, String msg, Operation<Void> original) {
        if ("Received a sub-level movement packet for a non-existent sub-level".equals(msg)) {
            // при смене мира или до первичной синхронизации суб-уровня еще нет, это норма
            return;
        }
        original.call(instance, msg);
    }
}
