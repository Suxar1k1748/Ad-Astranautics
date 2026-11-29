package com.ad_astranautics.core.util;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class PhysicsStaffTracker {

    private static final Map<UUID, Long> DRAGGED_SUBLEVELS = new ConcurrentHashMap<>();

    public static boolean isSubLevelBeingDragged(UUID subLevelId) {
        if (subLevelId == null) return false;
        Long lastTime = DRAGGED_SUBLEVELS.get(subLevelId);
        if (lastTime == null) return false;
        if (System.currentTimeMillis() - lastTime > 600L) {
            DRAGGED_SUBLEVELS.remove(subLevelId);
            return false;
        }
        return true;
    }

    public static void track(UUID subLevelId) {
        if (subLevelId != null) {
            DRAGGED_SUBLEVELS.put(subLevelId, System.currentTimeMillis());
        }
    }

    public static void untrack(UUID subLevelId) {
        if (subLevelId != null) {
            DRAGGED_SUBLEVELS.remove(subLevelId);
        }
    }

    public static void cleanUp() {
        DRAGGED_SUBLEVELS.clear();
    }
}

