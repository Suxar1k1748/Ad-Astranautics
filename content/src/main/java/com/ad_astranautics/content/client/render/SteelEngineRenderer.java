package com.ad_astranautics.content.client.render;

import com.ad_astranautics.content.ModBlocks.SteelEngineBlock;
import com.ad_astranautics.content.block.entity.SteelEngineBlockEntity;
import com.ad_astranautics.content.client.ClientEvents;
import com.ad_astranautics.content.client.SteelEngineClientHelper;
import com.ad_astranautics.content.client.sound.SteelEngineClientSoundHelper;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.List;

public class SteelEngineRenderer implements BlockEntityRenderer<SteelEngineBlockEntity> {

    private static final float NOZZLE_BASE_RADIUS = 0.255f;
    private static final int MAX_VIEW_DISTANCE = 512;
    private static final int LENGTH_SEGMENTS = 6;

    public SteelEngineRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(SteelEngineBlockEntity blockEntity, float partialTick, PoseStack poseStack, MultiBufferSource buffer, int packedLight, int packedOverlay) {
        BlockState state = blockEntity.getBlockState();
        int power = state.hasProperty(SteelEngineBlock.POWER) ? state.getValue(SteelEngineBlock.POWER) : 0;
        boolean lit = state.hasProperty(SteelEngineBlock.LIT) && state.getValue(SteelEngineBlock.LIT);
        boolean active = lit || blockEntity.isRunning() || blockEntity.getFluidAmount() > 0;
        if (power <= 0 || !active) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        if (!mc.isPaused()) {
            ClientSubLevel csl = Sable.HELPER.getContainingClient(blockEntity.getBlockPos());
            if (csl != null) {
                SteelEngineClientHelper.clientTick(blockEntity, power, lit, active);
                ClientEvents.CLIENT_ACTIVE_ENGINES.add(blockEntity);
                SteelEngineClientSoundHelper.updateSound(blockEntity, true);
            }
        }
        if (blockEntity.activeFlameLength <= 0.05f) {
            float nominalLength = blockEntity.getEffectiveFlameLength(power);
            blockEntity.activeFlameLength = nominalLength;
            blockEntity.prevFlameLength = nominalLength;
        }

        if (!(blockEntity.getLevel() instanceof ClientLevel)) {
            float nominalLength = blockEntity.getEffectiveFlameLength(power);
            blockEntity.prevFlameLength = blockEntity.activeFlameLength;
            blockEntity.activeFlameLength = Mth.lerp(0.25f, blockEntity.activeFlameLength, nominalLength);
            float flameLength = Mth.lerp(partialTick, blockEntity.prevFlameLength, blockEntity.activeFlameLength);
            if (flameLength > 0.05f) {
                renderFlameInPlace(blockEntity, state, power, flameLength, poseStack, buffer);
            }
        }
    }

