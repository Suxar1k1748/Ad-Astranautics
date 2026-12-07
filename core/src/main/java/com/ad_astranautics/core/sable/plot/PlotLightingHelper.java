package com.ad_astranautics.core.sable.plot;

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
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.lighting.LevelLightEngine;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public final class PlotLightingHelper {

    private static final int MAX_LIGHT_UPDATE_STEPS = 100_000;
    private static final int MAX_COPY_COMMIT_STEPS = 4096;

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

    public static void copyChunkLight(
            @Nullable LevelLightEngine srcLight,
            @Nullable LevelLightEngine destLight,
            LevelChunk destChunk,
            boolean copySkyLight
    ) {
        if (destLight == null || destChunk == null) {
            return;
        }
        ChunkPos cp = destChunk.getPos();
        LevelChunkSection[] sections = destChunk.getSections();
        var srcBlockListener = srcLight != null ? srcLight.getLayerListener(LightLayer.BLOCK) : null;
        var srcSkyListener = (srcLight != null && copySkyLight) ? srcLight.getLayerListener(LightLayer.SKY) : null;

        for (int i = 0; i < sections.length; i++) {
            LevelChunkSection section = sections[i];
            int sectionY = destChunk.getSectionYFromSectionIndex(i);
            SectionPos sp = SectionPos.of(cp, sectionY);
            boolean empty = section == null || section.hasOnlyAir();
            destLight.updateSectionStatus(sp, empty);

            if (srcBlockListener != null) {
                DataLayer blockData = srcBlockListener.getDataLayerData(sp);
                if (blockData != null && !blockData.isEmpty()) {
                    destLight.queueSectionData(LightLayer.BLOCK, sp, blockData.copy());
                }
            }
            if (srcSkyListener != null) {
                DataLayer skyData = srcSkyListener.getDataLayerData(sp);
                if (skyData != null && !skyData.isEmpty()) {
                    destLight.queueSectionData(LightLayer.SKY, sp, skyData.copy());
                }
            }
        }
        destLight.setLightEnabled(cp, true);
        destLight.retainData(cp, false);
        destChunk.setLightCorrect(true);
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
        drainLightUpdates(plot, MAX_LIGHT_UPDATE_STEPS);
    }

    public static void drainLightUpdates(@Nullable ServerLevelPlot plot, int maxSteps) {
        if (plot == null) {
            return;
        }
        LevelLightEngine lightEngine = plot.getLightEngine();
        if (lightEngine == null) {
            return;
        }
        int steps = 0;
        while (lightEngine.hasLightWork() && steps++ < maxSteps) {
            lightEngine.runLightUpdates();
        }
    }

    public static void commitCopiedLight(@Nullable ServerLevelPlot plot) {
        drainLightUpdates(plot, MAX_COPY_COMMIT_STEPS);
    }

    public static void registerHoldersInChunkMap(@Nullable ServerLevel level, @Nullable ServerLevelPlot plot) {
        if (level == null || plot == null) {
            return;
        }
        ChunkMapAccessor chunkMap = (ChunkMapAccessor) level.getChunkSource().chunkMap;
        Long2ObjectLinkedOpenHashMap<ChunkHolder> updating = chunkMap.ad_astranautics$getUpdatingChunkMap();
        Long2ObjectLinkedOpenHashMap<ChunkHolder> visible = chunkMap.ad_astranautics$getVisibleChunkMap();
        boolean needsPromote = false;
        for (PlotChunkHolder holder : plot.getLoadedChunks()) {
            if (holder == null) {
                continue;
            }
            long key = holder.getPos().toLong();
            if (updating.get(key) != holder) {
                updating.put(key, holder);
                needsPromote = true;
            } else if (visible.get(key) != holder) {
                needsPromote = true;
            }
            if (holder.getChunk() != null && holder.getFullStatus().isOrAfter(FullChunkStatus.ENTITY_TICKING)) {
                holder.getChunk().setFullStatus(holder::getFullStatus);
            }
            ensureChunkEntityTicking(level, holder.getPos());
        }
        if (needsPromote) {
            chunkMap.ad_astranautics$setModified(true);
            chunkMap.ad_astranautics$promoteChunkMap();
        }
        for (PlotChunkHolder holder : plot.getLoadedChunks()) {
            if (holder != null) {
                chunkMap.ad_astranautics$onFullChunkStatusChange(holder.getPos(), FullChunkStatus.ENTITY_TICKING);
            }
        }
    }

    public static void ensureChunkEntityTicking(@Nullable ServerLevel level, @Nullable ChunkPos chunkPos) {
        if (level == null || chunkPos == null) {
            return;
        }
        var entityManager = ((ServerLevelEntityManagerAccessor) level).ad_astranautics$getEntityManager();
        if (entityManager != null) {
            entityManager.updateChunkStatus(chunkPos, FullChunkStatus.ENTITY_TICKING);
        }
    }
}
