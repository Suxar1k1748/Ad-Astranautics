package com.ad_astranautics.core.flag;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public final class FlagWaypointSavedData extends SavedData {

    private static final String DATA_NAME = "ad_astranautics_flag_waypoints";

    public record FlagKey(ResourceKey<Level> storageDim, BlockPos upperPos) {}

    private final Map<UUID, FlagWaypointEntry> byId = new LinkedHashMap<>();
    private final Map<FlagKey, UUID> byPos = new HashMap<>();

    public static FlagWaypointSavedData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(
                new Factory<>(FlagWaypointSavedData::new, FlagWaypointSavedData::load, null),
                DATA_NAME
        );
    }

    public FlagWaypointSavedData() {}

    private static FlagWaypointSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        FlagWaypointSavedData data = new FlagWaypointSavedData();
        ListTag list = tag.getList("Waypoints", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            FlagWaypointEntry entry = FlagWaypointEntry.load(list.getCompound(i));
            if (entry != null) {
                data.putInternal(entry);
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (FlagWaypointEntry entry : byId.values()) {
            list.add(entry.save());
        }
        tag.put("Waypoints", list);
        return tag;
    }

    private void putInternal(FlagWaypointEntry entry) {
        byId.put(entry.getId(), entry);
        byPos.put(new FlagKey(entry.getStorageDim(), entry.getUpperPos()), entry.getId());
    }

    public Collection<FlagWaypointEntry> allEntries() {
        return byId.values();
    }

    @Nullable
    public FlagWaypointEntry getById(UUID id) {
        return id != null ? byId.get(id) : null;
    }

    @Nullable
    public FlagWaypointEntry getByPos(ResourceKey<Level> storageDim, BlockPos upperPos) {
        UUID id = byPos.get(new FlagKey(storageDim, upperPos.immutable()));
        return id != null ? byId.get(id) : null;
    }

    @Nullable
    public FlagWaypointEntry getByShipAndPos(@Nullable UUID shipId, BlockPos upperPos) {
        if (shipId == null) return null;
        BlockPos immutable = upperPos.immutable();
        for (FlagWaypointEntry entry : byId.values()) {
            if (shipId.equals(entry.getShipId()) && immutable.equals(entry.getUpperPos())) {
                return entry;
            }
        }
        return null;
    }

    public void updateStorageDim(FlagWaypointEntry entry, ResourceKey<Level> newStorageDim) {
        if (entry == null || newStorageDim == null || newStorageDim.equals(entry.getStorageDim())) {
            return;
        }
        byPos.remove(new FlagKey(entry.getStorageDim(), entry.getUpperPos()));
        entry.setStorageDim(newStorageDim);
        byPos.put(new FlagKey(newStorageDim, entry.getUpperPos()), entry.getId());
        setDirty();
    }

    public void put(FlagWaypointEntry entry) {
        putInternal(entry);
        setDirty();
    }

    @Nullable
    public FlagWaypointEntry removeByPos(ResourceKey<Level> storageDim, BlockPos upperPos) {
        UUID id = byPos.remove(new FlagKey(storageDim, upperPos.immutable()));
        if (id == null) return null;
        FlagWaypointEntry removed = byId.remove(id);
        setDirty();
        return removed;
    }

    @Nullable
    public FlagWaypointEntry removeById(UUID id) {
        FlagWaypointEntry removed = byId.remove(id);
        if (removed != null) {
            byPos.remove(new FlagKey(removed.getStorageDim(), removed.getUpperPos()));
            setDirty();
        }
        return removed;
    }
}
