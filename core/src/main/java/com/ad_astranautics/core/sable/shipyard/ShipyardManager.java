package com.ad_astranautics.core.sable.shipyard;

import com.ad_astranautics.core.util.ShipPoseUtil;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import com.ad_astranautics.core.server.PlanetApproach;
import com.ad_astranautics.core.server.ShipMobDragHandler;
import com.ad_astranautics.core.util.SpaceUtil;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.companion.math.Pose3d;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMaps;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.longs.LongSets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import org.joml.Vector2i;

public final class ShipyardManager {

    public static final ResourceKey<Level> SHIPYARD_DIMENSION = ResourceKey.create(
            Registries.DIMENSION,
            ResourceLocation.fromNamespaceAndPath("ad_astranautics", "shipyard")
    );

    private static final Map<UUID, ServerSubLevel> REGISTERED_SHIPS = new ConcurrentHashMap<>();
    private static final Long2ObjectMap<ServerSubLevel> SHIPS_BY_CHUNK = Long2ObjectMaps.synchronize(new Long2ObjectOpenHashMap<>());
    private static final Long2ObjectMap<ServerSubLevel> SHIPS_BY_PLOT = Long2ObjectMaps.synchronize(new Long2ObjectOpenHashMap<>());
    private static final Map<UUID, LongSet> CHUNKS_BY_SHIP = new ConcurrentHashMap<>();

    private ShipyardManager() {}

    @Nullable
    public static ServerLevel getShipyardLevel(MinecraftServer server) {
        if (server == null) return null;
        return server.getLevel(SHIPYARD_DIMENSION);
    }

    @Nullable
    public static ServerSubLevelContainer getShipyardContainer(MinecraftServer server) {
        ServerLevel level = getShipyardLevel(server);
        return level != null ? ServerSubLevelContainer.getContainer(level) : null;
    }

    // берем первый слот плота который не занят ни на верфи, ни нативными плотами в других мирах
    public static ServerSubLevel allocateAvailableShipyardSubLevel(
            @Nullable MinecraftServer server,
            ServerSubLevelContainer shipyardContainer,
            Pose3d pose) {
        Vector2i shipOrigin = shipyardContainer.getOrigin();
        int sideLength = 1 << shipyardContainer.getLogSideLength();
        for (int lx = 0; lx < sideLength; lx++) {
            for (int lz = 0; lz < sideLength; lz++) {
                int idx = shipyardContainer.getIndex(lx, lz);
                if (shipyardContainer.getOccupancy().get(idx) || shipyardContainer.getSubLevel(lx, lz) != null) {
                    continue;
                }
                int plotX = shipOrigin.x + lx;
                int plotZ = shipOrigin.y + lz;
                if (SHIPS_BY_PLOT.containsKey(ChunkPos.asLong(plotX, plotZ))) {
                    continue;
                }
                if (server != null && isPlotSlotOccupiedInAnyLevel(server, shipyardContainer, plotX, plotZ)) {
                    continue;
                }
                return (ServerSubLevel) shipyardContainer.allocateSubLevel(UUID.randomUUID(), lx, lz, pose);
            }
        }
        return (ServerSubLevel) shipyardContainer.allocateNewSubLevel(pose);
    }

