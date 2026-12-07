package com.ad_astranautics.fixes.freeterraforged;

import com.ad_astranautics.fixes.CompatReflection;
import com.mojang.logging.LogUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.RandomState;
import org.slf4j.Logger;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;

public final class FreeTerraForgedMemoryCompat {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int IDLE_KEEP_WHEN_ACTIVE = 8;

    private static final Map<Object, AtomicLong> TRACKED_POOLS =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static volatile boolean reflectionInit;
    private static Class<?> ftfRandomStateClass;
    private static Method generatorContextMethod;
    private static Field contextCacheField;
    private static Field contextGeneratorField;
    private static Field tileCacheInnerField;
    private static Field cacheMapField;
    private static Method expiringTimestampMethod;
    private static Method longMapRemoveIfMethod;
    private static Method longMapSizeMethod;
    private static Field tileGenCellPoolField;
    private static Field tileGenChunkPoolField;
    private static final ClassValue<Field[]> ARRAY_POOL_FIELDS = new ClassValue<>() {
        @Override
        protected Field[] computeValue(Class<?> poolClass) {
            try {
                Field listF = CompatReflection.findField(poolClass, "pool", List.class);
                Field lockF = CompatReflection.findField(poolClass, "lock", null);
                if (listF == null || lockF == null) {
                    LOGGER.warn("Unable to resolve ArrayPool fields on {}", poolClass.getName());
                    return new Field[0];
                }
                return new Field[] { listF, lockF };
            } catch (Throwable t) {
                LOGGER.warn("Unable to resolve ArrayPool fields on {}", poolClass.getName(), t);
                return new Field[0];
            }
        }
    };

    private FreeTerraForgedMemoryCompat() {
    }

    public static void registerArrayPool(Object pool) {
        if (pool != null) {
            TRACKED_POOLS.put(pool, new AtomicLong(System.currentTimeMillis()));
        }
    }

    public static void markPoolActive(Object pool) {
        if (pool == null) {
            return;
        }
        AtomicLong stamp = TRACKED_POOLS.get(pool);
        long now = System.currentTimeMillis();
        if (stamp != null) {
            stamp.lazySet(now);
        } else {
            TRACKED_POOLS.put(pool, new AtomicLong(now));
        }
    }

    public record PoolStats(int poolCount, int totalPooledArrays) {}

