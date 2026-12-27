package com.ad_astranautics.core.mixin.client;

import com.ad_astranautics.core.sable.bridge.ShipRelativeChannelAccess;
import com.ad_astranautics.core.client.SoundEngineFreshCameraSync;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.mixin.sublevel_sounds.ChannelAccessor;
import dev.ryanhcode.sable.sound.MovingSoundInstanceDelegate;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundEngineExecutor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.lwjgl.openal.AL10;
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
public abstract class SoundEngineMixin implements SoundEngineFreshCameraSync {

    @Shadow @Final private Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel;
    @Shadow @Final private SoundEngineExecutor executor;

    @Shadow public abstract void updateSource(Camera camera);

    @Unique
    private boolean ad_astranautics$allowSameShipSync = false;
    @Unique
    private final Vector3d ad_astranautics$tmpWorldPos = new Vector3d();
    @Unique
    private final Vector3d ad_astranautics$tmpCamLocal = new Vector3d();
    @Unique
    private final Vector3d ad_astranautics$tmpDelta = new Vector3d();

    @Override
    public void ad_astranautics$syncFromFreshCamera(Camera camera) {
        if (camera == null) return;
        this.ad_astranautics$allowSameShipSync = true;
        try {
            this.updateSource(camera);
        } finally {
            this.ad_astranautics$allowSameShipSync = false;
        }
    }

    // Minecraft.runTick вызывает updateSource до Camera.setup, поэтому свой корабль правим только после свежего Camera.setup
    @Inject(method = "updateSource", at = @At("TAIL"))
    private void ad_astranautics$syncSubLevelSoundPositionsPerFrame(Camera camera, CallbackInfo ci) {
        ad_astranautics$syncActiveSubLevelSounds(camera, this.ad_astranautics$allowSameShipSync, this.ad_astranautics$allowSameShipSync);
    }

    // на тике камера ещё с прошлого кадра, а renderPose уже сдвинулся — на своём корабле гасим только velocity в OpenAL
    @Inject(method = "tickNonPaused", at = @At("TAIL"))
    private void ad_astranautics$syncSubLevelSoundPositionsAndVelocityOnTick(CallbackInfo ci) {
        Camera cam = Minecraft.getInstance().gameRenderer != null ? Minecraft.getInstance().gameRenderer.getMainCamera() : null;
        ad_astranautics$syncActiveSubLevelSounds(cam, false, true);
    }

    @Unique
    private void ad_astranautics$syncActiveSubLevelSounds(Camera camera, boolean syncSameShipPosition, boolean updateVelocity) {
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
            } else {
                camShip = Sable.HELPER.getContainingClient(camEntity);
            }
        }

        if (updateVelocity && camShip != null && this.executor != null) {
            this.executor.execute(() -> AL10.alListener3f(AL11.AL_VELOCITY, 0.0f, 0.0f, 0.0f));
        }

        Vec3 camPos = camera != null ? camera.getPosition() : null;
        Vector3f camLeft = camera != null ? camera.getLeftVector() : null;
        Vector3f camUp = camera != null ? camera.getUpVector() : null;
        Vector3f camLook = camera != null ? camera.getLookVector() : null;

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

            boolean sameShip = (camShip == csl) && camPos != null && camLeft != null && camUp != null && camLook != null;
            if (sameShip) {
                if (syncSameShipPosition) {
                    // считаем вектор до звука в локальных координатах плота: сокращает миллионные координаты до float без потери точности
                    ad_astranautics$tmpCamLocal.set(camPos.x, camPos.y, camPos.z);
                    renderPose.transformPositionInverse(ad_astranautics$tmpCamLocal);
                    ad_astranautics$tmpDelta.set(
                            lx - ad_astranautics$tmpCamLocal.x,
                            ly - ad_astranautics$tmpCamLocal.y,
                            lz - ad_astranautics$tmpCamLocal.z
                    );
                    renderPose.orientation().transform(ad_astranautics$tmpDelta);
                    float rx = (float) -(ad_astranautics$tmpDelta.x * camLeft.x + ad_astranautics$tmpDelta.y * camLeft.y + ad_astranautics$tmpDelta.z * camLeft.z);
                    float ry = (float) (ad_astranautics$tmpDelta.x * camUp.x + ad_astranautics$tmpDelta.y * camUp.y + ad_astranautics$tmpDelta.z * camUp.z);
                    float rz = (float) -(ad_astranautics$tmpDelta.x * camLook.x + ad_astranautics$tmpDelta.y * camLook.y + ad_astranautics$tmpDelta.z * camLook.z);
                    entry.getValue().execute(channel -> ((ShipRelativeChannelAccess) channel).ad_astranautics$setShipRelativePosition(rx, ry, rz));
                } else if (updateVelocity) {
                    entry.getValue().execute(channel -> {
                        if (channel instanceof ChannelAccessor accessor) {
                            AL11.alSource3f(accessor.getSource(), AL11.AL_VELOCITY, 0.0f, 0.0f, 0.0f);
                        }
                    });
                }
            } else {
                ad_astranautics$tmpWorldPos.set(lx, ly, lz);
                renderPose.transformPosition(ad_astranautics$tmpWorldPos);
                Vec3 posVec = new Vec3(ad_astranautics$tmpWorldPos.x, ad_astranautics$tmpWorldPos.y, ad_astranautics$tmpWorldPos.z);
                entry.getValue().execute(channel -> {
                    ((ShipRelativeChannelAccess) channel).ad_astranautics$clearShipRelative();
                    channel.setSelfPosition(posVec);
                });
            }
        }
    }
}