    private static void renderFlameInPlace(
            SteelEngineBlockEntity engine,
            BlockState state,
            int power,
            float flameLength,
            PoseStack poseStack,
            MultiBufferSource buffer
    ) {
        poseStack.pushPose();
        poseStack.translate(0.5, 0.5, 0.5);
        Direction facing = state.hasProperty(SteelEngineBlock.FACING) ? state.getValue(SteelEngineBlock.FACING) : Direction.NORTH;
        Direction exhaustDir = facing.getOpposite();
        switch (exhaustDir) {
            case SOUTH -> {}
            case NORTH -> poseStack.mulPose(Axis.YP.rotationDegrees(180));
            case EAST -> poseStack.mulPose(Axis.YP.rotationDegrees(90));
            case WEST -> poseStack.mulPose(Axis.YP.rotationDegrees(270));
            case UP -> poseStack.mulPose(Axis.XP.rotationDegrees(-90));
            case DOWN -> poseStack.mulPose(Axis.XP.rotationDegrees(90));
        }
        poseStack.translate(0.0, -0.015625, 0.29);

        Matrix4f mat = poseStack.last().pose();
        VertexConsumer flameConsumer = buffer.getBuffer(SteelEngineFlameRenderType.PONDER_INSTANCE);

        boolean cryo = engine.isRunningCryoFuel();
        float[][] palette = cryo ? SteelEngineBlockEntity.CRYO_FLAME_COLORS : SteelEngineBlockEntity.FLAME_COLORS;
        float[] colorRgb = palette[Math.min(15, Math.max(0, power))];
        int r = (int) (colorRgb[0] * 255);
        int g = (int) (colorRgb[1] * 255);
        int b = (int) (colorRgb[2] * 255);
        int outerAlpha = (int) (222 + (power / 15.0f) * 33);

        if (power >= 2) {
            float innerLength = flameLength * (0.50f + (power / 15.0f) * 0.18f);
            float innerHalfSize = NOZZLE_BASE_RADIUS * 0.52f;
            int coreAlpha = Math.min(255, outerAlpha + 24);
            int coreR = cryo ? 218 : 255;
            int coreG = 250;
            int coreB = cryo ? 255 : 224;
            renderStraightSquareFlameMesh(flameConsumer, mat, innerLength, innerHalfSize, coreR, coreG, coreB, coreAlpha, true);
        }

        renderStraightSquareFlameMesh(flameConsumer, mat, flameLength, NOZZLE_BASE_RADIUS, r, g, b, outerAlpha, false);
        poseStack.popPose();
    }

    public static void renderActiveFlames(Camera camera, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel currentLevel = mc.level;
        if (currentLevel == null || ClientEvents.CLIENT_ACTIVE_ENGINES.isEmpty()) {
            return;
        }

        List<SteelEngineBlockEntity> snapshot;
        synchronized (ClientEvents.CLIENT_ACTIVE_ENGINES) {
            snapshot = new ArrayList<>(ClientEvents.CLIENT_ACTIVE_ENGINES);
        }

        Vec3 camPos = camera.getPosition();
        double maxDistSq = (double) MAX_VIEW_DISTANCE * MAX_VIEW_DISTANCE;

        record EngineDrawData(SteelEngineBlockEntity engine, ClientSubLevel subLevel, int power, float flameLength) {}
        List<EngineDrawData> visibleEngines = null;

        for (SteelEngineBlockEntity engine : snapshot) {
            if (engine == null || engine.isRemoved() || engine.getLevel() == null) {
                continue;
            }
            BlockState state = engine.getBlockState();
            int power = state.hasProperty(SteelEngineBlock.POWER) ? state.getValue(SteelEngineBlock.POWER) : 0;
            boolean lit = state.hasProperty(SteelEngineBlock.LIT) && state.getValue(SteelEngineBlock.LIT);
            boolean active = lit || engine.isRunning() || engine.getFluidAmount() > 0;
            if (power <= 0 || !active) {
                continue;
            }

            BlockPos blockPos = engine.getBlockPos();
            ClientSubLevel csl = Sable.HELPER.getContainingClient(blockPos);
            if (csl != null) {
                if (csl.isRemoved() || csl.getLevel() != currentLevel) {
                    continue;
                }
            } else if (engine.getLevel() != currentLevel) {
                continue;
            }

            Vec3 worldPos = engine.getRenderWorldPosition();
            if (worldPos.distanceToSqr(camPos) > maxDistSq) {
                continue;
            }

            float nominalLength = engine.getEffectiveFlameLength(power);
            float flameLength = Mth.lerp(partialTick, engine.prevFlameLength, engine.activeFlameLength);
            if (flameLength <= 0.05f) {
                flameLength = nominalLength;
                engine.activeFlameLength = nominalLength;
                engine.prevFlameLength = nominalLength;
            }
            if (flameLength <= 0.05f) {
                continue;
            }

            if (visibleEngines == null) {
                visibleEngines = new ArrayList<>();
            }
            visibleEngines.add(new EngineDrawData(engine, csl, power, flameLength));
        }

        if (visibleEngines == null || visibleEngines.isEmpty()) {
            return;
        }

        MultiBufferSource.BufferSource bufferSource = mc.renderBuffers().bufferSource();
        PoseStack poseStack = new PoseStack();

        VertexConsumer distConsumer = bufferSource.getBuffer(SteelEngineDistortionRenderType.INSTANCE);
        for (EngineDrawData item : visibleEngines) {
            poseStack.pushPose();
            pushNozzleTransform(poseStack, item.engine(), item.subLevel(), camPos, partialTick);
            int boundaryAlpha = (int) (255 * 0.34f * (0.35f + 0.65f * (item.power() / 15.0f)));
            renderStraightSquareDistortionMesh(distConsumer, poseStack.last().pose(), item.flameLength(), NOZZLE_BASE_RADIUS, boundaryAlpha);
            poseStack.popPose();
        }
        bufferSource.endBatch(SteelEngineDistortionRenderType.INSTANCE);

        VertexConsumer flameConsumer = bufferSource.getBuffer(SteelEngineFlameRenderType.INSTANCE);
        for (EngineDrawData item : visibleEngines) {
            poseStack.pushPose();
            pushNozzleTransform(poseStack, item.engine(), item.subLevel(), camPos, partialTick);
            Matrix4f mat = poseStack.last().pose();

            int power = item.power();
            float flameLength = item.flameLength();
            boolean cryo = item.engine().isRunningCryoFuel();
            float[][] palette = cryo ? SteelEngineBlockEntity.CRYO_FLAME_COLORS : SteelEngineBlockEntity.FLAME_COLORS;
            float[] colorRgb = palette[Math.min(15, Math.max(0, power))];
            int r = (int) (colorRgb[0] * 255);
            int g = (int) (colorRgb[1] * 255);
            int b = (int) (colorRgb[2] * 255);
            int outerAlpha = (int) (222 + (power / 15.0f) * 33);

            if (power >= 2) {
                float innerLength = flameLength * (0.50f + (power / 15.0f) * 0.18f);
                float innerHalfSize = NOZZLE_BASE_RADIUS * 0.52f;
                int coreAlpha = Math.min(255, outerAlpha + 24);
                int coreR = cryo ? 218 : 255;
                int coreG = 250;
                int coreB = cryo ? 255 : 224;
                renderStraightSquareFlameMesh(flameConsumer, mat, innerLength, innerHalfSize, coreR, coreG, coreB, coreAlpha, true);
            }

            renderStraightSquareFlameMesh(flameConsumer, mat, flameLength, NOZZLE_BASE_RADIUS, r, g, b, outerAlpha, false);
            poseStack.popPose();
        }
        bufferSource.endBatch(SteelEngineFlameRenderType.INSTANCE);
    }

