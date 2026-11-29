package com.ad_astranautics.core.mixin.sable;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelTrackingSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.List;

@Mixin(value = SubLevelTrackingSystem.class, remap = false)
public interface SubLevelTrackingSystemAccessor {

    @Accessor("additionQueue")
    List<SubLevel> getAdditionQueue();

    @Accessor("interpolationTick")
    int getInterpolationTick();

    @Invoker("getSubLevelLong")
    static long invokeGetSubLevelLong(ServerSubLevel subLevel, SubLevelContainer subLevels) {
        throw new AssertionError();
    }
}
