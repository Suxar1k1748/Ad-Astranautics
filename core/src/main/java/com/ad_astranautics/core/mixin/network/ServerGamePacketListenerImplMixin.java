package com.ad_astranautics.core.mixin.network;

import com.ad_astranautics.core.sable.shipyard.ShipyardContext;
import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import com.ad_astranautics.core.sable.shipyard.ShipyardPayloadRedirector;
import com.ad_astranautics.core.util.SpaceUtil;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerCommonPacketListenerImpl.class)
public class ServerGamePacketListenerImplMixin {

    // автоматически оборачиваем C2S CustomPacketPayload для координат плота верфи (по паттерну IP)
    @WrapMethod(method = "handleCustomPayload")
    private void ad_astranautics$redirectCustomPayloadToShipyard(
            ServerboundCustomPayloadPacket packet,
            Operation<Void> original
    ) {
        if ((Object) this instanceof ServerGamePacketListenerImpl listener && packet != null) {
            ShipyardPayloadRedirector.RedirectTarget target =
                    ShipyardPayloadRedirector.resolve(listener.player, packet.payload());
            if (target != null) {
                ShipyardContext.withShipRedirect(target.shipyard(), target.ship(), target.hitResult(), () -> original.call(packet));
                return;
            }
        }
        original.call(packet);
    }

    // в космосе не шлём пустые вакуумные чанки и их выгрузку, иначе на скорости выше 2000 блоков/с канал ложится
    @Inject(method = "send(Lnet/minecraft/network/protocol/Packet;)V", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$suppressVoidChunkPacketsInSpace(Packet<?> packet, CallbackInfo ci) {
        if ((Object) this instanceof ServerGamePacketListenerImpl listener) {
            if (listener.player != null && listener.player.level() != null && SpaceUtil.isSpaceLevel(listener.player.level())) {
                if (packet instanceof ClientboundLevelChunkWithLightPacket chunkPacket) {
                    int cx = chunkPacket.getX();
                    int cz = chunkPacket.getZ();
                    if (!ShipyardManager.isShipyardPlotOrCoordinates(cx, cz)) {
                        ci.cancel();
                    }
                } else if (packet instanceof ClientboundForgetLevelChunkPacket forgetPacket) {
                    int cx = forgetPacket.pos().x;
                    int cz = forgetPacket.pos().z;
                    if (!ShipyardManager.isShipyardPlotOrCoordinates(cx, cz)) {
                        ci.cancel();
                    }
                }
            }
        }
    }
}