    private static void pushNozzleTransform(
            PoseStack poseStack,
            SteelEngineBlockEntity engine,
            ClientSubLevel csl,
            Vec3 camPos,
            float partialTick
    ) {
        BlockPos pos = engine.getBlockPos();
        if (csl != null) {
            Pose3dc pose = csl.renderPose(partialTick);
            Vector3dc shipPos = pose.position();
            Vector3dc rotPoint = pose.rotationPoint();

            poseStack.translate(shipPos.x() - camPos.x, shipPos.y() - camPos.y, shipPos.z() - camPos.z);
            poseStack.mulPose(new Quaternionf(pose.orientation()));
            poseStack.translate(
                    pos.getX() + 0.5 - rotPoint.x(),
                    pos.getY() + 0.5 - rotPoint.y(),
                    pos.getZ() + 0.5 - rotPoint.z()
            );
        } else {
            poseStack.translate(
                    pos.getX() + 0.5 - camPos.x,
                    pos.getY() + 0.5 - camPos.y,
                    pos.getZ() + 0.5 - camPos.z
            );
        }

        Direction facing = engine.getBlockState().getValue(SteelEngineBlock.FACING);
        Direction exhaustDir = facing.getOpposite();
        switch (exhaustDir) {
            case SOUTH -> {}
            case NORTH -> poseStack.mulPose(Axis.YP.rotationDegrees(180));
            case EAST -> poseStack.mulPose(Axis.YP.rotationDegrees(90));
            case WEST -> poseStack.mulPose(Axis.YP.rotationDegrees(270));
            case UP -> poseStack.mulPose(Axis.XP.rotationDegrees(-90));
            case DOWN -> poseStack.mulPose(Axis.XP.rotationDegrees(90));
        }

        poseStack.translate(0.0, -0.015625, 0.29);
    }

