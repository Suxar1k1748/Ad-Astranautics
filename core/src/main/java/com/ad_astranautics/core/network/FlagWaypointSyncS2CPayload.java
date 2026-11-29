package com.ad_astranautics.core.network;

import com.ad_astranautics.core.flag.FlagWaypointView;
import com.ad_astranautics.core.flag.client.ClientFlagWaypoints;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public record FlagWaypointSyncS2CPayload(List<FlagWaypointView> waypoints) implements CustomPacketPayload {

    public static final Type<FlagWaypointSyncS2CPayload> ID =
            new Type<>(ResourceLocation.fromNamespaceAndPath("ad_astranautics", "flag_waypoint_sync"));

    public static final StreamCodec<FriendlyByteBuf, FlagWaypointSyncS2CPayload> CODEC = StreamCodec.of(
            FlagWaypointSyncS2CPayload::encode,
            FlagWaypointSyncS2CPayload::decode
    );

    private static void encode(FriendlyByteBuf buf, FlagWaypointSyncS2CPayload payload) {
        List<FlagWaypointView> list = payload.waypoints();
        buf.writeVarInt(list.size());
        for (FlagWaypointView view : list) {
            view.encode(buf);
        }
    }

    private static FlagWaypointSyncS2CPayload decode(FriendlyByteBuf buf) {
        int count = Math.max(0, Math.min(buf.readVarInt(), 1024));
        List<FlagWaypointView> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            list.add(FlagWaypointView.decode(buf));
        }
        return new FlagWaypointSyncS2CPayload(Collections.unmodifiableList(list));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }

    public static void handleData(FlagWaypointSyncS2CPayload payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) return;
        context.enqueueWork(() -> ClientFlagWaypoints.setWaypoints(payload.waypoints()));
    }
}
