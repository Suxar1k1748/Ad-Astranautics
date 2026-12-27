package com.ad_astranautics.core.network;

import com.ad_astranautics.core.orbit.OrbitManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public record PlanetConfigSyncPayload(List<OrbitManager.SyncedPlanetHeight> heights) implements CustomPacketPayload {

    public static final Type<PlanetConfigSyncPayload> ID =
            new Type<>(ResourceLocation.fromNamespaceAndPath("ad_astranautics", "planet_config_sync"));

    public static final StreamCodec<FriendlyByteBuf, PlanetConfigSyncPayload> CODEC = StreamCodec.of(
            PlanetConfigSyncPayload::encode,
            PlanetConfigSyncPayload::decode
    );

    private static void encode(FriendlyByteBuf buf, PlanetConfigSyncPayload payload) {
        List<OrbitManager.SyncedPlanetHeight> list = payload.heights();
        buf.writeVarInt(list.size());
        for (OrbitManager.SyncedPlanetHeight entry : list) {
            buf.writeUtf(entry.planetName());
            buf.writeDouble(entry.exitHeight());
            buf.writeDouble(entry.entryHeight());
            buf.writeDouble(entry.visualStartY());
            buf.writeVarInt(entry.maxBuildHeight());
        }
    }

    private static PlanetConfigSyncPayload decode(FriendlyByteBuf buf) {
        int count = Math.max(0, Math.min(buf.readVarInt(), 128));
        List<OrbitManager.SyncedPlanetHeight> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            String name = buf.readUtf();
            double exitH = buf.readDouble();
            double entryH = buf.readDouble();
            double startY = buf.readDouble();
            int maxBuild = buf.readVarInt();
            list.add(new OrbitManager.SyncedPlanetHeight(name, exitH, entryH, startY, maxBuild));
        }
        return new PlanetConfigSyncPayload(Collections.unmodifiableList(list));
    }

    public static PlanetConfigSyncPayload create() {
        return new PlanetConfigSyncPayload(OrbitManager.collectSyncedHeights());
    }

    public static void sendTo(ServerPlayer player) {
        if (player != null) {
            PacketDistributor.sendToPlayer(player, create());
        }
    }

    public static void sendToAll(MinecraftServer server) {
        if (server != null) {
            PacketDistributor.sendToAllPlayers(create());
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }

    public static void handleData(PlanetConfigSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (ServerLifecycleHooks.getCurrentServer() != null) {
                return;
            }
            OrbitManager.applySyncedHeights(payload.heights());
        });
    }
}
