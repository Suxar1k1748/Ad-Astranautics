package com.ad_astranautics.content.gametest;

import com.ad_astranautics.content.ModBlocks;
import com.ad_astranautics.content.block.entity.SteelEngineBlockEntity;
import com.ad_astranautics.core.config.Config;
import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import com.ad_astranautics.core.util.ShipAerodynamics;
import com.ad_astranautics.core.util.SpaceUtil;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import earth.terrarium.adastra.common.registry.ModFluids;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.EmptyLevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Vector3d;

@GameTestHolder(value = "ad_astranautics")
@PrefixGameTestTemplate(false)
public final class SteelEngineGameTests {

    private SteelEngineGameTests() {}

    private static double solveEarthEquilibrium(int engineCount, double mass) {
        double lo = 0.0;
        double hi = 5000.0;
        for (int i = 0; i < 60; i++) {
            double mid = 0.5 * (lo + hi);
            double thrust = engineCount * SteelEngineBlockEntity.computeThrustAccel(
                    15, SteelEngineBlockEntity.UNLIMITED_SPEED_BPS, mid, 1.0, mass);
            double drag = ShipAerodynamics.computeTotalPlanetaryDecel(
                    mid, 1.0, ShipAerodynamics.EARTH_UNIVERSAL_LINEAR_DRAG, mass);
            if (thrust > drag) {
                lo = mid;
            } else {
                hi = mid;
            }
        }
        return 0.5 * (lo + hi);
    }

    private static double solveSpaceEquilibrium(int engineCount, double mass) {
        double lo = 0.0;
        double hi = 500000.0;
        double dt = 1.0 / 60.0;
        for (int i = 0; i < 60; i++) {
            double mid = 0.5 * (lo + hi);
            double thrust = engineCount * SteelEngineBlockEntity.computeThrustAccel(
                    15, SteelEngineBlockEntity.UNLIMITED_SPEED_BPS, mid, 0.0, mass);
            double dragPerSec = ShipAerodynamics.computeSpaceLinearDecelFraction(mid, mass, dt) * mid / dt;
            if (thrust > dragPerSec) {
                lo = mid;
            } else {
                hi = mid;
            }
        }
        return 0.5 * (lo + hi);
    }

