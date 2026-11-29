package com.ad_astranautics.fixes.gametest;

import com.ad_astranautics.content.ModBlocks;
import com.ad_astranautics.content.block.entity.SteelEngineBlockEntity;
import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import com.ad_astranautics.core.sable.shipyard.SpaceBlockSpawner;
import com.ad_astranautics.core.util.SpaceUtil;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.fluids.pump.PumpBlock;
import com.simibubi.create.content.fluids.pump.PumpBlockEntity;
import com.simibubi.create.content.fluids.tank.CreativeFluidTankBlockEntity;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity;
import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.physics.constraint.ConstraintJointAxis;
import dev.ryanhcode.sable.api.physics.constraint.FreeConstraintConfiguration;
import dev.ryanhcode.sable.api.physics.constraint.PhysicsConstraintHandle;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import earth.terrarium.adastra.common.registry.ModFluids;
import com.ad_astranautics.fixes.mixin.simulated.DockingConnectorBlockEntityAccessor;
import dev.simulated_team.simulated.content.blocks.docking_connector.DockingConnectorBlock;
import dev.simulated_team.simulated.content.blocks.docking_connector.DockingConnectorBlockEntity;
import dev.simulated_team.simulated.content.blocks.docking_connector.DockingConnectorPair;
import dev.simulated_team.simulated.index.SimBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.decoration.Painting;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.sublevel.ticket.SubLevelLoadingTicketType;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.Pose3d;
import java.util.Locale;
import net.minecraft.util.Unit;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

@GameTestHolder("ad_astranautics")
@PrefixGameTestTemplate(false)
public final class CreateAndPhysicsFreezeGameTests {

    private static final Logger LOGGER = LoggerFactory.getLogger("AdAstranautics/CreateTest");

    private CreateAndPhysicsFreezeGameTests() {}

