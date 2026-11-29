package com.ad_astranautics.fixes.mixin.adastra;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import earth.terrarium.adastra.client.renderers.world.OverlayRenderer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

@Mixin(value = OverlayRenderer.class, remap = false)
public abstract class OverlayRendererMixin {

    @Unique
    private static final float AD_ASTRANAUTICS$WALL_INSET = 0.003f;

    @Shadow @Final private Map<BlockPos, Set<BlockPos>> positions;
    @Shadow @Final private int color;
    @Shadow @Final private BooleanSupplier config;
    @Shadow @Final private Supplier<Block> block;

    @Inject(method = "canAdd", at = @At("HEAD"), cancellable = true)
    private void sable$canAdd(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            cir.setReturnValue(false);
            return;
        }
        Level level = player.level();
        SubLevel sl = Sable.HELPER.getContaining(level, pos);
        if (sl != null) {
            Vec3 worldVec = sl.logicalPose().transformPosition(Vec3.atCenterOf(pos));
            BlockPos worldPos = BlockPos.containing(worldVec);
            cir.setReturnValue(player.blockPosition().closerThan(worldPos, 128.0));
        }
    }

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void sable$renderRelative(PoseStack poseStack, Camera camera, CallbackInfo ci) {
        ci.cancel();
        if (!this.config.getAsBoolean()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        LocalPlayer player = mc.player;
        if (level == null || player == null) {
            return;
        }

        if (level.getGameTime() % 40L == 0L) {
            Block expectedBlock = this.block.get();
            BlockPos playerBlockPos = player.blockPosition();
            this.positions.keySet().removeIf(originPos -> {
                SubLevel sl = Sable.HELPER.getContaining(level, originPos);
                if (sl != null) {
                    if (sl.isRemoved()) {
                        return true;
                    }
                    Vec3 worldVec = sl.logicalPose().transformPosition(Vec3.atCenterOf(originPos));
                    if (!playerBlockPos.closerThan(BlockPos.containing(worldVec), 160.0)) {
                        return true;
                    }
                    if (level.getChunkSource().getChunkNow(originPos.getX() >> 4, originPos.getZ() >> 4) == null) {
                        return false;
                    }
                    return !level.getBlockState(originPos).is(expectedBlock);
                }
                if (!level.isLoaded(originPos) || !playerBlockPos.closerThan(originPos, 160.0)) {
                    return true;
                }
                return !level.getBlockState(originPos).is(expectedBlock);
            });
        }

        if (this.positions.isEmpty()) {
            return;
        }

        Vec3 camPos = camera.getPosition();
        float partialTick = mc.getTimer().getGameTimeDeltaPartialTick(true);
        MultiBufferSource.BufferSource bufferSource = mc.renderBuffers().bufferSource();
        VertexConsumer consumer = bufferSource.getBuffer(RenderType.debugSectionQuads());

        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();

        for (Map.Entry<BlockPos, Set<BlockPos>> entry : this.positions.entrySet()) {
            BlockPos originPos = entry.getKey();
            Set<BlockPos> blocks = entry.getValue();
            if (blocks == null || blocks.isEmpty()) {
                continue;
            }

            poseStack.pushPose();
            SubLevel sl = Sable.HELPER.getContaining(level, originPos);
            if (sl != null) {
                if (sl.isRemoved()) {
                    poseStack.popPose();
                    continue;
                }
                Pose3dc pose = (sl instanceof ClientSubLevel csl) ? csl.renderPose(partialTick) : sl.logicalPose();
                Vector3dc shipPos = pose.position();
                Vector3dc rotPoint = pose.rotationPoint();

                poseStack.translate(shipPos.x() - camPos.x, shipPos.y() - camPos.y, shipPos.z() - camPos.z);
                poseStack.mulPose(new Quaternionf(pose.orientation()));
                poseStack.translate(
                        originPos.getX() - rotPoint.x(),
                        originPos.getY() - rotPoint.y(),
                        originPos.getZ() - rotPoint.z()
                );
            } else {
                poseStack.translate(
                        originPos.getX() - camPos.x,
                        originPos.getY() - camPos.y,
                        originPos.getZ() - camPos.z
                );
            }

            Matrix4f matrix = poseStack.last().pose();
            BlockPos.MutableBlockPos neighbor = new BlockPos.MutableBlockPos();
            for (BlockPos pos : blocks) {
                ad_astranautics$renderInsetCube(matrix, consumer, pos, originPos, blocks, neighbor, this.color);
            }
            poseStack.popPose();
        }

        bufferSource.endBatch(RenderType.debugSectionQuads());
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
    }

    @Unique
    private static void ad_astranautics$renderInsetCube(
            Matrix4f matrix,
            VertexConsumer consumer,
            BlockPos pos,
            BlockPos originPos,
            Set<BlockPos> others,
            BlockPos.MutableBlockPos neighbor,
            int color
    ) {
        int px = pos.getX();
        int py = pos.getY();
        int pz = pos.getZ();

        boolean hasBelow = others.contains(neighbor.set(px, py - 1, pz));
        boolean hasAbove = others.contains(neighbor.set(px, py + 1, pz));
        boolean hasNorth = others.contains(neighbor.set(px, py, pz - 1));
        boolean hasSouth = others.contains(neighbor.set(px, py, pz + 1));
        boolean hasWest = others.contains(neighbor.set(px - 1, py, pz));
        boolean hasEast = others.contains(neighbor.set(px + 1, py, pz));

        float dx = px - originPos.getX();
        float dy = py - originPos.getY();
        float dz = pz - originPos.getZ();

        float minX = dx + (hasWest ? 0.0f : AD_ASTRANAUTICS$WALL_INSET);
        float minY = dy + (hasBelow ? 0.0f : AD_ASTRANAUTICS$WALL_INSET);
        float minZ = dz + (hasNorth ? 0.0f : AD_ASTRANAUTICS$WALL_INSET);
        float maxX = dx + (hasEast ? 1.0f : 1.0f - AD_ASTRANAUTICS$WALL_INSET);
        float maxY = dy + (hasAbove ? 1.0f : 1.0f - AD_ASTRANAUTICS$WALL_INSET);
        float maxZ = dz + (hasSouth ? 1.0f : 1.0f - AD_ASTRANAUTICS$WALL_INSET);

        if (!hasBelow) {
            ad_astranautics$quad(matrix, consumer, color, minX, minY, minZ, maxX, minY, minZ, maxX, minY, maxZ, minX, minY, maxZ);
        }
        if (!hasAbove) {
            ad_astranautics$quad(matrix, consumer, color, minX, maxY, maxZ, maxX, maxY, maxZ, maxX, maxY, minZ, minX, maxY, minZ);
        }
        if (!hasNorth) {
            ad_astranautics$quad(matrix, consumer, color, minX, minY, minZ, minX, maxY, minZ, maxX, maxY, minZ, maxX, minY, minZ);
        }
        if (!hasSouth) {
            ad_astranautics$quad(matrix, consumer, color, maxX, minY, maxZ, maxX, maxY, maxZ, minX, maxY, maxZ, minX, minY, maxZ);
        }
        if (!hasEast) {
            ad_astranautics$quad(matrix, consumer, color, maxX, minY, minZ, maxX, maxY, minZ, maxX, maxY, maxZ, maxX, minY, maxZ);
        }
        if (!hasWest) {
            ad_astranautics$quad(matrix, consumer, color, minX, minY, maxZ, minX, maxY, maxZ, minX, maxY, minZ, minX, minY, minZ);
        }
    }

    @Unique
    private static void ad_astranautics$quad(
            Matrix4f matrix, VertexConsumer consumer, int color,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3
    ) {
        consumer.addVertex(matrix, x0, y0, z0).setColor(color);
        consumer.addVertex(matrix, x1, y1, z1).setColor(color);
        consumer.addVertex(matrix, x2, y2, z2).setColor(color);
        consumer.addVertex(matrix, x3, y3, z3).setColor(color);
    }
}
