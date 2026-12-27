package com.ad_astranautics.core.event;

import com.ad_astranautics.core.AdAstranauticsMod;
import com.ad_astranautics.core.CorePhysicsBridge;
import com.ad_astranautics.core.command.OrbitCommand;
import com.ad_astranautics.core.flag.FlagWaypointCommand;
import com.ad_astranautics.core.flag.FlagWaypointManager;
import com.ad_astranautics.core.gravity.GravityFieldManager;
import com.ad_astranautics.core.network.HeightWarningS2CPayload;
import com.ad_astranautics.core.network.OrbitSyncPayload;
import com.ad_astranautics.core.network.PlanetConfigSyncPayload;
import com.ad_astranautics.core.network.PlanetFrameSyncPayload;
import com.ad_astranautics.core.orbit.OrbitManager;
import com.ad_astranautics.core.orbit.OrbitalMechanics;
import com.ad_astranautics.core.orbit.OrbitSavedData;
import com.ad_astranautics.core.orbit.PlanetTransitionReloader;
import com.ad_astranautics.core.oxygen.OxygenFieldManager;
import com.ad_astranautics.core.sable.plot.PlotLifecycleHelper;
import com.ad_astranautics.core.sable.plot.SharedPlotOccupancy;
import com.ad_astranautics.core.sable.plot.SpaceShipSavedData;
import com.ad_astranautics.core.server.MovementWarden;
import com.ad_astranautics.core.server.PlanetApproach;
import com.ad_astranautics.core.server.PlayerTeleportHandler;
import com.ad_astranautics.core.server.ShipMobDragHandler;
import com.ad_astranautics.core.server.ShipTeleportHandler;
import com.ad_astranautics.core.space.DormantShips;
import com.ad_astranautics.core.space.SoftWorldEdge;
import com.ad_astranautics.core.util.PhysicsStaffTracker;
import com.ad_astranautics.core.util.SpaceUtil;
import com.ad_astranautics.core.world.SpaceRegionCache;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.util.UUID;

@EventBusSubscriber(modid = "ad_astranautics")
public class OrbitEventHandler {

    private static volatile boolean serverRunning;

    public static boolean isServerRunning() {
        return serverRunning;
    }

