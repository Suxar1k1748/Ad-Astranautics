package com.ad_astranautics.core.mixin.sable;

import com.ad_astranautics.core.physics.natives.DoublePrecisionNatives;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;

@Mixin(targets = "dev.ryanhcode.sable.physics.impl.rapier.Rapier3D", remap = false)
public abstract class Rapier3DNativeLoaderMixin {

    // подменяем f32 нативки Rapier на нашу сборку с f64 до любых JNI вызовов, чтобы не трясло далеко от нуля
    @Inject(method = "loadLibrary", at = @At("HEAD"), cancellable = true)
    private static void ad_astranautics$loadDoublePrecisionNatives(CallbackInfo ci) {
        // lookupClass внутри миксина даёт сам Rapier3D, так System.load вяжет нативы к его ClassLoader
        Path library = DoublePrecisionNatives.prepare(MethodHandles.lookup().lookupClass());
        try {
            System.load(library.toString());
        } catch (UnsatisfiedLinkError e) {
            throw DoublePrecisionNatives.loadFailure(library, e);
        }
        DoublePrecisionNatives.markLoaded(library);
        ci.cancel();
    }
}
