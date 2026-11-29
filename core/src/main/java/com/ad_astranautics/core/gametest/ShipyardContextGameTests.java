package com.ad_astranautics.core.gametest;

import com.ad_astranautics.core.physics.SpacePhysicsManager;
import com.ad_astranautics.core.sable.shipyard.PlotLightingHelper;
import com.ad_astranautics.core.sable.shipyard.ShipyardContext;
import com.ad_astranautics.core.sable.shipyard.ShipyardLifecycleHelper;
import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import com.ad_astranautics.core.sable.shipyard.ShipyardPayloadRedirector;
import com.ad_astranautics.core.sable.shipyard.SpaceBlockSpawner;
import com.ad_astranautics.core.sable.shipyard.SpaceShipSavedData;
import com.ad_astranautics.core.sable.shipyard.SpaceSubLevelTickets;
import com.ad_astranautics.core.sable.teleport.ShipDimensionTeleporter;
import com.ad_astranautics.core.util.ShipFieldRegistry;
import com.ad_astranautics.core.util.SpaceUtil;
import earth.terrarium.adastra.api.systems.GravityApi;
import earth.terrarium.adastra.api.systems.OxygenApi;
import earth.terrarium.adastra.api.systems.TemperatureApi;
import earth.terrarium.adastra.common.blockentities.machines.GravityNormalizerBlockEntity;
import earth.terrarium.adastra.common.blockentities.machines.OxygenDistributorBlockEntity;
import earth.terrarium.adastra.common.registry.ModBlocks;
import earth.terrarium.adastra.common.registry.ModFluids;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import io.netty.channel.embedded.EmbeddedChannel;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.progress.ChunkProgressListener;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.util.thread.ReentrantBlockableEventLoop;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DaylightDetectorBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;
import net.minecraft.world.level.storage.DerivedLevelData;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.ServerPayloadContext;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2i;
import org.joml.Vector3d;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;

@GameTestHolder("ad_astranautics")
@PrefixGameTestTemplate(false)
public final class ShipyardContextGameTests {

    private static final ChunkProgressListener NOOP_PROGRESS = new ChunkProgressListener() {
        @Override public void updateSpawnPos(ChunkPos center) {}
        @Override public void onStatusChange(ChunkPos chunkPos, @Nullable ChunkStatus status) {}
        @Override public void start() {}
        @Override public void stop() {}
    };

