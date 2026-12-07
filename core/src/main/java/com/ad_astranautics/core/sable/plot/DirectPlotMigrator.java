package com.ad_astranautics.core.sable.plot;

import com.ad_astranautics.core.mixin.create.SmartBlockEntityAccessor;
import com.ad_astranautics.core.mixin.sable.LevelPlotAccessor;
import com.ad_astranautics.core.mixin.sable.ServerSubLevelAccessor;
import com.ad_astranautics.core.mixin.sable.SubLevelTrackingSystemAccessor;
import com.ad_astranautics.core.sable.bridge.HeatMapManagerExtension;
import com.ad_astranautics.core.util.SafeLog;
import com.ad_astranautics.core.util.ShipPoseUtil;
import com.ad_astranautics.core.mixin.world.LevelChunkAccessor;
import com.simibubi.create.content.kinetics.RotationPropagator;
import com.simibubi.create.content.kinetics.base.GeneratingKineticBlockEntity;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import dev.ryanhcode.sable.api.block.BlockSubLevelLiftProvider;
import dev.ryanhcode.sable.api.physics.mass.MassTracker;
import dev.ryanhcode.sable.api.physics.mass.MergedMassTracker;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.blending.BlendingData;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.ticks.LevelChunkTicks;
import net.minecraft.world.ticks.ScheduledTick;

