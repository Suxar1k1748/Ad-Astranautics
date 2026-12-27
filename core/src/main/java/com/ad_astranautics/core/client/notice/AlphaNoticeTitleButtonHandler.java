package com.ad_astranautics.core.client.notice;

import com.ad_astranautics.core.AdAstranauticsConstants;
import com.ad_astranautics.core.config.Config;
import com.ad_astranautics.core.notice.AlphaNoticeInfo;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.VersionChecker;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.WeakReference;

@EventBusSubscriber(modid = AdAstranauticsConstants.MODID, value = Dist.CLIENT)
public final class AlphaNoticeTitleButtonHandler {

    public record AvailableUpdate(
            String currentVersion,
            String targetVersion,
            String url
    ) {}

    private static boolean autoShownThisSession = false;
    private static boolean autoShownUpdateThisSession = false;
    private static boolean updateCheckFinished = false;
    @Nullable
    private static AvailableUpdate cachedAvailableUpdate = null;
    @Nullable
    private static WeakReference<Button> titleNoticeButtonRef = null;

    private AlphaNoticeTitleButtonHandler() {}

    @Nullable
    public static AvailableUpdate getAvailableUpdate() {
        pollUpdateStatus();
        return cachedAvailableUpdate;
    }

    private static VersionChecker.Status pollUpdateStatus() {
        if (updateCheckFinished) {
            return cachedAvailableUpdate != null ? VersionChecker.Status.OUTDATED : VersionChecker.Status.UP_TO_DATE;
        }
        var containerOpt = ModList.get().getModContainerById(AdAstranauticsConstants.MODID);
        if (containerOpt.isEmpty()) {
            updateCheckFinished = true;
            cachedAvailableUpdate = null;
            return VersionChecker.Status.FAILED;
        }
        VersionChecker.CheckResult result = VersionChecker.getResult(containerOpt.get().getModInfo());
        if (result == null || result.status() == VersionChecker.Status.PENDING) {
            return VersionChecker.Status.PENDING;
        }
        updateCheckFinished = true;
        VersionChecker.Status status = result.status();
        if ((status == VersionChecker.Status.OUTDATED || status == VersionChecker.Status.BETA_OUTDATED)
                && result.target() != null) {
            String current = AlphaNoticeInfo.getCurrentModVersion();
            String target = result.target().toString();
            String rawUrl = result.url();
            String url = (rawUrl != null && (rawUrl.startsWith("https://") || rawUrl.startsWith("http://")))
                    ? rawUrl
                    : AlphaNoticeInfo.NEW_CURSEFORGE_URL;
            cachedAvailableUpdate = new AvailableUpdate(current, target, url);
        } else {
            cachedAvailableUpdate = null;
        }
        refreshTitleButtonTooltip();
        return status;
    }

    private static void refreshTitleButtonTooltip() {
        Button btn = titleNoticeButtonRef != null ? titleNoticeButtonRef.get() : null;
        if (btn == null) {
            return;
        }
        if (!Config.isUpdatePopupDisabled() && cachedAvailableUpdate != null) {
            btn.setTooltip(Tooltip.create(Component.translatable(
                    "ad_astranautics.alpha_notice.update.title_tooltip",
                    cachedAvailableUpdate.targetVersion()
            )));
        } else {
            btn.setTooltip(Tooltip.create(Component.translatable("ad_astranautics.alpha_notice.title_button_tooltip")));
        }
    }

