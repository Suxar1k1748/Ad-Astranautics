package com.ad_astranautics.core.server;

import com.ad_astranautics.core.mixin.world.ChunkMapAccessor;
import com.ad_astranautics.core.sable.bridge.TrackedEntityBridge;
import com.ad_astranautics.core.orbit.OrbitManager;
import com.ad_astranautics.core.orbit.PlanetFrame;
import com.ad_astranautics.core.physics.SpacePhysicsManager;
import com.ad_astranautics.core.sable.plot.PlotLifecycleHelper;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Vector3d;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import com.ad_astranautics.core.sable.bridge.ShipSeatExtension;
import com.ad_astranautics.core.space.SpaceChunkStreamer;
import com.ad_astranautics.core.util.SpaceUtil;
import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.PhysicsPipelineBody;
import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.EntityMovementExtension;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

@EventBusSubscriber(modid = "ad_astranautics")
public class PlayerTeleportHandler {

    private static final Map<UUID, PendingRide> pendingRides = new ConcurrentHashMap<>();
    private static final Map<UUID, PendingStandingSync> pendingStandingSyncs = new ConcurrentHashMap<>();
    private static final Map<UUID, PendingShipRestore> pendingShipRestores = new ConcurrentHashMap<>();
    private static final Map<UUID, PendingShipVelocity> pendingVelocities = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> prewarmedTime = new ConcurrentHashMap<>();

    public static class PendingShipRestore {
        public final UUID shipId;
        public final Vec3 localPos;
        public int ticksLeft;

        public PendingShipRestore(UUID shipId, Vec3 localPos, int maxTicks) {
            this.shipId = shipId;
            this.localPos = localPos;
            this.ticksLeft = maxTicks;
        }
    }

    public static class PendingStandingSync {
        public final ServerSubLevel ship;
        public final Vec3 localPos;
        public int ticksWaited;
        public int ticksLeft;

        public PendingStandingSync(ServerSubLevel ship, Vec3 localPos, int maxTicks) {
            this.ship = ship;
            this.localPos = localPos;
            this.ticksWaited = 0;
            this.ticksLeft = maxTicks;
        }
    }

    public static void clearLogoutShipTags(ServerPlayer player) {
        if (player == null) return;
        var data = player.getPersistentData();
        data.remove("ad_astranautics.logoutShipId");
        data.remove("ad_astranautics.logoutShipX");
        data.remove("ad_astranautics.logoutShipY");
        data.remove("ad_astranautics.logoutShipZ");
    }

    public static void schedulePendingShipRestore(ServerPlayer player, UUID shipId, Vec3 localPos) {
        if (player != null && shipId != null && localPos != null) {
            pendingShipRestores.put(player.getUUID(), new PendingShipRestore(shipId, localPos, 200));
        }
    }

    public static boolean anchorPlayerToShip(ServerPlayer player, ServerSubLevel ship, Vec3 localPos) {
        if (player == null || ship == null || ship.isRemoved() || localPos == null || ship.getLevel() != player.level()) {
            return false;
        }
        Vec3 worldPos = ship.logicalPose().transformPosition(localPos);
        if (!Double.isFinite(worldPos.x) || !Double.isFinite(worldPos.y) || !Double.isFinite(worldPos.z)) {
            return false;
        }
        if (!SpaceUtil.isSpaceLevel(player.level())
                && (Math.abs(worldPos.x) > 29_999_999.0 || Math.abs(worldPos.z) > 29_999_999.0)) {
            return false;
        }
        player.setPos(worldPos.x, worldPos.y, worldPos.z);
        player.xo = worldPos.x;
        player.yo = worldPos.y;
        player.zo = worldPos.z;
        player.xOld = worldPos.x;
        player.yOld = worldPos.y;
        player.zOld = worldPos.z;
        player.fallDistance = 0.0f;
        if (player instanceof EntityMovementExtension ext) {
            ext.sable$setTrackingSubLevel(ship);
        }
        Vector3d vel = SpacePhysicsManager.getInstance().getLinearVelocity(ship);
        player.setDeltaMovement(vel.x / 20.0, vel.y / 20.0, vel.z / 20.0);
        if (player.connection != null) {
            player.connection.resetPosition();
        }
        if (player.level() instanceof ServerLevel sl) {
            sl.getChunkSource().chunkMap.move(player);
        }
        return true;
    }

