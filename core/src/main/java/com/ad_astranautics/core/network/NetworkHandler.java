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
        registrar.playToServer(
                SaveFlagWaypointC2SPayload.ID,
                SaveFlagWaypointC2SPayload.CODEC,
                SaveFlagWaypointC2SPayload::handleData
        );
        registrar.playToServer(
                ShareFlagWaypointC2SPayload.ID,
                ShareFlagWaypointC2SPayload.CODEC,
                ShareFlagWaypointC2SPayload::handleData
        );
    }
}
