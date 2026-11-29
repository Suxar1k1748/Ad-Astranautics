package com.ad_astranautics.core.client.notice;

import com.ad_astranautics.core.config.Config;
import com.ad_astranautics.core.notice.AlphaNoticeInfo;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

public class AlphaNoticeScreen extends Screen {

    private static final float OPEN_DURATION_MS = 620.0f;
    private static final float CLOSE_DURATION_MS = 230.0f;

    @Nullable
    private final Screen parent;
    private final boolean openedFromButton;
    private final float originX;
    private final float originY;
    private final long openStartMs;

    private boolean closing = false;
    private long closeStartMs = 0L;
    private boolean markedShown = false;

    private int panelW;
    private int panelH;
    private int panelLeft;
    private int panelTop;

    public AlphaNoticeScreen(@Nullable Screen parent, boolean openedFromButton, float originX, float originY) {
        super(Component.translatable("ad_astranautics.alpha_notice.header"));
        this.parent = parent;
        this.openedFromButton = openedFromButton;
        this.originX = originX;
        this.originY = originY;
        this.openStartMs = Util.getMillis();
    }

    @Override
    protected void init() {
        super.init();
        if (parent != null) {
            parent.resize(minecraft, width, height);
        }

        panelW = Math.min(404, width - 28);
        panelH = Math.min(242, height - 24);
        panelLeft = (width - panelW) / 2;
        panelTop = (height - panelH) / 2;

        HologramButton topCloseBtn = new HologramButton(
                panelLeft + panelW - 22,
                panelTop + 7,
                14,
                12,
                Component.literal("X"),
                true,
                b -> startClosing()
        );
        addRenderableWidget(topCloseBtn);

        int btnY = panelTop + panelH - 29;

        HologramButton discordBtn = new HologramButton(
                panelLeft + 14,
                btnY,
                92,
                18,
                Component.translatable("ad_astranautics.alpha_notice.discord_button"),
                false,
                b -> ConfirmLinkScreen.confirmLinkNow(this, AlphaNoticeInfo.DISCORD_URL)
        );
        discordBtn.setTooltip(Tooltip.create(Component.literal(AlphaNoticeInfo.DISCORD_URL)));
        addRenderableWidget(discordBtn);

        boolean hasGithub = AlphaNoticeInfo.hasGithubUrl();
        HologramButton githubBtn = new HologramButton(
                panelLeft + 112,
                btnY,
                92,
                18,
                Component.translatable(hasGithub
                        ? "ad_astranautics.alpha_notice.github_button"
                        : "ad_astranautics.alpha_notice.github_soon"),
                false,
                b -> {
                    if (AlphaNoticeInfo.hasGithubUrl()) {
                        ConfirmLinkScreen.confirmLinkNow(this, AlphaNoticeInfo.GITHUB_URL);
                    }
                }
        );
        githubBtn.active = hasGithub;
        githubBtn.setTooltip(Tooltip.create(
                hasGithub
                        ? Component.literal(AlphaNoticeInfo.GITHUB_URL)
                        : Component.translatable("ad_astranautics.alpha_notice.github_soon_tooltip")
        ));
        addRenderableWidget(githubBtn);

        HologramButton closeBtn = new HologramButton(
                panelLeft + panelW - 102,
                btnY,
                88,
                18,
                Component.translatable("ad_astranautics.alpha_notice.close_button"),
                false,
                b -> startClosing()
        );
        addRenderableWidget(closeBtn);
    }

    private void startClosing() {
        if (closing) return;
        markAcknowledged();
        closing = true;
        closeStartMs = Util.getMillis();
    }

    private void markAcknowledged() {
        if (!markedShown) {
            markedShown = true;
            Config.markAlphaNoticeShown();
        }
    }

