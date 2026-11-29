package com.ad_astranautics.core.mixin.client;

import dev.ryanhcode.sable.network.packets.tcp.ClientboundSableUDPActivationPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.Connection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.Locale;

@Mixin(value = ClientboundSableUDPActivationPacket.class, remap = false)
public abstract class ClientboundSableUDPActivationPacketMixin {

    @Inject(method = "handle(Lfoundry/veil/api/network/handler/PacketContext;)V", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$guardEssentialAndLocalAddress(CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        ClientPacketListener listener = mc != null ? mc.getConnection() : null;
        Connection conn = listener != null ? listener.getConnection() : null;
        if (conn == null) {
            ci.cancel();
            return;
        }
        SocketAddress remote = conn.getRemoteAddress();
        // локальные netty и p2p-адреса не inet, без проверки sable падает с ClassCastException
        if (!(remote instanceof InetSocketAddress inet) || inet.isUnresolved()) {
            ci.cancel();
            return;
        }
        ServerData serverData = mc.getCurrentServer();
        if (serverData != null && serverData.ip != null) {
            String host = serverData.ip.toLowerCase(Locale.ROOT);
            if (host.contains(".essential-sps") || host.endsWith("essential.gg")) {
                // через essential трафик идет по ice/quic-туннелю, прямой внешний udp там не работает
                ci.cancel();
            }
        }
    }
}
