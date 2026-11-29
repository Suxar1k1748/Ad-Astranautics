package com.ad_astranautics.core.mixin.sable;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ryanhcode.sable.Sable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "dev.ryanhcode.sable.physics.impl.rapier.constraint.RapierConstraintHandle", remap = false)
public abstract class RapierConstraintHandleMixin {

    @Shadow
    public abstract boolean isValid();

    // уже невалидный constraint роняет JNI-сторону Rapier с паникой
    @Inject(method = "remove", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$guardRemoveConstraint(CallbackInfo ci) {
        try {
            if (!this.isValid()) {
                ci.cancel();
            }
        } catch (RuntimeException e) {
            ci.cancel();
        }
    }

    @WrapOperation(
            method = "remove",
            at = @At(
                    value = "INVOKE",
                    target = "Ldev/ryanhcode/sable/physics/impl/rapier/Rapier3D;removeConstraint(JJ)V"
            )
    )
    private void ad_astranautics$safeRemoveConstraintNative(long sceneHandle, long handle, Operation<Void> original) {
        try {
            original.call(sceneHandle, handle);
        } catch (RuntimeException e) {
            Sable.LOGGER.warn("Caught exception removing Rapier constraint {}: {}", handle, e.getMessage());
        }
    }
}
