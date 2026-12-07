package com.ad_astranautics.core.mixin.sable;

import dev.ryanhcode.sable.api.physics.mass.MergedMassTracker;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = ServerSubLevel.class, remap = false)
public interface ServerSubLevelAccessor {

    @Accessor("massTracker")
    void ad_astranautics$setMassTracker(MergedMassTracker massTracker);
}
