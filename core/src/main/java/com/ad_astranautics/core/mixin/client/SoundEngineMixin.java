package com.ad_astranautics.core.mixin.client;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.mixin.sublevel_sounds.ChannelAccessor;
import dev.ryanhcode.sable.sound.MovingSoundInstanceDelegate;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.lwjgl.openal.AL11;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

@Mixin(value = SoundEngine.class, priority = 1100)
public abstract class SoundEngineMixin {

    @Shadow @Final private Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel;

    @Unique
    private final Vector3d ad_astranautics$tmpWorldPos = new Vector3d();

    // в ваниле позиции каналов обновляются только 20 раз в сек по logicalPose, дотягиваем каждый кадр по renderPose
    @Inject(method = "updateSource", at = @At("TAIL"))
    private void ad_astranautics$syncSubLevelSoundPositionsPerFrame(Camera camera, CallbackInfo ci) {
        ad_astranautics$syncActiveSubLevelSounds(false);
    }

    @Inject(method = "tickNonPaused", at = @At("TAIL"))
    private void ad_astranautics$syncSubLevelSoundPositionsAndVelocityOnTick(CallbackInfo ci) {
        ad_astranautics$syncActiveSubLevelSounds(true);
    }

    @Unique
    private void ad_astranautics$syncActiveSubLevelSounds(boolean updateVelocity) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.isPaused() || this.instanceToChannel == null || this.instanceToChannel.isEmpty()) return;

        float partialTick = mc.getTimer().getGameTimeDeltaPartialTick(true);
        Entity camEntity = mc.getCameraEntity();
        ClientSubLevel camShip = null;
        if (camEntity != null) {
            if (Sable.HELPER.getVehicleSubLevel(camEntity) instanceof ClientSubLevel v) {
                camShip = v;
            } else if (Sable.HELPER.getTrackingSubLevel(camEntity) instanceof ClientSubLevel t) {
                camShip = t;
            }
        }

        for (Map.Entry<SoundInstance, ChannelAccess.ChannelHandle> entry : this.instanceToChannel.entrySet()) {
            if (!(entry.getKey() instanceof MovingSoundInstanceDelegate delegate)) continue;
            SoundInstance inner = delegate.instance;
            if (inner == null) continue;

            double lx = inner.getX();
            double ly = inner.getY();
            double lz = inner.getZ();
            ClientSubLevel csl = Sable.HELPER.getContainingClient(new Vec3(lx, ly, lz));
            if (csl == null || csl.isRemoved()) continue;
            var renderPose = csl.renderPose(partialTick);
            if (renderPose == null) continue;

            ad_astranautics$tmpWorldPos.set(lx, ly, lz);
            renderPose.transformPosition(ad_astranautics$tmpWorldPos);
            Vec3 posVec = new Vec3(ad_astranautics$tmpWorldPos.x, ad_astranautics$tmpWorldPos.y, ad_astranautics$tmpWorldPos.z);
            boolean sameShip = (camShip == csl);

            entry.getValue().execute(channel -> {
                channel.setSelfPosition(posVec);
                if (updateVelocity && sameShip && channel instanceof ChannelAccessor accessor) {
                    // на одном корабле со слушателем глушим Доплера, иначе тиковый джиттер рвёт звук двигателей
                    AL11.alSource3f(accessor.getSource(), AL11.AL_VELOCITY, 0.0f, 0.0f, 0.0f);
                }
            });
        }
    }
}
