package com.ad_astranautics.core.mixin.client;

import com.ad_astranautics.core.client.ShipSeatCameraState;
import com.ad_astranautics.core.sable.bridge.ShipSeatExtension;
import com.ad_astranautics.core.sable.bridge.SubLevelContainerBridge;
import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.UUID;

// вынесено в client-миксин чтобы выделенный сервер не грузил ClientSubLevel и ShipSeatCameraState
@Mixin(Entity.class)
public abstract class ClientEntitySeatMixin {

    @Inject(method = "getViewVector(F)Lnet/minecraft/world/phys/Vec3;", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$getClientSeatedViewVector(float partialTicks, CallbackInfoReturnable<Vec3> cir) {
        Entity self = (Entity) (Object) this;
        if (!self.level().isClientSide()) return;

        Entity vehicle = self.getVehicle();
        if (vehicle instanceof ShipSeatExtension seat && seat.ad_astranautics$isBoundToShip()) {
            UUID shipUuid = seat.ad_astranautics$getShipUuid();
            if (shipUuid != null) {
                SubLevelContainer container = SubLevelContainer.getContainer(self.level());
                SubLevel ship = container instanceof SubLevelContainerBridge bridge
                        ? bridge.ad_astranautics$getSubLevel(shipUuid)
                        : (container != null ? container.getSubLevel(shipUuid) : null);
                if (ship instanceof ClientSubLevel clientShip) {
                    Pose3dc renderPose = clientShip.renderPose(partialTicks);
                    if (renderPose != null) {
                        Quaterniondc orientation = renderPose.orientation();
                        float xRot;
                        float yRot;
                        float[] clientAngles = ShipSeatCameraState.getSeatLookAngles(self, partialTicks);
                        if (clientAngles != null) {
                            xRot = clientAngles[0];
                            yRot = clientAngles[1];
                        } else {
                            xRot = self.getViewXRot(partialTicks);
                            yRot = self.getViewYRot(partialTicks);
                        }

                        float f = xRot * (float) (Math.PI / 180.0);
                        float g = -yRot * (float) (Math.PI / 180.0);
                        float h = Mth.cos(g);
                        float i = Mth.sin(g);
                        float j = Mth.cos(f);
                        float k = Mth.sin(f);
                        Vector3d rotated = orientation.transform(new Vector3d(i * j, -k, h * j), new Vector3d());
                        cir.setReturnValue(new Vec3(rotated.x, rotated.y, rotated.z));
                    }
                }
            }
        }
    }

    @Inject(method = "getEyePosition()Lnet/minecraft/world/phys/Vec3;", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$getClientSeatedEyePositionZeroArg(CallbackInfoReturnable<Vec3> cir) {
        ad_astranautics$getClientSeatedEyePosition(1.0F, cir);
    }

    @Inject(method = "getEyePosition(F)Lnet/minecraft/world/phys/Vec3;", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$getClientSeatedEyePosition(float partialTicks, CallbackInfoReturnable<Vec3> cir) {
        Entity self = (Entity) (Object) this;
        if (!self.level().isClientSide()) return;

        Entity vehicle = self.getVehicle();
        if (vehicle instanceof ShipSeatExtension seat && seat.ad_astranautics$isBoundToShip()) {
            UUID shipUuid = seat.ad_astranautics$getShipUuid();
            BlockPos plotPos = seat.ad_astranautics$getPlotBlockPos();
            if (shipUuid != null && plotPos != null) {
                SubLevelContainer container = SubLevelContainer.getContainer(self.level());
                SubLevel ship = container instanceof SubLevelContainerBridge bridge
                        ? bridge.ad_astranautics$getSubLevel(shipUuid)
                        : (container != null ? container.getSubLevel(shipUuid) : null);
                if (ship instanceof ClientSubLevel clientShip) {
                    Pose3dc renderPose = clientShip.renderPose(partialTicks);
                    if (renderPose != null) {
                        double heightOffset = (vehicle.getPassengerRidingPosition(self).y - vehicle.getY()) - self.getVehicleAttachmentPoint(vehicle).y;
                        double localYOffset = 1.0 / 16.0 + heightOffset + SeatEntity.getCustomEntitySeatOffset(self);

                        Vec3 localSittingPos = new Vec3(plotPos.getX() + 0.5, plotPos.getY() + localYOffset, plotPos.getZ() + 0.5);
                        Vec3 visualSittingPos = renderPose.transformPosition(localSittingPos);

                        float eyeHeight = self.getEyeHeight();
                        // вектор высоты глаз тоже крутим с корпусом, а не берем вертикаль мира
                        Vector3d rotatedEye = renderPose.orientation().transform(new Vector3d(0.0, eyeHeight, 0.0), new Vector3d());
                        cir.setReturnValue(visualSittingPos.add(rotatedEye.x, rotatedEye.y, rotatedEye.z));
                    }
                }
            }
        }
    }
}
