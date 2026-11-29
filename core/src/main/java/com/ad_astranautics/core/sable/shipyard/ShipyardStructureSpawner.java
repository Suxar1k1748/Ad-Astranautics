package com.ad_astranautics.core.sable.shipyard;

import com.ad_astranautics.core.mixin.sable.ServerSubLevelAccessor;
import com.ad_astranautics.core.physics.SpacePhysicsManager;
import com.ad_astranautics.core.sable.bridge.HeatMapManagerExtension;
import com.ad_astranautics.core.sable.bridge.SubLevelContainerBridge;
import com.ad_astranautics.core.sable.bridge.SubLevelExtension;
import com.ad_astranautics.core.util.SafeLog;
import com.ad_astranautics.core.util.SpaceUtil;
import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.platform.SableAssemblyPlatform;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.ryanhcode.sable.util.SchematicLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniondc;
import org.joml.Vector2i;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.Collections;
import java.util.Optional;

public final class ShipyardStructureSpawner {

    public static final ResourceLocation AD_ASTRA_SPACE_STATION = ResourceLocation.fromNamespaceAndPath("ad_astra",
            "space_station");

    private ShipyardStructureSpawner() {
    }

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
            @Nullable String customName) {
        if (gameplayLevel == null || template == null || spawnPos == null) {
            return null;
        }
        Vec3i size = template.getSize();
        if (size.getX() <= 0 || size.getY() <= 0 || size.getZ() <= 0) {
            return null;
        }

        MinecraftServer server = gameplayLevel.getServer();
        ServerSubLevelContainer gameplayContainer = ServerSubLevelContainer.getContainer(gameplayLevel);
        if (gameplayContainer == null) {
            return null;
        }

        ServerLevel shipyardLevel = ShipyardManager.getShipyardLevel(server);
        ServerSubLevelContainer shipyardContainer = ShipyardManager.getShipyardContainer(server);
        boolean useShipyard = shipyardLevel != null && shipyardContainer != null;
        ServerLevel storageLevel = useShipyard ? shipyardLevel : gameplayLevel;
        ServerSubLevelContainer storageContainer = useShipyard ? shipyardContainer : gameplayContainer;

        Pose3d initialPose = new Pose3d();
        initialPose.position().set(spawnPos.x, spawnPos.y, spawnPos.z);

        ServerSubLevel subLevel = useShipyard
                ? ShipyardManager.allocateAvailableShipyardSubLevel(server, storageContainer, initialPose)
                : (ServerSubLevel) storageContainer.allocateNewSubLevel(initialPose);
        if (customName != null && !customName.isBlank()) {
            subLevel.setName(customName);
        }

        ServerLevelPlot plot = subLevel.getPlot();
        BlockPos plotAnchor = plot.getCenterBlock();
        int placeY = Mth.clamp(
                plotAnchor.getY() - size.getY() / 2,
                storageLevel.getMinBuildHeight(),
                Math.max(storageLevel.getMinBuildHeight(), storageLevel.getMaxBuildHeight() - size.getY()));
        BlockPos placePos = new BlockPos(
                plotAnchor.getX() - size.getX() / 2,
                placeY,
                plotAnchor.getZ() - size.getZ() / 2);

        StructurePlaceSettings settings = new StructurePlaceSettings().setIgnoreEntities(false);
        BoundingBox placedBox = template.getBoundingBox(settings, placePos);
        preallocatePlotChunks(plot, placedBox);

        if (useShipyard) {
            ShipyardManager.registerShip(subLevel);
            ShipyardManager.ensureShipChunksLoaded(server, subLevel);
        }

        SableAssemblyPlatform.INSTANCE.setIgnoreOnPlace(storageLevel, true);
        try {
            template.placeInWorld(
                    storageLevel,
                    placePos,
                    placePos,
                    settings,
                    storageLevel.random,
                    Block.UPDATE_CLIENTS);
        } finally {
            SableAssemblyPlatform.INSTANCE.setIgnoreOnPlace(storageLevel, false);
        }

        plot.updateBoundingBox();
        ((HeatMapManagerExtension) subLevel.getHeatMapManager()).ad_astranautics$finalizeStructureComponents();
        subLevel.buildMassTracker();
        ShipyardLifecycleHelper.updateMassSafe(subLevel, "ShipyardStructureSpawner:mass");

        BoundingBox3ic voxelBounds = plot.getBoundingBox();
        if (voxelBounds == null || voxelBounds == BoundingBox3i.EMPTY || voxelBounds.volume() <= 0
                || subLevel.getSelfMassTracker() == null || subLevel.getSelfMassTracker().getMass() <= 0.0) {
            if (useShipyard) {
                storageContainer.removeSubLevel(subLevel, SubLevelRemovalReason.REMOVED);
                ShipyardManager.unregisterShip(subLevel);
            } else {
                gameplayContainer.removeSubLevel(subLevel, SubLevelRemovalReason.REMOVED);
            }
            return null;
        }

        Vector3d plotGeoCenter = new Vector3d(
                (voxelBounds.minX() + voxelBounds.maxX() + 1) * 0.5,
                (voxelBounds.minY() + voxelBounds.maxY() + 1) * 0.5,
                (voxelBounds.minZ() + voxelBounds.maxZ() + 1) * 0.5);

        if (useShipyard) {
            return deployToGameplayContainer(
                    gameplayLevel,
                    shipyardContainer,
                    gameplayContainer,
                    subLevel,
                    spawnPos,
                    plotGeoCenter);
        }

        alignPoseCenterAndMass(subLevel, spawnPos, plotGeoCenter);
        PlotLightingHelper.relightPlot(plot);
        activateNativePhysics(gameplayContainer, subLevel);
        if (SpaceUtil.isSpaceLevel(gameplayLevel)) {
            ShipyardManager.registerShip(subLevel);
            SpacePhysicsManager.getInstance().registerShip(subLevel, new Vector3d(), new Vector3d());
        }
        return subLevel;
    }

    public static ServerSubLevel deployToGameplayContainer(
            ServerLevel gameplayLevel,
            ServerSubLevelContainer shipyardContainer,
            ServerSubLevelContainer gameplayContainer,
            ServerSubLevel subLevel,
            Vec3 targetWorldCenter,
            Vector3dc plotGeoCenter) {
        ServerLevelPlot plot = subLevel.getPlot();
        alignPoseCenterAndMass(subLevel, targetWorldCenter, plotGeoCenter);

        ShipyardLifecycleHelper.transferSubLevelToContainer(
                gameplayLevel, shipyardContainer, gameplayContainer, subLevel, true);

        PhysicsPipeline pipeline = gameplayContainer.physicsSystem().getPipeline();
        if (!SubLevelPhysicsSystem.IN_PHYSICS_STEP) {
            pipeline.tick();
        }
        ShipyardLifecycleHelper.submitPlotSections(plot, pipeline);

        pipeline.onStatsChanged(subLevel);
        pipeline.teleport(subLevel, (Vector3dc) subLevel.logicalPose().position(),
                (Quaterniondc) subLevel.logicalPose().orientation());
        pipeline.resetVelocity(subLevel);
        subLevel.latestLinearVelocity.zero();
        subLevel.latestAngularVelocity.zero();
        subLevel.updateLastPose();
        subLevel.lastNetworkedPose().set((Pose3dc) subLevel.logicalPose());
        subLevel.setLastNetworkedStopped(false);
        pipeline.wakeUp(subLevel);

        ShipyardManager.ensureShipChunksLoaded(gameplayLevel.getServer(), subLevel);
        PlotLightingHelper.registerHoldersInChunkMap(gameplayLevel, plot);
        PlotLightingHelper.relightPlot(plot);
        ShipyardLifecycleHelper.syncNewSubLevelImmediately(gameplayLevel, subLevel, Collections.emptyList());

        if (SpaceUtil.isSpaceLevel(gameplayLevel)) {
            SpaceShipSavedData.get(gameplayLevel).recordShip(subLevel);
            SpacePhysicsManager.getInstance().registerShip(subLevel, new Vector3d(), new Vector3d());
        }
        return subLevel;
    }

    private static void preallocatePlotChunks(ServerLevelPlot plot, BoundingBox box) {
        int minCx = SectionPos.blockToSectionCoord(box.minX());
        int minCz = SectionPos.blockToSectionCoord(box.minZ());
        int maxCx = SectionPos.blockToSectionCoord(box.maxX());
        int maxCz = SectionPos.blockToSectionCoord(box.maxZ());
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                ChunkPos cp = new ChunkPos(cx, cz);
                if (plot.getChunkHolder(plot.toLocal(cp)) == null) {
                    plot.newEmptyChunk(cp);
                }
            }
        }
    }

    private static void alignPoseCenterAndMass(ServerSubLevel subLevel, Vec3 targetWorldCenter,
            Vector3dc plotGeoCenter) {
        Vector3dc centerOfMass = subLevel.getMassTracker().getCenterOfMass();
        if (centerOfMass == null && subLevel.getSelfMassTracker() != null) {
            centerOfMass = subLevel.getSelfMassTracker().getCenterOfMass();
        }
        if (centerOfMass == null) {
            centerOfMass = plotGeoCenter;
        }

        // position = targetWorldCenter + rotationPoint - plotGeoCenter, чтобы геоцентр
        // совпал со спавном при вращении вокруг цм
        subLevel.logicalPose().rotationPoint().set(centerOfMass);
        subLevel.logicalPose().position().set(
                targetWorldCenter.x + (centerOfMass.x() - plotGeoCenter.x()),
                targetWorldCenter.y + (centerOfMass.y() - plotGeoCenter.y()),
                targetWorldCenter.z + (centerOfMass.z() - plotGeoCenter.z()));
        subLevel.logicalPose().orientation().identity();
        subLevel.updateLastPose();
        subLevel.lastNetworkedPose().set((Pose3dc) subLevel.logicalPose());
        subLevel.updateBoundingBox();
        subLevel.forceUpdateGlobalBounds();
        subLevel.lastNetworkedBoundingBox().set(subLevel.getPlot().getBoundingBox());
    }

    private static void activateNativePhysics(ServerSubLevelContainer container, ServerSubLevel subLevel) {
        PhysicsPipeline pipeline = container.physicsSystem().getPipeline();
        pipeline.onStatsChanged(subLevel);
        pipeline.teleport(subLevel, (Vector3dc) subLevel.logicalPose().position(),
                (Quaterniondc) subLevel.logicalPose().orientation());
        pipeline.resetVelocity(subLevel);
        subLevel.latestLinearVelocity.zero();
        subLevel.latestAngularVelocity.zero();
        subLevel.setLastNetworkedStopped(false);
        pipeline.wakeUp(subLevel);
    }
}
