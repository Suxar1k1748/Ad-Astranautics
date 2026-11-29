package com.ad_astranautics.core.gametest;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.heat.SubLevelHeatMapManager;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import com.ad_astranautics.core.sable.shipyard.ShipyardLifecycleHelper;
import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import com.ad_astranautics.core.sable.shipyard.ShipyardStructureSpawner;
import com.ad_astranautics.core.util.SpaceUtil;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;

@GameTestHolder("ad_astranautics")
@PrefixGameTestTemplate(false)
public class SplitAndHeatMapGameTests {

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void testMiddleBlockBreakSplitsRaftCleanly(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        container.processSubLevelRemovals();
        int baseCount = countActiveSubLevels(container);

        BlockPos origin = helper.absolutePos(new BlockPos(5, 10, 5));
        BlockPos left = origin.west();
        BlockPos right = origin.east();
        level.setBlock(left, Blocks.GLOWSTONE.defaultBlockState(), 3);
        level.setBlock(origin, Blocks.GLOWSTONE.defaultBlockState(), 3);
        level.setBlock(right, Blocks.GLOWSTONE.defaultBlockState(), 3);

        BoundingBox3i bounds = new BoundingBox3i(
                origin.getX() - 1, origin.getY() - 1, origin.getZ() - 1,
                origin.getX() + 2, origin.getY() + 2, origin.getZ() + 2);
        ServerSubLevel ship = SubLevelAssemblyHelper.assembleBlocks(level, origin, List.of(left, origin, right), bounds);
        try {
            helper.assertTrue(ship != null && !ship.isRemoved(), "Assembled ship must exist");

            int solidCount = readSolidCount(ship.getHeatMapManager());
            helper.assertTrue(solidCount == 3, "Expected solidCount == 3 after assembly, got " + solidCount);

            for (int i = 0; i < 6; i++) {
                container.tick();
            }

            BlockPos plotCenter = ship.getPlot().getCenterBlock();
            level.setBlock(plotCenter, Blocks.AIR.defaultBlockState(), 3);
            for (int i = 0; i < 20; i++) {
                container.tick();
            }

            int afterCount = countActiveSubLevels(container);
            helper.assertTrue(afterCount == baseCount + 2,
                    "Expected breaking middle block of 3-block ship to split into 2 sublevels (count delta +2), got "
                            + (afterCount - baseCount));

            double totalMass = 0.0;
            for (SubLevel sub : container.getAllSubLevels()) {
                if (sub instanceof ServerSubLevel ssl && !ssl.isRemoved()) {
                    totalMass += ssl.getSelfMassTracker().getMass();
                }
            }
            helper.assertTrue(totalMass >= 2.0, "Split pieces must keep both glowstone blocks (mass >= 2.0), got " + totalMass);
            helper.succeed();
        } finally {
            removeNearbySubLevels(container, origin);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void testSingleSpawnPlusTwoSideBlocksSplitsOnMiddleBreak(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        container.processSubLevelRemovals();
        int baseCount = countActiveSubLevels(container);

        BlockPos origin = helper.absolutePos(new BlockPos(5, 16, 5));
        level.setBlock(origin, Blocks.GLOWSTONE.defaultBlockState(), 3);
        BoundingBox3i bounds = new BoundingBox3i(
                origin.getX() - 1, origin.getY() - 1, origin.getZ() - 1,
                origin.getX() + 2, origin.getY() + 2, origin.getZ() + 2);
        ServerSubLevel ship = SubLevelAssemblyHelper.assembleBlocks(level, origin, List.of(origin), bounds);
        try {
            helper.assertTrue(ship != null && !ship.isRemoved(), "Single-block ship must exist");

            BlockPos plotCenter = ship.getPlot().getCenterBlock();
            level.setBlock(plotCenter.west(), Blocks.GLOWSTONE.defaultBlockState(), 3);
            level.setBlock(plotCenter.east(), Blocks.GLOWSTONE.defaultBlockState(), 3);

            for (int i = 0; i < 6; i++) {
                container.tick();
            }
            int actualSolid = readSolidCount(ship.getHeatMapManager());
            helper.assertTrue(actualSolid == 3,
                    "Single initial block + 2 added blocks must have solidCount == 3, got " + actualSolid
                            + ", removed=" + ship.isRemoved()
                            + ", westState=" + level.getBlockState(plotCenter.west())
                            + ", eastState=" + level.getBlockState(plotCenter.east())
                            + ", plot=" + ship.getPlot().plotPos
                            + ", center=" + plotCenter);

            level.setBlock(plotCenter, Blocks.AIR.defaultBlockState(), 3);
            for (int i = 0; i < 20; i++) {
                container.tick();
            }

            int afterCount = countActiveSubLevels(container);
            helper.assertTrue(afterCount == baseCount + 2,
                    "Expected [Glowstone]-[AIR]-[Glowstone] to split into 2 independent sublevels, got delta "
                            + (afterCount - baseCount));
            helper.succeed();
        } finally {
            removeNearbySubLevels(container, origin);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void testPhysicsStaffLockAndDragUnlockCycle(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        container.processSubLevelRemovals();

        BlockPos origin = helper.absolutePos(new BlockPos(5, 22, 5));
        level.setBlock(origin, Blocks.GRASS_BLOCK.defaultBlockState(), 3);
        BoundingBox3i bounds = new BoundingBox3i(
                origin.getX() - 1, origin.getY() - 1, origin.getZ() - 1,
                origin.getX() + 2, origin.getY() + 2, origin.getZ() + 2);
        ServerSubLevel ship = SubLevelAssemblyHelper.assembleBlocks(level, origin, List.of(origin), bounds);

        UUID playerUuid = UUID.randomUUID();
        PhysicsStaffServerHandler staff = PhysicsStaffServerHandler.get(level);
        try {
            staff.toggleLock(ship.getUniqueId());
            helper.assertTrue(staff.isLocked(ship), "Ship must be locked after toggleLock");

            BlockPos c = ship.getPlot().getCenterBlock();
            staff.drag(playerUuid, ship.getUniqueId(),
                    new Vector3d(0.0, 2.0, 0.0),
                    new Vector3d(c.getX() + 0.5, c.getY() + 0.5, c.getZ() + 0.5),
                    new Quaterniond());
            helper.assertTrue(!staff.isLocked(ship), "Dragging a locked ship must unlock it");

            helper.succeed();
        } finally {
            staff.stopDragging(playerUuid);
            if (!ship.isRemoved()) {
                container.removeSubLevel(ship, SubLevelRemovalReason.REMOVED);
            }
            container.processSubLevelRemovals();
        }
    }

    private static int countActiveSubLevels(ServerSubLevelContainer container) {
        int count = 0;
        for (SubLevel sub : container.getAllSubLevels()) {
            if (!sub.isRemoved()) {
                count++;
            }
        }
        return count;
    }

    private static void removeNearbySubLevels(ServerSubLevelContainer container, BlockPos origin) {
        for (SubLevel sub : List.copyOf(container.getAllSubLevels())) {
            if (!sub.isRemoved() && sub.logicalPose().position().distanceSquared(
                    origin.getX(), origin.getY(), origin.getZ()) < 64.0 * 64.0) {
                container.removeSubLevel(sub, SubLevelRemovalReason.REMOVED);
            }
        }
        container.processSubLevelRemovals();
    }

    private static int readSolidCount(SubLevelHeatMapManager heatMap) {
        try {
            Field f = SubLevelHeatMapManager.class.getDeclaredField("solidCount");
            f.setAccessible(true);
            return f.getInt(heatMap);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Failed to read SubLevelHeatMapManager.solidCount", e);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void testDiagEmbeddedCollisionTrials(GameTestHelper helper) {
        testPlotSlotReuseDoesNotHitStaleChunkCache(helper);
    }

    // проверяем что ServerChunkCache.lastChunk не отдает старый чанк после быстрого переиспользования слота плота
    @GameTest(template = "empty", timeoutTicks = 120)
    public static void testPlotSlotReuseDoesNotHitStaleChunkCache(GameTestHelper helper) {
        ServerLevel overworld = helper.getLevel();
        ServerSubLevelContainer owContainer = SubLevelContainer.getContainer(overworld);
        var owPhysics = SubLevelPhysicsSystem.require(overworld);
        BlockPos absOrigin = helper.absolutePos(BlockPos.ZERO);
        var stone = Blocks.STONE.defaultBlockState();

        for (int trial = 0; trial < 3; trial++) {
            var poseA = new Pose3d();
            poseA.position().set(absOrigin.getX() - 15.0, absOrigin.getY() + 60.0, absOrigin.getZ() + 2.5);
            ServerSubLevel dynA = (ServerSubLevel) owContainer.allocateNewSubLevel(poseA);

            var poseB = new Pose3d();
            poseB.position().set(absOrigin.getX() - 12.0, absOrigin.getY() + 60.0, absOrigin.getZ() + 2.5);
            ServerSubLevel dynB = (ServerSubLevel) owContainer.allocateNewSubLevel(poseB);
            try {
                dynA.getPlot().newEmptyChunk(dynA.getPlot().getCenterChunk());
                dynB.getPlot().newEmptyChunk(dynB.getPlot().getCenterChunk());
                var accA = dynA.getPlot().getEmbeddedLevelAccessor();
                var accB = dynB.getPlot().getEmbeddedLevelAccessor();
                for (int dx = 0; dx <= 1; dx++) {
                    for (int dy = 0; dy <= 1; dy++) {
                        for (int dz = 0; dz <= 1; dz++) {
                            accA.setBlock(new BlockPos(dx, dy, dz), stone, 3);
                            accB.setBlock(new BlockPos(dx, dy, dz), stone, 3);
                        }
                    }
                }
                helper.assertTrue(dynA.getSelfMassTracker().getMass() > 0.0 && dynA.getMassTracker().getCenterOfMass() != null,
                        "Trial " + trial + " dynA missed block placement (stale chunk cache)");
                helper.assertTrue(dynB.getSelfMassTracker().getMass() > 0.0 && dynB.getMassTracker().getCenterOfMass() != null,
                        "Trial " + trial + " dynB missed block placement (stale chunk cache)");

                owContainer.tick();
                helper.assertTrue(!dynA.isRemoved() && !dynB.isRemoved(),
                        "Trial " + trial + " removed sublevel after tick");
                owPhysics.tick(owContainer);

                RigidBodyHandle.of(dynA)
                        .addLinearAndAngularVelocity(new Vector3d(6.0, 4.0, 0.0), new Vector3d());
                RigidBodyHandle.of(dynB)
                        .addLinearAndAngularVelocity(new Vector3d(-6.0, 4.0, 0.0), new Vector3d());
                for (int t = 0; t < 15; t++) {
                    owContainer.tick();
                    owPhysics.tick(owContainer);
                }
                double ax = dynA.logicalPose().position().x();
                double bx = dynB.logicalPose().position().x();
                helper.assertTrue(ax < bx - 0.5,
                        "Trial " + trial + " SubLevels passed through each other: A.x=" + ax + ", B.x=" + bx);
            } finally {
                if (!dynA.isRemoved()) {
                    owContainer.removeSubLevel(dynA, SubLevelRemovalReason.REMOVED);
                }
                if (!dynB.isRemoved()) {
                    owContainer.removeSubLevel(dynB, SubLevelRemovalReason.REMOVED);
                }
                owContainer.processSubLevelRemovals();
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void testSingleBlockAssemblyNoSpuriousSplitAndSafeOnBlockChange(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        container.processSubLevelRemovals();

        BlockPos origin = helper.absolutePos(new BlockPos(5, 30, 5));
        var nativePose = new Pose3d();
        nativePose.position().set(origin.getX() + 4.5, origin.getY() + 0.5, origin.getZ() + 0.5);
        ServerSubLevel nativeSubLevel = (ServerSubLevel) container.allocateNewSubLevel(nativePose);
        ServerSubLevel assembled = null;
        try {
            nativeSubLevel.getPlot().newEmptyChunk(nativeSubLevel.getPlot().getCenterChunk());
            nativeSubLevel.getPlot().getEmbeddedLevelAccessor().setBlock(BlockPos.ZERO, Blocks.GLOWSTONE.defaultBlockState(), 3);
            int afterNativeCount = countActiveSubLevels(container);

            level.setBlock(origin, Blocks.GLOWSTONE.defaultBlockState(), 3);
            BoundingBox3i bounds = new BoundingBox3i(
                    origin.getX() - 1, origin.getY() - 1, origin.getZ() - 1,
                    origin.getX() + 2, origin.getY() + 2, origin.getZ() + 2);
            assembled = SubLevelAssemblyHelper.assembleBlocks(level, origin, List.of(origin), bounds);
            helper.assertTrue(assembled != null && !assembled.isRemoved(), "Single-block ship must assemble cleanly");

            helper.assertTrue(!nativeSubLevel.isRemoved(),
                    "Native SubLevel must not be evicted when assembling a new ship");
            helper.assertTrue(!nativeSubLevel.getPlot().plotPos.equals(assembled.getPlot().plotPos),
                    "Assembled ship must not collide on plotPos " + assembled.getPlot().plotPos + " with native SubLevel");

            int solidCount = readSolidCount(assembled.getHeatMapManager());
            helper.assertTrue(solidCount == 1,
                    "Expected solidCount == 1 after single-block assembly, got " + solidCount);

            for (int i = 0; i < 20; i++) {
                container.tick();
            }
            helper.assertTrue(!assembled.isRemoved(), "Single-block ship must remain active after ticking");
            helper.assertTrue(countActiveSubLevels(container) == afterNativeCount + 1,
                    "Single-block ship must not spuriously split into additional sublevels");

            BlockPos plotCenter = assembled.getPlot().getCenterBlock();
            assembled.getPlot().onBlockChange(plotCenter, Blocks.AIR.defaultBlockState());
            assembled.getPlot().onBlockChange(plotCenter.offset(32, 0, 32), Blocks.AIR.defaultBlockState());

            helper.succeed();
        } finally {
            if (assembled != null && !assembled.isRemoved()) {
                if (ShipyardManager.getShip(assembled.getUniqueId()) != null) {
                    ShipyardLifecycleHelper.fullyRemoveSubLevel(assembled, level);
                } else {
                    container.removeSubLevel(assembled, SubLevelRemovalReason.REMOVED);
                }
            }
            if (!nativeSubLevel.isRemoved()) {
                container.removeSubLevel(nativeSubLevel, SubLevelRemovalReason.REMOVED);
            }
            container.processSubLevelRemovals();
        }
    }

    private static List<ChunkPos> forceAreaChunksIfAbsent(ServerLevel level, BlockPos center, int radiusChunks) {
        LongSet alreadyForced = level.getForcedChunks();
        List<ChunkPos> added = new ArrayList<>();
        int baseChunkX = center.getX() >> 4;
        int baseChunkZ = center.getZ() >> 4;
        for (int cx = baseChunkX - radiusChunks; cx <= baseChunkX + radiusChunks; cx++) {
            for (int cz = baseChunkZ - radiusChunks; cz <= baseChunkZ + radiusChunks; cz++) {
                long packed = ChunkPos.asLong(cx, cz);
                if (!alreadyForced.contains(packed)) {
                    level.setChunkForced(cx, cz, true);
                    added.add(new ChunkPos(cx, cz));
                }
            }
        }
        return added;
    }

    private static void releaseForcedChunks(ServerLevel level, List<ChunkPos> chunks) {
        for (ChunkPos cp : chunks) {
            level.setChunkForced(cp.x, cp.z, false);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 160)
    public static void testAdAstraSpaceStationSpawnsCenteredAndIntact(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        container.processSubLevelRemovals();
        int baseCount = countActiveSubLevels(container);

        var templateById = ShipyardStructureSpawner.resolveStructureTemplate(
                level, ShipyardStructureSpawner.AD_ASTRA_SPACE_STATION);
        helper.assertTrue(templateById != null, "ad_astra:space_station structure template must exist");

        var templateByAlias = ShipyardStructureSpawner.resolveByCommandName(
                level, "space_station");
        helper.assertTrue(templateByAlias != null, "'space_station' command alias must resolve ad_astra:space_station");

        BlockPos origin = helper.absolutePos(new BlockPos(5, 80, 5));
        List<ChunkPos> forcedChunks1 = forceAreaChunksIfAbsent(level, origin, 3);
        Vec3 targetCenter = new Vec3(
                origin.getX() + 0.5, origin.getY() + 0.5, origin.getZ() + 0.5);
        ServerSubLevel station = ShipyardStructureSpawner.spawnStructure(
                level, templateById, targetCenter, "space_station");
        try {
            helper.assertTrue(station != null && !station.isRemoved(), "Spawned space station must be active");
            helper.assertTrue(station.getSelfMassTracker() != null && station.getSelfMassTracker().getMass() > 500.0,
                    "Spawned space station must have physical mass, got "
                            + (station.getSelfMassTracker() != null ? station.getSelfMassTracker().getMass() : 0.0));

            BoundingBox3ic box = station.getPlot().getBoundingBox();
            Vector3d plotGeoCenter = new Vector3d(
                    (box.minX() + box.maxX() + 1) * 0.5,
                    (box.minY() + box.maxY() + 1) * 0.5,
                    (box.minZ() + box.maxZ() + 1) * 0.5
            );
            Vector3d worldCenter = station.logicalPose().transformPosition(plotGeoCenter, new Vector3d());
            helper.assertTrue(worldCenter.distance(targetCenter.x, targetCenter.y, targetCenter.z) < 1e-4,
                    "Space station geometric center must match spawn coordinate " + targetCenter + ", got " + worldCenter);

            int solidCount = readSolidCount(station.getHeatMapManager());
            helper.assertTrue(solidCount == 1151, "Expected 1151 solid blocks in space station, got " + solidCount);

            for (int i = 0; i < 30; i++) {
                container.tick();
            }
            helper.assertTrue(!station.isRemoved(), "Space station must remain alive after ticking");
            helper.assertTrue(countActiveSubLevels(container) == baseCount + 1,
                    "Space station must remain 1 intact SubLevel (no spurious split across diagonal parts), delta="
                            + (countActiveSubLevels(container) - baseCount));
            helper.succeed();
        } finally {
            if (station != null && !station.isRemoved()) {
                if (ShipyardManager.getShip(station.getUniqueId()) != null) {
                    ShipyardLifecycleHelper.fullyRemoveSubLevel(station, level);
                } else {
                    container.removeSubLevel(station, SubLevelRemovalReason.REMOVED);
                }
            }
            container.processSubLevelRemovals();
            releaseForcedChunks(level, forcedChunks1);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 160)
    public static void testPlotLightingOnSpawnAssemblyAndLiveEdits(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        container.processSubLevelRemovals();

        var template = ShipyardStructureSpawner.resolveStructureTemplate(
                level, ShipyardStructureSpawner.AD_ASTRA_SPACE_STATION);
        helper.assertTrue(template != null, "ad_astra:space_station template must exist");

        BlockPos stationPos = helper.absolutePos(new BlockPos(5, 80, 5));
        List<ChunkPos> forcedChunks2 = forceAreaChunksIfAbsent(level, stationPos, 3);
        ServerSubLevel station = ShipyardStructureSpawner.spawnStructure(
                level,
                template,
                new Vec3(stationPos.getX() + 0.5, stationPos.getY() + 0.5, stationPos.getZ() + 0.5),
                "lit_station"
        );
        ServerSubLevel assembled = null;
        try {
            helper.assertTrue(station != null && !station.isRemoved(), "Spawned space station must be active");
            var stationPlot = station.getPlot();
            var stationLight = stationPlot.getLightEngine().getLayerListener(LightLayer.BLOCK);

            int checkedEmitters = 0;
            int litOpenNeighbors = 0;
            var plotAccessor = stationPlot.getEmbeddedLevelAccessor();
            for (var holder : stationPlot.getLoadedChunks()) {
                var chunk = holder.getChunk();
                helper.assertTrue(chunk != null && chunk.isLightCorrect(), "Every station plot chunk must have isLightCorrect == true");
                var bb = stationPlot.getBoundingBox();
                var cp = chunk.getPos();
                int minX = Math.max(bb.minX(), cp.getMinBlockX());
                int maxX = Math.min(bb.maxX(), cp.getMaxBlockX());
                int minZ = Math.max(bb.minZ(), cp.getMinBlockZ());
                int maxZ = Math.min(bb.maxZ(), cp.getMaxBlockZ());
                for (int x = minX; x <= maxX; x++) {
                    for (int z = minZ; z <= maxZ; z++) {
                        for (int y = bb.minY(); y <= bb.maxY(); y++) {
                            BlockPos bp = new BlockPos(x, y, z);
                            var state = chunk.getBlockState(bp);
                            if (state.getLightEmission() > 0) {
                                checkedEmitters++;
                                boolean hasAir = false;
                                int bestAdj = 0;
                                for (Direction dir : Direction.values()) {
                                    BlockPos adj = bp.relative(dir);
                                    if (plotAccessor.getBlockState(adj).isAir()) {
                                        hasAir = true;
                                        bestAdj = Math.max(bestAdj, stationLight.getLightValue(adj));
                                    }
                                }
                                if (hasAir) {
                                    litOpenNeighbors++;
                                    helper.assertTrue(bestAdj > 0,
                                            "Exposed emitter at " + bp + " (" + state + ") had zero propagated adjacent air block light after spawn");
                                }
                            }
                        }
                    }
                }
            }
            helper.assertTrue(checkedEmitters > 10 && litOpenNeighbors > 10,
                    "Expected multiple exposed light emitters in space station, emitters=" + checkedEmitters + " litOpen=" + litOpenNeighbors);

            BlockPos shipOrigin = helper.absolutePos(new BlockPos(20, 40, 20));
            level.setBlock(shipOrigin, Blocks.GLOWSTONE.defaultBlockState(), 3);
            level.setBlock(shipOrigin.east(), Blocks.STONE.defaultBlockState(), 3);
            BoundingBox3i bounds = new BoundingBox3i(
                    shipOrigin.getX() - 1, shipOrigin.getY() - 1, shipOrigin.getZ() - 1,
                    shipOrigin.getX() + 3, shipOrigin.getY() + 2, shipOrigin.getZ() + 2
            );
            assembled = SubLevelAssemblyHelper.assembleBlocks(level, shipOrigin, List.of(shipOrigin, shipOrigin.east()), bounds);
            helper.assertTrue(assembled != null && !assembled.isRemoved(), "Assembled ship must be active");

            var shipPlot = assembled.getPlot();
            var shipLight = shipPlot.getLightEngine().getLayerListener(LightLayer.BLOCK);
            BlockPos plotCenter = shipPlot.getCenterBlock();
            BlockPos aboveGlowstone = plotCenter.above();
            int initialAdjLight = shipLight.getLightValue(aboveGlowstone);
            helper.assertTrue(initialAdjLight >= 14,
                    "Assembled ship must have propagated block light above glowstone immediately, got " + initialAdjLight
                            + " at " + aboveGlowstone + " (center=" + level.getBlockState(plotCenter) + ")");

            level.setBlock(plotCenter, Blocks.AIR.defaultBlockState(), 3);
            container.tick();
            int afterRemoveLight = shipLight.getLightValue(aboveGlowstone);
            helper.assertTrue(afterRemoveLight == 0,
                    "Removing glowstone on active plot must clear block light on plot LightEngine, got " + afterRemoveLight);

            boolean placed = level.setBlock(plotCenter, Blocks.GLOWSTONE.defaultBlockState(), 3);
            container.tick();
            int afterAddLight = shipLight.getLightValue(aboveGlowstone);
            helper.assertTrue(afterAddLight >= 14,
                    "Placing glowstone on active plot must propagate block light on plot LightEngine, got " + afterAddLight
                            + " (placed=" + placed + ", state=" + level.getBlockState(plotCenter) + ")");

            helper.succeed();
        } finally {
            if (station != null && !station.isRemoved()) {
                if (ShipyardManager.getShip(station.getUniqueId()) != null) {
                    ShipyardLifecycleHelper.fullyRemoveSubLevel(station, level);
                } else {
                    container.removeSubLevel(station, SubLevelRemovalReason.REMOVED);
                }
            }
            if (assembled != null && !assembled.isRemoved()) {
                if (ShipyardManager.getShip(assembled.getUniqueId()) != null) {
                    ShipyardLifecycleHelper.fullyRemoveSubLevel(assembled, level);
                } else {
                    container.removeSubLevel(assembled, SubLevelRemovalReason.REMOVED);
                }
            }
            container.processSubLevelRemovals();
            releaseForcedChunks(level, forcedChunks2);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void testCommandSpawnedSingleBlockPlaceTwoSideAndBreakMiddleSplitsIntoTwo(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        container.processSubLevelRemovals();
        int baseCount = countActiveSubLevels(container);

        BlockPos origin = helper.absolutePos(new BlockPos(10, 30, 10));
        try {
            var poseA = new Pose3d();
            poseA.position().set(origin.getX() + 0.5, origin.getY() + 0.5, origin.getZ() + 0.5);
            ServerSubLevel shipA = (ServerSubLevel) container.allocateNewSubLevel(poseA);
            shipA.getPlot().newEmptyChunk(shipA.getPlot().getCenterChunk());
            shipA.getPlot().getEmbeddedLevelAccessor().setBlock(BlockPos.ZERO, Blocks.IRON_BLOCK.defaultBlockState(), 3);
            shipA.updateLastPose();

            BlockPos centerA = shipA.getPlot().getCenterBlock();
            level.setBlock(centerA.east(1), Blocks.GOLD_BLOCK.defaultBlockState(), 3);
            level.setBlock(centerA.east(2), Blocks.DIAMOND_BLOCK.defaultBlockState(), 3);
            for (int i = 0; i < 6; i++) {
                container.tick();
            }
            helper.assertTrue(readSolidCount(shipA.getHeatMapManager()) == 3,
                    "Expected solidCount == 3 before middle break in Case A, got " + readSolidCount(shipA.getHeatMapManager()));

            level.destroyBlock(centerA.east(1), false);
            for (int i = 0; i < 20; i++) {
                container.tick();
            }

            int afterA = countActiveSubLevels(container);
            helper.assertTrue(afterA == baseCount + 2,
                    "Case A must leave 2 independent SubLevels after middle break, delta=" + (afterA - baseCount));
            for (SubLevel s : container.getAllSubLevels()) {
                if (s instanceof ServerSubLevel ssl && !ssl.isRemoved()
                        && ssl.logicalPose().position().distanceSquared(origin.getX(), origin.getY(), origin.getZ()) < 64.0 * 64.0) {
                    helper.assertTrue(ssl.getSelfMassTracker() != null && ssl.getSelfMassTracker().getMass() > 0.0,
                            "Split piece missing mass: " + ssl.getUniqueId());
                    helper.assertTrue(readSolidCount(ssl.getHeatMapManager()) == 1,
                            "Split piece expected solidCount == 1, got " + readSolidCount(ssl.getHeatMapManager()));
                }
            }

            removeNearbySubLevels(container, origin);
            var poseB = new Pose3d();
            poseB.position().set(origin.getX() + 0.5, origin.getY() + 0.5, origin.getZ() + 0.5);
            ServerSubLevel shipB = (ServerSubLevel) container.allocateNewSubLevel(poseB);
            shipB.getPlot().newEmptyChunk(shipB.getPlot().getCenterChunk());
            shipB.getPlot().getEmbeddedLevelAccessor().setBlock(BlockPos.ZERO, Blocks.IRON_BLOCK.defaultBlockState(), 3);
            shipB.updateLastPose();

            BlockPos centerB = shipB.getPlot().getCenterBlock();
            level.setBlock(centerB.west(1), Blocks.GOLD_BLOCK.defaultBlockState(), 3);
            level.setBlock(centerB.east(1), Blocks.DIAMOND_BLOCK.defaultBlockState(), 3);
            for (int i = 0; i < 6; i++) {
                container.tick();
            }
            helper.assertTrue(readSolidCount(shipB.getHeatMapManager()) == 3,
                    "Expected solidCount == 3 before center break in Case B, got " + readSolidCount(shipB.getHeatMapManager()));

            level.destroyBlock(centerB, false);
            for (int i = 0; i < 20; i++) {
                container.tick();
            }

            int afterB = countActiveSubLevels(container);
            helper.assertTrue(afterB == baseCount + 2,
                    "Case B must leave 2 independent SubLevels after center break, delta=" + (afterB - baseCount));
            helper.succeed();
        } finally {
            removeNearbySubLevels(container, origin);
        }
    }

    // регрессия: /sable spawn block и спавн ad_astra:space_station + откол блока посередине
    @GameTest(template = "empty", timeoutTicks = 160)
    public static void testSpaceStationSplitsAndSableSpawnBlockWorks(GameTestHelper helper) {
        ServerLevel overworld = helper.getLevel();
        ServerLevel space = overworld.getServer().getLevel(SpaceUtil.SPACE);
        ServerLevel targetLevel = space != null ? space : overworld;
        ServerSubLevelContainer targetContainer = SubLevelContainer.getContainer(targetLevel);
        if (targetContainer == null) {
            helper.fail("Target SubLevelContainer missing");
            return;
        }

        StructureTemplate stationTemplate =
                ShipyardStructureSpawner.resolveStructureTemplate(
                        targetLevel, ShipyardStructureSpawner.AD_ASTRA_SPACE_STATION);
        if (stationTemplate == null) {
            helper.fail("ad_astra:space_station template must resolve");
            return;
        }

        List<ServerSubLevel> spawned = new ArrayList<>();
        List<ChunkPos> forcedChunks = List.of();
        try {
            BlockPos testOrigin = helper.absolutePos(new BlockPos(10, 120, 10));
            Vec3 stationSpawnPos = space != null
                    ? new Vec3(5000.0, 500.0, 5000.0)
                    : new Vec3(testOrigin.getX() + 0.5, testOrigin.getY() + 0.5, testOrigin.getZ() + 0.5);
            if (targetLevel == overworld) {
                forcedChunks = forceAreaChunksIfAbsent(overworld, BlockPos.containing(stationSpawnPos), 4);
            }
            ServerSubLevel station = ShipyardStructureSpawner.spawnStructure(
                    targetLevel, stationTemplate, stationSpawnPos, "station_test");
            helper.assertTrue(station != null && !station.isRemoved(), "Space station must spawn cleanly");
            spawned.add(station);

            int countBeforeBlockCmd = countActiveSubLevels(targetContainer);
            var server = targetLevel.getServer();
            Vec3 blockSpawnPos = stationSpawnPos.add(40.0, 0.0, 0.0);
            CommandSourceStack source = server.createCommandSourceStack()
                    .withLevel(targetLevel)
                    .withPosition(blockSpawnPos)
                    .withPermission(4);
            int cmdResult;
            try {
                cmdResult = server.getCommands().getDispatcher()
                        .execute("sable spawn block minecraft:glowstone", source);
            } catch (CommandSyntaxException e) {
                helper.fail("/sable spawn block threw CommandSyntaxException: " + e.getMessage());
                return;
            }
            helper.assertTrue(cmdResult > 0, "/sable spawn block minecraft:glowstone must succeed");
            int countAfterBlockCmd = countActiveSubLevels(targetContainer);
            helper.assertTrue(countAfterBlockCmd == countBeforeBlockCmd + 1,
                    "Expected +1 sublevel from /sable spawn block, got " + (countAfterBlockCmd - countBeforeBlockCmd));

            ServerSubLevel glowBlock = null;
            for (SubLevel s : targetContainer.getAllSubLevels()) {
                if (s instanceof ServerSubLevel ssl && !ssl.isRemoved() && ssl != station
                        && ssl.logicalPose().position().distanceSquared(blockSpawnPos.x, blockSpawnPos.y, blockSpawnPos.z) < 16.0) {
                    glowBlock = ssl;
                    spawned.add(ssl);
                    break;
                }
            }
            helper.assertTrue(glowBlock != null, "Spawned glowstone sublevel must be registered in targetContainer");

            // находим крайний блок станции и ставим от него цепочку [Anchor]-[Bridge]-[Tip], затем ломаем [Bridge]
            BoundingBox3ic box = station.getPlot().getBoundingBox();
            BlockPos anchor = null;
            for (int y = box.minY(); y <= box.maxY() && anchor == null; y++) {
                for (int z = box.minZ(); z <= box.maxZ() && anchor == null; z++) {
                    BlockPos candidate = new BlockPos(box.maxX(), y, z);
                    if (!targetLevel.getBlockState(candidate).isAir()) {
                        anchor = candidate;
                    }
                }
            }
            helper.assertTrue(anchor != null, "Could not find solid anchor block on maxX edge of space station");

            BlockPos bridge = anchor.east(1);
            BlockPos tip = anchor.east(2);
            targetLevel.setBlock(bridge, Blocks.IRON_BLOCK.defaultBlockState(), 3);
            targetLevel.setBlock(tip, Blocks.IRON_BLOCK.defaultBlockState(), 3);
            for (int i = 0; i < 20; i++) {
                targetContainer.tick();
            }

            int beforeSplit = countActiveSubLevels(targetContainer);
            targetLevel.destroyBlock(bridge, false);
            for (int i = 0; i < 40; i++) {
                targetContainer.tick();
            }

            int afterSplit = countActiveSubLevels(targetContainer);
            helper.assertTrue(afterSplit == beforeSplit + 1,
                    "Expected breaking middle block on space station to split off +1 SubLevel, got delta "
                            + (afterSplit - beforeSplit));

            for (SubLevel s : targetContainer.getAllSubLevels()) {
                if (s instanceof ServerSubLevel ssl && !ssl.isRemoved() && !spawned.contains(ssl)
                        && ssl.logicalPose().position().distanceSquared(stationSpawnPos.x, stationSpawnPos.y, stationSpawnPos.z) < 128.0 * 128.0) {
                    spawned.add(ssl);
                }
            }
            helper.succeed();
        } finally {
            for (ServerSubLevel ssl : spawned) {
                if (ssl != null && !ssl.isRemoved()) {
                    if (ShipyardManager.getRegisteredShips().contains(ssl)) {
                        ShipyardLifecycleHelper.markDisassembling(ssl);
                        ShipyardLifecycleHelper.fullyRemoveSubLevel(ssl, targetLevel);
                        ShipyardLifecycleHelper.unmarkDisassembling(ssl);
                    } else {
                        ssl.getPlot().destroyAllBlocks();
                        targetContainer.removeSubLevel(ssl, SubLevelRemovalReason.REMOVED);
                    }
                }
            }
            targetContainer.processSubLevelRemovals();
            releaseForcedChunks(overworld, forcedChunks);
        }
    }
}
