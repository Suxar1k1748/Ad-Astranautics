package com.ad_astranautics.core.sable.bridge;

import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.heat.HeatMapPropagationState;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectList;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

// мост в SubLevelHeatMapManager для склейки многокомпонентных станций в один неразрывный корабль
public interface HeatMapManagerExtension {

    record HeatMapSnapshot(
            Long2IntOpenHashMap subLevelSplits,
            ObjectList<BlockPos> floodfill,
            ObjectList<BlockPos> removed,
            ObjectList<BlockPos> newStarts,
            IntArrayList splitIndexMap,
            HeatMapPropagationState state,
            boolean initialized,
            boolean splitComplete,
            int solidCount
    ) {}

    void ad_astranautics$finalizeStructureComponents();

    @Nullable
    HeatMapSnapshot ad_astranautics$exportSnapshot();

    boolean ad_astranautics$copyFrom(ServerSubLevel sourceSub);
}
