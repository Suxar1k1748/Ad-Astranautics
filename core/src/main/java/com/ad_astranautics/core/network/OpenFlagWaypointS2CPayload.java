package com.ad_astranautics.core.network;

import com.ad_astranautics.core.flag.FlagWaypointClientHooks;
import com.ad_astranautics.core.flag.FlagWaypointPresets;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

public record OpenFlagWaypointS2CPayload(
        UUID waypointId,
        ResourceKey<Level> storageDim,
        BlockPos upperPos,
        String blockId,
        int colorRgb,
        String name,
        int maxDistance,
        boolean existingWaypoint,
        boolean inviteOpen
) implements CustomPacketPayload {

    public static final Type<OpenFlagWaypointS2CPayload> ID =
            new Type<>(ResourceLocation.fromNamespaceAndPath("ad_astranautics", "open_flag_waypoint"));

    public static final StreamCodec<FriendlyByteBuf, OpenFlagWaypointS2CPayload> CODEC = StreamCodec.of(
            OpenFlagWaypointS2CPayload::encode,
            OpenFlagWaypointS2CPayload::decode
    );

    private static void encode(FriendlyByteBuf buf, OpenFlagWaypointS2CPayload payload) {
        buf.writeUUID(payload.waypointId());
        buf.writeResourceKey(payload.storageDim());
        buf.writeBlockPos(payload.upperPos());
        buf.writeUtf(payload.blockId(), 128);
        buf.writeInt(payload.colorRgb());
        buf.writeUtf(payload.name(), FlagWaypointPresets.MAX_NAME_LENGTH);
        buf.writeInt(payload.maxDistance());
        buf.writeBoolean(payload.existingWaypoint());
        buf.writeBoolean(payload.inviteOpen());
    }

    private static OpenFlagWaypointS2CPayload decode(FriendlyByteBuf buf) {
        return new OpenFlagWaypointS2CPayload(
                buf.readUUID(),
                buf.readResourceKey(Registries.DIMENSION),
                buf.readBlockPos(),
                buf.readUtf(128),
                buf.readInt(),
                buf.readUtf(FlagWaypointPresets.MAX_NAME_LENGTH),
                buf.readInt(),
                buf.readBoolean(),
                buf.readBoolean()
        );
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }

    public static void handleData(OpenFlagWaypointS2CPayload payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) return;
        context.enqueueWork(() -> FlagWaypointClientHooks.openScreen(
                payload.waypointId(),
                payload.storageDim(),
                payload.upperPos(),
                payload.blockId(),
                payload.colorRgb(),
                payload.name(),
                payload.maxDistance(),
                payload.existingWaypoint(),
                payload.inviteOpen()
        ));
    }
}