    @GameTest(template = "empty")
    public static void testSteelEngineMultiEngineEarthAndSpaceEquilibria(GameTestHelper helper) {
        double refMass = Config.getEngineReferenceMass();

        double earth1Ref = solveEarthEquilibrium(1, refMass);
        double earth1Light = solveEarthEquilibrium(1, 20.0);
        double earth1Heavy = solveEarthEquilibrium(1, refMass * 4.0);
        helper.assertTrue(Math.abs(earth1Ref - 200.0) < 2.0,
                "1 turbine on Earth at refMass must equilibrate near 200 b/s, got " + earth1Ref);
        helper.assertTrue(Math.abs(earth1Light - 200.0) < 5.0,
                "1 turbine on Earth light ship must stay near 200 b/s, got " + earth1Light);
        helper.assertTrue(earth1Heavy > 50.0 && earth1Heavy < 140.0,
                "1 turbine on heavy ship (4x refMass) must slow significantly on Earth, got " + earth1Heavy);

        double earth2Ref = solveEarthEquilibrium(2, refMass);
        double earth4Ref = solveEarthEquilibrium(4, refMass);
        helper.assertTrue(earth2Ref > earth1Ref + 80.0,
                "2 turbines on Earth must outrun 1 turbine (got " + earth2Ref + " vs " + earth1Ref + ")");
        helper.assertTrue(earth4Ref > earth2Ref + 110.0,
                "4 turbines on Earth must outrun 2 turbines (got " + earth4Ref + " vs " + earth2Ref + ")");

        double space1Ref = solveSpaceEquilibrium(1, refMass);
        double space2Ref = solveSpaceEquilibrium(2, refMass);
        double space4Ref = solveSpaceEquilibrium(4, refMass);
        double space1Heavy = solveSpaceEquilibrium(1, refMass * 10.0);
        helper.assertTrue(space1Ref >= 2600.0 && space1Ref <= 3600.0,
                "1 Tier-1 turbine in space at refMass must cruise near ~3,000 b/s, got " + space1Ref);
        helper.assertTrue(space2Ref > space1Ref + 400.0,
                "2 turbines in space must outrun 1 turbine (" + space2Ref + " vs " + space1Ref + ")");
        helper.assertTrue(space4Ref > space2Ref + 400.0 && space4Ref < 15000.0,
                "4 Tier-1 turbines in space must keep stacking smoothly below Tier-2/4 range, got " + space4Ref);
        helper.assertTrue(space1Heavy < space1Ref - 500.0,
                "Heavy ship with 1 turbine in space must be slower than reference mass (" + space1Heavy + " vs " + space1Ref + ")");

        double accelBelow = SteelEngineBlockEntity.computeThrustAccel(10, 100, 60.0, 0.0, refMass);
        double accelAtCap = SteelEngineBlockEntity.computeThrustAccel(10, 100, 66.7, 0.0, refMass);
        helper.assertTrue(accelBelow > 10.0, "Governor 100 at p10 must push when below ~66.67 b/s, got " + accelBelow);
        helper.assertTrue(accelAtCap == 0.0, "Governor 100 at p10 must stop pushing above ~66.67 b/s, got " + accelAtCap);

        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void testSteelEngineSpeedDialAndRecipeRegistration(GameTestHelper helper) {
        BlockPos relPos = new BlockPos(1, 2, 1);
        BlockState state = ModBlocks.STEEL_ENGINE.get().defaultBlockState()
                .setValue(ModBlocks.SteelEngineBlock.FACING, Direction.NORTH)
                .setValue(ModBlocks.SteelEngineBlock.POWER, 10);
        helper.setBlock(relPos, state);
        SteelEngineBlockEntity be = (SteelEngineBlockEntity) helper.getBlockEntity(relPos);
        helper.assertTrue(be != null, "SteelEngineBlockEntity must exist");

        helper.assertTrue(be.getSpeedLimitBps() == SteelEngineBlockEntity.UNLIMITED_SPEED_BPS,
                "Default speed dial must be MAX (unlimited physics), got " + be.getSpeedLimitBps());
        be.setSpeedLimitBps(100);
        helper.assertTrue(be.getSpeedLimitBps() == 100, "Updated fine speed limit must be 100 b/s, got " + be.getSpeedLimitBps());
        be.setSpeedLimitBps(1500);
        helper.assertTrue(be.getSpeedLimitBps() == 1500, "Updated coarse speed limit must be 1500 b/s, got " + be.getSpeedLimitBps());

        CompoundTag legacyTag = new CompoundTag();
        legacyTag.putDouble("FuelRemainder", 0.5);
        be.loadWithComponents(legacyTag, helper.getLevel().registryAccess());
        helper.assertTrue(be.getSpeedLimitBps() == SteelEngineBlockEntity.UNLIMITED_SPEED_BPS,
                "Legacy NBT load must default speed dial to MAX, got " + be.getSpeedLimitBps());

        var recipe = helper.getLevel().getRecipeManager().byKey(
                ResourceLocation.fromNamespaceAndPath("ad_astranautics", "mechanical_crafting/steel_engine"));
        helper.assertTrue(recipe.isPresent(), "mechanical_crafting/steel_engine recipe must load without ingredient errors");

        double midFuel = SteelEngineBlockEntity.computeFuelRatePerSec(15, SteelEngineBlockEntity.MID_SPEED_NOTCH);
        double minFuel = SteelEngineBlockEntity.computeFuelRatePerSec(15, SteelEngineBlockEntity.MIN_SPEED_NOTCH);
        double maxFuel = SteelEngineBlockEntity.computeFuelRatePerSec(15, SteelEngineBlockEntity.MAX_SPEED_NOTCH);
        double midLowRedstoneFuel = SteelEngineBlockEntity.computeFuelRatePerSec(5, SteelEngineBlockEntity.MID_SPEED_NOTCH);
        helper.assertTrue(Math.abs(midFuel - 10.0) < 1e-4, "Mid-dial fuel burn at p15 must match 10.0 mB/s, got " + midFuel);
        helper.assertTrue(Math.abs(minFuel - 2.0) < 1e-4, "Min-dial (5 b/s) fuel burn at p15 must be 2.0 mB/s, got " + minFuel);
        helper.assertTrue(Math.abs(maxFuel - 20.0) < 1e-4, "MAX-dial fuel burn at p15 must be 20.0 mB/s, got " + maxFuel);
        helper.assertTrue(midLowRedstoneFuel < midFuel * 0.25, "Lower redstone power must sharply cut fuel burn, got " + midLowRedstoneFuel);

        float minFlame = SteelEngineBlockEntity.getFlameLength(15, SteelEngineBlockEntity.MIN_SPEED_NOTCH);
        float midFlame = SteelEngineBlockEntity.getFlameLength(15, SteelEngineBlockEntity.MID_SPEED_NOTCH);
        float maxFlame = SteelEngineBlockEntity.getFlameLength(15, SteelEngineBlockEntity.MAX_SPEED_NOTCH);
        helper.assertTrue(minFlame < midFlame && midFlame < maxFlame && Math.abs(maxFlame - SteelEngineBlockEntity.MAX_FLAME_LENGTH) < 1e-4,
                "Flame length must increase with dial (" + minFlame + " < " + midFlame + " < " + maxFlame + ")");

        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void testSteelEngineShipRaycastDoesNotLoadPhantomShipyardChunks(GameTestHelper helper) {
        ServerLevel space = helper.getLevel().getServer().getLevel(SpaceUtil.SPACE);
        ServerLevel shipyard = ShipyardManager.getShipyardLevel(helper.getLevel().getServer());
        ServerLevel targetLevel = space != null ? space : helper.getLevel();
        ServerLevel blockLevel = shipyard != null ? shipyard : targetLevel;

        SubLevelContainer container = SubLevelContainer.getContainer(targetLevel);
        if (!(container instanceof ServerSubLevelContainer levelContainer)) {
            helper.fail("Target SubLevelContainer missing");
            return;
        }

        int farChunkX = 196_961;
        int farChunkZ = -660_704;
        if (shipyard != null) {
            ChunkAccess farShipyard = shipyard.getChunkSource().getChunk(farChunkX, farChunkZ, ChunkStatus.FULL, true);
            helper.assertTrue(farShipyard instanceof EmptyLevelChunk,
                    "Non-plot shipyard chunk load must return virtual EmptyLevelChunk, got " + farShipyard);
        }
        if (space != null) {
            ChunkAccess farSpace = space.getChunkSource().getChunk(farChunkX, farChunkZ, ChunkStatus.STRUCTURE_STARTS, true);
            helper.assertTrue(farSpace instanceof EmptyLevelChunk,
                    "Non-plot space STRUCTURE_STARTS chunk load must return virtual EmptyLevelChunk, got " + farSpace);
        }

        var anchor = helper.absolutePos(BlockPos.ZERO);
        Pose3d pose = new Pose3d();
        pose.position().set(anchor.getX() + 0.5, 220.0, anchor.getZ() + 0.5);
        ServerSubLevel ship = (ServerSubLevel) levelContainer.allocateNewSubLevel(pose);
        try {
            var plot = ship.getPlot();
            var centerChunk = plot.getCenterChunk();
            plot.newEmptyChunk(centerChunk);
            BlockPos enginePos = centerChunk.getMiddleBlockPosition(132);
            BlockPos enginePos2 = enginePos.east(1);
            BlockPos armorPos = enginePos.south(1);
            blockLevel.setBlock(armorPos, Blocks.IRON_BLOCK.defaultBlockState(), 3);
            blockLevel.setBlock(enginePos.above(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
            blockLevel.setBlock(enginePos2.above(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
            BlockState engineState = ModBlocks.STEEL_ENGINE.get().defaultBlockState()
                    .setValue(ModBlocks.SteelEngineBlock.FACING, Direction.NORTH)
                    .setValue(ModBlocks.SteelEngineBlock.POWER, 15);
            blockLevel.setBlock(enginePos, engineState, 3);
            blockLevel.setBlock(enginePos2, engineState, 3);

            SteelEngineBlockEntity engine1 = blockLevel.getBlockEntity(enginePos) instanceof SteelEngineBlockEntity be ? be : null;
            SteelEngineBlockEntity engine2 = blockLevel.getBlockEntity(enginePos2) instanceof SteelEngineBlockEntity be ? be : null;
            if (engine1 != null && engine2 != null) {
                engine1.getTank().fill(new FluidStack(ModFluids.FUEL.get(), 1000), IFluidHandler.FluidAction.EXECUTE);
                engine2.getTank().fill(new FluidStack(ModFluids.FUEL.get(), 1000), IFluidHandler.FluidAction.EXECUTE);
                engine1.setSpeedLimitBps(100);
                engine2.setSpeedLimitBps(100);
                var physSystem = SubLevelPhysicsSystem.require(targetLevel);
                var pipeline = physSystem.getPipeline();
                if (pipeline != null) {
                    pipeline.add(ship, ship.logicalPose());
                }
                ship.buildMassTracker();
                int beforeChunks = blockLevel.getChunkSource().getLoadedChunksCount();
                for (int i = 0; i < 10; i++) {
                    engine1.tick();
                    engine2.tick();
                    levelContainer.tick();
                    physSystem.tick(levelContainer);
                }
                int afterChunks = blockLevel.getChunkSource().getLoadedChunksCount();
                helper.assertTrue(afterChunks <= beforeChunks,
                        "SteelEngine raycast must not allocate phantom chunks (" + beforeChunks + " -> " + afterChunks + ")");
                helper.assertTrue(blockLevel.getChunkSource().getChunkNow(farChunkX, farChunkZ) == null,
                        "Raycast on moving ship must never load chunk at astronomical world coords in blockLevel");
                if (pipeline != null && physSystem.getPhysicsHandle(ship) != null) {
                    var vel = pipeline.getLinearVelocity(ship, new Vector3d());
                    double mass = ship.getMassTracker() != null ? ship.getMassTracker().getMass() : -1.0;
                    helper.assertTrue(vel.length() > 0.1 && vel.length() <= 105.0,
                            "Active dual SteelEngines must impart physical thrust capped by dial (100 b/s), got speed="
                                    + vel.length() + ", fuel1=" + engine1.getFluidAmount()
                                    + ", fuel2=" + engine2.getFluidAmount() + ", mass=" + mass
                                    + ", spaceCruiseCfg=" + Config.getEngineSpaceMaxSpeed());
                }
            } else {
                helper.fail("Failed to create SteelEngineBlockEntities in ship plot");
                return;
            }
        } finally {
            if (!ship.isRemoved() && ship.getPlot() != null && ship.getPlot().plotPos != null) {
                var origin = levelContainer.getOrigin();
                levelContainer.removeSubLevel(ship.getPlot().plotPos.x - origin.x, ship.getPlot().plotPos.z - origin.y,
                        SubLevelRemovalReason.REMOVED);
            }
            levelContainer.processSubLevelRemovals();
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void testSteelEngineShipSymmetryAndOrientationProbe(GameTestHelper helper) {
        ServerLevel space = helper.getLevel().getServer().getLevel(SpaceUtil.SPACE);
        ServerLevel shipyard = ShipyardManager.getShipyardLevel(helper.getLevel().getServer());
        ServerLevel targetLevel = space != null ? space : helper.getLevel();
        ServerLevel blockLevel = shipyard != null ? shipyard : targetLevel;

        if (!(SubLevelContainer.getContainer(targetLevel) instanceof ServerSubLevelContainer levelContainer)) {
            helper.fail("Target SubLevelContainer missing");
            return;
        }

        var anchor = helper.absolutePos(BlockPos.ZERO);
        Pose3d pose = new Pose3d();
        pose.position().set(anchor.getX() + 0.5, 220.0, anchor.getZ() + 0.5);

        pose.orientation().rotationY(Math.PI * 0.5);
        ServerSubLevel ship = (ServerSubLevel) levelContainer.allocateNewSubLevel(pose);
        try {
            var plot = ship.getPlot();
            var centerChunk = plot.getCenterChunk();
            plot.newEmptyChunk(centerChunk);
            BlockPos centerPos = centerChunk.getMiddleBlockPosition(132);
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    blockLevel.setBlock(centerPos.offset(dx, 0, dz), Blocks.IRON_BLOCK.defaultBlockState(), 3);
                }
            }
            BlockPos engPos = centerPos.above(1);
            blockLevel.setBlock(engPos.above(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
            blockLevel.setBlock(engPos, ModBlocks.STEEL_ENGINE.get().defaultBlockState()
                    .setValue(ModBlocks.SteelEngineBlock.FACING, Direction.NORTH)
                    .setValue(ModBlocks.SteelEngineBlock.POWER, 15), 3);

            SteelEngineBlockEntity engine = (SteelEngineBlockEntity) blockLevel.getBlockEntity(engPos);
            engine.getTank().fill(new FluidStack(ModFluids.FUEL.get(), 1000), IFluidHandler.FluidAction.EXECUTE);

            var physSystem = SubLevelPhysicsSystem.require(targetLevel);
            var pipeline = physSystem.getPipeline();
            ship.buildMassTracker();
            pipeline.add(ship, ship.logicalPose());

            var com = ship.getMassTracker().getCenterOfMass();
            for (int i = 0; i < 10; i++) {
                engine.tick();
                levelContainer.tick();
                physSystem.tick(levelContainer);
            }
            var lin = pipeline.getLinearVelocity(ship, new Vector3d());
            var ang = pipeline.getAngularVelocity(ship, new Vector3d());

            helper.assertTrue(Math.abs(lin.x) > Math.abs(lin.z) * 5.0,
                    "90-deg rotated ship firing local NORTH must move cleanly along rotated world X axis! linVel=" + lin + " angVel=" + ang + " com=" + com);
            helper.assertTrue(ang.length() < 0.05,
                    "Deck-height turbine within gimbal trim deadzone must fly straight with zero unwanted spin, got angVel=" + ang);
        } finally {
            if (!ship.isRemoved() && ship.getPlot() != null && ship.getPlot().plotPos != null) {
                var origin = levelContainer.getOrigin();
                levelContainer.removeSubLevel(ship.getPlot().plotPos.x - origin.x, ship.getPlot().plotPos.z - origin.y,
                        SubLevelRemovalReason.REMOVED);
            }
            levelContainer.processSubLevelRemovals();
        }
        helper.succeed();
    }
}
