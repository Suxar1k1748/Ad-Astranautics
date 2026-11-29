package com.ad_astranautics.core.orbit;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;

public class OrbitSavedData extends SavedData {

    public static OrbitSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(OrbitSavedData::new, OrbitSavedData::load, DataFixTypes.LEVEL),
                "ad_astranautics_orbit"
        );
    }

    public OrbitSavedData() {
    }

    public static OrbitSavedData load(CompoundTag tag, HolderLookup.Provider provider) {
        OrbitSavedData data = new OrbitSavedData();
        OrbitManager.setVirtualTime(tag.getDouble("OrbitTime"));
        if (tag.contains("OrbitSpeed")) {
            double speed = tag.getDouble("OrbitSpeed");
            if (Double.isFinite(speed) && speed >= 0.0 && speed <= 10000.0) {
                OrbitManager.setSpeedMultiplier(speed);
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        tag.putDouble("OrbitTime", OrbitManager.getVirtualTime());
        tag.putDouble("OrbitSpeed", OrbitManager.getSpeedMultiplier());
        return tag;
    }
}
