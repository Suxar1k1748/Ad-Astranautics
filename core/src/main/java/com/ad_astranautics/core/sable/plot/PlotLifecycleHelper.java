package com.ad_astranautics.core.sable.plot;

import com.ad_astranautics.core.mixin.sable.SubLevelTrackingSystemAccessor;
import com.ad_astranautics.core.util.SafeLog;
import com.ad_astranautics.core.util.SpaceUtil;
import dev.ryanhcode.sable.SableConfig;
import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.network.packets.ClientboundSableSnapshotInfoDualPacket;
import dev.ryanhcode.sable.network.packets.tcp.ClientboundFinalizeSubLevelPacket;
import dev.ryanhcode.sable.network.packets.tcp.ClientboundStartTrackingSubLevelPacket;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot;
import dev.ryanhcode.sable.sublevel.plot.SubLevelPlayerChunkSender;
import dev.ryanhcode.sable.sublevel.system.SubLevelTrackingSystem;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.ChunkPos;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class PlotLifecycleHelper {

    private PlotLifecycleHelper() {}

    public static void updateMassSafe(@Nullable ServerSubLevel subLevel, String site) {
        if (subLevel == null) return;
        try {
            subLevel.updateMergedMassData(1.0f);
        } catch (RuntimeException e) {
            SafeLog.caught(site, e);
        }
    }

    public static void submitPlotSections(@Nullable ServerLevelPlot plot, @Nullable PhysicsPipeline pipeline) {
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

    public static List<ServerSubLevel> getAllShips(@Nullable MinecraftServer server) {
        if (server == null) return List.of();
        List<ServerSubLevel> result = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) {
            ServerSubLevelContainer container = ServerSubLevelContainer.getContainer(level);
            if (container == null) continue;
            for (ServerSubLevel ssl : container.getAllSubLevels()) {
                if (ssl != null && !ssl.isRemoved()) {
                    result.add(ssl);
                }
            }
        }
        return result;
    }

    @Nullable
    public static ServerSubLevel getShip(@Nullable MinecraftServer server, @Nullable UUID uuid) {
        if (server == null || uuid == null) return null;
        for (ServerLevel level : server.getAllLevels()) {
            ServerSubLevelContainer container = ServerSubLevelContainer.getContainer(level);
            if (container == null) continue;
            SubLevel sub = container.getSubLevel(uuid);
            if (sub instanceof ServerSubLevel ssl && !ssl.isRemoved()) {
                return ssl;
            }
        }
        return null;
    }

    @Nullable
    public static ServerSubLevel resolveSubLevel(@Nullable MinecraftServer server, @Nullable BlockPos pos) {
        if (server == null || pos == null) return null;
        int cx = pos.getX() >> 4;
        int cz = pos.getZ() >> 4;
        for (ServerLevel level : server.getAllLevels()) {
            ServerSubLevelContainer container = ServerSubLevelContainer.getContainer(level);
            if (container == null) continue;
            var plot = container.getPlot(cx, cz);
            if (plot != null && plot.getSubLevel() instanceof ServerSubLevel ssl && !ssl.isRemoved()) {
                return ssl;
            }
        }
        return null;
    }

    public static void syncAllShips(@Nullable MinecraftServer server) {
        if (server == null) return;
        SharedPlotOccupancy.syncAllLevels(server);
        for (ServerLevel level : server.getAllLevels()) {
            ServerSubLevelContainer container = ServerSubLevelContainer.getContainer(level);
            if (container == null) continue;
            for (ServerSubLevel ssl : container.getAllSubLevels()) {
                if (ssl != null && !ssl.isRemoved()) {
                    PlotLightingHelper.registerHoldersInChunkMap(level, ssl.getPlot());
                }
            }
        }
    }

    // шлём все пакеты сборки/спавна одним бандлом, чтобы у клиента не мигала пустота на месте корабля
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
        PlotLightingHelper.drainLightUpdates(plot, 16_384);
        Collection<PlotChunkHolder> chunks = plot.getLoadedChunks();

        ObjectArrayList<Packet<? super ClientGamePacketListener>> blockUpdatePackets = new ObjectArrayList<>();
        for (BlockPos block : blocks) {
            if (containingSubLevel == null) {
                level.sendBlockUpdated(block, Blocks.STONE.defaultBlockState(), Blocks.AIR.defaultBlockState(), 3);
            }
            blockUpdatePackets.add(new ClientboundBlockUpdatePacket(block, Blocks.AIR.defaultBlockState()));
        }

        BoundingBox3ic safeBounds = plot.getBoundingBox() != null ? plot.getBoundingBox() : BoundingBox3i.EMPTY;
        ObjectArrayList<Packet<? super ClientGamePacketListener>> corePackets = new ObjectArrayList<>(4 + chunks.size());
        corePackets.add(new ClientboundCustomPayloadPacket(
                new ClientboundStartTrackingSubLevelPacket(
                        coord,
                        subLevel.getUniqueId(),
                        subLevel.lastPose(),
                        subLevel.logicalPose(),
                        safeBounds,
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
        // инициализируем клиентский таймер интерполяции сразу при спавне, не дожидаясь первого MOVE
        corePackets.add(new ClientboundCustomPayloadPacket(new ClientboundSableSnapshotInfoDualPacket(50, interpolationTick, false)));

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
        subLevel.lastNetworkedPose().set((Pose3dc) subLevel.logicalPose());
        subLevel.setLastNetworkedStopped(false);
        if (!targetPlayers.isEmpty()) {
            for (PlotChunkHolder holder : chunks) {
                LevelChunk chunk = holder.getChunk();
                if (chunk != null) {
                    SubLevelPlayerChunkSender.sendChunkPoiData(level, chunk);
                }
            }
        }

        ((SubLevelTrackingSystemAccessor) trackingSystem).getAdditionQueue().remove(subLevel);
    }
}
