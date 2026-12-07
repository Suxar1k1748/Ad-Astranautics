package com.ad_astranautics.core.event;

import com.ad_astranautics.core.CorePhysicsBridge;
import com.ad_astranautics.core.command.OrbitCommand;
import com.ad_astranautics.core.flag.FlagWaypointCommand;
import com.ad_astranautics.core.flag.FlagWaypointManager;
import com.ad_astranautics.core.gravity.GravityFieldManager;
import com.ad_astranautics.core.network.OrbitSyncPayload;
import com.ad_astranautics.core.network.PlanetFrameSyncPayload;
import com.ad_astranautics.core.orbit.OrbitManager;
import com.ad_astranautics.core.orbit.OrbitSavedData;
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
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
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
    public static void onServerTick(ServerTickEvent.Post event) {
        OrbitManager.tick();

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
            FlagWaypointManager.onPlayerLoggedOut(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            PacketDistributor.sendToPlayer(player, OrbitSyncPayload.create(player.server));
            PlanetFrameSyncPayload.sendTo(player);
            FlagWaypointManager.onPlayerLoggedIn(player);
        }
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
        OrbitManager.resetSession();
        OrbitManager.setVisualSeed(OrbitSyncPayload.visualSeed(event.getServer()));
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
        FlagWaypointManager.cleanUp();
        OxygenFieldManager.cleanUp();
        GravityFieldManager.cleanUp();
        CorePhysicsBridge.cleanUp();
        SpaceRegionCache.clearCache();
        OrbitManager.resetSession();
        serverRunning = false;
    }
}
