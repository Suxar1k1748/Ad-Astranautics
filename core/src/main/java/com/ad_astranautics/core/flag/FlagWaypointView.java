package com.ad_astranautics.core.flag;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public record FlagWaypointView(
        UUID id,
        BlockPos upperPos,
        @Nullable UUID shipId,
        ResourceKey<Level> dim,
        double worldX,
        double worldY,
        double worldZ,
        String name,
        int maxDistance,
        int colorRgb,
        String ownerName,
        boolean ownedByViewer,
        List<ResourceLocation> visibleDimensions
) {

    public boolean isVisibleIn(ResourceKey<Level> playerDim) {
        if (visibleDimensions == null || visibleDimensions.isEmpty()) {
            return true;
        }
        return playerDim != null && visibleDimensions.contains(playerDim.location());
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeUUID(id);
        buf.writeBlockPos(upperPos);
        buf.writeBoolean(shipId != null);
        if (shipId != null) {
            buf.writeUUID(shipId);
        }
        buf.writeResourceKey(dim);
        buf.writeDouble(worldX);
        buf.writeDouble(worldY);
        buf.writeDouble(worldZ);
        buf.writeUtf(name, FlagWaypointPresets.MAX_NAME_LENGTH);
        buf.writeInt(maxDistance);
        buf.writeInt(colorRgb);
        buf.writeUtf(ownerName, 64);
        buf.writeBoolean(ownedByViewer);
        List<ResourceLocation> dims = visibleDimensions != null ? visibleDimensions : List.of();
        buf.writeVarInt(dims.size());
        for (ResourceLocation d : dims) {
            buf.writeResourceLocation(d);
        }
    }

    public static FlagWaypointView decode(FriendlyByteBuf buf) {
        UUID id = buf.readUUID();
        BlockPos upperPos = buf.readBlockPos();
        UUID shipId = buf.readBoolean() ? buf.readUUID() : null;
        ResourceKey<Level> dim = buf.readResourceKey(Registries.DIMENSION);
        double worldX = buf.readDouble();
        double worldY = buf.readDouble();
        double worldZ = buf.readDouble();
        String name = buf.readUtf(FlagWaypointPresets.MAX_NAME_LENGTH);
        int maxDistance = buf.readInt();
        int colorRgb = buf.readInt();
        String ownerName = buf.readUtf(64);
        boolean owned = buf.readBoolean();
        int dimCount = Math.max(0, Math.min(buf.readVarInt(), 256));
        List<ResourceLocation> dims = new ArrayList<>(dimCount);
        for (int i = 0; i < dimCount; i++) {
            dims.add(buf.readResourceLocation());
        }
        return new FlagWaypointView(id, upperPos, shipId, dim, worldX, worldY, worldZ, name, maxDistance, colorRgb, ownerName, owned, List.copyOf(dims));
    }
}