import org.slf4j.Logger;
import com.mojang.logging.LogUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class DirectPlotMigrator {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<UUID> MIGRATING_REMOVALS = ConcurrentHashMap.newKeySet();

    private record SectionCopyResult(LevelChunkSection[] sections, boolean clippedSections) {}

    private DirectPlotMigrator() {}

    public static boolean isMigratingRemoval(ServerSubLevel ssl) {
        return ssl != null && MIGRATING_REMOVALS.contains(ssl.getUniqueId());
    }

    public static ServerSubLevel migrateSubLevel(
            ServerSubLevel srcSub,
            ServerSubLevelContainer sourceContainer,
            ServerSubLevelContainer destinationContainer,
            Pose3d newPose
    ) {
        ServerLevel sourceLevel = sourceContainer.getLevel();
        ServerLevel destLevel = destinationContainer.getLevel();
        ServerLevelPlot srcPlot = srcSub.getPlot();
        ChunkPos plotPos = srcPlot.plotPos;

        if (sourceContainer.getHoldingChunkMap() != null) {
            sourceContainer.getHoldingChunkMap().queueDeletion(srcSub);
        }
        if (destinationContainer.getHoldingChunkMap() != null) {
            destinationContainer.getHoldingChunkMap().queueDeletion(srcSub);
        }

        int destLocalX = plotPos.x - destinationContainer.getOrigin().x;
        int destLocalZ = plotPos.z - destinationContainer.getOrigin().y;

        // вычищаем зависшую запись в целевом слоте если она осталась
        if (destinationContainer.getSubLevel(destLocalX, destLocalZ) != null) {
            destinationContainer.removeSubLevel(destLocalX, destLocalZ, SubLevelRemovalReason.UNLOADED);
        }

        UUID shipId = srcSub.getUniqueId();
        String shipName = srcSub.getName();
        CompoundTag userDataCopy = srcSub.getUserDataTag() != null ? srcSub.getUserDataTag().copy() : null;
        ResourceKey<Biome> plotBiome = ((LevelPlotAccessor) srcPlot).ad_astranautics$getBiome();

        List<PlotChunkHolder> srcHolders = new ArrayList<>(srcPlot.getLoadedChunks());

        // защищаем слот от освобождения в SharedPlotOccupancy на время переноса
        MIGRATING_REMOVALS.add(shipId);
        ServerSubLevel destSub;
        try {
            destSub = (ServerSubLevel) destinationContainer.allocateSubLevel(shipId, destLocalX, destLocalZ, newPose);
            destSub.setName(shipName);
            if (userDataCopy != null) {
                destSub.setUserDataTag(userDataCopy);
            }
            destSub.logicalPose().set((Pose3dc) newPose);
            ShipPoseUtil.ensureRotationPoint(destSub);
            destSub.updateLastPose();
            if (destSub.lastPose() instanceof Pose3d p3d) {
                p3d.set((Pose3dc) destSub.logicalPose());
            }
            destSub.lastNetworkedPose().set((Pose3dc) destSub.logicalPose());
            destSub.setLastNetworkedStopped(false);

            ServerLevelPlot destPlot = destSub.getPlot();
            ((LevelPlotAccessor) destPlot).ad_astranautics$setBiome(plotBiome);

            Registry<Biome> biomeRegistry = destLevel.registryAccess().registryOrThrow(Registries.BIOME);
            Holder<Biome> plotBiomeHolder = biomeRegistry.getHolderOrThrow(plotBiome);

            var srcLight = srcPlot.getLightEngine();
            var destLight = destPlot.getLightEngine();
            boolean copySkyLight = sourceLevel.dimensionType().hasSkyLight() && destLevel.dimensionType().hasSkyLight();
            long srcGameTime = sourceLevel.getGameTime();
            long destGameTime = destLevel.getGameTime();

            boolean anyClippedSections = false;
            List<BlockEntity> allMovedBlockEntities = new ArrayList<>();
            List<KineticBlockEntity> movedKinetics = new ArrayList<>();
            for (PlotChunkHolder srcHolder : srcHolders) {
                LevelChunk srcChunk = srcHolder != null ? srcHolder.getChunk() : null;
                if (srcChunk == null) continue;

                ChunkPos cp = srcChunk.getPos();
                SectionCopyResult copyResult = copySectionsWithoutNbt(srcChunk, destLevel, biomeRegistry, plotBiomeHolder);
                if (copyResult.clippedSections()) {
                    anyClippedSections = true;
                }
                LevelChunkSection[] destSections = copyResult.sections();

                LevelChunkTicks<Block> destBlockTicks = copyBlockTicks(srcChunk, srcGameTime, destGameTime);
                LevelChunkTicks<Fluid> destFluidTicks = copyFluidTicks(srcChunk, srcGameTime, destGameTime);

                LevelChunk destChunk = new LevelChunk(
                        destLevel,
                        cp,
                        UpgradeData.EMPTY,
                        destBlockTicks,
                        destFluidTicks,
                        srcChunk.getInhabitedTime(),
                        destSections,
                        null,
                        (BlendingData) null
                );
                Heightmap.primeHeightmaps(destChunk, ChunkStatus.FULL.heightmapsAfter());
                destChunk.setLoaded(true);
                // чанк обязан быть ENTITY_TICKING до регистрации BE, иначе тикеры пропустятся
                destChunk.setFullStatus(() -> FullChunkStatus.ENTITY_TICKING);

                List<BlockEntity> movedBlockEntities = detachLiveBlockEntities(srcChunk, sourceLevel);

                ((LevelPlotAccessor) destPlot).ad_astranautics$newChunk(cp, destChunk, false);

                attachLiveBlockEntities(destLevel, destChunk, destPlot, movedBlockEntities, movedKinetics, allMovedBlockEntities);
                registerLiftProviders(destPlot, destChunk);
                PlotLightingHelper.copyChunkLight(srcLight, destLight, destChunk, copySkyLight);
            }

            if (sourceLevel.dimensionType().hasSkyLight() != destLevel.dimensionType().hasSkyLight()) {
                PlotLightingHelper.relightPlot(destPlot);
            } else {
                PlotLightingHelper.commitCopiedLight(destPlot);
            }

            destPlot.updateBoundingBox();
            HeatMapManagerExtension destHeat = (HeatMapManagerExtension) destSub.getHeatMapManager();
            if (anyClippedSections) {
                LOGGER.warn(
                        "[DirectPlotMigrator] Clipped ship {} sections outside destination build height [{}, {}) during {} -> {} migration; rebuilding heat/mass.",
                        shipId, destLevel.getMinBuildHeight(), destLevel.getMaxBuildHeight(),
                        sourceLevel.dimension().location(), destLevel.dimension().location()
                );
                destHeat.ad_astranautics$finalizeStructureComponents();
                destSub.buildMassTracker();
            } else {
                if (!destHeat.ad_astranautics$copyFrom(srcSub)) {
                    destHeat.ad_astranautics$finalizeStructureComponents();
                }
                MassTracker srcSelfMass = srcSub.getSelfMassTracker();
                if (srcSelfMass != null && srcSelfMass.getMass() > 0.0) {
                    ((ServerSubLevelAccessor) destSub).ad_astranautics$setMassTracker(new MergedMassTracker(destSub, srcSelfMass));
                } else {
                    destSub.buildMassTracker();
                }
            }
            PlotLifecycleHelper.updateMassSafe(destSub, "DirectPlotMigrator.destMass");
            destSub.updateBoundingBox();
            destSub.forceUpdateGlobalBounds();
            destSub.lastNetworkedBoundingBox().set(destPlot.getBoundingBox());

            PlotLightingHelper.registerHoldersInChunkMap(destLevel, destPlot);
            reactivateMovedKinetics(destLevel, movedKinetics, allMovedBlockEntities);

            int srcLocalX = plotPos.x - sourceContainer.getOrigin().x;
            int srcLocalZ = plotPos.z - sourceContainer.getOrigin().y;
            sourceContainer.removeSubLevel(srcLocalX, srcLocalZ, SubLevelRemovalReason.REMOVED);
            ((SubLevelTrackingSystemAccessor) sourceContainer.trackingSystem()).getAdditionQueue().remove(srcSub);
        } finally {
            MIGRATING_REMOVALS.remove(shipId);
        }

        SharedPlotOccupancy.markOccupied(destLevel.getServer(), destinationContainer.getIndex(destLocalX, destLocalZ));
        return destSub;
    }

    private static SectionCopyResult copySectionsWithoutNbt(
            LevelChunk srcChunk,
            ServerLevel destLevel,
            Registry<Biome> biomeRegistry,
            Holder<Biome> plotBiomeHolder
    ) {
        int destCount = destLevel.getSectionsCount();
        LevelChunkSection[] destSections = new LevelChunkSection[destCount];
        LevelChunkSection[] srcSections = srcChunk.getSections();
        boolean clippedSections = false;

        for (int srcIdx = 0; srcIdx < srcSections.length; srcIdx++) {
            LevelChunkSection srcSection = srcSections[srcIdx];
            if (srcSection == null || srcSection.hasOnlyAir()) {
                continue;
            }
            int sectionY = srcChunk.getSectionYFromSectionIndex(srcIdx);
            int destIdx = destLevel.getSectionIndexFromSectionY(sectionY);
            if (destIdx >= 0 && destIdx < destCount) {
                PalettedContainer<BlockState> statesCopy = copyBlockStates(srcSection.getStates());
                PalettedContainer<Holder<Biome>> biomesCopy = new PalettedContainer<>(
                        biomeRegistry.asHolderIdMap(),
                        plotBiomeHolder,
                        PalettedContainer.Strategy.SECTION_BIOMES
                );
                LevelChunkSection destSection = new LevelChunkSection(statesCopy, biomesCopy);
                destSection.recalcBlockCounts();
                destSections[destIdx] = destSection;
            } else {
                clippedSections = true;
            }
        }

        for (int i = 0; i < destCount; i++) {
            if (destSections[i] == null) {
                destSections[i] = new LevelChunkSection(biomeRegistry);
            }
        }
        return new SectionCopyResult(destSections, clippedSections);
    }

    private static PalettedContainer<BlockState> copyBlockStates(PalettedContainer<BlockState> srcStates) {
        // ванильный PalettedContainer.copy() оставляет resizeHandler на старом контейнере, поэтому наполняем свежий
        BlockState defaultAir = Blocks.AIR.defaultBlockState();
        PalettedContainer<BlockState> copy = new PalettedContainer<>(
                Block.BLOCK_STATE_REGISTRY,
                defaultAir,
                PalettedContainer.Strategy.SECTION_STATES
        );
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    BlockState state = srcStates.get(x, y, z);
                    if (state != defaultAir) {
                        copy.getAndSetUnchecked(x, y, z, state);
                    }
                }
            }
        }
        return copy;
    }

    private static LevelChunkTicks<Block> copyBlockTicks(LevelChunk srcChunk, long srcTime, long destTime) {
        LevelChunkTicks<Block> destTicks = new LevelChunkTicks<>();
        if (srcChunk.getBlockTicks() instanceof LevelChunkTicks<Block> srcTicks) {
            srcTicks.getAll().forEach(tick -> {
                long delay = Math.max(1L, tick.triggerTick() - srcTime);
                destTicks.schedule(new ScheduledTick<>(
                        tick.type(), tick.pos(), destTime + delay, tick.priority(), tick.subTickOrder()
                ));
            });
        }
        return destTicks;
    }

    private static LevelChunkTicks<Fluid> copyFluidTicks(LevelChunk srcChunk, long srcTime, long destTime) {
        LevelChunkTicks<Fluid> destTicks = new LevelChunkTicks<>();
        if (srcChunk.getFluidTicks() instanceof LevelChunkTicks<Fluid> srcTicks) {
            srcTicks.getAll().forEach(tick -> {
                long delay = Math.max(1L, tick.triggerTick() - srcTime);
                destTicks.schedule(new ScheduledTick<>(
                        tick.type(), tick.pos(), destTime + delay, tick.priority(), tick.subTickOrder()
                ));
            });
        }
        return destTicks;
    }

    private static List<BlockEntity> detachLiveBlockEntities(LevelChunk srcChunk, ServerLevel sourceLevel) {
        var map = srcChunk.getBlockEntities();
        if (map.isEmpty()) {
            return List.of();
        }
        List<BlockEntity> moved = new ArrayList<>(map.values());
        LevelChunkAccessor accessor = (LevelChunkAccessor) srcChunk;
        for (BlockEntity be : moved) {
            if (be instanceof KineticBlockEntity kinetic) {
                try {
                    if (kinetic.hasNetwork()) {
                        kinetic.getOrCreateNetwork().remove(kinetic);
                    }
                    kinetic.detachKinetics();
                    kinetic.removeSource();
                    // у корневых генераторов hasSource может быть false до перелета, форсируем перезапуск
                    if (kinetic instanceof GeneratingKineticBlockEntity gen) {
                        gen.reActivateSource = true;
                    }
                } catch (RuntimeException e) {
                    SafeLog.caught("DirectPlotMigrator.detachKinetics", e);
                }
            }
            accessor.ad_astranautics$removeGameEventListener(be, sourceLevel);
            accessor.ad_astranautics$removeBlockEntityTicker(be.getBlockPos());
        }
        // чистим карту до unload(srcChunk), чтобы clearAllBlockEntities не вызвал setRemoved
        map.clear();
        return moved;
    }

    private static void attachLiveBlockEntities(
            ServerLevel destLevel,
            LevelChunk destChunk,
            ServerLevelPlot destPlot,
            List<BlockEntity> moved,
            List<KineticBlockEntity> movedKinetics,
            List<BlockEntity> allMovedBlockEntities
    ) {
        for (BlockEntity be : moved) {
            if (destLevel.isOutsideBuildHeight(be.getBlockPos())) {
                be.setRemoved();
                continue;
            }
            be.setLevel(destLevel);
            be.clearRemoved();
            be.invalidateCapabilities();
            if (be instanceof SmartBlockEntity smart) {
                // сбрасываем initialized для повторной инициализации Create в новом мире
                ((SmartBlockEntityAccessor) smart).ad_astranautics$setInitialized(false);
            }
            if (be instanceof KineticBlockEntity kinetic) {
                kinetic.clearKineticInformation();
                if (kinetic instanceof GeneratingKineticBlockEntity gen) {
                    gen.reActivateSource = true;
                }
                movedKinetics.add(kinetic);
            }
            destChunk.addAndRegisterBlockEntity(be);
            destPlot.onBlockChange(be.getBlockPos(), be.getBlockState());
            destLevel.invalidateCapabilities(be.getBlockPos());
            allMovedBlockEntities.add(be);
        }
    }

    private static void reactivateMovedKinetics(
            ServerLevel destLevel,
            List<KineticBlockEntity> movedKinetics,
            List<BlockEntity> allMovedBlockEntities
    ) {
        // сначала поднимаем генераторы чтобы они создали сети до подключения потребителей
        for (KineticBlockEntity kinetic : movedKinetics) {
            if (kinetic.isRemoved() || !(kinetic instanceof GeneratingKineticBlockEntity gen)) {
                continue;
            }
            try {
                gen.removeSource();
                gen.reActivateSource = true;
                gen.updateGeneratedRotation();
                gen.setChanged();
                gen.sendData();
            } catch (RuntimeException e) {
                SafeLog.caught("DirectPlotMigrator.attachGeneratorKinetics", e);
            }
        }
        for (KineticBlockEntity kinetic : movedKinetics) {
            if (kinetic.isRemoved() || kinetic instanceof GeneratingKineticBlockEntity) {
                continue;
            }
            try {
                if (!kinetic.hasNetwork()) {
                    RotationPropagator.handleAdded(destLevel, kinetic.getBlockPos(), kinetic);
                }
                kinetic.setChanged();
                kinetic.sendData();
            } catch (RuntimeException e) {
                SafeLog.caught("DirectPlotMigrator.attachKinetics", e);
            }
        }
        for (BlockEntity be : allMovedBlockEntities) {
            if (be.isRemoved() || be instanceof KineticBlockEntity) {
                continue;
            }
            try {
                be.setChanged();
                if (be instanceof SmartBlockEntity smart) {
                    smart.sendData();
                } else {
                    destLevel.sendBlockUpdated(be.getBlockPos(), be.getBlockState(), be.getBlockState(), Block.UPDATE_CLIENTS);
                }
            } catch (RuntimeException e) {
                SafeLog.caught("DirectPlotMigrator.syncMovedBlockEntity", e);
            }
        }
    }

    private static void registerLiftProviders(ServerLevelPlot destPlot, LevelChunk destChunk) {
        ChunkPos cp = destChunk.getPos();
        int baseX = cp.getMinBlockX();
        int baseZ = cp.getMinBlockZ();
        BlockPos.MutableBlockPos mpos = new BlockPos.MutableBlockPos();
        LevelChunkSection[] sections = destChunk.getSections();
        for (int idx = 0; idx < sections.length; idx++) {
            LevelChunkSection section = sections[idx];
            if (section == null || section.hasOnlyAir()) continue;
            if (!section.maybeHas(state -> state.getBlock() instanceof BlockSubLevelLiftProvider)) {
                continue;
            }
            int baseY = destChunk.getSectionYFromSectionIndex(idx) << 4;
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        BlockState state = section.getBlockState(x, y, z);
                        if (state.getBlock() instanceof BlockSubLevelLiftProvider) {
                            mpos.set(baseX + x, baseY + y, baseZ + z);
                            destPlot.onBlockChange(mpos, state);
                        }
                    }
                }
            }
        }
    }
}