    public static void scheduleStandingSync(ServerPlayer player, ServerSubLevel ship, Vec3 localPos) {
        scheduleStandingSync(player, ship, localPos, 160);
    }

    public static void scheduleStandingSync(ServerPlayer player, ServerSubLevel ship, Vec3 localPos, int maxTicks) {
        if (player != null && ship != null && localPos != null) {
            pendingStandingSyncs.put(player.getUUID(), new PendingStandingSync(ship, localPos, maxTicks));
        }
    }

    public static class PendingRide {
        public final UUID vehicleUUID;
        public final Vec3 vehiclePos;
        @Nullable
        public final UUID shipUuid;
        public int delay;
        public int attemptsLeft;
        public boolean mountedOnce;

        public PendingRide(UUID vehicleUUID, Vec3 vehiclePos, int delay, int attemptsLeft) {
            this(vehicleUUID, vehiclePos, null, delay, attemptsLeft);
        }

        public PendingRide(UUID vehicleUUID, Vec3 vehiclePos, @Nullable UUID shipUuid, int delay, int attemptsLeft) {
            this.vehicleUUID = vehicleUUID;
            this.vehiclePos = vehiclePos;
            this.shipUuid = shipUuid;
            this.delay = delay;
            this.attemptsLeft = attemptsLeft;
            this.mountedOnce = false;
        }
    }

    public static void cancelPendingRide(ServerPlayer player) {
        if (player != null) {
            pendingRides.remove(player.getUUID());
        }
    }

    public static void cancelPendingRide(UUID playerUuid) {
        if (playerUuid != null) {
            pendingRides.remove(playerUuid);
        }
    }

    public static class PendingEntityRide {
        public final UUID passengerUUID;
        public final UUID vehicleUUID;
        public final Vec3 vehiclePos;
        public final ServerLevel level;
        public int delay;
        public int attemptsLeft;

        public PendingEntityRide(UUID passengerUUID, UUID vehicleUUID, Vec3 vehiclePos, ServerLevel level, int delay, int attemptsLeft) {
            this.passengerUUID = passengerUUID;
            this.vehicleUUID = vehicleUUID;
            this.vehiclePos = vehiclePos;
            this.level = level;
            this.delay = delay;
            this.attemptsLeft = attemptsLeft;
        }
    }

    private static final Map<UUID, PendingEntityRide> pendingEntityRides = new ConcurrentHashMap<>();

    public static void scheduleEntityRide(UUID passengerUUID, UUID vehicleUUID, Vec3 vehiclePos, ServerLevel level) {
        if (passengerUUID != null && vehicleUUID != null && level != null) {
            pendingEntityRides.put(passengerUUID, new PendingEntityRide(passengerUUID, vehicleUUID, vehiclePos, level, 2, 10));
        }
    }

    public record PendingShipVelocity(Object subLevel, Vector3d linVel, Vector3d angVel, int ticksLeft) {}

