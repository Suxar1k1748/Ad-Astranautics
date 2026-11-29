package com.ad_astranautics.core.event;

import com.ad_astranautics.core.orbit.OrbitManager;
import com.ad_astranautics.core.network.OrbitSyncPayload;
import com.ad_astranautics.core.network.PlanetFrameSyncPayload;
import com.ad_astranautics.core.command.OrbitCommand;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.minecraft.server.level.ServerPlayer;
import com.ad_astranautics.core.orbit.OrbitSavedData;
import com.ad_astranautics.core.CorePhysicsBridge;
import com.ad_astranautics.core.command.SpaceCommands;
import com.ad_astranautics.core.diagnostics.SpaceDiagnostics;
import com.ad_astranautics.core.flag.FlagWaypointCommand;
import com.ad_astranautics.core.flag.FlagWaypointManager;
import com.ad_astranautics.core.gravity.GravityFieldManager;
import com.ad_astranautics.core.oxygen.OxygenFieldManager;
import com.ad_astranautics.core.sable.shipyard.ShipyardLifecycleHelper;
import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import com.ad_astranautics.core.server.MovementWarden;
import com.ad_astranautics.core.server.PlanetApproach;
import com.ad_astranautics.core.server.PlayerTeleportHandler;
import com.ad_astranautics.core.server.ShipMobDragHandler;
import com.ad_astranautics.core.server.ShipTeleportHandler;
import com.ad_astranautics.core.space.DormantShips;
import com.ad_astranautics.core.space.SoftWorldEdge;
import com.ad_astranautics.core.util.PhysicsStaffTracker;
import com.ad_astranautics.core.world.SpaceRegionCache;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

@EventBusSubscriber(modid = "ad_astranautics")
public class OrbitEventHandler {

    @SubscribeEvent
    public static void onServerTickPre(ServerTickEvent.Pre event) {
        SpaceDiagnostics.beginServerTick();
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        try {
            SpaceDiagnostics.setServerPhase("OrbitManager.tick");
            OrbitManager.tick();

            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            if (server != null) {
                boolean diagnostics = SpaceDiagnostics.isEnabled();
                SpaceDiagnostics.setServerPhase("ShipyardManager.tick");
                long t0 = diagnostics ? System.nanoTime() : 0L;
                ShipyardManager.tick(server);
                long t1 = diagnostics ? System.nanoTime() : 0L;
                SpaceDiagnostics.setServerPhase("DormantShips/SoftWorldEdge.tick");
                DormantShips.tick(server);
                SoftWorldEdge.tick(server);
                FlagWaypointManager.tick(server);
                long t2 = diagnostics ? System.nanoTime() : 0L;
                if (diagnostics) {
                    SpaceDiagnostics.setServerPhase("SpaceDiagnostics.tick");
                    SpaceDiagnostics.tick(server, t1 - t0, t2 - t1);
                }

                if (server.getTickCount() % 20 == 0) {
                    OrbitSavedData.get(server.overworld()).setDirty();
                }

                if (server.getTickCount() % 200 == 0) {
                    PacketDistributor.sendToAllPlayers(OrbitSyncPayload.create(server));
                }
            }
        } finally {
            SpaceDiagnostics.endServerTick();
        }
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            FlagWaypointManager.onPlayerLoggedOut(player);
        }
        if (event.getEntity() != null && SpaceDiagnostics.isEnabled()) {
            SpaceDiagnostics.onPlayerLoggedOut(event.getEntity().getUUID());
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
            if (SpaceDiagnostics.isEnabled()) {
                SpaceDiagnostics.logTeleport(
                        "DIMENSION_CHANGE",
                        null,
                        event.getFrom().location(),
                        event.getTo().location(),
                        player.position(),
                        "Player=" + player.getScoreboardName()
                );
            }

            // сбрасываем игрока из трекеров кораблей, чтобы после смены мира ему заново ушел полный синк
            for (ServerSubLevel ssl : ShipyardManager.getRegisteredShips()) {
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
        SpaceCommands.register(event.getDispatcher(), event.getBuildContext());
        FlagWaypointCommand.register(event.getDispatcher());
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        // порядок важен: сперва задаем сид орбит, потом уже грузим сохраненное время
        OrbitManager.resetSession();
        OrbitManager.setVisualSeed(OrbitSyncPayload.visualSeed(event.getServer()));
        OrbitSavedData.get(event.getServer().overworld());
        ShipyardManager.syncAllShips(event.getServer());
        ShipyardManager.restoreSpaceShips(event.getServer());
        SpaceDiagnostics.onServerStarted();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof Level level) {
            OxygenFieldManager.onLevelUnload(level);
            GravityFieldManager.onLevelUnload(level);
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        ShipyardManager.cleanUp();
        ShipyardLifecycleHelper.cleanUp();
        PlayerTeleportHandler.cleanUp();
        ShipTeleportHandler.cleanUp();
        PlanetApproach.cleanUp();
        ShipMobDragHandler.cleanUp();
        MovementWarden.cleanUp();
        PhysicsStaffTracker.cleanUp();
        DormantShips.cleanUp();
        CorePhysicsBridge.cleanUp();
        OxygenFieldManager.cleanUp();
        GravityFieldManager.cleanUp();
        SpaceDiagnostics.cleanUp();
        FlagWaypointManager.cleanUp();
        SpaceRegionCache.clearCache();
        OrbitManager.resetSession();
    }
}