    @SubscribeEvent
    public static void onServerTickPre(ServerTickEvent.Pre event) {
        OrbitManager.tick();
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server != null) {
            OrbitalMechanics.tick(server);
            com.ad_astranautics.core.orbit.OrbitalStationLaunchHelper.keepActiveMissionLevelsAwake(server);
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server != null) {
            SharedPlotOccupancy.syncAllLevels(server);
            ServerLevel space = server.getLevel(SpaceUtil.SPACE);
            if (space != null && server.getTickCount() % 20 == 0) {
                SpaceShipSavedData.get(space).syncFromSpaceLevel(space);
            }
            DormantShips.tick(server);
            SoftWorldEdge.tick(server);
            FlagWaypointManager.tick(server);

            if (server.getTickCount() % 20 == 0) {
                OrbitSavedData.get(server.overworld()).setDirty();
            }

            if (server.getTickCount() % 200 == 0) {
                PacketDistributor.sendToAllPlayers(OrbitSyncPayload.create(server));
            }
        }
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            if (player.isAlive() && SpaceUtil.isSpaceLevel(player.level()) && !player.isPassenger() && !player.isSpectator()) {
                var tracking = dev.ryanhcode.sable.Sable.HELPER.getTrackingSubLevel(player);
                if (!(tracking instanceof ServerSubLevel)) {
                    var fallback = com.ad_astranautics.core.sable.ShipVolumeTracker.findBoardingShip(player);
                    if (fallback instanceof ServerSubLevel) {
                        tracking = fallback;
                    }
                }
                if (tracking instanceof ServerSubLevel ssl && !ssl.isRemoved() && ssl.getLevel() == player.level()) {
                    if (player.level() instanceof ServerLevel space) {
                        com.ad_astranautics.core.sable.plot.SpaceSubLevelTickets.ensurePersistent(space, ssl);
                        SpaceShipSavedData.get(space).recordShip(ssl);
                    }
                    Vec3 local = ssl.logicalPose().transformPositionInverse(player.position());
                    var data = player.getPersistentData();
                    data.putUUID("ad_astranautics.logoutShipId", ssl.getUniqueId());
                    data.putDouble("ad_astranautics.logoutShipX", local.x);
                    data.putDouble("ad_astranautics.logoutShipY", local.y);
                    data.putDouble("ad_astranautics.logoutShipZ", local.z);
                }
            }
            FlagWaypointManager.onPlayerLoggedOut(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            restoreStandingShipOnLogin(player);
            PacketDistributor.sendToPlayer(player, OrbitSyncPayload.create(player.server));
            PlanetConfigSyncPayload.sendTo(player);
            PlanetFrameSyncPayload.sendTo(player);
            FlagWaypointManager.onPlayerLoggedIn(player);
            notifyHeightWarnings(player, false);
        }
    }

    private static void restoreStandingShipOnLogin(ServerPlayer player) {
        var data = player.getPersistentData();
        if (!data.hasUUID("ad_astranautics.logoutShipId")) {
            return;
        }
        UUID shipId = data.getUUID("ad_astranautics.logoutShipId");
        double lx = data.getDouble("ad_astranautics.logoutShipX");
        double ly = data.getDouble("ad_astranautics.logoutShipY");
        double lz = data.getDouble("ad_astranautics.logoutShipZ");

        if (!SpaceUtil.isSpaceLevel(player.level()) || player.isPassenger() || player.isSpectator()) {
            PlayerTeleportHandler.clearLogoutShipTags(player);
            return;
        }
        Vec3 localPos = new Vec3(lx, ly, lz);
        ServerSubLevel ship = PlotLifecycleHelper.getShip(player.server, shipId);
        if (ship == null || ship.isRemoved() || ship.getLevel() != player.level()) {
            // не стираем тег выхода, пока корабль не догрузится из holding-чанков после рестарта
            if (player.level() instanceof ServerLevel space) {
                SpaceShipSavedData.SpaceShipRecord rec = SpaceShipSavedData.get(space).getRecord(shipId);
                if (rec != null && Double.isFinite(rec.posX) && Double.isFinite(rec.posY) && Double.isFinite(rec.posZ)) {
                    player.setPos(rec.posX, rec.posY, rec.posZ);
                    player.xo = rec.posX;
                    player.yo = rec.posY;
                    player.zo = rec.posZ;
                    space.getChunkSource().chunkMap.move(player);
                }
            }
            PlayerTeleportHandler.schedulePendingShipRestore(player, shipId, localPos);
            return;
        }
        PlayerTeleportHandler.clearLogoutShipTags(player);
        if (!PlayerTeleportHandler.anchorPlayerToShip(player, ship, localPos)) {
            return;
        }
        PlayerTeleportHandler.scheduleStandingSync(player, ship, localPos);
    }

    @SubscribeEvent
    public static void onDatapackSync(OnDatapackSyncEvent event) {
        if (event.getPlayer() != null) {
            PlanetConfigSyncPayload.sendTo(event.getPlayer());
        } else {
            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            if (server != null) {
                OrbitManager.recomputeResolvedHeights(server);
                PlanetConfigSyncPayload.sendToAll(server);
                for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                    notifyHeightWarnings(player, true);
                }
            }
        }
    }

    private static void notifyHeightWarnings(ServerPlayer player, boolean fromReload) {
        Component preJoinChat = OrbitManager.consumePendingPreJoinChatMessage();
        if (preJoinChat != null) {
            player.sendSystemMessage(preJoinChat);
            return;
        }
        if (!fromReload && player.server.isSingleplayer() && OrbitManager.isPreJoinHeightCheckHandled()) {
            return;
        }
        var warnings = OrbitManager.getHeightWarnings();
        if (warnings.isEmpty()) {
            return;
        }
        MinecraftServer server = player.server;
        if (!server.isSingleplayerOwner(player.getGameProfile()) && !player.hasPermissions(2)) {
            return;
        }
        HeightWarningS2CPayload.sendTo(player, warnings);
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            UUID playerId = player.getGameProfile().getId();
            // сбрасываем игрока из трекеров кораблей, чтобы после смены мира ему заново ушел полный синк
            for (ServerSubLevel ssl : PlotLifecycleHelper.getAllShips(player.server)) {
                ssl.getTrackingPlayers().remove(playerId);
            }

            PacketDistributor.sendToPlayer(player, OrbitSyncPayload.create(player.server));
            PlanetFrameSyncPayload.sendTo(player);
            FlagWaypointManager.onPlayerChangedDimension(player);
        }
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        OrbitCommand.register(event.getDispatcher());
        FlagWaypointCommand.register(event.getDispatcher());
    }

    @SubscribeEvent
    public static void onServerStarting(ServerStartingEvent event) {
        serverRunning = true;
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        serverRunning = true;
        // порядок важен: сперва задаем сид орбит, потом уже грузим сохраненное время
        OrbitManager.resetSession(true);
        OrbitManager.setVisualSeed(OrbitSyncPayload.visualSeed(event.getServer()));
        OrbitManager.recomputeResolvedHeights(event.getServer());
        for (OrbitManager.HeightWarning w : OrbitManager.getHeightWarnings()) {
            AdAstranauticsMod.LOGGER.warn(
                    "[AdAstranautics] Space transition height for '{}' ({}) is too low for world max Y ({}); adjusted to {}.",
                    w.planetName(), w.configuredExit(), w.maxBuildHeight(), w.autoAdaptedExit()
            );
        }
        OrbitSavedData.get(event.getServer().overworld());
        PlotLifecycleHelper.syncAllShips(event.getServer());
        ServerLevel space = event.getServer().getLevel(SpaceUtil.SPACE);
        if (space != null) {
            SpaceShipSavedData.get(space).restoreSpaceShips(event.getServer(), space);
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof Level level && !level.isClientSide()) {
            OxygenFieldManager.onLevelUnload(level);
            GravityFieldManager.onLevelUnload(level);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        MinecraftServer server = event.getServer();
        if (server == null) {
            return;
        }
        if (server.overworld() != null) {
            OrbitSavedData.get(server.overworld()).setDirty();
        }
        ServerLevel space = server.getLevel(SpaceUtil.SPACE);
        if (space != null) {
            SpaceShipSavedData.get(space).syncFromSpaceLevel(space);
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        SharedPlotOccupancy.cleanUp();
        PlayerTeleportHandler.cleanUp();
        ShipTeleportHandler.cleanUp();
        PlanetApproach.cleanUp();
        ShipMobDragHandler.cleanUp();
        MovementWarden.cleanUp();
        PhysicsStaffTracker.cleanUp();
        DormantShips.cleanUp();
        OrbitalMechanics.cleanUp();
        com.ad_astranautics.core.orbit.OrbitalStationLaunchHelper.cleanUp();
        FlagWaypointManager.cleanUp();
        OxygenFieldManager.cleanUp();
        GravityFieldManager.cleanUp();
        CorePhysicsBridge.cleanUp();
        SpaceRegionCache.clearCache();
        PlanetTransitionReloader.clearOverrides();
        OrbitManager.clearPendingPreJoinChatMessage();
        OrbitManager.resetSession();
        serverRunning = false;
    }
}
