package com.ad_astranautics.core.client.notice;

import com.ad_astranautics.core.network.ResolveHeightMismatchC2SPayload;
import com.ad_astranautics.core.orbit.OrbitManager;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.function.Consumer;

public class HeightWarningScreen extends Screen {

    public enum Decision {
        AUTO_ADJUST,
        CONTINUE,
        CANCEL
    }

    private static final ResourceLocation DIRT_BACKGROUND =
            ResourceLocation.withDefaultNamespace("textures/block/dirt.png");

    private static volatile List<OrbitManager.HeightWarning> pendingWarnings = null;

    private final List<OrbitManager.HeightWarning> warnings;
    private final boolean allowCancel;
    @Nullable
    private final Consumer<Decision> preJoinCallback;

    private boolean decisionDispatched = false;
    private int gloriaCenterY;
    private int titleY;
    private int messageTopY;
    private int leftBtnX;
    private int leftBtnW;
    private int buttonsY;
    private List<FormattedCharSequence> messageLines = List.of();

    public HeightWarningScreen(List<OrbitManager.HeightWarning> warnings) {
        this(warnings, false, null);
    }

    public HeightWarningScreen(
            List<OrbitManager.HeightWarning> warnings,
            boolean allowCancel,
            @Nullable Consumer<Decision> preJoinCallback
    ) {
        super(Component.translatable("ad_astranautics.height_warning.header"));
        this.warnings = warnings != null ? warnings : List.of();
        this.allowCancel = allowCancel;
        this.preJoinCallback = preJoinCallback;
    }

    public static void openPreJoin(
            Minecraft minecraft,
            List<OrbitManager.HeightWarning> warnings,
            Consumer<Decision> callback
    ) {
        if (minecraft == null || warnings == null || warnings.isEmpty()) {
            if (callback != null) {
                callback.accept(Decision.CONTINUE);
            }
            return;
        }
        minecraft.setScreen(new HeightWarningScreen(warnings, true, callback));
    }

    public static void queuePending(List<OrbitManager.HeightWarning> warnings) {
        if (warnings != null && !warnings.isEmpty()) {
            pendingWarnings = List.copyOf(warnings);
        }
    }

    public static void clearPending() {
        pendingWarnings = null;
    }

    public static void tickClientOpen(Minecraft mc) {
        List<OrbitManager.HeightWarning> queued = pendingWarnings;
        if (queued == null || mc == null || mc.level == null || mc.player == null || mc.screen != null) {
            return;
        }
        pendingWarnings = null;
        mc.setScreen(new HeightWarningScreen(queued));
    }

    @Override
    protected void init() {
        super.init();

        int maxTextWidth = Math.min(360, Math.max(160, width - 50));
        Component bodyMsg = Component.translatable("ad_astranautics.height_warning.message");
        messageLines = font.split(bodyMsg, maxTextWidth);

        int msgHeight = Math.max(18, messageLines.size() * 11);
        int totalBlockHeight = 20 + 16 + msgHeight + 30 + 20;
        int topStart = Math.max(20, (height - totalBlockHeight) / 2);

        gloriaCenterY = topStart + 4;
        titleY = gloriaCenterY + 20;
        messageTopY = titleY + 16;
        buttonsY = Math.min(height - 30, messageTopY + msgHeight + 24);

        int btnGap = 10;
        leftBtnW = Math.min(150, Math.max(110, (width - 40 - btnGap) / 2));
        int rightBtnW = leftBtnW;
        leftBtnX = (width - (leftBtnW + rightBtnW + btnGap)) / 2;
        int rightBtnX = leftBtnX + leftBtnW + btnGap;

        addRenderableWidget(Button.builder(
                Component.translatable("ad_astranautics.height_warning.auto_adjust"),
                b -> dispatchDecision(Decision.AUTO_ADJUST)
        ).bounds(leftBtnX, buttonsY, leftBtnW, 20).build());

        addRenderableWidget(Button.builder(
                Component.translatable("ad_astranautics.height_warning.continue"),
                b -> dispatchDecision(Decision.CONTINUE)
        ).bounds(rightBtnX, buttonsY, rightBtnW, 20).build());
    }

    private void dispatchDecision(Decision decision) {
        if (decisionDispatched) {
            return;
        }
        decisionDispatched = true;
        if (preJoinCallback != null) {
            preJoinCallback.accept(decision);
        } else {
            PacketDistributor.sendToServer(new ResolveHeightMismatchC2SPayload(decision == Decision.AUTO_ADJUST));
            if (minecraft != null) {
                minecraft.setScreen(null);
            }
        }
    }

