package com.ad_astranautics.core.network;

import com.ad_astranautics.core.flag.FlagWaypointManager;
import com.ad_astranautics.core.flag.FlagWaypointPresets;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;

public record SaveFlagWaypointC2SPayload(
        ResourceKey<Level> storageDim,
        BlockPos upperPos,
        String blockId,
        int colorRgb,
        String name,
        int maxDistance,
        List<ResourceLocation> visibleDimensions
) implements CustomPacketPayload {

    public static final Type<SaveFlagWaypointC2SPayload> ID =
            new Type<>(ResourceLocation.fromNamespaceAndPath("ad_astranautics", "save_flag_waypoint"));

    public static final StreamCodec<FriendlyByteBuf, SaveFlagWaypointC2SPayload> CODEC = StreamCodec.of(
            SaveFlagWaypointC2SPayload::encode,
            SaveFlagWaypointC2SPayload::decode
    );

    private static void encode(FriendlyByteBuf buf, SaveFlagWaypointC2SPayload payload) {
        buf.writeResourceKey(payload.storageDim());
        buf.writeBlockPos(payload.upperPos());
        buf.writeUtf(payload.blockId(), 128);
        buf.writeInt(payload.colorRgb());
        buf.writeUtf(payload.name(), FlagWaypointPresets.MAX_NAME_LENGTH);
        buf.writeInt(payload.maxDistance());
        List<ResourceLocation> dims = payload.visibleDimensions() != null ? payload.visibleDimensions() : List.of();
        buf.writeVarInt(dims.size());
        for (ResourceLocation d : dims) {
            buf.writeResourceLocation(d);
        }
    }

    private static SaveFlagWaypointC2SPayload decode(FriendlyByteBuf buf) {
        ResourceKey<Level> storageDim = buf.readResourceKey(Registries.DIMENSION);
        BlockPos upperPos = buf.readBlockPos();
        String blockId = buf.readUtf(128);
        int colorRgb = buf.readInt();
        String name = buf.readUtf(FlagWaypointPresets.MAX_NAME_LENGTH);
        int dist = buf.readInt();
        int count = Math.max(0, Math.min(buf.readVarInt(), 256));
        List<ResourceLocation> dims = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            dims.add(buf.readResourceLocation());
        }
        return new SaveFlagWaypointC2SPayload(storageDim, upperPos, blockId, colorRgb, name, dist, List.copyOf(dims));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }

    public static void handleData(SaveFlagWaypointC2SPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                FlagWaypointManager.saveFromClient(
                        player,
                        payload.storageDim(),
                        payload.upperPos(),
                        payload.blockId(),
                        payload.colorRgb(),
                        payload.name(),
                        payload.maxDistance(),
                        false,
                        payload.visibleDimensions()
                );
            }
        });
    }
}
