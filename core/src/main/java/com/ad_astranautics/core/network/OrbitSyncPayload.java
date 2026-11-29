package com.ad_astranautics.core.network;

import com.ad_astranautics.core.orbit.OrbitManager;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import it.unimi.dsi.fastutil.HashCommon;

public record OrbitSyncPayload(double time, double speed, int visualSeed) implements CustomPacketPayload {
    public static final Type<OrbitSyncPayload> ID = new Type<>(ResourceLocation.fromNamespaceAndPath("ad_astranautics", "orbit_sync"));
    public static final StreamCodec<ByteBuf, OrbitSyncPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.DOUBLE, OrbitSyncPayload::time,
        ByteBufCodecs.DOUBLE, OrbitSyncPayload::speed,
        ByteBufCodecs.VAR_INT, OrbitSyncPayload::visualSeed,
        OrbitSyncPayload::new
    );

    public static OrbitSyncPayload create(MinecraftServer server) {
        return new OrbitSyncPayload(OrbitManager.getVirtualTime(), OrbitManager.getSpeedMultiplier(), visualSeed(server));
    }

    // односторонний хеш сида 0..99999 для неба, чтоб не светить реальный сид мира клиенту
    public static int visualSeed(MinecraftServer server) {
        long seed = server.getWorldData().worldGenOptions().seed();
        long mixed = HashCommon.murmurHash3(seed ^ 0x6A09E667F3BCC909L);
        return (int) Math.floorMod(mixed, 100_000L);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }

    public static void handleData(OrbitSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            // в сингле и у хоста локалки сервер в той же JVM, отложенный пакет откатил бы его время назад
            if (ServerLifecycleHooks.getCurrentServer() != null) {
                return;
            }
            OrbitManager.setVirtualTime(payload.time());
            OrbitManager.setSpeedMultiplier(payload.speed());
            OrbitManager.setVisualSeed(payload.visualSeed());
        });
    }
}
