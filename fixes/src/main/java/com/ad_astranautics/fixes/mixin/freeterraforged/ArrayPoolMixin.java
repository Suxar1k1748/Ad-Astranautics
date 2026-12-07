package com.ad_astranautics.fixes.mixin.freeterraforged;

import com.ad_astranautics.fixes.freeterraforged.FreeTerraForgedMemoryCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "etcodehome.freeterraforged.concurrent.pool.ArrayPool", remap = false)
public abstract class ArrayPoolMixin {

    @Inject(method = "<init>(ILjava/util/function/IntFunction;)V", at = @At("RETURN"), require = 0)
    private void ad_astranautics$trackArrayPool(CallbackInfo ci) {
        FreeTerraForgedMemoryCompat.registerArrayPool(this);
    }

    @Inject(method = "get(I)Letcodehome/freeterraforged/concurrent/Resource;", at = @At("HEAD"), require = 0)
    private void ad_astranautics$markArrayPoolUsed(int size, CallbackInfoReturnable<Object> cir) {
        FreeTerraForgedMemoryCompat.markPoolActive(this);
    }
}
