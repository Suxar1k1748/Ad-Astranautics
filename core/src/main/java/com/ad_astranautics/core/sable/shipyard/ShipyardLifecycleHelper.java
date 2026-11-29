package com.ad_astranautics.core.sable.shipyard;

import com.ad_astranautics.core.mixin.sable.ServerSubLevelAccessor;
import com.ad_astranautics.core.mixin.sable.SubLevelTrackingSystemAccessor;
import com.ad_astranautics.core.sable.bridge.SubLevelContainerBridge;
import com.ad_astranautics.core.sable.bridge.SubLevelExtension;
import com.ad_astranautics.core.util.SafeLog;
import dev.ryanhcode.sable.SableConfig;
import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.network.packets.tcp.ClientboundFinalizeSubLevelPacket;
import dev.ryanhcode.sable.network.packets.tcp.ClientboundStartTrackingSubLevelPacket;
import dev.ryanhcode.sable.network.packets.tcp.ClientboundStopTrackingSubLevelPacket;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot;
import dev.ryanhcode.sable.sublevel.plot.SubLevelPlayerChunkSender;
import dev.ryanhcode.sable.sublevel.system.SubLevelTrackingSystem;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.joml.Vector2i;
import org.joml.Vector3dc;

import java.util.Collection;
import java.util.UUID;
import com.ad_astranautics.core.util.SpaceUtil;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class ShipyardLifecycleHelper {

    private static final Set<UUID> REMOVED_SUBLEVELS = ConcurrentHashMap.newKeySet();
    private static final Set<UUID> DISASSEMBLING_SUBLEVELS = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, DeferredRemoval> DEFERRED_REMOVALS = new ConcurrentHashMap<>();

    private record DeferredRemoval(ServerSubLevel subLevel, Level gameplayLevel) {}

    public static void deferSubLevelRemoval(ServerSubLevel subLevel, Level gameplayLevel) {
        if (subLevel == null || gameplayLevel == null || REMOVED_SUBLEVELS.contains(subLevel.getUniqueId())) {
            return;
        }
        DEFERRED_REMOVALS.putIfAbsent(subLevel.getUniqueId(), new DeferredRemoval(subLevel, gameplayLevel));
    }

    public static void flushDeferredRemovals() {
        while (!DEFERRED_REMOVALS.isEmpty()) {
            for (UUID id : List.copyOf(DEFERRED_REMOVALS.keySet())) {
                DeferredRemoval removal = DEFERRED_REMOVALS.remove(id);
                if (removal != null) {
                    fullyRemoveSubLevel(removal.subLevel(), removal.gameplayLevel());
                }
            }
        }
    }

    public static void markDisassembling(SubLevel subLevel) {
        if (subLevel != null) {
            DISASSEMBLING_SUBLEVELS.add(subLevel.getUniqueId());
        }
    }

    public static void unmarkDisassembling(SubLevel subLevel) {
        if (subLevel != null) {
            DISASSEMBLING_SUBLEVELS.remove(subLevel.getUniqueId());
        }
    }

    public static boolean isDisassembling(SubLevel subLevel) {
        return subLevel != null && DISASSEMBLING_SUBLEVELS.contains(subLevel.getUniqueId());
    }

    public static void updateMassSafe(ServerSubLevel subLevel, String site) {
        if (subLevel == null) return;
        try {
            subLevel.updateMergedMassData(1.0f);
        } catch (RuntimeException e) {
            SafeLog.caught(site, e);
        }
    }

    public static void submitPlotSections(@Nullable ServerLevelPlot plot, PhysicsPipeline pipeline) {
        if (plot == null || pipeline == null) return;
        for (PlotChunkHolder holder : plot.getLoadedChunks()) {
            LevelChunk chunk = holder.getChunk();
            if (chunk == null) continue;
            ChunkPos global = chunk.getPos();
            LevelChunkSection[] sections = chunk.getSections();
            for (int i = 0; i < sections.length; i++) {
                LevelChunkSection section = sections[i];
                if (section != null && !section.hasOnlyAir()) {
                    pipeline.handleChunkSectionAddition(section, global.x, chunk.getSectionYFromSectionIndex(i), global.z, true);
                }
            }
        }
    }

    public static void transferSubLevelToContainer(
            ServerLevel destLevel,
            ServerSubLevelContainer sourceContainer,
            ServerSubLevelContainer destContainer,
            ServerSubLevel subLevel,
            boolean keepSourceOccupancy
    ) {
        ChunkPos plotPos = subLevel.getPlot().plotPos;
        if (keepSourceOccupancy) {
            ((SubLevelContainerBridge) sourceContainer).ad_astranautics$detachKeepingOccupancy(subLevel);
        } else {
            Vector2i srcOrigin = sourceContainer.getOrigin();
            int srcLocalX = plotPos.x >= srcOrigin.x ? plotPos.x - srcOrigin.x : plotPos.x;
            int srcLocalZ = plotPos.z >= srcOrigin.y ? plotPos.z - srcOrigin.y : plotPos.z;
            ((SubLevelContainerBridge) sourceContainer).ad_astranautics$extractSubLevel(subLevel, srcLocalX, srcLocalZ);
        }
        subLevel.getTrackingPlayers().clear();
        ((SubLevelExtension) subLevel).ad_astranautics$setRemoved(false);
        ((ServerSubLevelAccessor) subLevel)
                .ad_astranautics$setRuntimeId(destContainer.physicsSystem().getNextRuntimeID());
        ((SubLevelExtension) subLevel).ad_astranautics$setLevel(destLevel);

        Vector2i destOrigin = destContainer.getOrigin();
        int destLocalX = plotPos.x >= destOrigin.x ? plotPos.x - destOrigin.x : plotPos.x;
        int destLocalZ = plotPos.z >= destOrigin.y ? plotPos.z - destOrigin.y : plotPos.z;
        ((SubLevelContainerBridge) destContainer).ad_astranautics$insertSubLevel(subLevel, destLocalX, destLocalZ);
    }

    public static void cleanUp() {
        REMOVED_SUBLEVELS.clear();
        DISASSEMBLING_SUBLEVELS.clear();
        DEFERRED_REMOVALS.clear();
    }

    public static void fullyRemoveSubLevel(ServerSubLevel subLevel, Level gameplayLevel) {
        if (subLevel == null || gameplayLevel == null || gameplayLevel.getServer() == null) {
            return;
        }

        if (!REMOVED_SUBLEVELS.add(subLevel.getUniqueId())) {
            return;
        }

        ServerLevel serverGameplayLevel = (gameplayLevel instanceof ServerLevel sl) ? sl : subLevel.getLevel();
        ServerSubLevelContainer gameplayContainer = ServerSubLevelContainer.getContainer(serverGameplayLevel);
        ServerSubLevelContainer shipyardContainer = ShipyardManager.getShipyardContainer(gameplayLevel.getServer());

        ServerLevelPlot plot = subLevel.getPlot();
        ChunkPos plotPos = plot != null ? plot.plotPos : null;

        // сохраняем границы до дерегистрации чтобы потом знать что чистить на верфи
        BoundingBox3ic rawBounds = (plot != null) ? plot.getBoundingBox() : null;
        BoundingBox3i savedBounds = (rawBounds != null && rawBounds != BoundingBox3i.EMPTY)
                ? new BoundingBox3i(rawBounds)
                : null;

        if (gameplayContainer != null && plotPos != null) {
            Vector2i origin = gameplayContainer.getOrigin();
            long coord = SubLevelTrackingSystemAccessor.invokeGetSubLevelLong(subLevel, gameplayContainer);
            ClientboundCustomPayloadPacket stopPacket = new ClientboundCustomPayloadPacket(new ClientboundStopTrackingSubLevelPacket(coord));

            for (ServerPlayer player : serverGameplayLevel.players()) {
                player.connection.send(stopPacket);
            }
            subLevel.getTrackingPlayers().clear();

            int localX = plotPos.x - origin.x;
            int localZ = plotPos.z - origin.y;
            ((SubLevelContainerBridge) gameplayContainer).ad_astranautics$removeSubLevel(subLevel, localX, localZ);
        }

        if (shipyardContainer != null && plotPos != null) {
            Vector2i shipOrigin = shipyardContainer.getOrigin();
            int shipLocalX = plotPos.x - shipOrigin.x;
            int shipLocalZ = plotPos.z - shipOrigin.y;
            ((SubLevelContainerBridge) shipyardContainer).ad_astranautics$removeSubLevel(subLevel, shipLocalX, shipLocalZ);
        }

        ShipyardManager.unregisterShip(subLevel);

        if (plot != null) {
            plot.kickAllEntities();
        }
        if (isDisassembling(subLevel)) {
            ServerLevel shipyard = ShipyardManager.getShipyardLevel(gameplayLevel.getServer());
            if (shipyard != null && savedBounds != null) {
                BlockPos.MutableBlockPos mpos = new BlockPos.MutableBlockPos();
                for (int x = savedBounds.minX(); x <= savedBounds.maxX(); x++) {
                    for (int y = savedBounds.minY(); y <= savedBounds.maxY(); y++) {
                        for (int z = savedBounds.minZ(); z <= savedBounds.maxZ(); z++) {
                            mpos.set(x, y, z);
                            if (!shipyard.getBlockState(mpos).isAir()) {
                                shipyard.setBlock(mpos, Blocks.AIR.defaultBlockState(), 16 | 2 | 1);
                            }
                        }
                    }
                }
            }
        }

        subLevel.markRemoved();
    }

    // шлем все одним бандлом чтобы у клиента не мигала пустота на месте корабля
    public static void syncNewSubLevelImmediately(ServerLevel level, ServerSubLevel subLevel, Iterable<BlockPos> blocks) {
        syncNewSubLevelImmediately(level, subLevel, blocks, null);
    }

    public static void syncNewSubLevelImmediately(
            ServerLevel level,
            ServerSubLevel subLevel,
            Iterable<BlockPos> blocks,
            @Nullable SubLevel containingSubLevel
    ) {
        ServerSubLevelContainer container = ServerSubLevelContainer.getContainer(level);
        if (container == null) return;

        SubLevelTrackingSystem trackingSystem = container.trackingSystem();
        long coord = SubLevelTrackingSystemAccessor.invokeGetSubLevelLong(subLevel, container);
        int interpolationTick = ((SubLevelTrackingSystemAccessor) trackingSystem).getInterpolationTick();

        ServerLevelPlot plot = subLevel.getPlot();
        PlotLightingHelper.drainLightUpdates(plot);
        Collection<PlotChunkHolder> chunks = plot.getLoadedChunks();

        ObjectArrayList<Packet<? super ClientGamePacketListener>> blockUpdatePackets = new ObjectArrayList<>();

        for (BlockPos block : blocks) {
            if (containingSubLevel == null) {
                level.sendBlockUpdated(block, Blocks.STONE.defaultBlockState(), Blocks.AIR.defaultBlockState(), 3);
            }
            blockUpdatePackets.add(new ClientboundBlockUpdatePacket(block, Blocks.AIR.defaultBlockState()));
        }

        ObjectArrayList<Packet<? super ClientGamePacketListener>> corePackets = new ObjectArrayList<>(4 + chunks.size());

        corePackets.add(new ClientboundCustomPayloadPacket(
                new ClientboundStartTrackingSubLevelPacket(
                        coord,
                        subLevel.getUniqueId(),
                        subLevel.lastPose(),
                        subLevel.logicalPose(),
                        plot.getBoundingBox(),
                        subLevel.getName(),
                        interpolationTick
                )
        ));

        var plotLightEngine = plot.getLightEngine();
        for (PlotChunkHolder holder : chunks) {
            LevelChunk chunk = holder.getChunk();
            if (chunk != null) {
                SubLevelPlayerChunkSender.sendChunk(corePackets::add, plotLightEngine, chunk);
            }
        }

        corePackets.add(new ClientboundCustomPayloadPacket(new ClientboundFinalizeSubLevelPacket(coord)));

        // ванильный бандл ограничен 4096 пакетами, крупные корабли режем на куски
        final int maxBundleSize = 4000;
        List<ClientboundBundlePacket> bundles = new ArrayList<>();
        if (blockUpdatePackets.size() + corePackets.size() <= maxBundleSize) {
            ObjectArrayList<Packet<? super ClientGamePacketListener>> combined = new ObjectArrayList<>(blockUpdatePackets.size() + corePackets.size());
            combined.addAll(blockUpdatePackets);
            combined.addAll(corePackets);
            bundles.add(new ClientboundBundlePacket(combined));
        } else {
            for (int i = 0; i < blockUpdatePackets.size(); i += maxBundleSize) {
                int end = Math.min(blockUpdatePackets.size(), i + maxBundleSize);
                bundles.add(new ClientboundBundlePacket(blockUpdatePackets.subList(i, end)));
            }
            for (int i = 0; i < corePackets.size(); i += maxBundleSize) {
                int end = Math.min(corePackets.size(), i + maxBundleSize);
                bundles.add(new ClientboundBundlePacket(corePackets.subList(i, end)));
            }
        }

        double range = SpaceUtil.isSpaceLevel(level) ? 8192.0 : SableConfig.SUB_LEVEL_TRACKING_RANGE.getAsDouble();
        double rangeSq = range * range;
        Vector3dc pos = subLevel.logicalPose().position();

        Set<ServerPlayer> targetPlayers = new HashSet<>();
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(pos.x(), pos.y(), pos.z()) < rangeSq) {
                targetPlayers.add(player);
            }
        }
        if (containingSubLevel instanceof ServerSubLevel parentSub) {
            for (UUID uuid : parentSub.getTrackingPlayers()) {
                ServerPlayer player = level.getServer().getPlayerList().getPlayer(uuid);
                if (player != null) {
                    targetPlayers.add(player);
                }
            }
        }

        for (ServerPlayer player : targetPlayers) {
            for (ClientboundBundlePacket bundle : bundles) {
                player.connection.send(bundle);
            }
            subLevel.getTrackingPlayers().add(player.getGameProfile().getId());
        }
        if (!targetPlayers.isEmpty()) {
            for (PlotChunkHolder holder : chunks) {
                LevelChunk chunk = holder.getChunk();
                if (chunk != null) {
                    SubLevelPlayerChunkSender.sendChunkPoiData(level, chunk);
                }
            }
        }

        // убираем из очереди чтобы трекинг не отправил корабль повторно на следующем тике
        ((SubLevelTrackingSystemAccessor) trackingSystem).getAdditionQueue().remove(subLevel);
    }
}
