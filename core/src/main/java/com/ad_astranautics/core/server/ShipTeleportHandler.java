package com.ad_astranautics.core.server;

import com.ad_astranautics.core.orbit.OrbitManager;
import com.ad_astranautics.core.orbit.PlanetFrame;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import com.ad_astranautics.core.sable.bridge.ShipSeatExtension;
import com.ad_astranautics.core.space.DormantShips;
import com.ad_astranautics.core.space.SpaceChunkStreamer;
import com.ad_astranautics.core.util.PhysicsStaffTracker;
import com.ad_astranautics.core.util.SpaceUtil;
import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import dev.ryanhcode.sable.Sable;
import net.minecraft.world.phys.AABB;

@EventBusSubscriber(modid = "ad_astranautics")
public class ShipTeleportHandler {

    private static final Map<UUID, Long> lastShipTeleportTimes = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> lastShipPrewarmTimes = new ConcurrentHashMap<>();

    public static void recordTeleport(UUID shipId, long time) {
        if (shipId != null) {
            lastShipTeleportTimes.put(shipId, time);
        }
    }

    public static boolean isRecentlyTeleported(UUID shipId, long now, long windowTicks) {
        Long t = shipId != null ? lastShipTeleportTimes.get(shipId) : null;
        return t != null && now - t >= 0 && now - t < windowTicks;
    }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        
        String currentDim = level.dimension().location().toString();
        ServerSubLevelContainer container = ServerSubLevelContainer.getContainer(level);
        if (container == null) return;
        
        List<ServerSubLevel> activeSubLevels = new ArrayList<>(container.getAllSubLevels());
        boolean checkOrbits = (level.getGameTime() % 5L == 0L);
        long now = level.getGameTime();
        
        for (ServerSubLevel ssl : activeSubLevels) {
            if (ssl == null || ssl.isRemoved()) continue;
            if (DormantShips.isDormant(ssl)) continue;
            Long lastTeleport = lastShipTeleportTimes.get(ssl.getUniqueId());
            if (lastTeleport != null && now >= lastTeleport && now - lastTeleport < 10L) continue;

            Vector3d center = ssl.logicalPose().position();
            double cx = center.x();
            double cy = center.y();
            double cz = center.z();
            
            if (PhysicsStaffTracker.isSubLevelBeingDragged(ssl.getUniqueId())) {
                continue;
            }
            
            boolean isSpace = SpaceUtil.isSpaceLevel(level);
            
            if (isSpace) {
                PlanetApproach.tick(level, ssl, new Vec3(cx, cy, cz), now);
                Vec3 globalShip = new Vec3(cx, cy, cz);
                for (OrbitManager.Planet p : OrbitManager.getPlanets()) {
                    if (p.dimensionName == null) continue;

                    Vec3 localShip = OrbitManager.getPlanetPositionFromSpace(p.name, globalShip.x, globalShip.y, globalShip.z);
                    double shipDist = PlanetFrame.surfaceDistanceToCube(p, localShip);

                    if (checkOrbits && shipDist <= 280.0 && shipDist > PlanetFrame.ENTRY_ALTITUDE_OFFSET) {
                        Long lastPrewarm = lastShipPrewarmTimes.get(ssl.getUniqueId());
                        if (lastPrewarm == null || now - lastPrewarm > 40L) {
                            lastShipPrewarmTimes.put(ssl.getUniqueId(), now);
                            ResourceKey<Level> destKey = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(p.dimensionName));
                            ServerLevel destLevel = level.getServer().getLevel(destKey);
                            if (destLevel != null) {
                                double[] landingXZ = PlanetTransit.previewLandingXZ(level, p, localShip, ssl, null);
                                int chunkX = Mth.floor(landingXZ[0]) >> 4;
                                int chunkZ = Mth.floor(landingXZ[1]) >> 4;
                                destLevel.getChunkSource().addRegionTicket(SpaceChunkStreamer.SPACE_SHIP_CHUNKS, new ChunkPos(chunkX, chunkZ), 2, ssl.getUniqueId());
                            }
                        }
                    }

                    if (shipDist <= PlanetFrame.ENTRY_ALTITUDE_OFFSET) {
                        ResourceKey<Level> destKey = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(p.dimensionName));
                        ServerLevel destLevel = level.getServer().getLevel(destKey);
                        if (destLevel != null) {
                            lastShipTeleportTimes.put(ssl.getUniqueId(), now);
                            lastShipPrewarmTimes.remove(ssl.getUniqueId());
                            PlanetTransit.warpShipSpaceToPlanet(level, ssl, destLevel, p, localShip, null);
                        }
                        break;
                    }
                }
            } else {
                OrbitManager.Planet currentPlanet = OrbitManager.getPlanet(currentDim);
                double exitHeight = currentPlanet != null ? currentPlanet.exitHeight : 2000.0;

                if (currentPlanet != null) {
                    if (cy >= exitHeight) {
                        ResourceKey<Level> spaceKey = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("ad_astranautics:space"));
                        ServerLevel spaceLevel = level.getServer().getLevel(spaceKey);
                        if (spaceLevel != null) {
                            lastShipTeleportTimes.put(ssl.getUniqueId(), now);
                            lastShipPrewarmTimes.remove(ssl.getUniqueId());
                            PlanetTransit.warpShipPlanetToSpace(level, ssl, spaceLevel, currentPlanet, null);
                        }
                    }
                }
            }
        }
    }


    public static boolean isPlayerOnShip(ServerPlayer player, ServerSubLevel ssl) {
        if (player == null || ssl == null) return false;
        if (player.getRootVehicle() instanceof SeatEntity se) {
            UUID shipUuid = ((ShipSeatExtension) se).ad_astranautics$getShipUuid();
            if (ssl.getUniqueId().equals(shipUuid)) return true;
        }
        if (Sable.HELPER.getTrackingSubLevel(player) == ssl) {
            return true;
        }
        if (player.level() == ssl.getLevel()) {
            var box = ssl.boundingBox();
            if (box != null && Double.isFinite(box.minX()) && Double.isFinite(box.maxX())) {
                AABB aabb = new AABB(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()).inflate(2.5, 3.0, 2.5);
                if (aabb.contains(player.getX(), player.getY(), player.getZ())) {
                    return true;
                }
            }
        }
        return false;
    }

    public static void cleanUp() {
        lastShipTeleportTimes.clear();
        lastShipPrewarmTimes.clear();
    }
}
