package com.ad_astranautics.core.sable.plot;

import com.ad_astranautics.core.physics.SpacePhysicsManager;
import com.ad_astranautics.core.sable.bridge.HeatMapManagerExtension;
import com.ad_astranautics.core.util.SpaceUtil;
import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.ryanhcode.sable.util.SchematicLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.Collections;
import java.util.Optional;

public final class PlotStructureSpawner {

    public static final ResourceLocation AD_ASTRA_SPACE_STATION = ResourceLocation.fromNamespaceAndPath(
            "ad_astra", "space_station");

    private PlotStructureSpawner() {}

    @Nullable
    public static StructureTemplate resolveStructureTemplate(ServerLevel level, ResourceLocation id) {
        if (level == null || id == null) {
            return null;
        }
        Optional<StructureTemplate> structure = level.getStructureManager().get(id);
        if (structure.isPresent()) {
            return structure.get();
        }
        return SchematicLoader.loadSchematic(level, id);
    }

    @Nullable
    public static StructureTemplate resolveByCommandName(ServerLevel level, String name) {
        if (level == null || name == null || name.isBlank()) {
            return null;
        }
        if (name.contains(":")) {
            ResourceLocation explicit = ResourceLocation.tryParse(name);
            return explicit != null ? resolveStructureTemplate(level, explicit) : null;
        }

        StructureTemplate sableSchematic = SchematicLoader.loadSchematic(
                level, ResourceLocation.fromNamespaceAndPath("sable", name));
        if (sableSchematic != null) {
            return sableSchematic;
        }

        String[] namespaces = { "ad_astra", "ad_astranautics", "minecraft", "sable" };
        for (String ns : namespaces) {
            ResourceLocation candidate = ResourceLocation.tryBuild(ns, name);
            if (candidate != null) {
                Optional<StructureTemplate> found = level.getStructureManager().get(candidate);
                if (found.isPresent()) {
                    return found.get();
                }
            }
        }
        return null;
    }

    @Nullable
    public static ServerSubLevel spawnStructure(
            ServerLevel gameplayLevel,
            StructureTemplate template,
            Vec3 spawnPos,
            @Nullable String customName
    ) {
        if (gameplayLevel == null || template == null || spawnPos == null) {
            return null;
        }
        Vec3i size = template.getSize();
        if (size.getX() <= 0 || size.getY() <= 0 || size.getZ() <= 0) {
            return null;
        }

        ServerSubLevelContainer container = ServerSubLevelContainer.getContainer(gameplayLevel);
        if (container == null) {
            return null;
        }

        Pose3d initialPose = new Pose3d();
        initialPose.position().set(spawnPos.x, spawnPos.y, spawnPos.z);

        ServerSubLevel subLevel = (ServerSubLevel) container.allocateNewSubLevel(initialPose);
        if (customName != null && !customName.isBlank()) {
            subLevel.setName(customName);
        }

        ServerLevelPlot plot = subLevel.getPlot();
        BlockPos plotAnchor = plot.getCenterBlock();
        int placeY = Mth.clamp(
                plotAnchor.getY() - size.getY() / 2,
                gameplayLevel.getMinBuildHeight(),
                Math.max(gameplayLevel.getMinBuildHeight(), gameplayLevel.getMaxBuildHeight() - size.getY())
        );
        BlockPos placePos = new BlockPos(
                plotAnchor.getX() - size.getX() / 2,
                placeY,
                plotAnchor.getZ() - size.getZ() / 2
        );

        StructurePlaceSettings settings = new StructurePlaceSettings().setIgnoreEntities(false);
        BoundingBox placedBox = template.getBoundingBox(settings, placePos);
        preallocatePlotChunks(plot, placedBox);

        // Sable ставит captureBlockSnapshots=true без очистки, из-за чего ломается следующая постановка блоков
        boolean prevCaptureSnapshots = gameplayLevel.captureBlockSnapshots;
        gameplayLevel.captureBlockSnapshots = false;
        try {
            template.placeInWorld(
                    gameplayLevel,
                    placePos,
                    placePos,
                    settings,
                    gameplayLevel.random,
                    Block.UPDATE_ALL
            );
        } finally {
            gameplayLevel.captureBlockSnapshots = prevCaptureSnapshots;
            if (!prevCaptureSnapshots) {
                gameplayLevel.capturedBlockSnapshots.clear();
            }
        }

        plot.updateBoundingBox();
        ((HeatMapManagerExtension) subLevel.getHeatMapManager()).ad_astranautics$finalizeStructureComponents();
        subLevel.buildMassTracker();
        PlotLifecycleHelper.updateMassSafe(subLevel, "PlotStructureSpawner:mass");

        BoundingBox3ic voxelBounds = plot.getBoundingBox();
        if (voxelBounds == null || voxelBounds == BoundingBox3i.EMPTY || voxelBounds.volume() <= 0
                || subLevel.getSelfMassTracker() == null || subLevel.getSelfMassTracker().getMass() <= 0.0) {
            container.removeSubLevel(subLevel, SubLevelRemovalReason.REMOVED);
            return null;
        }

        Vector3d plotGeoCenter = new Vector3d(
                (voxelBounds.minX() + voxelBounds.maxX() + 1) * 0.5,
                (voxelBounds.minY() + voxelBounds.maxY() + 1) * 0.5,
                (voxelBounds.minZ() + voxelBounds.maxZ() + 1) * 0.5
        );

        alignPoseCenterAndMass(subLevel, spawnPos, plotGeoCenter);
        PlotLightingHelper.relightPlot(plot);
        PlotLightingHelper.registerHoldersInChunkMap(gameplayLevel, plot);
        activateNativePhysics(container, subLevel, plot);
        PlotLifecycleHelper.syncNewSubLevelImmediately(gameplayLevel, subLevel, Collections.emptyList(), null);

        if (SpaceUtil.isSpaceLevel(gameplayLevel)) {
            SpaceSubLevelTickets.ensurePersistent(gameplayLevel, subLevel);
            SpaceShipSavedData.get(gameplayLevel).recordShip(subLevel);
            SpacePhysicsManager.getInstance().registerShip(subLevel, new Vector3d(), new Vector3d());
        }
        return subLevel;
    }

