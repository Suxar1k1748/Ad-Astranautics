package com.ad_astranautics.core.sable.bridge;

import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;

import java.util.UUID;

public interface SubLevelContainerBridge {
    void ad_astranautics$insertSubLevel(ServerSubLevel subLevel, int localX, int localZ);
    void ad_astranautics$extractSubLevel(ServerSubLevel subLevel, int localX, int localZ);
    // отцепляем sublevel, но слот плота оставляем занятым чтобы новые плоты не налезли сверху
    void ad_astranautics$detachKeepingOccupancy(ServerSubLevel subLevel);
    void ad_astranautics$removeSubLevel(ServerSubLevel subLevel, int localX, int localZ);
    SubLevel ad_astranautics$getSubLevel(UUID uuid);
}
