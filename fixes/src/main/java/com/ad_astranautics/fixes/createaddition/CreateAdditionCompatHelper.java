package com.ad_astranautics.fixes.createaddition;

import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

public final class CreateAdditionCompatHelper {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final double MAX_SANE_RENDER_EXTENT = 4096.0;
    private static final double CROSS_DIM_RENDER_INFLATE = 64.0;

    private static final ThreadLocal<Boolean> IN_FIND_LOADED_NODE = ThreadLocal.withInitial(() -> false);
    private static final ThreadLocal<Boolean> IN_LOOKUP_WIRE_NODE = ThreadLocal.withInitial(() -> false);
    private static final ThreadLocal<Boolean> IN_WIRE_GRAPH_FORWARD = ThreadLocal.withInitial(() -> false);

    private static final Map<Object, ServerLevel> NODE_WIRE_OWNER = Collections.synchronizedMap(new WeakHashMap<>());

    private static volatile boolean initialized = false;
    private static volatile boolean available = false;

    private static Class<?> iWireNodeClass;
    private static Class<?> iObserveClass;
    private static MethodHandle findLoadedNodeHandle;
    private static MethodHandle nodeLoadedHandle;
    private static MethodHandle nodeChangedHandle;
    private static MethodHandle nodeUnloadedHandle;
    private static MethodHandle nodeRemovedHandle;
    private static MethodHandle chunkLoadedHandle;
    private static MethodHandle getNetworkHandle;
    private static MethodHandle getBridgeThroughputHandle;
    private static MethodHandle getBridgeDemandHandle;
    private static MethodHandle wireNodeGetPosHandle;
    private static MethodHandle wireNodeGetCountHandle;
    private static MethodHandle wireNodeGetLocalHandle;
    private static MethodHandle wireNodeRemoveHandle;
    private static MethodHandle localNodeGetPosHandle;
    private static MethodHandle observePosHandle;
    private static MethodHandle onObservedHandle;
    private static MethodHandle localNodeDistSqHandle;
    private static MethodHandle localDownHandle;
    private static MethodHandle transformRelativeToHandle;
    private static MethodHandle nodeWireOffsetRelativeToHandle;

    private CreateAdditionCompatHelper() {}

    public static Level resolveParentLevel(Level level, BlockPos posA, BlockPos posB) {
        if (!(level instanceof ServerLevel sl) || !ShipyardManager.isShipyardLevel(sl)) {
            return level;
        }
        MinecraftServer server = sl.getServer();
        Level resolved = findOwnerLevel(server, posA);
        if (resolved != null) return resolved;
        resolved = findOwnerLevel(server, posB);
        return resolved != null ? resolved : level;
    }

    private static Level findOwnerLevel(MinecraftServer server, BlockPos pos) {
        if (pos == null || !ShipyardManager.isShipyardPlot(pos)) return null;
        ServerSubLevel sub = ShipyardManager.getSubLevelForPlot(server, pos);
        if (sub != null && sub.getLevel() != null && !ShipyardManager.isShipyardLevel(sub.getLevel())) {
            return sub.getLevel();
        }
        return null;
    }