    private static void renderStraightSquareFlameMesh(
            VertexConsumer consumer,
            Matrix4f mat,
            float totalLength,
            float baseHalfSize,
            int r,
            int g,
            int b,
            int a,
            boolean includeCrossVanes
    ) {

        float capHalf = baseHalfSize * 0.96f;
        consumer.addVertex(mat, -capHalf, -capHalf, 0.005f).setUv(0.125f, 0.02f).setColor(r, g, b, a);
        consumer.addVertex(mat,  capHalf, -capHalf, 0.005f).setUv(0.375f, 0.02f).setColor(r, g, b, a);
        consumer.addVertex(mat,  capHalf,  capHalf, 0.005f).setUv(0.375f, 0.08f).setColor(r, g, b, a);
        consumer.addVertex(mat, -capHalf,  capHalf, 0.005f).setUv(0.125f, 0.08f).setColor(r, g, b, a);

        float endTaper = includeCrossVanes ? 0.52f : 0.62f;

        for (int j = 0; j < LENGTH_SEGMENTS; j++) {
            float u0 = (float) j / LENGTH_SEGMENTS;
            float u1 = (float) (j + 1) / LENGTH_SEGMENTS;

            float z0 = u0 * totalLength;
            float z1 = u1 * totalLength;

            float s0 = baseHalfSize * Mth.lerp(u0, 1.0f, endTaper);
            float s1 = baseHalfSize * Mth.lerp(u1, 1.0f, endTaper);

            int a0 = (int) (a * Math.max(0.0f, 1.0f - u0 * 0.92f));
            int a1 = (int) (a * Math.max(0.0f, 1.0f - u1 * 0.92f));

            emitSquareRingQuads(consumer, mat, z0, z1, s0, s1, u0, u1, r, g, b, a0, a1);

            if (includeCrossVanes) {
                float cs0 = s0 * 0.92f;
                float cs1 = s1 * 0.92f;
                addQuad(consumer, mat, -cs0, 0f, z0, +cs0, 0f, z0, +cs1, 0f, z1, -cs1, 0f, z1, 0.0f, 0.25f, u0, u1, r, g, b, a0, a1);
                addQuad(consumer, mat, 0f, -cs0, z0, 0f, +cs0, z0, 0f, +cs1, z1, 0f, -cs1, z1, 0.25f, 0.50f, u0, u1, r, g, b, a0, a1);
            }
        }
    }

    private static void renderStraightSquareDistortionMesh(
            VertexConsumer consumer,
            Matrix4f mat,
            float flameLength,
            float baseHalfSize,
            int alphaInt
    ) {
        float totalDistLength = flameLength + 0.9f;
        float distHalfSize = baseHalfSize + 0.045f;
        int lengthSegs = 6;

        for (int j = 0; j < lengthSegs; j++) {
            float u0 = (float) j / lengthSegs;
            float u1 = (float) (j + 1) / lengthSegs;

            float z0 = u0 * totalDistLength;
            float z1 = u1 * totalDistLength;

            float s0 = distHalfSize * (1.0f - u0 * 0.38f);
            float s1 = distHalfSize * (1.0f - u1 * 0.38f);

            float fade0 = z0 > flameLength ? Math.max(0.0f, 1.0f - (z0 - flameLength) / 0.9f) : 1.0f;
            float fade1 = z1 > flameLength ? Math.max(0.0f, 1.0f - (z1 - flameLength) / 0.9f) : 1.0f;

            int a0 = (int) (alphaInt * fade0);
            int a1 = (int) (alphaInt * fade1);
            if (a0 <= 0 && a1 <= 0) {
                continue;
            }

            emitSquareRingQuads(consumer, mat, z0, z1, s0, s1, u0, u1, 255, 255, 255, a0, a1);
        }
    }

