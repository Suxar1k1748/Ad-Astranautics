package com.ad_astranautics.core.world;

import it.unimi.dsi.fastutil.longs.Long2BooleanLinkedOpenHashMap;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

public final class SpaceRegionCache {

    private static final int MAX_CACHE_SIZE_PER_FOLDER = 4096;
    private static final Map<Path, Long2BooleanLinkedOpenHashMap> FOLDER_CACHES = new HashMap<>();

    private SpaceRegionCache() {}

    public static long packRegionPos(int regX, int regZ) {
        return (((long) regX) << 32) | (regZ & 0xFFFFFFFFL);
    }

    private static Path normalizeFolder(Path folder) {
        return folder.toAbsolutePath().normalize();
    }

    public static boolean regionFileExists(Path folder, int regX, int regZ) {
        if (folder == null) return false;
        Path normFolder = normalizeFolder(folder);
        long key = packRegionPos(regX, regZ);
        synchronized (FOLDER_CACHES) {
            Long2BooleanLinkedOpenHashMap cache = FOLDER_CACHES.get(normFolder);
            if (cache != null && cache.containsKey(key)) {
                return cache.get(key);
            }
        }

        try {
            Path path = normFolder.resolve("r." + regX + "." + regZ + ".mca");
            boolean exists = Files.exists(path);

            synchronized (FOLDER_CACHES) {
                Long2BooleanLinkedOpenHashMap cache = FOLDER_CACHES.computeIfAbsent(normFolder, k -> new Long2BooleanLinkedOpenHashMap());
                if (cache.size() >= MAX_CACHE_SIZE_PER_FOLDER) {
                    cache.removeFirstBoolean();
                }
                cache.put(key, exists);
            }
            return exists;
        } catch (SecurityException | java.nio.file.InvalidPathException e) {
            return false;
        }
    }

    public static void recordRegionExists(Path folder, int regX, int regZ) {
        if (folder == null) return;
        Path normFolder = normalizeFolder(folder);
        long key = packRegionPos(regX, regZ);
        synchronized (FOLDER_CACHES) {
            Long2BooleanLinkedOpenHashMap cache = FOLDER_CACHES.computeIfAbsent(normFolder, k -> new Long2BooleanLinkedOpenHashMap());
            if (cache.size() >= MAX_CACHE_SIZE_PER_FOLDER) {
                cache.removeFirstBoolean();
            }
            cache.put(key, true);
        }
    }

    public static void clearCache() {
        synchronized (FOLDER_CACHES) {
            FOLDER_CACHES.clear();
        }
    }
}
