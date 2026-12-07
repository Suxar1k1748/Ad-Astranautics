package com.ad_astranautics.core.mixin.network;

import com.ad_astranautics.core.sable.plot.PlotGridConstants;
import com.ad_astranautics.core.util.SpaceUtil;
import net.minecraft.network.protocol.Packet;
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

    // в космосе не шлём пустые вакуумные чанки и их выгрузку, иначе на скорости выше 2000 блоков/с канал ложится
    @Inject(method = "send(Lnet/minecraft/network/protocol/Packet;)V", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$suppressVoidChunkPacketsInSpace(Packet<?> packet, CallbackInfo ci) {
        if ((Object) this instanceof ServerGamePacketListenerImpl listener) {
            if (listener.player != null && listener.player.level() != null && SpaceUtil.isSpaceLevel(listener.player.level())) {
                if (packet instanceof ClientboundLevelChunkWithLightPacket chunkPacket) {
                    int cx = chunkPacket.getX();
                    int cz = chunkPacket.getZ();
                    if (!PlotGridConstants.isPlotGridChunk(cx, cz)) {
                        ci.cancel();
                    }
                } else if (packet instanceof ClientboundForgetLevelChunkPacket forgetPacket) {
                    int cx = forgetPacket.pos().x;
                    int cz = forgetPacket.pos().z;
                    if (!PlotGridConstants.isPlotGridChunk(cx, cz)) {
                        ci.cancel();
                    }
                }
            }
        }
    }
}
