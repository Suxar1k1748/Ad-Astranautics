package com.ad_astranautics.core.client;

import com.ad_astranautics.core.AdAstranauticsConstants;
import com.ad_astranautics.core.network.LaunchOrbitalStationC2SPayload;
import com.ad_astranautics.core.orbit.OrbitalStationLaunchHelper;
import earth.terrarium.adastra.client.screens.vehicles.RocketScreen;
import earth.terrarium.adastra.common.entities.vehicles.Rocket;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

@EventBusSubscriber(modid = AdAstranauticsConstants.MODID, value = Dist.CLIENT)
public final class RocketScreenEvents {

    private static final ResourceLocation AD_ASTRA_ROCKET_ICON =
            ResourceLocation.fromNamespaceAndPath("ad_astra", "textures/gui/sprites/overlay/rocket.png");

    private static final int COL_OUTER = 0xFF000000;
    private static final int COL_BG = 0xFF4D4A4E;
    private static final int COL_BG_HOVER = 0xFF5A565B;
    private static final int COL_LIGHT = 0xFF5D595E;
    private static final int COL_LIGHT_HOVER = 0xFF6E6A70;
    private static final int COL_SHADOW = 0xFF3F3A41;

    private static final int COL_SUNKEN_BG = 0xFF322F34;
    private static final int COL_SUNKEN_TOP = 0xFF221F24;
    private static final int COL_SUNKEN_BOTTOM = 0xFF4A464C;

    private static final Map<RocketScreen, Button> ORBIT_BUTTONS = new WeakHashMap<>();

    private RocketScreenEvents() {}

