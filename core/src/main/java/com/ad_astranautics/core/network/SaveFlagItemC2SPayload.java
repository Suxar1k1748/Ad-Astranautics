package com.ad_astranautics.core.network;

import com.ad_astranautics.core.flag.FlagItemData;
import com.ad_astranautics.core.flag.FlagWaypointPresets;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;

public record SaveFlagItemC2SPayload(
        int handOrdinal,
        String name,
        int maxDistance,
        List<ResourceLocation> visibleDimensions
) implements CustomPacketPayload {

    public static final Type<SaveFlagItemC2SPayload> ID =
            new Type<>(ResourceLocation.fromNamespaceAndPath("ad_astranautics", "save_flag_item"));

    public static final StreamCodec<FriendlyByteBuf, SaveFlagItemC2SPayload> CODEC = StreamCodec.of(
            SaveFlagItemC2SPayload::encode,
            SaveFlagItemC2SPayload::decode
    );

    private static void encode(FriendlyByteBuf buf, SaveFlagItemC2SPayload payload) {
        buf.writeVarInt(payload.handOrdinal());
        buf.writeUtf(payload.name(), FlagWaypointPresets.MAX_NAME_LENGTH);
        buf.writeInt(payload.maxDistance());
        List<ResourceLocation> dims = payload.visibleDimensions() != null ? payload.visibleDimensions() : List.of();
        buf.writeVarInt(dims.size());
        for (ResourceLocation d : dims) {
            buf.writeResourceLocation(d);
        }
    }

    private static SaveFlagItemC2SPayload decode(FriendlyByteBuf buf) {
        int hand = buf.readVarInt();
        String name = buf.readUtf(FlagWaypointPresets.MAX_NAME_LENGTH);
        int dist = buf.readInt();
        int count = Math.max(0, Math.min(buf.readVarInt(), 256));
        List<ResourceLocation> dims = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            dims.add(buf.readResourceLocation());
        }
        return new SaveFlagItemC2SPayload(hand, name, dist, List.copyOf(dims));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }

    public static void handleData(SaveFlagItemC2SPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) return;
            InteractionHand hand = payload.handOrdinal() == 1 ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
            ItemStack stack = player.getItemInHand(hand);
            if (!FlagItemData.isFlagStack(stack)) return;
            FlagItemData.saveToStack(stack, payload.name(), payload.maxDistance(), payload.visibleDimensions());
            player.getInventory().setChanged();
            player.inventoryMenu.broadcastChanges();
        });
    }
}
