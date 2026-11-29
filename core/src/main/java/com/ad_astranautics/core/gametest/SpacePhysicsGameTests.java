package com.ad_astranautics.core.gametest;

import com.ad_astranautics.core.client.ShipSeatCameraState;
import com.ad_astranautics.core.physics.natives.DoublePrecisionNatives;
import com.ad_astranautics.core.sable.shipyard.ShipyardConstants;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;

import java.lang.reflect.Method;
import com.ad_astranautics.core.mixin.world.BlockAttachedEntityAccessor;
import com.ad_astranautics.core.mixin.world.ServerLevelEntityManagerAccessor;
import com.ad_astranautics.core.orbit.OrbitManager;
import com.ad_astranautics.core.orbit.PlanetFrame;
import com.ad_astranautics.core.physics.SpacePhysicsManager;
import com.ad_astranautics.core.sable.shipyard.PlotLightingHelper;
import com.ad_astranautics.core.sable.shipyard.ShipyardAssemblyPipeline;
import com.ad_astranautics.core.sable.shipyard.ShipyardContext;
import com.ad_astranautics.core.sable.shipyard.ShipyardLifecycleHelper;
import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import com.ad_astranautics.core.sable.teleport.ShipDimensionTeleporter;
import com.ad_astranautics.core.server.MovementWarden;
import com.ad_astranautics.core.server.PlanetApproach;
import com.ad_astranautics.core.server.PlanetTransit;
import com.ad_astranautics.core.space.SoftWorldEdge;
import com.ad_astranautics.core.util.SpaceUtil;
import com.mojang.authlib.GameProfile;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.entity.decoration.GlowItemFrame;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.decoration.Painting;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Quaterniond;
import org.joml.Vector2i;
import org.joml.Vector3d;
import org.slf4j.LoggerFactory;

@GameTestHolder(value = "ad_astranautics")
@PrefixGameTestTemplate(false)
public final class SpacePhysicsGameTests {

    private SpacePhysicsGameTests() {}

    @GameTest(template = "empty")
    public static void testShipyardConstants(GameTestHelper helper) {
        if (ShipyardConstants.PLOT_GRID_MIN_CHUNK >= ShipyardConstants.PLOT_GRID_MAX_CHUNK) {
            helper.fail("ShipyardConstants: MIN_CHUNK must be strictly less than MAX_CHUNK");
        }
        if (ShipyardConstants.MIN_ROTATION_POINT_LEN_SQ <= 0.0) {
            helper.fail("ShipyardConstants: MIN_ROTATION_POINT_LEN_SQ must be strictly positive");
        }
        if (ShipyardConstants.MAX_ROTATION_POINT_OFFSET_SQ <= ShipyardConstants.MIN_ROTATION_POINT_LEN_SQ) {
            helper.fail("ShipyardConstants: MAX_ROTATION_POINT_OFFSET_SQ must exceed MIN_ROTATION_POINT_LEN_SQ");
        }
        helper.succeed();
    }

    // на 32-битных нативах координаты на 29M квантуются по ~2 блока и мелкий шаг теряется, проверяем double-precision
    @GameTest(template = "empty")
    public static void testDoublePrecisionFarFromOrigin(GameTestHelper helper) {
        if (!DoublePrecisionNatives.isLoaded()) {
            helper.fail("Sable is not running on the double-precision Rapier natives");
            return;
        }
        final double x0 = 29_000_000.37, y0 = 300.5, z0 = -29_000_000.61;
        final double speedX = 2.0, dt = 0.05;
        final int steps = 10;
        final int bodyId = 1;
        try {
            Class<?> rapier = Class.forName("dev.ryanhcode.sable.physics.impl.rapier.Rapier3D");
            Method initialize = method(rapier, "initialize", double.class, double.class, double.class, double.class);
            Method createBox = method(rapier, "createBox", long.class, int.class, double.class, double.class, double.class, double.class, double[].class);
            Method addVelocities = method(rapier, "addLinearAngularVelocities", long.class, int.class,
                    double.class, double.class, double.class, double.class, double.class, double.class, boolean.class);
            Method step = method(rapier, "step", long.class, double.class);
            Method getPose = method(rapier, "getPose", long.class, int.class, double[].class);
            Method dispose = method(rapier, "dispose", long.class);

            long scene = (long) initialize.invoke(null, 0.0, 0.0, 0.0, 0.0);
            try {
                createBox.invoke(null, scene, bodyId, 1.0, 0.5, 0.5, 0.5, new double[]{x0, y0, z0, 0.0, 0.0, 0.0, 1.0});
                double[] pose = new double[7];
                getPose.invoke(null, scene, bodyId, pose);
                if (Math.abs(pose[0] - x0) > 1e-6 || Math.abs(pose[2] - z0) > 1e-6) {
                    helper.fail(String.format("Start position not kept by the physics engine: [%.6f, %.6f] instead of [%.6f, %.6f]",
                            pose[0], pose[2], x0, z0));
                    return;
                }

                addVelocities.invoke(null, scene, bodyId, speedX, 0.0, 0.0, 0.0, 0.0, 0.0, true);
                for (int i = 0; i < steps; i++) step.invoke(null, scene, dt);
                getPose.invoke(null, scene, bodyId, pose);

                double expected = x0 + speedX * dt * steps;
                if (Math.abs(pose[0] - expected) > 1e-6 || Math.abs(pose[1] - y0) > 1e-6 || Math.abs(pose[2] - z0) > 1e-6) {
                    helper.fail(String.format("Body did not move precisely at 29M blocks: [%.6f, %.6f, %.6f], expected [%.6f, %.6f, %.6f]",
                            pose[0], pose[1], pose[2], expected, y0, z0));
                    return;
                }
            } finally {
                dispose.invoke(null, scene);
            }
        } catch (ReflectiveOperationException e) {
            helper.fail("Could not drive the Rapier natives: " + e);
            return;
        }
        helper.succeed();
    }

    private static Method method(Class<?> owner, String name, Class<?>... params) throws NoSuchMethodException {
        Method m = owner.getDeclaredMethod(name, params);
        m.setAccessible(true);
        return m;
    }

    @GameTest(template = "empty")
    public static void testPlotGridAndSoftEdge(GameTestHelper helper) {
        var container = SubLevelContainer.getContainer(helper.getLevel());
        if (container == null) {
            helper.fail("No Sable container for the test level");
            return;
        }
        Vector2i origin = container.getOrigin();
        if (origin.x != ShipyardConstants.PLOT_GRID_ORIGIN || origin.y != ShipyardConstants.PLOT_GRID_ORIGIN
                || (ShipyardConstants.PLOT_GRID_MIN_CHUNK >> container.getLogPlotSize()) != origin.x) {
            helper.fail("Plot grid origin " + origin + " does not match ShipyardConstants");
            return;
        }

        double start = SpaceUtil.SOFT_EDGE_START;
        double depth = SpaceUtil.SOFT_EDGE_DEPTH;
        double p = start - 1.0, v = 50_000.0, farthest = p;
        for (int tick = 0; tick < 20 * 60 * 120 && (p > start || tick == 0 || v > 0); tick++) {
            p += v * 0.05;
            double[] r = SoftWorldEdge.axis(p, v);
            p = r[0];
            v = r[1];
            farthest = Math.max(farthest, p);
        }
        if (farthest >= start + depth || farthest >= ShipyardConstants.PLOT_ZONE_MIN_BLOCK) {
            helper.fail(String.format("Soft edge let an object reach %.0f", farthest));
            return;
        }
        if (p > start) {
            helper.fail(String.format("Soft edge did not ease the object back inside (at %.0f)", p));
            return;
        }
        helper.succeed();
    }
    // сетевые классы игрока грузятся только при первом коннекте, форсим загрузку чтобы миксины проверились сразу
    @GameTest(template = "empty")
    public static void testPlayerConnectionMixinsApply(GameTestHelper helper) {
        for (String name : new String[]{
                "net.minecraft.server.network.ServerCommonPacketListenerImpl",
                "net.minecraft.server.network.ServerGamePacketListenerImpl",
                "net.minecraft.server.level.ServerPlayer",
                "net.minecraft.server.level.ServerPlayerGameMode",
                "net.minecraft.world.entity.player.Player"}) {
            try {
                Class.forName(name);
            } catch (ClassNotFoundException | LinkageError e) {
                helper.fail("Mixins into " + name + " do not apply: " + e);
                return;
            }
        }
        helper.succeed();
    }

    private static Vector3d ad_astranautics$buildHollowShip(SubLevel ship,
                                                                     Vector3d worldCenter) {
        LevelPlot plot = ship.getPlot();
        plot.newEmptyChunk(plot.getCenterChunk());
        // пишем прямо в секции чанка чтобы получить геометрию без инициализации физтела
        LevelChunk chunk = plot.getChunk(plot.toLocal(plot.getCenterChunk()));
        BlockPos c = plot.getCenterBlock();
        BlockState stone = Blocks.STONE.defaultBlockState();
        for (int x = -2; x <= 2; x++) for (int y = -2; y <= 2; y++) for (int z = -2; z <= 2; z++) {
            if (Math.abs(x) == 2 || Math.abs(y) == 2 || Math.abs(z) == 2) {
                BlockPos p = c.offset(x, y, z);
                chunk.getSection(chunk.getSectionIndex(p.getY()))
                        .setBlockState(p.getX() & 15, p.getY() & 15, p.getZ() & 15, stone, false);
            }
        }
        plot.setBoundingBox(new BoundingBox3i(
                c.getX() - 2, c.getY() - 2, c.getZ() - 2, c.getX() + 2, c.getY() + 2, c.getZ() + 2));
        var bounds = plot.getBoundingBox();
        Vector3d center = new Vector3d((bounds.minX() + bounds.maxX() + 1) / 2.0,
                (bounds.minY() + bounds.maxY() + 1) / 2.0, (bounds.minZ() + bounds.maxZ() + 1) / 2.0);
        ship.logicalPose().position().set(worldCenter);
        ship.logicalPose().rotationPoint().set(center);
        ship.logicalPose().orientation().identity();
        ship.updateLastPose();
        return center;
    }

