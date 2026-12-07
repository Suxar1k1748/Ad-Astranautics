package com.ad_astranautics.core.mixin.sable;

import com.ad_astranautics.core.sable.bridge.HeatMapManagerExtension;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.HeatDataChunkSection;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot;
import dev.ryanhcode.sable.sublevel.plot.heat.HeatMapPropagationState;
import dev.ryanhcode.sable.sublevel.plot.heat.SubLevelHeatMapManager;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.ObjectList;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import java.util.ArrayDeque;

@Mixin(value = SubLevelHeatMapManager.class, remap = false)
public abstract class SubLevelHeatMapManagerMixin implements HeatMapManagerExtension {

    @Shadow @Final private ServerSubLevel subLevel;
    @Shadow @Final private Long2IntOpenHashMap subLevelSplits;
    @Shadow @Final private ObjectList<BlockPos> floodfill;
    @Shadow @Final private ObjectList<BlockPos> removed;
    @Shadow @Final private ObjectList<BlockPos> newStarts;
    @Shadow @Final private IntArrayList splitIndexMap;
    @Shadow private HeatMapPropagationState state;
    @Shadow private boolean initialized;
    @Shadow private boolean splitComplete;
    @Shadow private int solidCount;

    @Shadow private void heatMapSet(BlockPos pos, short heat) {}

    // используем те же 18 направлений связности, что и сам Sable (6 граней + 12 ребер),
    // иначе диагональные части структур (напр. space_station) получают лишние корни heat=1 и ломают расцепление
    private static final int[][] CONNECTIVITY_OFFSETS = {
            {1, 0, 0}, {-1, 0, 0},
            {0, 1, 0}, {0, -1, 0},
            {0, 0, 1}, {0, 0, -1},
            {1, 1, 0}, {-1, -1, 0}, {1, -1, 0}, {-1, 1, 0},
            {1, 0, 1}, {-1, 0, -1}, {1, 0, -1}, {-1, 0, 1},
            {0, 1, 1}, {0, -1, -1}, {0, -1, 1}, {0, 1, -1}
    };

    // сразу размечаем тепловую карту 18-связных компонент, чтобы Sable корректно расцеплял куски при сломе блоков
    @Override
    public void ad_astranautics$finalizeStructureComponents() {
        this.floodfill.clear();
        this.removed.clear();
        this.newStarts.clear();
        this.subLevelSplits.clear();
        this.splitIndexMap.clear();
        this.splitIndexMap.add(0);

        ServerLevelPlot plot = this.subLevel.getPlot();
        LongOpenHashSet unvisited = new LongOpenHashSet();
        if (plot != null) {
            for (PlotChunkHolder holder : plot.getLoadedChunks()) {
                LevelChunk chunk = holder.getChunk();
                if (chunk == null) {
                    continue;
                }
                ChunkPos cp = chunk.getPos();
                int minX = cp.getMinBlockX();
                int minZ = cp.getMinBlockZ();
                LevelChunkSection[] sections = chunk.getSections();
                for (int i = 0; i < sections.length; i++) {
                    LevelChunkSection section = sections[i];
                    if (section == null || section.hasOnlyAir()) {
                        continue;
                    }
                    int baseY = chunk.getSectionYFromSectionIndex(i) << 4;
                    for (int lx = 0; lx < 16; lx++) {
                        for (int ly = 0; ly < 16; ly++) {
                            for (int lz = 0; lz < 16; lz++) {
                                if (!section.getBlockState(lx, ly, lz).isAir()) {
                                    unvisited.add(BlockPos.asLong(minX + lx, baseY + ly, minZ + lz));
                                }
                            }
                        }
                    }
                }
            }
        }

        int total = unvisited.size();
        // каждой 18-связной группе даем один корень heat = 1
        ArrayDeque<long[]> queue = new ArrayDeque<>();
        BlockPos.MutableBlockPos mpos = new BlockPos.MutableBlockPos();
        while (!unvisited.isEmpty()) {
            long start = unvisited.iterator().nextLong();
            unvisited.remove(start);
            queue.add(new long[]{start, 1L});
            while (!queue.isEmpty()) {
                long[] entry = queue.poll();
                long packed = entry[0];
                int heat = (int) entry[1];
                int x = BlockPos.getX(packed);
                int y = BlockPos.getY(packed);
                int z = BlockPos.getZ(packed);
                mpos.set(x, y, z);
                this.heatMapSet(mpos, (short) Math.min(Short.MAX_VALUE, heat));

                for (int[] off : CONNECTIVITY_OFFSETS) {
                    long nb = BlockPos.asLong(x + off[0], y + off[1], z + off[2]);
                    if (unvisited.remove(nb)) {
                        queue.add(new long[]{nb, Math.min(Short.MAX_VALUE, heat + 1)});
                    }
                }
            }
        }

        this.solidCount = total;
        this.initialized = total > 0;
        this.splitComplete = true;
        this.state = HeatMapPropagationState.CLEARING;
    }

    @Override
    public HeatMapSnapshot ad_astranautics$exportSnapshot() {
        if (!this.initialized || this.solidCount <= 0) {
            return null;
        }
        return new HeatMapSnapshot(
                this.subLevelSplits,
                this.floodfill,
                this.removed,
                this.newStarts,
                this.splitIndexMap,
                this.state,
                this.initialized,
                this.splitComplete,
                this.solidCount
        );
    }

    // При перелёте между измерениями копируем готовые heat-секции без повторного полного BFS по всем вокселям
    @Override
    public boolean ad_astranautics$copyFrom(ServerSubLevel sourceSub) {
        if (sourceSub == null || !(sourceSub.getHeatMapManager() instanceof HeatMapManagerExtension srcExt)) {
            return false;
        }
        HeatMapSnapshot src = srcExt.ad_astranautics$exportSnapshot();
        if (src == null) {
            return false;
        }

        ServerLevelPlot srcPlot = sourceSub.getPlot();
        ServerLevelPlot destPlot = this.subLevel.getPlot();
        if (srcPlot == null || destPlot == null) {
            return false;
        }

        this.floodfill.clear();
        this.floodfill.addAll(src.floodfill());
        this.removed.clear();
        this.removed.addAll(src.removed());
        this.newStarts.clear();
        this.newStarts.addAll(src.newStarts());
        this.subLevelSplits.clear();
        this.subLevelSplits.putAll(src.subLevelSplits());
        this.splitIndexMap.clear();
        this.splitIndexMap.addAll(src.splitIndexMap());
        this.state = src.state();
        this.initialized = src.initialized();
        this.splitComplete = src.splitComplete();
        this.solidCount = src.solidCount();

        for (PlotChunkHolder srcHolder : srcPlot.getLoadedChunks()) {
            if (srcHolder == null || srcHolder.getChunk() == null) continue;
            LevelChunk srcChunk = srcHolder.getChunk();
            PlotChunkHolder destHolder = destPlot.getChunkHolder(destPlot.toLocal(srcChunk.getPos()));
            if (destHolder == null || destHolder.getChunk() == null) continue;
            LevelChunk destChunk = destHolder.getChunk();
            int minSec = Math.max(srcChunk.getMinSection(), destChunk.getMinSection());
            int maxSec = Math.min(srcChunk.getMaxSection(), destChunk.getMaxSection());
            for (int secY = minSec; secY < maxSec; secY++) {
                HeatDataChunkSection heatSec = srcHolder.getHeatSection(secY);
                if (heatSec != null) {
                    destHolder.setHeatSection(secY, heatSec);
                }
            }
        }
        return true;
    }
}
