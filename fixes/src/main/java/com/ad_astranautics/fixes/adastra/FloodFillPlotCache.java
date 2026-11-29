package com.ad_astranautics.fixes.adastra;

import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import org.joml.Vector3d;

import java.lang.ref.WeakReference;

public final class FloodFillPlotCache {
    public static final ThreadLocal<FloodFillPlotCache> CACHE = ThreadLocal.withInitial(FloodFillPlotCache::new);
    private static final WeakReference<MinecraftServer> EMPTY_SERVER = new WeakReference<>(null);
    private static final WeakReference<Level> EMPTY_LEVEL = new WeakReference<>(null);
    private static final WeakReference<ServerSubLevel> EMPTY_SUBLEVEL = new WeakReference<>(null);

    public long lastChunkKey = Long.MIN_VALUE;
    public WeakReference<MinecraftServer> cachedServerRef = EMPTY_SERVER;
    public WeakReference<Level> cachedGameplayLevelRef = EMPTY_LEVEL;
    public WeakReference<ServerSubLevel> cachedSubLevelRef = EMPTY_SUBLEVEL;
    public boolean isSpaceOrShipyard = false;
    public final Vector3d tempPos = new Vector3d();
    public final BlockPos.MutableBlockPos tempBlockPos = new BlockPos.MutableBlockPos();
}
