package com.ad_astranautics.core.client.notice;

import com.ad_astranautics.core.client.scanner.PlanetScannerClient;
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
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

public class AlphaNoticeScreen extends Screen {

    private static final float OPEN_DURATION_MS = 620.0f;
    private static final float CLOSE_DURATION_MS = 230.0f;
    private static final float CHANGELOG_TOGGLE_DURATION_MS = 240.0f;
    private static final int ENTRY_HEADER_H = 15;
    private static final int ENTRY_GAP = 5;
    private static final int ITEM_GAP = 10;
    private static final int OLD_SECTION_GAP = 32;
    private static final String DATAPACK_EXAMPLE_ITEM = "ad_astranautics.alpha_notice.changelog.v0_3_0.item3";
    private static final String HACKY_WALK_ITEM = "ad_astranautics.alpha_notice.changelog.v0_3_0.item7";
    private static final long EXAMPLE_CYCLE_MS = 10_000L;
    private static final String[] EXAMPLE_PLANETS = { "earth", "moon", "mars", "venus", "mercury", "glacio" };
    private static final int[] EXAMPLE_EXITS = { 3000, 1700, 2400, 2600, 2200, 2600 };
    private static final int[] EXAMPLE_ENTRIES = { 2800, 1550, 2200, 2400, 2000, 2400 };

    @Nullable
    private final Screen parent;
    private final boolean openedFromButton;
    private final float originX;
    private final float originY;
    private final long openStartMs;

    private boolean closing = false;
    private long closeStartMs = 0L;
    private boolean markedShown = false;
    @Nullable
    private final String unseenVersion;
    private final boolean hasExactChangelogMatch;

    private record ChangelogEntry(String versionPrefix, String versionKey, String dateKey, boolean latest, String... noteKeys) {}

    private static final List<ChangelogEntry> CHANGELOG_ENTRIES = List.of(
            new ChangelogEntry(
                    "0.3.0",
                    "ad_astranautics.alpha_notice.changelog.v0_3_0.title",
                    "ad_astranautics.alpha_notice.changelog.v0_3_0.date",
                    true,
                    "ad_astranautics.alpha_notice.changelog.v0_3_0.item1",
                    "ad_astranautics.alpha_notice.changelog.v0_3_0.item2",
                    "ad_astranautics.alpha_notice.changelog.v0_3_0.item3",
                    "ad_astranautics.alpha_notice.changelog.v0_3_0.item4",
                    "ad_astranautics.alpha_notice.changelog.v0_3_0.item5",
                    "ad_astranautics.alpha_notice.changelog.v0_3_0.item6",
                    "ad_astranautics.alpha_notice.changelog.v0_3_0.item7",
                    "ad_astranautics.alpha_notice.changelog.v0_3_0.item8",
                    "ad_astranautics.alpha_notice.changelog.v0_3_0.item9",
                    "ad_astranautics.alpha_notice.changelog.v0_3_0.item11"
            ),
            new ChangelogEntry(
                    "0.2.1",
                    "ad_astranautics.alpha_notice.changelog.v0_2_1.title",
                    "ad_astranautics.alpha_notice.changelog.v0_2_1.date",
                    false,
                    "ad_astranautics.alpha_notice.changelog.v0_2_1.item1",
                    "ad_astranautics.alpha_notice.changelog.v0_2_1.item2",
                    "ad_astranautics.alpha_notice.changelog.v0_2_1.item3"
            ),
            new ChangelogEntry(
                    "0.2.0",
                    "ad_astranautics.alpha_notice.changelog.v0_2_0.title",
                    "ad_astranautics.alpha_notice.changelog.v0_2_0.date",
                    false,
                    "ad_astranautics.alpha_notice.changelog.v0_2_0.item1",
                    "ad_astranautics.alpha_notice.changelog.v0_2_0.item2",
                    "ad_astranautics.alpha_notice.changelog.v0_2_0.item3",
                    "ad_astranautics.alpha_notice.changelog.v0_2_0.item4",
                    "ad_astranautics.alpha_notice.changelog.v0_2_0.item5"
            ),
            new ChangelogEntry(
                    "0.1.1",
                    "ad_astranautics.alpha_notice.changelog.v0_1_1.title",
                    "ad_astranautics.alpha_notice.changelog.v0_1_1.date",
                    false,
                    "ad_astranautics.alpha_notice.changelog.v0_1_1.item1"
            ),
            new ChangelogEntry(
                    "0.1.0",
                    "ad_astranautics.alpha_notice.changelog.v0_1_0.title",
                    "ad_astranautics.alpha_notice.changelog.v0_1_0.date",
                    false,
                    "ad_astranautics.alpha_notice.changelog.v0_1_0.item1",
                    "ad_astranautics.alpha_notice.changelog.v0_1_0.item2"
            )
    );

    private final boolean[] changelogExpanded = new boolean[CHANGELOG_ENTRIES.size()];
    private final float[] changelogRawProgress = new float[CHANGELOG_ENTRIES.size()];
    private long lastChangelogAnimMs = Util.getMillis();

    private int panelW;
    private int panelH;
    private int panelLeft;
    private int panelTop;
    private int leftRight;
    private int changelogLeft;
    private int changelogRight;
    private int clipLeft;
    private int clipTop;
    private int clipRight;
    private int clipBottom;

    private float changelogScroll = 0.0f;
    private int changelogMaxScroll = 0;
    private boolean draggingScrollbar = false;
    private double dragStartMouseY = 0.0;
    private float dragStartScroll = 0.0f;

    // координаты кликабельных элементов внутри скролла (пересчитываются при отрисовке)
    private int exampleBtnX = -1, exampleBtnY = -1, exampleBtnW = 0, exampleBtnH = 0;
    private int hackyHelpX = -1, hackyHelpY = -1, hackyHelpSize = 9;
    private boolean hasHackyHelp = false;
    private int oldLabelX = -1, oldLabelY = -1, oldLabelW = 0, oldLabelH = 0;
    private int oldLinkX = -1, oldLinkY = -1, oldLinkW = 0, oldLinkH = 0;
    private boolean examplePopupOpen = false;
    private int popupX, popupY, popupW, popupH;
    private int popupCloseX, popupCloseY, popupCloseSize = 11;

    private static final float UPDATE_POPUP_DURATION_MS = 220.0f;
    @Nullable
    private AlphaNoticeTitleButtonHandler.AvailableUpdate pendingUpdate;
    private boolean updatePopupOpen = false;
    private long updatePopupOpenMs = 0L;
    private boolean updateDontNotifyChecked = false;
    private int upX, upY, upW, upH;
    private int upCloseX, upCloseY, upCloseSize = 11;
    private int upCheckX, upCheckY, upCheckW, upCheckH;
    private int upOpenBtnX, upOpenBtnY, upOpenBtnW, upOpenBtnH;
    private int upContBtnX, upContBtnY, upContBtnW, upContBtnH;

    public AlphaNoticeScreen(@Nullable Screen parent, boolean openedFromButton, float originX, float originY) {
        this(parent, openedFromButton, originX, originY, null);
    }

    public AlphaNoticeScreen(
            @Nullable Screen parent,
            boolean openedFromButton,
            float originX,
            float originY,
            @Nullable AlphaNoticeTitleButtonHandler.AvailableUpdate availableUpdate
    ) {
        super(Component.translatable("ad_astranautics.alpha_notice.header"));
        this.parent = parent;
        this.openedFromButton = openedFromButton;
        this.originX = originX;
        this.originY = originY;
        this.openStartMs = Util.getMillis();
        String currentVersion = AlphaNoticeInfo.getCurrentModVersion();
        this.unseenVersion = Config.hasUnseenNoticeVersion(currentVersion) ? currentVersion : null;
        this.hasExactChangelogMatch = this.unseenVersion != null && CHANGELOG_ENTRIES.stream()
                .anyMatch(entry -> AlphaNoticeInfo.matchesChangelogVersion(this.unseenVersion, entry.versionPrefix()));
        if (availableUpdate != null) {
            this.pendingUpdate = availableUpdate;
            this.updatePopupOpen = true;
            this.updatePopupOpenMs = 0L;
        }
        // актуальную версию в списке изменений держим открытой по умолчанию
        if (changelogExpanded.length > 0) {
            changelogExpanded[0] = true;
            changelogRawProgress[0] = 1.0f;
        }
    }