    @Override
    public void onClose() {
        dispatchDecision(allowCancel ? Decision.CANCEL : Decision.CONTINUE);
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            dispatchDecision(allowCancel ? Decision.CANCEL : Decision.CONTINUE);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void renderBackground(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        gg.setColor(0.25F, 0.25F, 0.25F, 1.0F);
        gg.blit(DIRT_BACKGROUND, 0, 0, 0, 0.0F, 0.0F, this.width, this.height, 32, 32);
        gg.setColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

    @Override
    public void render(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        super.render(gg, mouseX, mouseY, partialTick);

        long now = Util.getMillis();
        renderGloriaSurprisedIcon(gg, now);

        Component titleComp = Component.translatable("ad_astranautics.height_warning.header")
                .withStyle(ChatFormatting.YELLOW, ChatFormatting.BOLD);
        gg.drawCenteredString(font, titleComp, width / 2, titleY, 0xFFFFFF);

        int textY = messageTopY;
        for (FormattedCharSequence line : messageLines) {
            gg.drawCenteredString(font, line, width / 2, textY, 0xFFFFFF);
            textY += 11;
        }

        Component recLabel = Component.translatable("ad_astranautics.height_warning.recommended");
        float recScale = 0.80f;
        int recW = Mth.ceil(font.width(recLabel) * recScale);
        float recX = leftBtnX + (leftBtnW - recW) * 0.5f;
        float recY = buttonsY - 10.0f;
        PoseStack pose = gg.pose();
        pose.pushPose();
        pose.translate(recX, recY, 0.0f);
        pose.scale(recScale, recScale, 1.0f);
        gg.drawString(font, recLabel, 0, 0, 0xFFA0A0A0, true);
        pose.popPose();
    }

    private void renderGloriaSurprisedIcon(GuiGraphics gg, long now) {
        float bobY = (float) Math.sin(now / 740.0) * 1.4f;

        long facePulse = now % 2700L;
        float faceGlitch = facePulse < 135L ? 1.0f : 0.0f;
        long fStep = now / 30L;
        float glitchShiftX = faceGlitch > 0.1f ? pseudoNoise(fStep * 19L) * 1.2f * faceGlitch : 0.0f;

        float originX = Math.round(width * 0.5f - 8.5f + glitchShiftX);
        float originY = gloriaCenterY + bobY;

        PoseStack pose = gg.pose();

        if (faceGlitch > 0.25f) {
            pose.pushPose();
            pose.translate(originX - 1.5f, originY, 0.0f);
            drawSurprisedFacePixels(gg, 0, 0, 0.42f, 0xAA22D4FF, 0x88051B24, 0xAA99FFFF, 0xAAFFE055);
            pose.popPose();

            pose.pushPose();
            pose.translate(originX + 1.5f, originY, 0.0f);
            drawSurprisedFacePixels(gg, 0, 0, 0.36f, 0x9988FFFF, 0x88051B24, 0x99D0FFFF, 0x99FFE055);
            pose.popPose();
        }

        pose.pushPose();
        pose.translate(originX, originY, 0.0f);
        drawSurprisedFacePixels(gg, 0, 0, 1.0f, 0xFF6EF4FF, 0xCC051B24, 0xFFE6FFFF, 0xFFFFE055);
        pose.popPose();
    }

    private static void drawSurprisedFacePixels(
            GuiGraphics gg,
            int x,
            int y,
            float alphaMult,
            int frameArgb,
            int lensArgb,
            int pupilArgb,
            int alertArgb
    ) {
        int frameColor = applyAlpha(frameArgb, alphaMult);
        int lensBg = applyAlpha(lensArgb, alphaMult);
        int pupilColor = applyAlpha(pupilArgb, alphaMult);
        int alertColor = applyAlpha(alertArgb, alphaMult);

        // очки Глории (как в AlphaNoticeScreen)
        gg.fill(x, y + 1, x + 1, y + 3, frameColor);
        gg.fill(x + 16, y + 1, x + 17, y + 3, frameColor);
        gg.fill(x + 7, y + 1, x + 10, y + 2, frameColor);

        gg.fill(x + 1, y, x + 7, y + 5, frameColor);
        gg.fill(x + 2, y + 1, x + 6, y + 4, lensBg);

        gg.fill(x + 10, y, x + 16, y + 5, frameColor);
        gg.fill(x + 11, y + 1, x + 15, y + 4, lensBg);

        // зрачки по центру
        gg.fill(x + 3, y + 2, x + 5, y + 4, pupilColor);
        gg.fill(x + 12, y + 2, x + 14, y + 4, pupilColor);

        // зигзаг-рот ошибки
        int mx = x + 5;
        int my = y + 7;
        gg.fill(mx + 1, my, mx + 2, my + 1, frameColor);
        gg.fill(mx + 3, my, mx + 4, my + 1, frameColor);
        gg.fill(mx + 5, my, mx + 6, my + 1, frameColor);
        gg.fill(mx, my + 1, mx + 1, my + 2, frameColor);
        gg.fill(mx + 2, my + 1, mx + 3, my + 2, frameColor);
        gg.fill(mx + 4, my + 1, mx + 5, my + 2, frameColor);
        gg.fill(mx + 6, my + 1, mx + 7, my + 2, frameColor);

        // восклицательный знак справа сверху
        int ex = x + 19;
        int ey = y - 2;
        gg.fill(ex, ey, ex + 2, ey + 4, alertColor);
        gg.fill(ex, ey + 5, ex + 2, ey + 7, alertColor);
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
        return true;
    }
}
