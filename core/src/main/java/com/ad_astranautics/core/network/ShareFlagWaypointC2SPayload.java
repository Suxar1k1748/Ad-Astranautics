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

public record ShareFlagWaypointC2SPayload(
        ResourceKey<Level> storageDim,
        BlockPos upperPos,
        String blockId,
        int colorRgb,
        String name,
        int maxDistance
) implements CustomPacketPayload {

    public static final Type<ShareFlagWaypointC2SPayload> ID =
            new Type<>(ResourceLocation.fromNamespaceAndPath("ad_astranautics", "share_flag_waypoint"));

    public static final StreamCodec<FriendlyByteBuf, ShareFlagWaypointC2SPayload> CODEC = StreamCodec.of(
            ShareFlagWaypointC2SPayload::encode,
            ShareFlagWaypointC2SPayload::decode
    );

    private static void encode(FriendlyByteBuf buf, ShareFlagWaypointC2SPayload payload) {
        buf.writeResourceKey(payload.storageDim());
        buf.writeBlockPos(payload.upperPos());
        buf.writeUtf(payload.blockId(), 128);
        buf.writeInt(payload.colorRgb());
        buf.writeUtf(payload.name(), FlagWaypointPresets.MAX_NAME_LENGTH);
        buf.writeInt(payload.maxDistance());
    }

    private static ShareFlagWaypointC2SPayload decode(FriendlyByteBuf buf) {
        return new ShareFlagWaypointC2SPayload(
                buf.readResourceKey(Registries.DIMENSION),
                buf.readBlockPos(),
                buf.readUtf(128),
                buf.readInt(),
                buf.readUtf(FlagWaypointPresets.MAX_NAME_LENGTH),
                buf.readInt()
        );
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }

    public static void handleData(ShareFlagWaypointC2SPayload payload, IPayloadContext context) {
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
                        true
                );
            }
        });
    }
}
