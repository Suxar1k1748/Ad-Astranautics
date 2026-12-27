package com.ad_astranautics.core.sable.plot;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;

public final class PlotGridConstants {

    private PlotGridConstants() {}

    public static final int LOG_PLOT_SIZE = 7;
    public static final int LOG_GRID_SIDE = 7;
    public static final int GRID_SIDE_LENGTH = 1 << LOG_GRID_SIDE;
    public static final int TOTAL_PLOT_SLOTS = GRID_SIDE_LENGTH * GRID_SIDE_LENGTH;

    // охранная зона вокруг сетки плотов чтобы соседние чанки не генерились как обычный мир
    public static final int PLOT_ZONE_MARGIN_CHUNKS = 4096;

    // сетка плотов лежит на 20480000..20742143, охранная зона до 20807679, SoftWorldEdge держит мир до 20200000
    public static final int PLOT_GRID_ORIGIN = 10_000;
    public static final int PLOT_GRID_MIN_CHUNK = PLOT_GRID_ORIGIN << LOG_PLOT_SIZE;
    public static final int PLOT_GRID_MAX_CHUNK = PLOT_GRID_MIN_CHUNK + (1 << (LOG_PLOT_SIZE + LOG_GRID_SIDE)) - 1;

    public static final int PLOT_ZONE_MIN_CHUNK = PLOT_GRID_MIN_CHUNK - PLOT_ZONE_MARGIN_CHUNKS;
    public static final int PLOT_ZONE_MAX_CHUNK = PLOT_GRID_MAX_CHUNK + PLOT_ZONE_MARGIN_CHUNKS;

    public static final int PLOT_ZONE_MIN_BLOCK = PLOT_ZONE_MIN_CHUNK << 4;
    public static final int PLOT_ZONE_MAX_BLOCK = (PLOT_ZONE_MAX_CHUNK << 4) + 15;

    static {
        if (SubLevelContainer.DEFAULT_ORIGIN != PLOT_GRID_ORIGIN
                || SubLevelContainer.DEFAULT_LOG_PLOT_SIZE != LOG_PLOT_SIZE
                || SubLevelContainer.DEFAULT_LOG_SIZE_LENGTH != LOG_GRID_SIDE) {
            throw new IllegalStateException("Sable's plot grid layout changed: update PlotGridConstants");
        }
    }

    public static boolean isPlotGridChunk(int chunkX, int chunkZ) {
        return chunkX >= PLOT_ZONE_MIN_CHUNK && chunkX <= PLOT_ZONE_MAX_CHUNK
                && chunkZ >= PLOT_ZONE_MIN_CHUNK && chunkZ <= PLOT_ZONE_MAX_CHUNK;
    }

    public static boolean isPlotGridBlock(double x, double z) {
        return isPlotGridChunk((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4);
    }

    public static boolean intersectsPlotZone(double minX, double minZ, double maxX, double maxZ) {
        return maxX >= PLOT_ZONE_MIN_BLOCK && minX <= PLOT_ZONE_MAX_BLOCK
                && maxZ >= PLOT_ZONE_MIN_BLOCK && minZ <= PLOT_ZONE_MAX_BLOCK;
    }

    // отличает неинициализированную точку 0,0,0 от реальной точки вращения внутри плота
    public static final double MIN_ROTATION_POINT_LEN_SQ = 1000.0;

    public static final double MAX_ROTATION_POINT_OFFSET = 5000.0;
    public static final double MAX_ROTATION_POINT_OFFSET_SQ = MAX_ROTATION_POINT_OFFSET * MAX_ROTATION_POINT_OFFSET;
}
