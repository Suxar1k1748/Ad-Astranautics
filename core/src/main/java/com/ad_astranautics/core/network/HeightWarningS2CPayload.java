package com.ad_astranautics.core.network;

import com.ad_astranautics.core.client.notice.HeightWarningScreen;
import com.ad_astranautics.core.orbit.OrbitManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public record HeightWarningS2CPayload(List<OrbitManager.HeightWarning> warnings) implements CustomPacketPayload {

    public static final Type<HeightWarningS2CPayload> ID =
            new Type<>(ResourceLocation.fromNamespaceAndPath("ad_astranautics", "height_warning"));

    public static final StreamCodec<FriendlyByteBuf, HeightWarningS2CPayload> CODEC = StreamCodec.of(
            HeightWarningS2CPayload::encode,
            HeightWarningS2CPayload::decode
    );

    private static void encode(FriendlyByteBuf buf, HeightWarningS2CPayload payload) {
        List<OrbitManager.HeightWarning> list = payload.warnings();
        buf.writeVarInt(list.size());
        for (OrbitManager.HeightWarning w : list) {
            buf.writeUtf(w.planetName());
            buf.writeVarInt(w.configuredExit());
            buf.writeVarInt(w.maxBuildHeight());
            buf.writeVarInt(w.minRecommendedExit());
            buf.writeVarInt(w.minRecommendedEntry());
            buf.writeVarInt(w.autoAdaptedExit());
            buf.writeVarInt(w.autoAdaptedEntry());
        }
    }

    private static HeightWarningS2CPayload decode(FriendlyByteBuf buf) {
        int count = Math.max(0, Math.min(buf.readVarInt(), 64));
        List<OrbitManager.HeightWarning> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            list.add(new OrbitManager.HeightWarning(
                    buf.readUtf(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt()
            ));
        }
        return new HeightWarningS2CPayload(Collections.unmodifiableList(list));
    }

    public static void sendTo(ServerPlayer player, List<OrbitManager.HeightWarning> warnings) {
        if (player != null && warnings != null && !warnings.isEmpty()) {
            PacketDistributor.sendToPlayer(player, new HeightWarningS2CPayload(warnings));
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }

    public static void handleData(HeightWarningS2CPayload payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) return;
        context.enqueueWork(() -> ClientDispatch.queue(payload.warnings()));
    }

    private static final class ClientDispatch {
        private static void queue(List<OrbitManager.HeightWarning> warnings) {
            HeightWarningScreen.queuePending(warnings);
        }
    }
}
