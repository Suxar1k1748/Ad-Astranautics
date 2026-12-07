package com.ad_astranautics.fixes.mixin.worldheight;

import net.minecraft.core.Holder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Holder.Reference.class)
public interface HolderReferenceAccessor<T> {

    @Invoker("bindValue")
    void ad_astranautics$bindValue(T value);
}
