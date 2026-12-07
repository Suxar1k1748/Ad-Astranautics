package com.ad_astranautics.core.client.scanner;

import com.ad_astranautics.core.client.ClientShaderRegistry;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

public final class PlanetScanWaveRenderer {

    private static final int AZIMUTH_SEGMENTS = 64;
    private static final int TUBE_SEGMENTS = 12;

    private PlanetScanWaveRenderer() {}

    public static void renderWave(float progress) {
        if (progress <= 0.0f || progress >= 1.0f) {
            return;
        }
        ShaderInstance shader = ClientShaderRegistry.getPlanetScanWaveShader();
        if (shader == null) {
            return;
        }
        var progressUniform = shader.getUniform("WaveProgress");
        if (progressUniform != null) {
            progressUniform.set(progress);
        }

        float fadeIn = Mth.clamp(progress / 0.08f, 0.0f, 1.0f);
        float fadeOut = 1.0f - Mth.clamp((progress - 0.48f) / 0.52f, 0.0f, 1.0f);
        float globalAlpha = fadeIn * fadeOut * fadeOut * 0.62f;
        if (globalAlpha <= 0.005f) {
            return;
        }

        float eased = 1.0f - (float) Math.pow(1.0 - progress, 2.35);
        float majorR = 1.35f + eased * 76.0f;
        float tubeR = 0.36f + eased * 2.15f;
        float tubeYScale = 1.45f;
        float centerOffsetY = -0.55f;

        Minecraft mc = Minecraft.getInstance();
        MultiBufferSource.BufferSource bufferSource = mc.renderBuffers().bufferSource();
        PoseStack poseStack = new PoseStack();
        poseStack.translate(0.0f, centerOffsetY, 0.0f);
        Matrix4f mat = poseStack.last().pose();

        VertexConsumer consumer = bufferSource.getBuffer(PlanetScanWaveRenderType.INSTANCE);

        // строим расширяющийся тор (пончик), а затем внутренний шлейф за передним краем волны
        emitTorusShell(consumer, mat, majorR, tubeR, tubeYScale, globalAlpha);
        emitTrailingWake(consumer, mat, majorR, tubeR, eased, globalAlpha);

        bufferSource.endBatch(PlanetScanWaveRenderType.INSTANCE);
    }

    private static void emitTorusShell(
            VertexConsumer consumer,
            Matrix4f mat,
            float majorR,
            float tubeR,
            float tubeYScale,
            float globalAlpha
    ) {
        for (int i = 0; i < AZIMUTH_SEGMENTS; i++) {
            float u0 = (float) i / AZIMUTH_SEGMENTS;
            float u1 = (float) (i + 1) / AZIMUTH_SEGMENTS;
            double a0 = u0 * Math.PI * 2.0;
            double a1 = u1 * Math.PI * 2.0;
            float cosA0 = (float) Math.cos(a0);
            float sinA0 = (float) Math.sin(a0);
            float cosA1 = (float) Math.cos(a1);
            float sinA1 = (float) Math.sin(a1);

            for (int j = 0; j < TUBE_SEGMENTS; j++) {
                float t0 = (float) j / TUBE_SEGMENTS;
                float t1 = (float) (j + 1) / TUBE_SEGMENTS;
                // смещаем фазу так, чтобы v=0..0.45 приходилось на внешнюю/верхнюю дугу тора
                double phi0 = t0 * Math.PI * 2.0;
                double phi1 = t1 * Math.PI * 2.0;

                float cosP0 = (float) Math.cos(phi0);
                float sinP0 = (float) Math.sin(phi0);
                float cosP1 = (float) Math.cos(phi1);
                float sinP1 = (float) Math.sin(phi1);

                float r0 = majorR + tubeR * cosP0;
                float y0 = tubeR * tubeYScale * sinP0;
                float r1 = majorR + tubeR * cosP1;
                float y1 = tubeR * tubeYScale * sinP1;

                float v0 = 0.04f + 0.36f * (0.5f - 0.5f * cosP0);
                float v1 = 0.04f + 0.36f * (0.5f - 0.5f * cosP1);

                int alpha0 = (int) (255.0f * globalAlpha * 0.90f);
                int alpha1 = (int) (255.0f * globalAlpha * 0.90f);

                consumer.addVertex(mat, cosA0 * r0, y0, sinA0 * r0).setUv(u0, v0).setColor(255, 255, 255, alpha0);
                consumer.addVertex(mat, cosA1 * r0, y0, sinA1 * r0).setUv(u1, v0).setColor(255, 255, 255, alpha0);
                consumer.addVertex(mat, cosA1 * r1, y1, sinA1 * r1).setUv(u1, v1).setColor(255, 255, 255, alpha1);
                consumer.addVertex(mat, cosA0 * r1, y1, sinA0 * r1).setUv(u0, v1).setColor(255, 255, 255, alpha1);
            }
        }
    }

    private static void emitTrailingWake(
            VertexConsumer consumer,
            Matrix4f mat,
            float majorR,
            float tubeR,
            float eased,
            float globalAlpha
    ) {
        float outerWakeR = Math.max(0.4f, majorR - tubeR * 0.35f);
        float innerWakeR = Math.max(0.25f, outerWakeR - (tubeR * 3.8f + eased * 11.5f));
        if (outerWakeR - innerWakeR <= 0.1f) {
            return;
        }

        final int wakeRings = 4;
        for (int r = 0; r < wakeRings; r++) {
            float k0 = (float) r / wakeRings;
            float k1 = (float) (r + 1) / wakeRings;
            float rad0 = Mth.lerp(k0, outerWakeR, innerWakeR);
            float rad1 = Mth.lerp(k1, outerWakeR, innerWakeR);

            float v0 = Mth.lerp(k0, 0.34f, 1.0f);
            float v1 = Mth.lerp(k1, 0.34f, 1.0f);
            int a0 = (int) (255.0f * globalAlpha * 0.78f * (1.0f - k0));
            int a1 = (int) (255.0f * globalAlpha * 0.78f * (1.0f - k1));

            for (int i = 0; i < AZIMUTH_SEGMENTS; i++) {
                float u0 = (float) i / AZIMUTH_SEGMENTS;
                float u1 = (float) (i + 1) / AZIMUTH_SEGMENTS;
                double ang0 = u0 * Math.PI * 2.0;
                double ang1 = u1 * Math.PI * 2.0;
                float cos0 = (float) Math.cos(ang0);
                float sin0 = (float) Math.sin(ang0);
                float cos1 = (float) Math.cos(ang1);
                float sin1 = (float) Math.sin(ang1);

                consumer.addVertex(mat, cos0 * rad0, 0.0f, sin0 * rad0).setUv(u0, v0).setColor(255, 255, 255, a0);
                consumer.addVertex(mat, cos1 * rad0, 0.0f, sin1 * rad0).setUv(u1, v0).setColor(255, 255, 255, a0);
                consumer.addVertex(mat, cos1 * rad1, 0.0f, sin1 * rad1).setUv(u1, v1).setColor(255, 255, 255, a1);
                consumer.addVertex(mat, cos0 * rad1, 0.0f, sin0 * rad1).setUv(u0, v1).setColor(255, 255, 255, a1);
            }
        }
    }
}
