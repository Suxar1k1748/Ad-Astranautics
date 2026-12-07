package com.ad_astranautics.fixes.c2me;

import com.ad_astranautics.core.mixin.world.ChunkMapAccessor;
import com.ad_astranautics.core.util.SpaceUtil;
import com.ad_astranautics.fixes.CompatReflection;
import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.Long2ReferenceLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import org.slf4j.Logger;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

public final class C2meNoTickCompatHelper {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<Object> TRACKED_LOADERS =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    private static volatile boolean fieldsResolved;
    private static Field tacsField;
    private static Field iteratorsField;
    private static Field managedChunksField;
    private static Method clearTicketsMethod;

    private static volatile boolean chunkSystemResolved;
    private static Class<?> chunkSystemAccessInterface;
    private static Method getTheChunkSystemMethod;
    private static Method itemCountMethod;

    private C2meNoTickCompatHelper() {
    }

    public record LoaderStats(int managedChunks, int activeIterators) {}

    public static void trackLoader(Object playerNoTickLoader) {
        if (playerNoTickLoader != null) {
            TRACKED_LOADERS.add(playerNoTickLoader);
        }
    }

    public static LoaderStats getLoaderStats(ServerLevel targetLevel) {
        if (targetLevel == null) {
            return new LoaderStats(0, 0);
        }
        Object[] loaders;
        synchronized (TRACKED_LOADERS) {
            loaders = TRACKED_LOADERS.toArray();
        }
        for (Object loader : loaders) {
            if (loader == null) {
                continue;
            }
            ensureResolved(loader);
            if (tacsField == null) {
                continue;
            }
            try {
                Object tacs = tacsField.get(loader);
                if (tacs instanceof ChunkMapAccessor accessor && accessor.ad_astranautics$getLevel() == targetLevel) {
                    int managed = 0;
                    int iterators = 0;
                    if (managedChunksField != null && managedChunksField.get(loader) instanceof LongSet set) {
                        managed = set.size();
                    }
                    if (iteratorsField != null && iteratorsField.get(loader) instanceof Long2ReferenceLinkedOpenHashMap<?> map) {
                        iterators = map.size();
                    }
                    return new LoaderStats(managed, iterators);
                }
            } catch (Throwable ignored) {
            }
        }
        return new LoaderStats(-1, -1);
    }

    public static int getChunkSystemItemCount(ChunkMap chunkMap) {
        if (chunkMap == null) {
            return -1;
        }
        ensureChunkSystemResolved();
        if (chunkSystemAccessInterface == null || !chunkSystemAccessInterface.isInstance(chunkMap)) {
            return -1;
        }
        try {
            Object system = getTheChunkSystemMethod.invoke(chunkMap);
            if (system != null && itemCountMethod != null) {
                return (Integer) itemCountMethod.invoke(system);
            }
        } catch (Throwable ignored) {
        }
        return -1;
    }

    private static void ensureChunkSystemResolved() {
        if (chunkSystemResolved) {
            return;
        }
        synchronized (C2meNoTickCompatHelper.class) {
            if (chunkSystemResolved) {
                return;
            }
            try {
                Class<?> accessCls = Class.forName("com.ishland.c2me.rewrites.chunksystem.common.ducks.IChunkSystemAccess");
                Method getSystem = accessCls.getMethod("c2me$getTheChunkSystem");
                Class<?> sysCls = Class.forName("com.ishland.c2me.rewrites.chunksystem.common.TheChunkSystem");
                Method itemCount = sysCls.getMethod("itemCount");
                chunkSystemAccessInterface = accessCls;
                getTheChunkSystemMethod = getSystem;
                itemCountMethod = itemCount;
            } catch (Throwable ignored) {
                chunkSystemAccessInterface = null;
            } finally {
                chunkSystemResolved = true;
            }
        }
    }

    public static boolean isSpaceLoader(Object playerNoTickLoader) {
        trackLoader(playerNoTickLoader);
        ensureResolved(playerNoTickLoader);
        if (tacsField == null) {
            return false;
        }
        try {
            Object tacs = tacsField.get(playerNoTickLoader);
            if (tacs instanceof ChunkMapAccessor accessor) {
                ServerLevel level = accessor.ad_astranautics$getLevel();
                return level != null && SpaceUtil.isSpaceLevel(level);
            }
        } catch (Throwable t) {
            LOGGER.debug("Failed reading C2ME PlayerNoTickLoader.tacs", t);
        }
        return false;
    }

    public static void clearSpaceTicketsIfNeeded(Object playerNoTickLoader) {
        ensureResolved(playerNoTickLoader);
        try {
            if (iteratorsField != null
                    && iteratorsField.get(playerNoTickLoader) instanceof Long2ReferenceLinkedOpenHashMap<?> iterators
                    && !iterators.isEmpty()) {
                iterators.clear();
            }
            if (managedChunksField != null
                    && managedChunksField.get(playerNoTickLoader) instanceof LongSet managed
                    && !managed.isEmpty()
                    && clearTicketsMethod != null) {
                clearTicketsMethod.invoke(playerNoTickLoader);
            }
        } catch (Throwable t) {
            LOGGER.debug("Failed clearing C2ME Space tickets", t);
        }
    }

    private static void ensureResolved(Object loader) {
        if (fieldsResolved || loader == null) {
            return;
        }
        synchronized (C2meNoTickCompatHelper.class) {
            if (fieldsResolved) {
                return;
            }
            try {
                Class<?> cls = loader.getClass();
                tacsField = CompatReflection.findField(cls, "tacs", ChunkMap.class);
                iteratorsField = CompatReflection.findField(cls, "iterators", Long2ReferenceLinkedOpenHashMap.class);
                managedChunksField = CompatReflection.findField(cls, "managedChunks", LongSet.class);
                clearTicketsMethod = CompatReflection.findMethod(cls, "clearTickets");
                if (tacsField == null && iteratorsField == null && managedChunksField == null) {
                    LOGGER.warn("Unable to reflect C2ME PlayerNoTickLoader internals; Space C2ME guard partially disabled");
                }
            } catch (Throwable t) {
                LOGGER.warn("Unable to reflect C2ME PlayerNoTickLoader internals; Space C2ME guard partially disabled", t);
            } finally {
                fieldsResolved = true;
            }
        }
    }
}
