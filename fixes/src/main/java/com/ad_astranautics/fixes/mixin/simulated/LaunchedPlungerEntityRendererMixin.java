package com.ad_astranautics.fixes.mixin.simulated;

import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.simulated_team.simulated.content.entities.launched_plunger.LaunchedPlungerEntity;
import dev.simulated_team.simulated.content.entities.launched_plunger.LaunchedPlungerEntityRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniondc;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Mixin(LaunchedPlungerEntityRenderer.class)
public abstract class LaunchedPlungerEntityRendererMixin {

    @Inject(
            method = "render(Ldev/simulated_team/simulated/content/entities/launched_plunger/LaunchedPlungerEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/core/Direction;getRotation()Lorg/joml/Quaternionf;")
    )
    private void ad_astranautics$rotatePlungerHeadWithShip(
            LaunchedPlungerEntity entity,
            float f,
            float pt,
            PoseStack poseStack,
            MultiBufferSource multiBufferSource,
            int light,
            CallbackInfo ci
    ) {
        if (!entity.isPlunged()) return;
        BlockPos plungedPos = entity.getData(LaunchedPlungerEntity.PLUNGED_BLOCK_POS);
        if (ShipyardManager.isShipyardPlot(plungedPos)) {
            ClientSubLevel cSubLevel = Sable.HELPER.getContainingClient(plungedPos.getX() >> 4, plungedPos.getZ() >> 4);
            if (cSubLevel != null) {
                Pose3dc clientPose = cSubLevel.renderPose(pt);
                Quaterniondc quat = clientPose.orientation();
                poseStack.mulPose(new Quaternionf((float) quat.x(), (float) quat.y(), (float) quat.z(), (float) quat.w()));
            }
        }
    }

    @WrapOperation(
            method = "render(Ldev/simulated_team/simulated/content/entities/launched_plunger/LaunchedPlungerEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(
                    value = "INVOKE",
                    target = "Ldev/simulated_team/simulated/content/entities/launched_plunger/LaunchedPlungerEntityRenderer;renderRope(Ljava/util/List;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/world/level/BlockAndTintGetter;Lcom/mojang/blaze3d/vertex/PoseStack;)V"
            )
    )
    private void ad_astranautics$fixRopeEndpoints(
            List<Vec3> positions,
            MultiBufferSource multiBufferSource,
            BlockAndTintGetter level,
            PoseStack poseStack,
            Operation<Void> original,
            LaunchedPlungerEntity entity,
            float f,
            float pt
    ) {
        LaunchedPlungerEntity other = entity.getOther();
        if (other == null) {
            Optional<UUID> otherUUID = entity.getData(LaunchedPlungerEntity.OTHER_PLUNGER);
            if (otherUUID.isPresent() && Minecraft.getInstance().level != null) {
                for (Entity e : Minecraft.getInstance().level.entitiesForRendering()) {
                    if (e instanceof LaunchedPlungerEntity plunger && e.getUUID().equals(otherUUID.get())) {
                        other = plunger;
                        break;
                    }
                }
            }
        }

        Vec3 trueStart = ad_astranautics$getAnchorPos(entity, pt);
        Vec3 trueEnd = null;

        if (other != null) {
            trueEnd = ad_astranautics$getAnchorPos(other, pt);
        } else {
            Vec3 syncedTarget = entity.getData(LaunchedPlungerEntity.TARGET_POS);
            if (syncedTarget != null && !syncedTarget.equals(Vec3.ZERO)) {
                trueEnd = syncedTarget;
            }
        }

        if (trueStart == null || trueEnd == null) {
            original.call(positions, multiBufferSource, level, poseStack);
            return;
        }

        List<Vec3> correctedPoints = new ArrayList<>();

        correctedPoints.add(trueStart);
        correctedPoints.add(trueStart);

        Vec3 toTarget = trueEnd.subtract(trueStart);
        float length = (float) trueStart.distanceTo(trueEnd);
        float renderTime = (float) entity.tickCount + pt + entity.getAnimationOffset();
        Vector3f firstRotation = new Vector3f();
        Vector3f secondRotation = new Vector3f();
        Vector3f finalRotation = new Vector3f();
        Vec3 normalizedScalar = toTarget.normalize();

        if (length < 1000.0f && length > 0.01f) {
            for (float j = 0.5f; j < length - 0.2f; j += 0.5f) {
                finalRotation.set(0.0f, 0.0f, 0.0f);
                float delta = j / length;
                Vec3 point = trueStart.add(toTarget.scale(delta));
                firstRotation.set(
                        (float) (Math.cos(renderTime / 10.0f + j) * (1.0 - Math.abs(normalizedScalar.x))),
                        (float) (Math.cos(renderTime / 10.0f + j) * (1.0 - Math.abs(normalizedScalar.y))),
                        (float) (Math.cos(renderTime / 10.0f + j / 2.0f) * (1.0 - Math.abs(normalizedScalar.z)))
                );
                secondRotation.set(
                        (float) (Math.sin(renderTime / 10.0f + j / 4.0f) * (1.0 - Math.abs(normalizedScalar.x)) * 2.0),
                        (float) (Math.sin(renderTime / 10.0f + j / 4.0f) * (1.0 - Math.abs(normalizedScalar.y))),
                        (float) (Math.sin(renderTime / 10.0f + j / 4.0f) * (1.0 - Math.abs(normalizedScalar.z)))
                );
                finalRotation.add(firstRotation);
                finalRotation.add(secondRotation);
                finalRotation.mul(Math.max(0.0f, 1.0f - ((float) entity.tickCount + pt) / 40.0f - ((float) entity.getPlungedTime() + (entity.getPlungedTime() > 0 ? pt : 0.0f)) / 8.0f));
                finalRotation.mul((float) (1.0 - Math.pow(2.0f * delta - 1.0f, 2.0)));
                correctedPoints.add(point.subtract(finalRotation.x, finalRotation.y, finalRotation.z));
            }
        }

        correctedPoints.add(trueEnd);
        correctedPoints.add(trueEnd);

        original.call(correctedPoints, multiBufferSource, level, poseStack);
    }

    @Unique
    private static Vec3 ad_astranautics$getAnchorPos(LaunchedPlungerEntity plunger, float pt) {
        if (!plunger.isPlunged()) {
            return plunger.getPosition(pt);
        }
        BlockPos plungedPos = plunger.getData(LaunchedPlungerEntity.PLUNGED_BLOCK_POS);
        Direction dir = plunger.getData(LaunchedPlungerEntity.PLUNGED_DIRECTION);

        if (ShipyardManager.isShipyardPlot(plungedPos)) {
            ClientSubLevel csl = Sable.HELPER.getContainingClient(plungedPos.getX() >> 4, plungedPos.getZ() >> 4);
            if (csl != null) {
                Vec3 facePlotPos = Vec3.atCenterOf(plungedPos).add(Vec3.atLowerCornerOf(dir.getNormal()).scale(0.5));
                Vec3 spoolPlotPos = facePlotPos.add(Vec3.atLowerCornerOf(dir.getNormal()).scale(0.6));
                return csl.renderPose(pt).transformPosition(spoolPlotPos);
            }
        }
        Vec3 normalOffset = Vec3.atLowerCornerOf(dir.getNormal()).scale(0.6);
        return plunger.getPosition(pt).add(normalOffset);
    }
}
