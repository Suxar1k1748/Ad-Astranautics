package com.ad_astranautics.core.mixin.sable;

import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = ServerSubLevel.class, remap = false)
public interface ServerSubLevelAccessor {
    @Accessor("runtimeId")
    @Mutable
    void ad_astranautics$setRuntimeId(int runtimeId);
}
