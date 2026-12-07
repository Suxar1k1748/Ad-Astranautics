package com.ad_astranautics.core.sable.plot;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;

public class SharedPlotOccupancySavedData extends SavedData {

    private static final String DATA_NAME = "ad_astranautics_shared_plot_occupancy";
    private static final String KEY_OCCUPANCY = "occupancy";

    public SharedPlotOccupancySavedData() {}

    public static SharedPlotOccupancySavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(
                        SharedPlotOccupancySavedData::new,
                        SharedPlotOccupancySavedData::load,
                        DataFixTypes.LEVEL
                ),
                DATA_NAME
        );
    }

    public static SharedPlotOccupancySavedData load(CompoundTag tag, HolderLookup.Provider provider) {
        SharedPlotOccupancySavedData data = new SharedPlotOccupancySavedData();
        if (tag.contains(KEY_OCCUPANCY)) {
            SharedPlotOccupancy.loadFromLongArray(tag.getLongArray(KEY_OCCUPANCY));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        tag.putLongArray(KEY_OCCUPANCY, SharedPlotOccupancy.toLongArray());
        return tag;
    }
}