    public static ServerLevel resolveWireOwnerLevel(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel sl) || pos == null) return null;
        if (!ShipyardManager.isShipyardLevel(sl) || !ShipyardManager.isShipyardPlot(pos)) return null;
        ServerSubLevel ship = ShipyardManager.getSubLevelForPlot(sl.getServer(), pos);
        if (ship != null && !ship.isRemoved() && ship.getLevel() instanceof ServerLevel owner && !ShipyardManager.isShipyardLevel(owner)) {
            return owner;
        }
        return null;
    }

    public static BlockPos getWireNodePos(Object node) {
        if (node == null) return null;
        if (node instanceof BlockEntity be) return be.getBlockPos();
        ensureInitialized();
        if (!available || !iWireNodeClass.isInstance(node)) return null;
        try {
            return (BlockPos) wireNodeGetPosHandle.invoke(node);
        } catch (Throwable t) {
            return null;
        }
    }

    @FunctionalInterface
    private interface HandleCall<T> {
        T call() throws Throwable;
    }

    private static <T> T invokeRequired(String opName, HandleCall<T> call) {
        ensureInitialized();
        if (!available) throw new IllegalStateException("CreateAdditionCompatHelper is not available");
        try {
            return call.call();
        } catch (Throwable t) {
            throw new IllegalStateException("Failed invoking " + opName, t);
        }
    }

    public static boolean forwardNodeLoaded(Level level, Object node) {
        return forwardNodeEvent(level, node, nodeLoadedHandle, "nodeLoaded", false);
    }

    public static boolean forwardNodeChanged(Level level, Object node) {
        return forwardNodeEvent(level, node, nodeChangedHandle, "nodeChanged", false);
    }

    public static boolean forwardNodeRemoved(Level level, Object node) {
        return forwardNodeEvent(level, node, nodeRemovedHandle, "nodeRemoved", true);
    }

    public static boolean forwardNodeUnloaded(Level level, Object node) {
        return forwardNodeEvent(level, node, nodeUnloadedHandle, "nodeUnloaded", true);
    }

    private static boolean forwardNodeEvent(
            Level level,
            Object node,
            MethodHandle handle,
            String eventName,
            boolean removeEntry
    ) {
        if (Boolean.TRUE.equals(IN_WIRE_GRAPH_FORWARD.get())) return false;
        ServerLevel owner = resolveWireOwnerLevel(level, getWireNodePos(node));
        if (owner == null && removeEntry) {
            owner = NODE_WIRE_OWNER.get(node);
        }
        if (owner == null || (removeEntry && owner == level)) return false;
        ensureInitialized();
        if (!available) return false;

        IN_WIRE_GRAPH_FORWARD.set(true);
        try {
            if (removeEntry) {
                NODE_WIRE_OWNER.remove(node);
            } else {
                NODE_WIRE_OWNER.put(node, owner);
            }
            handle.invoke((Level) owner, node);
            return true;
        } catch (Throwable t) {
            LOGGER.warn("[AdAstranautics] Failed forwarding WireGraph.{} to owner level.", eventName, t);
            return false;
        } finally {
            IN_WIRE_GRAPH_FORWARD.set(false);
        }
    }

    public static boolean forwardChunkLoaded(ServerLevel level, LevelChunk chunk) {
        if (Boolean.TRUE.equals(IN_WIRE_GRAPH_FORWARD.get()) || level == null || chunk == null) return false;
        if (!ShipyardManager.isShipyardLevel(level)) return false;
        ServerSubLevel ship = ShipyardManager.resolveSubLevel(level.getServer(), chunk.getPos().getWorldPosition());
        if (ship == null || ship.isRemoved() || !(ship.getLevel() instanceof ServerLevel owner) || ShipyardManager.isShipyardLevel(owner)) {
            return false;
        }
        ensureInitialized();
        if (!available) return false;

        IN_WIRE_GRAPH_FORWARD.set(true);
        try {
            for (BlockEntity be : chunk.getBlockEntities().values()) {
                if (iWireNodeClass.isInstance(be) && !be.isRemoved()) {
                    NODE_WIRE_OWNER.put(be, owner);
                }
            }
            chunkLoadedHandle.invoke(owner, chunk);
            return true;
        } catch (Throwable t) {
            LOGGER.warn("[AdAstranautics] Failed forwarding WireGraph.chunkLoaded to owner level.", t);
            return false;
        } finally {
            IN_WIRE_GRAPH_FORWARD.set(false);
        }
    }

    public static Object resolveCrossDimNetwork(Level level, Object node, int port, boolean[] handled) {
        handled[0] = false;
        if (Boolean.TRUE.equals(IN_WIRE_GRAPH_FORWARD.get()) || node == null) return null;
        ServerLevel owner = resolveWireOwnerLevel(level, getWireNodePos(node));
        if (owner == null) return null;
        ensureInitialized();
        if (!available) return null;

        handled[0] = true;
        IN_WIRE_GRAPH_FORWARD.set(true);
        try {
            ServerLevel prevOwner = NODE_WIRE_OWNER.get(node);
            if (prevOwner != owner) {
                if (prevOwner != null && prevOwner != level) {
                    nodeUnloadedHandle.invoke((Level) prevOwner, node);
                }
                NODE_WIRE_OWNER.put(node, owner);
                nodeLoadedHandle.invoke((Level) owner, node);
            }
            return getNetworkHandle.invoke((Level) owner, node, port);
        } catch (Throwable t) {
            LOGGER.warn("[AdAstranautics] Failed resolving WireGraph.getNetwork on owner level.", t);
            return null;
        } finally {
            IN_WIRE_GRAPH_FORWARD.set(false);
        }
    }

    public static Integer resolveBridgeStat(Level level, BlockPos pos, boolean demand) {
        if (Boolean.TRUE.equals(IN_WIRE_GRAPH_FORWARD.get())) return null;
        ServerLevel owner = resolveWireOwnerLevel(level, pos);
        if (owner == null) return null;
        ensureInitialized();
        if (!available) return null;

        IN_WIRE_GRAPH_FORWARD.set(true);
        try {
            return demand
                    ? (int) getBridgeDemandHandle.invoke((Level) owner, pos)
                    : (int) getBridgeThroughputHandle.invoke((Level) owner, pos);
        } catch (Throwable t) {
            return null;
        } finally {
            IN_WIRE_GRAPH_FORWARD.set(false);
        }
    }

    public static Boolean isPlotNodeLoadedInShipyard(ServerLevel level, long posLong, Long2ObjectMap<?> loadedNodes) {
        if (level == null || ShipyardManager.isShipyardLevel(level)) return null;
        BlockPos pos = BlockPos.of(posLong);
        if (!ShipyardManager.isShipyardPlot(pos)) return null;
        ServerSubLevel ship = ShipyardManager.getSubLevelForPlot(level.getServer(), pos);
        if (ship != null && ship.getLevel() != level) return Boolean.FALSE;
        if (loadedNodes != null && loadedNodes.containsKey(posLong)) return Boolean.TRUE;
        ServerLevel shipyard = ShipyardManager.getShipyardLevel(level.getServer());
        if (shipyard == null) return Boolean.FALSE;
        return shipyard.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
    }

    public static Object findPlotLoadedNodeInShipyard(ServerLevel level, long posLong, Long2ObjectMap<?> loadedNodes) {
        if (level == null || ShipyardManager.isShipyardLevel(level)) return null;
        BlockPos pos = BlockPos.of(posLong);
        if (!ShipyardManager.isShipyardPlot(pos)) return null;
        ServerSubLevel ship = ShipyardManager.getSubLevelForPlot(level.getServer(), pos);
        if (ship != null && ship.getLevel() != level) return null;
        if (loadedNodes != null) {
            Object cached = loadedNodes.get(posLong);
            if (cached instanceof BlockEntity be && !be.isRemoved()) {
                return cached;
            }
        }
        ServerLevel shipyard = ShipyardManager.getShipyardLevel(level.getServer());
        if (shipyard == null) return null;
        ensureInitialized();
        if (!available) return null;
        return getWireNodeFromLoadedChunk(shipyard, pos);
    }

    public static boolean tryHandleCrossDimObserve(Object payload, ServerPlayer player) {
        if (payload == null || player == null || player.getServer() == null) return false;
        ensureInitialized();
        if (!available || observePosHandle == null || iObserveClass == null) return false;
        try {
            BlockPos pos = (BlockPos) observePosHandle.invoke(payload);
            if (pos == null || !ShipyardManager.isShipyardPlot(pos)) return false;

            BlockEntity direct = player.level().getBlockEntity(pos);
            if (direct != null) return false;

            ServerLevel shipyard = ShipyardManager.getShipyardLevel(player.getServer());
            if (shipyard == null || !shipyard.isLoaded(pos)) return false;

            ServerSubLevel ship = ShipyardManager.getSubLevelForPlot(player.getServer(), pos);
            if (ship == null || ship.isRemoved() || ship.getLevel() != player.serverLevel()) {
                return false;
            }
            Vec3 worldPos = ship.logicalPose().transformPosition(Vec3.atCenterOf(pos));
            if (player.getEyePosition().distanceToSqr(worldPos) > 144.0) {
                return false;
            }

            BlockEntity be = shipyard.getBlockEntity(pos);
            if (iObserveClass.isInstance(be) && !be.isRemoved()) {
                onObservedHandle.invoke(be, player, payload);
                Packet<?> updatePacket = be.getUpdatePacket();
                if (updatePacket != null) {
                    player.connection.send(updatePacket);
                }
                return true;
            }
        } catch (Throwable t) {
            LOGGER.debug("[AdAstranautics] Cross-dimension observe lookup failed: {}", t.toString());
        }
        return false;
    }

    public static void migrateShipWireGraph(ServerSubLevel subLevel, ServerLevel destLevel) {
        if (subLevel == null || subLevel.isRemoved() || destLevel == null || ShipyardManager.isShipyardLevel(destLevel)) {
            return;
        }
        ensureInitialized();
        if (!available) return;
        ServerLevelPlot plot = subLevel.getPlot();
        if (plot == null) return;

        for (PlotChunkHolder holder : plot.getLoadedChunks()) {
            LevelChunk chunk = holder.getChunk();
            if (chunk == null) continue;
            for (BlockEntity be : chunk.getBlockEntities().values()) {
                if (!iWireNodeClass.isInstance(be) || be.isRemoved()) continue;

                try {
                    int count = (int) wireNodeGetCountHandle.invoke(be);
                    for (int slot = 0; slot < count; slot++) {
                        Object localNode = wireNodeGetLocalHandle.invoke(be, slot);
                        if (localNode == null) continue;
                        BlockPos otherPos = (BlockPos) localNodeGetPosHandle.invoke(localNode);
                        if (otherPos != null && !ShipyardManager.isShipyardPlot(otherPos)) {
                            wireNodeRemoveHandle.invoke(be, slot, true);
                        }
                    }
                } catch (Throwable t) {
                    LOGGER.warn("[AdAstranautics] Failed cleaning cross-dim wires during teleport.", t);
                }

                ServerLevel prevOwner = NODE_WIRE_OWNER.get(be);
                IN_WIRE_GRAPH_FORWARD.set(true);
                try {
                    if (prevOwner != null && prevOwner != destLevel) {
                        nodeRemovedHandle.invoke((Level) prevOwner, be);
                    }
                    NODE_WIRE_OWNER.put(be, destLevel);
                    nodeLoadedHandle.invoke((Level) destLevel, be);
                } catch (Throwable t) {
                    LOGGER.warn("[AdAstranautics] Failed migrating wire node {} to {}.", be.getBlockPos(), destLevel.dimension().location(), t);
                } finally {
                    IN_WIRE_GRAPH_FORWARD.set(false);
                }
            }
        }
    }

    public static Boolean isPlotInShipyardSubLevel(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel sl) || !ShipyardManager.isShipyardLevel(sl)) {
            return null;
        }
        if (pos == null) return Boolean.FALSE;
        return ShipyardManager.getSubLevelForPlot(sl.getServer(), pos) != null;
    }

    public static Object findCrossDimensionLoadedNode(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null || Boolean.TRUE.equals(IN_FIND_LOADED_NODE.get())) {
            return null;
        }
        ensureInitialized();
        if (!available) return null;

        boolean isShipyard = ShipyardManager.isShipyardLevel(level);
        boolean isPlot = ShipyardManager.isShipyardPlot(pos);
        if (isShipyard == isPlot) {
            return null;
        }

        IN_FIND_LOADED_NODE.set(true);
        try {
            if (!isShipyard) {
                ServerSubLevel ship = ShipyardManager.getSubLevelForPlot(level.getServer(), pos);
                if (ship != null && ship.getLevel() != level) return null;
                ServerLevel shipyard = ShipyardManager.getShipyardLevel(level.getServer());
                return shipyard != null ? findLoadedNodeHandle.invoke(shipyard, pos) : null;
            }
            for (ServerLevel other : level.getServer().getAllLevels()) {
                if (other == null || ShipyardManager.isShipyardLevel(other)) continue;
                Object node = findLoadedNodeHandle.invoke(other, pos);
                if (node != null) {
                    return node;
                }
            }
            return null;
        } catch (Throwable t) {
            LOGGER.warn("[AdAstranautics] Cross-dimension WireGraph node lookup failed.", t);
            return null;
        } finally {
            IN_FIND_LOADED_NODE.set(false);
        }
    }

    public static Object lookupCrossDimWireNode(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel sl) || pos == null || Boolean.TRUE.equals(IN_LOOKUP_WIRE_NODE.get())) {
            return null;
        }
        ensureInitialized();
        if (!available) return null;

        boolean isShipyard = ShipyardManager.isShipyardLevel(sl);
        boolean isPlot = ShipyardManager.isShipyardPlot(pos);
        if (!isShipyard && !isPlot) {
            return null;
        }

        IN_LOOKUP_WIRE_NODE.set(true);
        try {
            if (isPlot) {
                if (!isShipyard) {
                    ServerSubLevel ship = ShipyardManager.getSubLevelForPlot(sl.getServer(), pos);
                    if (ship != null && ship.getLevel() != sl) return null;
                }
                ServerLevel shipyard = isShipyard ? sl : ShipyardManager.getShipyardLevel(sl.getServer());
                if (shipyard == null) return null;
                Object node = findLoadedNodeHandle.invoke(shipyard, pos);
                return node != null ? node : getWireNodeFromLoadedChunk(shipyard, pos);
            }

            for (ServerLevel other : sl.getServer().getAllLevels()) {
                if (other == null || ShipyardManager.isShipyardLevel(other)) continue;
                Object node = getWireNodeFromLoadedChunk(other, pos);
                if (node != null) {
                    return node;
                }
            }
            return null;
        } catch (Throwable t) {
            LOGGER.warn("[AdAstranautics] Cross-dimension lookupWireNode failed.", t);
            return null;
        } finally {
            IN_LOOKUP_WIRE_NODE.set(false);
        }
    }

    public static Object getLoadedCrossDimWireNode(Level level, BlockPos pos, Map<?, ?> cachedNodes) {
        if (!(level instanceof ServerLevel sl) || pos == null) return null;
        ensureInitialized();
        if (!available) return null;

        if (cachedNodes != null) {
            Object cached = cachedNodes.get(pos);
            if (cached != null && iWireNodeClass.isInstance(cached)) {
                return cached;
            }
        }

        boolean isShipyard = ShipyardManager.isShipyardLevel(sl);
        boolean isPlot = ShipyardManager.isShipyardPlot(pos);
        if (isShipyard == isPlot) return null;

        if (isPlot) {
            ServerSubLevel ship = ShipyardManager.getSubLevelForPlot(sl.getServer(), pos);
            if (ship != null && ship.getLevel() != sl) return null;
            ServerLevel shipyard = ShipyardManager.getShipyardLevel(sl.getServer());
            return shipyard != null ? getWireNodeFromLoadedChunk(shipyard, pos) : null;
        }
        for (ServerLevel other : sl.getServer().getAllLevels()) {
            if (other == null || ShipyardManager.isShipyardLevel(other)) continue;
            Object node = getWireNodeFromLoadedChunk(other, pos);
            if (node != null) return node;
        }
        return null;
    }

    private static Object getWireNodeFromLoadedChunk(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos)) return null;
        LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return null;
        BlockEntity be = chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.CHECK);
        if (be != null && !be.isRemoved() && iWireNodeClass.isInstance(be)) {
            return be;
        }
        return null;
    }

    public static boolean shouldSkipVerifierChunkRead(ServerLevel level, long posLong) {
        if (level == null) return false;
        BlockPos pos = BlockPos.of(posLong);
        return ShipyardManager.isShipyardLevel(level) != ShipyardManager.isShipyardPlot(pos);
    }

    public static AABB clampWireRenderBoundingBox(BlockEntity be, AABB original) {
        if (be == null || original == null) return original;
        if (Math.max(original.getXsize(), original.getZsize()) <= MAX_SANE_RENDER_EXTENT) {
            return original;
        }
        return new AABB(be.getBlockPos()).inflate(CROSS_DIM_RENDER_INFLATE);
    }

    public static double invokeLocalNodeDistSq(Level level, BlockPos posA, Vec3 offA, BlockPos posB, Vec3 offB) {
        return invokeRequired("SableUtil.localNodeDistSq", () -> (double) localNodeDistSqHandle.invoke(level, posA, offA, posB, offB));
    }

    public static Vec3 invokeLocalDown(Level level, BlockPos pos, float partialTick) {
        return invokeRequired("SableUtil.localDown", () -> (Vec3) localDownHandle.invoke(level, pos, partialTick));
    }

    public static Vec3 invokeTransformRelativeTo(Level level, BlockPos pos, Vec3 vec, float partialTick) {
        return invokeRequired("SableUtil.transformRelativeTo", () -> (Vec3) transformRelativeToHandle.invoke(level, pos, vec, partialTick));
    }

    public static Vec3 invokeNodeWireOffsetRelativeTo(Level level, BlockPos originPos, BlockPos targetPos, Vec3 offset, float partialTick) {
        return invokeRequired("SableUtil.nodeWireOffsetRelativeTo", () -> (Vec3) nodeWireOffsetRelativeToHandle.invoke(level, originPos, targetPos, offset, partialTick));
    }

    private static void ensureInitialized() {
        if (initialized) return;
        synchronized (CreateAdditionCompatHelper.class) {
            if (initialized) return;
            try {
                iWireNodeClass = Class.forName("com.mrh0.createaddition.energy.IWireNode");
                iObserveClass = Class.forName("com.mrh0.createaddition.network.IObserveBlockEntity");
                Class<?> wireGraphClass = Class.forName("com.mrh0.createaddition.energy.network.WireGraph");
                Class<?> energyNetClass = Class.forName("com.mrh0.createaddition.energy.network.EnergyNetwork");
                Class<?> localNodeClass = Class.forName("com.mrh0.createaddition.energy.LocalNode");
                Class<?> observePayloadClass = Class.forName("com.mrh0.createaddition.network.ObservePacketPayload");
                Class<?> sableUtilClass = Class.forName("com.mrh0.createaddition.compat.sable.SableUtil");

                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                findLoadedNodeHandle = lookup.findStatic(
                        wireGraphClass,
                        "findLoadedNode",
                        MethodType.methodType(iWireNodeClass, ServerLevel.class, BlockPos.class)
                );
                nodeLoadedHandle = lookup.findStatic(
                        wireGraphClass,
                        "nodeLoaded",
                        MethodType.methodType(void.class, Level.class, iWireNodeClass)
                );
                nodeChangedHandle = lookup.findStatic(
                        wireGraphClass,
                        "nodeChanged",
                        MethodType.methodType(void.class, Level.class, iWireNodeClass)
                );
                nodeUnloadedHandle = lookup.findStatic(
                        wireGraphClass,
                        "nodeUnloaded",
                        MethodType.methodType(void.class, Level.class, iWireNodeClass)
                );
                nodeRemovedHandle = lookup.findStatic(
                        wireGraphClass,
                        "nodeRemoved",
                        MethodType.methodType(void.class, Level.class, iWireNodeClass)
                );
                chunkLoadedHandle = lookup.findStatic(
                        wireGraphClass,
                        "chunkLoaded",
                        MethodType.methodType(void.class, ServerLevel.class, LevelChunk.class)
                );
                getNetworkHandle = lookup.findStatic(
                        wireGraphClass,
                        "getNetwork",
                        MethodType.methodType(energyNetClass, Level.class, iWireNodeClass, int.class)
                );
                getBridgeThroughputHandle = lookup.findStatic(
                        wireGraphClass,
                        "getBridgeThroughput",
                        MethodType.methodType(int.class, Level.class, BlockPos.class)
                );
                getBridgeDemandHandle = lookup.findStatic(
                        wireGraphClass,
                        "getBridgeDemand",
                        MethodType.methodType(int.class, Level.class, BlockPos.class)
                );
                wireNodeGetPosHandle = lookup.findVirtual(
                        iWireNodeClass,
                        "getPos",
                        MethodType.methodType(BlockPos.class)
                );
                wireNodeGetCountHandle = lookup.findVirtual(
                        iWireNodeClass,
                        "getNodeCount",
                        MethodType.methodType(int.class)
                );
                wireNodeGetLocalHandle = lookup.findVirtual(
                        iWireNodeClass,
                        "getLocalNode",
                        MethodType.methodType(localNodeClass, int.class)
                );
                wireNodeRemoveHandle = lookup.findVirtual(
                        iWireNodeClass,
                        "removeNode",
                        MethodType.methodType(void.class, int.class, boolean.class)
                );
                localNodeGetPosHandle = lookup.findVirtual(
                        localNodeClass,
                        "getPos",
                        MethodType.methodType(BlockPos.class)
                );
                observePosHandle = lookup.findVirtual(
                        observePayloadClass,
                        "pos",
                        MethodType.methodType(BlockPos.class)
                );
                onObservedHandle = lookup.findVirtual(
                        iObserveClass,
                        "onObserved",
                        MethodType.methodType(void.class, ServerPlayer.class, observePayloadClass)
                );
                localNodeDistSqHandle = lookup.findStatic(
                        sableUtilClass,
                        "localNodeDistSq",
                        MethodType.methodType(double.class, Level.class, BlockPos.class, Vec3.class, BlockPos.class, Vec3.class)
                );
                localDownHandle = lookup.findStatic(
                        sableUtilClass,
                        "localDown",
                        MethodType.methodType(Vec3.class, Level.class, BlockPos.class, float.class)
                );
                transformRelativeToHandle = lookup.findStatic(
                        sableUtilClass,
                        "transformRelativeTo",
                        MethodType.methodType(Vec3.class, Level.class, BlockPos.class, Vec3.class, float.class)
                );
                nodeWireOffsetRelativeToHandle = lookup.findStatic(
                        sableUtilClass,
                        "nodeWireOffsetRelativeTo",
                        MethodType.methodType(Vec3.class, Level.class, BlockPos.class, BlockPos.class, Vec3.class, float.class)
                );
                available = true;
            } catch (ReflectiveOperationException | LinkageError e) {
                LOGGER.debug("[AdAstranautics] CreateAddition helper inactive: {}", e.toString());
                available = false;
            } finally {
                initialized = true;
            }
        }
    }

    @EventBusSubscriber(modid = "ad_astranautics")
    public static final class ServerCleanup {
        @SubscribeEvent
        public static void onServerStopped(ServerStoppedEvent event) {
            NODE_WIRE_OWNER.clear();
        }
    }
}
