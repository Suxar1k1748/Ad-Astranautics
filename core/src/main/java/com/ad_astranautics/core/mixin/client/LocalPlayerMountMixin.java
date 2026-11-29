package com.ad_astranautics.core.mixin.client;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMountMixin {

    // сбрасываем локальный полет сразу при посадке пока не доехало подтверждение с сервера
    @Inject(method = "startRiding(Lnet/minecraft/world/entity/Entity;Z)Z", at = @At("RETURN"))
    private void ad_astranautics$stopFlyingOnMount(Entity vehicle, boolean force, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ()) {
            return;
        }
        LocalPlayer self = (LocalPlayer) (Object) this;
        if (!self.isSpectator() && self.getAbilities().flying) {
            self.getAbilities().flying = false;
        }
    }
}