    @GameTest(template = "empty", batch = "stress_benchmark", timeoutTicks = 200)
    public static void testCreateKineticsAndPumpOnSpaceShipyard(GameTestHelper helper) {
        ServerLevel overworld = helper.getLevel();
        ServerLevel space = overworld.getServer().getLevel(SpaceUtil.SPACE);
        ServerLevel targetLevel = space != null ? space : overworld;
        ServerLevel shipyard = ShipyardManager.getShipyardLevel(overworld.getServer());
        ServerLevel blockLevel = shipyard != null ? shipyard : targetLevel;
        var containerRaw = SubLevelContainer.getContainer(targetLevel);
        if (!(containerRaw instanceof ServerSubLevelContainer targetContainer)) {
            helper.fail("Target container missing");
            return;
        }
        SubLevelPhysicsSystem physics = SubLevelPhysicsSystem.require(targetLevel);

        ServerSubLevel ship = null;
        try {
            if (shipyard != null) {
                ship = SpaceBlockSpawner.spawnPhysicsBlock(targetLevel, new Vec3(-1_405_400.0, 20_240.0, 10_949_300.0), Blocks.GLOWSTONE.defaultBlockState());
            } else {
                BlockPos anchor = helper.absolutePos(new BlockPos(5, 320, 5));
                targetLevel.setBlock(anchor, Blocks.GLOWSTONE.defaultBlockState(), 3);
                ship = SubLevelAssemblyHelper.assembleBlocks(
                        targetLevel, anchor, List.of(anchor),
                        new BoundingBox3i(
                                anchor.getX(), anchor.getY(), anchor.getZ(),
                                anchor.getX(), anchor.getY(), anchor.getZ()));
            }
            helper.assertTrue(ship != null, "Failed to spawn ship");

            BlockPos c = ship.getPlot().getCenterBlock();
            BlockPos tankPos = c.offset(0, 1, 0);
            BlockPos pumpPos = c.offset(1, 1, 0);
            BlockPos enginePos = c.offset(2, 1, 0);
            BlockPos cogPos = c.offset(1, 2, 0);
            BlockPos motorPos = c.offset(2, 2, 0);

            blockLevel.setBlock(c.offset(1, 0, 0), Blocks.GLOWSTONE.defaultBlockState(), 3);
            blockLevel.setBlock(c.offset(2, 0, 0), Blocks.GLOWSTONE.defaultBlockState(), 3);
            blockLevel.setBlock(tankPos, AllBlocks.CREATIVE_FLUID_TANK.getDefaultState(), 3);
            blockLevel.setBlock(pumpPos, AllBlocks.MECHANICAL_PUMP.getDefaultState().setValue(PumpBlock.FACING, Direction.EAST), 3);
            blockLevel.setBlock(enginePos, ModBlocks.STEEL_ENGINE.get().defaultBlockState()
                    .setValue(ModBlocks.SteelEngineBlock.FACING, Direction.EAST)
                    .setValue(ModBlocks.SteelEngineBlock.POWER, 15), 3);
            blockLevel.setBlock(cogPos, AllBlocks.COGWHEEL.getDefaultState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.X), 3);
            blockLevel.setBlock(motorPos, AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(DirectionalKineticBlock.FACING, Direction.WEST), 3);

            if (blockLevel.getBlockEntity(tankPos) instanceof CreativeFluidTankBlockEntity tankBe) {
                tankBe.getTankInventory().setFluid(new FluidStack(ModFluids.FUEL.get(), 4000));
                tankBe.setChanged();
                tankBe.sendData();
            } else {
                helper.fail("Missing CreativeFluidTankBlockEntity at " + tankPos);
                return;
            }

            for (int t = 0; t < 40; t++) {
                blockLevel.tick(() -> true);
                if (targetLevel != blockLevel) {
                    targetLevel.tick(() -> true);
                }
                ShipyardManager.tick(overworld.getServer());
            }

            CreativeMotorBlockEntity motor = blockLevel.getBlockEntity(motorPos) instanceof CreativeMotorBlockEntity m ? m : null;
            KineticBlockEntity cog = blockLevel.getBlockEntity(cogPos) instanceof KineticBlockEntity k ? k : null;
            PumpBlockEntity pump = blockLevel.getBlockEntity(pumpPos) instanceof PumpBlockEntity p ? p : null;
            SteelEngineBlockEntity engine = blockLevel.getBlockEntity(enginePos) instanceof SteelEngineBlockEntity e ? e : null;

            LOGGER.info("Create diagnostics after 40 ticks ({}): motorSpeed={}, cogSpeed={}, pumpSpeed={}, engineFuel={}, shipPos={}, vel={}",
                    blockLevel.dimension().location(),
                    motor != null ? motor.getSpeed() : -999,
                    cog != null ? cog.getSpeed() : -999,
                    pump != null ? pump.getSpeed() : -999,
                    engine != null ? engine.getFluidAmount() : -999,
                    ship.logicalPose().position(),
                    ship.latestLinearVelocity);

            if (motor == null || Math.abs(motor.getSpeed()) < 1f) {
                helper.fail("CreativeMotor did not activate on plot! speed=" + (motor != null ? motor.getSpeed() : "null"));
                return;
            }
            if (cog == null || Math.abs(cog.getSpeed()) < 1f) {
                helper.fail("Cogwheel did not receive speed from CreativeMotor on plot! cogSpeed=" + (cog != null ? cog.getSpeed() : "null"));
                return;
            }
            if (pump == null || Math.abs(pump.getSpeed()) < 1f) {
                helper.fail("MechanicalPump did not receive speed from Cogwheel on plot! pumpSpeed=" + (pump != null ? pump.getSpeed() : "null"));
                return;
            }
            if (engine == null || engine.getFluidAmount() <= 0) {
                helper.fail("MechanicalPump did not pump fuel into SteelEngine on plot! fuel=" + (engine != null ? engine.getFluidAmount() : "null"));
                return;
            }

            motor.generatedSpeed.setValue(97);
            for (int t = 0; t < 20; t++) {
                blockLevel.tick(() -> true);
                if (targetLevel != blockLevel) {
                    targetLevel.tick(() -> true);
                }
            }
            LOGGER.info("After RPM=97: motorSpeed={}, cogSpeed={}, pumpSpeed={}", motor.getSpeed(), cog.getSpeed(), pump.getSpeed());
            helper.assertTrue(Math.abs(Math.abs(pump.getSpeed()) - 97f) < 1f, "Pump speed should update to 97, got " + pump.getSpeed());
            helper.succeed();
        } finally {
            if (ship != null && !ship.isRemoved() && ship.getPlot() != null && ship.getPlot().plotPos != null) {
                var origin = targetContainer.getOrigin();
                targetContainer.removeSubLevel(ship.getPlot().plotPos.x - origin.x, ship.getPlot().plotPos.z - origin.y, SubLevelRemovalReason.REMOVED);
            }
            targetContainer.processSubLevelRemovals();
        }
    }

    @GameTest(template = "empty", batch = "stress_benchmark", timeoutTicks = 240)
    public static void testPhysicsStaffDragCollisionAndSplitInSpace(GameTestHelper helper) {
        ServerLevel overworld = helper.getLevel();
        ServerLevel space = overworld.getServer().getLevel(SpaceUtil.SPACE);
        ServerLevel targetLevel = space != null ? space : overworld;
        ServerLevel shipyard = ShipyardManager.getShipyardLevel(overworld.getServer());
        ServerLevel blockLevel = shipyard != null ? shipyard : targetLevel;
        var containerRaw = SubLevelContainer.getContainer(targetLevel);
        if (!(containerRaw instanceof ServerSubLevelContainer targetContainer)) {
            helper.fail("Target container missing");
            return;
        }
        SubLevelPhysicsSystem physics = SubLevelPhysicsSystem.require(targetLevel);
        PhysicsPipeline pipeline = physics.getPipeline();

        List<ServerSubLevel> created = new ArrayList<>();
        PhysicsConstraintHandle activeConstraint = null;
        try {
            Vec3 base = new Vec3(helper.absolutePos(new BlockPos(4, 10, 4)).getX(), helper.absolutePos(new BlockPos(4, 10, 4)).getY(), helper.absolutePos(new BlockPos(4, 10, 4)).getZ());
            ServerSubLevel shipA;
            ServerSubLevel shipB;
            if (shipyard != null) {
                shipA = SpaceBlockSpawner.spawnPhysicsBlock(targetLevel, base, Blocks.GLOWSTONE.defaultBlockState());
                shipB = SpaceBlockSpawner.spawnPhysicsBlock(targetLevel, base.add(4.0, 0.0, 0.0), Blocks.GLOWSTONE.defaultBlockState());
            } else {
                BlockPos pA = helper.absolutePos(new BlockPos(4, 10, 4));
                BlockPos pB = helper.absolutePos(new BlockPos(8, 10, 4));
                targetLevel.getChunk(pA.getX() >> 4, pA.getZ() >> 4);
                targetLevel.getChunk(pB.getX() >> 4, pB.getZ() >> 4);
                targetLevel.setBlock(pA, Blocks.GLOWSTONE.defaultBlockState(), 3);
                targetLevel.setBlock(pB, Blocks.GLOWSTONE.defaultBlockState(), 3);
                shipA = SubLevelAssemblyHelper.assembleBlocks(
                        targetLevel, pA, List.of(pA),
                        new BoundingBox3i(pA.getX(), pA.getY(), pA.getZ(), pA.getX(), pA.getY(), pA.getZ()));
                shipB = SubLevelAssemblyHelper.assembleBlocks(
                        targetLevel, pB, List.of(pB),
                        new BoundingBox3i(pB.getX(), pB.getY(), pB.getZ(), pB.getX(), pB.getY(), pB.getZ()));
                if (shipA != null) {
                    targetContainer.addForceLoadTicket(shipA, SubLevelLoadingTicketType.COMMAND_FORCED, Unit.INSTANCE);
                }
                if (shipB != null) {
                    targetContainer.addForceLoadTicket(shipB, SubLevelLoadingTicketType.COMMAND_FORCED, Unit.INSTANCE);
                }
            }
            created.add(shipA);
            created.add(shipB);

            BlockPos cA = shipA.getPlot().getCenterBlock();
            blockLevel.setBlock(cA.offset(1, 0, 0), Blocks.GLOWSTONE.defaultBlockState(), 3);
            blockLevel.setBlock(cA.offset(2, 0, 0), Blocks.GLOWSTONE.defaultBlockState(), 3);
            blockLevel.setBlock(cA.offset(0, 1, 0), AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(DirectionalKineticBlock.FACING, Direction.EAST), 3);
            blockLevel.setBlock(cA.offset(1, 1, 0), AllBlocks.MECHANICAL_PUMP.getDefaultState().setValue(PumpBlock.FACING, Direction.NORTH), 3);
            blockLevel.destroyBlock(cA.offset(1, 0, 0), false);

            BlockPos cB = shipB.getPlot().getCenterBlock();
            Vector3d plotAnchorB = new Vector3d(cB.getX() + 0.5, cB.getY() + 0.5, cB.getZ() + 0.5);
            long maxTickNs = 0;

            for (int t = 0; t < 100; t++) {
                long t0 = System.nanoTime();
                if (activeConstraint != null) {
                    activeConstraint.remove();
                    activeConstraint = null;
                }
                if (!shipB.isRemoved()) {
                    double frac = Math.min(1.0, t / 40.0);
                    Vector3d goal = new Vector3d(base.x + 4.0 - 4.2 * frac, base.y + Math.sin(t * 0.2) * 0.3, base.z);
                    Quaterniond ori = new Quaterniond().rotateXYZ(t * 0.05, t * 0.07, 0.0);
                    activeConstraint = pipeline.addConstraint(null, shipB, new FreeConstraintConfiguration(goal, plotAnchorB, ori));
                    if (activeConstraint != null) {
                        for (ConstraintJointAxis axis : ConstraintJointAxis.ANGULAR) {
                            activeConstraint.setMotor(axis, 0.0, 20.0f, 10.0f, false, 0.0);
                        }
                        activeConstraint.setMotor(ConstraintJointAxis.LINEAR_X, 0.0, 20.0f, 10.0f, false, 0.0);
                        activeConstraint.setMotor(ConstraintJointAxis.LINEAR_Y, 0.0, 20.0f, 10.0f, false, 0.0);
                        activeConstraint.setMotor(ConstraintJointAxis.LINEAR_Z, 0.0, 20.0f, 10.0f, false, 0.0);
                    }
                    pipeline.wakeUp(shipB);
                }

                if (shipyard == null && !shipB.isRemoved()) {
                    int bx = ((int) Math.floor(shipB.logicalPose().position().x())) >> 4;
                    int bz = ((int) Math.floor(shipB.logicalPose().position().z())) >> 4;
                    for (int dx = -1; dx <= 1; dx++) {
                        for (int dz = -1; dz <= 1; dz++) {
                            targetLevel.getChunk(bx + dx, bz + dz);
                        }
                    }
                }
                blockLevel.tick(() -> true);
                if (targetLevel != blockLevel) {
                    targetLevel.tick(() -> true);
                }
                ShipyardManager.tick(overworld.getServer());

                long dt = System.nanoTime() - t0;
                if (dt > maxTickNs) {
                    maxTickNs = dt;
                }
            }

            if (activeConstraint != null) {
                activeConstraint.remove();
                activeConstraint = null;
            }

            if (!shipB.isRemoved() && blockLevel.getChunkSource().getChunkNow(cB.getX() >> 4, cB.getZ() >> 4) != null) {
                blockLevel.destroyBlock(cB, false);
            }
            for (int t = 0; t < 20; t++) {
                blockLevel.tick(() -> true);
                if (targetLevel != blockLevel) {
                    targetLevel.tick(() -> true);
                }
                ShipyardManager.tick(overworld.getServer());
            }

            double maxMs = maxTickNs / 1_000_000.0;
            LOGGER.info("PhysicsStaff drag+collision+split+destroy max tick = {} ms, activeSubLevels={}",
                    String.format(Locale.ROOT, "%.3f", maxMs),
                    targetContainer.getAllSubLevels().size());
            helper.assertTrue(maxMs < 250.0, "Tick spiked excessively: " + maxMs + " ms");
            helper.succeed();
        } finally {
            if (activeConstraint != null) {
                activeConstraint.remove();
            }
            for (ServerSubLevel sl : List.copyOf(targetContainer.getAllSubLevels())) {
                if (sl != null && !sl.isRemoved() && sl.getPlot() != null && sl.getPlot().plotPos != null) {
                    if (created.contains(sl) || sl.logicalPose().position().distanceSquared(helper.absolutePos(new BlockPos(5, 320, 5)).getX(), 320.0, helper.absolutePos(new BlockPos(5, 320, 5)).getZ()) < 100.0 * 100.0) {
                        var origin = targetContainer.getOrigin();
                        targetContainer.removeSubLevel(sl.getPlot().plotPos.x - origin.x, sl.getPlot().plotPos.z - origin.y, SubLevelRemovalReason.REMOVED);
                    }
                }
            }
            targetContainer.processSubLevelRemovals();
        }
    }

    @GameTest(template = "empty", batch = "stress_benchmark", timeoutTicks = 120)
    public static void testRawRapierEmptySpaceCollisionAndFreeJoint(GameTestHelper helper) {
        try {
            Class<?> rapier = Class.forName("dev.ryanhcode.sable.physics.impl.rapier.Rapier3D");
            var init = rapier.getDeclaredMethod("initialize", double.class, double.class, double.class, double.class);
            var addSub = rapier.getDeclaredMethod("createSubLevel", long.class, int.class, double[].class);
            var addChunk = rapier.getDeclaredMethod("addChunk", long.class, int.class, int.class, int.class, int[].class, boolean.class, int.class);
            var updateBounds = rapier.getDeclaredMethod("setLocalBounds", long.class, int.class, int.class, int.class, int.class, int.class, int.class, int.class);
            var setCom = rapier.getDeclaredMethod("setCenterOfMass", long.class, int.class, double.class, double.class, double.class);
            var setMass = rapier.getDeclaredMethod("setMassProperties", long.class, int.class, double.class, double[].class, double[].class);
            var addGeneric = rapier.getDeclaredMethod("addGenericConstraint", long.class, int.class, int.class,
                    double.class, double.class, double.class, double.class, double.class, double.class, double.class,
                    double.class, double.class, double.class, double.class, double.class, double.class, double.class, int.class);
            var setMotor = rapier.getDeclaredMethod("setConstraintMotor", long.class, long.class, int.class,
                    double.class, double.class, double.class, boolean.class, double.class);
            var removeConstraint = rapier.getDeclaredMethod("removeConstraint", long.class, long.class);
            var step = rapier.getDeclaredMethod("step", long.class, double.class);
            var getPose = rapier.getDeclaredMethod("getPose", long.class, int.class, double[].class);
            var dispose = rapier.getDeclaredMethod("dispose", long.class);
            for (var m : new java.lang.reflect.Method[]{init, addSub, addChunk, updateBounds, setCom, setMass, addGeneric, setMotor, removeConstraint, step, getPose, dispose}) {
                m.setAccessible(true);
            }

            long scene = (long) init.invoke(null, 0.0, 0.0, 0.0, 0.0);
            try {
                int[] section = new int[4096];
                section[0] = 1;
                double[] idRot = new double[]{0, 0, 0, 1};
                double[] comArr = new double[]{0.5, 0.5, 0.5};
                double[] inertia = new double[]{10, 0, 0, 0, 10, 0, 0, 0, 10};

                addSub.invoke(null, scene, 1, new double[]{4533340.0, 24344.0, 10059298.0, 0, 0, 0, 1});
                addChunk.invoke(null, scene, 0, 0, 0, section, false, 1);
                updateBounds.invoke(null, scene, 1, 0, 0, 0, 0, 0, 0);
                setCom.invoke(null, scene, 1, 0.5, 0.5, 0.5);
                setMass.invoke(null, scene, 1, 100.0, comArr, inertia);

                addSub.invoke(null, scene, 2, new double[]{4533344.0, 24344.0, 10059298.0, 0, 0, 0, 1});
                addChunk.invoke(null, scene, 0, 0, 0, section, false, 2);
                updateBounds.invoke(null, scene, 2, 0, 0, 0, 0, 0, 0);
                setCom.invoke(null, scene, 2, 0.5, 0.5, 0.5);
                setMass.invoke(null, scene, 2, 100.0, comArr, inertia);

                long maxNs = 0;
                long activeJoint = 0;
                for (int t = 0; t < 160; t++) {
                    long t0 = System.nanoTime();
                    if (activeJoint != 0) {
                        removeConstraint.invoke(null, scene, activeJoint);
                        activeJoint = 0;
                    }
                    double goalX = 4533344.0 - 4.2 * Math.min(1.0, t / 60.0);
                    if (t < 120) {
                        activeJoint = (long) addGeneric.invoke(null, scene, -1, 2,
                                goalX, 24344.0, 10059298.0, 0.0, 0.0, 0.0, 1.0,
                                0.5, 0.5, 0.5, 0.0, 0.0, 0.0, 1.0, 0);
                        for (int ax = 0; ax < 6; ax++) {
                            setMotor.invoke(null, scene, activeJoint, ax, 0.0, 20.0, 10.0, false, 0.0);
                        }
                    }
                    step.invoke(null, scene, 0.05 / 4.0);
                    long dt = System.nanoTime() - t0;
                    if (dt > maxNs) maxNs = dt;
                }
                double[] poseA = new double[7];
                getPose.invoke(null, scene, 1, poseA);
                double maxMs = maxNs / 1_000_000.0;
                LOGGER.info("Empty-space Rapier3D collision+FreeConstraint maxStep={} ms, body1Pos=({}, {}, {})",
                        String.format(Locale.ROOT, "%.3f", maxMs), poseA[0], poseA[1], poseA[2]);
                helper.assertTrue(Double.isFinite(poseA[0]) && maxMs < 100.0, "Rapier empty space stalled or NaN");
                helper.succeed();
            } finally {
                dispose.invoke(null, scene);
            }
        } catch (ReflectiveOperationException e) {
            helper.fail("Rapier3D reflection/step error: " + e);
        }
    }

    @GameTest(template = "empty", batch = "stress_benchmark", timeoutTicks = 120)
    public static void testCrossDimValueSettingsPacketAndDeferredLastBlockRemoval(GameTestHelper helper) {
        ServerLevel overworld = helper.getLevel();
        ServerLevel space = overworld.getServer().getLevel(SpaceUtil.SPACE);
        ServerLevel targetLevel = space != null ? space : overworld;
        ServerLevel shipyard = ShipyardManager.getShipyardLevel(overworld.getServer());
        ServerLevel blockLevel = shipyard != null ? shipyard : targetLevel;
        var containerRaw = SubLevelContainer.getContainer(targetLevel);
        if (!(containerRaw instanceof ServerSubLevelContainer targetContainer)) {
            helper.fail("Target container missing");
            return;
        }

        ServerSubLevel ship = null;
        try {
            if (shipyard != null) {
                ship = SpaceBlockSpawner.spawnPhysicsBlock(targetLevel, new Vec3(-1_405_420.0, 20_240.0, 10_949_320.0), Blocks.GLOWSTONE.defaultBlockState());
            } else {
                BlockPos anchor = helper.absolutePos(new BlockPos(10, 320, 10));
                targetLevel.setBlock(anchor, Blocks.GLOWSTONE.defaultBlockState(), 3);
                ship = SubLevelAssemblyHelper.assembleBlocks(
                        targetLevel, anchor, List.of(anchor),
                        new BoundingBox3i(
                                anchor.getX(), anchor.getY(), anchor.getZ(),
                                anchor.getX(), anchor.getY(), anchor.getZ()));
            }
            helper.assertTrue(ship != null, "Failed to spawn ship");

            BlockPos c = ship.getPlot().getCenterBlock();
            BlockPos motorPos = c.offset(0, 1, 0);
            blockLevel.setBlock(motorPos, AllBlocks.CREATIVE_MOTOR.getDefaultState()
                    .setValue(DirectionalKineticBlock.FACING, Direction.WEST), 3);

            for (int t = 0; t < 5; t++) {
                blockLevel.tick(() -> true);
                if (targetLevel != blockLevel) {
                    targetLevel.tick(() -> true);
                }
                ShipyardManager.tick(overworld.getServer());
            }

            var fakePlayer = FakePlayerFactory.getMinecraft(targetLevel);
            var ap = ship.logicalPose().position();
            fakePlayer.setPos(ap.x(), ap.y(), ap.z() - 4.0);

            var pkt = new com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsPacket(
                    motorPos, 1, 97, null, null, Direction.WEST, false, 0);
            pkt.handle(fakePlayer);

            CreativeMotorBlockEntity motor = blockLevel.getBlockEntity(motorPos) instanceof CreativeMotorBlockEntity m ? m : null;
            helper.assertTrue(motor != null, "Missing CreativeMotorBlockEntity");
            LOGGER.info("Cross-dim ValueSettingsPacket motorSpeed={}", motor.getSpeed());
            helper.assertTrue(Math.abs(Math.abs(motor.getSpeed()) - 97f) < 0.5f,
                    "ValueSettingsPacket should update cross-dim CreativeMotor speed to +/-97, got " + motor.getSpeed());

            blockLevel.destroyBlock(motorPos, false);
            blockLevel.destroyBlock(c, false);

            ShipyardManager.tick(overworld.getServer());
            targetContainer.processSubLevelRemovals();
            helper.assertTrue(ship.isRemoved(), "Ship should be removed cleanly after deferred cleanup flush");
            helper.succeed();
        } finally {
            if (ship != null && !ship.isRemoved() && ship.getPlot() != null && ship.getPlot().plotPos != null) {
                var origin = targetContainer.getOrigin();
                targetContainer.removeSubLevel(ship.getPlot().plotPos.x - origin.x, ship.getPlot().plotPos.z - origin.y, SubLevelRemovalReason.REMOVED);
            }
            targetContainer.processSubLevelRemovals();
        }
    }

    @GameTest(template = "empty", batch = "stress_benchmark", timeoutTicks = 100)
    public static void testRotatedEmptyPlotBoundsAndSplitDoNotHang(GameTestHelper helper) {
        ServerLevel overworld = helper.getLevel();
        var containerRaw = SubLevelContainer.getContainer(overworld);
        if (!(containerRaw instanceof ServerSubLevelContainer container)) {
            helper.fail("Overworld ServerSubLevelContainer missing");
            return;
        }
        ServerSubLevel emptyShip = null;
        ServerSubLevel parentShip = null;
        ServerSubLevel childSplit = null;
        try {
            BlockPos p1 = helper.absolutePos(new BlockPos(12, 320, 12));
            Pose3d rotPose = new Pose3d();
            rotPose.position().set(p1.getX(), p1.getY(), p1.getZ());
            rotPose.orientation().rotateXYZ(0.7, 1.1, 0.4);
            emptyShip = (ServerSubLevel) container.allocateNewSubLevel(rotPose);
            emptyShip.getPlot().newEmptyChunk(emptyShip.getPlot().getCenterChunk());
            emptyShip.getPlot().updateBoundingBox();

            long t0 = System.nanoTime();
            emptyShip.updateBoundingBox();
            var emptyBounds = emptyShip.boundingBox();
            double spanX = emptyBounds.maxX() - emptyBounds.minX();
            double spanZ = emptyBounds.maxZ() - emptyBounds.minZ();
            helper.assertTrue(Double.isFinite(spanX) && Double.isFinite(spanZ) && spanX >= 0.0 && spanX < 1.0 && spanZ >= 0.0 && spanZ < 1.0,
                    "Rotated empty plot updateBoundingBox exploded: " + emptyBounds);

            overworld.setBlock(p1, Blocks.GLOWSTONE.defaultBlockState(), 3);
            parentShip = SubLevelAssemblyHelper.assembleBlocks(
                    overworld, p1, List.of(p1),
                    new BoundingBox3i(p1.getX(), p1.getY(), p1.getZ(), p1.getX(), p1.getY(), p1.getZ()));
            parentShip.logicalPose().orientation().rotateXYZ(0.6, 0.9, 0.3);
            parentShip.updateBoundingBox();

            BlockPos emptyLocal = parentShip.getPlot().getCenterBlock().offset(2, 0, 0);
            childSplit = SubLevelAssemblyHelper.assembleBlocks(
                    overworld, emptyLocal, List.of(emptyLocal),
                    BoundingBox3i.EMPTY);
            long elapsedMs = (System.nanoTime() - t0) / 1_000_000L;
            LOGGER.info("Rotated empty plot bounds + empty split completed in {} ms (emptySpan={})", elapsedMs, spanX);
            helper.assertTrue(elapsedMs < 500L, "Rotated empty split stalled: " + elapsedMs + " ms");
            helper.succeed();
        } finally {
            for (ServerSubLevel s : new ServerSubLevel[]{childSplit, parentShip, emptyShip}) {
                if (s != null && !s.isRemoved() && s.getPlot() != null && s.getPlot().plotPos != null) {
                    var origin = container.getOrigin();
                    container.removeSubLevel(s.getPlot().plotPos.x - origin.x, s.getPlot().plotPos.z - origin.y, SubLevelRemovalReason.REMOVED);
                }
            }
            container.processSubLevelRemovals();
        }
    }

    @GameTest(template = "empty", batch = "stress_benchmark", timeoutTicks = 100)
    public static void testShipyardChestAndRedstoneDropsSpawnInGameplayLevel(GameTestHelper helper) {
        ServerLevel overworld = helper.getLevel();
        ServerLevel space = overworld.getServer().getLevel(SpaceUtil.SPACE);
        ServerLevel targetLevel = space != null ? space : overworld;
        ServerLevel shipyard = ShipyardManager.getShipyardLevel(overworld.getServer());
        ServerLevel blockLevel = shipyard != null ? shipyard : targetLevel;
        var containerRaw = SubLevelContainer.getContainer(targetLevel);
        if (!(containerRaw instanceof ServerSubLevelContainer targetContainer)) {
            helper.fail("Target container missing");
            return;
        }
        ServerSubLevel ship = null;
        try {
            Vec3 worldOrigin = new Vec3(-1_405_100.0, 20_240.0, 10_949_100.0);
            if (shipyard != null) {
                ship = SpaceBlockSpawner.spawnPhysicsBlock(targetLevel, worldOrigin, Blocks.IRON_BLOCK.defaultBlockState());
            } else {
                BlockPos anchor = helper.absolutePos(new BlockPos(5, 320, 5));
                targetLevel.setBlock(anchor, Blocks.IRON_BLOCK.defaultBlockState(), 3);
                ship = SubLevelAssemblyHelper.assembleBlocks(
                        targetLevel, anchor, List.of(anchor),
                        new BoundingBox3i(
                                anchor.getX(), anchor.getY(), anchor.getZ(),
                                anchor.getX(), anchor.getY(), anchor.getZ()));
                worldOrigin = new Vec3(ship.logicalPose().position().x(), ship.logicalPose().position().y(), ship.logicalPose().position().z());
            }
            helper.assertTrue(ship != null, "Expected ship to spawn");
            BlockPos base = ship.getPlot().getCenterBlock();
            BlockPos chestPos = base.offset(1, 0, 0);
            BlockPos supportPos = base.offset(2, 0, 0);
            BlockPos redstonePos = supportPos.above();

            blockLevel.setBlock(chestPos, Blocks.CHEST.defaultBlockState(), 3);
            if (blockLevel.getBlockEntity(chestPos) instanceof ChestBlockEntity chest) {
                chest.setItem(0, new ItemStack(Items.DIAMOND, 3));
            } else {
                helper.fail("Missing ChestBlockEntity");
                return;
            }
            blockLevel.setBlock(supportPos, Blocks.STONE.defaultBlockState(), 3);
            blockLevel.setBlock(redstonePos, Blocks.REDSTONE_WIRE.defaultBlockState(), 3);
            ship.getPlot().updateBoundingBox();
            ShipyardManager.registerShip(ship);

            blockLevel.destroyBlock(chestPos, true);
            blockLevel.destroyBlock(supportPos, true);

            if (shipyard != null) {
                AABB plotBox = new AABB(base.getX() - 8, base.getY() - 8, base.getZ() - 8,
                        base.getX() + 8, base.getY() + 8, base.getZ() + 8);
                List<ItemEntity> remainingInShipyard = blockLevel.getEntitiesOfClass(ItemEntity.class, plotBox);
                helper.assertTrue(remainingInShipyard.isEmpty(),
                        "Item drops must never stay in shipyard, found: " + remainingInShipyard.size());
            }

            AABB worldSearch = new AABB(worldOrigin.x - 16, worldOrigin.y - 16, worldOrigin.z - 16,
                    worldOrigin.x + 16, worldOrigin.y + 16, worldOrigin.z + 16);
            List<ItemEntity> worldDrops = targetLevel.getEntitiesOfClass(ItemEntity.class, worldSearch);
            boolean hasDiamond = worldDrops.stream().anyMatch(e -> e.getItem().is(Items.DIAMOND) && e.getItem().getCount() == 3);
            boolean hasRedstone = worldDrops.stream().anyMatch(e -> e.getItem().is(Items.REDSTONE));
            helper.assertTrue(hasDiamond, "Chest diamond drop missing in gameplay level (found=" + worldDrops.size() + ")");
            helper.assertTrue(hasRedstone, "Redstone support drop missing in gameplay level (found=" + worldDrops.size() + ")");
            for (ItemEntity item : worldDrops) {
                item.discard();
            }
            helper.succeed();
        } finally {
            if (ship != null && !ship.isRemoved() && ship.getPlot() != null && ship.getPlot().plotPos != null) {
                var origin = targetContainer.getOrigin();
                targetContainer.removeSubLevel(ship.getPlot().plotPos.x - origin.x, ship.getPlot().plotPos.z - origin.y, SubLevelRemovalReason.REMOVED);
            }
            targetContainer.processSubLevelRemovals();
        }
    }

    @GameTest(template = "empty", batch = "stress_benchmark", timeoutTicks = 100)
    public static void testRetainedArmorStandSoftWorldEdgeNoStall(GameTestHelper helper) {
        ServerLevel overworld = helper.getLevel();
        ServerLevel space = overworld.getServer().getLevel(SpaceUtil.SPACE);
        ServerLevel targetLevel = space != null ? space : overworld;
        ServerLevel shipyard = ShipyardManager.getShipyardLevel(overworld.getServer());
        ServerLevel blockLevel = shipyard != null ? shipyard : targetLevel;
        var containerRaw = SubLevelContainer.getContainer(targetLevel);
        if (!(containerRaw instanceof ServerSubLevelContainer targetContainer)) {
            helper.fail("Target container missing");
            return;
        }
        ServerSubLevel ship = null;
        ArmorStand stand = null;
        try {
            if (shipyard != null) {
                ship = SpaceBlockSpawner.spawnPhysicsBlock(targetLevel, new Vec3(-1_405_200.0, 20_240.0, 10_949_200.0), Blocks.IRON_BLOCK.defaultBlockState());
            } else {
                BlockPos anchor = helper.absolutePos(new BlockPos(7, 320, 7));
                targetLevel.setBlock(anchor, Blocks.IRON_BLOCK.defaultBlockState(), 3);
                ship = SubLevelAssemblyHelper.assembleBlocks(
                        targetLevel, anchor, List.of(anchor),
                        new BoundingBox3i(
                                anchor.getX(), anchor.getY(), anchor.getZ(),
                                anchor.getX(), anchor.getY(), anchor.getZ()));
            }
            helper.assertTrue(ship != null, "Expected ship to spawn");
            BlockPos base = ship.getPlot().getCenterBlock();
            stand = new ArmorStand(blockLevel, base.getX() + 0.5, base.getY() + 1.0, base.getZ() + 0.5);
            double initX = stand.getX();
            double initZ = stand.getZ();
            blockLevel.addFreshEntity(stand);
            helper.assertTrue(stand.level() == targetLevel, "Retained ArmorStand must be moved to gameplay level");

            long t0 = System.nanoTime();
            for (int t = 0; t < 10; t++) {
                stand.tick();
            }
            long elapsedMs = (System.nanoTime() - t0) / 1_000_000L;
            helper.assertTrue(elapsedMs < 50L, "Retained ArmorStand ticked too slowly: " + elapsedMs + " ms");
            helper.assertTrue(Math.abs(stand.getX() - initX) < 1.0 && Math.abs(stand.getZ() - initZ) < 1.0,
                    "SoftWorldEdge must not pull plot-retained ArmorStand away from plot coords: pos=" + stand.position());
            helper.succeed();
        } finally {
            if (stand != null && !stand.isRemoved()) {
                stand.discard();
            }
            if (ship != null && !ship.isRemoved() && ship.getPlot() != null && ship.getPlot().plotPos != null) {
                var origin = targetContainer.getOrigin();
                targetContainer.removeSubLevel(ship.getPlot().plotPos.x - origin.x, ship.getPlot().plotPos.z - origin.y, SubLevelRemovalReason.REMOVED);
            }
            targetContainer.processSubLevelRemovals();
        }
    }

    @GameTest(template = "empty", batch = "stress_benchmark", timeoutTicks = 150)
    public static void testDockingConnectorUnDocksCleanlyWhenUnpowered(GameTestHelper helper) {
        ServerLevel overworld = helper.getLevel();
        ServerLevel space = overworld.getServer().getLevel(SpaceUtil.SPACE);
        ServerLevel targetLevel = space != null ? space : overworld;
        ServerLevel shipyard = ShipyardManager.getShipyardLevel(overworld.getServer());
        ServerLevel blockLevel = shipyard != null ? shipyard : targetLevel;
        var containerRaw = SubLevelContainer.getContainer(targetLevel);
        if (!(containerRaw instanceof ServerSubLevelContainer targetContainer)) {
            helper.fail("Target container missing");
            return;
        }
        SubLevelPhysicsSystem physics = SubLevelPhysicsSystem.require(targetLevel);
        ServerSubLevel shipA = null;
        ServerSubLevel shipB = null;
        try {
            if (shipyard != null) {
                shipA = SpaceBlockSpawner.spawnPhysicsBlock(targetLevel, new Vec3(-1_405_000.0, 20_240.0, 10_949_000.0), Blocks.IRON_BLOCK.defaultBlockState());
                shipB = SpaceBlockSpawner.spawnPhysicsBlock(targetLevel, new Vec3(-1_405_000.0, 20_240.0, 10_949_003.0), Blocks.IRON_BLOCK.defaultBlockState());
            } else {
                BlockPos a1 = helper.absolutePos(new BlockPos(9, 320, 9));
                BlockPos a2 = helper.absolutePos(new BlockPos(9, 320, 13));
                targetLevel.setBlock(a1, Blocks.IRON_BLOCK.defaultBlockState(), 3);
                targetLevel.setBlock(a2, Blocks.IRON_BLOCK.defaultBlockState(), 3);
                shipA = SubLevelAssemblyHelper.assembleBlocks(targetLevel, a1, List.of(a1),
                        new BoundingBox3i(a1.getX(), a1.getY(), a1.getZ(), a1.getX(), a1.getY(), a1.getZ()));
                shipB = SubLevelAssemblyHelper.assembleBlocks(targetLevel, a2, List.of(a2),
                        new BoundingBox3i(a2.getX(), a2.getY(), a2.getZ(), a2.getX(), a2.getY(), a2.getZ()));
            }
            helper.assertTrue(shipA != null && shipB != null, "Both ships must spawn");

            BlockPos dockPosA = shipA.getPlot().getCenterBlock().offset(0, 1, 0);
            BlockPos dockPosB = shipB.getPlot().getCenterBlock().offset(0, 1, 0);
            blockLevel.setBlock(dockPosA, SimBlocks.DOCKING_CONNECTOR.getDefaultState()
                    .setValue(DockingConnectorBlock.FACING, Direction.SOUTH)
                    .setValue(DockingConnectorBlock.POWERED, true), 3);
            blockLevel.setBlock(dockPosB, SimBlocks.DOCKING_CONNECTOR.getDefaultState()
                    .setValue(DockingConnectorBlock.FACING, Direction.NORTH)
                    .setValue(DockingConnectorBlock.POWERED, true), 3);
            shipA.getPlot().updateBoundingBox();
            shipB.getPlot().updateBoundingBox();
            ShipyardManager.registerShip(shipA);
            ShipyardManager.registerShip(shipB);

            var beA = (DockingConnectorBlockEntity) blockLevel.getBlockEntity(dockPosA);
            var beB = (DockingConnectorBlockEntity) blockLevel.getBlockEntity(dockPosB);
            helper.assertTrue(beA != null && beB != null, "Both DockingConnectorBlockEntities must exist");

            beA.powered = true;
            beB.powered = true;
            beA.extension.setValue(1.0f);
            beB.extension.setValue(1.0f);
            var pair = new DockingConnectorPair(blockLevel, dockPosA, dockPosB);
            pair.dock(true);

            helper.assertTrue(beA.hasOtherConnector() || beB.hasOtherConnector(), "DockingConnectorPair.dock(true) must link connectors");
            helper.assertTrue(((DockingConnectorBlockEntityAccessor) beA).ad_astranautics$getConstraintHandle() != null
                    || ((DockingConnectorBlockEntityAccessor) beB).ad_astranautics$getConstraintHandle() != null,
                    "FixedConstraintHandle must be created on dock");

            beA.powered = false;
            blockLevel.setBlock(dockPosA, blockLevel.getBlockState(dockPosA).setValue(DockingConnectorBlock.POWERED, false), 3);
            for (int t = 0; t < 5; t++) {
                beA.tick();
                beB.tick();
                physics.tick(targetContainer);
            }

            helper.assertTrue(!beA.hasOtherConnector(), "Connector A must clear otherConnectorPosition after unpower");
            helper.assertTrue(!beB.hasOtherConnector(), "Connector B must clear otherConnectorPosition after partner unpower");
            helper.assertTrue(((DockingConnectorBlockEntityAccessor) beA).ad_astranautics$getConstraintHandle() == null,
                    "Connector A must remove FixedConstraintHandle");
            helper.assertTrue(((DockingConnectorBlockEntityAccessor) beB).ad_astranautics$getConstraintHandle() == null,
                    "Connector B must remove FixedConstraintHandle");
            helper.succeed();
        } finally {
            for (ServerSubLevel s : new ServerSubLevel[]{shipA, shipB}) {
                if (s != null && !s.isRemoved() && s.getPlot() != null && s.getPlot().plotPos != null) {
                    var origin = targetContainer.getOrigin();
                    targetContainer.removeSubLevel(s.getPlot().plotPos.x - origin.x, s.getPlot().plotPos.z - origin.y, SubLevelRemovalReason.REMOVED);
                }
            }
            targetContainer.processSubLevelRemovals();
        }
    }

    @GameTest(template = "empty", batch = "stress_benchmark", timeoutTicks = 150)
    public static void testHangingEntitiesSurviveOnShipPlot(GameTestHelper helper) {
        ServerLevel overworld = helper.getLevel();
        ServerLevel space = overworld.getServer().getLevel(SpaceUtil.SPACE);
        ServerLevel targetLevel = space != null ? space : overworld;
        ServerLevel shipyard = ShipyardManager.getShipyardLevel(overworld.getServer());
        ServerLevel blockLevel = shipyard != null ? shipyard : targetLevel;
        var containerRaw = SubLevelContainer.getContainer(targetLevel);
        if (!(containerRaw instanceof ServerSubLevelContainer targetContainer)) {
            helper.fail("Target container missing");
            return;
        }
        ServerSubLevel ship = null;
        ItemFrame frame = null;
        Painting painting = null;
        try {
            if (shipyard != null) {
                ship = SpaceBlockSpawner.spawnPhysicsBlock(targetLevel, new Vec3(-1_405_300.0, 20_240.0, 10_949_300.0), Blocks.IRON_BLOCK.defaultBlockState());
            } else {
                BlockPos anchor = helper.absolutePos(new BlockPos(11, 320, 11));
                targetLevel.setBlock(anchor, Blocks.IRON_BLOCK.defaultBlockState(), 3);
                ship = SubLevelAssemblyHelper.assembleBlocks(
                        targetLevel, anchor, List.of(anchor),
                        new BoundingBox3i(
                                anchor.getX(), anchor.getY(), anchor.getZ(),
                                anchor.getX(), anchor.getY(), anchor.getZ()));
            }
            helper.assertTrue(ship != null, "Expected ship to spawn");
            BlockPos center = ship.getPlot().getCenterBlock();
            for (int dx = 0; dx < 3; dx++) {
                for (int dy = 0; dy < 3; dy++) {
                    blockLevel.setBlock(center.offset(dx, dy, 0), Blocks.IRON_BLOCK.defaultBlockState(), 3);
                }
            }
            ship.getPlot().updateBoundingBox();
            ShipyardManager.registerShip(ship);

            BlockPos frameAirPos = center.offset(0, 1, -1);
            BlockPos wallForFrame = center.offset(0, 1, 0);
            InteractionResult framePlace = Items.ITEM_FRAME.useOn(new UseOnContext(
                    blockLevel, null, InteractionHand.MAIN_HAND, new ItemStack(Items.ITEM_FRAME),
                    new BlockHitResult(Vec3.atCenterOf(wallForFrame), Direction.NORTH, wallForFrame, false)));
            helper.assertTrue(framePlace.consumesAction(), "ItemFrame useOn must succeed on ship wall: " + framePlace);
            List<ItemFrame> frames = targetLevel.getEntitiesOfClass(ItemFrame.class, new AABB(frameAirPos).inflate(1.0));
            helper.assertTrue(frames.size() == 1, "Expected 1 ItemFrame in gameplay level, got " + frames.size());
            frame = frames.get(0);

            BlockPos wallForPainting = center.offset(2, 1, 0);
            BlockPos paintingAirPos = center.offset(2, 1, -1);
            InteractionResult paintPlace = Items.PAINTING.useOn(new UseOnContext(
                    blockLevel, null, InteractionHand.MAIN_HAND, new ItemStack(Items.PAINTING),
                    new BlockHitResult(Vec3.atCenterOf(wallForPainting), Direction.NORTH, wallForPainting, false)));
            helper.assertTrue(paintPlace.consumesAction(), "Painting useOn must succeed on ship wall: " + paintPlace);
            List<Painting> paintings = targetLevel.getEntitiesOfClass(Painting.class, new AABB(paintingAirPos).inflate(2.0));
            helper.assertTrue(paintings.size() == 1, "Expected 1 Painting in gameplay level, got " + paintings.size());
            painting = paintings.get(0);

            ship.logicalPose().orientation().rotateXYZ(0.4, 1.1, 0.25);
            ship.updateBoundingBox();

            for (int t = 0; t < 120; t++) {
                frame.tick();
                painting.tick();
            }
            helper.assertTrue(!frame.isRemoved() && frame.survives(),
                    "ItemFrame failed survives() after 120 ticks: removed=" + frame.isRemoved()
                            + ", noCollision=" + targetLevel.noCollision(frame)
                            + ", support=" + targetLevel.getBlockState(wallForFrame)
                            + ", box=" + frame.getBoundingBox());
            helper.assertTrue(!painting.isRemoved() && painting.survives(),
                    "Painting failed survives() after 120 ticks: removed=" + painting.isRemoved()
                            + ", noCollision=" + targetLevel.noCollision(painting)
                            + ", box=" + painting.getBoundingBox());
            helper.succeed();
        } finally {
            if (frame != null && !frame.isRemoved()) frame.discard();
            if (painting != null && !painting.isRemoved()) painting.discard();
            if (ship != null && !ship.isRemoved() && ship.getPlot() != null && ship.getPlot().plotPos != null) {
                var origin = targetContainer.getOrigin();
                targetContainer.removeSubLevel(ship.getPlot().plotPos.x - origin.x, ship.getPlot().plotPos.z - origin.y, SubLevelRemovalReason.REMOVED);
            }
            targetContainer.processSubLevelRemovals();
        }
    }
}
