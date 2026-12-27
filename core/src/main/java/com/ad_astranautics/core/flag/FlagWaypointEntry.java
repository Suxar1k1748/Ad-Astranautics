package com.ad_astranautics.core.flag;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class FlagWaypointEntry {

    public static final double LOCAL_OFFSET_X = 0.5;
    public static final double LOCAL_OFFSET_Y = 2.5;
    public static final double LOCAL_OFFSET_Z = 0.5;

    private final UUID id;
    private ResourceKey<Level> storageDim;
    private final BlockPos upperPos;
    @Nullable
    private UUID shipId;
    @Nullable
    private UUID ownerId;
    private String ownerName;
    private String blockId;
    private int colorRgb;
    private String name;
    private int maxDistance;
    private boolean inviteOpen;
    private final Set<UUID> viewers = new LinkedHashSet<>();
    private final Set<ResourceLocation> visibleDimensions = new LinkedHashSet<>();

    private ResourceKey<Level> currentDim;
    private double worldX;
    private double worldY;
    private double worldZ;

    public FlagWaypointEntry(
            UUID id,
            ResourceKey<Level> storageDim,
            BlockPos upperPos,
            @Nullable UUID shipId,
            @Nullable UUID ownerId,
            String ownerName,
            String blockId,
            int colorRgb,
            String name,
            int maxDistance,
            boolean inviteOpen,
            ResourceKey<Level> currentDim,
            double worldX,
            double worldY,
            double worldZ
    ) {
        this.id = id;
        this.storageDim = storageDim;
        this.upperPos = upperPos.immutable();
        this.shipId = shipId;
        this.ownerId = ownerId;
        this.ownerName = ownerName != null ? ownerName : "";
        this.blockId = blockId != null ? blockId : "";
        this.colorRgb = colorRgb & 0xFFFFFF;
        this.name = name != null ? name : "";
        this.maxDistance = FlagWaypointPresets.normalizeDistance(maxDistance);
        this.inviteOpen = inviteOpen;
        this.currentDim = currentDim != null ? currentDim : storageDim;
        this.worldX = worldX;
        this.worldY = worldY;
        this.worldZ = worldZ;
    }

    public UUID getId() {
        return id;
    }

    public ResourceKey<Level> getStorageDim() {
        return storageDim;
    }

    public void setStorageDim(ResourceKey<Level> storageDim) {
        if (storageDim != null) {
            this.storageDim = storageDim;
        }
    }

    public BlockPos getUpperPos() {
        return upperPos;
    }

    @Nullable
    public UUID getShipId() {
        return shipId;
    }

    public void setShipId(@Nullable UUID shipId) {
        this.shipId = shipId;
    }

    @Nullable
    public UUID getOwnerId() {
        return ownerId;
    }

    public void setOwnerId(@Nullable UUID ownerId) {
        this.ownerId = ownerId;
    }

    public String getOwnerName() {
        return ownerName;
    }

    public void setOwnerName(String ownerName) {
        this.ownerName = ownerName != null ? ownerName : "";
    }

    public String getBlockId() {
        return blockId;
    }

    public void setBlockId(String blockId) {
        this.blockId = blockId != null ? blockId : "";
    }

    public int getColorRgb() {
        return colorRgb;
    }

    public void setColorRgb(int colorRgb) {
        this.colorRgb = colorRgb & 0xFFFFFF;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name != null ? name : "";
    }

    public int getMaxDistance() {
        return maxDistance;
    }

    public void setMaxDistance(int maxDistance) {
        this.maxDistance = FlagWaypointPresets.normalizeDistance(maxDistance);
    }

    public boolean isEnabled() {
        return FlagWaypointPresets.isEnabled(maxDistance);
    }

    public Set<ResourceLocation> getVisibleDimensions() {
        return visibleDimensions;
    }

    public void setVisibleDimensions(@Nullable Collection<ResourceLocation> dims) {
        visibleDimensions.clear();
        if (dims != null) {
            visibleDimensions.addAll(dims);
        }
    }

    public boolean isInviteOpen() {
        return inviteOpen;
    }

    public void setInviteOpen(boolean inviteOpen) {
        this.inviteOpen = inviteOpen;
    }

    public Set<UUID> getViewers() {
        return viewers;
    }

    public ResourceKey<Level> getCurrentDim() {
        return currentDim;
    }

    public double getWorldX() {
        return worldX;
    }

    public double getWorldY() {
        return worldY;
    }

    public double getWorldZ() {
        return worldZ;
    }

    public void updateWorldPosition(ResourceKey<Level> dim, double x, double y, double z) {
        this.currentDim = dim != null ? dim : this.storageDim;
        this.worldX = x;
        this.worldY = y;
        this.worldZ = z;
    }

    public boolean isVisibleTo(UUID playerId) {
        if (!isEnabled() || playerId == null) return false;
        if (ownerId != null && ownerId.equals(playerId)) return true;
        return viewers.contains(playerId);
    }

    public FlagWaypointView toView(UUID viewerId) {
        boolean owned = ownerId == null || ownerId.equals(viewerId);
        return new FlagWaypointView(
                id,
                upperPos,
                shipId,
                currentDim,
                worldX,
                worldY,
                worldZ,
                name,
                maxDistance,
                colorRgb,
                ownerName,
                owned,
                List.copyOf(visibleDimensions)
        );
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("Id", id);
        tag.putString("StorageDim", storageDim.location().toString());
        tag.putInt("X", upperPos.getX());
        tag.putInt("Y", upperPos.getY());
        tag.putInt("Z", upperPos.getZ());
        if (shipId != null) {
            tag.putUUID("ShipId", shipId);
        }
        if (ownerId != null) {
            tag.putUUID("OwnerId", ownerId);
        }
        tag.putString("OwnerName", ownerName);
        tag.putString("BlockId", blockId);
        tag.putInt("Color", colorRgb);
        tag.putString("Name", name);
        tag.putInt("MaxDistance", maxDistance);
        tag.putBoolean("InviteOpen", inviteOpen);
        tag.putString("CurrentDim", currentDim.location().toString());
        tag.putDouble("WorldX", worldX);
        tag.putDouble("WorldY", worldY);
        tag.putDouble("WorldZ", worldZ);

        ListTag viewerList = new ListTag();
        for (UUID viewer : viewers) {
            viewerList.add(StringTag.valueOf(viewer.toString()));
        }
        tag.put("Viewers", viewerList);

        ListTag dimList = new ListTag();
        for (ResourceLocation dim : visibleDimensions) {
            dimList.add(StringTag.valueOf(dim.toString()));
        }
        tag.put("VisibleDims", dimList);
        return tag;
    }

    @Nullable
    public static FlagWaypointEntry load(CompoundTag tag) {
        if (!tag.hasUUID("Id") || !tag.contains("StorageDim", Tag.TAG_STRING)) {
            return null;
        }
        ResourceLocation storageLoc = ResourceLocation.tryParse(tag.getString("StorageDim"));
        if (storageLoc == null) return null;

        ResourceKey<Level> storageDim = ResourceKey.create(Registries.DIMENSION, storageLoc);
        BlockPos pos = new BlockPos(tag.getInt("X"), tag.getInt("Y"), tag.getInt("Z"));
        UUID id = tag.getUUID("Id");
        UUID shipId = tag.hasUUID("ShipId") ? tag.getUUID("ShipId") : null;
        UUID ownerId = tag.hasUUID("OwnerId") ? tag.getUUID("OwnerId") : null;
        String ownerName = tag.getString("OwnerName");
        String blockId = tag.getString("BlockId");
        int color = tag.contains("Color", Tag.TAG_INT) ? tag.getInt("Color") : 0xFFFFFF;
        String name = tag.getString("Name");
        int maxDist = tag.getInt("MaxDistance");
        boolean inviteOpen = tag.getBoolean("InviteOpen");

        ResourceKey<Level> currentDim = storageDim;
        if (tag.contains("CurrentDim", Tag.TAG_STRING)) {
            ResourceLocation curLoc = ResourceLocation.tryParse(tag.getString("CurrentDim"));
            if (curLoc != null) {
                currentDim = ResourceKey.create(Registries.DIMENSION, curLoc);
            }
        }
        double wx = tag.getDouble("WorldX");
        double wy = tag.getDouble("WorldY");
        double wz = tag.getDouble("WorldZ");

        FlagWaypointEntry entry = new FlagWaypointEntry(
                id, storageDim, pos, shipId, ownerId, ownerName, blockId, color, name, maxDist, inviteOpen,
                currentDim, wx, wy, wz
        );
        ListTag viewerList = tag.getList("Viewers", Tag.TAG_STRING);
        for (int i = 0; i < viewerList.size(); i++) {
            try {
                entry.viewers.add(UUID.fromString(viewerList.getString(i)));
            } catch (IllegalArgumentException ignored) {
            }
        }
        ListTag dimList = tag.getList("VisibleDims", Tag.TAG_STRING);
        for (int i = 0; i < dimList.size(); i++) {
            ResourceLocation loc = ResourceLocation.tryParse(dimList.getString(i));
            if (loc != null) {
                entry.visibleDimensions.add(loc);
            }
        }
        return entry;
    }
}
