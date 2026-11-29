package com.ad_astranautics.core.flag.client;

import com.ad_astranautics.core.AdAstranauticsConstants;
import com.ad_astranautics.core.flag.FlagWaypointView;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;

import java.util.Collections;
import java.util.List;

@EventBusSubscriber(modid = AdAstranauticsConstants.MODID, value = Dist.CLIENT)
public final class ClientFlagWaypoints {

    private static volatile List<FlagWaypointView> waypoints = Collections.emptyList();

    private ClientFlagWaypoints() {}

    public static void setWaypoints(List<FlagWaypointView> list) {
        waypoints = list != null ? List.copyOf(list) : Collections.emptyList();
    }

    public static List<FlagWaypointView> getWaypoints() {
        return waypoints;
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        waypoints = Collections.emptyList();
        FlagWaypointRenderer.clearCache();
    }
}
