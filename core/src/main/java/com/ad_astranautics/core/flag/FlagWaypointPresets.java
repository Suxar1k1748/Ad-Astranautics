package com.ad_astranautics.core.flag;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class FlagWaypointPresets {

    public static final int[] DISTANCES = {
            0, 100, 500, 1000, 1500, 2000, 3000, 5000, 10000, 25000, 50000, -1
    };

    public static final int DEFAULT_SUGGESTED_DISTANCE = 1000;
    public static final int MAX_NAME_LENGTH = 36;

    private FlagWaypointPresets() {}

    public static int indexForDistance(int distance) {
        if (distance < 0) {
            return DISTANCES.length - 1;
        }
        if (distance == 0) {
            return 0;
        }
        int bestIdx = 1;
        int bestDiff = Integer.MAX_VALUE;
        for (int i = 1; i < DISTANCES.length - 1; i++) {
            int diff = Math.abs(DISTANCES[i] - distance);
            if (diff < bestDiff) {
                bestDiff = diff;
                bestIdx = i;
            }
        }
        return bestIdx;
    }

    public static int distanceAt(int index) {
        int clamped = Math.max(0, Math.min(index, DISTANCES.length - 1));
        return DISTANCES[clamped];
    }

    public static int normalizeDistance(int maxDistance) {
        if (maxDistance < 0) return -1;
        if (maxDistance == 0) return 0;
        return Math.min(maxDistance, 1_000_000);
    }

    public static boolean isEnabled(int maxDistance) {
        return maxDistance != 0;
    }

    public static boolean isInfinite(int maxDistance) {
        return maxDistance < 0;
    }

    public static Component formatPresetLabel(int maxDistance) {
        if (maxDistance == 0) {
            return Component.translatable("ad_astranautics.flag_waypoint.distance.off");
        }
        if (maxDistance < 0) {
            return Component.translatable("ad_astranautics.flag_waypoint.distance.infinite");
        }
        return Component.translatable("ad_astranautics.flag_waypoint.distance.blocks", maxDistance);
    }

    public static String formatLiveDistance(double blocks) {
        if (blocks >= 10000.0) {
            return String.format("%.1f km", blocks / 1000.0);
        }
        if (blocks >= 1000.0) {
            return String.format("%.2f km", blocks / 1000.0);
        }
        return Math.round(blocks) + " m";
    }

    public static List<ResourceLocation> collectServerDimensions(MinecraftServer server) {
        if (server == null) return List.of();
        List<ResourceLocation> dims = new ArrayList<>();
        for (ResourceKey<Level> key : server.levelKeys()) {
            dims.add(key.location());
        }
        dims.sort(Comparator
                .comparingInt((ResourceLocation id) -> {
                    String s = id.toString();
                    if ("minecraft:overworld".equals(s)) return 0;
                    if ("ad_astranautics:space".equals(s)) return 1;
                    return id.getPath().endsWith("_orbit") ? 3 : 2;
                })
                .thenComparing(ResourceLocation::toString));
        return dims;
    }
}