    private static void emitSquareRingQuads(
            VertexConsumer consumer,
            Matrix4f mat,
            float z0,
            float z1,
            float s0,
            float s1,
            float u0,
            float u1,
            int r,
            int g,
            int b,
            int a0,
            int a1
    ) {
        for (int f = 0; f < 4; f++) {
            float frac0 = f / 4.0f;
            float frac1 = (f + 1) / 4.0f;
            float x00, y00, x10, y10, x01, y01, x11, y11;
            switch (f) {
                case 0 -> {
                    x00 = -s0; y00 = +s0; x10 = +s0; y10 = +s0;
                    x01 = -s1; y01 = +s1; x11 = +s1; y11 = +s1;
                }
                case 1 -> {
                    x00 = +s0; y00 = +s0; x10 = +s0; y10 = -s0;
                    x01 = +s1; y01 = +s1; x11 = +s1; y11 = -s1;
                }
                case 2 -> {
                    x00 = +s0; y00 = -s0; x10 = -s0; y10 = -s0;
                    x01 = +s1; y01 = -s1; x11 = -s1; y11 = -s1;
                }
                default -> {
                    x00 = -s0; y00 = -s0; x10 = -s0; y10 = +s0;
                    x01 = -s1; y01 = -s1; x11 = -s1; y11 = +s1;
                }
            }
            addQuad(consumer, mat, x00, y00, z0, x10, y10, z0, x11, y11, z1, x01, y01, z1, frac0, frac1, u0, u1, r, g, b, a0, a1);
        }
    }

    private static void addQuad(
            VertexConsumer consumer, Matrix4f mat,
            float x00, float y00, float z0,
            float x10, float y10, float z0b,
            float x11, float y11, float z1,
            float x01, float y01, float z1b,
            float u0, float u1, float v0, float v1,
            int r, int g, int b, int a0, int a1
    ) {
        consumer.addVertex(mat, x00, y00, z0).setUv(u0, v0).setColor(r, g, b, a0);
        consumer.addVertex(mat, x10, y10, z0b).setUv(u1, v0).setColor(r, g, b, a0);
        consumer.addVertex(mat, x11, y11, z1).setUv(u1, v1).setColor(r, g, b, a1);
        consumer.addVertex(mat, x01, y01, z1b).setUv(u0, v1).setColor(r, g, b, a1);
    }

    @Override
    public int getViewDistance() {
        return MAX_VIEW_DISTANCE;
    }

    @Override
    public boolean shouldRenderOffScreen(SteelEngineBlockEntity blockEntity) {
        return true;
    }

    @Override
    public boolean shouldRender(SteelEngineBlockEntity blockEntity, Vec3 cameraPos) {
        double maxDistSq = (double) MAX_VIEW_DISTANCE * MAX_VIEW_DISTANCE;

        return blockEntity.getRenderWorldPosition().distanceToSqr(cameraPos) <= maxDistSq
                || blockEntity.getBlockPos().getCenter().distanceToSqr(cameraPos) <= maxDistSq;
    }

    @Override
    public AABB getRenderBoundingBox(SteelEngineBlockEntity blockEntity) {
        BlockPos pos = blockEntity.getBlockPos();
        AABB base = new AABB(pos).inflate(0.5);
        BlockState state = blockEntity.getBlockState();
        if (state.hasProperty(SteelEngineBlock.FACING)) {
            Direction exhaustDir = state.getValue(SteelEngineBlock.FACING).getOpposite();
            double reach = SteelEngineBlockEntity.MAX_FLAME_LENGTH + 0.5;
            return base.expandTowards(
                    exhaustDir.getStepX() * reach,
                    exhaustDir.getStepY() * reach,
                    exhaustDir.getStepZ() * reach
            );
        }
        return base.inflate(SteelEngineBlockEntity.MAX_FLAME_LENGTH);
    }
}
