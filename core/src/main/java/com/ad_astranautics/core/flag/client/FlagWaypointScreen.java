package com.ad_astranautics.core.flag.client;

import com.ad_astranautics.core.flag.FlagWaypointClientHooks;
import com.ad_astranautics.core.flag.FlagWaypointPresets;
import com.ad_astranautics.core.network.SaveFlagItemC2SPayload;
import com.ad_astranautics.core.network.SaveFlagWaypointC2SPayload;
import com.ad_astranautics.core.network.ShareFlagWaypointC2SPayload;
import com.simibubi.create.foundation.gui.AllGuiTextures;
import com.simibubi.create.foundation.gui.AllIcons;
import com.simibubi.create.foundation.gui.widget.IconButton;
import com.simibubi.create.foundation.gui.widget.SelectionScrollInput;
import net.createmod.catnip.gui.AbstractSimiScreen;
import net.createmod.catnip.gui.element.GuiGameElement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class FlagWaypointScreen extends AbstractSimiScreen {

    private static final AllGuiTextures BACKGROUND = AllGuiTextures.PACKAGE_FILTER;
    private static final int TITLE_COLOR = 0x592424;

    private static final int SLIDER_REL_X = 8;
    private static final int SLIDER_REL_Y = 66;
    private static final int SLIDER_W = 104;
    private static final int SLIDER_H = 6;

    private final ResourceKey<Level> storageDim;
    private final BlockPos upperPos;
    private final String blockId;
    private final int colorRgb;
    private final ItemStack flagIcon;
    private final boolean itemMode;
    private final int handOrdinal;

    private boolean onlyThisDimension;
    private String currentName;
    private int distanceIndex;
    private boolean draggingSlider;

    private EditBox nameInput;
    private SelectionScrollInput distanceScroll;
    private IconButton dimensionsButton;
    private IconButton confirmButton;
    private IconButton shareButton;
    private IconButton disableButton;

    public FlagWaypointScreen(
            UUID waypointId,
            ResourceKey<Level> storageDim,
            BlockPos upperPos,
            String blockId,
            int colorRgb,
            String initialName,
            int initialMaxDistance,
            boolean existingWaypoint,
            boolean itemMode,
            int handOrdinal,
            List<ResourceLocation> availableDimensions,
            List<ResourceLocation> visibleDimensions
    ) {
        super(Component.translatable("ad_astranautics.flag_waypoint.gui.title"));
        this.storageDim = storageDim;
        this.upperPos = upperPos;
        this.blockId = blockId != null ? blockId : "";
        this.colorRgb = colorRgb & 0xFFFFFF;
        this.flagIcon = resolveIcon(this.blockId);
        this.itemMode = itemMode;
        this.handOrdinal = handOrdinal;
        this.onlyThisDimension = visibleDimensions != null && !visibleDimensions.isEmpty();
        this.currentName = initialName != null ? initialName : "";
        int effectiveDist = initialMaxDistance == 0 && !existingWaypoint
                ? FlagWaypointPresets.DEFAULT_SUGGESTED_DISTANCE
                : initialMaxDistance;
        this.distanceIndex = FlagWaypointPresets.indexForDistance(effectiveDist);
    }

    public static void registerOpener() {
        FlagWaypointClientHooks.registerScreenOpener((
                waypointId, storageDim, upperPos, blockId, colorRgb, name, maxDistance, existingWaypoint, inviteOpen, itemMode, handOrdinal, availableDimensions, visibleDimensions
        ) -> Minecraft.getInstance().setScreen(
                new FlagWaypointScreen(
                        waypointId, storageDim, upperPos, blockId, colorRgb, name, maxDistance, existingWaypoint, itemMode, handOrdinal, availableDimensions, visibleDimensions
                )
        ));
    }

    private static ItemStack resolveIcon(String blockId) {
        ResourceLocation loc = ResourceLocation.tryParse(blockId);
        Block block = loc != null ? BuiltInRegistries.BLOCK.get(loc) : Blocks.AIR;
        if (block == Blocks.AIR) {
            return ItemStack.EMPTY;
        }
        return new ItemStack(block);
    }

    @Override
    protected void init() {
        setWindowSize(BACKGROUND.getWidth(), BACKGROUND.getHeight());
        setWindowOffset(-11, 0);
        super.init();

        int x = guiLeft;
        int y = guiTop;

        nameInput = new EditBox(font, x + 44, y + 28, 128, 10,
                Component.translatable("ad_astranautics.flag_waypoint.gui.name_label"));
        nameInput.setMaxLength(FlagWaypointPresets.MAX_NAME_LENGTH);
        nameInput.setBordered(false);
        nameInput.setTextColor(0xFFFFFFFF);
        nameInput.setTextColorUneditable(0xFFCCCCCC);
        nameInput.setHint(Component.translatable("ad_astranautics.flag_waypoint.gui.name_hint"));
        nameInput.setValue(currentName);
        nameInput.setResponder(val -> currentName = val);
        addRenderableWidget(nameInput);
        setInitialFocus(nameInput);

        List<Component> distanceOptions = new ArrayList<>(FlagWaypointPresets.DISTANCES.length);
        for (int preset : FlagWaypointPresets.DISTANCES) {
            distanceOptions.add(FlagWaypointPresets.formatPresetLabel(preset));
        }

        distanceScroll = new SelectionScrollInput(x + 6, y + 53, 108, 12);
        distanceScroll.forOptions(distanceOptions)
                .titled(Component.translatable("ad_astranautics.flag_waypoint.gui.distance_label"))
                .calling(this::onDistanceIndexChanged);
        distanceScroll.setState(distanceIndex);
        addRenderableWidget(distanceScroll);

        int btnY = y + BACKGROUND.getHeight() - 24;

        dimensionsButton = new IconButton(x + SLIDER_REL_X + SLIDER_W + 3, btnY, getDimensionIcon());
        updateDimensionButtonState();
        dimensionsButton.withCallback(this::toggleDimensionVisibility);
        addRenderableWidget(dimensionsButton);

        shareButton = new IconButton(x + BACKGROUND.getWidth() - 82, btnY, AllIcons.I_SEND_ONLY);
        shareButton.setToolTip(Component.translatable("ad_astranautics.flag_waypoint.gui.share_tooltip"));
        shareButton.withCallback(this::shareInChat);
        if (itemMode) {
            shareButton.visible = false;
            shareButton.active = false;
        }
        addRenderableWidget(shareButton);

        disableButton = new IconButton(x + BACKGROUND.getWidth() - 62, btnY, AllIcons.I_TRASH);
        disableButton.setToolTip(Component.translatable("ad_astranautics.flag_waypoint.gui.disable_tooltip"));
        disableButton.withCallback(this::disableWaypoint);
        addRenderableWidget(disableButton);

        confirmButton = new IconButton(x + BACKGROUND.getWidth() - 33, btnY, AllIcons.I_CONFIRM);
        confirmButton.setToolTip(Component.translatable("ad_astranautics.flag_waypoint.gui.confirm_tooltip"));
        confirmButton.withCallback(this::confirmAndClose);
        addRenderableWidget(confirmButton);
    }

    private AllIcons getDimensionIcon() {
        return onlyThisDimension ? AllIcons.I_CONFIG_LOCKED : AllIcons.I_CONFIG_UNLOCKED;
    }

    private void updateDimensionButtonState() {
        if (dimensionsButton == null) {
            return;
        }
        dimensionsButton.setIcon(getDimensionIcon());
        dimensionsButton.setToolTip(Component.translatable(
                onlyThisDimension
                        ? "ad_astranautics.flag_waypoint.gui.dims_mode_local"
                        : "ad_astranautics.flag_waypoint.gui.dims_mode_everywhere"
        ));
    }

    private void toggleDimensionVisibility() {
        onlyThisDimension = !onlyThisDimension;
        updateDimensionButtonState();
    }

    private void onDistanceIndexChanged(int idx) {
        this.distanceIndex = Mth.clamp(idx, 0, FlagWaypointPresets.DISTANCES.length - 1);
    }

    private void setDistanceIndexInteractive(int idx) {
        int clamped = Mth.clamp(idx, 0, FlagWaypointPresets.DISTANCES.length - 1);
        if (clamped != this.distanceIndex) {
            this.distanceIndex = clamped;
            if (distanceScroll != null && distanceScroll.getState() != clamped) {
                distanceScroll.setState(clamped);
            }
            if (minecraft != null && minecraft.player != null) {
                minecraft.player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.25f, 1.35f);
            }
        }
    }

    @Override
    protected void renderWindow(GuiGraphics gg, int mouseX, int mouseY, float partialTicks) {
        int x = guiLeft;
        int y = guiTop;

        BACKGROUND.render(gg, x, y);

        int titleX = x + (210 - font.width(title)) / 2;
        gg.drawString(font, title, titleX, y + 4, TITLE_COLOR, false);

        if (!flagIcon.isEmpty()) {
            gg.renderItem(flagIcon, x + 16, y + 24);
        } else {
            gg.fill(x + 17, y + 25, x + 31, y + 39, 0xFF000000 | colorRgb);
        }

        int currentDist = FlagWaypointPresets.distanceAt(distanceIndex);
        Component distComp = FlagWaypointPresets.formatPresetLabel(currentDist);
        gg.drawString(font, distComp, x + SLIDER_REL_X, y + 55, 0xFF3F3F3F, false);

        renderCreateSlider(gg, x + SLIDER_REL_X, y + SLIDER_REL_Y);

        if (!flagIcon.isEmpty()) {
            GuiGameElement.of(flagIcon)
                    .<GuiGameElement.GuiRenderBuilder>at(x + BACKGROUND.getWidth() + 8, y + BACKGROUND.getHeight() - 62, -200)
                    .scale(4.0)
                    .render(gg);
        }
    }

    private void renderCreateSlider(GuiGraphics gg, int sx, int sy) {
        int steps = FlagWaypointPresets.DISTANCES.length - 1;
        float ratio = steps > 0 ? (float) distanceIndex / steps : 0f;

        gg.fill(sx, sy, sx + SLIDER_W, sy + SLIDER_H, 0xFF8B8B8B);
        gg.fill(sx, sy, sx + SLIDER_W - 1, sy + 1, 0xFF373737);
        gg.fill(sx, sy, sx + 1, sy + SLIDER_H - 1, 0xFF373737);
        gg.fill(sx + 1, sy + SLIDER_H - 1, sx + SLIDER_W, sy + SLIDER_H, 0xFFFFFFFF);
        gg.fill(sx + SLIDER_W - 1, sy + 1, sx + SLIDER_W, sy + SLIDER_H, 0xFFFFFFFF);

        int fillW = Math.round((SLIDER_W - 2) * ratio);
        if (fillW > 0 && FlagWaypointPresets.isEnabled(FlagWaypointPresets.distanceAt(distanceIndex))) {
            gg.fill(sx + 1, sy + 2, sx + 1 + fillW, sy + SLIDER_H - 2, 0xCC000000 | colorRgb);
        }

        for (int i = 1; i < steps; i++) {
            int tx = sx + 3 + Math.round((SLIDER_W - 6) * ((float) i / steps));
            gg.fill(tx, sy + 1, tx + 1, sy + SLIDER_H - 1, 0x66555555);
        }

        int knobW = 7;
        int knobH = 10;
        int knobX = sx + Math.round((SLIDER_W - knobW) * ratio);
        int knobY = sy - 2;
        gg.fill(knobX, knobY, knobX + knobW, knobY + knobH, 0xFF373737);
        gg.fill(knobX + 1, knobY + 1, knobX + knobW - 1, knobY + knobH - 1, 0xFFC6C6C6);
        gg.fill(knobX + 1, knobY + 1, knobX + knobW - 2, knobY + 2, 0xFFFFFFFF);
        gg.fill(knobX + 1, knobY + 1, knobX + 2, knobY + knobH - 2, 0xFFFFFFFF);
        gg.fill(knobX + 2, knobY + knobH - 2, knobX + knobW - 1, knobY + knobH - 1, 0xFF555555);
    }

    private boolean isInsideSlider(double mouseX, double mouseY) {
        int sx = guiLeft + SLIDER_REL_X - 3;
        int sy = guiTop + SLIDER_REL_Y - 4;
        return mouseX >= sx && mouseX <= sx + SLIDER_W + 6 && mouseY >= sy && mouseY <= sy + SLIDER_H + 8;
    }

    private void updateSliderFromMouse(double mouseX) {
        int sx = guiLeft + SLIDER_REL_X;
        double norm = Mth.clamp((mouseX - sx) / (double) SLIDER_W, 0.0, 1.0);
        int steps = FlagWaypointPresets.DISTANCES.length - 1;
        int idx = (int) Math.round(norm * steps);
        setDistanceIndexInteractive(idx);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && isInsideSlider(mouseX, mouseY)) {
            draggingSlider = true;
            updateSliderFromMouse(mouseX);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (draggingSlider && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            updateSliderFromMouse(mouseX);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && draggingSlider) {
            draggingSlider = false;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (isInsideSlider(mouseX, mouseY)) {
            int delta = scrollY > 0 ? 1 : -1;
            setDistanceIndexInteractive(distanceIndex + delta);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            confirmAndClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private List<ResourceLocation> buildVisibleDimensionsPayload() {
        return onlyThisDimension && storageDim != null ? List.of(storageDim.location()) : List.of();
    }

    private void confirmAndClose() {
        int chosenDistance = FlagWaypointPresets.distanceAt(distanceIndex);
        List<ResourceLocation> dims = buildVisibleDimensionsPayload();
        if (itemMode) {
            PacketDistributor.sendToServer(new SaveFlagItemC2SPayload(
                    handOrdinal,
                    nameInput.getValue(),
                    chosenDistance,
                    dims
            ));
        } else {
            PacketDistributor.sendToServer(new SaveFlagWaypointC2SPayload(
                    storageDim,
                    upperPos,
                    blockId,
                    colorRgb,
                    nameInput.getValue(),
                    chosenDistance,
                    dims
            ));
        }
        onClose();
    }

    private void disableWaypoint() {
        List<ResourceLocation> dims = buildVisibleDimensionsPayload();
        if (itemMode) {
            PacketDistributor.sendToServer(new SaveFlagItemC2SPayload(
                    handOrdinal,
                    nameInput.getValue(),
                    0,
                    dims
            ));
        } else {
            PacketDistributor.sendToServer(new SaveFlagWaypointC2SPayload(
                    storageDim,
                    upperPos,
                    blockId,
                    colorRgb,
                    nameInput.getValue(),
                    0,
                    dims
            ));
        }
        onClose();
    }

    private void shareInChat() {
        int chosenDistance = FlagWaypointPresets.distanceAt(distanceIndex);
        if (!FlagWaypointPresets.isEnabled(chosenDistance)) {
            chosenDistance = FlagWaypointPresets.DEFAULT_SUGGESTED_DISTANCE;
        }
        PacketDistributor.sendToServer(new ShareFlagWaypointC2SPayload(
                storageDim,
                upperPos,
                blockId,
                colorRgb,
                nameInput.getValue(),
                chosenDistance
        ));
        onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
