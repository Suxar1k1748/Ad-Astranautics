package com.ad_astranautics.core.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.audio.Channel;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.mixin.sublevel_sounds.ChannelAccessor;
import dev.ryanhcode.sable.sound.MovingSoundInstanceDelegate;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.openal.AL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = MovingSoundInstanceDelegate.class, remap = false)
public abstract class MovingSoundInstanceDelegateMixin {

    @Shadow private SubLevel subLevel;

    // используем renderPose вместо logicalPose, иначе на высокой скорости ванила уводит источник на сотни блоков и глушит звук
    @WrapOperation(
            method = {"getX", "getY", "getZ"},
            at = @At(
                    value = "INVOKE",
                    target = "Ldev/ryanhcode/sable/companion/math/Pose3d;transformPosition(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;"
            )
    )
    private Vec3 ad_astranautics$useRenderPoseForSoundCoords(Pose3d instance, Vec3 localPos, Operation<Vec3> original) {
        if (this.subLevel instanceof ClientSubLevel csl && !csl.isRemoved()) {
            Pose3dc render = csl.renderPose();
            if (render != null) {
                return render.transformPosition(localPos);
            }
        }
        return original.call(instance, localPos);
    }

    // на одном корабле со слушателем отключаем тиковый Доплер Sable
    @Inject(method = "tickWithChannel", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$disableDopplerOnSameShip(Channel channel, CallbackInfo ci) {
        if (!(this.subLevel instanceof ClientSubLevel csl) || csl.isRemoved()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Entity camEntity = mc.getCameraEntity();
        if (camEntity == null) {
            return;
        }
        SubLevel camShip = Sable.HELPER.getVehicleSubLevel(camEntity);
        if (camShip == null) {
            camShip = Sable.HELPER.getTrackingSubLevel(camEntity);
        }
        if (camShip == null) {
            camShip = Sable.HELPER.getContainingClient(camEntity);
        }
        if (camShip == csl) {
            if (channel instanceof ChannelAccessor accessor) {
                AL11.alSource3f(accessor.getSource(), AL11.AL_VELOCITY, 0.0f, 0.0f, 0.0f);
            }
            ci.cancel();
        }
    }
}
