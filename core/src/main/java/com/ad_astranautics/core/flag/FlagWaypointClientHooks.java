package com.ad_astranautics.core.flag;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

public final class FlagWaypointClientHooks {

    @FunctionalInterface
    public interface ScreenOpener {
        void open(
                UUID waypointId,
                ResourceKey<Level> storageDim,
                BlockPos upperPos,
                String blockId,
                int colorRgb,
                String name,
                int maxDistance,
                boolean existingWaypoint,
                boolean inviteOpen,
                boolean itemMode,
                int handOrdinal,
                List<ResourceLocation> availableDimensions,
                List<ResourceLocation> visibleDimensions
        );
    }

    @Nullable
    private static volatile ScreenOpener screenOpener;

    private FlagWaypointClientHooks() {}

    public static void registerScreenOpener(ScreenOpener opener) {
        screenOpener = opener;
    }

    public static void openScreen(
            UUID waypointId,
            ResourceKey<Level> storageDim,
            BlockPos upperPos,
            String blockId,
            int colorRgb,
            String name,
            int maxDistance,
            boolean existingWaypoint,
            boolean inviteOpen,
            boolean itemMode,
            int handOrdinal,
            List<ResourceLocation> availableDimensions,
            List<ResourceLocation> visibleDimensions
    ) {
        ScreenOpener opener = screenOpener;
        if (opener != null) {
            opener.open(waypointId, storageDim, upperPos, blockId, colorRgb, name, maxDistance, existingWaypoint, inviteOpen, itemMode, handOrdinal, availableDimensions, visibleDimensions);
        }
    }
}
