package com.ad_astranautics.core.network;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

@EventBusSubscriber(modid = "ad_astranautics", bus = EventBusSubscriber.Bus.MOD)
public class NetworkHandler {

    @SubscribeEvent
    public static void register(final RegisterPayloadHandlersEvent event) {
        final PayloadRegistrar registrar = event.registrar("ad_astranautics");
        registrar.playToClient(
                OrbitSyncPayload.ID,
                OrbitSyncPayload.CODEC,
                OrbitSyncPayload::handleData
        );
        registrar.playToClient(
                PlanetConfigSyncPayload.ID,
                PlanetConfigSyncPayload.CODEC,
                PlanetConfigSyncPayload::handleData
        );
        registrar.playToClient(
                PlanetFrameSyncPayload.ID,
                PlanetFrameSyncPayload.CODEC,
                PlanetFrameSyncPayload::handleData
        );
        registrar.playToClient(
                OpenFlagWaypointS2CPayload.ID,
                OpenFlagWaypointS2CPayload.CODEC,
                OpenFlagWaypointS2CPayload::handleData
        );
        registrar.playToClient(
                FlagWaypointSyncS2CPayload.ID,
                FlagWaypointSyncS2CPayload.CODEC,
                FlagWaypointSyncS2CPayload::handleData
        );
        registrar.playToClient(
                OrbitalNoticePayload.ID,
                OrbitalNoticePayload.CODEC,
                OrbitalNoticePayload::handleData
        );
        registrar.playToClient(
                HeightWarningS2CPayload.ID,
                HeightWarningS2CPayload.CODEC,
                HeightWarningS2CPayload::handleData
        );
        registrar.playToServer(
                ResolveHeightMismatchC2SPayload.ID,
                ResolveHeightMismatchC2SPayload.CODEC,
                ResolveHeightMismatchC2SPayload::handleData
        );
        registrar.playToServer(
                SaveFlagWaypointC2SPayload.ID,
                SaveFlagWaypointC2SPayload.CODEC,
                SaveFlagWaypointC2SPayload::handleData
        );
        registrar.playToServer(
                SaveFlagItemC2SPayload.ID,
                SaveFlagItemC2SPayload.CODEC,
                SaveFlagItemC2SPayload::handleData
        );
        registrar.playToServer(
                ShareFlagWaypointC2SPayload.ID,
                ShareFlagWaypointC2SPayload.CODEC,
                ShareFlagWaypointC2SPayload::handleData
        );
        registrar.playToServer(
                LaunchOrbitalStationC2SPayload.ID,
                LaunchOrbitalStationC2SPayload.CODEC,
                LaunchOrbitalStationC2SPayload::handleData
        );
    }
}