    public static PoolStats getPoolStats() {
        Object[] pools;
        synchronized (TRACKED_POOLS) {
            pools = TRACKED_POOLS.keySet().toArray();
        }
        int totalArrays = 0;
        for (Object pool : pools) {
            if (pool == null) {
                continue;
            }
            Field[] fields = ARRAY_POOL_FIELDS.get(pool.getClass());
            if (fields.length < 2) {
                continue;
            }
            try {
                Object lock = fields[1].get(pool);
                @SuppressWarnings("unchecked")
                List<Object> list = (List<Object>) fields[0].get(pool);
                if (lock != null && list != null) {
                    synchronized (lock) {
                        totalArrays += list.size();
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return new PoolStats(pools.length, totalArrays);
    }

    public static int getTileCacheSize(ServerLevel level) {
        if (level == null || !ensureReflection() || longMapSizeMethod == null) {
            return -1;
        }
        try {
            RandomState randomState = level.getChunkSource().randomState();
            if (ftfRandomStateClass != null && ftfRandomStateClass.isInstance(randomState)) {
                Object context = generatorContextMethod.invoke(randomState);
                if (context != null) {
                    Object tileCache = contextCacheField.get(context);
                    if (tileCache != null) {
                        Object innerCache = tileCacheInnerField.get(tileCache);
                        if (innerCache != null) {
                            Object longMap = cacheMapField.get(innerCache);
                            if (longMap != null) {
                                return (Integer) longMapSizeMethod.invoke(longMap);
                            }
                        }
                    }
                }
            }
        } catch (Throwable t) {
            LOGGER.debug("Failed inspecting FreeTerraForged TileCache for {}", level.dimension().location(), t);
        }
        return -1;
    }

    public static void clearTracking() {
        TRACKED_POOLS.clear();
    }

    public static int trimEmptyLevel(ServerLevel level, long nowMs, long tileMaxAgeMs) {
        int removed = 0;
        if (!ensureReflection()) {
            return 0;
        }
        try {
            RandomState randomState = level.getChunkSource().randomState();
            if (ftfRandomStateClass != null && ftfRandomStateClass.isInstance(randomState)) {
                Object context = generatorContextMethod.invoke(randomState);
                if (context != null) {
                    removed += trimGeneratorContext(context, nowMs - tileMaxAgeMs, 0);
                }
            }
        } catch (Throwable t) {
            LOGGER.debug("Failed trimming FreeTerraForged caches for {}", level.dimension().location(), t);
        }
        return removed;
    }

    public static int trimIdlePools(long nowMs, long idleThresholdMs, boolean anyDimensionHasPlayers) {
        int maxKeep = anyDimensionHasPlayers ? IDLE_KEEP_WHEN_ACTIVE : 0;
        int released = 0;
        Object[] pools;
        synchronized (TRACKED_POOLS) {
            pools = TRACKED_POOLS.keySet().toArray();
        }
        for (Object pool : pools) {
            AtomicLong stamp = TRACKED_POOLS.get(pool);
            long lastActive = stamp != null ? stamp.get() : 0L;
            if (!anyDimensionHasPlayers || (nowMs - lastActive) >= idleThresholdMs) {
                released += trimArrayPool(pool, maxKeep);
            }
        }
        return released;
    }

    public static void trimServerIfAllNonSpaceEmpty(MinecraftServer server, long nowMs) {
        boolean anyOccupied = false;
        for (ServerLevel level : server.getAllLevels()) {
            if (!level.players().isEmpty()) {
                anyOccupied = true;
                break;
            }
        }
        if (!anyOccupied) {
            trimIdlePools(nowMs, 0L, false);
        }
    }

    @SuppressWarnings("unchecked")
    private static int trimGeneratorContext(Object context, long expireBeforeMs, int maxPoolKeep) {
        int removed = 0;
        try {
            Object tileCache = contextCacheField.get(context);
            if (tileCache != null) {
                Object innerCache = tileCacheInnerField.get(tileCache);
                if (innerCache != null) {
                    Object longMap = cacheMapField.get(innerCache);
                    if (longMap != null) {
                        Predicate<Object> predicate = entry -> {
                            try {
                                return ((Long) expiringTimestampMethod.invoke(entry)) < expireBeforeMs;
                            } catch (Throwable t) {
                                return false;
                            }
                        };
                        removed += (Integer) longMapRemoveIfMethod.invoke(longMap, predicate);
                    }
                }
            }
            Object generator = contextGeneratorField.get(context);
            if (generator != null) {
                removed += trimArrayPool(tileGenCellPoolField.get(generator), maxPoolKeep);
                removed += trimArrayPool(tileGenChunkPoolField.get(generator), maxPoolKeep);
            }
        } catch (Throwable t) {
            LOGGER.debug("Failed trimming FreeTerraForged GeneratorContext", t);
        }
        return removed;
    }

    // чистим буфер строго под внутренним lock пула, иначе фоновая генерация словит гонку
    public static int trimArrayPool(Object pool, int maxKeep) {
        if (pool == null) {
            return 0;
        }
        Field[] fields = ARRAY_POOL_FIELDS.get(pool.getClass());
        if (fields.length < 2) {
            return 0;
        }
        try {
            Object lock = fields[1].get(pool);
            @SuppressWarnings("unchecked")
            List<Object> list = (List<Object>) fields[0].get(pool);
            if (lock == null || list == null) {
                return 0;
            }
            int removed = 0;
            synchronized (lock) {
                while (list.size() > maxKeep) {
                    list.remove(list.size() - 1);
                    removed++;
                }
            }
            return removed;
        } catch (Throwable t) {
            LOGGER.debug("Failed trimming ArrayPool", t);
            return 0;
        }
    }

    private static boolean ensureReflection() {
        if (reflectionInit) {
            return ftfRandomStateClass != null;
        }
        synchronized (FreeTerraForgedMemoryCompat.class) {
            if (reflectionInit) {
                return ftfRandomStateClass != null;
            }
            try {
                Class<?> ftfRs = Class.forName("etcodehome.freeterraforged.world.worldgen.FTFRandomState");
                Class<?> genCtxCls = Class.forName("etcodehome.freeterraforged.world.worldgen.GeneratorContext");
                Class<?> tileCacheCls = Class.forName("etcodehome.freeterraforged.world.worldgen.densityfunction.tile.TileCache");
                Class<?> cacheCls = Class.forName("etcodehome.freeterraforged.concurrent.cache.Cache");
                Class<?> expiringCls = Class.forName("etcodehome.freeterraforged.concurrent.cache.ExpiringEntry");
                Class<?> longMapCls = Class.forName("etcodehome.freeterraforged.concurrent.cache.map.LongMap");
                Class<?> tileGenCls = Class.forName("etcodehome.freeterraforged.world.worldgen.densityfunction.tile.generation.TileGenerator");
                Class<?> arrayPoolCls = Class.forName("etcodehome.freeterraforged.concurrent.pool.ArrayPool");

                generatorContextMethod = CompatReflection.findMethod(ftfRs, "generatorContext");
                contextCacheField = CompatReflection.findField(genCtxCls, "cache", tileCacheCls);
                contextGeneratorField = CompatReflection.findField(genCtxCls, "generator", tileGenCls);

                tileCacheInnerField = CompatReflection.findField(tileCacheCls, "cache", cacheCls);
                cacheMapField = CompatReflection.findField(cacheCls, "map", longMapCls);
                expiringTimestampMethod = CompatReflection.findMethod(expiringCls, "getTimestamp");
                longMapRemoveIfMethod = CompatReflection.findMethod(longMapCls, "removeIf", Predicate.class);
                longMapSizeMethod = CompatReflection.findMethod(longMapCls, "size");

                tileGenCellPoolField = CompatReflection.findField(tileGenCls, "cellPool", null);
                tileGenChunkPoolField = CompatReflection.findField(tileGenCls, "chunkPool", null);

                if (generatorContextMethod == null || contextCacheField == null || contextGeneratorField == null
                        || tileCacheInnerField == null || cacheMapField == null || expiringTimestampMethod == null
                        || longMapRemoveIfMethod == null || longMapSizeMethod == null
                        || tileGenCellPoolField == null || tileGenChunkPoolField == null) {
                    LOGGER.warn("FreeTerraForged memory layout changed; disabling FTF memory compat safely");
                    ftfRandomStateClass = null;
                } else {
                    ftfRandomStateClass = ftfRs;
                }
            } catch (ClassNotFoundException ignored) {
                ftfRandomStateClass = null;
            } catch (Throwable t) {
                LOGGER.warn("Unable to initialize FreeTerraForged memory compat reflection", t);
                ftfRandomStateClass = null;
            } finally {
                reflectionInit = true;
            }
            return ftfRandomStateClass != null;
        }
    }
}