    @SubscribeEvent
    public static void onScreenInitPost(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof TitleScreen titleScreen)) {
            return;
        }

        pollUpdateStatus();

        int btnSize = 20;
        int btnX = titleScreen.width - 26;
        int btnY = 6;

        Button noticeButton = new WarningIconButton(
                btnX,
                btnY,
                btnSize,
                btnSize,
                btn -> Minecraft.getInstance().setScreen(
                        new AlphaNoticeScreen(titleScreen, true, btnX + btnSize * 0.5f, btnY + btnSize * 0.5f)
                )
        );
        titleNoticeButtonRef = new WeakReference<>(noticeButton);
        refreshTitleButtonTooltip();
        event.addListener(noticeButton);

        boolean shouldOpenNotice = !autoShownThisSession && Config.hasUnseenNoticeVersion();
        AvailableUpdate pendingUpdate = (!autoShownUpdateThisSession && !Config.isUpdatePopupDisabled())
                ? cachedAvailableUpdate
                : null;

        // открываем автоматически для новых игроков, при обновлении мода или при выходе новой версии
        if (shouldOpenNotice || pendingUpdate != null) {
            if (shouldOpenNotice) {
                autoShownThisSession = true;
            }
            if (pendingUpdate != null) {
                autoShownUpdateThisSession = true;
            }
            Minecraft mc = Minecraft.getInstance();
            mc.tell(() -> {
                if (mc.screen instanceof TitleScreen currentTitle) {
                    mc.setScreen(new AlphaNoticeScreen(
                            currentTitle,
                            false,
                            currentTitle.width * 0.5f,
                            currentTitle.height * 0.5f,
                            pendingUpdate
                    ));
                }
            });
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (autoShownUpdateThisSession) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.screen instanceof TitleScreen) && !(mc.screen instanceof AlphaNoticeScreen)) {
            return;
        }
        // VersionChecker работает в фоне и может закончить уже после открытия главного меню
        pollUpdateStatus();
        if (!updateCheckFinished) {
            return;
        }
        if (cachedAvailableUpdate == null || Config.isUpdatePopupDisabled()) {
            autoShownUpdateThisSession = true;
            return;
        }
        autoShownUpdateThisSession = true;
        AvailableUpdate update = cachedAvailableUpdate;
        if (mc.screen instanceof AlphaNoticeScreen noticeScreen) {
            noticeScreen.showUpdatePopup(update);
        } else if (mc.screen instanceof TitleScreen currentTitle) {
            mc.setScreen(new AlphaNoticeScreen(
                    currentTitle,
                    false,
                    currentTitle.width * 0.5f,
                    currentTitle.height * 0.5f,
                    update
            ));
        }
    }

    private static final class WarningIconButton extends Button {

        private static final String[] TRIANGLE_ART = {
                ".......KK.......",
                "......KYYK......",
                ".....KOLLOK.....",
                ".....KYYYYK.....",
                "....KOYKKYOK....",
                "....KYYKKYYK....",
                "...KOYYKKYYOK...",
                "...KYYYKKYYYK...",
                "..KOYYYKKYYYOK..",
                "..KYYYYYYYYYYK..",
                ".KOYYYYKKYYYYOK.",
                ".KYYYYYKKYYYYYK.",
                "KOOOOOOOOOOOOOOK",
                ".KKKKKKKKKKKKKK."
        };

        private boolean wasHovered = false;
        private long hoverGlitchUntil = 0L;

        WarningIconButton(int x, int y, int w, int h, OnPress onPress) {
            super(x, y, w, h, Component.empty(), onPress, DEFAULT_NARRATION);
        }

        @Override
        protected void renderWidget(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
            this.alpha = 1.0F;
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            super.renderWidget(gg, mouseX, mouseY, partialTick);

            long now = Util.getMillis();
            boolean hovered = isHoveredOrFocused();
            if (hovered && !wasHovered) {
                hoverGlitchUntil = now + 220L;
            }
            wasHovered = hovered;

            long period = hovered ? 1900L : 3200L;
            long cycle = now % period;
            boolean periodicBurst = (cycle < 140L) || (cycle > 210L && cycle < 330L);
            boolean glitching = (now < hoverGlitchUntil) || periodicBurst;
            long step = now / 35L;

            int iconX = getX() + 2;
            int iconY = getY() + 3;

            int outline = 0xFF100C06;
            int brightYellow = 0xFFFFEB0A;
            int highlightYellow = 0xFFFFF878;
            int amberShadow = 0xFFF09C00;
            int dropShadow = 0x55000000;
            int redGlitch = 0xFFFF1E30;
            int cyanGlitch = 0xFF34F0FF;

            for (int row = 0; row < TRIANGLE_ART.length; row++) {
                String line = TRIANGLE_ART[row];
                int rowShift = 0;
                if (glitching) {
                    int band = row / 3;
                    long bandHash = (step * 7L + band * 13L) % 9L;
                    if (bandHash == 0 || bandHash == 1) {
                        rowShift = ((step + band) % 2 == 0) ? 2 : -2;
                    } else if (bandHash == 2) {
                        rowShift = ((step + row) % 2 == 0) ? 1 : -1;
                    }
                }

                int ry = iconY + row;
                for (int col = 0; col < line.length(); col++) {
                    char ch = line.charAt(col);
                    if (ch == '.') continue;

                    boolean isExclamation = ch == 'K' && row >= 4 && row <= 11 && (col == 7 || col == 8);
                    int exclShift = 0;
                    if (glitching && isExclamation && ((step + row) % 3 == 0)) {
                        exclShift = ((step * 3L + row) % 2 == 0) ? 1 : -1;
                    }

                    int px = iconX + col + rowShift + exclShift;
                    int color = switch (ch) {
                        case 'K' -> outline;
                        case 'Y' -> brightYellow;
                        case 'L' -> highlightYellow;
                        case 'O' -> amberShadow;
                        default -> 0;
                    };
                    if (color == 0) continue;

                    if (glitching && isExclamation) {
                        gg.fill(px - 1, ry, px, ry + 1, redGlitch);
                        gg.fill(px + 1, ry, px + 2, ry + 1, cyanGlitch);
                    } else if (glitching && rowShift != 0 && ch != 'K') {
                        gg.fill(px - 2, ry, px - 1, ry + 1, redGlitch);
                        gg.fill(px + 2, ry, px + 3, ry + 1, cyanGlitch);
                    } else if (glitching && ch == 'K' && ((row + col + step) % 7 == 0)) {
                        gg.fill(px - 1, ry, px, ry + 1, redGlitch);
                        gg.fill(px + 1, ry, px + 2, ry + 1, cyanGlitch);
                    }

                    if (row == 13 && ch == 'K') {
                        gg.fill(px, ry + 1, px + 1, ry + 2, dropShadow);
                    }

                    gg.fill(px, ry, px + 1, ry + 1, color);
                }
            }

            if (Config.hasUnseenNoticeVersion() || (!Config.isUpdatePopupDisabled() && cachedAvailableUpdate != null)) {
                renderUpdateDot(gg, getX() + 1, getY() + height - 6, 1.0f);
            }
        }
    }

    public static void renderUpdateDot(GuiGraphics gg, int x, int y, float alpha) {
        if (alpha <= 0.02f) {
            return;
        }
        int outline = applyColorAlpha(0xCC160608, alpha);
        int body = applyColorAlpha(0xFFE6202E, alpha);
        int highlight = applyColorAlpha(0xFFFF7A82, alpha);
        int shadow = applyColorAlpha(0xFFB3101D, alpha);

        gg.fill(x + 1, y - 1, x + 4, y, outline);
        gg.fill(x, y, x + 1, y + 1, outline);
        gg.fill(x + 4, y, x + 5, y + 1, outline);
        gg.fill(x - 1, y + 1, x, y + 4, outline);
        gg.fill(x + 5, y + 1, x + 6, y + 4, outline);
        gg.fill(x, y + 4, x + 1, y + 5, outline);
        gg.fill(x + 4, y + 4, x + 5, y + 5, outline);
        gg.fill(x + 1, y + 5, x + 4, y + 6, outline);

        gg.fill(x + 1, y, x + 4, y + 5, body);
        gg.fill(x, y + 1, x + 5, y + 4, body);
        gg.fill(x + 1, y + 1, x + 2, y + 2, highlight);
        gg.fill(x + 1, y + 4, x + 4, y + 5, shadow);
        gg.fill(x + 3, y + 3, x + 4, y + 4, shadow);
    }

    private static int applyColorAlpha(int argb, float alpha) {
        int a = Math.round(((argb >>> 24) & 0xFF) * Mth.clamp(alpha, 0.0f, 1.0f));
        return (a << 24) | (argb & 0x00FFFFFF);
    }
}