    @GameTest(template = "empty")
    public static void testMovementWardenJudgesMoves(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var container = SubLevelContainer.getContainer(level);
        if (container == null) {
            helper.fail("No Sable container for the test level");
            return;
        }
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        Vector3d worldCenter = new Vector3d(origin.getX() + 0.5, origin.getY() + 140.5, origin.getZ() + 0.5);
        Pose3d spawnPose = new Pose3d();
        spawnPose.position().set(worldCenter);
        SubLevel ship = container.allocateNewSubLevel(spawnPose);
        try {
            Vector3d c = ad_astranautics$buildHollowShip(ship, worldCenter);
            ad_astranautics$refreshBounds(ship);
            Zombie subject = EntityType.ZOMBIE.create(level);
            if (subject == null) {
                helper.fail("Could not create a zombie");
                return;
            }
            double floor = c.y - 1.5;
            Vec3 aboardAt = ship.logicalPose().transformPosition(new Vec3(c.x, floor, c.z));
            Vec3 besideHull = ship.logicalPose().transformPosition(new Vec3(c.x + 3.5, floor, c.z));
            Vec3 farAway = aboardAt.add(100.0, 0.0, 0.0);

            var walk = MovementWarden.judge(subject, ship, aboardAt,
                    c.x + 0.5, floor, c.z, 0, new MovementWarden.Record());
            var throughHull = MovementWarden.judge(subject, ship, aboardAt,
                    c.x + 3.5, floor, c.z, 0, new MovementWarden.Record());
            var longStep = MovementWarden.judge(subject, ship, aboardAt,
                    c.x + 11.0, floor, c.z, 0, new MovementWarden.Record());
            var notAtShip = MovementWarden.judge(subject, ship, aboardAt,
                    c.x + 40.0, floor, c.z, 0, new MovementWarden.Record());
            var boardFromAfar = MovementWarden.judge(subject, null, farAway,
                    c.x, floor, c.z, 0, new MovementWarden.Record());
            var boardFromBeside = MovementWarden.judge(subject, null, besideHull,
                    c.x + 1.0, floor, c.z, 0, new MovementWarden.Record());
            var leaveAfar = MovementWarden.judge(subject, ship, aboardAt,
                    farAway.x, farAway.y, farAway.z, 0, new MovementWarden.Record());

            String wrong = null;
            if (!walk.fine()) wrong = "a walk aboard was not accepted: " + walk.reason();
            else if (throughHull.fine() || throughHull.impossible()) wrong = "a step through the hull was not doubtful: " + throughHull;
            else if (!longStep.impossible()) wrong = "an 11 block step aboard was accepted: " + longStep;
            else if (!notAtShip.impossible()) wrong = "a place in the plot far from the ship was accepted: " + notAtShip;
            else if (!boardFromAfar.impossible()) wrong = "boarding from 100 blocks away was accepted: " + boardFromAfar;
            else if (!boardFromBeside.fine()) wrong = "boarding from beside the hull was not accepted: " + boardFromBeside.reason();
            else if (!leaveAfar.impossible()) wrong = "leaving to a place 100 blocks away was accepted: " + leaveAfar;
            if (wrong != null) {
                helper.fail("MovementWarden: " + wrong);
                return;
            }
            helper.succeed();
        } finally {
            Vector2i grid = container.getOrigin();
            container.removeSubLevel(ship.getPlot().plotPos.x - grid.x, ship.getPlot().plotPos.z - grid.y,
                    SubLevelRemovalReason.REMOVED);
        }
    }

    private static void ad_astranautics$refreshBounds(SubLevel ship) {
        ship.updateBoundingBox();
        if (ship instanceof ServerSubLevel ssl) ssl.forceUpdateGlobalBounds();
    }

