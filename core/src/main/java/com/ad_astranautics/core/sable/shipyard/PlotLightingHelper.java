package com.ad_astranautics.core.sable.shipyard;

import com.ad_astranautics.core.mixin.world.ChunkMapAccessor;
import com.ad_astranautics.core.mixin.world.ServerLevelEntityManagerAccessor;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.lighting.LevelLightEngine;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public final class PlotLightingHelper {

    private static final int MAX_LIGHT_UPDATE_STEPS = 100_000;

    private PlotLightingHelper() {
    }

    public static void initializeChunkLight(LevelLightEngine lightEngine, LevelChunk chunk) {
        if (lightEngine == null || chunk == null) {
            return;
        }
        ChunkPos cp = chunk.getPos();
        LevelChunkSection[] sections = chunk.getSections();
        for (int i = 0; i < sections.length; i++) {
            LevelChunkSection section = sections[i];
            int sectionY = chunk.getSectionYFromSectionIndex(i);
            boolean empty = section == null || section.hasOnlyAir();
            lightEngine.updateSectionStatus(SectionPos.of(cp, sectionY), empty);
        }
        lightEngine.setLightEnabled(cp, true);
        lightEngine.retainData(cp, false);
    }

    public static void relightPlot(@Nullable ServerLevelPlot plot) {
        if (plot == null) {
            return;
        }
        LevelLightEngine lightEngine = plot.getLightEngine();
        if (lightEngine == null) {
            return;
        }
        List<LevelChunk> chunks = new ArrayList<>();
        for (PlotChunkHolder holder : plot.getLoadedChunks()) {
            if (holder != null && holder.getChunk() != null) {
                chunks.add(holder.getChunk());
            }
        }
        if (chunks.isEmpty()) {
            return;
        }

        for (LevelChunk chunk : chunks) {
            chunk.setLightCorrect(false);
            chunk.initializeLightSources();
            initializeChunkLight(lightEngine, chunk);
        }
        for (LevelChunk chunk : chunks) {
            lightEngine.propagateLightSources(chunk.getPos());
            chunk.setLightCorrect(true);
        }
        drainLightUpdates(plot);
    }

    public static void drainLightUpdates(@Nullable ServerLevelPlot plot) {
        if (plot == null) {
            return;
        }
        LevelLightEngine lightEngine = plot.getLightEngine();
        if (lightEngine == null) {
            return;
        }
        int steps = 0;
        while (lightEngine.hasLightWork() && steps++ < MAX_LIGHT_UPDATE_STEPS) {
            lightEngine.runLightUpdates();
        }
    }

    // зеркалим держатели плота в updatingChunkMap, чтобы изменения блоков и света сами уходили клиентам
    public static void registerHoldersInChunkMap(@Nullable ServerLevel level, @Nullable ServerLevelPlot plot) {
        if (level == null || plot == null) {
            return;
        }
        ChunkMapAccessor chunkMap = (ChunkMapAccessor) level.getChunkSource().chunkMap;
        Long2ObjectLinkedOpenHashMap<ChunkHolder> updating = chunkMap.ad_astranautics$getUpdatingChunkMap();
        boolean added = false;
        for (PlotChunkHolder holder : plot.getLoadedChunks()) {
            if (holder == null) {
                continue;
            }
            long key = holder.getPos().toLong();
            if (updating.get(key) != holder) {
                updating.put(key, holder);
                added = true;
            }
            ensureChunkEntityTicking(level, holder.getPos());
        }
        if (added) {
            chunkMap.ad_astranautics$setModified(true);
            chunkMap.ad_astranautics$promoteChunkMap();
        }
    }

    // ставим ENTITY_TICKING в игровом мире, иначе рамки и картины на корабле не тикают и не синкаются
    public static void ensureChunkEntityTicking(@Nullable ServerLevel level, @Nullable ChunkPos chunkPos) {
        if (level == null || chunkPos == null || ShipyardManager.isShipyardLevel(level)) {
            return;
        }
        var entityManager = ((ServerLevelEntityManagerAccessor) level).ad_astranautics$getEntityManager();
        if (entityManager != null) {
            entityManager.updateChunkStatus(chunkPos, FullChunkStatus.ENTITY_TICKING);
        }
    }
}
