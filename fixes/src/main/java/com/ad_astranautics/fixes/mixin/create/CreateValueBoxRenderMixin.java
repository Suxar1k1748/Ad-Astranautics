package com.ad_astranautics.fixes.mixin.create;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBox;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;
import dev.ryanhcode.sable.Sable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(value = ValueBox.class, remap = false)
public abstract class CreateValueBoxRenderMixin {

    @Unique
    private static final float PLOT_OUTWARD_CLEARANCE = 0.018f;
    @Unique
    private static final float MAX_SURFACE_NUDGE_BLOCKS = 0.14f;
    @Unique
    private static final float XY_CONTAINMENT_TOLERANCE = 0.02f;

    @Redirect(
        method = "render",
        at = @At(
            value = "INVOKE",
            target = "Lcom/simibubi/create/foundation/blockEntity/behaviour/ValueBoxTransform;transform(Lnet/minecraft/world/level/LevelAccessor;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lcom/mojang/blaze3d/vertex/PoseStack;)V"
        )
    )
    private void ad_astranautics$transformAndOffset(ValueBoxTransform transform, LevelAccessor level, BlockPos pos, BlockState state, PoseStack ms) {
        if (pos == null || Sable.HELPER.getContainingClient((Vec3i) pos) == null) {
            transform.transform(level, pos, state, ms);
            return;
        }

        Matrix4f beforeInv = new Matrix4f(ms.last().pose());
        transform.transform(level, pos, state, ms);

        float extraClearance = 0.0f;
        if (state != null && level instanceof BlockGetter getter && beforeInv.determinant() != 0.0f) {
            beforeInv.invert();
            Matrix4f localTransform = beforeInv.mul(ms.last().pose());

            Vector3f localCenter = new Vector3f(0.0f, 0.0f, 0.0f);
            localTransform.transformPosition(localCenter);

            Vector3f outwardDir = new Vector3f(0.0f, 0.0f, -1.0f);
            localTransform.transformDirection(outwardDir);
            float dirLen = outwardDir.length();
            if (dirLen > 1e-4f) {
                outwardDir.div(dirLen);
                Vector3f scaleVec = new Vector3f(1.0f, 0.0f, 0.0f);
                localTransform.transformDirection(scaleVec);
                float localScale = Math.max(0.1f, scaleVec.length());

                VoxelShape shape = state.getShape(getter, pos);
                if (!shape.isEmpty()) {
                    final float[] maxPenetration = new float[]{0.0f};
                    shape.forAllBoxes((minX, minY, minZ, maxX, maxY, maxZ) -> {
                        boolean inX = Math.abs(outwardDir.x) > 0.7f
                                || (localCenter.x >= minX - XY_CONTAINMENT_TOLERANCE && localCenter.x <= maxX + XY_CONTAINMENT_TOLERANCE);
                        boolean inY = Math.abs(outwardDir.y) > 0.7f
                                || (localCenter.y >= minY - XY_CONTAINMENT_TOLERANCE && localCenter.y <= maxY + XY_CONTAINMENT_TOLERANCE);
                        boolean inZ = Math.abs(outwardDir.z) > 0.7f
                                || (localCenter.z >= minZ - XY_CONTAINMENT_TOLERANCE && localCenter.z <= maxZ + XY_CONTAINMENT_TOLERANCE);
                        if (!(inX && inY && inZ)) {
                            return;
                        }

                        float distAlongOutward = 0.0f;
                        if (Math.abs(outwardDir.x) >= Math.abs(outwardDir.y) && Math.abs(outwardDir.x) >= Math.abs(outwardDir.z)) {
                            float targetX = outwardDir.x > 0.0f ? (float) maxX : (float) minX;
                            if (localCenter.x >= minX - 1e-4f && localCenter.x <= maxX + 1e-4f) {
                                distAlongOutward = (targetX - localCenter.x) * Math.signum(outwardDir.x);
                            }
                        } else if (Math.abs(outwardDir.y) >= Math.abs(outwardDir.z)) {
                            float targetY = outwardDir.y > 0.0f ? (float) maxY : (float) minY;
                            if (localCenter.y >= minY - 1e-4f && localCenter.y <= maxY + 1e-4f) {
                                distAlongOutward = (targetY - localCenter.y) * Math.signum(outwardDir.y);
                            }
                        } else {
                            float targetZ = outwardDir.z > 0.0f ? (float) maxZ : (float) minZ;
                            if (localCenter.z >= minZ - 1e-4f && localCenter.z <= maxZ + 1e-4f) {
                                distAlongOutward = (targetZ - localCenter.z) * Math.signum(outwardDir.z);
                            }
                        }
                        if (distAlongOutward > 0.0f && distAlongOutward <= MAX_SURFACE_NUDGE_BLOCKS) {
                            float neededLocal = distAlongOutward / localScale;
                            if (neededLocal > maxPenetration[0]) {
                                maxPenetration[0] = neededLocal;
                            }
                        }
                    });
                    extraClearance = maxPenetration[0];
                }
            }
        }

        ms.translate(0.0, 0.0, -(PLOT_OUTWARD_CLEARANCE + extraClearance));
    }
}
