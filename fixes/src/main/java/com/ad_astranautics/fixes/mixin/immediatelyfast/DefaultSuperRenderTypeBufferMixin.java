package com.ad_astranautics.fixes.mixin.immediatelyfast;

import com.ad_astranautics.fixes.immediatelyfast.ImmediatelyFastCompatHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "net.createmod.catnip.render.DefaultSuperRenderTypeBuffer", remap = false)
public abstract class DefaultSuperRenderTypeBufferMixin {

    @Inject(method = "draw()V", at = @At("HEAD"), require = 0)
    private void ad_astranautics$flushOutlineSolidBeforeFallback(CallbackInfo ci) {
        ImmediatelyFastCompatHelper.flushOutlineSolidBeforeFallback(this);
    }
}