    @SubscribeEvent
    public static void onScreenInit(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof RocketScreen screen)) {
            return;
        }
        Rocket rocketEntity = screen.getMenu().getEntity();
        if (rocketEntity == null || rocketEntity.tier() != 1) {
            ORBIT_BUTTONS.remove(screen);
            return;
        }
        int btnX = screen.getGuiLeft() + 77;
        int btnY = screen.getGuiTop() + 69;
        int btnW = 73;
        int btnH = 18;

        Button button = new Button(
                btnX, btnY, btnW, btnH,
                Component.translatable("ad_astranautics.rocket_orbit.button"),
                btn -> {
                    Rocket rocket = screen.getMenu().getEntity();
                    if (rocket != null) {
                        PacketDistributor.sendToServer(new LaunchOrbitalStationC2SPayload(rocket.getId()));
                    }
                },
                supplier -> supplier.get()
        ) {
            @Override
            protected void renderWidget(GuiGraphics gfx, int mouseX, int mouseY, float partialTick) {
                Font font = Minecraft.getInstance().font;
                int x = this.getX();
                int y = this.getY();
                int w = this.getWidth();
                int h = this.getHeight();
                boolean hovered = this.isHoveredOrFocused();

                int fill = this.active ? (hovered ? COL_BG_HOVER : COL_BG) : COL_SUNKEN_BG;
                int topLeft = this.active ? (hovered ? COL_LIGHT_HOVER : COL_LIGHT) : COL_SUNKEN_TOP;
                int bottomRight = this.active ? COL_SHADOW : COL_SUNKEN_BOTTOM;

                drawAdAstraPanel(gfx, x, y, w, h, fill, topLeft, bottomRight, true);
                gfx.blit(AD_ASTRA_ROCKET_ICON, x + 5, y + 3, 0, 0, 8, 11, 8, 11);

                int textColor = this.active ? 0xFFEAECEF : 0xFF8C8790;
                int textX = x + 15 + (w - 19 - font.width(this.getMessage())) / 2;
                int textY = y + (h - 8) / 2 + (this.active ? 0 : 1);
                gfx.drawString(font, this.getMessage(), Math.max(x + 15, textX), textY, textColor, false);
            }
        };
        ORBIT_BUTTONS.put(screen, button);
        event.addListener(button);
    }

    @SubscribeEvent
    public static void onScreenRenderPre(ScreenEvent.Render.Pre event) {
        if (!(event.getScreen() instanceof RocketScreen screen)) {
            return;
        }
        Button button = ORBIT_BUTTONS.get(screen);
        if (button != null) {
            OrbitalStationLaunchHelper.RequirementCheck check =
                    OrbitalStationLaunchHelper.checkRequirements(screen.getMenu().getEntity(), screen.getMenu());
            button.active = check.canLaunch();
        }
    }

    @SubscribeEvent
    public static void onScreenRenderPost(ScreenEvent.Render.Post event) {
        if (!(event.getScreen() instanceof RocketScreen screen)) {
            return;
        }
        Button button = ORBIT_BUTTONS.get(screen);
        int mouseX = event.getMouseX();
        int mouseY = event.getMouseY();
        if (button != null && isMouseInButton(button, mouseX, mouseY)) {
            OrbitalStationLaunchHelper.RequirementCheck check =
                    OrbitalStationLaunchHelper.checkRequirements(screen.getMenu().getEntity(), screen.getMenu());
            if (!check.canLaunch()) {
                renderRequirementsPanel(event.getGuiGraphics(), screen, mouseX, mouseY, check);
            }
        }
    }

    private static boolean isMouseInButton(Button btn, int mouseX, int mouseY) {
        return btn.visible
                && mouseX >= btn.getX() && mouseX < btn.getX() + btn.getWidth()
                && mouseY >= btn.getY() && mouseY < btn.getY() + btn.getHeight();
    }

    private static void drawAdAstraPanel(
            GuiGraphics gfx,
            int x,
            int y,
            int w,
            int h,
            int fill,
            int topLeft,
            int bottomRight,
            boolean drawCornerDots
    ) {
        gfx.fill(x + 1, y, x + w, y + 1, COL_OUTER);
        gfx.fill(x, y + 1, x + w - 1, y + h, COL_OUTER);
        gfx.fill(x, y + h - 1, x + w - 1, y + h, COL_OUTER);
        gfx.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);

        gfx.fill(x + 2, y + 1, x + w - 1, y + 2, topLeft);
        gfx.fill(x + 1, y + 2, x + 2, y + h - 1, topLeft);
        gfx.fill(x + 2, y + 2, x + 3, y + 3, topLeft);

        gfx.fill(x + 1, y + h - 2, x + w - 2, y + h - 1, bottomRight);
        gfx.fill(x + w - 2, y + 1, x + w - 1, y + h - 2, bottomRight);
        gfx.fill(x + w - 3, y + h - 3, x + w - 2, y + h - 2, bottomRight);

        if (drawCornerDots) {
            drawRivet(gfx, x + w - 5, y + 3);
            drawRivet(gfx, x + w - 8, y + 3);
            drawRivet(gfx, x + w - 5, y + 6);
            drawRivet(gfx, x + 3, y + h - 5);
            drawRivet(gfx, x + 6, y + h - 5);
            drawRivet(gfx, x + 3, y + h - 8);
        }
    }

    private static void drawRivet(GuiGraphics gfx, int rx, int ry) {
        gfx.fill(rx, ry, rx + 1, ry + 1, COL_SHADOW);
        gfx.fill(rx, ry + 1, rx + 1, ry + 2, COL_LIGHT);
    }

    private static void renderRequirementsPanel(
            GuiGraphics gfx,
            RocketScreen screen,
            int mouseX,
            int mouseY,
            OrbitalStationLaunchHelper.RequirementCheck check
    ) {
        Font font = Minecraft.getInstance().font;
        Rocket rocket = screen.getMenu().getEntity();
        List<OrbitalStationLaunchHelper.IngredientStatus> statuses =
                OrbitalStationLaunchHelper.getIngredientStatuses(rocket, screen.getMenu());
        List<ItemStack> flagIcons = OrbitalStationLaunchHelper.getAllFlagIcons();
        int flagIdx = flagIcons.isEmpty() ? 0 : (int) ((System.currentTimeMillis() / 450L) % flagIcons.size());

        List<Component> warnings = new ArrayList<>();
        if (!check.validDimension()) {
            warnings.add(Component.translatable("ad_astranautics.rocket_orbit.invalid_dim").withStyle(ChatFormatting.RED));
        }
        if (!check.notLaunched()) {
            warnings.add(Component.translatable("ad_astranautics.rocket_orbit.already_launching").withStyle(ChatFormatting.RED));
        }
        if (!check.hasFuel()) {
            warnings.add(Component.translatable("ad_astranautics.rocket_orbit.no_fuel").withStyle(ChatFormatting.RED));
        }

        Component header = Component.translatable("ad_astranautics.rocket_orbit.tooltip_header");
        int maxW = font.width(header);
        for (Component w : warnings) {
            maxW = Math.max(maxW, font.width(w));
        }
        for (OrbitalStationLaunchHelper.IngredientStatus st : statuses) {
            String rowText = st.have() + "/" + st.required() + " " + st.name().getString();
            maxW = Math.max(maxW, 20 + font.width(rowText));
        }

        int pad = 7;
        int rowHeight = 18;
        int boxW = maxW + pad * 2 + 4;
        int boxH = 12 + warnings.size() * 11 + statuses.size() * rowHeight + pad * 2;
        int tx = Math.min(mouseX + 10, screen.width - boxW - 4);
        int ty = Math.max(4, Math.min(mouseY - 12, screen.height - boxH - 4));

        gfx.pose().pushPose();
        gfx.pose().translate(0, 0, 400);

        drawAdAstraPanel(gfx, tx, ty, boxW, boxH, COL_BG, COL_LIGHT, COL_SHADOW, true);

        int cy = ty + pad;
        gfx.drawString(font, header, tx + pad, cy, 0xFFEAECEF, false);
        cy += 12;

        for (Component w : warnings) {
            gfx.drawString(font, w, tx + pad, cy, 0xFFFFFFFF, false);
            cy += 11;
        }

        for (OrbitalStationLaunchHelper.IngredientStatus st : statuses) {
            gfx.fill(tx + pad, cy, tx + pad + 17, cy + 17, COL_SHADOW);
            gfx.fill(tx + pad + 1, cy + 1, tx + pad + 16, cy + 16, COL_SUNKEN_BG);
            ItemStack displayIcon = st.isFlag() && !flagIcons.isEmpty() ? flagIcons.get(flagIdx) : st.icon();
            if (!displayIcon.isEmpty()) {
                gfx.renderItem(displayIcon, tx + pad, cy);
            }
            ChatFormatting countColor = st.satisfied() ? ChatFormatting.GREEN : ChatFormatting.RED;
            Component row = Component.literal(st.have() + "/" + st.required() + " ").withStyle(countColor)
                    .append(st.name().copy().withStyle(ChatFormatting.WHITE));
            gfx.drawString(font, row, tx + pad + 20, cy + 4, 0xFFFFFFFF, false);
            cy += rowHeight;
        }

        gfx.pose().popPose();
    }
}
