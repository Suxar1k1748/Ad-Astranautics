package com.ad_astranautics.core.mixin.client;

import com.ad_astranautics.core.client.ShipSeatCameraState;
import com.ad_astranautics.core.sable.bridge.ShipSeatExtension;
import com.ad_astranautics.core.sable.bridge.SubLevelContainerBridge;
import com.ad_astranautics.core.util.ShipPoseUtil;
import com.ad_astranautics.core.util.SpaceUtil;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.mixinhelpers.camera.new_camera_types.SableCameraTypes;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.UUID;

@Mixin(Camera.class)
public abstract class CameraSeatRiderMixin {

    @Shadow @Final private static Vector3f FORWARDS;
    @Shadow @Final private static Vector3f UP;
    @Shadow @Final private static Vector3f LEFT;

    @Shadow @Final private Quaternionf rotation;
    @Shadow @Final private Vector3f forwards;
    @Shadow @Final private Vector3f up;
    @Shadow @Final private Vector3f left;
    @Shadow private float yRot;
    @Shadow private float xRot;

    @Shadow protected abstract void setPosition(double x, double y, double z);
    @Shadow protected abstract float getMaxZoom(float maxZoom);

    @WrapMethod(method = "getMaxZoom")
    private float ad_astranautics$wrapZoomLookup(float maxZoom, Operation<Float> original) {
        ShipSeatCameraState.beginSeatLookup();
        try {
            return original.call(maxZoom);
        } finally {
            ShipSeatCameraState.endSeatLookup();
        }
    }

