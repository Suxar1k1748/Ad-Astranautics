package com.ad_astranautics.fixes.mixin.worldheight;

import it.unimi.dsi.fastutil.objects.Reference2IntMap;
import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.resources.ResourceKey;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

@Mixin(MappedRegistry.class)
public interface MappedRegistryAccessor<T> {

    @Accessor("toId")
    Reference2IntMap<T> ad_astranautics$getToId();

    @Accessor("byValue")
    Map<T, Holder.Reference<T>> ad_astranautics$getByValue();

    @Accessor("registrationInfos")
    Map<ResourceKey<T>, RegistrationInfo> ad_astranautics$getRegistrationInfos();
}