    @GameTest(template = "empty")
    public static void testShipSeatAngleTurning(GameTestHelper helper) {
        if (FMLEnvironment.dist.isDedicatedServer()) {
            // клиентский класс трогает Minecraft, на сервере пропускаем
            helper.succeed();
            return;
        }
        ShipSeatCameraState.reset();
        ShipSeatCameraState.localYaw = 0.0f;
        ShipSeatCameraState.localPitch = 0.0f;

        ShipSeatCameraState.turn(45.0f, 30.0f);
        if (Math.abs(ShipSeatCameraState.localYaw - 45.0f) > 1e-4) {
            helper.fail("Expected localYaw=45, got " + ShipSeatCameraState.localYaw);
        }
        if (Math.abs(ShipSeatCameraState.localPitch - 30.0f) > 1e-4) {
            helper.fail("Expected localPitch=30, got " + ShipSeatCameraState.localPitch);
        }

        ShipSeatCameraState.turn(0.0f, 100.0f);
        if (ShipSeatCameraState.localPitch > 89.0f) {
            helper.fail("Pitch clamping exceeded 89 degrees: " + ShipSeatCameraState.localPitch);
        }

        ShipSeatCameraState.reset();
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void testPlanetFrameAllFacesAndVisualContinuity(GameTestHelper helper) {
        OrbitManager.setVirtualTime(12345.0);
        OrbitManager.updateCachesSync();

        int verifiedPlanets = 0;
        for (OrbitManager.Planet planet : OrbitManager.getPlanets()) {
            if (planet.dimensionName == null) continue;
            verifiedPlanets++;

            Quaterniond qPlanet = PlanetFrame.planetOrientation(planet);
            for (PlanetFrame.CubeFace face : PlanetFrame.CubeFace.values()) {
                double u = 1234.0;
                double v = -567.0;
                double clampedU = PlanetFrame.clampToFace(u, PlanetFrame.maxFaceUV(planet));
                double clampedV = PlanetFrame.clampToFace(v, PlanetFrame.maxFaceUV(planet));

                Vector3d cubePt = face.pointAtAltitude(planet.collisionRadius, clampedU, clampedV, PlanetFrame.SPAWN_ALTITUDE_OFFSET);
                Vec3 cubeVec = new Vec3(cubePt.x, cubePt.y, cubePt.z);
                if (PlanetFrame.CubeFace.detect(cubeVec) != face) {
                    helper.fail("Face detection mismatch on " + planet.name + " for " + face);
                    return;
                }
                double[] uvOut = face.projectUV(cubeVec);
                if (Math.abs(uvOut[0] - clampedU) > 1e-6 || Math.abs(uvOut[1] - clampedV) > 1e-6) {
                    helper.fail("UV projection mismatch on " + planet.name + " " + face);
                    return;
                }

                Quaterniond rFrame = PlanetFrame.frameRotation(planet, face);
                Vector3d spaceUp = rFrame.transform(new Vector3d(0.0, 1.0, 0.0));
                Vector3d faceOut = qPlanet.transform(new Vector3d(face.normalX, face.normalY, face.normalZ));
                if (spaceUp.dot(faceOut) <= 0.5) {
                    helper.fail("Frame up does not point outward from " + planet.name + " face " + face + ": dot=" + spaceUp.dot(faceOut));
                    return;
                }

                double anchorX = 50000.0;
                double anchorZ = -20000.0;
                PlanetFrame.FaceState state =
                        new PlanetFrame.FaceState(face, clampedU, clampedV, anchorX, anchorZ, true, anchorX, anchorZ, true);
                Vector3d planetRel = PlanetFrame.relativeCubeCenterInPlanetDim(planet, state, anchorX, planet.exitHeight, anchorZ);
                Quaterniond planetCubeRot = PlanetFrame.cubeOrientationInPlanetDim(planet, face);

                Vec3 spaceExit = PlanetFrame.computeSpaceExitPos(planet, face, clampedU, clampedV, PlanetFrame.SPAWN_ALTITUDE_OFFSET);
                Vector3d expectedSpaceRel = new Vector3d(
                        OrbitManager.getPlanetX(planet.name) - spaceExit.x,
                        planet.surfaceY - spaceExit.y,
                        OrbitManager.getPlanetZ(planet.name) - spaceExit.z
                );
                Vector3d transformedRel = rFrame.transform(new Vector3d(planetRel));
                if (transformedRel.distance(expectedSpaceRel) > 1e-4) {
                    helper.fail("Cube offset discontinuity on " + planet.name + " " + face + ": diff=" + transformedRel.distance(expectedSpaceRel));
                    return;
                }
                Quaterniond transformedRot = new Quaterniond(rFrame).mul(planetCubeRot).normalize();
                if (Math.abs(transformedRot.dot(qPlanet)) < 0.999999) {
                    helper.fail("Cube orientation discontinuity on " + planet.name + " " + face);
                    return;
                }

                for (double entryDist : new double[] { PlanetFrame.ENTRY_ALTITUDE_OFFSET, 137.0 }) {
                    Vector3d entryLocal = face.pointAtAltitude(planet.collisionRadius, clampedU, clampedV, entryDist);
                    double arrivalY = PlanetFrame.planetArrivalY(planet,
                            PlanetFrame.surfaceDistanceToCube(planet, new Vec3(entryLocal.x, entryLocal.y, entryLocal.z)));
                    Vector3d entryRelPlanet = PlanetFrame.relativeCubeCenterInPlanetDim(planet, state, anchorX, arrivalY, anchorZ);
                    Vec3 spaceEntryPos = PlanetFrame.computeSpaceExitPos(planet, face, clampedU, clampedV, entryDist);
                    Vector3d expectedEntrySpaceRel = new Vector3d(
                            OrbitManager.getPlanetX(planet.name) - spaceEntryPos.x,
                            planet.surfaceY - spaceEntryPos.y,
                            OrbitManager.getPlanetZ(planet.name) - spaceEntryPos.z
                    );
                    if (rFrame.transform(new Vector3d(entryRelPlanet)).distance(expectedEntrySpaceRel) > 1e-4) {
                        helper.fail("Space -> Planet entry discontinuity on " + planet.name + " " + face + " at dist=" + entryDist);
                        return;
                    }
                }
            }
        }
        if (verifiedPlanets < 6) {
            helper.fail("Expected at least 6 planets with dimensions, verified " + verifiedPlanets);
            return;
        }

        CompoundTag root = new CompoundTag();
        PlanetFrame.FaceState earthState =
                new PlanetFrame.FaceState(PlanetFrame.CubeFace.BOTTOM, 100.0, -200.0, 50000.0, -20000.0, true, 50000.0, -20000.0, true);
        PlanetFrame.FaceState marsState =
                new PlanetFrame.FaceState(PlanetFrame.CubeFace.EAST, -300.0, 400.0, -9000.0, 4200.0, true, -9000.0, 4200.0, true);
        PlanetFrame.putToTag(root, OrbitManager.getPlanet("earth"), earthState);
        PlanetFrame.putToTag(root, OrbitManager.getPlanet("mars"), marsState);
        if (!PlanetFrame.getFromTag(root, OrbitManager.getPlanet("earth")).equals(earthState)
                || !PlanetFrame.getFromTag(root, OrbitManager.getPlanet("mars")).equals(marsState)) {
            helper.fail("Per-planet NBT FaceState round-trip failed");
            return;
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void testShipRotationOnPlanetTransit(GameTestHelper helper) {
        ServerLevel overworld = helper.getLevel();
        ServerLevel space = overworld.getServer().getLevel(
                ResourceKey.create(Registries.DIMENSION,
                        ResourceLocation.parse("ad_astranautics:space")));
        if (space == null) {
            // если в тестовом мире нет космоса, проверяем хотя бы математику плана вылета
            OrbitManager.Planet earth = OrbitManager.getPlanet("earth");
            var exitTop = PlanetTransit.resolveExitPlan(earth, 50000.0, -20000.0, null, null);
            Vector3d vUp = exitTop.deltaRotation().transform(new Vector3d(0.0, 50.0, 0.0));
            if (Math.abs(vUp.y - 50.0) > 1e-4) {
                helper.fail("First takeoff should preserve upward velocity");
                return;
            }
            helper.succeed();
            return;
        }

        var container = SubLevelContainer.getContainer(overworld);
        if (container == null) {
            helper.fail("No Sable container in overworld");
            return;
        }
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        Vector3d worldCenter = new Vector3d(origin.getX() + 0.5, origin.getY() + 140.5, origin.getZ() + 0.5);
        Pose3d spawnPose = new Pose3d();
        spawnPose.position().set(worldCenter);
        SubLevel created = container.allocateNewSubLevel(spawnPose);
        if (!(created instanceof ServerSubLevel ssl)) {
            helper.fail("Allocated SubLevel is not ServerSubLevel");
            return;
        }
        try {
            ad_astranautics$buildHollowShip(ssl, worldCenter);
            ad_astranautics$refreshBounds(ssl);

            OrbitManager.Planet earth = OrbitManager.getPlanet("earth");
            double depX = 12345.0;
            double depZ = -6789.0;
            ssl.logicalPose().position().set(depX, earth.exitHeight, depZ);
            ssl.logicalPose().orientation().identity();

            PlanetTransit.warpShipPlanetToSpace(overworld, ssl, space, earth, null);
            Vector3d axisInSpace = ssl.logicalPose().orientation().transform(new Vector3d(0.0, 1.0, 0.0));
            if (axisInSpace.y < 0.99) {
                helper.fail("Expected ship UP to remain UP after TOP exit, got " + axisInSpace);
                return;
            }
            PlanetFrame.FaceState saved = PlanetFrame.getShipState(ssl, earth);
            if (!saved.hasDeparture() || Math.abs(saved.departureX() - depX) > 1e-4 || Math.abs(saved.departureZ() - depZ) > 1e-4) {
                helper.fail("Ship did not retain departure coordinates: " + saved);
                return;
            }

            OrbitManager.setVirtualTime(0.0);
            OrbitManager.updateCachesSync();
            Vec3 bottomEntryLocal = new Vec3(300.0, -earth.collisionRadius, -400.0);
            PlanetTransit.warpShipSpaceToPlanet(space, ssl, overworld, earth, bottomEntryLocal, null);
            if (Math.abs(ssl.logicalPose().position().x() - depX) > 1.0 || Math.abs(ssl.logicalPose().position().z() - depZ) > 1.0) {
                helper.fail("Return did not restore saved Earth departure coords: " + ssl.logicalPose().position());
                return;
            }
            if (PlanetFrame.getShipState(ssl, earth).face() != PlanetFrame.CubeFace.BOTTOM) {
                helper.fail("Expected BOTTOM face saved on ship");
                return;
            }
            Vector3d noseOnEarth = ssl.logicalPose().orientation().transform(new Vector3d(0.0, 1.0, 0.0));
            if (noseOnEarth.y > -0.99) {
                helper.fail("Entering BOTTOM face upward should point ship nose downward on Earth, got " + noseOnEarth);
                return;
            }

            ssl.logicalPose().orientation().identity();
            ssl.logicalPose().position().set(depX, earth.exitHeight, depZ);
            PlanetTransit.warpShipPlanetToSpace(overworld, ssl, space, earth, null);
            Vector3d bottomExitNose = ssl.logicalPose().orientation().transform(new Vector3d(0.0, 1.0, 0.0));
            if (bottomExitNose.y > -0.99) {
                helper.fail("Second takeoff after BOTTOM entry should exit pointing -Y in Space, got " + bottomExitNose);
                return;
            }
            helper.succeed();
        } finally {
            ServerLevel curr = (ServerLevel) ssl.getLevel();
            var c = SubLevelContainer.getContainer(curr);
            if (c != null) {
                Vector2i grid = c.getOrigin();
                c.removeSubLevel(ssl.getPlot().plotPos.x - grid.x, ssl.getPlot().plotPos.z - grid.y,
                        SubLevelRemovalReason.REMOVED);
            }
        }
    }

    @GameTest(template = "empty")
    public static void testSkySynchronizationAndVisibilityContinuity(GameTestHelper helper) {
        OrbitManager.setVirtualTime(4321.0);
        OrbitManager.updateCachesSync();

        for (OrbitManager.Planet planet : OrbitManager.getPlanets()) {
            if (planet.isStar) continue;

            double px = OrbitManager.getPlanetX(planet.name);
            double py = planet.surfaceY;
            double pz = OrbitManager.getPlanetZ(planet.name);
            double faceU = 310.0;
            double faceV = -420.0;
            double anchorX = 1000.0;
            double anchorZ = -2000.0;
            double exitY = PlanetFrame.resolvedVisualExitY(planet);
            double entryY = PlanetFrame.planetArrivalY(
                    planet, PlanetFrame.ENTRY_ALTITUDE_OFFSET);

            for (PlanetFrame.CubeFace face : PlanetFrame.CubeFace.values()) {
                var state = new PlanetFrame.FaceState(
                        face, faceU, faceV, anchorX, anchorZ, true, anchorX, anchorZ, true);

                Vector3d virtualExit = PlanetFrame.virtualSpaceCameraPos(
                        planet, state, anchorX, exitY, anchorZ);
                Vec3 spaceExit = PlanetFrame.computeSpaceExitPos(
                        planet, face, faceU, faceV, PlanetFrame.SPAWN_ALTITUDE_OFFSET);
                if (Math.abs(virtualExit.x - spaceExit.x) > 1e-4
                        || Math.abs(virtualExit.y - spaceExit.y) > 1e-4
                        || Math.abs(virtualExit.z - spaceExit.z) > 1e-4) {
                    helper.fail("virtualSpaceCameraPos exit mismatch for " + planet.name + "/" + face + ": " + virtualExit + " vs " + spaceExit);
                    return;
                }

                Vector3d virtualEntry = PlanetFrame.virtualSpaceCameraPos(
                        planet, state, anchorX, entryY, anchorZ);
                Vec3 spaceEntry = PlanetFrame.computeSpaceExitPos(
                        planet, face, faceU, faceV, PlanetFrame.ENTRY_ALTITUDE_OFFSET);
                if (Math.abs(virtualEntry.x - spaceEntry.x) > 1e-4
                        || Math.abs(virtualEntry.y - spaceEntry.y) > 1e-4
                        || Math.abs(virtualEntry.z - spaceEntry.z) > 1e-4) {
                    helper.fail("virtualSpaceCameraPos entry mismatch for " + planet.name + "/" + face + ": " + virtualEntry + " vs " + spaceEntry);
                    return;
                }

                Vector3d relCenter = PlanetFrame.relativeCubeCenterInPlanetDim(
                        planet, state, anchorX, exitY, anchorZ);
                Vector3d reconstructedCam = new Vector3d(px, py, pz)
                        .sub(PlanetFrame.frameRotation(planet, face).transform(new Vector3d(relCenter)));
                if (reconstructedCam.distance(virtualExit) > 1e-4) {
                    helper.fail("Frame/relCenter inconsistency for " + planet.name + "/" + face + ": " + reconstructedCam + " vs " + virtualExit);
                    return;
                }
            }

            double exitAlt = PlanetFrame.surfaceVisualAltitudeOffset(planet, exitY);
            double entryAlt = PlanetFrame.surfaceVisualAltitudeOffset(planet, entryY);
            for (String body : new String[]{"sun", "blue_sun", "moon", "mars", "venus"}) {
                float pExitVis = PlanetFrame.celestialVisibilityForAltitude(body, planet, exitAlt);
                float sExitVis = PlanetFrame.celestialVisibilityForAltitude(
                        body, planet, PlanetFrame.SPAWN_ALTITUDE_OFFSET);
                float pEntryVis = PlanetFrame.celestialVisibilityForAltitude(body, planet, entryAlt);
                float sEntryVis = PlanetFrame.celestialVisibilityForAltitude(
                        body, planet, PlanetFrame.ENTRY_ALTITUDE_OFFSET);
                if (Math.abs(pExitVis - sExitVis) > 1e-5f || Math.abs(pEntryVis - sEntryVis) > 1e-5f) {
                    helper.fail("Visibility discontinuity for " + body + " on " + planet.name);
                    return;
                }
            }
        }

        OrbitManager.Planet earth = OrbitManager.getPlanet("earth");
        OrbitManager.Planet glacio = OrbitManager.getPlanet("glacio");
        OrbitManager.Planet moon = OrbitManager.getPlanet("moon");

        if (!PlanetFrame.isYellowSunHost(earth)
                || PlanetFrame.isYellowSunHost(glacio)) {
            helper.fail("Expected earth -> Yellow Sun host and glacio -> Blue Sun host");
            return;
        }
        if (PlanetFrame.celestialVisibilityForAltitude("moon", earth, 200.0) != 0.0f
                || PlanetFrame.celestialVisibilityForAltitude("moon", earth, 870.0) <= 0.1f
                || PlanetFrame.celestialVisibilityForAltitude("moon", earth, 1500.0) != 1.0f
                || PlanetFrame.celestialVisibilityForAltitude("moon", moon, 200.0) != 1.0f) {
            helper.fail("Unexpected orbital moon atmospheric fade profile");
            return;
        }
        if (PlanetFrame.celestialVisibilityForAltitude("blue_sun", earth, 200.0) != 0.0f
                || PlanetFrame.celestialVisibilityForAltitude("blue_sun", earth, 2800.0) != 1.0f
                || PlanetFrame.celestialVisibilityForAltitude("sun", glacio, 200.0) != 0.0f
                || PlanetFrame.celestialVisibilityForAltitude("sun", glacio, 2800.0) != 1.0f) {
            helper.fail("Unexpected foreign sun atmospheric fade profile");
            return;
        }

        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void testSubLevelRapierCollision(GameTestHelper helper) {
        ServerLevel overworld = helper.getLevel();
        var owContainer = SubLevelContainer.getContainer(overworld);
        var owPhysics = SubLevelPhysicsSystem.require(overworld);
        if (!(owContainer instanceof ServerSubLevelContainer owServerContainer)) {
            helper.fail("Overworld container not ServerSubLevelContainer");
            return;
        }

        BlockPos absOrigin = helper.absolutePos(BlockPos.ZERO);
        int floorY = absOrigin.getY() + 10;
        for (int dx = -4; dx <= 8; dx++) {
            for (int dz = -4; dz <= 8; dz++) {
                overworld.setBlock(new BlockPos(absOrigin.getX() + dx, floorY, absOrigin.getZ() + dz),
                        Blocks.STONE.defaultBlockState(), 3);
            }
        }

        var poseFall = new Pose3d();
        poseFall.position().set(absOrigin.getX() + 2.5, floorY + 2.5, absOrigin.getZ() + 2.5);
        ServerSubLevel fallShip = (ServerSubLevel) owContainer.allocateNewSubLevel(poseFall);

        var poseA = new Pose3d();
        poseA.position().set(absOrigin.getX() - 10.0, floorY + 40.0, absOrigin.getZ() + 2.5);
        ServerSubLevel shipA = (ServerSubLevel) owContainer.allocateNewSubLevel(poseA);

        var poseB = new Pose3d();
        poseB.position().set(absOrigin.getX() - 7.0, floorY + 40.0, absOrigin.getZ() + 2.5);
        ServerSubLevel shipB = (ServerSubLevel) owContainer.allocateNewSubLevel(poseB);

        try {
            // корабли 1x1x1 тут специально ловят краевой случай октодерева где min равен max
            ad_astranautics$populateTestBox(fallShip, -1, 0, -1, 1, 0, 1);
            ad_astranautics$populateTestBox(shipA, 0, 0, 0, 0, 0, 0);
            ad_astranautics$populateTestBox(shipB, 0, 0, 0, 0, 0, 0);

            var pipeline = owPhysics.getPipeline();
            pipeline.tick();
            ad_astranautics$uploadShipToPipeline(fallShip, pipeline);
            ad_astranautics$uploadShipToPipeline(shipA, pipeline);
            ad_astranautics$uploadShipToPipeline(shipB, pipeline);

            owContainer.tick();
            owPhysics.tick(owServerContainer);

            RigidBodyHandle.of(shipA)
                    .addLinearAndAngularVelocity(new Vector3d(6.0, 4.0, 0.0), new Vector3d());
            RigidBodyHandle.of(shipB)
                    .addLinearAndAngularVelocity(new Vector3d(-6.0, 4.0, 0.0), new Vector3d());

            for (int t = 0; t < 35; t++) {
                owContainer.tick();
                owPhysics.tick(owServerContainer);
            }
            double fallYAfter = fallShip.logicalPose().position().y();
            double ax = shipA.logicalPose().position().x();
            double bx = shipB.logicalPose().position().x();
            if (fallYAfter < floorY + 0.8) {
                helper.fail("Overworld SubLevel passed through static stone floor! floorY=" + floorY + ", shipY=" + fallYAfter
                        + " (A.x=" + ax + ", B.x=" + bx + ")");
                return;
            }
            if (ax >= bx - 0.5) {
                helper.fail("SubLevel-vs-SubLevel 1x1x1 passed through each other! A.x=" + ax + ", B.x=" + bx
                        + " (initial A.x=" + (absOrigin.getX() - 10.0) + ", B.x=" + (absOrigin.getX() - 7.0) + ")");
                return;
            }
            helper.succeed();
        } finally {
            Vector2i owGrid = owServerContainer.getOrigin();
            owServerContainer.removeSubLevel(fallShip.getPlot().plotPos.x - owGrid.x, fallShip.getPlot().plotPos.z - owGrid.y,
                    SubLevelRemovalReason.REMOVED);
            owServerContainer.removeSubLevel(shipA.getPlot().plotPos.x - owGrid.x, shipA.getPlot().plotPos.z - owGrid.y,
                    SubLevelRemovalReason.REMOVED);
            owServerContainer.removeSubLevel(shipB.getPlot().plotPos.x - owGrid.x, shipB.getPlot().plotPos.z - owGrid.y,
                    SubLevelRemovalReason.REMOVED);
            owServerContainer.processSubLevelRemovals();
        }
    }

    @GameTest(template = "empty")
    public static void testEmbeddedAccessorRapierCollision(GameTestHelper helper) {
        ServerLevel overworld = helper.getLevel();
        var owContainer = SubLevelContainer.getContainer(overworld);
        var owPhysics = SubLevelPhysicsSystem.require(overworld);
        if (!(owContainer instanceof ServerSubLevelContainer owServerContainer)) {
            helper.fail("Overworld container not ServerSubLevelContainer");
            return;
        }

        BlockPos absOrigin = helper.absolutePos(BlockPos.ZERO);
        var poseA = new Pose3d();
        poseA.position().set(absOrigin.getX() - 15.0, absOrigin.getY() + 60.0, absOrigin.getZ() + 2.5);
        ServerSubLevel dynA = (ServerSubLevel) owContainer.allocateNewSubLevel(poseA);

        var poseB = new Pose3d();
        poseB.position().set(absOrigin.getX() - 12.0, absOrigin.getY() + 60.0, absOrigin.getZ() + 2.5);
        ServerSubLevel dynB = (ServerSubLevel) owContainer.allocateNewSubLevel(poseB);

        try {
            dynA.getPlot().newEmptyChunk(dynA.getPlot().getCenterChunk());
            dynB.getPlot().newEmptyChunk(dynB.getPlot().getCenterChunk());
            var accessorA = dynA.getPlot().getEmbeddedLevelAccessor();
            var accessorB = dynB.getPlot().getEmbeddedLevelAccessor();
            var stone = Blocks.STONE.defaultBlockState();
            for (int dx = 0; dx <= 1; dx++) {
                for (int dy = 0; dy <= 1; dy++) {
                    for (int dz = 0; dz <= 1; dz++) {
                        accessorA.setBlock(new BlockPos(dx, dy, dz), stone, 3);
                        accessorB.setBlock(new BlockPos(dx, dy, dz), stone, 3);
                    }
                }
            }

            var chunkA = dynA.getPlot().getCenterChunk();
            if (ShipyardManager.isStoredInShipyard(overworld, chunkA.x, chunkA.z)) {
                helper.fail("Native Overworld SubLevel incorrectly classified as stored in shipyard");
                return;
            }
            if (ShipyardManager.getSubLevelForPlot(overworld.getServer(), dynA.getPlot().getCenterBlock()) != dynA) {
                helper.fail("getSubLevelForPlot did not return dynA");
                return;
            }
            if (ShipyardManager.isShipyardPlot(chunkA.x, chunkA.z)) {
                helper.fail("getSubLevelForPlot polluted SHIPS_BY_PLOT for native SubLevel");
                return;
            }

            owContainer.tick();
            owPhysics.tick(owServerContainer);

            RigidBodyHandle.of(dynA)
                    .addLinearAndAngularVelocity(new Vector3d(6.0, 4.0, 0.0), new Vector3d());
            RigidBodyHandle.of(dynB)
                    .addLinearAndAngularVelocity(new Vector3d(-6.0, 4.0, 0.0), new Vector3d());

            StringBuilder trace = new StringBuilder();
            for (int t = 0; t < 35; t++) {
                owContainer.tick();
                owPhysics.tick(owServerContainer);
                if (t < 10 || t == 34) {
                    trace.append(String.format(" [t%d:%.2f/%.2f]", t, dynA.logicalPose().position().x(), dynB.logicalPose().position().x()));
                }
            }

            double ax = dynA.logicalPose().position().x();
            double bx = dynB.logicalPose().position().x();
            if (ax >= bx - 0.5) {
                var comA = dynA.getMassTracker().getCenterOfMass();
                var comB = dynB.getMassTracker().getCenterOfMass();
                var bbA = dynA.getPlot().getBoundingBox();
                var bbB = dynB.getPlot().getBoundingBox();
                helper.fail("EmbeddedPlotLevelAccessor SubLevels passed through each other! A.x=" + ax + ", B.x=" + bx
                        + ", comA=" + comA + ", comB=" + comB + ", bbA=" + bbA + ", bbB=" + bbB
                        + ", rotPtA=" + dynA.logicalPose().rotationPoint() + ", rotPtB=" + dynB.logicalPose().rotationPoint() + trace);
                return;
            }
            helper.succeed();
        } finally {
            Vector2i owGrid = owServerContainer.getOrigin();
            if (!dynA.isRemoved()) {
                owServerContainer.removeSubLevel(dynA.getPlot().plotPos.x - owGrid.x, dynA.getPlot().plotPos.z - owGrid.y,
                        SubLevelRemovalReason.REMOVED);
            }
            if (!dynB.isRemoved()) {
                owServerContainer.removeSubLevel(dynB.getPlot().plotPos.x - owGrid.x, dynB.getPlot().plotPos.z - owGrid.y,
                        SubLevelRemovalReason.REMOVED);
            }
            owServerContainer.processSubLevelRemovals();
        }
    }

    @GameTest(template = "empty")
    public static void testSubLevelDisassemblyKeepsNearbyEntity(GameTestHelper helper) {
        ServerLevel ow = helper.getLevel();
        var container = SubLevelContainer.getContainer(ow);
        if (container == null) {
            helper.fail("No Sable container in overworld");
            return;
        }

        BlockPos anchor = helper.absolutePos(new BlockPos(2, 2, 2));
        BlockPos b1 = anchor;
        BlockPos b2 = anchor.offset(1, 0, 0);
        ow.setBlock(b1, Blocks.STONE.defaultBlockState(), 3);
        ow.setBlock(b2, Blocks.STONE.defaultBlockState(), 3);

        var blocks = List.of(b1, b2);
        var bounds = new BoundingBox3i(
                b1.getX(), b1.getY(), b1.getZ(), b2.getX(), b2.getY(), b2.getZ());

        var ship = SubLevelAssemblyHelper.assembleBlocks(ow, anchor, blocks, bounds);
        if (ship == null) {
            helper.fail("Failed to assemble SubLevel");
            return;
        }

        ArmorStand gameplayStand = new ArmorStand(
                ow, anchor.getX() + 0.5, anchor.getY() + 1.0, anchor.getZ() + 0.5);
        ow.addFreshEntity(gameplayStand);

        BlockPos plotAnchor = ship.getPlot().getCenterBlock();
        try {
            Class<?> simHelper = Class.forName("dev.simulated_team.simulated.util.SimAssemblyHelper");
            java.lang.reflect.Method disassemble = simHelper.getMethod(
                    "disassembleSubLevel",
                    Level.class,
                    SubLevel.class,
                    BlockPos.class,
                    BlockPos.class,
                    Rotation.class,
                    boolean.class
            );
            disassemble.invoke(null, ow, ship, plotAnchor, anchor, Rotation.NONE, false);

            if (Math.abs(gameplayStand.getX() - (anchor.getX() + 0.5)) > 2.0
                    || Math.abs(gameplayStand.getZ() - (anchor.getZ() + 0.5)) > 2.0) {
                helper.fail("Gameplay entity was wrongly shifted during disassembly! pos=" + gameplayStand.position());
                return;
            }
            if (!ow.getBlockState(b1).is(Blocks.STONE)
                    || !ow.getBlockState(b2).is(Blocks.STONE)) {
                helper.fail("Disassembled blocks were not placed back into Overworld");
                return;
            }
            helper.succeed();
        } catch (ReflectiveOperationException e) {
            helper.fail("disassembleSubLevel threw: " + e);
        } finally {
            gameplayStand.discard();
            ow.removeBlock(b1, false);
            ow.removeBlock(b2, false);
        }
    }

    private static void ad_astranautics$populateTestBox(
            ServerSubLevel ship,
            int minX, int minY, int minZ, int maxX, int maxY, int maxZ
    ) {
        var plot = ship.getPlot();
        plot.newEmptyChunk(plot.getCenterChunk());
        var chunk = plot.getChunk(plot.toLocal(plot.getCenterChunk()));
        BlockPos c = plot.getCenterBlock();
        BlockState stone = Blocks.STONE.defaultBlockState();
        for (int dx = minX; dx <= maxX; dx++) {
            for (int dy = minY; dy <= maxY; dy++) {
                for (int dz = minZ; dz <= maxZ; dz++) {
                    BlockPos p = c.offset(dx, dy, dz);
                    chunk.getSection(chunk.getSectionIndex(p.getY()))
                            .setBlockState(p.getX() & 15, p.getY() & 15, p.getZ() & 15, stone, false);
                }
            }
        }
        plot.setBoundingBox(new BoundingBox3i(
                c.getX() + minX, c.getY() + minY, c.getZ() + minZ,
                c.getX() + maxX, c.getY() + maxY, c.getZ() + maxZ));
        ship.buildMassTracker();
        ship.updateMergedMassData(1.0F);
        if (ship.getMassTracker().getCenterOfMass() != null) {
            ship.logicalPose().rotationPoint().set(ship.getMassTracker().getCenterOfMass());
        }
        ship.updateLastPose();
        ad_astranautics$refreshBounds(ship);
    }

    private static void ad_astranautics$uploadShipToPipeline(
            ServerSubLevel ship,
            PhysicsPipeline pipeline
    ) {
        pipeline.onStatsChanged(ship);
        for (var holder : ship.getPlot().getLoadedChunks()) {
            var c = holder.getChunk();
            if (c == null) continue;
            var global = c.getPos();
            for (int i = 0; i < c.getSectionsCount(); i++) {
                var section = c.getSections()[i];
                if (!section.hasOnlyAir()) {
                    pipeline.handleChunkSectionAddition(section, global.x, c.getSectionYFromSectionIndex(i), global.z, true);
                }
            }
        }
        pipeline.onStatsChanged(ship);
    }

    @GameTest(template = "empty")
    public static void testShipSplitPreservesComponents(GameTestHelper helper) {
        ServerLevel overworld = helper.getLevel();
        var container = SubLevelContainer.getContainer(overworld);
        var physics = SubLevelPhysicsSystem.require(overworld);
        if (!(container instanceof ServerSubLevelContainer owContainer)) {
            helper.fail("Overworld container not ServerSubLevelContainer");
            return;
        }
        ServerLevel shipyard = ShipyardManager.getShipyardLevel(overworld.getServer());
        ServerLevel blockLevel = shipyard != null ? shipyard : overworld;

        BlockPos absOrigin = helper.absolutePos(new BlockPos(4, 2, 4));
        overworld.setBlock(absOrigin, Blocks.GLOWSTONE.defaultBlockState(), 3);
        var ship = SubLevelAssemblyHelper.assembleBlocks(
                overworld,
                absOrigin,
                List.of(absOrigin),
                new BoundingBox3i(
                        absOrigin.getX(), absOrigin.getY(), absOrigin.getZ(),
                        absOrigin.getX(), absOrigin.getY(), absOrigin.getZ()));
        if (ship == null) {
            helper.fail("Failed to assemble initial 1-block ship");
            return;
        }

        BlockPos posA = ship.getPlot().getCenterBlock();
        BlockPos posB = posA.offset(1, 0, 0);
        BlockPos posC = posA.offset(2, 0, 0);

        try {
            blockLevel.setBlock(posB, Blocks.STONE.defaultBlockState(), 3);
            blockLevel.setBlock(posC, Blocks.GOLD_BLOCK.defaultBlockState(), 3);

            for (int t = 0; t < 5; t++) {
                owContainer.tick();
                physics.tick(owContainer);
            }

            blockLevel.destroyBlock(posB, false);

            for (int t = 0; t < 20; t++) {
                owContainer.tick();
                physics.tick(owContainer);
                owContainer.processSubLevelRemovals();
            }

            boolean foundA = false;
            boolean foundC = false;
            for (var sl : owContainer.getAllSubLevels()) {
                if (sl.isRemoved()) continue;
                var plot = sl.getPlot();
                if (plot == null) continue;
                var bounds = plot.getBoundingBox();
                for (int x = bounds.minX(); x <= bounds.maxX(); x++) {
                    for (int y = bounds.minY(); y <= bounds.maxY(); y++) {
                        for (int z = bounds.minZ(); z <= bounds.maxZ(); z++) {
                            var p = new BlockPos(x, y, z);
                            var bs = blockLevel.getBlockState(p);
                            if (bs.is(Blocks.GLOWSTONE)) foundA = true;
                            if (bs.is(Blocks.GOLD_BLOCK)) foundC = true;
                        }
                    }
                }
            }
            if (!foundA || !foundC) {
                helper.fail("Split lost blocks! foundA=" + foundA + ", foundC=" + foundC
                        + ", activeSubLevels=" + owContainer.getAllSubLevels().size()
                        + ", posA_state=" + blockLevel.getBlockState(posA)
                        + ", posC_state=" + blockLevel.getBlockState(posC));
                return;
            }
            helper.succeed();
        } finally {
            for (var sl : List.copyOf(owContainer.getAllSubLevels())) {
                if (!sl.isRemoved()) {
                    var grid = owContainer.getOrigin();
                    owContainer.removeSubLevel(sl.getPlot().plotPos.x - grid.x, sl.getPlot().plotPos.z - grid.y,
                            SubLevelRemovalReason.REMOVED);
                }
            }
            owContainer.processSubLevelRemovals();
        }
    }

    @GameTest(template = "empty", batch = "stress_benchmark")
    public static void testFastSpinningSpacePlotsStaySmooth(GameTestHelper helper) {
        ServerLevel space = helper.getLevel().getServer().getLevel(SpaceUtil.SPACE);
        ServerLevel targetLevel = space != null ? space : helper.getLevel();
        var container = SubLevelContainer.getContainer(targetLevel);
        var physics = SubLevelPhysicsSystem.require(targetLevel);
        if (!(container instanceof ServerSubLevelContainer spaceContainer)) {
            helper.fail("Target container not ServerSubLevelContainer");
            return;
        }

        List<ServerSubLevel> spawned = new ArrayList<>();
        List<ChunkPos> forcedChunks = new ArrayList<>();
        try {
            var pipeline = physics.getPipeline();
            var anchor = helper.absolutePos(BlockPos.ZERO);
            double baseX = space != null ? -1_405_500.0 : anchor.getX() + 4096.0;
            double baseY = space != null ? 20_240.0 : 320.0;
            double baseZ = space != null ? 10_949_300.0 : anchor.getZ() + 4096.0;
            if (space == null) {
                LongSet alreadyForced = targetLevel.getForcedChunks();
                int acx = Mth.floor(baseX) >> 4;
                int acz = Mth.floor(baseZ) >> 4;
                for (int cx = acx - 3; cx <= acx + 12; cx++) {
                    for (int cz = acz - 6; cz <= acz + 8; cz++) {
                        if (!alreadyForced.contains(ChunkPos.asLong(cx, cz))) {
                            targetLevel.setChunkForced(cx, cz, true);
                            forcedChunks.add(new ChunkPos(cx, cz));
                        }
                    }
                }
            }
            for (int i = 0; i < 6; i++) {
                var pose = new Pose3d();
                pose.position().set(baseX + (i % 3) * 14.0, baseY + i * 24.0, baseZ + (i / 3) * 14.0);
                var ship = (ServerSubLevel) spaceContainer.allocateNewSubLevel(pose);
                ad_astranautics$populateTestBox(ship, -1, 0, -1, 1, 1, 1);
                ad_astranautics$uploadShipToPipeline(ship, pipeline);
                SpacePhysicsManager.getInstance().setVelocities(
                        ship,
                        new Vector3d(24.0, 2.0, -12.0),
                        new Vector3d(18.0, 14.0, -12.0)
                );
                spawned.add(ship);
            }

            // прогрев JIT перед замером
            for (int t = 0; t < 20; t++) {
                spaceContainer.tick();
                physics.tick(spaceContainer);
                ShipyardManager.tick(targetLevel.getServer());
            }

            long maxNanos = 0L;
            long totalNanos = 0L;
            int ticks = 80;
            for (int t = 0; t < ticks; t++) {
                long t0 = System.nanoTime();
                spaceContainer.tick();
                physics.tick(spaceContainer);
                ShipyardManager.tick(targetLevel.getServer());
                long dt = System.nanoTime() - t0;
                totalNanos += dt;
                if (dt > maxNanos) {
                    maxNanos = dt;
                }
            }

            for (int i = 0; i < spawned.size(); i++) {
                helper.assertTrue(!spawned.get(i).isRemoved(), "Stress benchmark plot " + i + " must remain active through all ticks");
            }
            double avgMs = (totalNanos / (double) ticks) / 1_000_000.0;
            double maxMs = maxNanos / 1_000_000.0;
            LoggerFactory.getLogger("AdAstranautics/Test").info(
                    "Fast spinning 6-plot stress benchmark ({}): avg={} ms, max={} ms",
                    targetLevel.dimension().location(),
                    String.format(Locale.ROOT, "%.3f", avgMs),
                    String.format(Locale.ROOT, "%.3f", maxMs));
            if (avgMs > 15.0 || maxMs > 30.0) {
                helper.fail(String.format(Locale.ROOT,
                        "Fast spinning space plots spiked tick time: avg=%.2f ms, max=%.2f ms", avgMs, maxMs));
                return;
            }
            helper.succeed();
        } finally {
            for (var sl : spawned) {
                if (sl != null && !sl.isRemoved() && sl.getPlot() != null && sl.getPlot().plotPos != null) {
                    var grid = spaceContainer.getOrigin();
                    spaceContainer.removeSubLevel(sl.getPlot().plotPos.x - grid.x, sl.getPlot().plotPos.z - grid.y,
                            SubLevelRemovalReason.REMOVED);
                }
            }
            spaceContainer.processSubLevelRemovals();
            for (var cp : forcedChunks) {
                targetLevel.setChunkForced(cp.x, cp.z, false);
            }
        }
    }

    @GameTest(template = "empty")
    public static void testStandingPassengerTransitionLookAndDuplicatePlotGuard(GameTestHelper helper) {
        ServerLevel overworld = helper.getLevel();
        ServerLevel space = overworld.getServer().getLevel(SpaceUtil.SPACE);
        if (space == null) {
            helper.succeed();
            return;
        }
        ServerSubLevelContainer overworldContainer =
                ServerSubLevelContainer.getContainer(overworld);
        ServerSubLevelContainer spaceContainer =
                ServerSubLevelContainer.getContainer(space);
        if (overworldContainer == null || spaceContainer == null) {
            helper.fail("Missing SubLevelContainers");
            return;
        }

        Pose3d oldPose = new Pose3d();
        Pose3d newPose = new Pose3d();
        newPose.orientation().rotationY(Math.PI * 0.5);
        ArmorStand dummy =
                new ArmorStand(space, 10.0, 220.0, 10.0);
        dummy.setYRot(0.0f);
        dummy.setXRot(15.0f);
        float[] rotatedLook = ShipDimensionTeleporter
                .computeTransformedLook(dummy, oldPose, newPose);
        // поворот +Z на +90 вокруг Y дает +X, в майнкрафте это yaw = -90
        helper.assertTrue(Math.abs(Mth.wrapDegrees(rotatedLook[0] - (-90.0f))) < 1.0f
                && Math.abs(rotatedLook[1] - 15.0f) < 1.0f,
                "Standing look transform must rotate +90 deg around Y cleanly, got yaw=" + rotatedLook[0] + " pitch=" + rotatedLook[1]);

        var anchor = helper.absolutePos(BlockPos.ZERO);
        Pose3d startPose = new Pose3d();
        startPose.position().set(1200.0, 220.0, -800.0);
        ServerSubLevel ship =
                (ServerSubLevel) spaceContainer.allocateNewSubLevel(startPose);
        try {
            var plot = ship.getPlot();
            var centerChunk = plot.getCenterChunk();
            plot.newEmptyChunk(centerChunk);
            BlockPos deckPos = centerChunk.getMiddleBlockPosition(130);
            ServerLevel shipyard =
                    ShipyardManager.getShipyardLevel(overworld.getServer());
            ServerLevel blockLevel = shipyard != null ? shipyard : space;
            blockLevel.setBlock(deckPos, Blocks.IRON_BLOCK.defaultBlockState(), 3);
            ship.buildMassTracker();

            Vec3 localDeckTop = Vec3.atBottomCenterOf(deckPos.above());
            Vec3 startWorldEntity = ship.logicalPose().transformPosition(localDeckTop);
            ArmorStand passenger =
                    new ArmorStand(space, startWorldEntity.x, startWorldEntity.y, startWorldEntity.z);
            passenger.setYRot(0.0f);
            passenger.setXRot(0.0f);
            space.addFreshEntity(passenger);

            Vector3d destShipPos = new Vector3d(anchor.getX() + 0.5, 450.0, anchor.getZ() + 0.5);
            Quaterniond deltaRot = new Quaterniond().rotationY(Math.PI * 0.5);
            ShipDimensionTeleporter.warpSubLevel(
                    ship, overworld, destShipPos, deltaRot, true);

            helper.assertTrue(ship.getLevel() == overworld, "Ship must move into Overworld");
            Entity migrated = overworld.getEntity(passenger.getUUID());
            helper.assertTrue(migrated != null && Math.abs(migrated.getX()) < 20_000_000.0 && Math.abs(migrated.getZ()) < 20_000_000.0,
                    "Standing entity must migrate to normal world coords, got " + (migrated != null ? migrated.position() : null));
            Vec3 expectedWorld = ship.logicalPose().transformPosition(localDeckTop);
            helper.assertTrue(migrated.position().distanceTo(expectedWorld) < 0.1,
                    "Standing entity must remain on exact ship-local deck spot (" + expectedWorld + "), got " + migrated.position());

            var guardResult = spaceContainer.allocateSubLevel(
                    ship.getUniqueId(),
                    plot.plotPos.x - spaceContainer.getOrigin().x,
                    plot.plotPos.z - spaceContainer.getOrigin().y,
                    new Pose3d());
            helper.assertTrue(guardResult == ship,
                    "Duplicate allocation for live ship UUID in another dimension must return existing live SubLevel instead of allocating a duplicate");
        } finally {
            if (!ship.isRemoved() && ship.getPlot() != null && ship.getPlot().plotPos != null) {
                var targetContainer = ServerSubLevelContainer.getContainer((ServerLevel) ship.getLevel());
                if (targetContainer != null) {
                    var orig = targetContainer.getOrigin();
                    targetContainer.removeSubLevel(ship.getPlot().plotPos.x - orig.x, ship.getPlot().plotPos.z - orig.y,
                            SubLevelRemovalReason.REMOVED);
                    targetContainer.processSubLevelRemovals();
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void testMultiplayerShipPlotHangingAndRetainedEntities(GameTestHelper helper) {
        ServerLevel overworld = helper.getLevel();
        ServerLevel shipyard =
                ShipyardManager.getShipyardLevel(overworld.getServer());
        ServerLevel space =
                overworld.getServer().getLevel(SpaceUtil.SPACE);
        ServerLevel blockLevel = shipyard != null ? shipyard : overworld;
        ServerLevel warpDestLevel = space != null
                ? space
                : overworld.getServer().getLevel(Level.END);

        BlockPos anchor = helper.absolutePos(new BlockPos(2, 40, 2));
        List<BlockPos> blocks = new ArrayList<>();
        BlockState stone = Blocks.STONE.defaultBlockState();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = 0; dy <= 3; dy++) {
                BlockPos wallPos = anchor.offset(dx, dy, 0);
                overworld.setBlock(wallPos, stone, 3);
                blocks.add(wallPos);
            }
            BlockPos floorPos = anchor.offset(dx, -1, 1);
            overworld.setBlock(floorPos, stone, 3);
            blocks.add(floorPos);
        }
        var bounds = new BoundingBox3i(
                anchor.getX() - 2, anchor.getY() - 1, anchor.getZ(),
                anchor.getX() + 2, anchor.getY() + 3, anchor.getZ() + 1);
        ServerSubLevel ship = shipyard != null
                ? ShipyardAssemblyPipeline.assemble(overworld, anchor, blocks, bounds)
                : SubLevelAssemblyHelper.assembleBlocks(overworld, anchor, blocks, bounds);
        if (ship == null) {
            helper.fail("Failed to assemble ship SubLevel");
            return;
        }
        ShipyardManager.registerShip(ship);
        PlotLightingHelper.registerHoldersInChunkMap(overworld, ship.getPlot());

        var placerPackets = new ArrayList<Packet<?>>();
        var observerPackets = new ArrayList<Packet<?>>();
        ServerPlayer placer = ad_astranautics$makeTestServerPlayer(
                overworld, "PlacerPlayer", UUID.randomUUID(), placerPackets);
        ServerPlayer observer = ad_astranautics$makeTestServerPlayer(
                overworld, "ObserverPlayer", UUID.randomUUID(), observerPackets);
        List<Entity> spawnedEntities = new ArrayList<>();
        try {
            BlockPos plotWallCenter = ship.getPlot().getCenterBlock();
            Vec3 deckWorld = ship.logicalPose().transformPosition(
                    Vec3.atCenterOf(plotWallCenter.offset(0, 0, 2)));
            placer.setPos(deckWorld.x, deckWorld.y, deckWorld.z);
            observer.setPos(deckWorld.x + 1.0, deckWorld.y, deckWorld.z);
            ship.getTrackingPlayers().add(placer.getGameProfile().getId());
            ship.getTrackingPlayers().add(observer.getGameProfile().getId());
            ship.getTrackingPlayers().add(placer.getUUID());
            ship.getTrackingPlayers().add(observer.getUUID());

            var owEntityManager = ((ServerLevelEntityManagerAccessor) overworld)
                    .ad_astranautics$getEntityManager();
            helper.assertTrue(owEntityManager.canPositionTick(new ChunkPos(plotWallCenter)),
                    "Shipyard-backed plot chunks must be ENTITY_TICKING in Overworld entityManager");

            BlockPos frameWall = plotWallCenter.offset(-1, 1, 0);
            BlockPos glowFrameWall = plotWallCenter.offset(0, 1, 0);
            BlockPos paintingWall = plotWallCenter.offset(1, 1, 0);
            BlockPos armorStandFloor = plotWallCenter.offset(0, -1, 1);

            ad_astranautics$placeOnShipPlot(helper, overworld, blockLevel, placer,
                    new ItemStack(Items.ITEM_FRAME),
                    frameWall, Direction.SOUTH, "ItemFrame");
            ad_astranautics$placeOnShipPlot(helper, overworld, blockLevel, placer,
                    new ItemStack(Items.GLOW_ITEM_FRAME),
                    glowFrameWall, Direction.SOUTH, "GlowItemFrame");
            ad_astranautics$placeOnShipPlot(helper, overworld, blockLevel, placer,
                    new ItemStack(Items.PAINTING),
                    paintingWall, Direction.SOUTH, "Painting");
            ad_astranautics$placeOnShipPlot(helper, overworld, blockLevel, placer,
                    new ItemStack(Items.ARMOR_STAND),
                    armorStandFloor, Direction.UP, "ArmorStand");

            AABB plotQuery = new AABB(
                    plotWallCenter.offset(-4, -3, -4)).minmax(new AABB(plotWallCenter.offset(5, 5, 5)));
            ItemFrame placedFrame = null;
            GlowItemFrame placedGlowFrame = null;
            Painting placedPainting = null;
            ArmorStand placedStand = null;
            for (Entity e : overworld.getEntities(null, plotQuery)) {
                if (e instanceof GlowItemFrame gif) {
                    placedGlowFrame = gif;
                    spawnedEntities.add(e);
                } else if (e instanceof ItemFrame f) {
                    placedFrame = f;
                    spawnedEntities.add(e);
                } else if (e instanceof Painting p) {
                    placedPainting = p;
                    spawnedEntities.add(e);
                } else if (e instanceof ArmorStand s) {
                    placedStand = s;
                    spawnedEntities.add(e);
                }
            }
            helper.assertTrue(placedFrame != null && placedGlowFrame != null && placedPainting != null && placedStand != null,
                    "All 4 retained entities must exist in Overworld plot space (frame=" + placedFrame
                            + ", glow=" + placedGlowFrame + ", painting=" + placedPainting + ", stand=" + placedStand + ")");
            if (shipyard != null) {
                for (Entity se : shipyard.getAllEntities()) {
                    helper.assertTrue(!(se instanceof BlockAttachedEntity
                            || se instanceof ArmorStand),
                            "Retained plot entity leaked into shipyard dimension: " + se);
                }
            }

            var chunkMap = overworld.getChunkSource().chunkMap;
            var entityMapField = ChunkMap.class.getDeclaredField("entityMap");
            entityMapField.setAccessible(true);
            @SuppressWarnings("unchecked")
            Int2ObjectMap<Object> entityMap =
                    (Int2ObjectMap<Object>) entityMapField.get(chunkMap);
            Class<?> trackedClass = Class.forName("net.minecraft.server.level.ChunkMap$TrackedEntity");
            java.lang.reflect.Method updatePlayerMethod = trackedClass.getDeclaredMethod("updatePlayer", ServerPlayer.class);
            updatePlayerMethod.setAccessible(true);
            java.lang.reflect.Field seenByField = trackedClass.getDeclaredField("seenBy");
            seenByField.setAccessible(true);

            for (Entity e : spawnedEntities) {
                Object tracked = entityMap.get(e.getId());
                helper.assertTrue(tracked != null,
                        "Entity " + e.getType().getDescriptionId() + " missing ChunkMap TrackedEntity in Overworld!");
                updatePlayerMethod.invoke(tracked, placer);
                updatePlayerMethod.invoke(tracked, observer);
                @SuppressWarnings("unchecked")
                Set<Object> seenBy = (Set<Object>) seenByField.get(tracked);
                helper.assertTrue(seenBy.contains(placer.connection) && seenBy.contains(observer.connection),
                        "Multiplayer tracking failed for " + e.getType().getDescriptionId()
                                + " (seenBySize=" + seenBy.size() + ")");
                int eid = e.getId();
                boolean observerGotAddPacket = ad_astranautics$hasAddEntityPacket(observerPackets, eid);
                boolean placerGotAddPacket = ad_astranautics$hasAddEntityPacket(placerPackets, eid);
                helper.assertTrue(observerGotAddPacket && placerGotAddPacket,
                        "ClientboundAddEntityPacket missing for " + e.getType().getDescriptionId()
                                + " (placer=" + placerGotAddPacket + ", observer=" + observerGotAddPacket + ")");
            }

            BlockHitResult dupHit = new BlockHitResult(
                    Vec3.atCenterOf(frameWall).add(0, 0, 0.5),
                    Direction.SOUTH,
                    frameWall,
                    false
            );
            placer.setItemInHand(InteractionHand.MAIN_HAND,
                    new ItemStack(Items.ITEM_FRAME));
            InteractionResult dupRes = ShipyardContext.withRedirect(
                    blockLevel, dupHit,
                    () -> placer.gameMode.useItemOn(placer, blockLevel, placer.getMainHandItem(), InteractionHand.MAIN_HAND, dupHit));
            helper.assertTrue(dupRes == InteractionResult.CONSUME,
                    "Duplicate ItemFrame on occupied face must be blocked by survives() -> CONSUME, got " + dupRes);

            // крутим больше 100 тиков чтобы сработал периодический check опоры у BlockAttachedEntity
            for (int t = 0; t < 120; t++) {
                for (Entity e : spawnedEntities) {
                    e.tick();
                }
            }
            for (Entity e : spawnedEntities) {
                helper.assertTrue(e.isAlive() && !e.isRemoved(),
                        "Plot entity failed survival check after 120 ticks: " + e.getType().getDescriptionId());
            }

            if (warpDestLevel != null) {
                UUID frameId = placedFrame.getUUID();
                UUID paintingId = placedPainting.getUUID();
                UUID standId = placedStand.getUUID();
                BlockPos origPaintingTile = ((BlockAttachedEntityAccessor) placedPainting)
                        .ad_astranautics$getAttachedPos();

                ShipDimensionTeleporter.warpSubLevel(
                        ship, warpDestLevel, new Vector3d(500.5, 220.5, -400.5), false);
                helper.assertTrue(ship.getLevel() == warpDestLevel, "Ship must warp to destination dimension");

                var destEntityManager = ((ServerLevelEntityManagerAccessor) warpDestLevel)
                        .ad_astranautics$getEntityManager();
                helper.assertTrue(destEntityManager.canPositionTick(new ChunkPos(plotWallCenter)),
                        "Warped plot chunk must be ENTITY_TICKING in destination dimension");

                Entity destFrame = warpDestLevel.getEntity(frameId);
                Entity destPainting = warpDestLevel.getEntity(paintingId);
                Entity destStand = warpDestLevel.getEntity(standId);
                helper.assertTrue(destFrame != null && destPainting != null && destStand != null,
                        "All retained plot entities must migrate intact with ship to destination dimension (frame="
                                + destFrame + ", painting=" + destPainting + ", stand=" + destStand + ")");
                helper.assertTrue(ship.getPlot().contains(destFrame.position()) && ship.getPlot().contains(destPainting.position()),
                        "Migrated HangingEntities must remain at plot coordinates in destination dimension");
                BlockPos destPaintingTile = ((BlockAttachedEntityAccessor) destPainting)
                        .ad_astranautics$getAttachedPos();
                helper.assertTrue(origPaintingTile.equals(destPaintingTile),
                        "Painting TileX/Y/Z must remain exact across warp: expected " + origPaintingTile + ", got " + destPaintingTile);
                for (int t = 0; t < 110; t++) {
                    destFrame.tick();
                    destPainting.tick();
                }
                helper.assertTrue(destFrame.isAlive() && destPainting.isAlive(),
                        "Migrated HangingEntities must survive 110 ticks in destination dimension");
            }
            helper.succeed();
        } catch (ReflectiveOperationException | RuntimeException e) {
            helper.fail("testMultiplayerShipPlotHangingAndRetainedEntities failed: " + e);
        } finally {
            for (Entity e : spawnedEntities) {
                if (e != null && !e.isRemoved()) {
                    e.discard();
                }
            }
            if (!ship.isRemoved()) {
                ShipyardLifecycleHelper.markDisassembling(ship);
                ShipyardLifecycleHelper.fullyRemoveSubLevel(ship, ship.getLevel());
            }
            placer.discard();
            observer.discard();
        }
    }

    private static void ad_astranautics$placeOnShipPlot(
            GameTestHelper helper,
            ServerLevel gameplayLevel,
            ServerLevel shipyard,
            ServerPlayer player,
            ItemStack stack,
            BlockPos hitBlock,
            Direction face,
            String label
    ) {
        Vec3 hitVec = Vec3.atCenterOf(hitBlock)
                .add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
        BlockHitResult hit = new BlockHitResult(hitVec, face, hitBlock, false);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        InteractionResult res = ShipyardContext.withRedirect(
                shipyard,
                hit,
                () -> player.gameMode.useItemOn(player, shipyard, player.getMainHandItem(), InteractionHand.MAIN_HAND, hit)
        );
        helper.assertTrue(res.consumesAction(),
                label + " placement via ServerPlayerGameMode.useItemOn failed: " + res + " at " + hitBlock);
    }

    private static ServerPlayer ad_astranautics$makeTestServerPlayer(
            ServerLevel level,
            String name,
            UUID uuid,
            List<Packet<?>> sentPackets
    ) {
        MinecraftServer server = level.getServer();
        GameProfile profile = new GameProfile(uuid, name);
        CommonListenerCookie cookie =
                CommonListenerCookie.createInitial(profile, false);
        ServerPlayer player = new ServerPlayer(
                server, level, profile, cookie.clientInformation());
        Connection conn = new Connection(
                PacketFlow.SERVERBOUND);
        player.connection = new ServerGamePacketListenerImpl(server, conn, player, cookie) {
            @Override
            public void send(Packet<?> packet) {
                sentPackets.add(packet);
            }

            @Override
            public void send(
                    Packet<?> packet,
                    @org.jetbrains.annotations.Nullable PacketSendListener listener
            ) {
                sentPackets.add(packet);
                if (listener != null) {
                    listener.onSuccess();
                }
            }
        };
        return player;
    }

    private static boolean ad_astranautics$hasAddEntityPacket(
            List<Packet<?>> packets,
            int entityId
    ) {
        for (Packet<?> pkt : packets) {
            if (pkt instanceof ClientboundAddEntityPacket addPkt
                    && addPkt.getId() == entityId) {
                return true;
            }
            if (pkt instanceof ClientboundBundlePacket bundle) {
                for (Packet<?> sub : bundle.subPackets()) {
                    if (sub instanceof ClientboundAddEntityPacket addPkt
                            && addPkt.getId() == entityId) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    @GameTest(template = "empty")
    public static void testOrbitSlowdownAndPlanetaryApproachBraking(GameTestHelper helper) {
        final double realHourTicks = 72000.0;
        OrbitManager.Planet earth =
                OrbitManager.getPlanet("earth");
        OrbitManager.Planet moon =
                OrbitManager.getPlanet("moon");
        OrbitManager.Planet mars =
                OrbitManager.getPlanet("mars");
        OrbitManager.Planet glacio =
                OrbitManager.getPlanet("glacio");
        helper.assertTrue(earth != null && moon != null && mars != null && glacio != null,
                "Expected earth, moon, mars, and glacio in OrbitManager");

        helper.assertTrue(Math.abs(earth.omega - (2.0 * Math.PI) / (672.0 * realHourTicks)) < 1e-12,
                "Earth omega expected 2x slower (672h period), got " + earth.omega);
        helper.assertTrue(Math.abs(earth.dayLength - 48000.0) < 1e-6,
                "Earth dayLength expected 48000.0, got " + earth.dayLength);
        helper.assertTrue(Math.abs(mars.dayLength - 49200.0) < 1e-6,
                "Mars dayLength expected 49200.0, got " + mars.dayLength);
        helper.assertTrue(Math.abs(glacio.dayLength - 28800.0) < 1e-6,
                "Glacio dayLength expected 28800.0, got " + glacio.dayLength);
        helper.assertTrue(moon.isTidallyLocked
                        && Math.abs(moon.omega - (2.0 * Math.PI) / (54.0 * realHourTicks)) < 1e-12,
                "Moon orbit expected tidally locked and 2x slower (54h period), got " + moon.omega);

        PlanetApproach.PlanetProfile earthProfile =
                PlanetApproach.profileFor(earth);
        PlanetApproach.PlanetProfile moonProfile =
                PlanetApproach.profileFor(moon);
        helper.assertTrue(earthProfile.maxArrivalSpeed() <= 500.0
                        && moonProfile.maxArrivalSpeed() <= 500.0,
                "Expected calibrated arrival caps <= 500 b/s");

        Vector3d dir = new Vector3d(1.0, 0.0, 0.0);

        Vector3d stationary = PlanetApproach.computeBrakedVelocity(
                earth, 1000.0, new Vector3d(0.0, 0.0, 0.0), dir);
        helper.assertTrue(stationary.lengthSquared() < 1e-9,
                "Expected zero planetary pull on stationary ship, got " + stationary);

        Vector3d slow = PlanetApproach.computeBrakedVelocity(
                earth, 2000.0, new Vector3d(150.0, 0.0, 0.0), dir);
        helper.assertTrue(Math.abs(slow.x - 150.0) < 1e-6,
                "Expected no braking when below entrySpeed, got " + slow);

        Vector3d outside = PlanetApproach.computeBrakedVelocity(
                earth, earthProfile.approachRadius(earth) + 500.0, new Vector3d(1500.0, 0.0, 0.0), dir);
        helper.assertTrue(Math.abs(outside.x - 1500.0) < 1e-6,
                "Expected no braking outside approach radius, got " + outside);

        helper.assertTrue(earthProfile.approachRadius(earth) > PlanetApproach.profileFor(glacio).approachRadius(glacio)
                        && PlanetApproach.profileFor(glacio).approachRadius(glacio) > moonProfile.approachRadius(moon),
                "Expected approach radius scaled by planet cube size");

        Vector3d moderateFar = PlanetApproach.computeBrakedVelocity(
                earth, 20_000.0, new Vector3d(450.0, 0.0, 0.0), dir);
        helper.assertTrue(Math.abs(moderateFar.x - 450.0) < 1e-6,
                "Expected no forced slowdown for 450 b/s at 20 000 blocks from Earth, got " + moderateFar);

        double fastSpeed = 1800.0;
        Vector3d afterFar = PlanetApproach.computeBrakedVelocity(
                earth, 22_000.0, new Vector3d(fastSpeed, 0.0, 0.0), dir);
        Vector3d afterNear = PlanetApproach.computeBrakedVelocity(
                earth, 5_000.0, new Vector3d(fastSpeed, 0.0, 0.0), dir);
        double dropFar = fastSpeed - afterFar.x;
        double dropNear = fastSpeed - afterNear.x;
        helper.assertTrue(dropFar > 0.0 && dropNear > dropFar * 3.0,
                "Expected stronger braking closer (<10k) than farther out: dropFar=" + dropFar + ", dropNear=" + dropNear);

        Vector3d topSurfaceDir = new Vector3d(0.0, -1.0, 0.0);
        Vector3d topCenterDir = new Vector3d(0.8, -0.6, 0.0).normalize();
        Vector3d topGlide = new Vector3d(900.0, 0.0, 0.0);
        Vector3d topBraked = PlanetApproach.computeBrakedVelocity(
                glacio, 6000.0, topGlide, topSurfaceDir, topCenterDir);
        helper.assertTrue(topBraked.length() < topGlide.length() - 1.0,
                "Expected top-face approach glide to brake symmetrically, got " + topBraked);

        Vector3d receding = PlanetApproach.computeBrakedVelocity(
                glacio, 6000.0, new Vector3d(-900.0, 900.0, 0.0), topSurfaceDir, topCenterDir);
        helper.assertTrue(Math.abs(receding.x - (-900.0)) < 1e-6 && Math.abs(receding.y - 900.0) < 1e-6,
                "Expected zero braking when receding from planet, got " + receding);

        Vector3d diagonalNear = new Vector3d(200.0, 1000.0, 0.0);
        Vector3d diagonalBraked = PlanetApproach.computeBrakedVelocity(
                earth, 1000.0, diagonalNear, dir);
        helper.assertTrue(diagonalBraked.length() < diagonalNear.length(),
                "Expected diagonal fast approach near surface to damp total speed smoothly");

        Vector3d clamped = PlanetApproach.limitArrival(
                helper.getLevel(), new Vector3d(2000.0, 0.0, 0.0));
        helper.assertTrue(Math.abs(clamped.length() - 500.0) < 1e-3,
                "Expected overworld arrival capped at 500 b/s, got " + clamped.length());

        Vector3d preserved = PlanetApproach.limitArrival(
                helper.getLevel(), new Vector3d(250.0, 0.0, 0.0));
        helper.assertTrue(Math.abs(preserved.length() - 250.0) < 1e-3,
                "Expected arrival under 500 b/s preserved, got " + preserved.length());

        helper.succeed();
    }
}
