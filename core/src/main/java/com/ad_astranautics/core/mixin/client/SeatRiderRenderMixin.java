package com.ad_astranautics.core.mixin.client;

import com.ad_astranautics.core.sable.bridge.ShipSeatExtension;
import com.ad_astranautics.core.sable.bridge.SubLevelContainerBridge;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.UUID;
import java.util.ArrayDeque;
import java.util.LinkedList;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Quaterniond;
import org.joml.Vector3d;

@Mixin(EntityRenderDispatcher.class)
public abstract class SeatRiderRenderMixin {

    @Unique
    private final ArrayDeque<Boolean> ad_astranautics$rotationStack = new ArrayDeque<>();

    @Unique
    private final LinkedList<float[]> ad_astranautics$savedAngles = new LinkedList<>();

    @Unique
    private static Vector3d ad_astranautics$look(float yaw, float pitch) {
        double ry = Math.toRadians(yaw), rp = Math.toRadians(pitch);
        return new Vector3d(-Math.sin(ry) * Math.cos(rp), -Math.sin(rp), Math.cos(ry) * Math.cos(rp));
    }

    @Unique
    private static float ad_astranautics$localYaw(Quaterniond inv, float yaw, float pitch, float fallbackYaw) {
        Vector3d l = inv.transform(ad_astranautics$look(yaw, pitch));
        if (l.x * l.x + l.z * l.z < 1e-4) {
            // у локального зенита/надира берём горизонтальный вектор, иначе atan2 выродится в ноль на ноль
            Vector3d h = inv.transform(ad_astranautics$look(yaw, 0.0f));
            if (h.x * h.x + h.z * h.z < 1e-4) {
                return fallbackYaw;
            }
            return (float) Math.toDegrees(Math.atan2(-h.x, h.z));
        }
        return (float) Math.toDegrees(Math.atan2(-l.x, l.z));
    }

    @Unique
    private static float ad_astranautics$localPitch(Quaterniond inv, float yaw, float pitch) {
        Vector3d l = inv.transform(ad_astranautics$look(yaw, pitch));
        return (float) Math.toDegrees(Math.asin(-Math.max(-1.0, Math.min(1.0, l.y))));
    }

    @Inject(
            method = "render",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(DDD)V",
                    shift = At.Shift.AFTER,
                    ordinal = 0
            )
    )
    private <E extends Entity> void ad_astranautics$beforeRenderSeatRider(
            E entity,
            double x, double y, double z,
            float rotationYaw, float partialTicks,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            CallbackInfo ci
    ) {
        boolean rotated = false;
        Entity vehicle = entity.getVehicle();
        if (vehicle instanceof ShipSeatExtension seat && seat.ad_astranautics$isBoundToShip()) {
            UUID shipUuid = seat.ad_astranautics$getShipUuid();
            BlockPos plotPos = seat.ad_astranautics$getPlotBlockPos();
            if (shipUuid != null && plotPos != null) {
                SubLevelContainer container = SubLevelContainer.getContainer(entity.level());
                SubLevel ship = container != null ? ((SubLevelContainerBridge) container).ad_astranautics$getSubLevel(shipUuid) : null;
                if (ship instanceof ClientSubLevel clientShip) {
                    Pose3dc renderPose = clientShip.renderPose(partialTicks);

                    double heightOffset = (vehicle.getPassengerRidingPosition(entity).y - vehicle.getY()) - entity.getVehicleAttachmentPoint(vehicle).y;
                    double localYOffset = 1.0 / 16.0 + heightOffset + SeatEntity.getCustomEntitySeatOffset(entity);

                    Vec3 localSittingPos = new Vec3(plotPos.getX() + 0.5, plotPos.getY() + localYOffset, plotPos.getZ() + 0.5);
                    Vec3 visualSittingPos = renderPose.transformPosition(localSittingPos);

                    Vec3 tickPos = entity.getPosition(partialTicks);
                    Vec3 offset = visualSittingPos.subtract(tickPos);

                    poseStack.pushPose();
                    poseStack.translate(offset.x, offset.y, offset.z);
                    poseStack.mulPose(new Quaternionf(renderPose.orientation()));
                    rotated = true;

                    // матрица уже в системе корабля, так что переводим углы модели в локальные, иначе поворот удвоится
                    if (entity instanceof LivingEntity living) {
                        Quaterniond inv = new Quaterniond(renderPose.orientation()).invert();
                        this.ad_astranautics$savedAngles.push(new float[]{
                                living.yBodyRot, living.yBodyRotO, living.yHeadRot, living.yHeadRotO, living.getXRot(), living.xRotO});
                        living.yHeadRot = ad_astranautics$localYaw(inv, living.yHeadRot, living.getXRot(), 0.0f);
                        living.yHeadRotO = ad_astranautics$localYaw(inv, living.yHeadRotO, living.xRotO, living.yHeadRot);
                        living.yBodyRot = ad_astranautics$localYaw(inv, living.yBodyRot, 0.0f, living.yHeadRot);
                        living.yBodyRotO = ad_astranautics$localYaw(inv, living.yBodyRotO, 0.0f, living.yBodyRot);
                        float pitch = ad_astranautics$localPitch(inv, living.getYRot(), living.getXRot());
                        float pitchO = ad_astranautics$localPitch(inv, living.yRotO, living.xRotO);
                        living.setXRot(pitch);
                        living.xRotO = pitchO;
                        // выравниваем разрыв углов между тиками, чтобы интерполяция не дергалась
                        living.yHeadRot = living.yHeadRotO + Mth.wrapDegrees(living.yHeadRot - living.yHeadRotO);
                        living.yBodyRot = living.yBodyRotO + Mth.wrapDegrees(living.yBodyRot - living.yBodyRotO);
                    } else {
                        this.ad_astranautics$savedAngles.push(null);
                    }
                }
            }
        }
        this.ad_astranautics$rotationStack.push(rotated);
    }

    @Inject(
            method = "render",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/vertex/PoseStack;popPose()V",
                    shift = At.Shift.BEFORE
            )
    )
    private void ad_astranautics$afterRenderSeatRider(
            Entity entity, double x, double y, double z,
            float rotationYaw, float partialTicks,
            PoseStack poseStack, MultiBufferSource bufferSource, int packedLight,
            CallbackInfo ci
    ) {
        if (!this.ad_astranautics$rotationStack.isEmpty() && this.ad_astranautics$rotationStack.pop()) {
            float[] a = this.ad_astranautics$savedAngles.isEmpty() ? null : this.ad_astranautics$savedAngles.pop();
            if (a != null && entity instanceof LivingEntity living) {
                living.yBodyRot = a[0];
                living.yBodyRotO = a[1];
                living.yHeadRot = a[2];
                living.yHeadRotO = a[3];
                living.setXRot(a[4]);
                living.xRotO = a[5];
            }
            poseStack.popPose();
        }
    }
}