    @Override
    public void onClose() {
        startClosing();
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            startClosing();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void renderBackground(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
    }

    private void renderParentWithoutButtons(GuiGraphics gg, float partialTick) {
        if (parent == null) return;
        List<AbstractWidget> hiddenWidgets = new ArrayList<>();
        for (GuiEventListener child : parent.children()) {
            if (child instanceof AbstractWidget w && w.visible) {
                w.visible = false;
                hiddenWidgets.add(w);
            }
        }
        try {
            parent.render(gg, -1000, -1000, partialTick);
            gg.flush();
        } finally {
            for (AbstractWidget w : hiddenWidgets) {
                w.visible = true;
            }
        }
    }

    @Override
    public void render(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        long now = Util.getMillis();

        if (parent != null) {
            renderParentWithoutButtons(gg, partialTick);
        } else {
            super.renderBackground(gg, mouseX, mouseY, partialTick);
        }

        float animT;
        if (closing) {
            float ct = Mth.clamp((now - closeStartMs) / CLOSE_DURATION_MS, 0.0f, 1.0f);
            animT = 1.0f - ct;
            if (ct >= 1.0f) {
                if (minecraft != null) {
                    minecraft.setScreen(parent);
                }
                return;
            }
        } else {
            animT = Mth.clamp((now - openStartMs) / OPEN_DURATION_MS, 0.0f, 1.0f);
        }

        gg.fill(0, 0, width, height, (Math.round(animT * 0x62) << 24) | 0x00070B);

        float eased = 1.0f - (float) Math.pow(1.0f - animT, 2.6);
        float targetCx = panelLeft + panelW * 0.5f;
        float targetCy = panelTop + panelH * 0.5f;
        float startX = openedFromButton ? originX : targetCx;
        float startY = openedFromButton ? originY : targetCy;

        float cx = Mth.lerp(eased, startX, targetCx);
        float cy = Mth.lerp(eased, startY, targetCy);
        float baseScale = Mth.lerp(eased, openedFromButton ? 0.07f : 0.14f, 1.0f);

        float rawGlitch = animT < 0.96f ? (1.0f - animT) : 0.0f;
        float glitchStrength = (float) Math.pow(rawGlitch, 1.15);
        long glitchStep = now / 24L;

        float snapX = pseudoNoise(glitchStep * 3L) * 22.0f * glitchStrength;
        float snapY = pseudoNoise(glitchStep * 11L + 7L) * 9.0f * glitchStrength;
        if (!closing && animT > 0.58f && animT < 0.88f && (glitchStep % 4 == 0)) {
            snapX += pseudoNoise(glitchStep * 29L) * 14.0f * (1.0f - animT);
        }

        float scaleX = baseScale * (1.0f + pseudoNoise(glitchStep * 13L + 5L) * 0.24f * glitchStrength);
        float scaleY = baseScale * (1.0f + pseudoNoise(glitchStep * 17L + 2L) * 0.18f * glitchStrength);

        long idlePulse = now % 3400L;
        float idleGlitch = (animT >= 0.99f && !closing && idlePulse < 110L) ? 0.35f : 0.0f;
        float splitOffset = Math.max(glitchStrength * 20.0f, idleGlitch * 8.0f);

        if (splitOffset > 0.8f) {
            float ghostJitter = pseudoNoise(glitchStep * 5L);
            renderGhostLayer(gg, cx + snapX - splitOffset * (0.7f + 0.5f * Math.abs(ghostJitter)), cy + snapY,
                    scaleX, scaleY, animT * 0.38f, 0x6622D4FF);
            renderGhostLayer(gg, cx + snapX + splitOffset * (0.7f + 0.5f * Math.abs(pseudoNoise(glitchStep * 7L))), cy + snapY,
                    scaleX, scaleY, animT * 0.32f, 0x5588FFFF);
        }

        PoseStack pose = gg.pose();
        pose.pushPose();
        pose.translate(cx + snapX, cy + snapY, 0.0f);
        pose.scale(Math.max(0.02f, scaleX), Math.max(0.02f, scaleY), 1.0f);
        pose.translate(-panelW * 0.5f, -panelH * 0.5f, 0.0f);

        renderHologramPanel(gg, now, animT, glitchStrength, idleGlitch, glitchStep,
                mouseX, mouseY, cx + snapX, cy + snapY, scaleX, scaleY);

        pose.pushPose();
        pose.translate(-panelLeft, -panelTop, 0.0f);
        int localMouseX = animT >= 0.99f ? mouseX : -1000;
        int localMouseY = animT >= 0.99f ? mouseY : -1000;
        for (Renderable renderable : this.renderables) {
            renderable.render(gg, localMouseX, localMouseY, partialTick);
        }
        pose.popPose();

        pose.popPose();

        if (animT >= 0.99f && !closing && minecraft != null) {
            for (Renderable r : this.renderables) {
                if (r instanceof HologramButton hb && hb.isHoveredOrFocused() && hb.getTooltip() != null) {
                    setTooltipForNextRenderPass(hb.getTooltip().toCharSequence(minecraft));
                    break;
                }
            }
        }
    }

    private void renderGhostLayer(
            GuiGraphics gg, float cx, float cy, float scaleX, float scaleY, float alphaMult, int tintColor
    ) {
        PoseStack pose = gg.pose();
        pose.pushPose();
        pose.translate(cx, cy, 0.0f);
        pose.scale(Math.max(0.02f, scaleX), Math.max(0.02f, scaleY), 1.0f);
        pose.translate(-panelW * 0.5f, -panelH * 0.5f, 0.0f);

        int fill = applyAlpha(tintColor, alphaMult);
        int frame = applyAlpha(0xAA74F8FF, alphaMult);

        int bands = 4;
        int bandH = Math.max(8, panelH / bands);
        for (int i = 0; i < bands; i++) {
            int y0 = i * bandH + (i % 2 == 0 ? 2 : 0);
            int y1 = Math.min(panelH, y0 + bandH - 4);
            int xShift = (i % 2 == 0 ? -5 : 6);
            gg.fill(xShift, y0, panelW + xShift, y1, fill);
            gg.fill(xShift, y0, panelW + xShift, y0 + 1, frame);
        }

        pose.popPose();
    }

    private void renderHologramPanel(
            GuiGraphics gg,
            long now,
            float animT,
            float glitchStrength,
            float idleGlitch,
            long glitchStep,
            int mouseX,
            int mouseY,
            float panelCenterX,
            float panelCenterY,
            float scaleX,
            float scaleY
    ) {
        int flickerAlpha = 255;
        if (glitchStrength > 0.04f && (glitchStep % 3 == 0)) {
            flickerAlpha = 165;
        }
        int bgAlpha = Math.round(0xB8 * animT * (flickerAlpha / 255f));
        int bgColor = (bgAlpha << 24) | 0x07232C;
        gg.fill(0, 0, panelW, panelH, bgColor);

        int innerLeft = 8;
        int innerTop = 24;
        int innerRight = panelW - 8;
        int innerBottom = panelH - 8;
        gg.fill(innerLeft, innerTop, innerRight, innerBottom, applyAlpha(0x28175A6E, animT));
        gg.fill(innerLeft, innerTop, innerRight, innerTop + 14, applyAlpha(0x4E23829C, animT));

        int gridColor = applyAlpha(0x2442C6E4, animT);
        for (int gx = 12; gx < panelW; gx += 14) {
            gg.fill(gx, 1, gx + 1, panelH - 1, gridColor);
        }
        for (int gy = 12; gy < panelH; gy += 14) {
            gg.fill(1, gy, panelW - 1, gy + 1, gridColor);
        }

        int scanAlpha = applyAlpha(0x12000E14, animT);
        for (int sy = 2; sy < panelH - 2; sy += 3) {
            gg.fill(1, sy, panelW - 1, sy + 1, scanAlpha);
        }

        renderAnimatedScanLines(gg, now, animT);

        float stripEffect = Math.max(glitchStrength, idleGlitch);
        if (stripEffect > 0.06f) {
            int count = glitchStrength > 0.25f ? 4 : 2;
            for (int i = 0; i < count; i++) {
                long seed = glitchStep * 41L + i * 19L;
                int sliceY = 6 + Math.abs((int) (seed % Math.max(12, panelH - 16)));
                int sliceH = i == 0 ? 3 : 2;
                int shift = Math.round(pseudoNoise(seed) * 26.0f * stripEffect);
                int x0 = Math.max(-14, Math.min(panelW, shift));
                int x1 = Math.min(panelW + 14, Math.max(0, panelW + shift));
                int stripCol = (i % 2 == 0) ? 0x628CF9FF : 0x483AD6F5;
                gg.fill(x0, sliceY, x1, Math.min(panelH - 2, sliceY + sliceH), applyAlpha(stripCol, animT));
            }
        }

        int borderColor = applyAlpha(0xCC3CBAD8, animT);
        gg.fill(0, 0, panelW, 1, borderColor);
        gg.fill(0, panelH - 1, panelW, panelH, borderColor);
        gg.fill(0, 1, 1, panelH - 1, borderColor);
        gg.fill(panelW - 1, 1, panelW, panelH - 1, borderColor);

        int cornerColor = applyAlpha(0xEE7CF8FF, animT);
        int cornerLen = 13;
        gg.fill(-1, -1, cornerLen, 1, cornerColor);
        gg.fill(-1, -1, 1, cornerLen, cornerColor);
        gg.fill(panelW - cornerLen, -1, panelW + 1, 1, cornerColor);
        gg.fill(panelW - 1, -1, panelW + 1, cornerLen, cornerColor);
        gg.fill(-1, panelH - 1, cornerLen, panelH + 1, cornerColor);
        gg.fill(-1, panelH - cornerLen, 1, panelH + 1, cornerColor);
        gg.fill(panelW - cornerLen, panelH - 1, panelW + 1, panelH + 1, cornerColor);
        gg.fill(panelW - 1, panelH - cornerLen, panelW + 1, panelH + 1, cornerColor);

        int midY = panelH / 2;
        int midX = panelW / 2;
        gg.fill(-1, midY - 9, 1, midY + 9, cornerColor);
        gg.fill(panelW - 1, midY - 9, panelW + 1, midY + 9, cornerColor);
        gg.fill(midX - 14, -1, midX + 14, 1, cornerColor);
        gg.fill(midX - 14, panelH - 1, midX + 14, panelH + 1, cornerColor);

        Component header = Component.translatable("ad_astranautics.alpha_notice.header");
        int headerX = 14;
        int headerY = 9;
        int textGlitchX = stripEffect > 0.35f ? Math.round(pseudoNoise(glitchStep * 13L) * 4.0f * stripEffect) : 0;
        gg.drawString(font, header, headerX + textGlitchX, headerY, applyAlpha(0xFFEAFBFF, animT), false);

        int faceLocalX = headerX + font.width(header) + 10 + textGlitchX;
        int faceLocalY = 7;
        float faceScreenX = panelCenterX + (faceLocalX + 8.5f - panelW * 0.5f) * scaleX;
        float faceScreenY = panelCenterY + (faceLocalY + 3.5f - panelH * 0.5f) * scaleY;
        renderGloriaFace(gg, faceLocalX, faceLocalY, mouseX - faceScreenX, mouseY - faceScreenY, animT);

        Component subHeader = Component.translatable("ad_astranautics.alpha_notice.subheader");
        gg.drawString(font, subHeader, innerLeft + 8, innerTop + 3, applyAlpha(0xFFD6F7FF, animT), false);

        int textLeft = innerLeft + 14;
        int maxTextWidth = panelW - 44;
        int curY = innerTop + 23;

        Component alphaHeadline = Component.translatable("ad_astranautics.alpha_notice.alpha_badge")
                .withStyle(ChatFormatting.YELLOW, ChatFormatting.BOLD);
        gg.drawString(font, alphaHeadline, textLeft, curY, applyAlpha(0xFFFFE055, animT), true);
        curY += 15;

        curY = drawWrapped(gg, Component.translatable("ad_astranautics.alpha_notice.body_bugs"),
                textLeft, curY, maxTextWidth, applyAlpha(0xFFE4F8FD, animT), 11);
        curY += 7;

        curY = drawWrapped(gg, Component.translatable("ad_astranautics.alpha_notice.body_do_not_spam"),
                textLeft, curY, maxTextWidth, applyAlpha(0xFFFFB27A, animT), 11);
        curY += 7;

        drawWrapped(gg, Component.translatable("ad_astranautics.alpha_notice.body_report"),
                textLeft, curY, maxTextWidth, applyAlpha(0xFF9DEFFF, animT), 11);

        gg.drawString(font,
                Component.literal(AlphaNoticeInfo.DISCORD_URL),
                textLeft,
                panelH - 42,
                applyAlpha(0xFF6AEBFF, animT),
                false);
    }

    private void renderAnimatedScanLines(GuiGraphics gg, long now, float animT) {
        float hProg = (now % 9600L) / 9600.0f;
        int hy = 4 + Math.round(hProg * Math.max(8, panelH - 12));
        int hKinkL = Math.round(panelW * 0.50f);
        int hKinkR = hKinkL + 6;
        int hyR = Math.min(panelH - 3, hy + 3);
        drawSteppedHorizontal(gg, 1, panelW - 1, hy - 1, hyR - 1, hKinkL, hKinkR, applyAlpha(0x1656E6FF, animT));
        drawSteppedHorizontal(gg, 1, panelW - 1, hy + 1, hyR + 1, hKinkL, hKinkR, applyAlpha(0x1656E6FF, animT));
        drawSteppedHorizontal(gg, 1, panelW - 1, hy, hyR, hKinkL, hKinkR, applyAlpha(0x527CF6FF, animT));
    }

    private static void drawSteppedHorizontal(
            GuiGraphics gg, int xStart, int xEnd, int yLeft, int yRight, int kinkLeft, int kinkRight, int color
    ) {
        gg.fill(xStart, yLeft, kinkLeft, yLeft + 1, color);
        int steps = Math.max(1, kinkRight - kinkLeft);
        for (int i = 0; i < steps; i++) {
            float f = i / (float) steps;
            int sy = Math.round(Mth.lerp(f, yLeft, yRight));
            gg.fill(kinkLeft + i, sy, kinkLeft + i + 1, sy + 1, color);
        }
        gg.fill(kinkRight, yRight, xEnd, yRight + 1, color);
    }

    private void renderGloriaFace(GuiGraphics gg, int x, int y, float dirX, float dirY, float animT) {
        int frameColor = applyAlpha(0xFF6EF4FF, animT);
        int lensBg = applyAlpha(0xBB051B24, animT);
        int pupilColor = applyAlpha(0xFFE6FFFF, animT);

        gg.fill(x, y + 1, x + 1, y + 3, frameColor);
        gg.fill(x + 16, y + 1, x + 17, y + 3, frameColor);
        gg.fill(x + 7, y + 1, x + 10, y + 2, frameColor);

        gg.fill(x + 1, y, x + 7, y + 5, frameColor);
        gg.fill(x + 2, y + 1, x + 6, y + 4, lensBg);

        gg.fill(x + 10, y, x + 16, y + 5, frameColor);
        gg.fill(x + 11, y + 1, x + 15, y + 4, lensBg);

        float dist = Mth.sqrt(dirX * dirX + dirY * dirY);
        int offX = 0;
        int offY = 0;
        if (dist > 6.0f) {
            float nx = dirX / dist;
            float ny = dirY / dist;
            offX = Math.round(Mth.clamp(nx * 1.35f, -1.0f, 1.0f));
            offY = Math.round(Mth.clamp(ny * 1.15f, -1.0f, 1.0f));
        }

        int leftPupilX = Mth.clamp(x + 3 + offX, x + 2, x + 4);
        int leftPupilY = Mth.clamp(y + 2 + offY, y + 1, y + 2);
        int rightPupilX = Mth.clamp(x + 12 + offX, x + 11, x + 13);
        int rightPupilY = Mth.clamp(y + 2 + offY, y + 1, y + 2);

        gg.fill(leftPupilX, leftPupilY, leftPupilX + 2, leftPupilY + 2, pupilColor);
        gg.fill(rightPupilX, rightPupilY, rightPupilX + 2, rightPupilY + 2, pupilColor);

        int smileY = y + 8;
        gg.fill(x + 4, smileY - 1, x + 5, smileY, frameColor);
        gg.fill(x + 5, smileY, x + 12, smileY + 1, frameColor);
        gg.fill(x + 12, smileY - 1, x + 13, smileY, frameColor);
    }

    private int drawWrapped(GuiGraphics gg, Component text, int x, int y, int maxWidth, int color, int lineHeight) {
        List<FormattedCharSequence> lines = font.split(text, maxWidth);
        for (FormattedCharSequence line : lines) {
            gg.drawString(font, line, x, y, color, false);
            y += lineHeight;
        }
        return y;
    }

    private static float pseudoNoise(long seed) {
        long h = seed * 6364136223846793005L + 1442695040888963407L;
        h ^= (h >>> 21);
        h *= 0x9E3779B97F4A7C15L;
        int bits = (int) (h >>> 32);
        return ((bits & 0xFFFF) / 32767.5f) - 1.0f;
    }

    private static int applyAlpha(int argb, float mult) {
        int a = (argb >>> 24) & 0xFF;
        int outA = Mth.clamp(Math.round(a * mult), 0, 255);
        return (outA << 24) | (argb & 0x00FFFFFF);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static final class HologramButton extends AbstractButton {

        private final boolean redAccent;
        private final OnPress onPress;

        HologramButton(int x, int y, int w, int h, Component message, boolean redAccent, OnPress onPress) {
            super(x, y, w, h, message);
            this.redAccent = redAccent;
            this.onPress = onPress;
        }

        @Override
        public void onPress() {
            onPress.onPress(this);
        }

        @Override
        protected void renderWidget(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
            boolean hovered = isHoveredOrFocused() && active;
            int fillColor;
            int borderColor;
            int textColor;

            if (!active) {
                fillColor = 0x33082028;
                borderColor = 0x552E6D7E;
                textColor = 0xFF6B8E98;
            } else if (redAccent) {
                fillColor = hovered ? 0x995B1C24 : 0x663A171C;
                borderColor = hovered ? 0xEEFF6B78 : 0xAA88444B;
                textColor = hovered ? 0xFFFFFFFF : 0xFFE8C8CC;
            } else {
                fillColor = hovered ? 0x99166C85 : 0x660C4454;
                borderColor = hovered ? 0xFF7CF8FF : 0xCC3FBAD8;
                textColor = hovered ? 0xFFFFFFFF : 0xFFDFF8FF;
            }

            int x = getX();
            int y = getY();
            int w = getWidth();
            int h = getHeight();

            gg.fill(x, y, x + w, y + h, fillColor);
            gg.fill(x, y, x + w, y + 1, borderColor);
            gg.fill(x, y + h - 1, x + w, y + h, borderColor);
            gg.fill(x, y + 1, x + 1, y + h - 1, borderColor);
            gg.fill(x + w - 1, y + 1, x + w, y + h - 1, borderColor);

            var font = Minecraft.getInstance().font;
            Component label = getMessage();
            int tx = x + (w - font.width(label)) / 2;
            int ty = y + (h - 8) / 2 + 1;
            gg.drawString(font, label, tx, ty, textColor, false);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }

        @FunctionalInterface
        interface OnPress {
            void onPress(HologramButton button);
        }
    }
}
