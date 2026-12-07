package com.ad_astranautics.core.sable.plot;

import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

import java.util.BitSet;

// общая карта занятых слотов плотов для всех измерений
public final class SharedPlotOccupancy {

    private static final BitSet GLOBAL_OCCUPANCY = new BitSet(PlotGridConstants.TOTAL_PLOT_SLOTS);

    private SharedPlotOccupancy() {}

    public static synchronized boolean isOccupied(int index) {
        return index >= 0 && GLOBAL_OCCUPANCY.get(index);
    }

    public static synchronized boolean isSlotOccupied(SubLevelContainer container, int localX, int localZ) {
        if (container == null || localX < 0 || localZ < 0) return false;
        int side = 1 << container.getLogSideLength();
        if (localX >= side || localZ >= side) return false;
        return isOccupied(container.getIndex(localX, localZ));
    }

    public static synchronized void markOccupied(@Nullable MinecraftServer server, int index) {
        if (index < 0) return;
        if (!GLOBAL_OCCUPANCY.get(index)) {
            GLOBAL_OCCUPANCY.set(index);
            markDirty(server);
        }
    }

    public static synchronized void clearOccupied(@Nullable MinecraftServer server, int index) {
        if (index < 0) return;
        if (GLOBAL_OCCUPANCY.get(index)) {
            GLOBAL_OCCUPANCY.clear(index);
            markDirty(server);
        }
    }

    public static synchronized void mergeFrom(BitSet source) {
        if (source == null) return;
        GLOBAL_OCCUPANCY.or(source);
    }

    public static synchronized void loadFromLongArray(long[] raw) {
        GLOBAL_OCCUPANCY.clear();
        if (raw != null && raw.length > 0) {
            GLOBAL_OCCUPANCY.or(BitSet.valueOf(raw));
        }
    }

    public static synchronized long[] toLongArray() {
        return GLOBAL_OCCUPANCY.toLongArray();
    }

    public static synchronized void syncAllLevels(MinecraftServer server) {
        if (server == null) return;
        SharedPlotOccupancySavedData.get(server);
        for (ServerLevel level : server.getAllLevels()) {
            ServerSubLevelContainer container = ServerSubLevelContainer.getContainer(level);
            if (container == null) continue;
            mergeFrom(container.getOccupancy());
            for (ServerSubLevel ssl : container.getAllSubLevels()) {
                if (ssl != null && !ssl.isRemoved() && ssl.getPlot() != null && ssl.getPlot().plotPos != null) {
                    int lx = ssl.getPlot().plotPos.x - container.getOrigin().x;
                    int lz = ssl.getPlot().plotPos.z - container.getOrigin().y;
                    int side = 1 << container.getLogSideLength();
                    if (lx >= 0 && lx < side && lz >= 0 && lz < side) {
                        GLOBAL_OCCUPANCY.set(container.getIndex(lx, lz));
                    }
                }
            }
        }
        markDirty(server);
    }

    public static synchronized void cleanUp() {
        GLOBAL_OCCUPANCY.clear();
    }

    private static void markDirty(@Nullable MinecraftServer server) {
        if (server != null && server.overworld() != null) {
            SharedPlotOccupancySavedData.get(server).setDirty();
        }
    }
}