    private static void preallocatePlotChunks(ServerLevelPlot plot, BoundingBox box) {
        int plotMinCx = plot.plotPos.x << PlotGridConstants.LOG_PLOT_SIZE;
        int plotMinCz = plot.plotPos.z << PlotGridConstants.LOG_PLOT_SIZE;
        int plotSizeChunks = 1 << PlotGridConstants.LOG_PLOT_SIZE;
        int plotMaxCx = plotMinCx + plotSizeChunks - 1;
        int plotMaxCz = plotMinCz + plotSizeChunks - 1;

        int minCx = Math.max(plotMinCx, SectionPos.blockToSectionCoord(box.minX()) - 1);
        int minCz = Math.max(plotMinCz, SectionPos.blockToSectionCoord(box.minZ()) - 1);
        int maxCx = Math.min(plotMaxCx, SectionPos.blockToSectionCoord(box.maxX()) + 1);
        int maxCz = Math.min(plotMaxCz, SectionPos.blockToSectionCoord(box.maxZ()) + 1);
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                ChunkPos cp = new ChunkPos(cx, cz);
                if (plot.getChunkHolder(plot.toLocal(cp)) == null) {
                    plot.newEmptyChunk(cp);
                }
            }
        }
    }

    private static void alignPoseCenterAndMass(
            ServerSubLevel subLevel,
            Vec3 targetWorldCenter,
            Vector3dc plotGeoCenter
    ) {
        Vector3dc centerOfMass = subLevel.getMassTracker().getCenterOfMass();
        if (centerOfMass == null && subLevel.getSelfMassTracker() != null) {
            centerOfMass = subLevel.getSelfMassTracker().getCenterOfMass();
        }
        if (centerOfMass == null) {
            centerOfMass = plotGeoCenter;
        }

        // Выравниваем центр геометрии со спавном при вращении вокруг центра масс
        subLevel.logicalPose().rotationPoint().set(centerOfMass);
        subLevel.logicalPose().position().set(
                targetWorldCenter.x + (centerOfMass.x() - plotGeoCenter.x()),
                targetWorldCenter.y + (centerOfMass.y() - plotGeoCenter.y()),
                targetWorldCenter.z + (centerOfMass.z() - plotGeoCenter.z())
        );
        subLevel.logicalPose().orientation().identity();
        subLevel.updateLastPose();
        subLevel.lastNetworkedPose().set((Pose3dc) subLevel.logicalPose());
        subLevel.updateBoundingBox();
        subLevel.forceUpdateGlobalBounds();
        subLevel.lastNetworkedBoundingBox().set(subLevel.getPlot().getBoundingBox());
    }

    private static void activateNativePhysics(
            ServerSubLevelContainer container,
            ServerSubLevel subLevel,
            ServerLevelPlot plot
    ) {
        Vector3d targetPos = new Vector3d(subLevel.logicalPose().position());
        Quaterniond targetRot = new Quaterniond(subLevel.logicalPose().orientation());
        PhysicsPipeline pipeline = container.physicsSystem().getPipeline();
        if (!SubLevelPhysicsSystem.IN_PHYSICS_STEP) {
            pipeline.tick();
        }
        PlotLifecycleHelper.submitPlotSections(plot, pipeline);
        pipeline.onStatsChanged(subLevel);
        subLevel.logicalPose().position().set(targetPos);
        subLevel.logicalPose().orientation().set(targetRot);
        pipeline.teleport(subLevel, (Vector3dc) targetPos, (Quaterniondc) targetRot);
        pipeline.resetVelocity(subLevel);
        subLevel.latestLinearVelocity.zero();
        subLevel.latestAngularVelocity.zero();
        subLevel.updateLastPose();
        if (subLevel.lastPose() instanceof Pose3d p3d) {
            p3d.set((Pose3dc) subLevel.logicalPose());
        }
        subLevel.lastNetworkedPose().set((Pose3dc) subLevel.logicalPose());
        subLevel.setLastNetworkedStopped(false);
        pipeline.wakeUp(subLevel);
    }
}
