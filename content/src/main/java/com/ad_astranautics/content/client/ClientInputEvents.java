package com.ad_astranautics.content.client;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

@EventBusSubscriber(modid = "ad_astranautics", value = Dist.CLIENT)
public class ClientInputEvents {

    public static float savedSpectatorSpeed = 0.05F;
    private static boolean wasSpectator = false;

    private static final float MAX_SPECTATOR_SPEED = 1360.0F;

    private static final float BLOCKS_PER_SECOND_PER_UNIT = 220.0F;

    @SubscribeEvent
    public static void onClientLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        savedSpectatorSpeed = 0.05F;
        wasSpectator = false;
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            if (mc.player.isSpectator()) {
                wasSpectator = true;
                if (mc.player.getAbilities().getFlyingSpeed() > MAX_SPECTATOR_SPEED) {
                    mc.player.getAbilities().setFlyingSpeed(MAX_SPECTATOR_SPEED);
                    savedSpectatorSpeed = MAX_SPECTATOR_SPEED;
                }
                if (savedSpectatorSpeed != 0.05F && mc.player.getAbilities().getFlyingSpeed() == 0.05F) {
                    mc.player.getAbilities().setFlyingSpeed(savedSpectatorSpeed);
                }
            } else if (wasSpectator) {
                wasSpectator = false;
                if (mc.player.getAbilities().getFlyingSpeed() > 0.05F) {
                    mc.player.getAbilities().setFlyingSpeed(0.05F);
                }
            }
        } else {
            wasSpectator = false;
        }
    }

    @SubscribeEvent
    public static void onMouseScroll(InputEvent.MouseScrollingEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.isSpectator() && mc.player.getAbilities().flying) {
            if (mc.gui.getSpectatorGui().isMenuActive()) {
                return;
            }

            double delta = event.getScrollDeltaY();
            if (delta != 0.0) {
                float currentSpeed = mc.player.getAbilities().getFlyingSpeed();

                float newSpeed = currentSpeed * (delta > 0 ? 1.2F : 0.8F);

                if (delta > 0 && currentSpeed < 0.01F) {
                    newSpeed = 0.02F;
                }

                newSpeed = Mth.clamp(newSpeed, 0.005F, MAX_SPECTATOR_SPEED);

                savedSpectatorSpeed = newSpeed;
                mc.player.getAbilities().setFlyingSpeed(newSpeed);

                int blocksPerSec = (int) (newSpeed * BLOCKS_PER_SECOND_PER_UNIT);
                mc.player.displayClientMessage(Component.translatable("ad_astranautics.spectator_speed", blocksPerSec), true);

                event.setCanceled(true);
            }
        }
    }
}
