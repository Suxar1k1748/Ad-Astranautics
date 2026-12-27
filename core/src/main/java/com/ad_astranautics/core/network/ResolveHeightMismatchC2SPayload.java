package com.ad_astranautics.core.network;

import com.ad_astranautics.core.orbit.OrbitManager;
import net.minecraft.ChatFormatting;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public record ResolveHeightMismatchC2SPayload(boolean autoAdjust) implements CustomPacketPayload {

    public static final Type<ResolveHeightMismatchC2SPayload> ID =
            new Type<>(ResourceLocation.fromNamespaceAndPath("ad_astranautics", "resolve_height_mismatch"));

    public static final StreamCodec<FriendlyByteBuf, ResolveHeightMismatchC2SPayload> CODEC = StreamCodec.of(
            (buf, payload) -> buf.writeBoolean(payload.autoAdjust()),
            buf -> new ResolveHeightMismatchC2SPayload(buf.readBoolean())
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }

    public static void handleData(ResolveHeightMismatchC2SPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            MinecraftServer server = player.server;
            if (!server.isSingleplayerOwner(player.getGameProfile()) && !player.hasPermissions(2)) {
                return;
            }
            List<OrbitManager.HeightWarning> warnings = OrbitManager.getHeightWarnings();
            if (warnings.isEmpty()) {
                return;
            }
            OrbitManager.HeightWarning primary = pickPrimaryWarning(warnings);
            if (primary == null) {
                return;
            }

            if (payload.autoAdjust()) {
                OrbitManager.applyAutoAdjustForWorld(server);
                PlanetConfigSyncPayload.sendToAll(server);
                player.sendSystemMessage(
                        Component.translatable(
                                "ad_astranautics.warning.height_autoadjust_chat",
                                primary.autoAdaptedExit(),
                                primary.autoAdaptedEntry()
                        ).withStyle(ChatFormatting.YELLOW)
                );
            } else {
                OrbitManager.applyContinueWithoutAutoAdjust(server);
                PlanetConfigSyncPayload.sendToAll(server);
                player.sendSystemMessage(
                        Component.translatable(
                                "ad_astranautics.warning.height_continue_chat",
                                primary.minRecommendedExit(),
                                primary.minRecommendedEntry()
                        ).withStyle(ChatFormatting.RED)
                );
            }
        });
    }

    @Nullable
    private static OrbitManager.HeightWarning pickPrimaryWarning(List<OrbitManager.HeightWarning> warnings) {
        for (OrbitManager.HeightWarning w : warnings) {
            if ("earth".equals(w.planetName())) {
                return w;
            }
        }
        return warnings.isEmpty() ? null : warnings.get(0);
    }
}
