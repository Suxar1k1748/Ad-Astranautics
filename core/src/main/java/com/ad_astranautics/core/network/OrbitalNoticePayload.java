package com.ad_astranautics.core.network;

import com.ad_astranautics.core.client.OrbitalNoticeHud;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record OrbitalNoticePayload(Component message) implements CustomPacketPayload {

    public static final Type<OrbitalNoticePayload> ID = new Type<>(
            ResourceLocation.fromNamespaceAndPath("ad_astranautics", "orbital_notice"));

    public static final StreamCodec<RegistryFriendlyByteBuf, OrbitalNoticePayload> CODEC = StreamCodec.composite(
            ComponentSerialization.TRUSTED_STREAM_CODEC,
            OrbitalNoticePayload::message,
            OrbitalNoticePayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }

    public static void handleData(OrbitalNoticePayload payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) return;
        context.enqueueWork(() -> ClientDispatch.show(payload.message()));
    }

    private static final class ClientDispatch {
        private static void show(Component message) {
            OrbitalNoticeHud.show(message);
        }
    }
}
