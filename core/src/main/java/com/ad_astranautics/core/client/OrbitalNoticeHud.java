package com.ad_astranautics.core.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

@EventBusSubscriber(modid = "ad_astranautics", value = Dist.CLIENT)
public final class OrbitalNoticeHud {

    private static final long SHOW_DURATION_MS = 4500L;
    private static final long FADE_IN_MS = 220L;
    private static final long FADE_OUT_MS = 450L;

    private static volatile Component activeMessage = null;
    private static volatile long showStartedMs = 0L;

    private OrbitalNoticeHud() {}

    public static void show(Component message) {
        if (message == null) return;
        activeMessage = Component.literal(message.getString());
        showStartedMs = System.currentTimeMillis();
    }

    public static void clear() {
        activeMessage = null;
        showStartedMs = 0L;
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        Component msg = activeMessage;
        if (msg == null) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || mc.getOverlay() != null) return;

        long elapsed = System.currentTimeMillis() - showStartedMs;
        if (elapsed >= SHOW_DURATION_MS) {
            activeMessage = null;
            return;
        }

        float alpha = 1.0f;
        if (elapsed < FADE_IN_MS) {
            alpha = Mth.clamp(elapsed / (float) FADE_IN_MS, 0.0f, 1.0f);
        } else if (elapsed > SHOW_DURATION_MS - FADE_OUT_MS) {
            alpha = Mth.clamp((SHOW_DURATION_MS - elapsed) / (float) FADE_OUT_MS, 0.0f, 1.0f);
        }
        if (alpha <= 0.02f) return;

        GuiGraphics gfx = event.getGuiGraphics();
        Font font = mc.font;
        int screenW = gfx.guiWidth();
        int screenH = gfx.guiHeight();

        int textW = font.width(msg);
        int padX = 10;
        int padY = 5;
        int boxW = textW + padX * 2;
        int boxH = 8 + padY * 2;
        int x = (screenW - boxW) / 2;
        int y = screenH - 64;

        int bgAlpha = Math.round(alpha * 212.0f) << 24;
        int borderAlpha = Math.round(alpha * 255.0f) << 24;
        int textAlpha = Math.max(8, Math.round(alpha * 255.0f)) << 24;

        int bgColor = bgAlpha | 0x0B1526;
        int borderOuter = borderAlpha | 0x1B3E7A;
        int borderMain = borderAlpha | 0x3B82F6;
        int borderAccent = borderAlpha | 0x7CB7FF;
        int textColor = textAlpha | 0xFFFFFF;

        gfx.pose().pushPose();
        gfx.fill(x + 1, y, x + boxW - 1, y + boxH, bgColor);
        gfx.fill(x, y + 1, x + boxW, y + boxH - 1, bgColor);

        // внешняя тёмная обводка и внутренняя синяя рамка
        gfx.fill(x + 1, y, x + boxW - 1, y + 1, borderOuter);
        gfx.fill(x + 1, y + boxH - 1, x + boxW - 1, y + boxH, borderOuter);
        gfx.fill(x, y + 1, x + 1, y + boxH - 1, borderOuter);
        gfx.fill(x + boxW - 1, y + 1, x + boxW, y + boxH - 1, borderOuter);

        gfx.fill(x + 2, y + 1, x + boxW - 2, y + 2, borderMain);
        gfx.fill(x + 2, y + boxH - 2, x + boxW - 2, y + boxH - 1, borderMain);
        gfx.fill(x + 1, y + 2, x + 2, y + boxH - 2, borderMain);
        gfx.fill(x + boxW - 2, y + 2, x + boxW - 1, y + boxH - 2, borderMain);

        // светло-голубые угловые акценты
        gfx.fill(x + 1, y + 1, x + 4, y + 2, borderAccent);
        gfx.fill(x + 1, y + 1, x + 2, y + 4, borderAccent);
        gfx.fill(x + boxW - 4, y + 1, x + boxW - 1, y + 2, borderAccent);
        gfx.fill(x + boxW - 2, y + 1, x + boxW - 1, y + 4, borderAccent);
        gfx.fill(x + 1, y + boxH - 2, x + 4, y + boxH - 1, borderAccent);
        gfx.fill(x + 1, y + boxH - 4, x + 2, y + boxH - 1, borderAccent);
        gfx.fill(x + boxW - 4, y + boxH - 2, x + boxW - 1, y + boxH - 1, borderAccent);
        gfx.fill(x + boxW - 2, y + boxH - 4, x + boxW - 1, y + boxH - 1, borderAccent);

        gfx.drawString(font, msg, x + padX, y + padY, textColor, true);
        gfx.pose().popPose();
    }
}