    public void showUpdatePopup(AlphaNoticeTitleButtonHandler.AvailableUpdate update) {
        if (update == null || closing) {
            return;
        }
        this.examplePopupOpen = false;
        this.pendingUpdate = update;
        this.updatePopupOpen = true;
        this.updatePopupOpenMs = 0L;
        this.updateDontNotifyChecked = false;
    }

    private void applyUpdateDontNotifyIfChecked() {
        if (updateDontNotifyChecked) {
            Config.setUpdatePopupDisabled(true);
        }
    }

    private void dismissUpdatePopup() {
        applyUpdateDontNotifyIfChecked();
        updatePopupOpen = false;
    }

    @Override
    protected void init() {
        super.init();
        if (parent != null) {
            parent.resize(minecraft, width, height);
        }

        panelW = Math.min(584, width - 20);
        panelH = Math.min(254, height - 20);
        panelLeft = (width - panelW) / 2;
        panelTop = (height - panelH) / 2;

        int innerLeft = 8;
        int innerTop = 24;
        int innerRight = panelW - 8;
        int innerBottom = panelH - 8;
        int gap = 6;
        int innerW = innerRight - innerLeft;
        int changelogW = Mth.clamp(Math.round(innerW * 0.43f), 156, 236);
        leftRight = innerRight - changelogW - gap;
        changelogLeft = leftRight + gap;
        changelogRight = innerRight;

        clipLeft = changelogLeft + 6;
        clipTop = innerTop + 17;
        clipRight = changelogRight - 8;
        clipBottom = innerBottom - 4;
        recomputeChangelogBounds();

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

        Component newCfLabel = Component.translatable("ad_astranautics.alpha_notice.new_page_link");
        int newCfW = font.width(newCfLabel) + 10;
        HologramButton newCfBtn = new HologramButton(
                panelLeft + panelW - 26 - newCfW,
                panelTop + 7,
                newCfW,
                12,
                newCfLabel,
                false,
                b -> ConfirmLinkScreen.confirmLinkNow(this, AlphaNoticeInfo.NEW_CURSEFORGE_URL)
        );
        newCfBtn.setTooltip(Tooltip.create(Component.literal(AlphaNoticeInfo.NEW_CURSEFORGE_URL)));
        addRenderableWidget(newCfBtn);

        int btnY = panelTop + panelH - 29;
        int btnAreaX = panelLeft + innerLeft + 8;
        int btnAreaW = (leftRight - innerLeft) - 16;
        int btnGap = 5;
        int w1 = Math.max(46, (btnAreaW - btnGap * 2) / 3);
        int w3 = Math.max(46, btnAreaW - w1 * 2 - btnGap * 2);

        HologramButton discordBtn = new HologramButton(
                btnAreaX,
                btnY,
                w1,
                18,
                Component.translatable("ad_astranautics.alpha_notice.discord_button"),
                false,
                b -> ConfirmLinkScreen.confirmLinkNow(this, AlphaNoticeInfo.DISCORD_URL)
        );
        discordBtn.setTooltip(Tooltip.create(Component.literal(AlphaNoticeInfo.DISCORD_URL)));
        addRenderableWidget(discordBtn);

        boolean hasGithub = AlphaNoticeInfo.hasGithubUrl();
        HologramButton githubBtn = new HologramButton(
                btnAreaX + w1 + btnGap,
                btnY,
                w1,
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
                btnAreaX + (w1 + btnGap) * 2,
                btnY,
                w3,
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
            Config.markAlphaNoticeShown(AlphaNoticeInfo.getCurrentModVersion());
        }
    }

    private boolean isEntryUnread(ChangelogEntry entry) {
        if (unseenVersion == null) {
            return false;
        }
        if (AlphaNoticeInfo.matchesChangelogVersion(unseenVersion, entry.versionPrefix())) {
            return true;
        }
        return entry.latest() && !hasExactChangelogMatch;
    }

