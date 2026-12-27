package com.ad_astranautics.core.flag;

import com.ad_astranautics.core.AdAstranauticsMod;
import com.ad_astranautics.core.network.FlagWaypointSyncS2CPayload;
import com.ad_astranautics.core.network.OpenFlagWaypointS2CPayload;
import com.ad_astranautics.core.sable.plot.PlotGridConstants;
import com.ad_astranautics.core.sable.plot.PlotLifecycleHelper;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class FlagWaypointManager {

    public record FlagBlockInfo(boolean validFlag, @Nullable UUID ownerId, String ownerName, String blockId, int colorRgb) {}

    @FunctionalInterface
    public interface ServerFlagLookup {
        FlagBlockInfo inspect(ServerLevel level, BlockPos upperPos);
    }

    private record LocationSnapshot(
            ResourceKey<Level> dim,
            double x,
            double y,
            double z,
            @Nullable UUID shipId,
            @Nullable ServerLevel storageLevel
    ) {}

    @Nullable
    private static volatile ServerFlagLookup serverFlagLookup;

    private static final Map<UUID, Integer> LAST_PLAYER_SYNC_HASH = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_SHARE_TIME_MS = new ConcurrentHashMap<>();
    private static int tickCounter = 0;

    private FlagWaypointManager() {}

    public static void registerServerFlagLookup(ServerFlagLookup lookup) {
        serverFlagLookup = lookup;
    }

    public static void cleanUp() {
        LAST_PLAYER_SYNC_HASH.clear();
        LAST_SHARE_TIME_MS.clear();
        tickCounter = 0;
    }

    public static void openScreenForPlayer(
            ServerPlayer player,
            ServerLevel storageLevel,
            BlockPos upperPos,
            @Nullable UUID blockOwnerId,
            String blockOwnerName,
            String blockId,
            int colorRgb
    ) {
        MinecraftServer server = player.server;
        FlagWaypointSavedData data = FlagWaypointSavedData.get(server);
        ServerSubLevel containingShip = Sable.HELPER.getContaining(storageLevel, upperPos) instanceof ServerSubLevel found && !found.isRemoved()
                ? found
                : null;
        FlagWaypointEntry existing = findEntry(data, storageLevel, upperPos, containingShip);
        if (existing != null && !storageLevel.dimension().equals(existing.getStorageDim())) {
            data.updateStorageDim(existing, storageLevel.dimension());
        }

        if (existing != null) {
            if (!canModify(player, existing.getOwnerId())) {
                player.displayClientMessage(
                        Component.translatable("ad_astranautics.flag_waypoint.not_owner").withStyle(ChatFormatting.RED),
                        true
                );
                return;
            }
            if (blockId != null && !blockId.isEmpty()) {
                existing.setBlockId(blockId);
            }
            existing.setColorRgb(colorRgb);
            PacketDistributor.sendToPlayer(player, new OpenFlagWaypointS2CPayload(
                    existing.getId(),
                    existing.getStorageDim(),
                    existing.getUpperPos(),
                    existing.getBlockId(),
                    existing.getColorRgb(),
                    existing.getName(),
                    existing.getMaxDistance(),
                    true,
                    existing.isInviteOpen(),
                    false,
                    0,
                    FlagWaypointPresets.collectServerDimensions(server),
                    List.copyOf(existing.getVisibleDimensions())
            ));
            return;
        }

        if (!canModify(player, blockOwnerId)) {
            player.displayClientMessage(
                    Component.translatable("ad_astranautics.flag_waypoint.not_owner").withStyle(ChatFormatting.RED),
                    true
            );
            return;
        }

        UUID previewId = UUID.nameUUIDFromBytes(
                (storageLevel.dimension().location() + ":" + upperPos.asLong()).getBytes(StandardCharsets.UTF_8)
        );
        PacketDistributor.sendToPlayer(player, new OpenFlagWaypointS2CPayload(
                previewId,
                storageLevel.dimension(),
                upperPos.immutable(),
                blockId != null ? blockId : "",
                colorRgb,
                "",
                FlagWaypointPresets.DEFAULT_SUGGESTED_DISTANCE,
                false,
                false,
                false,
                0,
                FlagWaypointPresets.collectServerDimensions(server),
                List.of()
        ));
    }

    public static boolean saveFromClient(
            ServerPlayer player,
            ResourceKey<Level> storageDim,
            BlockPos upperPos,
            String clientBlockId,
            int clientColorRgb,
            String rawName,
            int requestedDistance,
            boolean shareInChat
    ) {
        return saveFromClient(player, storageDim, upperPos, clientBlockId, clientColorRgb, rawName, requestedDistance, shareInChat, null);
    }

    public static boolean saveFromClient(
            ServerPlayer player,
            ResourceKey<Level> storageDim,
            BlockPos upperPos,
            String clientBlockId,
            int clientColorRgb,
            String rawName,
            int requestedDistance,
            boolean shareInChat,
            @Nullable List<ResourceLocation> visibleDimensions
    ) {
        MinecraftServer server = player.server;
        ServerLevel storageLevel = server.getLevel(storageDim);
        if (storageLevel == null) return false;

        LocationSnapshot loc = resolveLiveLocation(server, storageLevel, upperPos, null);
        if (!canInteractLocation(player, loc)) {
            AdAstranauticsMod.LOGGER.warn(
                    "[FlagWaypoint] Rejected saveFromClient due to location: playerDim={}, playerPos=({},{},{}), storageDim={}, upperPos={}, loc={}",
                    player.level().dimension().location(),
                    player.getX(), player.getEyeY(), player.getZ(),
                    storageDim.location(), upperPos, loc
            );
            return false;
        }

        ServerLevel effectiveStorage = loc != null && loc.storageLevel() != null ? loc.storageLevel() : storageLevel;
        FlagBlockInfo info = inspectFlagBlock(effectiveStorage, upperPos);
        FlagWaypointSavedData data = FlagWaypointSavedData.get(server);
        ServerSubLevel ship = loc != null && loc.shipId() != null ? PlotLifecycleHelper.getShip(server, loc.shipId()) : null;
        FlagWaypointEntry existing = findEntry(data, effectiveStorage, upperPos, ship);
        if (effectiveStorage.isLoaded(upperPos) && !info.validFlag()) {
            AdAstranauticsMod.LOGGER.warn(
                    "[FlagWaypoint] Rejected saveFromClient: invalid block at {} in {}",
                    upperPos, effectiveStorage.dimension().location()
            );
            if (existing != null) {
                data.removeById(existing.getId());
            } else {
                data.removeByPos(effectiveStorage.dimension(), upperPos);
            }
            syncAllOnlinePlayers(server, true);
            return false;
        }

        if (existing != null && !effectiveStorage.dimension().equals(existing.getStorageDim())) {
            data.updateStorageDim(existing, effectiveStorage.dimension());
        }
        UUID ownerId = existing != null && existing.getOwnerId() != null
                ? existing.getOwnerId()
                : (info.ownerId() != null ? info.ownerId() : player.getUUID());
        if (!canModify(player, ownerId)) {
            AdAstranauticsMod.LOGGER.warn(
                    "[FlagWaypoint] Rejected saveFromClient: owner mismatch player={}, owner={}",
                    player.getUUID(), ownerId
            );
            player.displayClientMessage(
                    Component.translatable("ad_astranautics.flag_waypoint.not_owner").withStyle(ChatFormatting.RED),
                    true
            );
            return false;
        }

        String sanitizedName = sanitizeName(rawName);
        int normalizedDist = FlagWaypointPresets.normalizeDistance(requestedDistance);
        if (shareInChat && !FlagWaypointPresets.isEnabled(normalizedDist)) {
            normalizedDist = FlagWaypointPresets.DEFAULT_SUGGESTED_DISTANCE;
        }
        // оставляем пустым, чтобы клиент показал локализованное название по умолчанию

        String blockId = !info.blockId().isEmpty() ? info.blockId() : clientBlockId;
        int colorRgb = info.validFlag() ? info.colorRgb() : (clientColorRgb & 0xFFFFFF);
        String ownerName = !info.ownerName().isEmpty() ? info.ownerName() : player.getScoreboardName();

        if (!FlagWaypointPresets.isEnabled(normalizedDist)) {
            if (existing != null) {
                data.removeById(existing.getId());
                syncAllOnlinePlayers(server, true);
            }
            return true;
        }

        FlagWaypointEntry entry = existing;
        if (entry == null) {
            entry = new FlagWaypointEntry(
                    UUID.randomUUID(),
                    effectiveStorage.dimension(),
                    upperPos.immutable(),
                    loc.shipId(),
                    ownerId,
                    ownerName,
                    blockId,
                    colorRgb,
                    sanitizedName,
                    normalizedDist,
                    shareInChat,
                    loc.dim(),
                    loc.x(),
                    loc.y(),
                    loc.z()
            );
        } else {
            entry.setOwnerId(ownerId);
            entry.setOwnerName(ownerName);
            if (!blockId.isEmpty()) entry.setBlockId(blockId);
            entry.setColorRgb(colorRgb);
            entry.setName(sanitizedName);
            entry.setMaxDistance(normalizedDist);
            entry.setShipId(loc.shipId());
            entry.updateWorldPosition(loc.dim(), loc.x(), loc.y(), loc.z());
            if (shareInChat) {
                entry.setInviteOpen(true);
            }
        }
        if (visibleDimensions != null) {
            entry.setVisibleDimensions(visibleDimensions);
        }
        data.put(entry);
        syncAllOnlinePlayers(server, true);

        if (shareInChat) {
            broadcastChatInvite(server, player, entry);
        }
        return true;
    }

    public static void onFlagRemoved(Level level, BlockPos upperPos) {
        if (!(level instanceof ServerLevel serverLevel)) return;
        MinecraftServer server = serverLevel.getServer();
        FlagWaypointSavedData data = FlagWaypointSavedData.get(server);
        boolean removed = data.removeByPos(level.dimension(), upperPos) != null;
        if (!removed) {
            ServerSubLevel ship = Sable.HELPER.getContaining(serverLevel, upperPos) instanceof ServerSubLevel found
                    ? found
                    : null;
            FlagWaypointEntry byShip = ship != null ? data.getByShipAndPos(ship.getUniqueId(), upperPos) : null;
            if (byShip != null) {
                removed = data.removeById(byShip.getId()) != null;
            }
        }
        if (removed) {
            syncAllOnlinePlayers(server, true);
        }
    }

    public static boolean acceptInvite(ServerPlayer player, UUID waypointId) {
        MinecraftServer server = player.server;
        FlagWaypointSavedData data = FlagWaypointSavedData.get(server);
        FlagWaypointEntry entry = data.getById(waypointId);
        if (entry == null || !entry.isEnabled()) {
            player.sendSystemMessage(
                    Component.translatable("ad_astranautics.flag_waypoint.invite_missing").withStyle(ChatFormatting.RED)
            );
            return false;
        }
        if (entry.getOwnerId() != null && entry.getOwnerId().equals(player.getUUID())) {
            player.sendSystemMessage(
                    Component.translatable("ad_astranautics.flag_waypoint.invite_already_owner", displayNameComponent(entry.getName()))
                            .withStyle(ChatFormatting.YELLOW)
            );
            syncPlayer(player, true);
            return true;
        }
        if (!entry.isInviteOpen() && !entry.getViewers().contains(player.getUUID())) {
            player.sendSystemMessage(
                    Component.translatable("ad_astranautics.flag_waypoint.invite_closed").withStyle(ChatFormatting.RED)
            );
            return false;
        }

        boolean added = entry.getViewers().add(player.getUUID());
        if (added) {
            data.setDirty();
        }
        refreshEntry(server, entry);
        syncPlayer(player, true);

        MutableComponent nameComp = displayNameComponent(entry.getName()).copy()
                .withStyle(style -> style.withColor(TextColor.fromRgb(entry.getColorRgb())));
        player.sendSystemMessage(
                Component.translatable(
                        added ? "ad_astranautics.flag_waypoint.accepted" : "ad_astranautics.flag_waypoint.already_accepted",
                        nameComp
                ).withStyle(ChatFormatting.GREEN)
        );
        return true;
    }

    public static boolean removeViewerWaypoint(ServerPlayer player, UUID waypointId) {
        FlagWaypointSavedData data = FlagWaypointSavedData.get(player.server);
        FlagWaypointEntry entry = data.getById(waypointId);
        if (entry == null) return false;
        if (entry.getViewers().remove(player.getUUID())) {
            data.setDirty();
            syncPlayer(player, true);
            player.sendSystemMessage(
                    Component.translatable("ad_astranautics.flag_waypoint.hidden", displayNameComponent(entry.getName()))
                            .withStyle(ChatFormatting.GRAY)
            );
            return true;
        }
        return false;
    }

    public static List<FlagWaypointView> getVisibleWaypoints(ServerPlayer player) {
        FlagWaypointSavedData data = FlagWaypointSavedData.get(player.server);
        List<FlagWaypointView> result = new ArrayList<>();
        UUID pid = player.getUUID();
        for (FlagWaypointEntry entry : data.allEntries()) {
            if (entry.isVisibleTo(pid)) {
                result.add(entry.toView(pid));
            }
        }
        return result;
    }

    public static void onSubLevelPermanentlyRemoved(@Nullable MinecraftServer server, @Nullable ServerSubLevel ship) {
        if (server == null || ship == null) {
            return;
        }
        FlagWaypointSavedData data = FlagWaypointSavedData.get(server);
        if (data.allEntries().isEmpty()) {
            return;
        }
        UUID shipId = ship.getUniqueId();
        ResourceKey<Level> shipDim = ship.getLevel() instanceof ServerLevel sl ? sl.dimension() : null;
        boolean removedAny = false;
        for (FlagWaypointEntry entry : List.copyOf(data.allEntries())) {
            boolean matchesShip = shipId.equals(entry.getShipId())
                    || (shipDim != null && shipDim.equals(entry.getStorageDim()) && isPosInsidePlot(ship, entry.getUpperPos()));
            if (matchesShip && data.removeById(entry.getId()) != null) {
                removedAny = true;
            }
        }
        if (removedAny) {
            syncAllOnlinePlayers(server, true);
        }
    }

    private static boolean isPosInsidePlot(ServerSubLevel ship, @Nullable BlockPos pos) {
        if (pos == null || ship.getPlot() == null || ship.getPlot().plotPos == null) {
            return false;
        }
        int cx = pos.getX() >> 4;
        int cz = pos.getZ() >> 4;
        int minCx = ship.getPlot().plotPos.x;
        int minCz = ship.getPlot().plotPos.z;
        int plotSizeChunks = 1 << PlotGridConstants.LOG_PLOT_SIZE;
        return cx >= minCx && cx < minCx + plotSizeChunks && cz >= minCz && cz < minCz + plotSizeChunks;
    }

    public static void tick(MinecraftServer server) {
        tickCounter++;
        FlagWaypointSavedData data = FlagWaypointSavedData.get(server);
        if (data.allEntries().isEmpty()) return;

        boolean hasMovingShip = false;
        if (tickCounter % 2 == 0) {
            for (FlagWaypointEntry entry : data.allEntries()) {
                if (entry.getShipId() != null && entry.isEnabled()) {
                    ServerSubLevel ship = PlotLifecycleHelper.getShip(server, entry.getShipId());
                    if (ship != null && !ship.isRemoved() && ship.latestLinearVelocity.lengthSquared() > 1.0) {
                        hasMovingShip = true;
                        break;
                    }
                }
            }
        }
        if ((tickCounter % 10 != 0) && !(hasMovingShip && tickCounter % 2 == 0)) return;

        List<FlagWaypointEntry> toRemove = null;
        boolean anyChanged = false;

        for (FlagWaypointEntry entry : data.allEntries()) {
            boolean isShipEntry = entry.getShipId() != null
                    || PlotGridConstants.isPlotGridBlock(entry.getUpperPos().getX(), entry.getUpperPos().getZ());
            ServerSubLevel liveShip = entry.getShipId() != null ? PlotLifecycleHelper.getShip(server, entry.getShipId()) : null;
            if (liveShip == null && isShipEntry && entry.getShipId() == null) {
                ServerLevel storageLevel = server.getLevel(entry.getStorageDim());
                if (storageLevel != null && Sable.HELPER.getContaining(storageLevel, entry.getUpperPos()) instanceof ServerSubLevel found && !found.isRemoved()) {
                    liveShip = found;
                }
            }

            if (isShipEntry) {
                // на планетах плот выгружается в Holding при отлете, не удаляем метку пока корабль не загружен
                if (liveShip != null && !liveShip.isRemoved() && liveShip.getLevel() instanceof ServerLevel inspectLevel) {
                    if (!inspectLevel.dimension().equals(entry.getStorageDim())) {
                        data.updateStorageDim(entry, inspectLevel.dimension());
                        anyChanged = true;
                    }
                    if (liveShip.getPlot() != null && inspectLevel.isLoaded(entry.getUpperPos())) {
                        FlagBlockInfo info = inspectFlagBlock(inspectLevel, entry.getUpperPos());
                        if (!info.validFlag()) {
                            if (toRemove == null) toRemove = new ArrayList<>();
                            toRemove.add(entry);
                            continue;
                        }
                    }
                }
            } else {
                ServerLevel inspectLevel = server.getLevel(entry.getStorageDim());
                if (inspectLevel != null && inspectLevel.isLoaded(entry.getUpperPos())) {
                    FlagBlockInfo info = inspectFlagBlock(inspectLevel, entry.getUpperPos());
                    if (!info.validFlag()) {
                        if (toRemove == null) toRemove = new ArrayList<>();
                        toRemove.add(entry);
                        continue;
                    }
                }
            }
            if (refreshEntry(server, entry)) {
                anyChanged = true;
            }
        }

        if (toRemove != null) {
            for (FlagWaypointEntry removed : toRemove) {
                data.removeById(removed.getId());
            }
            anyChanged = true;
        }

        syncAllOnlinePlayers(server, anyChanged);
    }

    public static void onPlayerLoggedIn(ServerPlayer player) {
        LAST_PLAYER_SYNC_HASH.remove(player.getUUID());
        refreshAllForServer(player.server);
        syncPlayer(player, true);
    }

    public static void onPlayerLoggedOut(ServerPlayer player) {
        LAST_PLAYER_SYNC_HASH.remove(player.getUUID());
        LAST_SHARE_TIME_MS.remove(player.getUUID());
    }

    public static void onPlayerChangedDimension(ServerPlayer player) {
        LAST_PLAYER_SYNC_HASH.remove(player.getUUID());
        refreshAllForServer(player.server);
        syncPlayer(player, true);
    }

    public static void syncAllOnlinePlayers(MinecraftServer server, boolean force) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            syncPlayer(player, force);
        }
    }

    private static void syncPlayer(ServerPlayer player, boolean force) {
        List<FlagWaypointView> views = getVisibleWaypoints(player);
        int hash = computeViewHash(views);
        Integer prev = LAST_PLAYER_SYNC_HASH.get(player.getUUID());
        if (!force && prev != null && prev == hash) {
            return;
        }
        LAST_PLAYER_SYNC_HASH.put(player.getUUID(), hash);
        PacketDistributor.sendToPlayer(player, new FlagWaypointSyncS2CPayload(views));
    }

    private static int computeViewHash(List<FlagWaypointView> views) {
        int h = views.size();
        for (FlagWaypointView v : views) {
            h = 31 * h + Objects.hash(
                    v.id(),
                    v.shipId(),
                    v.dim().location(),
                    Math.round(v.worldX() * 20.0),
                    Math.round(v.worldY() * 20.0),
                    Math.round(v.worldZ() * 20.0),
                    v.name(),
                    v.maxDistance(),
                    v.colorRgb()
            );
        }
        return h;
    }

    private static void refreshAllForServer(MinecraftServer server) {
        FlagWaypointSavedData data = FlagWaypointSavedData.get(server);
        for (FlagWaypointEntry entry : data.allEntries()) {
            refreshEntry(server, entry);
        }
    }

    private static boolean refreshEntry(MinecraftServer server, FlagWaypointEntry entry) {
        ServerLevel storageLevel = server.getLevel(entry.getStorageDim());
        LocationSnapshot next = resolveLiveLocation(server, storageLevel, entry.getUpperPos(), entry.getShipId());
        if (next == null) return false;

        if (next.storageLevel() != null && !next.storageLevel().dimension().equals(entry.getStorageDim())) {
            FlagWaypointSavedData.get(server).updateStorageDim(entry, next.storageLevel().dimension());
        }

        boolean dimChanged = !Objects.equals(entry.getCurrentDim(), next.dim());
        double dx = entry.getWorldX() - next.x();
        double dy = entry.getWorldY() - next.y();
        double dz = entry.getWorldZ() - next.z();
        boolean moved = (dx * dx + dy * dy + dz * dz) > 0.0025;
        boolean shipChanged = !Objects.equals(entry.getShipId(), next.shipId());
        if (dimChanged || moved || shipChanged) {
            entry.setShipId(next.shipId());
            entry.updateWorldPosition(next.dim(), next.x(), next.y(), next.z());
            FlagWaypointSavedData.get(server).setDirty();
            return true;
        }
        return false;
    }

    @Nullable
    private static FlagWaypointEntry findEntry(
            FlagWaypointSavedData data,
            @Nullable ServerLevel storageLevel,
            BlockPos upperPos,
            @Nullable ServerSubLevel ship
    ) {
        FlagWaypointEntry byPos = storageLevel != null ? data.getByPos(storageLevel.dimension(), upperPos) : null;
        if (byPos != null) {
            return byPos;
        }
        if (ship != null) {
            return data.getByShipAndPos(ship.getUniqueId(), upperPos);
        }
        return null;
    }

    @Nullable
    private static LocationSnapshot resolveLiveLocation(
            MinecraftServer server,
            @Nullable ServerLevel storageLevel,
            BlockPos upperPos,
            @Nullable UUID cachedShipId
    ) {
        ServerSubLevel ship = null;
        if (storageLevel != null && Sable.HELPER.getContaining(storageLevel, upperPos) instanceof ServerSubLevel found && !found.isRemoved()) {
            ship = found;
        }
        if (ship == null && cachedShipId != null) {
            ship = PlotLifecycleHelper.getShip(server, cachedShipId);
        }
        if (ship == null && storageLevel == null && cachedShipId == null
                && PlotGridConstants.isPlotGridBlock(upperPos.getX(), upperPos.getZ())) {
            ship = PlotLifecycleHelper.resolveSubLevel(server, upperPos);
        }

        if (ship != null) {
            ServerLevel liveStorage = ship.getLevel() instanceof ServerLevel sl ? sl : storageLevel;
            ResourceKey<Level> dim = liveStorage != null ? liveStorage.dimension() : Level.OVERWORLD;
            Vector3d worldPos = ship.logicalPose().transformPosition(new Vector3d(
                    upperPos.getX() + FlagWaypointEntry.LOCAL_OFFSET_X,
                    upperPos.getY() + FlagWaypointEntry.LOCAL_OFFSET_Y,
                    upperPos.getZ() + FlagWaypointEntry.LOCAL_OFFSET_Z
            ));
            return new LocationSnapshot(dim, worldPos.x, worldPos.y, worldPos.z, ship.getUniqueId(), liveStorage);
        }

        if (PlotGridConstants.isPlotGridBlock(upperPos.getX(), upperPos.getZ())) {
            // флаг на неактивном плоту, не возвращаем сырые 20M координаты сетки
            return null;
        }

        ResourceKey<Level> dim = storageLevel != null ? storageLevel.dimension() : Level.OVERWORLD;
        return new LocationSnapshot(
                dim,
                upperPos.getX() + FlagWaypointEntry.LOCAL_OFFSET_X,
                upperPos.getY() + FlagWaypointEntry.LOCAL_OFFSET_Y,
                upperPos.getZ() + FlagWaypointEntry.LOCAL_OFFSET_Z,
                null,
                storageLevel
        );
    }

    private static FlagBlockInfo inspectFlagBlock(ServerLevel storageLevel, BlockPos upperPos) {
        ServerFlagLookup lookup = serverFlagLookup;
        if (lookup != null) {
            return lookup.inspect(storageLevel, upperPos);
        }
        BlockState state = storageLevel.getBlockState(upperPos);
        ResourceLocation key = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        boolean isFlag = !state.isAir() && key.getPath().endsWith("_flag");
        return new FlagBlockInfo(isFlag, null, "", key.toString(), 0xFFFFFF);
    }

    private static boolean canModify(ServerPlayer player, @Nullable UUID ownerId) {
        return ownerId == null || ownerId.equals(player.getUUID()) || player.hasPermissions(2);
    }

    private static boolean canInteractLocation(ServerPlayer player, @Nullable LocationSnapshot loc) {
        if (player.hasPermissions(2)) return true;
        if (loc == null) return false;
        if (!player.level().dimension().equals(loc.dim())) return false;
        double dx = player.getX() - loc.x();
        double dy = player.getEyeY() - loc.y();
        double dz = player.getZ() - loc.z();
        return (dx * dx + dy * dy + dz * dz) <= 18.0 * 18.0;
    }

    public static Component displayNameComponent(@Nullable String rawName) {
        if (rawName == null || rawName.isBlank()) {
            return Component.translatable("ad_astranautics.flag_waypoint.default_name");
        }
        return Component.literal(rawName);
    }

    private static String sanitizeName(String raw) {
        if (raw == null) return "";
        String cleaned = raw.replace('\n', ' ').replace('\r', ' ').trim();
        if (cleaned.length() > FlagWaypointPresets.MAX_NAME_LENGTH) {
            cleaned = cleaned.substring(0, FlagWaypointPresets.MAX_NAME_LENGTH);
        }
        return cleaned;
    }

    private static void broadcastChatInvite(MinecraftServer server, ServerPlayer sender, FlagWaypointEntry entry) {
        long now = System.currentTimeMillis();
        Long last = LAST_SHARE_TIME_MS.get(sender.getUUID());
        if (last != null && (now - last) < 1500L) {
            sender.displayClientMessage(
                    Component.translatable("ad_astranautics.flag_waypoint.share_cooldown").withStyle(ChatFormatting.YELLOW),
                    true
            );
            return;
        }
        LAST_SHARE_TIME_MS.put(sender.getUUID(), now);

        Component displayName = displayNameComponent(entry.getName());
        MutableComponent waypointBadge = Component.literal("[")
                .append(displayName.copy())
                .append("]")
                .withStyle(style -> style.withColor(TextColor.fromRgb(entry.getColorRgb())).withBold(true));
        Component dimComp = Component.literal(entry.getCurrentDim().location().getPath()).withStyle(ChatFormatting.AQUA);

        MutableComponent acceptButton = Component.translatable("ad_astranautics.flag_waypoint.chat_accept_button")
                .withStyle(style -> style
                        .withColor(ChatFormatting.GREEN)
                        .withBold(true)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/flagwaypoint accept " + entry.getId()))
                        .withHoverEvent(new HoverEvent(
                                HoverEvent.Action.SHOW_TEXT,
                                Component.translatable("ad_astranautics.flag_waypoint.chat_accept_hover", displayName)
                        ))
                );

        Component inviteMessage = Component.translatable(
                "ad_astranautics.flag_waypoint.chat_invite",
                Component.literal(sender.getScoreboardName()).withStyle(ChatFormatting.WHITE),
                waypointBadge,
                dimComp,
                acceptButton
        ).withStyle(ChatFormatting.GRAY);

        for (ServerPlayer recipient : server.getPlayerList().getPlayers()) {
            if (recipient.getUUID().equals(sender.getUUID())) {
                recipient.sendSystemMessage(
                        Component.translatable("ad_astranautics.flag_waypoint.share_sent", waypointBadge)
                                .withStyle(ChatFormatting.GREEN)
                );
            } else {
                recipient.sendSystemMessage(inviteMessage);
            }
        }
    }
}
