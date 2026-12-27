package com.ad_astranautics.core.network;

import com.ad_astranautics.core.orbit.OrbitalStationLaunchHelper;
import earth.terrarium.adastra.common.entities.vehicles.Rocket;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record LaunchOrbitalStationC2SPayload(int rocketEntityId) implements CustomPacketPayload {

    public static final Type<LaunchOrbitalStationC2SPayload> ID = new Type<>(
            ResourceLocation.fromNamespaceAndPath("ad_astranautics", "launch_orbital_station"));

    public static final StreamCodec<FriendlyByteBuf, LaunchOrbitalStationC2SPayload> CODEC = StreamCodec.of(
            (buf, payload) -> buf.writeVarInt(payload.rocketEntityId),
            buf -> new LaunchOrbitalStationC2SPayload(buf.readVarInt())
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }

    public static void handleData(LaunchOrbitalStationC2SPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) return;
            Entity entity = player.serverLevel().getEntity(payload.rocketEntityId());
            if (entity instanceof Rocket rocket && rocket.distanceToSqr(player) <= 100.0) {
                OrbitalStationLaunchHelper.launchOrbitalMission(player, rocket);
            }
        });
    }
}
