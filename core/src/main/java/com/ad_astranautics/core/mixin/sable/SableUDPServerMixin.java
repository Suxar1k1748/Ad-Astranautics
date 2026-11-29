package com.ad_astranautics.core.mixin.sable;

import dev.ryanhcode.sable.network.udp.SableUDPServer;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.net.InetSocketAddress;

@Mixin(value = SableUDPServer.class, remap = false)
public abstract class SableUDPServerMixin {

    // ускоряем фолбэк с UDP на TCP с ~25с до ~5с, иначе за NAT и в туннелях игроки долго не видят корабли
    @ModifyConstant(method = "sendPings", constant = @Constant(intValue = 10))
    private int ad_astranautics$fasterUdpFallbackThreshold(int original) {
        return 2;
    }

    @ModifyConstant(method = "sendPings", constant = @Constant(longValue = 25000L))
    private long ad_astranautics$accurateFallbackLogMs(long original) {
        return 5000L;
    }

    @Inject(method = "beginAuthentication", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$skipNonInetUdpAuth(ServerPlayer player, CallbackInfo ci) {
        if (player == null || player.connection == null
                || !(player.connection.getRemoteAddress() instanceof InetSocketAddress)) {
            ci.cancel();
        }
    }
}