    private ShipyardContextGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void testShipyardContextStackAndDelegationGuard(GameTestHelper helper) {
        helper.assertTrue(ShipyardContext.getActiveShip() == null, "Initial activeShip must be null");
        helper.assertTrue(!ShipyardContext.shouldDelegateWeather(), "Initial weather delegation must be false");

        int entered = 0;
        try {
            for (int i = 0; i < 6; i++) {
                if (ShipyardContext.enterDelegation()) {
                    entered++;
                }
            }
            helper.assertTrue(entered == 4, "Delegation depth must cap at 4 to prevent cycles, got " + entered);
            helper.assertTrue(!ShipyardContext.enterDelegation(), "5th nested enterDelegation must be rejected");
        } finally {
            for (int i = 0; i < entered; i++) {
                ShipyardContext.exitDelegation();
            }
        }
        helper.assertTrue(!ShipyardContext.isDelegating(), "Delegation flag must clear after exits");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void testShipyardAutoDelegationAndTickContext(GameTestHelper helper) {
        ServerLevel overworld = helper.getLevel();
        MinecraftServer server = overworld.getServer();

        boolean createdTempShipyard = false;
        boolean createdTempSpace = false;
        ServerLevel shipyard = ShipyardManager.getShipyardLevel(server);
        if (shipyard == null) {
            shipyard = createTemporaryLevel(server, overworld, ShipyardManager.SHIPYARD_DIMENSION);
            createdTempShipyard = shipyard != null;
        }
        helper.assertTrue(shipyard != null, "Shipyard dimension must exist");

        ServerLevel space = server.getLevel(SpaceUtil.SPACE);
        if (space == null) {
            space = createTemporaryLevel(server, overworld, SpaceUtil.SPACE);
            createdTempSpace = space != null;
        }

        ServerSubLevelContainer container = (ServerSubLevelContainer) SubLevelContainer.getContainer(overworld);
        helper.assertTrue(container != null, "Overworld sublevel container must exist");

        BlockPos worldMarkerPos = helper.absolutePos(new BlockPos(6, 70, 6));
        BlockPos worldWritePos = helper.absolutePos(new BlockPos(6, 70, 10));
        BlockPos worldTargetPos = helper.absolutePos(new BlockPos(10, 70, 6));
        Vec3 shipSpawnWorld = Vec3.atCenterOf(worldMarkerPos.offset(0, 6, 0));

        ServerSubLevel ship = null;
        ServerSubLevel spaceShip = null;
        ArmorStand worldStand = null;
        long prevTime = overworld.getDayTime();
        boolean prevRaining = overworld.getLevelData().isRaining();
        boolean prevThundering = overworld.getLevelData().isThundering();
        float prevRainLevel = overworld.rainLevel;
        float prevThunderLevel = overworld.thunderLevel;

        long targetChunkKey = ChunkPos.asLong(worldTargetPos.getX() >> 4, worldTargetPos.getZ() >> 4);
        boolean forcedTargetChunk = !overworld.getForcedChunks().contains(targetChunkKey);
        if (forcedTargetChunk) {
            overworld.setChunkForced(worldTargetPos.getX() >> 4, worldTargetPos.getZ() >> 4, true);
        }

        try {
            overworld.setBlock(worldTargetPos, Blocks.OBSIDIAN.defaultBlockState(), 3);
            overworld.setDayTime(6000L);
            overworld.tick(() -> true);

            ship = SpaceBlockSpawner.spawnPhysicsBlock(overworld, shipSpawnWorld, Blocks.STONE.defaultBlockState());
            helper.assertTrue(ship != null && !ship.isRemoved(), "Ship must spawn in shipyard");

            BlockPos plotCenter = ship.getPlot().getCenterBlock();
            BlockPos detectorPos = plotCenter.above();
            BlockPos localBlockPos = plotCenter.east();
            shipyard.setBlock(localBlockPos, Blocks.IRON_BLOCK.defaultBlockState(), 3);
            shipyard.setBlock(detectorPos, Blocks.DAYLIGHT_DETECTOR.defaultBlockState(), 3);
            shipyard.setBlock(plotCenter.west(), Blocks.CHEST.defaultBlockState(), 3);
            PlotLightingHelper.relightPlot(ship.getPlot());

            worldStand = new ArmorStand(overworld, worldTargetPos.getX() + 0.5, worldTargetPos.getY() + 1.0, worldTargetPos.getZ() + 0.5);
            overworld.addFreshEntity(worldStand);

            for (int t = 0; t < 25; t++) {
                shipyard.tick(() -> true);
                overworld.tick(() -> true);
            }

            helper.assertTrue(ShipyardContext.getActiveShip() == null, "ShipyardContext activeShip must not leak after level tick");
            helper.assertTrue(ShipyardContext.getGameplayLevel() == null, "ShipyardContext gameplayLevel must not leak after level tick");
            helper.assertTrue(!ShipyardContext.isDelegating(), "ShipyardContext delegation depth must return to zero");

            BlockState detectorState = shipyard.getBlockState(detectorPos);
            helper.assertTrue(detectorState.is(Blocks.DAYLIGHT_DETECTOR), "Detector must remain in shipyard plot");
            int noonPower = detectorState.getValue(DaylightDetectorBlock.POWER);
            helper.assertTrue(noonPower > 0, "Daylight detector on shipyard plot must observe overworld noon daylight, got power=" + noonPower);

            overworld.setDayTime(18000L);
            for (int t = 0; t < 25; t++) {
                overworld.tick(() -> true);
                shipyard.tick(() -> true);
            }
            int midnightPower = shipyard.getBlockState(detectorPos).getValue(DaylightDetectorBlock.POWER);
            helper.assertTrue(midnightPower < noonPower,
                    "Daylight detector on shipyard plot must drop signal at overworld midnight (noon=" + noonPower + ", midnight=" + midnightPower + ")");
            overworld.setDayTime(6000L);

            SubLevelPhysicsSystem physics = SubLevelPhysicsSystem.require(overworld);
            ship.prePhysicsTick(physics, physics.getPhysicsHandle(ship), 1.0 / 60.0);
            helper.assertTrue(ShipyardContext.getActiveShip() == null, "ShipyardContext must clear after ServerSubLevel.prePhysicsTick");

            final ServerLevel finalShipyard = shipyard;
            final ServerSubLevel activeShip = ship;
            final ArmorStand standRef = worldStand;
            ShipyardContext.withShip(activeShip, () -> {
                helper.assertTrue(ShipyardContext.getActiveShip() == activeShip, "Expected activeShip inside ShipyardContext.withShip");
                helper.assertTrue(ShipyardContext.getGameplayLevel() == overworld, "Expected overworld as gameplayLevel");

                // вложенный фрейм tickChunk временно отключает погоду и затем возвращает true
                ShipyardContext.withShipTick(activeShip, false, () ->
                        helper.assertTrue(!ShipyardContext.shouldDelegateWeather(), "Inner tickChunk frame must disable weather delegation"));
                helper.assertTrue(ShipyardContext.shouldDelegateWeather(), "Outer weather delegation flag must be restored after inner frame");

                helper.assertTrue(finalShipyard.getBlockState(localBlockPos).is(Blocks.IRON_BLOCK), "Plot coordinate read must stay on shipyard");
                helper.assertTrue(finalShipyard.getBlockState(worldTargetPos).is(Blocks.OBSIDIAN), "World coordinate read must delegate to overworld");
                helper.assertTrue(finalShipyard.setBlock(worldWritePos, Blocks.GOLD_BLOCK.defaultBlockState(), 3), "World coordinate setBlock must succeed");
                helper.assertTrue(overworld.getBlockState(worldWritePos).is(Blocks.GOLD_BLOCK), "setBlock from shipyard must land in overworld");
                helper.assertTrue(finalShipyard.getBlockEntity(plotCenter.west()) instanceof ChestBlockEntity, "Plot BE must still resolve on shipyard");

                ClipContext worldRay = new ClipContext(
                        Vec3.atCenterOf(worldTargetPos.west(2)),
                        Vec3.atCenterOf(worldTargetPos.east(2)),
                        ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE,
                        CollisionContext.empty()
                );
                BlockHitResult worldHit = finalShipyard.clip(worldRay);
                helper.assertTrue(worldHit.getType() == HitResult.Type.BLOCK && worldHit.getBlockPos().equals(worldTargetPos),
                        "clip in world coordinates from shipyard must hit overworld block, got " + worldHit.getBlockPos());

                ClipContext rawShipRay = new ClipContext(
                        Vec3.atCenterOf(localBlockPos.above(2)),
                        Vec3.atCenterOf(localBlockPos.below()),
                        ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE,
                        CollisionContext.empty()
                );
                ((ClipContextExtension) rawShipRay).sable$setDoNotProject(true);
                BlockHitResult shipHit = finalShipyard.clip(rawShipRay);
                helper.assertTrue(shipHit.getType() == HitResult.Type.BLOCK && shipHit.getBlockPos().equals(localBlockPos),
                        "doNotProject clip must stay on local shipyard plot block");

                AABB worldSearch = new AABB(worldTargetPos).inflate(2.0, 4.0, 2.0);
                List<ArmorStand> found = finalShipyard.getEntitiesOfClass(ArmorStand.class, worldSearch);
                helper.assertTrue(found.contains(standRef), "getEntities in world AABB from shipyard must find overworld entities");
                helper.assertTrue(finalShipyard.getEntity(standRef.getUUID()) == standRef, "getEntity(UUID) from shipyard must delegate");
                helper.assertTrue(finalShipyard.getEntity(standRef.getId()) == standRef, "getEntity(int) from shipyard must delegate");

                double pressure = DimensionPhysicsData.getAirPressure(finalShipyard, new Vector3d(
                        worldTargetPos.getX(), worldTargetPos.getY(), worldTargetPos.getZ()));
                helper.assertTrue(pressure > 0.0, "Overworld ship air pressure via shipyard must match overworld (> 0), got " + pressure);
                helper.assertTrue(finalShipyard.getBiome(plotCenter).equals(overworld.getBiome(worldMarkerPos)),
                        "Shipyard biome at plot must match ship world position biome");

                Iterable<dev.ryanhcode.sable.sublevel.SubLevel> intersecting = Sable.HELPER.getAllIntersecting(
                        finalShipyard, new BoundingBox3d(worldSearch.inflate(20.0)));
                boolean foundSelf = false;
                for (var sub : intersecting) {
                    if (sub == activeShip) {
                        foundSelf = true;
                        break;
                    }
                }
                helper.assertTrue(foundSelf, "ActiveSableCompanion.getAllIntersecting on shipyard must delegate to overworld");
            });

            overworld.setWeatherParameters(0, 200, true, true);
            overworld.setRainLevel(1.0F);
            overworld.setThunderLevel(1.0F);
            ShipyardContext.withShipTick(ship, false, () -> {
                helper.assertTrue(!finalShipyard.isRaining(), "isRaining must remain false when allowWeatherDelegation=false");
                helper.assertTrue(!finalShipyard.isThundering(), "isThundering must remain false when allowWeatherDelegation=false");
            });
            ShipyardContext.withShipTick(ship, true, () -> {
                helper.assertTrue(finalShipyard.isRaining(), "isRaining must delegate when allowWeatherDelegation=true");
                helper.assertTrue(finalShipyard.isThundering(), "isThundering must delegate when allowWeatherDelegation=true");
                helper.assertTrue(Math.abs(finalShipyard.getDayTime() - overworld.getDayTime()) <= 2L,
                        "getDayTime on shipyard must match gameplay world");
            });

            if (space != null) {
                spaceShip = SpaceBlockSpawner.spawnPhysicsBlock(space, new Vec3(0.0, 20_000.0, 0.0), Blocks.STONE.defaultBlockState());
                if (spaceShip != null) {
                    ShipyardContext.withShip(spaceShip, () -> {
                        double spaceDrag = DimensionPhysicsData.getUniversalDrag(finalShipyard);
                        double spacePressure = DimensionPhysicsData.getAirPressure(finalShipyard, new Vector3d(0.0, 20_000.0, 0.0));
                        helper.assertTrue(spaceDrag == 0.0, "Space ship drag via shipyard must be 0.0, got " + spaceDrag);
                        helper.assertTrue(spacePressure == 0.0, "Space ship air pressure via shipyard must be 0.0, got " + spacePressure);
                    });
                }
            }

            try {
                ShipyardContext.withShip(ship, () -> {
                    throw new IllegalStateException("synthetic test failure");
                });
                helper.fail("Expected exception to propagate");
            } catch (IllegalStateException expected) {
            }
            helper.assertTrue(ShipyardContext.getActiveShip() == null, "ThreadLocal activeShip must clear after exception");
            helper.assertTrue(ShipyardContext.getGameplayLevel() == null, "ThreadLocal gameplayLevel must clear after exception");

            helper.succeed();
        } finally {
            overworld.setDayTime(prevTime);
            overworld.setWeatherParameters(6000, 0, prevRaining, prevThundering);
            overworld.setRainLevel(prevRainLevel);
            overworld.setThunderLevel(prevThunderLevel);
            if (worldStand != null) {
                worldStand.discard();
            }
            overworld.setBlock(worldTargetPos, Blocks.AIR.defaultBlockState(), 3);
            overworld.setBlock(worldWritePos, Blocks.AIR.defaultBlockState(), 3);
            if (ship != null && !ship.isRemoved() && ship.getPlot() != null && ship.getPlot().plotPos != null) {
                Vector2i origin = container.getOrigin();
                container.removeSubLevel(ship.getPlot().plotPos.x - origin.x, ship.getPlot().plotPos.z - origin.y,
                        SubLevelRemovalReason.REMOVED);
                ShipyardManager.unregisterShip(ship);
            }
            container.processSubLevelRemovals();
            if (space != null && SubLevelContainer.getContainer(space) instanceof ServerSubLevelContainer sc) {
                if (spaceShip != null && !spaceShip.isRemoved() && spaceShip.getPlot() != null && spaceShip.getPlot().plotPos != null) {
                    Vector2i origin = sc.getOrigin();
                    sc.removeSubLevel(spaceShip.getPlot().plotPos.x - origin.x, spaceShip.getPlot().plotPos.z - origin.y,
                            SubLevelRemovalReason.REMOVED);
                    ShipyardManager.unregisterShip(spaceShip);
                }
                sc.processSubLevelRemovals();
            }
            if (createdTempSpace && space != null) {
                removeTemporaryLevel(server, SpaceUtil.SPACE, space);
            }
            if (createdTempShipyard && shipyard != null) {
                removeTemporaryLevel(server, ShipyardManager.SHIPYARD_DIMENSION, shipyard);
            }
            if (forcedTargetChunk) {
                overworld.setChunkForced(worldTargetPos.getX() >> 4, worldTargetPos.getZ() >> 4, false);
            }
        }
    }

    private record TestPosPayload(BlockPos targetPos) implements CustomPacketPayload {
        private static final Type<TestPosPayload> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath("ad_astranautics", "test_pos_payload")
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private record TestHitPayload(BlockHitResult hitResult) implements CustomPacketPayload {
        private static final Type<TestHitPayload> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath("ad_astranautics", "test_hit_payload")
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void testCustomPayloadAutoRedirection(GameTestHelper helper) {
        ServerLevel overworld = helper.getLevel();
        MinecraftServer server = overworld.getServer();

        boolean createdTempShipyard = false;
        ServerLevel shipyard = ShipyardManager.getShipyardLevel(server);
        if (shipyard == null) {
            shipyard = createTemporaryLevel(server, overworld, ShipyardManager.SHIPYARD_DIMENSION);
            createdTempShipyard = shipyard != null;
        }
        helper.assertTrue(shipyard != null, "Shipyard dimension must exist");

        ServerSubLevelContainer container = (ServerSubLevelContainer) SubLevelContainer.getContainer(overworld);
        helper.assertTrue(container != null, "Overworld sublevel container must exist");

        BlockPos worldPos = helper.absolutePos(new BlockPos(4, 70, 4));
        ServerSubLevel ship = null;
        FakePlayer fakePlayer = FakePlayerFactory.getMinecraft(overworld);
        ServerGamePacketListenerImpl previousConnection = fakePlayer.connection;
        EmbeddedChannel embeddedChannel = null;
        try {
            ship = SpaceBlockSpawner.spawnPhysicsBlock(overworld, Vec3.atCenterOf(worldPos.above(5)), Blocks.STONE.defaultBlockState());
            helper.assertTrue(ship != null && !ship.isRemoved(), "Ship must spawn for payload test");

            BlockPos plotPos = ship.getPlot().getCenterBlock();
            BlockHitResult plotHit = new BlockHitResult(Vec3.atCenterOf(plotPos), Direction.UP, plotPos, false);

            var posTarget = ShipyardPayloadRedirector.resolve(fakePlayer, new TestPosPayload(plotPos));
            helper.assertTrue(posTarget != null && posTarget.shipyard() == shipyard && posTarget.ship() == ship,
                    "BlockPos payload in plot coordinates must resolve shipyard and ship");

            var hitTarget = ShipyardPayloadRedirector.resolve(fakePlayer, new TestHitPayload(plotHit));
            helper.assertTrue(hitTarget != null && hitTarget.hitResult() == plotHit && hitTarget.ship() == ship,
                    "BlockHitResult payload in plot coordinates must preserve hitResult");

            helper.assertTrue(ShipyardPayloadRedirector.resolve(fakePlayer, new TestPosPayload(worldPos)) == null,
                    "Normal overworld BlockPos payload must not redirect to shipyard");

            AtomicReference<ServerLevel> capturedDispatchLevel = new AtomicReference<>();
            AtomicReference<ServerSubLevel> capturedDispatchShip = new AtomicReference<>();
            Thread mainTestThread = Thread.currentThread();
            ReentrantBlockableEventLoop<Runnable> testEventLoop = new ReentrantBlockableEventLoop<>("test-payload-loop") {
                @Override
                protected Runnable wrapRunnable(Runnable runnable) {
                    return runnable;
                }

                @Override
                protected boolean shouldRun(Runnable runnable) {
                    return true;
                }

                @Override
                protected Thread getRunningThread() {
                    return mainTestThread;
                }
            };
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            embeddedChannel = new EmbeddedChannel(connection);
            ServerGamePacketListenerImpl listener = new ServerGamePacketListenerImpl(
                    server,
                    connection,
                    fakePlayer,
                    CommonListenerCookie.createInitial(fakePlayer.getGameProfile(), false)
            ) {
                @Override
                public ReentrantBlockableEventLoop<?> getMainThreadEventLoop() {
                    return testEventLoop;
                }

                @Override
                public void disconnect(DisconnectionDetails details) {
                    capturedDispatchLevel.set(ShipyardContext.getActualLevel());
                    capturedDispatchShip.set(ShipyardContext.getActiveShip());
                }
            };

            listener.handleCustomPayload(new ServerboundCustomPayloadPacket(new TestPosPayload(plotPos)));
            helper.assertTrue(capturedDispatchLevel.get() == shipyard && capturedDispatchShip.get() == ship,
                    "ServerCommonPacketListenerImpl.handleCustomPayload must enter ShipyardContext for plot payloads");
            helper.assertTrue(ShipyardContext.getActualLevel() == null && ShipyardContext.getActiveShip() == null,
                    "ShipyardContext must clear cleanly after handleCustomPayload returns");

            // имитируем вызов ServerPayloadContext.enqueueWork из Netty-потока в основной поток сервера
            ServerPayloadContext payloadContext = new ServerPayloadContext(listener, TestHitPayload.TYPE.id());
            final ServerLevel finalShipyard = shipyard;
            final ServerSubLevel finalShip = ship;
            AtomicReference<ServerLevel> asyncLevel = new AtomicReference<>();
            AtomicReference<ServerSubLevel> asyncShip = new AtomicReference<>();

            AtomicReference<CompletableFuture<Void>> runnableFutureRef = new AtomicReference<>();
            AtomicReference<CompletableFuture<ServerLevel>> supplierFutureRef = new AtomicReference<>();
            AtomicReference<Throwable> submitError = new AtomicReference<>();
            Thread enqueueWorker = new Thread(() -> {
                try {
                    ShipyardContext.withShipRedirect(finalShipyard, finalShip, plotHit, () -> {
                        runnableFutureRef.set(payloadContext.enqueueWork(() -> {
                            asyncLevel.set(ShipyardContext.getActualLevel());
                            asyncShip.set(ShipyardContext.getActiveShip());
                        }));
                        supplierFutureRef.set(payloadContext.enqueueWork(ShipyardContext::getActualLevel));
                    });
                } catch (Throwable t) {
                    submitError.set(t);
                }
            }, "ad-astranautics-enqueue-test");
            enqueueWorker.start();
            enqueueWorker.join(2000L);
            if (submitError.get() != null) {
                throw new AssertionError("Worker thread failed calling enqueueWork", submitError.get());
            }

            CompletableFuture<Void> runnableFuture = runnableFutureRef.get();
            CompletableFuture<ServerLevel> supplierFuture = supplierFutureRef.get();
            helper.assertTrue(runnableFuture != null && supplierFuture != null,
                    "Worker thread must produce enqueued futures");

            while (testEventLoop.pollTask()) {
            }
            helper.assertTrue(supplierFuture.isDone(),
                    "enqueueWork(Supplier) did not finish after draining testEventLoop");
            ServerLevel supplierResult = supplierFuture.join();
            helper.assertTrue(supplierResult == shipyard,
                    "ServerPayloadContext.enqueueWork(Supplier) must preserve ShipyardContext on main thread, got " + supplierResult);
            helper.assertTrue(runnableFuture.isDone() && asyncLevel.get() == shipyard && asyncShip.get() == ship,
                    "ServerPayloadContext.enqueueWork(Runnable) must preserve ShipyardContext on main thread, got level="
                            + asyncLevel.get() + ", ship=" + asyncShip.get());
            helper.assertTrue(ShipyardContext.getActualLevel() == null && ShipyardContext.getActiveShip() == null,
                    "ShipyardContext must remain clean on server thread after enqueued tasks finish");

            helper.succeed();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            helper.fail("Interrupted waiting for payload worker: " + e.getMessage());
        } finally {
            fakePlayer.connection = previousConnection;
            if (embeddedChannel != null) {
                embeddedChannel.close();
            }
            if (ship != null && !ship.isRemoved() && ship.getPlot() != null && ship.getPlot().plotPos != null) {
                Vector2i origin = container.getOrigin();
                container.removeSubLevel(ship.getPlot().plotPos.x - origin.x, ship.getPlot().plotPos.z - origin.y,
                        SubLevelRemovalReason.REMOVED);
                ShipyardManager.unregisterShip(ship);
            }
            container.processSubLevelRemovals();
            if (createdTempShipyard && shipyard != null) {
                removeTemporaryLevel(server, ShipyardManager.SHIPYARD_DIMENSION, shipyard);
            }
        }
    }

    @GameTest(template = "empty", batch = "space_persistence", timeoutTicks = 200)
    public static void testSpacePlotAndPhysicsBlockPersistAcrossSaveAndReload(GameTestHelper helper) {
        ServerLevel overworld = helper.getLevel();
        MinecraftServer server = overworld.getServer();

        boolean createdTempShipyard = false;
        ServerLevel shipyard = ShipyardManager.getShipyardLevel(server);
        if (shipyard == null) {
            shipyard = createTemporaryLevel(server, overworld, ShipyardManager.SHIPYARD_DIMENSION);
            createdTempShipyard = shipyard != null;
        }
        helper.assertTrue(shipyard != null, "Shipyard dimension must exist");

        Path tempRoot = null;
        LevelStorageSource.LevelStorageAccess storageAccess = null;
        ServerLevel spaceSaveLevel = null;
        ServerLevel spaceReloadLevel = null;
        ServerLevel isolatedOverworldDest = null;
        ServerSubLevel activeShip = null;

        try {
            tempRoot = Files.createTempDirectory("ad_astranautics_space_persist_");
            storageAccess = LevelStorageSource.createDefault(tempRoot).createAccess("world");

            spaceSaveLevel = createIsolatedLevel(server, overworld, storageAccess, SpaceUtil.SPACE);
            ServerSubLevelContainer saveContainer = ServerSubLevelContainer.getContainer(spaceSaveLevel);
            helper.assertTrue(saveContainer != null, "Space save container must exist");

            Vec3 spawnPos = new Vec3(120.5, 80.5, -64.5);
            activeShip = SpaceBlockSpawner.spawnPhysicsBlock(spaceSaveLevel, spawnPos, Blocks.GLOWSTONE.defaultBlockState());
            helper.assertTrue(activeShip != null && !activeShip.isRemoved(), "SpaceBlockSpawner must spawn a live ship in space");

            UUID shipUuid = activeShip.getUniqueId();
            ChunkPos savedPlotPos = new ChunkPos(activeShip.getPlot().plotPos.x, activeShip.getPlot().plotPos.z);
            BlockPos centerBlock = activeShip.getPlot().getCenterBlock();
            BlockPos secondBlock = centerBlock.east();
            ChunkPos secondChunkPos = new ChunkPos(secondBlock);
            if (activeShip.getPlot().getChunkHolder(activeShip.getPlot().toLocal(secondChunkPos)) == null) {
                activeShip.getPlot().newEmptyChunk(secondChunkPos);
            }
            LevelChunk plotChunk = activeShip.getPlot().getChunk(activeShip.getPlot().toLocal(secondChunkPos));
            helper.assertTrue(plotChunk != null, "Plot chunk for adjacent block must exist");
            plotChunk.setBlockState(secondBlock, Blocks.DIAMOND_BLOCK.defaultBlockState(), true);
            activeShip.getPlot().updateBoundingBox();
            activeShip.buildMassTracker();
            ShipyardLifecycleHelper.updateMassSafe(activeShip, "SpacePersistTest");
            SpacePhysicsManager.getInstance().setVelocities(
                    activeShip,
                    new Vector3d(1.25, -0.25, -0.75),
                    new Vector3d(0.0, 0.15, 0.0)
            );
            SpaceShipSavedData.get(spaceSaveLevel).recordShip(activeShip);

            helper.assertTrue(
                    saveContainer.getAllTickets().containsKey(shipUuid),
                    "Space ship must own a persistent SubLevelLoadingTicket before save"
            );
            helper.assertTrue(
                    saveContainer.collectForceLoadedSubLevels().contains(activeShip),
                    "Space ship must be force-loaded before save"
            );

            spaceSaveLevel.save(null, true, false);

            Path dimPath = storageAccess.getDimensionPath(SpaceUtil.SPACE);
            Path sublevelsDir = dimPath.resolve("sublevels");
            Path ticketsDat = dimPath.resolve("data").resolve("sable_sub_level_force_load_tickets.dat");
            Path occupancyDat = dimPath.resolve("data").resolve("sable_sub_level_occupancy.dat");
            Path shipsDat = dimPath.resolve("data").resolve("ad_astranautics_space_ships.dat");
            long regionCount;
            try (var stream = Files.list(sublevelsDir)) {
                regionCount = stream.filter(p -> p.getFileName().toString().endsWith(".slvlr")).count();
            }
            helper.assertTrue(regionCount > 0, "Saving space level must produce .slvlr files in space/sublevels, found " + regionCount);
            helper.assertTrue(Files.exists(ticketsDat), "Saving space level must persist sable_sub_level_force_load_tickets.dat");
            helper.assertTrue(Files.exists(occupancyDat), "Saving space level must persist sable_sub_level_occupancy.dat");
            helper.assertTrue(Files.exists(shipsDat), "Saving space level must persist ad_astranautics_space_ships.dat");

            // Симулируем закрытие мира: закрываем Level/SubLevelContainer без удаления плота REMOVED
            spaceSaveLevel.close();
            spaceSaveLevel = null;
            activeShip = null;

            spaceReloadLevel = createIsolatedLevel(server, overworld, storageAccess, SpaceUtil.SPACE);
            ServerSubLevelContainer reloadContainer = ServerSubLevelContainer.getContainer(spaceReloadLevel);
            helper.assertTrue(reloadContainer != null, "Reloaded space container must exist");

            SpaceShipSavedData.get(spaceReloadLevel).restoreSpaceShips(server, spaceReloadLevel);

            ServerSubLevel reloadedShip = (ServerSubLevel) reloadContainer.getSubLevel(shipUuid);
            helper.assertTrue(
                    reloadedShip != null && !reloadedShip.isRemoved(),
                    "Saved space ship must reload cleanly from disk after reopening the world"
            );
            activeShip = reloadedShip;

            helper.assertTrue(
                    savedPlotPos.equals(reloadedShip.getPlot().plotPos),
                    "Reloaded ship must keep exact plotPos " + savedPlotPos + ", got " + reloadedShip.getPlot().plotPos
            );
            BlockPos reloadedCenter = reloadedShip.getPlot().getCenterBlock();
            LevelChunk reloadedChunk1 = reloadedShip.getPlot().getChunk(reloadedShip.getPlot().toLocal(new ChunkPos(reloadedCenter)));
            LevelChunk reloadedChunk2 = reloadedShip.getPlot().getChunk(reloadedShip.getPlot().toLocal(new ChunkPos(reloadedCenter.east())));
            helper.assertTrue(
                    reloadedChunk1 != null && reloadedChunk1.getBlockState(reloadedCenter).is(Blocks.GLOWSTONE),
                    "Reloaded space plot must preserve center Glowstone block"
            );
            helper.assertTrue(
                    reloadedChunk2 != null && reloadedChunk2.getBlockState(reloadedCenter.east()).is(Blocks.DIAMOND_BLOCK),
                    "Reloaded space plot must preserve adjacent Diamond block"
            );
            helper.assertTrue(
                    reloadedShip.getSelfMassTracker() != null && reloadedShip.getSelfMassTracker().getMass() > 0.0,
                    "Reloaded space ship must preserve positive mass"
            );
            helper.assertTrue(
                    Double.isFinite(reloadedShip.logicalPose().position().x)
                            && Math.abs(reloadedShip.logicalPose().position().x - spawnPos.x) < 4.0,
                    "Reloaded space ship pose must stay near saved spawnPos, got " + reloadedShip.logicalPose().position()
            );
            helper.assertTrue(
                    SpacePhysicsManager.getInstance().getLinearVelocity(reloadedShip).lengthSquared() > 0.5,
                    "Reloaded space ship must preserve linear velocity"
            );
            helper.assertTrue(
                    reloadContainer.getAllTickets().containsKey(shipUuid)
                            && reloadContainer.collectForceLoadedSubLevels().contains(reloadedShip),
                    "Reloaded space ship must keep its persistent force-load ticket"
            );

            // Уход из космоса должен очищать персистентный тикет у spaceContainer
            isolatedOverworldDest = createIsolatedLevel(server, overworld, storageAccess, Level.OVERWORLD);
            BlockPos returnPos = helper.absolutePos(new BlockPos(6, 75, 6));
            ShipDimensionTeleporter.warpSubLevel(
                    reloadedShip, isolatedOverworldDest, new Vector3d(returnPos.getX() + 0.5, returnPos.getY() + 0.5, returnPos.getZ() + 0.5), false);
            helper.assertTrue(
                    !reloadContainer.getAllTickets().containsKey(shipUuid)
                            && reloadContainer.getSubLevel(shipUuid) == null,
                    "Warping out of space must remove both the ship and its space persistence ticket"
            );
            ShipyardLifecycleHelper.fullyRemoveSubLevel(reloadedShip, isolatedOverworldDest);
            activeShip = null;

            helper.succeed();
        } catch (IOException e) {
            helper.fail("Unexpected IO failure during space persistence test: " + e.getMessage());
        } finally {
            if (activeShip != null && !activeShip.isRemoved()) {
                ServerLevel owner = activeShip.getLevel();
                if (owner != null) {
                    ShipyardLifecycleHelper.fullyRemoveSubLevel(activeShip, owner);
                }
            }
            if (isolatedOverworldDest != null) {
                try {
                    isolatedOverworldDest.close();
                } catch (IOException ignored) {
                }
            }
            if (spaceSaveLevel != null) {
                try {
                    spaceSaveLevel.close();
                } catch (IOException ignored) {
                }
            }
            if (spaceReloadLevel != null) {
                try {
                    spaceReloadLevel.close();
                } catch (IOException ignored) {
                }
            }
            if (storageAccess != null) {
                try {
                    storageAccess.close();
                } catch (IOException ignored) {
                }
            }
            if (tempRoot != null) {
                try (var walk = Files.walk(tempRoot)) {
                    walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                        try {
                            Files.deleteIfExists(path);
                        } catch (IOException ignored) {
                        }
                    });
                } catch (IOException ignored) {
                }
            }
            if (createdTempShipyard && shipyard != null) {
                removeTemporaryLevel(server, ShipyardManager.SHIPYARD_DIMENSION, shipyard);
            }
        }
    }

    @GameTest(template = "empty", batch = "space_persistence", timeoutTicks = 200)
    public static void testSpaceShipGravityAndOxygenBeforeAndAfterReload(GameTestHelper helper) {
        ServerLevel overworld = helper.getLevel();
        MinecraftServer server = overworld.getServer();

        boolean createdTempShipyard = false;
        ServerLevel shipyard = ShipyardManager.getShipyardLevel(server);
        if (shipyard == null) {
            shipyard = createTemporaryLevel(server, overworld, ShipyardManager.SHIPYARD_DIMENSION);
            createdTempShipyard = shipyard != null;
        }
        helper.assertTrue(shipyard != null, "Shipyard dimension must exist");

        Path tempRoot = null;
        LevelStorageSource.LevelStorageAccess storageAccess = null;
        ServerLevel spaceSaveLevel = null;
        ServerLevel spaceReloadLevel = null;
        ServerSubLevel activeShip = null;

        try {
            tempRoot = Files.createTempDirectory("ad_astranautics_space_fields_");
            storageAccess = LevelStorageSource.createDefault(tempRoot).createAccess("world");

            spaceSaveLevel = createIsolatedLevel(server, overworld, storageAccess, SpaceUtil.SPACE);
            ServerSubLevelContainer saveContainer = ServerSubLevelContainer.getContainer(spaceSaveLevel);
            helper.assertTrue(saveContainer != null, "Space save container must exist");

            Vec3 spawnPos = new Vec3(64.5, 80.5, 64.5);
            activeShip = SpaceBlockSpawner.spawnPhysicsBlock(spaceSaveLevel, spawnPos, Blocks.IRON_BLOCK.defaultBlockState());
            helper.assertTrue(activeShip != null && !activeShip.isRemoved(), "Must spawn a live ship in space");

            UUID shipUuid = activeShip.getUniqueId();
            BlockPos center = activeShip.getPlot().getCenterBlock();

            // Строим герметичную 5x5x5 комнату вокруг center (внутри y = +1..+3, x/z = -1..+1)
            for (int dx = -2; dx <= 2; dx++) {
                for (int dy = 0; dy <= 4; dy++) {
                    for (int dz = -2; dz <= 2; dz++) {
                        boolean shell = Math.abs(dx) == 2 || dy == 0 || dy == 4 || Math.abs(dz) == 2;
                        BlockPos pos = center.offset(dx, dy, dz);
                        BlockState state = shell ? Blocks.IRON_BLOCK.defaultBlockState() : Blocks.AIR.defaultBlockState();
                        setShipPlotBlock(activeShip, shipyard, pos, state);
                    }
                }
            }

            BlockPos normPos = center.offset(-1, 1, 0);
            BlockPos oxyPos = center.offset(1, 1, 0);
            BlockPos testPlotPos = center.offset(0, 2, 0);

            setShipPlotBlock(activeShip, shipyard, normPos, ModBlocks.GRAVITY_NORMALIZER.get().defaultBlockState());
            setShipPlotBlock(activeShip, shipyard, oxyPos, ModBlocks.OXYGEN_DISTRIBUTOR.get().defaultBlockState());

            if (shipyard.getBlockEntity(normPos) instanceof GravityNormalizerBlockEntity normalizer) {
                IEnergyStorage energy = shipyard.getCapability(Capabilities.EnergyStorage.BLOCK, normPos, null);
                helper.assertTrue(energy != null, "GravityNormalizer must expose energy capability");
                energy.receiveEnergy(100_000, false);
                normalizer.setTargetGravity(1.5f);
            } else {
                helper.fail("GravityNormalizerBlockEntity must exist on live ship plot");
            }
            if (shipyard.getBlockEntity(oxyPos) instanceof OxygenDistributorBlockEntity) {
                IEnergyStorage energy = shipyard.getCapability(Capabilities.EnergyStorage.BLOCK, oxyPos, null);
                IFluidHandler fluid = shipyard.getCapability(Capabilities.FluidHandler.BLOCK, oxyPos, null);
                helper.assertTrue(energy != null && fluid != null, "OxygenDistributor must expose energy & fluid capabilities");
                energy.receiveEnergy(100_000, false);
                fluid.fill(new FluidStack(ModFluids.OXYGEN.get(), 4_000), IFluidHandler.FluidAction.EXECUTE);
            } else {
                helper.fail("OxygenDistributorBlockEntity must exist on live ship plot");
            }

            activeShip.getPlot().updateBoundingBox();
            activeShip.buildMassTracker();
            ShipyardLifecycleHelper.updateMassSafe(activeShip, "SpaceFieldsTest");
            SpaceShipSavedData.get(spaceSaveLevel).recordShip(activeShip);

            tickLevels(120, overworld, shipyard, spaceSaveLevel);

            GravityNormalizerBlockEntity liveNorm = (GravityNormalizerBlockEntity) shipyard.getBlockEntity(normPos);
            OxygenDistributorBlockEntity liveOxy = (OxygenDistributorBlockEntity) shipyard.getBlockEntity(oxyPos);
            IEnergyStorage liveNormEnergy = shipyard.getCapability(Capabilities.EnergyStorage.BLOCK, normPos, null);
            helper.assertTrue(liveNorm != null && liveOxy != null, "Live machine block entities must still exist");
            helper.assertTrue(shipyard.shouldTickBlocksAt(normPos), "Shipyard must tick plot chunk at " + normPos);
            helper.assertTrue(liveNormEnergy != null && liveNormEnergy.getEnergyStored() > 0,
                    "GravityNormalizer energy must be non-zero after tick loop, got "
                            + (liveNormEnergy != null ? liveNormEnergy.getEnergyStored() : -1));
            helper.assertTrue(
                    ShipFieldRegistry.resolveServerMachineShip(server, liveNorm) == activeShip,
                    "ShipFieldRegistry must resolve live normalizer to activeShip, got "
                            + ShipFieldRegistry.resolveServerMachineShip(server, liveNorm)
            );
            helper.assertTrue(
                    !((com.ad_astranautics.core.mixin.adastra.GravityNormalizerBlockEntityAccessor) liveNorm)
                            .getLastDistributedBlocks().isEmpty(),
                    "Live GravityNormalizer must populate lastDistributedBlocks during ticking"
            );

            Vector3d worldSample = activeShip.logicalPose().transformPosition(
                    new Vector3d(testPlotPos.getX() + 0.5, testPlotPos.getY() + 0.2, testPlotPos.getZ() + 0.5)
            );
            BlockPos worldSampleBlock = BlockPos.containing(worldSample.x, worldSample.y, worldSample.z);

            Pig livePig = EntityType.PIG.create(spaceSaveLevel);
            helper.assertTrue(livePig != null, "Must create test entity in save space level");
            livePig.setNoGravity(false);
            livePig.setPos(worldSample.x, worldSample.y, worldSample.z);
            spaceSaveLevel.addFreshEntity(livePig);

            helper.assertTrue(
                    Math.abs(GravityApi.API.getGravity(spaceSaveLevel, testPlotPos) - 1.5f) < 0.05f,
                    "Live space ship plot gravity must equal configured 1.5f, got " + GravityApi.API.getGravity(spaceSaveLevel, testPlotPos)
            );
            helper.assertTrue(
                    Math.abs(GravityApi.API.getGravity(spaceSaveLevel, worldSampleBlock) - 1.5f) < 0.05f,
                    "Live space ship world-pos gravity must equal 1.5f, got " + GravityApi.API.getGravity(spaceSaveLevel, worldSampleBlock)
            );
            helper.assertTrue(
                    Math.abs(GravityApi.API.getGravity(livePig) - 1.5f) < 0.05f,
                    "Live entity inside space ship must receive 1.5f gravity, got " + GravityApi.API.getGravity(livePig)
            );
            helper.assertTrue(
                    OxygenApi.API.hasOxygen(spaceSaveLevel, testPlotPos)
                            && OxygenApi.API.hasOxygen(spaceSaveLevel, worldSampleBlock)
                            && OxygenApi.API.hasOxygen(livePig),
                    "Live entity and room inside sealed space ship must have artificial oxygen"
            );
            helper.assertTrue(
                    TemperatureApi.API.getTemperature(livePig) > 0.0f,
                    "Live entity inside oxygenated space ship must have habitable temperature, got "
                            + TemperatureApi.API.getTemperature(livePig)
            );

            spaceSaveLevel.save(null, true, false);
            spaceSaveLevel.close();
            spaceSaveLevel = null;
            activeShip = null;

            spaceReloadLevel = createIsolatedLevel(server, overworld, storageAccess, SpaceUtil.SPACE);
            ServerSubLevelContainer reloadContainer = ServerSubLevelContainer.getContainer(spaceReloadLevel);
            helper.assertTrue(reloadContainer != null, "Reloaded space container must exist");

            SpaceShipSavedData.get(spaceReloadLevel).restoreSpaceShips(server, spaceReloadLevel);
            ServerSubLevel reloadedShip = (ServerSubLevel) reloadContainer.getSubLevel(shipUuid);
            helper.assertTrue(
                    reloadedShip != null && !reloadedShip.isRemoved(),
                    "Space ship with fields must reload from disk"
            );
            activeShip = reloadedShip;

            tickLevels(120, overworld, spaceReloadLevel);

            Vector3d reloadedWorldSample = reloadedShip.logicalPose().transformPosition(
                    new Vector3d(testPlotPos.getX() + 0.5, testPlotPos.getY() + 0.2, testPlotPos.getZ() + 0.5)
            );
            BlockPos reloadedWorldBlock = BlockPos.containing(reloadedWorldSample.x, reloadedWorldSample.y, reloadedWorldSample.z);

            Pig reloadedPig = EntityType.PIG.create(spaceReloadLevel);
            helper.assertTrue(reloadedPig != null, "Must create test entity in reloaded space level");
            reloadedPig.setPos(reloadedWorldSample.x, reloadedWorldSample.y, reloadedWorldSample.z);
            spaceReloadLevel.addFreshEntity(reloadedPig);

            helper.assertTrue(
                    Math.abs(GravityApi.API.getGravity(spaceReloadLevel, testPlotPos) - 1.5f) < 0.05f,
                    "Reloaded space ship plot gravity must equal 1.5f, got " + GravityApi.API.getGravity(spaceReloadLevel, testPlotPos)
            );
            helper.assertTrue(
                    Math.abs(GravityApi.API.getGravity(spaceReloadLevel, reloadedWorldBlock) - 1.5f) < 0.05f,
                    "Reloaded space ship world-pos gravity must equal 1.5f, got " + GravityApi.API.getGravity(spaceReloadLevel, reloadedWorldBlock)
            );
            helper.assertTrue(
                    Math.abs(GravityApi.API.getGravity(reloadedPig) - 1.5f) < 0.05f,
                    "Reloaded entity inside space ship must receive 1.5f gravity, got " + GravityApi.API.getGravity(reloadedPig)
            );
            helper.assertTrue(
                    OxygenApi.API.hasOxygen(spaceReloadLevel, testPlotPos)
                            && OxygenApi.API.hasOxygen(spaceReloadLevel, reloadedWorldBlock)
                            && OxygenApi.API.hasOxygen(reloadedPig),
                    "Reloaded entity and room inside sealed space ship must have artificial oxygen"
            );
            helper.assertTrue(
                    TemperatureApi.API.getTemperature(reloadedPig) > 0.0f,
                    "Reloaded entity inside oxygenated space ship must have habitable temperature, got "
                            + TemperatureApi.API.getTemperature(reloadedPig)
            );

            ShipyardLifecycleHelper.fullyRemoveSubLevel(reloadedShip, spaceReloadLevel);
            activeShip = null;
            helper.succeed();
        } catch (IOException e) {
            helper.fail("Unexpected IO failure during space gravity/oxygen persistence test: " + e.getMessage());
        } finally {
            if (activeShip != null && !activeShip.isRemoved()) {
                ServerLevel owner = activeShip.getLevel();
                if (owner != null) {
                    ShipyardLifecycleHelper.fullyRemoveSubLevel(activeShip, owner);
                }
            }
            if (spaceSaveLevel != null) {
                try {
                    spaceSaveLevel.close();
                } catch (IOException ignored) {
                }
            }
            if (spaceReloadLevel != null) {
                try {
                    spaceReloadLevel.close();
                } catch (IOException ignored) {
                }
            }
            if (storageAccess != null) {
                try {
                    storageAccess.close();
                } catch (IOException ignored) {
                }
            }
            if (tempRoot != null) {
                try (var walk = Files.walk(tempRoot)) {
                    walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                        try {
                            Files.deleteIfExists(path);
                        } catch (IOException ignored) {
                        }
                    });
                } catch (IOException ignored) {
                }
            }
            if (createdTempShipyard && shipyard != null) {
                removeTemporaryLevel(server, ShipyardManager.SHIPYARD_DIMENSION, shipyard);
            }
        }
    }

    private static void setShipPlotBlock(
            ServerSubLevel ship,
            ServerLevel shipyard,
            BlockPos pos,
            BlockState state
    ) {
        ChunkPos cp = new ChunkPos(pos);
        if (ship.getPlot().getChunkHolder(ship.getPlot().toLocal(cp)) == null) {
            ship.getPlot().newEmptyChunk(cp);
        }
        shipyard.setBlock(pos, state, 3);
    }

    private static void tickLevels(int ticks, ServerLevel overworld, ServerLevel... levels) {
        ServerLevelData overworldData = (ServerLevelData) overworld.getLevelData();
        for (int i = 0; i < ticks; i++) {
            overworldData.setGameTime(overworld.getGameTime() + 1L);
            for (ServerLevel lvl : levels) {
                if (lvl != null) {
                    lvl.tick(() -> true);
                }
            }
        }
    }

    @Nullable
    private static ServerLevel createIsolatedLevel(
            MinecraftServer server,
            ServerLevel templateLevel,
            LevelStorageSource.LevelStorageAccess storage,
            ResourceKey<Level> key
    ) {
        try {
            var dimTypes = server.registryAccess().registryOrThrow(Registries.DIMENSION_TYPE);
            ResourceKey<DimensionType> typeKey = ResourceKey.create(Registries.DIMENSION_TYPE, key.location());
            Holder<DimensionType> dimType = dimTypes.getHolder(typeKey)
                    .<Holder<DimensionType>>map(h -> h)
                    .orElseGet(templateLevel::dimensionTypeRegistration);

            var biomes = server.registryAccess().registryOrThrow(Registries.BIOME);
            Holder<Biome> voidBiome = biomes.getHolderOrThrow(Biomes.THE_VOID);
            FlatLevelGeneratorSettings flat = new FlatLevelGeneratorSettings(Optional.empty(), voidBiome, List.of());
            LevelStem stem = new LevelStem(dimType, new FlatLevelSource(flat));

            Executor executor = getServerField(server, "executor");
            return new ServerLevel(
                    server,
                    executor,
                    storage,
                    new DerivedLevelData(server.getWorldData(), server.getWorldData().overworldData()),
                    key,
                    stem,
                    NOOP_PROGRESS,
                    false,
                    0L,
                    List.of(),
                    false,
                    templateLevel.getRandomSequences()
            );
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Failed to create isolated level " + key.location(), e);
        }
    }

    @SuppressWarnings("unchecked")
    @Nullable
    private static ServerLevel createTemporaryLevel(
            MinecraftServer server,
            ServerLevel templateLevel,
            ResourceKey<Level> key
    ) {
        try {
            LevelStorageSource.LevelStorageAccess storage = getServerField(server, "storageSource");
            Map<ResourceKey<Level>, ServerLevel> levels = getServerField(server, "levels");
            ServerLevel created = createIsolatedLevel(server, templateLevel, storage, key);
            if (created != null) {
                levels.put(key, created);
                NeoForge.EVENT_BUS.post(new LevelEvent.Load(created));
            }
            return created;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Failed to create temporary level " + key.location(), e);
        }
    }

    @SuppressWarnings("unchecked")
    private static void removeTemporaryLevel(MinecraftServer server, ResourceKey<Level> key, ServerLevel level) {
        try {
            Map<ResourceKey<Level>, ServerLevel> levels = getServerField(server, "levels");
            NeoForge.EVENT_BUS.post(new LevelEvent.Unload(level));
            levels.remove(key, level);
            level.close();
        } catch (ReflectiveOperationException | java.io.IOException ignored) {
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T getServerField(MinecraftServer server, String fieldName) throws ReflectiveOperationException {
        Field field = MinecraftServer.class.getDeclaredField(fieldName);
        field.setAccessible(true);
        return (T) field.get(server);
    }
}
