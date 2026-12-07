package com.ad_astranautics.core.client.scanner;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;

import java.nio.IntBuffer;

public final class ScanDistortionHelper {

    private static int textureId = -1;
    private static int lastWidth = -1;
    private static int lastHeight = -1;
    private static long currentFrameId = 0L;
    private static long lastCopyFrameId = -1L;

    private ScanDistortionHelper() {}

    public static void onNewFrame() {
        currentFrameId++;
    }

    public static void setup() {
        Minecraft mc = Minecraft.getInstance();
        RenderTarget mainTarget = mc.getMainRenderTarget();
        if (mainTarget == null) {
            return;
        }

        int width = mainTarget.width;
        int height = mainTarget.height;
        if (width <= 0 || height <= 0) {
            return;
        }

        GlStateManager._activeTexture(GL13.GL_TEXTURE0);

        if (textureId == -1 || width != lastWidth || height != lastHeight) {
            if (textureId != -1) {
                GlStateManager._deleteTexture(textureId);
            }
            textureId = GlStateManager._genTexture();
            GlStateManager._bindTexture(textureId);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            GlStateManager._texImage2D(
                    GL11.GL_TEXTURE_2D,
                    0,
                    GL11.GL_RGBA8,
                    width,
                    height,
                    0,
                    GL11.GL_RGBA,
                    GL11.GL_UNSIGNED_BYTE,
                    (IntBuffer) null
            );
            lastWidth = width;
            lastHeight = height;
            lastCopyFrameId = -1L;
        }

        if (lastCopyFrameId != currentFrameId) {
            int prevReadFbo = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
            if (prevReadFbo != mainTarget.frameBufferId) {
                GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, mainTarget.frameBufferId);
            }
            GlStateManager._bindTexture(textureId);
            GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height);
            if (prevReadFbo != mainTarget.frameBufferId) {
                GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, prevReadFbo);
            }
            lastCopyFrameId = currentFrameId;
        }

        RenderSystem.setShaderTexture(0, textureId);
    }

    public static void clear() {
        RenderSystem.setShaderTexture(0, 0);
    }

    public static void release() {
        if (textureId != -1) {
            GlStateManager._deleteTexture(textureId);
            textureId = -1;
            lastWidth = -1;
            lastHeight = -1;
            lastCopyFrameId = -1L;
        }
    }
}