    private static boolean isPlotSlotOccupiedInAnyLevel(
            MinecraftServer server,
            ServerSubLevelContainer exclude,
            int plotX,
            int plotZ) {
        for (ServerLevel other : server.getAllLevels()) {
            ServerSubLevelContainer otherContainer = ServerSubLevelContainer.getContainer(other);
            if (otherContainer == null || otherContainer == exclude) {
                continue;
            }
            Vector2i otherOrigin = otherContainer.getOrigin();
            int olx = plotX - otherOrigin.x;
            int olz = plotZ - otherOrigin.y;
            int otherSide = 1 << otherContainer.getLogSideLength();
            if (olx >= 0 && olx < otherSide && olz >= 0 && olz < otherSide) {
                int otherIdx = otherContainer.getIndex(olx, olz);
                if (otherContainer.getOccupancy().get(otherIdx) || otherContainer.getSubLevel(olx, olz) != null) {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean isShipyardLevel(@Nullable Level level) {
        return level != null && SHIPYARD_DIMENSION.equals(level.dimension());
    }

    public static boolean isShipyardPlotChunkActive(@Nullable ServerLevel level, int chunkX, int chunkZ) {
        if (!isShipyardLevel(level)) {
            return false;
        }
        if (getShipForChunk(chunkX, chunkZ) != null) {
            return true;
        }
        ServerSubLevelContainer container = level.getServer() != null ? getShipyardContainer(level.getServer()) : null;
        return container != null && container.getPlot(chunkX, chunkZ) != null;
    }

    public static boolean isShipyardPlot(BlockPos pos) {
        if (pos == null) return false;
        return isShipyardPlot(pos.getX() >> 4, pos.getZ() >> 4);
    }

    public static boolean isShipyardPlot(int chunkX, int chunkZ) {
        long plotKey = ChunkPos.asLong(chunkX >> 7, chunkZ >> 7);
        ServerSubLevel ship = SHIPS_BY_PLOT.get(plotKey);
        if (ship != null && !ship.isRemoved()) {
            return true;
        }
        long key = ChunkPos.asLong(chunkX, chunkZ);
        if (SHIPS_BY_CHUNK.containsKey(key)) {
            ServerSubLevel s = SHIPS_BY_CHUNK.get(key);
            return s != null && !s.isRemoved();
        }
        return false;
    }

    public static boolean isShipyardPlotOrCoordinates(int chunkX, int chunkZ) {
        if (isShipyardPlot(chunkX, chunkZ)) {
            return true;
        }
        return ShipyardConstants.isPlotGridChunk(chunkX, chunkZ);
    }

    public static boolean isShipyardPlotOrCoordinates(BlockPos pos) {
        if (pos == null) return false;
        return isShipyardPlotOrCoordinates(pos.getX() >> 4, pos.getZ() >> 4);
    }

    public static boolean isStoredInShipyard(@Nullable ServerLevel level, BlockPos pos) {
        if (pos == null) return false;
        return isStoredInShipyard(level, pos.getX() >> 4, pos.getZ() >> 4);
    }

    public static boolean isStoredInShipyard(@Nullable ServerLevel level, int chunkX, int chunkZ) {
        if (level == null || isShipyardLevel(level) || level.getServer() == null) {
            return false;
        }

        ServerLevel shipyard = getShipyardLevel(level.getServer());
        if (shipyard == null) {
            return false;
        }

        ServerSubLevelContainer levelContainer = ServerSubLevelContainer.getContainer(level);
        LevelPlot nativePlot = levelContainer != null ? levelContainer.getPlot(chunkX, chunkZ) : null;
        if (nativePlot != null) {
            for (PlotChunkHolder holder : nativePlot.getLoadedChunks()) {
                if (holder.getChunk() != null) {
                    return isShipyardLevel(holder.getChunk().getLevel());
                }
            }
            if (nativePlot.getSubLevel() instanceof ServerSubLevel ssl && REGISTERED_SHIPS.containsKey(ssl.getUniqueId())) {
                return true;
            }
            ServerSubLevelContainer shipyardContainer = ServerSubLevelContainer.getContainer(shipyard);
            return (shipyardContainer != null && shipyardContainer.getPlot(chunkX, chunkZ) != null)
                    || shipyard.getChunkSource().hasChunk(chunkX, chunkZ);
        }

        if (isShipyardPlot(chunkX, chunkZ)) {
            return true;
        }

        if (ShipyardConstants.isPlotGridChunk(chunkX, chunkZ)) {
            ServerSubLevelContainer shipyardContainer = ServerSubLevelContainer.getContainer(shipyard);
            return (shipyardContainer != null && shipyardContainer.getPlot(chunkX, chunkZ) != null)
                    || shipyard.getChunkSource().hasChunk(chunkX, chunkZ);
        }

        return false;
    }

    public static boolean hasShipyardChunk(@Nullable LevelPlot plot) {
        if (plot == null) {
            return false;
        }
        for (PlotChunkHolder holder : plot.getLoadedChunks()) {
            if (holder.getChunk() != null && isShipyardLevel(holder.getChunk().getLevel())) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    public static ServerSubLevel getShipForChunk(int chunkX, int chunkZ) {
        long key = ChunkPos.asLong(chunkX, chunkZ);
        ServerSubLevel cached = SHIPS_BY_CHUNK.get(key);
        if (cached != null && !cached.isRemoved()) return cached;

        long plotKey = ChunkPos.asLong(chunkX >> 7, chunkZ >> 7);
        ServerSubLevel ship = SHIPS_BY_PLOT.get(plotKey);
        if (ship != null && !ship.isRemoved()) {
            SHIPS_BY_CHUNK.put(key, ship);
            return ship;
        }
        return null;
    }

    @Nullable
    public static ServerSubLevel getSubLevelForPlot(MinecraftServer server, BlockPos pos) {
        if (server == null || pos == null) return null;
        int cx = pos.getX() >> 4;
        int cz = pos.getZ() >> 4;
        ServerSubLevel fast = getShipForChunk(cx, cz);
        if (fast != null && !fast.isRemoved()) return fast;

        ServerSubLevelContainer container = getShipyardContainer(server);
        if (container != null) {
            LevelPlot plot = container.getPlot(cx, cz);
            if (plot != null && plot.getSubLevel() instanceof ServerSubLevel ssl && !ssl.isRemoved()) {
                registerShip(ssl);
                return ssl;
            }
        }

        for (ServerLevel sl : server.getAllLevels()) {
            ServerSubLevelContainer levelContainer = ServerSubLevelContainer.getContainer(sl);
            if (levelContainer != null && levelContainer != container) {
                LevelPlot plot = levelContainer.getPlot(cx, cz);
                if (plot != null && plot.getSubLevel() instanceof ServerSubLevel ssl && !ssl.isRemoved()) {
                    if (hasShipyardChunk(plot)) {
                        registerShip(ssl);
                    }
                    return ssl;
                }
            }
        }

        for (ServerSubLevel ssl : REGISTERED_SHIPS.values()) {
            if (ssl != null && !ssl.isRemoved() && ssl.getPlot() != null) {
                if (ssl.getPlot().contains(new ChunkPos(cx, cz))) {
                    return ssl;
                }
            }
        }

        return null;
    }

    public static void registerShip(ServerSubLevel subLevel) {
        if (subLevel == null) return;
        UUID id = subLevel.getUniqueId();
        REGISTERED_SHIPS.put(id, subLevel);
        LongSet chunkSet = CHUNKS_BY_SHIP.computeIfAbsent(id, k -> LongSets.synchronize(new LongOpenHashSet()));
        ServerLevelPlot plot = subLevel.getPlot();
        if (plot != null) {
            ShipPoseUtil.ensureRotationPoint(subLevel);
            if (plot.plotPos != null) {
                long plotKey = ChunkPos.asLong(plot.plotPos.x, plot.plotPos.z);
                SHIPS_BY_PLOT.put(plotKey, subLevel);
                long plotChunkPos = ChunkPos.asLong(plot.plotPos.x << 7, plot.plotPos.z << 7);
                chunkSet.add(plotChunkPos);
                SHIPS_BY_CHUNK.put(plotChunkPos, subLevel);
            }
            for (PlotChunkHolder holder : plot.getLoadedChunks()) {
                if (holder.getChunk() != null) {
                    long cpos = holder.getChunk().getPos().toLong();
                    chunkSet.add(cpos);
                    SHIPS_BY_CHUNK.put(cpos, subLevel);
                }
            }
            BoundingBox3ic bounds = plot.getBoundingBox();
            if (bounds != null && bounds != BoundingBox3i.EMPTY) {
                int minChunkX = bounds.minX() >> 4;
                int maxChunkX = bounds.maxX() >> 4;
                int minChunkZ = bounds.minZ() >> 4;
                int maxChunkZ = bounds.maxZ() >> 4;
                for (int cx = minChunkX; cx <= maxChunkX; cx++) {
                    for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
                        long cpos = ChunkPos.asLong(cx, cz);
                        chunkSet.add(cpos);
                        SHIPS_BY_CHUNK.put(cpos, subLevel);
                    }
                }
            }
        }
        if (subLevel.getLevel() instanceof ServerLevel sl && SpaceUtil.isSpaceLevel(sl)) {
            SpaceSubLevelTickets.ensurePersistent(sl, subLevel);
            SpaceShipSavedData.get(sl).recordShip(subLevel);
        }
    }

    public static void unregisterShip(ServerSubLevel subLevel) {
        if (subLevel == null) return;
        UUID id = subLevel.getUniqueId();
        REGISTERED_SHIPS.remove(id);
        ServerLevelPlot plot = subLevel.getPlot();
        if (plot != null && plot.plotPos != null) {
            SHIPS_BY_PLOT.remove(ChunkPos.asLong(plot.plotPos.x, plot.plotPos.z));
        }
        synchronized (SHIPS_BY_PLOT) {
            SHIPS_BY_PLOT.values().removeIf(s -> s == null || s == subLevel || id.equals(s.getUniqueId()));
        }
        LongSet chunks = CHUNKS_BY_SHIP.remove(id);
        if (chunks != null) {
            ServerLevel shipyard = subLevel.getLevel() instanceof ServerLevel sl ? getShipyardLevel(sl.getServer()) : null;
            for (long cpos : chunks) {
                SHIPS_BY_CHUNK.remove(cpos);
                if (shipyard != null) {
                    shipyard.setChunkForced(ChunkPos.getX(cpos), ChunkPos.getZ(cpos), false);
                }
            }
        }
        synchronized (SHIPS_BY_CHUNK) {
            SHIPS_BY_CHUNK.values().removeIf(s -> s == null || s == subLevel || id.equals(s.getUniqueId()));
        }
        PlanetApproach.forget(id);
        ShipMobDragHandler.forgetShip(id);
        if (subLevel.getLevel() instanceof ServerLevel sl && SpaceUtil.isSpaceLevel(sl)) {
            SpaceSubLevelTickets.clearPersistent(sl, subLevel);
            SpaceShipSavedData.get(sl).removeShip(id);
        }
    }

    public static Collection<ServerSubLevel> getRegisteredShips() {
        return Collections.unmodifiableCollection(REGISTERED_SHIPS.values());
    }

    @Nullable
    public static ServerSubLevel getShip(UUID id) {
        if (id == null) return null;
        ServerSubLevel ship = REGISTERED_SHIPS.get(id);
        if (ship != null && !ship.isRemoved()) return ship;
        return null;
    }

    private static volatile boolean isSyncing = false;

    public static void syncAllShips(MinecraftServer server) {
        if (server == null || isSyncing) return;
        isSyncing = true;
        try {
            for (ServerLevel level : server.getAllLevels()) {
                ServerSubLevelContainer container = ServerSubLevelContainer.getContainer(level);
                if (container == null) continue;
                for (ServerSubLevel ssl : container.getAllSubLevels()) {
                    if (ssl != null && !ssl.isRemoved() && hasShipyardChunk(ssl.getPlot())) {
                        if (!REGISTERED_SHIPS.containsKey(ssl.getUniqueId())) {
                            registerShip(ssl);
                            ensureShipChunksLoaded(server, ssl);
                        }
                        PlotLightingHelper.registerHoldersInChunkMap(level, ssl.getPlot());
                    }
                }
            }
        } finally {
            isSyncing = false;
        }
    }

    // дергать только один раз на старте, иначе севший на планету корабль с тем же UUID утянет в космос
    public static void restoreSpaceShips(MinecraftServer server) {
        if (server == null) return;
        ServerLevel spaceLevel = server.getLevel(SpaceUtil.SPACE);
        if (spaceLevel != null) {
            SpaceShipSavedData.get(spaceLevel).restoreSpaceShips(server, spaceLevel);
        }
    }

    public static void ensureShipChunksLoaded(MinecraftServer server, ServerSubLevel subLevel) {
        if (server == null || subLevel == null) return;
        ServerLevel shipyard = getShipyardLevel(server);
        if (shipyard == null) return;

        ServerLevelPlot plot = subLevel.getPlot();
        if (plot != null && plot.getCenterChunk() != null) {
            shipyard.setChunkForced(plot.getCenterChunk().x, plot.getCenterChunk().z, true);
        }

        LongSet chunks = CHUNKS_BY_SHIP.get(subLevel.getUniqueId());
        if (chunks != null && !chunks.isEmpty()) {
            synchronized (chunks) {
                for (long cpos : chunks) {
                    shipyard.setChunkForced(ChunkPos.getX(cpos), ChunkPos.getZ(cpos), true);
                }
            }
        } else if (plot != null) {
            for (PlotChunkHolder holder : plot.getLoadedChunks()) {
                if (holder.getChunk() != null) {
                    ChunkPos pos = holder.getChunk().getPos();
                    shipyard.setChunkForced(pos.x, pos.z, true);
                }
            }
        }
    }

    public static void tick(MinecraftServer server) {
        if (server == null || server.isStopped() || !server.isRunning()) return;

        ShipyardLifecycleHelper.flushDeferredRemovals();

        List<ServerSubLevel> toRemove = null;
        for (ServerSubLevel ship : REGISTERED_SHIPS.values()) {
            if (ship == null || ship.isRemoved()) {
                if (toRemove == null) {
                    toRemove = new ArrayList<>();
                }
                if (ship != null) {
                    toRemove.add(ship);
                }
            }
        }
        if (toRemove != null) {
            for (ServerSubLevel ship : toRemove) {
                unregisterShip(ship);
            }
        }
        REGISTERED_SHIPS.values().removeIf(Objects::isNull);

        if (server.getTickCount() % 40 == 0) {
            syncAllShips(server);
        }

        // не даем верфи засыпать пока есть корабли, даже если все игроки в других измерниях
        if (!REGISTERED_SHIPS.isEmpty()) {
            ServerLevel shipyard = getShipyardLevel(server);
            if (shipyard != null) {
                shipyard.resetEmptyTime();
            }
        }

        if (server.getTickCount() % 100 == 0) {
            ServerLevel spaceLevel = server.getLevel(SpaceUtil.SPACE);
            if (spaceLevel != null) {
                SpaceShipSavedData data = SpaceShipSavedData.get(spaceLevel);
                for (ServerSubLevel ssl : REGISTERED_SHIPS.values()) {
                    if (ssl != null && !ssl.isRemoved() && ssl.getLevel() == spaceLevel) {
                        data.recordShip(ssl);
                    }
                }
            }
        }
    }

    @Nullable
    public static ServerSubLevel resolveSubLevel(@Nullable MinecraftServer server, @Nullable BlockPos pos) {
        if (server == null || pos == null) return null;
        return getSubLevelForPlot(server, pos);
    }

    @Nullable
    public static ServerSubLevel resolveSubLevel(@Nullable Level level, @Nullable BlockPos pos) {
        return level != null ? resolveSubLevel(level.getServer(), pos) : null;
    }

    @Nullable
    public static SubLevel resolveAnySubLevel(@Nullable Level level, @Nullable BlockPos pos) {
        if (level == null || pos == null) return null;
        if (!level.isClientSide() && level.getServer() != null) {
            ServerSubLevel sub = getSubLevelForPlot(level.getServer(), pos);
            if (sub != null) return sub;
        }
        return Sable.HELPER.getContaining(level, (Vec3i) pos);
    }

    public static void cleanUp() {
        REGISTERED_SHIPS.clear();
        SHIPS_BY_CHUNK.clear();
        SHIPS_BY_PLOT.clear();
        CHUNKS_BY_SHIP.clear();
        isSyncing = false;
    }
}
