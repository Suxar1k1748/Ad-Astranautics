package com.ad_astranautics.core.mixin.client;

import com.ad_astranautics.core.sable.bridge.ShipRelativeChannelAccess;
import com.mojang.blaze3d.audio.Channel;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Channel.class)
public abstract class ChannelMixin implements ShipRelativeChannelAccess {

    @Shadow @Final private int source;

    @Unique
    private volatile boolean ad_astranautics$shipRelative = false;

    @Override
    public void ad_astranautics$setShipRelativePosition(float rx, float ry, float rz) {
        if (!this.ad_astranautics$shipRelative) {
            this.ad_astranautics$shipRelative = true;
            AL10.alSourcei(this.source, AL10.AL_SOURCE_RELATIVE, AL10.AL_TRUE);
        }
        AL10.alSource3f(this.source, AL10.AL_POSITION, rx, ry, rz);
        AL11.alSource3f(this.source, AL11.AL_VELOCITY, 0.0f, 0.0f, 0.0f);
    }

    @Override
    public void ad_astranautics$clearShipRelative() {
        if (this.ad_astranautics$shipRelative) {
            this.ad_astranautics$shipRelative = false;
            AL10.alSourcei(this.source, AL10.AL_SOURCE_RELATIVE, AL10.AL_FALSE);
        }
    }

    @Inject(method = "setSelfPosition", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$skipWorldPosWhileShipRelative(Vec3 source, CallbackInfo ci) {
        if (this.ad_astranautics$shipRelative) {
            ci.cancel();
        }
    }

    // сбрасываем флаг при возврате канала в пул, иначе обычный звук останется relative
    @Inject(method = {"stop", "destroy"}, at = @At("HEAD"))
    private void ad_astranautics$resetShipRelativeOnRelease(CallbackInfo ci) {
        ad_astranautics$clearShipRelative();
    }
}
