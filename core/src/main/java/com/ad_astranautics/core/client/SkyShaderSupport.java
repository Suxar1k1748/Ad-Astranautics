package com.ad_astranautics.core.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.lwjgl.opengl.GL11;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Package-private OpenGL/shader helpers shared across the custom sky renderers.
 */
final class SkyShaderSupport {

    private SkyShaderSupport() {}

    static void setInt(ShaderInstance shader, String name, int value) {
        var uniform = shader.safeGetUniform(name);
        if (uniform != null) {
            uniform.set(value);
        }
    }

    static void setFloat(ShaderInstance shader, String name, float value) {
        var uniform = shader.safeGetUniform(name);
        if (uniform != null) {
            uniform.set(value);
        }
    }

    static void setVec3(ShaderInstance shader, String name, float x, float y, float z) {
        var uniform = shader.safeGetUniform(name);
        if (uniform != null) {
            uniform.set(x, y, z);
        }
    }

    static void setMat4(ShaderInstance shader, String name, Matrix4f value) {
        var uniform = shader.safeGetUniform(name);
        if (uniform != null) {
            uniform.set(value);
        }
    }

    static void drawAdditivePass(
            VertexBuffer buffer,
            Matrix4f modelView,
            Matrix4f projection,
            Supplier<ShaderInstance> shaderSupplier,
            boolean separateAlphaZeroOne,
            Consumer<ShaderInstance> uniformSetter
    ) {
        ShaderInstance shader = shaderSupplier.get();
        if (shader == null || buffer == null) return;

        Matrix4fStack poseStack = RenderSystem.getModelViewStack();
        poseStack.pushMatrix();
        try {
            poseStack.set(modelView);
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setShader(shaderSupplier);

            setMat4(shader, "CustomModelViewMat", modelView);
            setMat4(shader, "CustomProjMat", projection);
            uniformSetter.accept(shader);

            RenderSystem.enableBlend();
            if (separateAlphaZeroOne) {
                RenderSystem.blendFuncSeparate(
                        GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE,
                        GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE
                );
            } else {
                RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            }
            RenderSystem.depthMask(false);
            RenderSystem.disableDepthTest();
            RenderSystem.disableCull();

            buffer.bind();
            buffer.drawWithShader(poseStack, projection, shader);
            VertexBuffer.unbind();
        } finally {
            RenderSystem.defaultBlendFunc();
            poseStack.popMatrix();
            RenderSystem.applyModelViewMatrix();
        }
    }

    static void drawLayeredRoundedSun(
            Matrix4fStack poseStack,
            Matrix4f projection,
            VertexBuffer sunBuf,
            double baseRadius,
            int maxShellIndex,
            int subSteps,
            float[] scales,
            int[][] colors,
            float visibility
    ) {
        ShaderInstance posColorShader = GameRenderer.getPositionColorShader();
        if (sunBuf == null || posColorShader == null) return;

        sunBuf.bind();
        for (int i = maxShellIndex; i >= 0; i--) {
            for (int step = subSteps; step > 0; step--) {
                float t = step / (float) subSteps;
                float sc = scales[i] + (scales[i + 1] - scales[i]) * t;
                int rc = (int) (colors[i][0] + (colors[i + 1][0] - colors[i][0]) * t);
                int gc = (int) (colors[i][1] + (colors[i + 1][1] - colors[i][1]) * t);
                int bc = (int) (colors[i][2] + (colors[i + 1][2] - colors[i][2]) * t);
                int ac = Math.round(((colors[i][3] + (colors[i + 1][3] - colors[i][3]) * t) / (float) subSteps) * visibility);
                if (ac > 0) {
                    drawSunShell(poseStack, projection, sunBuf, posColorShader, (float) (baseRadius * sc), rc, gc, bc, ac);
                }
            }
        }

        int coreA = Math.round(colors[0][3] * visibility);
        if (coreA > 0) {
            drawSunShell(poseStack, projection, sunBuf, posColorShader, (float) (baseRadius * scales[0]),
                    colors[0][0], colors[0][1], colors[0][2], coreA);
        }
        VertexBuffer.unbind();
    }

    private static void drawSunShell(
            Matrix4fStack poseStack,
            Matrix4f projection,
            VertexBuffer sunBuf,
            ShaderInstance shader,
            float scale,
            int r, int g, int b, int a
    ) {
        poseStack.pushMatrix();
        poseStack.scale(scale, scale, scale);
        RenderSystem.applyModelViewMatrix();
        RenderSystem.setShaderColor(r / 255.0f, g / 255.0f, b / 255.0f, a / 255.0f);
        sunBuf.drawWithShader(poseStack, projection, shader);
        poseStack.popMatrix();
    }

    static VertexBuffer uploadStaticBuffer(VertexFormat.Mode mode, VertexFormat format, Consumer<BufferBuilder> fill) {
        VertexBuffer vb = new VertexBuffer(VertexBuffer.Usage.STATIC);
        BufferBuilder bb = Tesselator.getInstance().begin(mode, format);
        fill.accept(bb);
        vb.bind();
        vb.upload(bb.buildOrThrow());
        VertexBuffer.unbind();
        return vb;
    }

    static void restoreStandardSkyState() {
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        GL11.glCullFace(GL11.GL_BACK);
        RenderSystem.enableDepthTest();
        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();
    }
}
