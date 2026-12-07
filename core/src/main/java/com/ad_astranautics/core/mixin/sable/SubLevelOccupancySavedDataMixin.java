package com.ad_astranautics.core.mixin.sable;

import com.ad_astranautics.core.sable.plot.SharedPlotOccupancy;
import com.llamalad7.mixinextras.sugar.Local;
import dev.ryanhcode.sable.sublevel.storage.SubLevelOccupancySavedData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.BitSet;

@Mixin(value = SubLevelOccupancySavedData.class, remap = false)
public abstract class SubLevelOccupancySavedDataMixin {

    @Inject(
            method = "load",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/BitSet;or(Ljava/util/BitSet;)V",
                    shift = At.Shift.AFTER
            )
    )
    private static void ad_astranautics$mergeIntoGlobalOccupancy(
            ServerLevel level,
            CompoundTag tag,
            CallbackInfoReturnable<SubLevelOccupancySavedData> cir,
            @Local(ordinal = 0) BitSet loadedOccupancy
    ) {
        SharedPlotOccupancy.mergeFrom(loadedOccupancy);
    }
}
