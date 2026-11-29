package com.ad_astranautics.core.network;

import com.ad_astranautics.core.orbit.PlanetFrame;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public record PlanetFrameSyncPayload(Map<String, PlanetFrame.FaceState> states) implements CustomPacketPayload {

    public static final Type<PlanetFrameSyncPayload> ID =
            new Type<>(ResourceLocation.fromNamespaceAndPath("ad_astranautics", "planet_frame_sync"));

    public static final StreamCodec<FriendlyByteBuf, PlanetFrameSyncPayload> CODEC = StreamCodec.of(
            PlanetFrameSyncPayload::encode,
            PlanetFrameSyncPayload::decode
    );

    private static void encode(FriendlyByteBuf buf, PlanetFrameSyncPayload payload) {
        Map<String, PlanetFrame.FaceState> map = payload.states();
        buf.writeVarInt(map.size());
        for (Map.Entry<String, PlanetFrame.FaceState> entry : map.entrySet()) {
            PlanetFrame.FaceState s = entry.getValue();
            buf.writeUtf(entry.getKey());
            buf.writeByte(s.face().ordinal());
            buf.writeDouble(s.faceU());
            buf.writeDouble(s.faceV());
            buf.writeDouble(s.anchorX());
            buf.writeDouble(s.anchorZ());
            buf.writeBoolean(s.hasAnchor());
            buf.writeDouble(s.departureX());
            buf.writeDouble(s.departureZ());
            buf.writeBoolean(s.hasDeparture());
        }
    }

    private static PlanetFrameSyncPayload decode(FriendlyByteBuf buf) {
        int count = Math.max(0, Math.min(buf.readVarInt(), 128));
        PlanetFrame.CubeFace[] faces = PlanetFrame.CubeFace.values();
        Map<String, PlanetFrame.FaceState> map = new LinkedHashMap<>(count);
        for (int i = 0; i < count; i++) {
            String name = buf.readUtf();
            int ord = buf.readByte();
            PlanetFrame.CubeFace face = (ord >= 0 && ord < faces.length) ? faces[ord] : PlanetFrame.CubeFace.TOP;
            double faceU = buf.readDouble();
            double faceV = buf.readDouble();
            double anchorX = buf.readDouble();
            double anchorZ = buf.readDouble();
            boolean hasAnchor = buf.readBoolean();
            double depX = buf.readDouble();
            double depZ = buf.readDouble();
            boolean hasDep = buf.readBoolean();
            map.put(name, new PlanetFrame.FaceState(face, faceU, faceV, anchorX, anchorZ, hasAnchor, depX, depZ, hasDep));
        }
        return new PlanetFrameSyncPayload(Collections.unmodifiableMap(map));
    }

    public static PlanetFrameSyncPayload fromPlayer(ServerPlayer player) {
        return new PlanetFrameSyncPayload(PlanetFrame.collectPlayerStates(player));
    }

    public static void sendTo(ServerPlayer player) {
        if (player != null) {
            PacketDistributor.sendToPlayer(player, fromPlayer(player));
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }

    public static void handleData(PlanetFrameSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> PlanetFrame.setClientStates(payload.states()));
    }
}