    private static boolean hasUnmountedPendingRideForShip(UUID shipUuid) {
        if (shipUuid == null) return false;
        for (PendingRide ride : pendingRides.values()) {
            if (shipUuid.equals(ride.shipUuid) && !ride.mountedOnce) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    private static Entity findPendingSeat(ServerLevel level, PendingRide pending) {
        if (level == null || pending == null) return null;
        Entity vehicle = level.getEntity(pending.vehicleUUID);
        if (vehicle == null && pending.vehiclePos != null) {
            List<Entity> candidates = level.getEntities(null, new AABB(pending.vehiclePos, pending.vehiclePos).inflate(4.0));
            for (Entity e : candidates) {
                if (e instanceof SeatEntity && e.getPassengers().isEmpty()) {
                    return e;
                }
            }
        }
        return vehicle;
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        Iterator<Map.Entry<UUID, PendingShipVelocity>> iterator = pendingVelocities.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, PendingShipVelocity> entry = iterator.next();
            PendingShipVelocity pending = entry.getValue();
            boolean waitForSeat = pending.subLevel() instanceof ServerSubLevel wSsl
                    && pending.ticksLeft() > 0
                    && hasUnmountedPendingRideForShip(wSsl.getUniqueId());
            if (pending.ticksLeft() <= 0 || (!waitForSeat && pending.ticksLeft() <= 4
                    && pending.subLevel() instanceof ServerSubLevel readySsl
                    && SpaceUtil.isSpaceLevel(readySsl.getLevel()))) {
                iterator.remove();
                if (pending.subLevel() instanceof ServerSubLevel ssl && !ssl.isRemoved() && ssl.getLevel() instanceof ServerLevel sl) {
                    if (SpaceUtil.isSpaceLevel(sl)) {
                        SpacePhysicsManager.getInstance().setVelocities(ssl, pending.linVel(), pending.angVel());
                    } else {
                        SubLevelPhysicsSystem destPhysics = SubLevelPhysicsSystem.get(sl);
                        if (destPhysics != null && destPhysics.getPipeline() != null) {
                            try {
                                destPhysics.getPipeline().addLinearAndAngularVelocity((PhysicsPipelineBody) ssl, pending.linVel(), pending.angVel());
                            } catch (Exception e) {
                                // если корабль улетел в пустой чанк без игроков, физика выгрузится и кинет Body has been removed, это норма
                                if (e.getMessage() == null || !e.getMessage().contains("Body has been removed")) {
                                    Sable.LOGGER.error("Failed to apply ship velocity to " + ssl.getUniqueId(), e);
                                }
                            }
                        }
                    }
                }
            } else {
                entry.setValue(new PendingShipVelocity(pending.subLevel(), pending.linVel(), pending.angVel(), pending.ticksLeft() - 1));
            }
        }

        Iterator<Map.Entry<UUID, PendingEntityRide>> entityRideIterator = pendingEntityRides.entrySet().iterator();
        while (entityRideIterator.hasNext()) {
            Map.Entry<UUID, PendingEntityRide> entry = entityRideIterator.next();
            PendingEntityRide pending = entry.getValue();
            if (--pending.delay <= 0) {
                Entity passenger = pending.level.getEntity(pending.passengerUUID);
                Entity vehicle = pending.level.getEntity(pending.vehicleUUID);
                if (vehicle == null && pending.vehiclePos != null) {
                    List<Entity> candidates = pending.level.getEntities(null, new AABB(pending.vehiclePos, pending.vehiclePos).inflate(2.0));
                    for (Entity e : candidates) {
                        if (e instanceof SeatEntity) {
                            vehicle = e;
                            break;
                        }
                    }
                }
                boolean success = false;
                if (passenger != null && passenger.isAlive() && vehicle != null && vehicle.isAlive() && passenger.level() == vehicle.level()) {
                    success = passenger.startRiding(vehicle, true);
                }
                if (success || --pending.attemptsLeft <= 0) {
                    entityRideIterator.remove();
                } else {
                    pending.delay = 1;
                }
            }
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        checkPlayerTeleport(player);
    }

    public static void checkPlayerTeleport(ServerPlayer player) {
        UUID playerUuid = player.getUUID();
        PendingShipRestore shipRestore = pendingShipRestores.get(playerUuid);
        if (shipRestore != null) {
            if (!SpaceUtil.isSpaceLevel(player.level()) || !player.isAlive() || player.isPassenger() || player.isSpectator()) {
                pendingShipRestores.remove(playerUuid);
                clearLogoutShipTags(player);
            } else {
                ServerSubLevel ship = PlotLifecycleHelper.getShip(player.server, shipRestore.shipId);
                if (ship != null && !ship.isRemoved() && ship.getLevel() == player.level()) {
                    pendingShipRestores.remove(playerUuid);
                    clearLogoutShipTags(player);
                    if (anchorPlayerToShip(player, ship, shipRestore.localPos)) {
                        scheduleStandingSync(player, ship, shipRestore.localPos);
                    }
                } else if (--shipRestore.ticksLeft <= 0) {
                    pendingShipRestores.remove(playerUuid);
                }
            }
        }
        PendingStandingSync standingSync = pendingStandingSyncs.get(playerUuid);
        if (standingSync != null) {
            ServerSubLevel syncShip = standingSync.ship;
            if (syncShip == null || syncShip.isRemoved() || syncShip.getLevel() != player.level()
                    || !player.isAlive() || player.isPassenger() || player.isSpectator() || --standingSync.ticksLeft <= 0) {
                pendingStandingSyncs.remove(playerUuid);
            } else {
                standingSync.ticksWaited++;
                // держим игрока на движущемся корабле, пока клиент грузит чанки и шейдеры, иначе корабль улетит из радиуса трекинга
                if (anchorPlayerToShip(player, syncShip, standingSync.localPos)) {
                    boolean tracked = syncShip.getTrackingPlayers().contains(player.getGameProfile().getId());
                    if (!tracked && (standingSync.ticksWaited == 2 || standingSync.ticksWaited % 10 == 0)
                            && player.level() instanceof ServerLevel sl) {
                        PlotLifecycleHelper.syncNewSubLevelImmediately(sl, syncShip, Collections.emptyList(), null);
                        tracked = syncShip.getTrackingPlayers().contains(player.getGameProfile().getId());
                    }
                    if (standingSync.ticksWaited >= 2 && tracked && player.connection != null) {
                        Vec3 targetWorld = syncShip.logicalPose().transformPosition(standingSync.localPos);
                        player.connection.teleport(
                                targetWorld.x, targetWorld.y, targetWorld.z,
                                0.0f, 0.0f,
                                Set.of(
                                        RelativeMovement.X_ROT,
                                        RelativeMovement.Y_ROT
                                )
                        );
                        pendingStandingSyncs.remove(playerUuid);
                    }
                } else {
                    pendingStandingSyncs.remove(playerUuid);
                }
            }
        }
        PendingRide pending = pendingRides.get(playerUuid);
        if (pending != null) {
            if (player.isShiftKeyDown()) {
                pendingRides.remove(playerUuid);
                if (player.isPassenger()) {
                    player.stopRiding();
                }
                return;
            }

            ServerLevel level = (ServerLevel) player.level();
            Entity vehicle = findPendingSeat(level, pending);
            if (--pending.delay > 0) {
                // удерживаем игрока рядом с сиденьем пока клиент переключает измерение
                player.fallDistance = 0.0f;
                if (vehicle != null && vehicle.isAlive() && player.getVehicle() != vehicle
                        && player.distanceToSqr(vehicle) > 2.25) {
                    player.setPos(vehicle.getX(), vehicle.getY(), vehicle.getZ());
                    player.setDeltaMovement(Vec3.ZERO);
                }
            } else {
                if (vehicle != null && vehicle.isAlive() && player.isAlive() && player.level() == vehicle.level()) {
                    if (pending.shipUuid != null) {
                        ServerSubLevel ship = PlotLifecycleHelper.getShip(level.getServer(), pending.shipUuid);
                        if (ship != null && !ship.isRemoved() && ship.getLevel() == level
                                && !ship.getTrackingPlayers().contains(player.getGameProfile().getId())) {
                            PlotLifecycleHelper.syncNewSubLevelImmediately(level, ship, Collections.emptyList(), null);
                        }
                    }
                    if (player.getVehicle() == vehicle) {
                        pending.mountedOnce = true;
                        if (pending.attemptsLeft > 3) {
                            pending.attemptsLeft = 3;
                        }
                    } else if (pending.mountedOnce) {
                        // уже успел сесть и сам слез, обратно не затягиваем
                        pendingRides.remove(playerUuid);
                        return;
                    } else {
                        if (player.distanceToSqr(vehicle) > 2.25) {
                            player.setPos(vehicle.getX(), vehicle.getY(), vehicle.getZ());
                            player.setDeltaMovement(Vec3.ZERO);
                            player.fallDistance = 0.0f;
                            player.connection.teleport(vehicle.getX(), vehicle.getY(), vehicle.getZ(), player.getYRot(), player.getXRot());
                        }
                        player.startRiding(vehicle, true);
                        if (player.getVehicle() == vehicle) {
                            pending.mountedOnce = true;
                            if (pending.attemptsLeft > 3) {
                                pending.attemptsLeft = 3;
                            }
                        }
                    }
                    level.getChunkSource().chunkMap.move(player);
                    sendPassengersIfTracked(level, player, vehicle);
                }

                if (--pending.attemptsLeft <= 0) {
                    pendingRides.remove(playerUuid);
                } else {
                    pending.delay = 2;
                }
            }
        }

        // лечим призрачную посадку, если сиденье потеряло пассажира или уехало дальше 50 блоков
        if (!isPendingRide(player) && player.isPassenger() && player.getVehicle() instanceof ShipSeatExtension) {
            Entity v = player.getVehicle();
            if (!v.getPassengers().contains(player) || player.distanceToSqr(v) > 2500.0) {
                player.stopRiding();
            }
        }
        
        long now = player.level().getGameTime();
        long lastTeleport = player.getPersistentData().getLong("ad_astranautics.lastTeleportTime");
        if (lastTeleport > 0L && now >= lastTeleport && now - lastTeleport < 10L) {
            return;
        }

        String currentDim = player.level().dimension().location().toString();
        boolean isSpace = SpaceUtil.isSpaceLevel(player.level());
        
        if (isSpace) {
            ServerSubLevel controlledShip = PlanetTransit.resolvePlayerControlledShip(player);
            if (controlledShip != null && ShipTeleportHandler.isRecentlyTeleported(controlledShip.getUniqueId(), now, 10L)) {
                return;
            }
            for (OrbitManager.Planet p : OrbitManager.getPlanets()) {
                if (p.dimensionName == null) continue;
                
                double r = p.collisionRadius;
                boolean collision = false;
                Vec3 entryLocalPos = null;
                
                if (controlledShip != null) {
                    Vector3d shipPos = controlledShip.logicalPose().position();
                    Vec3 localShip = OrbitManager.getPlanetPositionFromSpace(p.name, shipPos.x(), shipPos.y(), shipPos.z());
                    double shipDist = PlanetFrame.surfaceDistanceToCube(p, localShip);
                    if (shipDist <= 280.0 && shipDist > PlanetFrame.ENTRY_ALTITUDE_OFFSET) {
                        Long lastPrewarm = prewarmedTime.get(playerUuid);
                        if (lastPrewarm == null || now - lastPrewarm > 40L) {
                            prewarmedTime.put(playerUuid, now);
                            ResourceKey<Level> destKey = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(p.dimensionName));
                            ServerLevel destLevel = player.server.getLevel(destKey);
                            if (destLevel != null) {
                                double[] landingXZ = PlanetTransit.previewLandingXZ((ServerLevel) player.level(), p, localShip, controlledShip, player);
                                int cx = Mth.floor(landingXZ[0]) >> 4;
                                int cz = Mth.floor(landingXZ[1]) >> 4;
                                destLevel.getChunkSource().addRegionTicket(SpaceChunkStreamer.SPACE_PLAYER_CHUNKS, new ChunkPos(cx, cz), 2, playerUuid);
                            }
                        }
                    }
                    if (shipDist <= PlanetFrame.ENTRY_ALTITUDE_OFFSET) {
                        collision = true;
                        entryLocalPos = localShip;
                    }
                } else {
                    Vec3 globalPlayer = player.position();
                    Vec3 localPlayer = OrbitManager.getPlanetPositionFromSpace(p.name, globalPlayer.x, globalPlayer.y, globalPlayer.z);
                    double distToEdge = PlanetFrame.surfaceDistanceToCube(p, localPlayer);

                    double stepSpeed = Math.sqrt(player.position().distanceToSqr(player.xo, player.yo, player.zo));
                    double prewarmHorizon = Math.max(320.0, Math.min(2400.0, stepSpeed * 60.0));
                    if (distToEdge <= prewarmHorizon && distToEdge > PlanetFrame.ENTRY_ALTITUDE_OFFSET) {
                        Long lastPrewarm = prewarmedTime.get(playerUuid);
                        long interval = distToEdge <= 320.0 ? 15L : 30L;
                        if (lastPrewarm == null || now - lastPrewarm >= interval) {
                            prewarmedTime.put(playerUuid, now);
                            ResourceKey<Level> destKey = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(p.dimensionName));
                            ServerLevel destLevel = player.server.getLevel(destKey);
                            if (destLevel != null) {
                                double[] landingXZ = PlanetTransit.previewLandingXZ((ServerLevel) player.level(), p, localPlayer, controlledShip, player);
                                int cx = Mth.floor(landingXZ[0]) >> 4;
                                int cz = Mth.floor(landingXZ[1]) >> 4;
                                int ticketRadius = distToEdge <= 320.0 ? 2 : 1;
                                destLevel.getChunkSource().addRegionTicket(SpaceChunkStreamer.SPACE_PLAYER_CHUNKS, new ChunkPos(cx, cz), ticketRadius, playerUuid);
                            }
                        }
                    }

                    if (distToEdge <= PlanetFrame.ENTRY_ALTITUDE_OFFSET) {
                        collision = true;
                        entryLocalPos = localPlayer;
                    } else {
                        double distMovedSqr = player.position().distanceToSqr(player.xo, player.yo, player.zo);
                        if (distMovedSqr > 4.0) {
                            Vec3 prevGlobal = new Vec3(player.xo, player.yo, player.zo);
                            Vec3 prevLocal = OrbitManager.getPlanetPositionFromSpace(p.name, prevGlobal.x, prevGlobal.y, prevGlobal.z);
                            double dist = Math.sqrt(distMovedSqr);
                            int steps = Mth.clamp((int) (dist / 10.0) + 1, 2, 120);
                            for (int step = 1; step < steps; step++) {
                                double alpha = (double) step / steps;
                                double interX = Mth.lerp(alpha, prevLocal.x, localPlayer.x);
                                double interY = Mth.lerp(alpha, prevLocal.y, localPlayer.y);
                                double interZ = Mth.lerp(alpha, prevLocal.z, localPlayer.z);

                                double stepDx = Math.max(0.0, Math.abs(interX) - r);
                                double stepDy = Math.max(0.0, Math.abs(interY) - r);
                                double stepDz = Math.max(0.0, Math.abs(interZ) - r);
                                double stepDist = Math.sqrt(stepDx * stepDx + stepDy * stepDy + stepDz * stepDz);
                                if (stepDist <= PlanetFrame.ENTRY_ALTITUDE_OFFSET) {
                                    collision = true;
                                    entryLocalPos = new Vec3(interX, interY, interZ);
                                    break;
                                }
                            }
                        }
                    }
                }
                
                if (collision) {
                    if (controlledShip != null && ShipTeleportHandler.isRecentlyTeleported(controlledShip.getUniqueId(), now, 10L)) {
                        break;
                    }
                    ResourceKey<Level> destKey = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(p.dimensionName));
                    ServerLevel destLevel = player.server.getLevel(destKey);
                    if (destLevel != null) {
                        prewarmedTime.remove(playerUuid);
                        if (controlledShip != null) {
                            PlanetTransit.warpShipSpaceToPlanet((ServerLevel) player.level(), controlledShip, destLevel, p, entryLocalPos, player);
                        } else {
                            PlanetTransit.warpSoloPlayerSpaceToPlanet(player, destLevel, p, entryLocalPos);
                        }
                    }
                    break;
                }
            }
        } else {
            OrbitManager.Planet currentPlanet = OrbitManager.getPlanet(currentDim);
            double exitHeight = PlanetFrame.effectiveExitHeight(currentPlanet, player.level());

            ServerSubLevel playerShip = PlanetTransit.resolvePlayerControlledShip(player);
            if (playerShip != null && ShipTeleportHandler.isRecentlyTeleported(playerShip.getUniqueId(), now, 10L)) {
                return;
            }
            double currentY = playerShip != null ? playerShip.logicalPose().position().y() : player.getY();
            boolean shouldWarp = currentY >= exitHeight;

            if (shouldWarp && currentPlanet != null) {
                ResourceKey<Level> spaceKey = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("ad_astranautics:space"));
                ServerLevel spaceLevel = player.server.getLevel(spaceKey);
                if (spaceLevel != null) {
                    prewarmedTime.remove(playerUuid);
                    if (playerShip != null) {
                        PlanetTransit.warpShipPlanetToSpace((ServerLevel) player.level(), playerShip, spaceLevel, currentPlanet, player);
                    } else {
                        PlanetTransit.warpSoloPlayerPlanetToSpace(player, spaceLevel, currentPlanet);
                    }
                }
            }
        }
    }


    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() != null) {
            UUID id = event.getEntity().getUUID();
            pendingRides.remove(id);
            pendingStandingSyncs.remove(id);
            pendingShipRestores.remove(id);
            prewarmedTime.remove(id);
        }
    }

    public static void cleanUp() {
        pendingRides.clear();
        pendingStandingSyncs.clear();
        pendingShipRestores.clear();
        pendingVelocities.clear();
        pendingEntityRides.clear();
        prewarmedTime.clear();
    }

    public static boolean isPendingRide(ServerPlayer player) {
        return player != null && pendingRides.containsKey(player.getUUID());
    }

    public static boolean isPendingRide(UUID playerUuid) {
        return playerUuid != null && pendingRides.containsKey(playerUuid);
    }

    public static void scheduleRide(ServerPlayer player, UUID vehicleUUID, Vec3 vehiclePos) {
        scheduleRide(player, vehicleUUID, vehiclePos, null);
    }

    public static void scheduleRide(ServerPlayer player, UUID vehicleUUID, Vec3 vehiclePos, @Nullable UUID shipUuid) {
        if (player != null) {
            // 5 тиков задержки чтобы клиент успел поднять ClientLevel после смены мира
            pendingRides.put(player.getUUID(), new PendingRide(vehicleUUID, vehiclePos, shipUuid, 5, 20));
        }
    }

    public static void scheduleShipVelocity(Object subLevel, Vector3d linVel, Vector3d angVel) {
        scheduleShipVelocity(subLevel, linVel, angVel, 10);
    }

    public static void scheduleShipVelocity(Object subLevel, Vector3d linVel, Vector3d angVel, int ticksLeft) {
        pendingVelocities.put(((ServerSubLevel) subLevel).getUniqueId(), new PendingShipVelocity(subLevel, linVel, angVel, ticksLeft));
    }

    // отправляем пассажиров только когда клиент уже получил спавн сиденья
    public static boolean sendPassengersIfTracked(ServerLevel level, ServerPlayer player, Entity vehicle) {
        if (level == null || player == null || vehicle == null || player.connection == null) {
            return false;
        }
        Object tracked = ((ChunkMapAccessor) level.getChunkSource().chunkMap)
                .ad_astranautics$getEntityMap()
                .get(vehicle.getId());
        if (tracked instanceof TrackedEntityBridge bridge && bridge.ad_astranautics$ensureTrackedAndCheck(player)) {
            player.connection.send(new ClientboundSetPassengersPacket(vehicle));
            return true;
        }
        return false;
    }
}
