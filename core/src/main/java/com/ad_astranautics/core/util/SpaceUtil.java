package com.ad_astranautics.core.util;

import com.ad_astranautics.core.sable.shipyard.ShipyardConstants;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import earth.terrarium.adastra.api.planets.PlanetApi;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

public class SpaceUtil {

    public static final ResourceLocation SPACE_ID = ResourceLocation.fromNamespaceAndPath("ad_astranautics", "space");

    public static final ResourceKey<Level> SPACE =
            ResourceKey.create(Registries.DIMENSION, SPACE_ID);

    public static final double SOFT_EDGE_START = 20_000_000.0;

    public static final double SOFT_EDGE_DEPTH = 200_000.0;

    static {
        double plotZone = ShipyardConstants.PLOT_ZONE_MIN_BLOCK;
        // тикеты чанков у края границы задевают еще ~20 чанков наружу
        if (SOFT_EDGE_START + SOFT_EDGE_DEPTH + 20 * 16 > plotZone) {
            throw new IllegalStateException("Soft edge of the world reaches Sable's plot zone at " + plotZone);
        }
    }

    // только глубокий космос ad_astranautics:space, орбиты Ad Astra сюда не входят
    public static boolean isSpaceLevel(Level level) {
        return level != null && SPACE_ID.equals(level.dimension().location());
    }

    public static boolean isSpaceOrOrbitLevel(Level level) {
        if (level == null) {
            return false;
        }
        if (isSpaceLevel(level)) {
            return true;
        }
        ResourceLocation dim = level.dimension().location();
        if ("ad_astra".equals(dim.getNamespace()) && dim.getPath().endsWith("_orbit")) {
            return true;
        }
        return PlanetApi.API.isSpace(level);
    }

    public static boolean isSablePlotChunk(Level level, int chunkX, int chunkZ) {
        if (level == null) return false;
        SubLevelContainer container = SubLevelContainer.getContainer(level);
        return container != null && container.inBounds(chunkX, chunkZ);
    }

    public static boolean isSablePlotChunk(Level level, ChunkPos pos) {
        return pos != null && isSablePlotChunk(level, pos.x, pos.z);
    }

    public static boolean isSablePlotChunk(Level level, BlockPos pos) {
        return pos != null && isSablePlotChunk(level, pos.getX() >> 4, pos.getZ() >> 4);
    }
}