    @Inject(method = "setup", at = @At("TAIL"))
    private void ad_astranautics$positionSeatedCamera(
            BlockGetter level, Entity entity, boolean detached, boolean thirdPersonReverse, float partialTicks, CallbackInfo ci
    ) {
        Minecraft mc = Minecraft.getInstance();
        if (entity == null || entity != mc.player) {
            return;
        }

        UUID shipUuid = null;
        BlockPos plotPos = null;
        Entity vehicle = entity.getVehicle();
        if (vehicle instanceof ShipSeatExtension seat && seat.ad_astranautics$isBoundToShip()) {
            shipUuid = seat.ad_astranautics$getShipUuid();
            plotPos = seat.ad_astranautics$getPlotBlockPos();
        } else if (ShipSeatCameraState.isSeatedInTransition()) {
            shipUuid = ShipSeatCameraState.getBoundShipId();
            plotPos = ShipSeatCameraState.getBoundPlotPos();
        }

        if (shipUuid != null && plotPos != null) {
            SubLevelContainer container = SubLevelContainer.getContainer(entity.level());
            SubLevel ship = container != null ? ((SubLevelContainerBridge) container).ad_astranautics$getSubLevel(shipUuid) : null;
            if (ship instanceof ClientSubLevel clientShip) {
                ShipPoseUtil.ensureRotationPoint(clientShip);
                Pose3dc renderPose = clientShip.renderPose(partialTicks);
                if (renderPose == null) return;

                ShipSeatCameraState.syncCameraMode(clientShip);
                CameraType cameraType = mc.options != null ? mc.options.getCameraType() : CameraType.FIRST_PERSON;
                boolean isShipOverview = ShipSeatCameraState.isShipOverviewType(cameraType);
                boolean isUnlocked = cameraType == SableCameraTypes.SUB_LEVEL_VIEW_UNLOCKED;

                float currentYaw;
                float currentPitch;
                if (isUnlocked) {
                    currentYaw = Mth.rotLerp(partialTicks, ShipSeatCameraState.prevUnlockedYaw, ShipSeatCameraState.unlockedYaw);
                    currentPitch = Mth.lerp(partialTicks, ShipSeatCameraState.prevUnlockedPitch, ShipSeatCameraState.unlockedPitch);
                } else {
                    currentYaw = Mth.rotLerp(partialTicks, ShipSeatCameraState.prevLocalYaw, ShipSeatCameraState.localYaw);
                    currentPitch = Mth.lerp(partialTicks, ShipSeatCameraState.prevLocalPitch, ShipSeatCameraState.localPitch);
                    if (detached && thirdPersonReverse) {
                        currentYaw = Mth.wrapDegrees(currentYaw + 180.0f);
                        currentPitch = -currentPitch;
                    }
                }

                Quaternionf localRot = new Quaternionf()
                        .rotationYXZ((float) Math.PI - currentYaw * (float) (Math.PI / 180.0), -currentPitch * (float) (Math.PI / 180.0), 0.0f);

                Quaternionf worldCameraRot = isUnlocked
                        ? localRot
                        : new Quaternionf(renderPose.orientation()).mul(localRot);
                this.rotation.set(worldCameraRot);
                ShipSeatCameraState.recordLastWorldCameraRotation(worldCameraRot);

                FORWARDS.rotate(this.rotation, this.forwards);
                UP.rotate(this.rotation, this.up);
                LEFT.rotate(this.rotation, this.left);

                // обновляем эйлеровы углы для ванили и модов, которые читают их вместо кватерниона
                Vector3f euler = this.rotation.getEulerAnglesYXZ(new Vector3f());
                this.yRot = -180.0f - (float) Math.toDegrees(euler.y);
                this.xRot = (float) (-Math.toDegrees(euler.x));

                Vec3 anchorPos;
                if (isShipOverview) {
                    LevelPlot plot = clientShip.getPlot();
                    BoundingBox3ic box = plot != null ? plot.getBoundingBox() : null;
                    if (plot != null && (box == null || box == BoundingBox3i.EMPTY)) {
                        plot.updateBoundingBox();
                        box = plot.getBoundingBox();
                    }
                    if (box != null && box != BoundingBox3i.EMPTY) {
                        Vec3 boxCenter = new Vec3(
                                (box.minX() + box.maxX() + 1) * 0.5,
                                (box.minY() + box.maxY() + 1) * 0.5,
                                (box.minZ() + box.maxZ() + 1) * 0.5
                        );
                        anchorPos = renderPose.transformPosition(boxCenter);
                    } else {
                        var p = renderPose.position();
                        anchorPos = new Vec3(p.x(), p.y(), p.z());
                    }
                } else {
                    double localYOffset = 1.0 / 16.0;
                    if (vehicle != null) {
                        double heightOffset = (vehicle.getPassengerRidingPosition(entity).y - vehicle.getY()) - entity.getVehicleAttachmentPoint(vehicle).y;
                        localYOffset += heightOffset + SeatEntity.getCustomEntitySeatOffset(entity);
                    } else {
                        localYOffset += SeatEntity.getCustomEntitySeatOffset(entity);
                    }
                    Vec3 localEyePos = new Vec3(plotPos.getX() + 0.5, plotPos.getY() + localYOffset + entity.getEyeHeight(), plotPos.getZ() + 0.5);
                    anchorPos = renderPose.transformPosition(localEyePos);
                }

                boolean isSpace = SpaceUtil.isSpaceLevel(entity.level());
                if (Double.isFinite(anchorPos.x) && (isSpace || Math.abs(anchorPos.x) <= 30_000_000.0) && Double.isFinite(anchorPos.z) && (isSpace || Math.abs(anchorPos.z) <= 30_000_000.0)) {
                    if (detached) {
                        // getMaxZoom бьет лучом от текущей позиции камеры, так что сперва ставим ее в якорь
                        // (глаза в обычном 3-м лице или центр корабля в SUB_LEVEL_VIEW)
                        this.setPosition(anchorPos.x, anchorPos.y, anchorPos.z);
                        double zoom = this.getMaxZoom(4.0F);
                        this.setPosition(
                                anchorPos.x - (double) this.forwards.x * zoom,
                                anchorPos.y - (double) this.forwards.y * zoom,
                                anchorPos.z - (double) this.forwards.z * zoom
                        );
                    } else {
                        this.setPosition(anchorPos.x, anchorPos.y, anchorPos.z);
                    }
                }
            } else if (ShipSeatCameraState.isSeatedInTransition()) {
                // Пока ClientSubLevel ещё не дошёл после respawn, удерживаем прежнюю ориентацию камеры без скачка
                Quaternionf fallbackRot = ShipSeatCameraState.getLastWorldCameraRotation();
                if (fallbackRot != null) {
                    this.rotation.set(fallbackRot);
                    FORWARDS.rotate(this.rotation, this.forwards);
                    UP.rotate(this.rotation, this.up);
                    LEFT.rotate(this.rotation, this.left);
                    Vector3f euler = this.rotation.getEulerAnglesYXZ(new Vector3f());
                    this.yRot = -180.0f - (float) Math.toDegrees(euler.y);
                    this.xRot = (float) (-Math.toDegrees(euler.x));
                }
            }
        }
    }
}