    @Override
    public void onClose() {
        startClosing();
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            if (updatePopupOpen) {
                dismissUpdatePopup();
                return true;
            }
            if (examplePopupOpen) {
                examplePopupOpen = false;
                return true;
            }
            startClosing();
            return true;
        }
        if (updatePopupOpen || examplePopupOpen) {
            return true;
        }
        if (changelogMaxScroll > 0) {
            if (keyCode == GLFW.GLFW_KEY_DOWN) {
                changelogScroll = Mth.clamp(changelogScroll + 14.0f, 0.0f, changelogMaxScroll);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_UP) {
                changelogScroll = Mth.clamp(changelogScroll - 14.0f, 0.0f, changelogMaxScroll);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_PAGE_DOWN) {
                changelogScroll = Mth.clamp(changelogScroll + Math.max(24, (clipBottom - clipTop) - 20), 0.0f, changelogMaxScroll);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_PAGE_UP) {
                changelogScroll = Mth.clamp(changelogScroll - Math.max(24, (clipBottom - clipTop) - 20), 0.0f, changelogMaxScroll);
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (updatePopupOpen || examplePopupOpen) {
            return true;
        }
        if (changelogMaxScroll > 0 && !closing) {
            double lx = mouseX - panelLeft;
            double ly = mouseY - panelTop;
            if (lx >= 0 && lx <= panelW && ly >= 0 && ly <= panelH) {
                changelogScroll = Mth.clamp(changelogScroll - (float) (scrollY * 18.0), 0.0f, changelogMaxScroll);
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && !closing) {
            double lx = mouseX - panelLeft;
            double ly = mouseY - panelTop;

            if (updatePopupOpen && pendingUpdate != null) {
                if (upW <= 0) {
                    return true;
                }
                boolean inside = lx >= upX && lx <= upX + upW && ly >= upY && ly <= upY + upH;
                boolean onClose = lx >= upCloseX && lx <= upCloseX + upCloseSize
                        && ly >= upCloseY && ly <= upCloseY + upCloseSize;
                boolean onCheck = lx >= upCheckX && lx <= upCheckX + upCheckW
                        && ly >= upCheckY && ly <= upCheckY + upCheckH;
                boolean onOpen = lx >= upOpenBtnX && lx <= upOpenBtnX + upOpenBtnW
                        && ly >= upOpenBtnY && ly <= upOpenBtnY + upOpenBtnH;
                boolean onCont = lx >= upContBtnX && lx <= upContBtnX + upContBtnW
                        && ly >= upContBtnY && ly <= upContBtnY + upContBtnH;
                if (onCheck) {
                    updateDontNotifyChecked = !updateDontNotifyChecked;
                    playClick(updateDontNotifyChecked ? 1.15f : 0.9f);
                } else if (onOpen) {
                    String targetUrl = pendingUpdate.url();
                    dismissUpdatePopup();
                    playClick(1.1f);
                    ConfirmLinkScreen.confirmLinkNow(this, targetUrl);
                } else if (onCont || onClose || !inside) {
                    dismissUpdatePopup();
                    playClick(0.9f);
                }
                return true;
            }

            if (examplePopupOpen) {
                boolean insidePopup = lx >= popupX && lx <= popupX + popupW && ly >= popupY && ly <= popupY + popupH;
                boolean onClose = lx >= popupCloseX && lx <= popupCloseX + popupCloseSize
                        && ly >= popupCloseY && ly <= popupCloseY + popupCloseSize;
                if (!insidePopup || onClose) {
                    examplePopupOpen = false;
                    playClick(0.9f);
                }
                return true;
            }

            if (lx >= clipLeft && lx <= clipRight && ly >= clipTop && ly <= clipBottom) {
                if (exampleBtnW > 0 && lx >= exampleBtnX && lx <= exampleBtnX + exampleBtnW
                        && ly >= exampleBtnY && ly <= exampleBtnY + exampleBtnH) {
                    examplePopupOpen = true;
                    playClick(1.2f);
                    return true;
                }
                if (oldLinkW > 0 && lx >= oldLinkX && lx <= oldLinkX + oldLinkW
                        && ly >= oldLinkY && ly <= oldLinkY + oldLinkH) {
                    playClick(1.05f);
                    ConfirmLinkScreen.confirmLinkNow(this, AlphaNoticeInfo.OLD_CURSEFORGE_URL);
                    return true;
                }
            }

            if (changelogMaxScroll > 0 && lx >= changelogRight - 8 && lx <= changelogRight && ly >= clipTop && ly <= clipBottom) {
                int viewH = Math.max(16, clipBottom - clipTop);
                int thumbH = Math.max(16, Math.round(viewH * (viewH / (float) (viewH + changelogMaxScroll))));
                int thumbTop = clipTop + Math.round((viewH - thumbH) * (changelogScroll / changelogMaxScroll));
                if (ly >= thumbTop && ly <= thumbTop + thumbH) {
                    draggingScrollbar = true;
                    dragStartMouseY = mouseY;
                    dragStartScroll = changelogScroll;
                } else {
                    float ratio = (float) ((ly - clipTop - thumbH * 0.5) / Math.max(1, viewH - thumbH));
                    changelogScroll = Mth.clamp(ratio * changelogMaxScroll, 0.0f, changelogMaxScroll);
                    draggingScrollbar = true;
                    dragStartMouseY = mouseY;
                    dragStartScroll = changelogScroll;
                }
                return true;
            }
            int contentW = Math.max(60, clipRight - clipLeft - 2);
            if (lx >= clipLeft && lx <= clipLeft + contentW && ly >= clipTop && ly <= clipBottom) {
                int y = clipTop - Math.round(changelogScroll);
                for (int i = 0; i < CHANGELOG_ENTRIES.size(); i++) {
                    if (ly >= y && ly < y + ENTRY_HEADER_H) {
                        changelogExpanded[i] = !changelogExpanded[i];
                        playClick(changelogExpanded[i] ? 1.15f : 0.9f);
                        return true;
                    }
                    int fullBodyH = computeEntryBodyHeight(CHANGELOG_ENTRIES.get(i), contentW);
                    y += ENTRY_HEADER_H + Math.round(fullBodyH * easeInOutCubic(changelogRawProgress[i])) + ENTRY_GAP;
                    if (i == 0) {
                        y += OLD_SECTION_GAP;
                    }
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void playClick(float pitch) {
        if (minecraft != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, pitch));
        }
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (draggingScrollbar && button == 0 && changelogMaxScroll > 0) {
            int viewH = Math.max(16, clipBottom - clipTop);
            int thumbH = Math.max(16, Math.round(viewH * (viewH / (float) (viewH + changelogMaxScroll))));
            int trackTravel = Math.max(1, viewH - thumbH);
            double dy = mouseY - dragStartMouseY;
            changelogScroll = Mth.clamp(dragStartScroll + (float) (dy / trackTravel) * changelogMaxScroll, 0.0f, changelogMaxScroll);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0) {
            draggingScrollbar = false;
        }
        return super.mouseReleased(mouseX, mouseY, button);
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
        updateChangelogAnimation(now);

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
        int localMouseX = (animT >= 0.99f && !examplePopupOpen && !updatePopupOpen) ? mouseX : -1000;
        int localMouseY = (animT >= 0.99f && !examplePopupOpen && !updatePopupOpen) ? mouseY : -1000;
        for (Renderable renderable : this.renderables) {
            renderable.render(gg, localMouseX, localMouseY, partialTick);
        }
        pose.popPose();

        // сбрасываем буфер перед попапом, чтобы текст заднего окна не просвечивал сквозь него
        if (updatePopupOpen && pendingUpdate != null && animT >= 0.99f && !closing) {
            gg.flush();
            renderUpdatePopup(gg, now, animT, mouseX - panelLeft, mouseY - panelTop);
        } else if (examplePopupOpen && animT >= 0.99f && !closing) {
            gg.flush();
            renderDatapackExamplePopup(gg, now, animT, mouseX - panelLeft, mouseY - panelTop);
        }

        pose.popPose();

        if (animT >= 0.99f && !closing && updatePopupOpen && pendingUpdate != null && minecraft != null) {
            double lx = mouseX - panelLeft;
            double ly = mouseY - panelTop;
            if (lx >= upCheckX && lx <= upCheckX + upCheckW && ly >= upCheckY && ly <= upCheckY + upCheckH) {
                setTooltipForNextRenderPass(font.split(
                        Component.translatable("ad_astranautics.alpha_notice.update.dont_notify_tooltip"), 220));
            } else if (lx >= upOpenBtnX && lx <= upOpenBtnX + upOpenBtnW && ly >= upOpenBtnY && ly <= upOpenBtnY + upOpenBtnH) {
                setTooltipForNextRenderPass(Component.literal(pendingUpdate.url()));
            }
        } else if (animT >= 0.99f && !closing && !examplePopupOpen && minecraft != null) {
            boolean showed = false;
            double lx = mouseX - panelLeft;
            double ly = mouseY - panelTop;
            boolean inClip = lx >= clipLeft && lx <= clipRight && ly >= clipTop && ly <= clipBottom;
            if (inClip && hasHackyHelp && lx >= hackyHelpX && lx <= hackyHelpX + hackyHelpSize
                    && ly >= hackyHelpY && ly <= hackyHelpY + hackyHelpSize) {
                setTooltipForNextRenderPass(font.split(
                        Component.translatable("ad_astranautics.alpha_notice.item7_note_tooltip"), 200));
                showed = true;
            } else if (inClip && oldLabelW > 0 && lx >= oldLabelX && lx <= oldLabelX + oldLabelW
                    && ly >= oldLabelY && ly <= oldLabelY + oldLabelH) {
                setTooltipForNextRenderPass(font.split(
                        Component.translatable("ad_astranautics.alpha_notice.old_versions_tooltip"), 220));
                showed = true;
            } else if (inClip && oldLinkW > 0 && lx >= oldLinkX && lx <= oldLinkX + oldLinkW
                    && ly >= oldLinkY && ly <= oldLinkY + oldLinkH) {
                setTooltipForNextRenderPass(Component.literal(AlphaNoticeInfo.OLD_CURSEFORGE_URL));
                showed = true;
            } else if (inClip && exampleBtnW > 0 && lx >= exampleBtnX && lx <= exampleBtnX + exampleBtnW
                    && ly >= exampleBtnY && ly <= exampleBtnY + exampleBtnH) {
                setTooltipForNextRenderPass(Component.translatable("ad_astranautics.alpha_notice.example_tooltip"));
                showed = true;
            }
            if (!showed) {
                for (Renderable r : this.renderables) {
                    if (r instanceof HologramButton hb && hb.isHoveredOrFocused() && hb.getTooltip() != null) {
                        setTooltipForNextRenderPass(hb.getTooltip().toCharSequence(minecraft));
                        break;
                    }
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
        int innerBottom = panelH - 8;
        gg.fill(innerLeft, innerTop, leftRight, innerBottom, applyAlpha(0x28175A6E, animT));
        gg.fill(innerLeft, innerTop, leftRight, innerTop + 14, applyAlpha(0x4E23829C, animT));

        gg.fill(changelogLeft, innerTop, changelogRight, innerBottom, applyAlpha(0x2E11485A, animT));
        gg.fill(changelogLeft, innerTop, changelogRight, innerTop + 14, applyAlpha(0x5223829C, animT));
        int subBorder = applyAlpha(0x773CBAD8, animT);
        gg.fill(changelogLeft, innerTop, changelogRight, innerTop + 1, subBorder);
        gg.fill(changelogLeft, innerBottom - 1, changelogRight, innerBottom, subBorder);
        gg.fill(changelogLeft, innerTop + 1, changelogLeft + 1, innerBottom - 1, subBorder);
        gg.fill(changelogRight - 1, innerTop + 1, changelogRight, innerBottom - 1, subBorder);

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

        int textLeft = innerLeft + 10;
        int maxTextWidth = Math.max(80, leftRight - textLeft - 10);
        int curY = innerTop + 21;

        Component alphaHeadline = Component.translatable("ad_astranautics.alpha_notice.alpha_badge")
                .withStyle(ChatFormatting.YELLOW, ChatFormatting.BOLD);
        gg.drawString(font, alphaHeadline, textLeft, curY, applyAlpha(0xFFFFE055, animT), true);
        curY += 14;

        curY = drawWrapped(gg, Component.translatable("ad_astranautics.alpha_notice.body_bugs"),
                textLeft, curY, maxTextWidth, applyAlpha(0xFFE4F8FD, animT), 10);
        curY += 6;

        curY = drawWrapped(gg, Component.translatable("ad_astranautics.alpha_notice.body_do_not_spam"),
                textLeft, curY, maxTextWidth, applyAlpha(0xFFFFB27A, animT), 10);
        curY += 6;

        drawWrapped(gg, Component.translatable("ad_astranautics.alpha_notice.body_report"),
                textLeft, curY, maxTextWidth, applyAlpha(0xFF9DEFFF, animT), 10);

        String visibleDiscordUrl = font.plainSubstrByWidth(AlphaNoticeInfo.DISCORD_URL, maxTextWidth);
        gg.drawString(font,
                Component.literal(visibleDiscordUrl),
                textLeft,
                panelH - 41,
                applyAlpha(0xFF6AEBFF, animT),
                false);

        renderChangelogPanel(gg, innerTop, animT, mouseX, mouseY, panelCenterX, panelCenterY, scaleX, scaleY);
    }

    private void updateChangelogAnimation(long now) {
        float dt = Math.min(80L, Math.max(0L, now - lastChangelogAnimMs)) / CHANGELOG_TOGGLE_DURATION_MS;
        lastChangelogAnimMs = now;
        boolean changed = false;
        for (int i = 0; i < CHANGELOG_ENTRIES.size(); i++) {
            float target = changelogExpanded[i] ? 1.0f : 0.0f;
            float cur = changelogRawProgress[i];
            if (cur != target) {
                changelogRawProgress[i] = cur < target
                        ? Math.min(target, cur + dt)
                        : Math.max(target, cur - dt);
                changed = true;
            }
        }
        if (changed) {
            recomputeChangelogBounds();
        }
    }

    private static Component formatChangelogNote(String itemKey) {
        if ("ad_astranautics.alpha_notice.changelog.v0_2_1.item1".equals(itemKey)) {
            return Component.translatable(itemKey, PlanetScannerClient.getScanKeyDisplayName());
        }
        return Component.translatable(itemKey);
    }

    private int computeEntryBodyHeight(ChangelogEntry entry, int contentW) {
        int wrapW = Math.max(40, contentW - 10);
        int bodyH = 4;
        String[] keys = entry.noteKeys();
        for (int idx = 0; idx < keys.length; idx++) {
            String itemKey = keys[idx];
            List<FormattedCharSequence> lines = font.split(formatChangelogNote(itemKey), wrapW);
            int itemH = lines.size() * 10;
            if (DATAPACK_EXAMPLE_ITEM.equals(itemKey)) {
                itemH += 13;
            }
            if (idx + 1 < keys.length) {
                itemH += ITEM_GAP;
            }
            bodyH += itemH;
        }
        return bodyH + 4;
    }

    private static float easeInOutCubic(float t) {
        t = Mth.clamp(t, 0.0f, 1.0f);
        return t < 0.5f ? 4.0f * t * t * t : 1.0f - (float) Math.pow(-2.0f * t + 2.0f, 3.0f) / 2.0f;
    }

    private void recomputeChangelogBounds() {
        if (this.font == null) {
            changelogMaxScroll = 0;
            return;
        }
        int contentW = Math.max(60, clipRight - clipLeft - 2);
        int viewH = Math.max(16, clipBottom - clipTop);
        int totalH = 0;
        for (int i = 0; i < CHANGELOG_ENTRIES.size(); i++) {
            ChangelogEntry entry = CHANGELOG_ENTRIES.get(i);
            float eased = easeInOutCubic(changelogRawProgress[i]);
            int fullBodyH = computeEntryBodyHeight(entry, contentW);
            totalH += ENTRY_HEADER_H + Math.round(fullBodyH * eased);
            if (i + 1 < CHANGELOG_ENTRIES.size()) {
                totalH += ENTRY_GAP;
                if (i == 0) {
                    totalH += OLD_SECTION_GAP;
                }
            }
        }
        changelogMaxScroll = Math.max(0, totalH - viewH);
        changelogScroll = Mth.clamp(changelogScroll, 0.0f, changelogMaxScroll);
    }

    private void renderChangelogPanel(
            GuiGraphics gg,
            int innerTop,
            float animT,
            int mouseX,
            int mouseY,
            float panelCenterX,
            float panelCenterY,
            float scaleX,
            float scaleY
    ) {
        Component title = Component.translatable("ad_astranautics.alpha_notice.changelog_title");
        gg.drawString(font, title, changelogLeft + 6, innerTop + 3, applyAlpha(0xFFD6F7FF, animT), false);

        if (changelogMaxScroll > 0) {
            Component hint = Component.literal("⇅");
            int hx = changelogRight - 6 - font.width(hint);
            gg.drawString(font, hint, hx, innerTop + 3, applyAlpha(0xFF7CF8FF, animT), false);
        }

        int sLeft = Math.round(panelCenterX + (clipLeft - panelW * 0.5f) * scaleX);
        int sTop = Math.round(panelCenterY + (clipTop - panelH * 0.5f) * scaleY);
        int sRight = Math.round(panelCenterX + (clipRight - panelW * 0.5f) * scaleX);
        int sBottom = Math.round(panelCenterY + (clipBottom - panelH * 0.5f) * scaleY);

        exampleBtnW = 0;
        hasHackyHelp = false;
        oldLabelW = 0;
        oldLinkW = 0;

        if (sRight > sLeft && sBottom > sTop) {
            int contentW = Math.max(60, clipRight - clipLeft - 2);
            int y = clipTop - Math.round(changelogScroll);
            double lx = mouseX - panelLeft;
            double ly = mouseY - panelTop;
            boolean canHover = animT >= 0.99f && !closing && !draggingScrollbar && !examplePopupOpen && !updatePopupOpen
                    && lx >= clipLeft && lx <= clipLeft + contentW && ly >= clipTop && ly <= clipBottom;

            gg.enableScissor(sLeft, sTop, sRight, sBottom);
            boolean scissorActive = true;
            try {
                for (int i = 0; i < CHANGELOG_ENTRIES.size(); i++) {
                    ChangelogEntry entry = CHANGELOG_ENTRIES.get(i);
                    float eased = easeInOutCubic(changelogRawProgress[i]);
                    int fullBodyH = computeEntryBodyHeight(entry, contentW);
                    int currentBodyH = Math.round(fullBodyH * eased);
                    boolean hovered = canHover && ly >= y && ly < y + ENTRY_HEADER_H;
                    boolean expanded = changelogExpanded[i];

                    int headerBg = hovered
                            ? 0x6A1B6E85
                            : (expanded ? 0x48145468 : 0x320E3F4F);
                    gg.fill(clipLeft, y, clipLeft + contentW, y + ENTRY_HEADER_H, applyAlpha(headerBg, animT));
                    gg.fill(clipLeft, y + ENTRY_HEADER_H - 1, clipLeft + contentW, y + ENTRY_HEADER_H,
                            applyAlpha(hovered ? 0x997CF8FF : (expanded ? 0x773CBAD8 : 0x443CBAD8), animT));

                    int baseAccent = entry.latest() ? 0xFFFFE055 : 0xFF7CF8FF;
                    int accentColor = applyAlpha(baseAccent, animT);
                    gg.fill(clipLeft, y + 2, clipLeft + 2, y + ENTRY_HEADER_H - 2, accentColor);

                    boolean unread = isEntryUnread(entry);
                    int titleX = clipLeft + 6;
                    if (unread) {
                        AlphaNoticeTitleButtonHandler.renderUpdateDot(gg, clipLeft + 5, y + 5, animT);
                        titleX = clipLeft + 13;
                    }

                    Component verComp = Component.translatable(entry.versionKey()).withStyle(ChatFormatting.BOLD);
                    int verColor = hovered
                            ? applyAlpha(entry.latest() ? 0xFFFFEE88 : 0xFFBDFBFF, animT)
                            : accentColor;
                    gg.drawString(font, verComp, titleX, y + 4, verColor, true);

                    int arrowX = titleX + font.width(verComp) + 6;
                    int arrowColor = applyAlpha(hovered ? 0xFFFFFFFF : (entry.latest() ? 0xEEFFE055 : 0xDD7CF8FF), animT);
                    renderFlipArrow(gg, arrowX, y + 6, eased, arrowColor);

                    Component dateComp = Component.translatable(entry.dateKey());
                    float dateScale = 0.80f;
                    int scaledDateW = Mth.ceil(font.width(dateComp) * dateScale);
                    int dateRight = clipLeft + contentW - 4;
                    int dateX = dateRight - scaledDateW;
                    if (dateX > arrowX + 5) {
                        int dateColor = applyAlpha(entry.latest() ? 0x9ADDC98A : 0x9082B2C2, animT);
                        PoseStack pose = gg.pose();
                        pose.pushPose();
                        pose.translate(dateX, y + 4.8f, 0.0f);
                        pose.scale(dateScale, dateScale, 1.0f);
                        gg.drawString(font, dateComp, 0, 0, dateColor, false);
                        pose.popPose();
                    }

                    int bodyTop = y + ENTRY_HEADER_H;
                    if (currentBodyH > 0) {
                        int bodyBottom = bodyTop + currentBodyH;
                        gg.fill(clipLeft, bodyTop, clipLeft + contentW, bodyBottom,
                                applyAlpha(0x1C0A303D, animT * eased));
                        gg.fill(clipLeft, bodyTop, clipLeft + 1, Math.max(bodyTop + 1, bodyBottom - 1),
                                applyAlpha(entry.latest() ? 0x66FFE055 : 0x553CBAD8, animT * eased));

                        int bodySTop = Math.max(sTop, Math.round(panelCenterY + (bodyTop - panelH * 0.5f) * scaleY));
                        int bodySBottom = Math.min(sBottom, Math.round(panelCenterY + (bodyBottom - panelH * 0.5f) * scaleY));
                        if (bodySBottom > bodySTop) {
                            gg.disableScissor();
                            scissorActive = false;
                            gg.enableScissor(sLeft, bodySTop, sRight, bodySBottom);
                            scissorActive = true;

                            float contentAlpha = animT * Mth.clamp((eased - 0.08f) / 0.92f, 0.0f, 1.0f);
                            if (contentAlpha > 0.03f) {
                                int slideY = Math.round((1.0f - eased) * -8.0f);
                                int textY = bodyTop + 4 + slideY;
                                int textColor = entry.latest()
                                        ? applyAlpha(0xFFE4F8FD, contentAlpha)
                                        : applyAlpha(0xFFBBDCE6, contentAlpha);
                                int dotColor = entry.latest()
                                        ? applyAlpha(0xFF6AEBFF, contentAlpha)
                                        : applyAlpha(0xAA4BB4CC, contentAlpha);
                                int wrapW = Math.max(40, contentW - 10);
                                String[] noteKeys = entry.noteKeys();
                                for (int k = 0; k < noteKeys.length; k++) {
                                    String itemKey = noteKeys[k];
                                    gg.fill(clipLeft + 4, textY + 3, clipLeft + 6, textY + 5, dotColor);
                                    if (HACKY_WALK_ITEM.equals(itemKey)) {
                                        List<FormattedCharSequence> lines = font.split(formatChangelogNote(itemKey), wrapW);
                                        int lastLineX = clipLeft + 9;
                                        int lastLineY = textY;
                                        for (FormattedCharSequence line : lines) {
                                            gg.drawString(font, line, clipLeft + 9, textY, textColor, false);
                                            lastLineX = clipLeft + 9 + font.width(line);
                                            lastLineY = textY;
                                            textY += 10;
                                        }
                                        int qx = lastLineX + 3;
                                        int qy = lastLineY - 2;
                                        if (qx + hackyHelpSize > clipLeft + contentW) {
                                            qx = clipLeft + contentW - hackyHelpSize;
                                            qy = lastLineY - 2;
                                        }
                                        boolean qHover = canHover && lx >= qx && lx <= qx + hackyHelpSize
                                                && ly >= qy && ly <= qy + hackyHelpSize;
                                        drawQuestionCircle(gg, qx, qy, contentAlpha, qHover);
                                        if (eased > 0.7f) {
                                            hackyHelpX = qx;
                                            hackyHelpY = qy;
                                            hasHackyHelp = true;
                                        }
                                    } else {
                                        textY = drawWrapped(gg, formatChangelogNote(itemKey), clipLeft + 9, textY, wrapW, textColor, 10);
                                    }
                                    if (DATAPACK_EXAMPLE_ITEM.equals(itemKey)) {
                                        textY += 1;
                                        Component exLabel = Component.translatable("ad_astranautics.alpha_notice.example_label");
                                        int exX = clipLeft + 9;
                                        int exW = font.width(exLabel) + 14;
                                        int exH = 10;
                                        boolean exHover = canHover && lx >= exX && lx <= exX + exW && ly >= textY && ly <= textY + exH;
                                        int exFill = exHover ? 0x661C6E85 : 0x3A10485A;
                                        int exBorder = exHover ? 0xEE7CF8FF : 0x883CBAD8;
                                        gg.fill(exX, textY, exX + exW, textY + exH, applyAlpha(exFill, contentAlpha));
                                        gg.fill(exX, textY, exX + exW, textY + 1, applyAlpha(exBorder, contentAlpha));
                                        gg.fill(exX, textY + exH - 1, exX + exW, textY + exH, applyAlpha(exBorder, contentAlpha));
                                        gg.drawString(font, exLabel, exX + 3, textY + 1,
                                                applyAlpha(exHover ? 0xFFFFFFFF : 0xFF7CF8FF, contentAlpha), false);
                                        gg.drawString(font, Component.literal("▸"), exX + exW - 8, textY + 1,
                                                applyAlpha(exHover ? 0xFFFFEE88 : 0xDDFFE055, contentAlpha), false);
                                        if (eased > 0.7f) {
                                            exampleBtnX = exX;
                                            exampleBtnY = textY;
                                            exampleBtnW = exW;
                                            exampleBtnH = exH;
                                        }
                                        textY += 12;
                                    }
                                    if (k + 1 < noteKeys.length) {
                                        textY += ITEM_GAP;
                                    }
                                }
                            }

                            gg.disableScissor();
                            scissorActive = false;
                            gg.enableScissor(sLeft, sTop, sRight, sBottom);
                            scissorActive = true;
                        }
                    }

                    y = bodyTop + currentBodyH;
                    if (i + 1 < CHANGELOG_ENTRIES.size()) {
                        y += ENTRY_GAP;
                        if (i == 0) {
                            y += renderOldVersionsDivider(gg, clipLeft, y, contentW, animT, canHover, lx, ly);
                        }
                    }
                }
            } finally {
                if (scissorActive) {
                    gg.disableScissor();
                }
            }
        }

        if (changelogMaxScroll > 0) {
            int viewH = Math.max(16, clipBottom - clipTop);
            int barX = changelogRight - 5;
            gg.fill(barX, clipTop, barX + 3, clipBottom, applyAlpha(0x33104858, animT));
            int thumbH = Math.max(16, Math.round(viewH * (viewH / (float) (viewH + changelogMaxScroll))));
            int thumbTop = clipTop + Math.round((viewH - thumbH) * (changelogScroll / changelogMaxScroll));
            double lx = mouseX - panelLeft;
            double ly = mouseY - panelTop;
            boolean hovered = draggingScrollbar || (lx >= changelogRight - 8 && lx <= changelogRight && ly >= thumbTop && ly <= thumbTop + thumbH);
            int thumbColor = hovered ? applyAlpha(0xEE7CF8FF, animT) : applyAlpha(0xAA47CBE6, animT);
            gg.fill(barX, thumbTop, barX + 3, thumbTop + thumbH, thumbColor);
        }
    }

    private int renderOldVersionsDivider(
            GuiGraphics gg, int left, int top, int width, float animT, boolean canHover, double lx, double ly
    ) {
        Component label = Component.translatable("ad_astranautics.alpha_notice.old_versions");
        int lineY = top + 6;
        int labelW = font.width(label);
        int labelX = left + (width - labelW) / 2;
        int labelY = top + 2;
        boolean labelHover = canHover && lx >= labelX && lx <= labelX + labelW && ly >= labelY && ly <= labelY + 9;
        int lineColor = applyAlpha(0x773CBAD8, animT);

        gg.fill(left, lineY, Math.max(left, labelX - 4), lineY + 1, lineColor);
        gg.fill(Math.min(left + width, labelX + labelW + 4), lineY, left + width, lineY + 1, lineColor);
        gg.drawString(font, label, labelX, labelY,
                applyAlpha(labelHover ? 0xFFFFFFFF : 0xFF9AD2E0, animT), false);

        oldLabelX = labelX;
        oldLabelY = labelY;
        oldLabelW = labelW;
        oldLabelH = 9;

        Component linkText = Component.translatable("ad_astranautics.alpha_notice.old_versions_link");
        int btnW = Math.min(width, font.width(linkText) + 16);
        int btnH = 14;
        int btnX = left + (width - btnW) / 2;
        int btnY = top + 13;
        boolean hovered = canHover && lx >= btnX && lx <= btnX + btnW && ly >= btnY && ly <= btnY + btnH;

        int fill = hovered ? 0x884F2C14 : 0x55361E10;
        int border = hovered ? 0xFFF18F3B : 0xAACC6F28;
        gg.fill(btnX, btnY, btnX + btnW, btnY + btnH, applyAlpha(fill, animT));
        gg.fill(btnX, btnY, btnX + btnW, btnY + 1, applyAlpha(border, animT));
        gg.fill(btnX, btnY + btnH - 1, btnX + btnW, btnY + btnH, applyAlpha(border, animT));
        gg.fill(btnX, btnY + 1, btnX + 1, btnY + btnH - 1, applyAlpha(border, animT));
        gg.fill(btnX + btnW - 1, btnY + 1, btnX + btnW, btnY + btnH - 1, applyAlpha(border, animT));

        int linkTx = btnX + (btnW - font.width(linkText)) / 2;
        gg.drawString(font, linkText, linkTx, btnY + 3,
                applyAlpha(hovered ? 0xFFFFE5CC : 0xFFF2C29B, animT), false);

        oldLinkX = btnX;
        oldLinkY = btnY;
        oldLinkW = btnW;
        oldLinkH = btnH;
        return OLD_SECTION_GAP;
    }

    private void drawQuestionCircle(GuiGraphics gg, int x, int y, float alpha, boolean hovered) {
        int border = applyAlpha(hovered ? 0xFFFFEE88 : 0xCC7CF8FF, alpha);
        int fill = applyAlpha(hovered ? 0xEE1F5D6E : 0xCC0A2E3A, alpha);
        int textCol = applyAlpha(hovered ? 0xFFFFFFFF : 0xFFFFE055, alpha);

        gg.fill(x + 2, y, x + 7, y + 9, border);
        gg.fill(x, y + 2, x + 9, y + 7, border);
        gg.fill(x + 1, y + 1, x + 8, y + 8, border);

        gg.fill(x + 2, y + 1, x + 7, y + 8, fill);
        gg.fill(x + 1, y + 2, x + 8, y + 7, fill);

        gg.drawString(font, "?", x + 2, y + 1, textCol, false);
    }

    private static String formatVersionTag(String version) {
        if (version == null || version.isEmpty()) {
            return "";
        }
        char first = version.charAt(0);
        return (first == 'v' || first == 'V') ? version : "v" + version;
    }

    private void renderUpdatePopup(GuiGraphics gg, long now, float animT, double lx, double ly) {
        AlphaNoticeTitleButtonHandler.AvailableUpdate update = pendingUpdate;
        if (update == null) {
            return;
        }
        if (updatePopupOpenMs == 0L) {
            updatePopupOpenMs = now;
        }
        float rawPop = Mth.clamp((now - updatePopupOpenMs) / UPDATE_POPUP_DURATION_MS, 0.0f, 1.0f);
        float popEase = 1.0f - (float) Math.pow(1.0f - rawPop, 3.0);
        float popAlpha = animT * Mth.clamp(rawPop * 1.4f, 0.0f, 1.0f);
        float popScale = Mth.lerp(popEase, 0.88f, 1.0f);

        PoseStack pose = gg.pose();
        pose.pushPose();
        pose.translate(0.0f, 0.0f, 250.0f);

        gg.fill(0, 0, panelW, panelH, applyAlpha(0x9C00070B, popAlpha));

        upW = Math.min(310, panelW - 36);
        int textMaxW = Math.max(120, upW - 24);
        List<FormattedCharSequence> msgLines = font.split(
                Component.translatable("ad_astranautics.alpha_notice.update.message"), textMaxW);

        int msgH = msgLines.size() * 10;
        upH = 18 + 10 + msgH + 5 + 12 + 12 + 11 + 8 + 18 + 10;
        upX = (panelW - upW) / 2;
        upY = (panelH - upH) / 2;

        float centerX = upX + upW * 0.5f;
        float centerY = upY + upH * 0.5f;
        pose.pushPose();
        pose.translate(centerX, centerY, 0.0f);
        pose.scale(popScale, popScale, 1.0f);
        pose.translate(-centerX, -centerY, 0.0f);

        // повторяем палитру, линию сканирования и периодический глитч основного окна Глории
        long glitchStep = now / 24L;
        long idlePulse = now % 3400L;
        float idleGlitch = (rawPop >= 0.99f && idlePulse < 110L) ? 0.35f : 0.0f;

        gg.fill(upX, upY, upX + upW, upY + upH, applyAlpha(0xCC07232C, popAlpha));
        gg.fill(upX + 1, upY + 19, upX + upW - 1, upY + upH - 1, applyAlpha(0x28175A6E, popAlpha));
        gg.fill(upX + 1, upY + 1, upX + upW - 1, upY + 18, applyAlpha(0x4E23829C, popAlpha));
        gg.fill(upX + 1, upY + 18, upX + upW - 1, upY + 19, applyAlpha(0x773CBAD8, popAlpha));

        int gridCol = applyAlpha(0x2442C6E4, popAlpha);
        for (int gx = upX + 12; gx < upX + upW; gx += 14) {
            gg.fill(gx, upY + 1, gx + 1, upY + upH - 1, gridCol);
        }
        for (int gy = upY + 12; gy < upY + upH - 1; gy += 14) {
            gg.fill(upX + 1, gy, upX + upW - 1, gy + 1, gridCol);
        }
        int scanCol = applyAlpha(0x12000E14, popAlpha);
        for (int sy = upY + 2; sy < upY + upH - 2; sy += 3) {
            gg.fill(upX + 1, sy, upX + upW - 1, sy + 1, scanCol);
        }

        renderAnimatedScanLines(gg, upX, upY, upW, upH, now + 2400L, popAlpha);

        if (idleGlitch > 0.06f) {
            for (int i = 0; i < 2; i++) {
                long seed = glitchStep * 41L + i * 19L + 7L;
                int sliceY = upY + 6 + Math.abs((int) (seed % Math.max(12, upH - 16)));
                int sliceH = i == 0 ? 3 : 2;
                int shift = Math.round(pseudoNoise(seed) * 20.0f * idleGlitch);
                int sx0 = Math.max(upX - 10, Math.min(upX + upW, upX + shift));
                int sx1 = Math.min(upX + upW + 10, Math.max(upX, upX + upW + shift));
                int stripCol = (i % 2 == 0) ? 0x628CF9FF : 0x483AD6F5;
                gg.fill(sx0, sliceY, sx1, Math.min(upY + upH - 2, sliceY + sliceH), applyAlpha(stripCol, popAlpha));
            }
        }

        int border = applyAlpha(0xCC3CBAD8, popAlpha);
        gg.fill(upX, upY, upX + upW, upY + 1, border);
        gg.fill(upX, upY + upH - 1, upX + upW, upY + upH, border);
        gg.fill(upX, upY + 1, upX + 1, upY + upH - 1, border);
        gg.fill(upX + upW - 1, upY + 1, upX + upW, upY + upH - 1, border);

        int corner = applyAlpha(0xEE7CF8FF, popAlpha);
        int cl = 10;
        gg.fill(upX - 1, upY - 1, upX + cl, upY + 1, corner);
        gg.fill(upX - 1, upY - 1, upX + 1, upY + cl, corner);
        gg.fill(upX + upW - cl, upY - 1, upX + upW + 1, upY + 1, corner);
        gg.fill(upX + upW - 1, upY - 1, upX + upW + 1, upY + cl, corner);
        gg.fill(upX - 1, upY + upH - 1, upX + cl, upY + upH + 1, corner);
        gg.fill(upX - 1, upY + upH - cl, upX + 1, upY + upH + 1, corner);
        gg.fill(upX + upW - cl, upY + upH - 1, upX + upW + 1, upY + upH + 1, corner);
        gg.fill(upX + upW - 1, upY + upH - cl, upX + upW + 1, upY + upH + 1, corner);

        int midY = upY + upH / 2;
        int midX = upX + upW / 2;
        gg.fill(upX - 1, midY - 7, upX + 1, midY + 7, corner);
        gg.fill(upX + upW - 1, midY - 7, upX + upW + 1, midY + 7, corner);
        gg.fill(midX - 11, upY - 1, midX + 11, upY + 1, corner);
        gg.fill(midX - 11, upY + upH - 1, midX + 11, upY + upH + 1, corner);

        int titleGlitchX = idleGlitch > 0.3f ? Math.round(pseudoNoise(glitchStep * 13L) * 3.0f * idleGlitch) : 0;
        Component title = Component.translatable("ad_astranautics.alpha_notice.update.title").withStyle(ChatFormatting.BOLD);
        gg.drawString(font, title, upX + 8 + titleGlitchX, upY + 5, applyAlpha(0xFFFFE055, popAlpha), true);

        upCloseX = upX + upW - 15;
        upCloseY = upY + 3;
        boolean closeHover = lx >= upCloseX && lx <= upCloseX + upCloseSize
                && ly >= upCloseY && ly <= upCloseY + upCloseSize;
        gg.fill(upCloseX, upCloseY, upCloseX + upCloseSize, upCloseY + upCloseSize,
                applyAlpha(closeHover ? 0xAA6A1D26 : 0x663A171C, popAlpha));
        gg.drawString(font, "x", upCloseX + 3, upCloseY + 1,
                applyAlpha(closeHover ? 0xFFFFFFFF : 0xFFE8C8CC, popAlpha), false);

        int y = upY + 28;
        for (FormattedCharSequence line : msgLines) {
            int lw = font.width(line);
            gg.drawString(font, line, upX + (upW - lw) / 2, y, applyAlpha(0xFFE4F8FD, popAlpha), false);
            y += 10;
        }
        y += 5;

        Component curVer = Component.literal(formatVersionTag(update.currentVersion()));
        Component arrow = Component.literal("  →  ");
        Component newVer = Component.literal(formatVersionTag(update.targetVersion())).withStyle(ChatFormatting.BOLD);
        int verTotalW = font.width(curVer) + font.width(arrow) + font.width(newVer);
        int vx = upX + (upW - verTotalW) / 2;
        gg.drawString(font, curVer, vx, y, applyAlpha(0xFF9AD2E0, popAlpha), false);
        vx += font.width(curVer);
        gg.drawString(font, arrow, vx, y, applyAlpha(0xFF6AEBFF, popAlpha), false);
        vx += font.width(arrow);
        gg.drawString(font, newVer, vx, y, applyAlpha(0xFFFFE055, popAlpha), true);
        y += 12 + 12;

        // галочка отключения автоуведомлений об обновлениях
        Component checkLabel = Component.translatable("ad_astranautics.alpha_notice.update.dont_notify");
        int boxSize = 9;
        int checkGap = 5;
        int labelW = Math.min(textMaxW - boxSize - checkGap, font.width(checkLabel));
        upCheckW = boxSize + checkGap + labelW;
        upCheckH = 11;
        upCheckX = upX + (upW - upCheckW) / 2;
        upCheckY = y;
        boolean checkHover = lx >= upCheckX && lx <= upCheckX + upCheckW
                && ly >= upCheckY && ly <= upCheckY + upCheckH;
        int cbBorder = applyAlpha(checkHover || updateDontNotifyChecked ? 0xFF7CF8FF : 0xCC3FBAD8, popAlpha);
        int cbFill = applyAlpha(updateDontNotifyChecked ? 0x88166C85 : 0x660A2D38, popAlpha);
        int cbY = upCheckY + 1;
        gg.fill(upCheckX, cbY, upCheckX + boxSize, cbY + boxSize, cbFill);
        gg.fill(upCheckX, cbY, upCheckX + boxSize, cbY + 1, cbBorder);
        gg.fill(upCheckX, cbY + boxSize - 1, upCheckX + boxSize, cbY + boxSize, cbBorder);
        gg.fill(upCheckX, cbY + 1, upCheckX + 1, cbY + boxSize - 1, cbBorder);
        gg.fill(upCheckX + boxSize - 1, cbY + 1, upCheckX + boxSize, cbY + boxSize - 1, cbBorder);
        if (updateDontNotifyChecked) {
            gg.fill(upCheckX + 2, cbY + 2, upCheckX + boxSize - 2, cbY + boxSize - 2, applyAlpha(0xFFFFE055, popAlpha));
        }
        String visibleCheckText = font.plainSubstrByWidth(checkLabel.getString(), labelW);
        gg.drawString(font, visibleCheckText, upCheckX + boxSize + checkGap, upCheckY + 2,
                applyAlpha(checkHover ? 0xFFFFFFFF : 0xFFD6F7FF, popAlpha), false);
        y += 11 + 8;

        int btnGap = 8;
        int btnAreaW = upW - 24;
        Component openLabel = Component.translatable("ad_astranautics.alpha_notice.update.open_curseforge");
        Component contLabel = Component.translatable("ad_astranautics.alpha_notice.update.continue");
        int minOpenW = font.width(openLabel) + 12;
        upOpenBtnW = Mth.clamp(Math.max(minOpenW, (btnAreaW - btnGap) / 2), 64, Math.max(64, btnAreaW - btnGap - 54));
        upContBtnW = btnAreaW - btnGap - upOpenBtnW;
        upOpenBtnH = 18;
        upContBtnH = 18;
        upOpenBtnX = upX + 12;
        upOpenBtnY = y;
        upContBtnX = upOpenBtnX + upOpenBtnW + btnGap;
        upContBtnY = y;

        boolean openHover = lx >= upOpenBtnX && lx <= upOpenBtnX + upOpenBtnW
                && ly >= upOpenBtnY && ly <= upOpenBtnY + upOpenBtnH;
        boolean contHover = lx >= upContBtnX && lx <= upContBtnX + upContBtnW
                && ly >= upContBtnY && ly <= upContBtnY + upContBtnH;

        drawPopupHologramButton(gg, upOpenBtnX, upOpenBtnY, upOpenBtnW, upOpenBtnH, openLabel, openHover, true, popAlpha);
        drawPopupHologramButton(gg, upContBtnX, upContBtnY, upContBtnW, upContBtnH, contLabel, contHover, false, popAlpha);

        pose.popPose();
        gg.flush();
        pose.popPose();
    }

    private void drawPopupHologramButton(
            GuiGraphics gg, int x, int y, int w, int h, Component label, boolean hovered, boolean accent, float alpha
    ) {
        int fill = accent
                ? (hovered ? 0x884F2C14 : 0x55361E10)
                : (hovered ? 0x99166C85 : 0x660C4454);
        int border = accent
                ? (hovered ? 0xFFF18F3B : 0xAACC6F28)
                : (hovered ? 0xFF7CF8FF : 0xCC3FBAD8);
        int textCol = accent
                ? (hovered ? 0xFFFFE5CC : 0xFFF2C29B)
                : (hovered ? 0xFFFFFFFF : 0xFFDFF8FF);
        gg.fill(x, y, x + w, y + h, applyAlpha(fill, alpha));
        gg.fill(x, y, x + w, y + 1, applyAlpha(border, alpha));
        gg.fill(x, y + h - 1, x + w, y + h, applyAlpha(border, alpha));
        gg.fill(x, y + 1, x + 1, y + h - 1, applyAlpha(border, alpha));
        gg.fill(x + w - 1, y + 1, x + w, y + h - 1, applyAlpha(border, alpha));
        int tx = x + (w - font.width(label)) / 2;
        int ty = y + (h - 8) / 2 + 1;
        gg.drawString(font, label, tx, ty, applyAlpha(textCol, alpha), false);
    }

    private void renderDatapackExamplePopup(GuiGraphics gg, long now, float animT, double lx, double ly) {
        PoseStack pose = gg.pose();
        pose.pushPose();
        pose.translate(0.0f, 0.0f, 250.0f);

        gg.fill(0, 0, panelW, panelH, applyAlpha(0xC8000A0E, animT));

        popupW = Math.min(440, panelW - 18);
        popupH = 208;
        popupX = (panelW - popupW) / 2;
        popupY = (panelH - popupH) / 2;

        gg.fill(popupX, popupY, popupX + popupW, popupY + popupH, applyAlpha(0xFA061C24, animT));
        int border = applyAlpha(0xEE6CF2FF, animT);
        gg.fill(popupX, popupY, popupX + popupW, popupY + 1, border);
        gg.fill(popupX, popupY + popupH - 1, popupX + popupW, popupY + popupH, border);
        gg.fill(popupX, popupY + 1, popupX + 1, popupY + popupH - 1, border);
        gg.fill(popupX + popupW - 1, popupY + 1, popupX + popupW, popupY + popupH - 1, border);
        gg.fill(popupX + 1, popupY + 1, popupX + popupW - 1, popupY + 17, applyAlpha(0x6623829C, animT));

        Component title = Component.translatable("ad_astranautics.alpha_notice.example_title");
        gg.drawString(font, title, popupX + 8, popupY + 5, applyAlpha(0xFFEAFBFF, animT), false);

        popupCloseX = popupX + popupW - 15;
        popupCloseY = popupY + 3;
        boolean closeHover = lx >= popupCloseX && lx <= popupCloseX + popupCloseSize
                && ly >= popupCloseY && ly <= popupCloseY + popupCloseSize;
        gg.fill(popupCloseX, popupCloseY, popupCloseX + popupCloseSize, popupCloseY + popupCloseSize,
                applyAlpha(closeHover ? 0xAA6A1D26 : 0x663A171C, animT));
        gg.drawString(font, "x", popupCloseX + 3, popupCloseY + 1, applyAlpha(closeHover ? 0xFFFFFFFF : 0xFFE8C8CC, animT), false);

        // каждые 10 секунд резко меняем планету в примере (жёлтый цвет без перелива)
        int idx = (int) ((now / EXAMPLE_CYCLE_MS) % EXAMPLE_PLANETS.length);
        int yellow = applyAlpha(0xFFFFE055, animT);
        int labelCol = applyAlpha(0xFF9AD2E0, animT);
        int pathCol = applyAlpha(0xFFDFF8FF, animT);
        int hintCol = applyAlpha(0xFF82B2C2, animT);

        String planet = EXAMPLE_PLANETS[idx];
        int exitY = EXAMPLE_EXITS[idx];
        int entryY = EXAMPLE_ENTRIES[idx];

        int tx = popupX + 10;
        int codeX = popupX + 8;
        int codeW = popupW - 16;
        int codeH = 49;
        int ty = popupY + 21;

        String packBaseDir = Component.translatable("ad_astranautics.alpha_notice.example_pack_mcmeta").getString();
        gg.drawString(font, Component.translatable("ad_astranautics.alpha_notice.example_path_label"), tx, ty, labelCol, false);
        ty += 10;
        gg.drawString(font, packBaseDir, tx, ty, pathCol, false);
        gg.drawString(font, "pack.mcmeta", tx + font.width(packBaseDir), ty, yellow, false);
        ty += 11;

        drawCodeBox(gg, codeX, ty, codeW, codeH, animT);
        int cy = ty + 3;
        int cx = codeX + 7;
        gg.drawString(font, "{", cx, cy, pathCol, false);
        cy += 9;
        gg.drawString(font, "  \"pack\": {", cx, cy, labelCol, false);
        cy += 9;
        String fmtKey = "    \"pack_format\": ";
        gg.drawString(font, fmtKey, cx, cy, labelCol, false);
        gg.drawString(font, "48", cx + font.width(fmtKey), cy, yellow, false);
        gg.drawString(font, ",  \"description\": \"Custom heights\"", cx + font.width(fmtKey + "48"), cy, labelCol, false);
        cy += 9;
        gg.drawString(font, "  }", cx, cy, labelCol, false);
        cy += 9;
        gg.drawString(font, "}", cx, cy, pathCol, false);

        ty += codeH + 3;
        gg.drawString(font, Component.translatable("ad_astranautics.alpha_notice.example_pack_hint"), tx, ty, hintCol, false);
        ty += 13;

        gg.drawString(font, Component.translatable("ad_astranautics.alpha_notice.example_step2_label"), tx, ty, labelCol, false);
        ty += 10;
        gg.drawString(font, packBaseDir, tx, ty, pathCol, false);
        ty += 10;
        String pathPrefix = Component.translatable("ad_astranautics.alpha_notice.example_world_prefix").getString();
        gg.drawString(font, pathPrefix, tx, ty, pathCol, false);
        gg.drawString(font, planet + ".json", tx + font.width(pathPrefix), ty, yellow, false);
        ty += 11;

        drawCodeBox(gg, codeX, ty, codeW, codeH, animT);
        cy = ty + 3;
        gg.drawString(font, "{", cx, cy, pathCol, false);
        cy += 9;
        String pKey = "  \"planet\": \"";
        gg.drawString(font, pKey, cx, cy, labelCol, false);
        int afterKey = cx + font.width(pKey);
        gg.drawString(font, planet, afterKey, cy, yellow, false);
        gg.drawString(font, "\",", afterKey + font.width(planet), cy, labelCol, false);
        cy += 9;
        String eKey = "  \"exit_height\": ";
        gg.drawString(font, eKey, cx, cy, labelCol, false);
        gg.drawString(font, String.valueOf(exitY), cx + font.width(eKey), cy, yellow, false);
        gg.drawString(font, ",", cx + font.width(eKey + exitY), cy, labelCol, false);
        cy += 9;
        String nKey = "  \"entry_height\": ";
        gg.drawString(font, nKey, cx, cy, labelCol, false);
        gg.drawString(font, String.valueOf(entryY), cx + font.width(nKey), cy, yellow, false);
        cy += 9;
        gg.drawString(font, "}", cx, cy, pathCol, false);

        ty += codeH + 4;
        gg.drawString(font, Component.translatable("ad_astranautics.alpha_notice.example_footer"), tx, ty, hintCol, false);

        gg.flush();
        pose.popPose();
    }

    private void drawCodeBox(GuiGraphics gg, int x, int y, int w, int h, float animT) {
        gg.fill(x, y, x + w, y + h, applyAlpha(0xEE031217, animT));
        gg.fill(x, y, x + w, y + 1, applyAlpha(0x663CBAD8, animT));
        gg.fill(x, y + h - 1, x + w, y + h, applyAlpha(0x663CBAD8, animT));
    }

    private static void renderFlipArrow(GuiGraphics gg, int cx, int cy, float eased, int color) {
        for (int dx = -2; dx <= 2; dx++) {
            float downDy = 2 - Math.abs(dx);
            float upDy = Math.abs(dx);
            int dy = Math.round(Mth.lerp(eased, downDy, upDy));
            gg.fill(cx + dx, cy + dy - 1, cx + dx + 1, cy + dy + 1, color);
        }
    }

    private void renderAnimatedScanLines(GuiGraphics gg, long now, float animT) {
        renderAnimatedScanLines(gg, 0, 0, panelW, panelH, now, animT);
    }

    private void renderAnimatedScanLines(GuiGraphics gg, int x, int y, int w, int h, long now, float animT) {
        float hProg = (now % 9600L) / 9600.0f;
        int hy = y + 4 + Math.round(hProg * Math.max(8, h - 12));
        int hKinkL = x + Math.round(w * 0.50f);
        int hKinkR = hKinkL + 6;
        int hyR = Math.min(y + h - 3, hy + 3);
        drawSteppedHorizontal(gg, x + 1, x + w - 1, hy - 1, hyR - 1, hKinkL, hKinkR, applyAlpha(0x1656E6FF, animT));
        drawSteppedHorizontal(gg, x + 1, x + w - 1, hy + 1, hyR + 1, hKinkL, hKinkR, applyAlpha(0x1656E6FF, animT));
        drawSteppedHorizontal(gg, x + 1, x + w - 1, hy, hyR, hKinkL, hKinkR, applyAlpha(0x527CF6FF, animT));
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
