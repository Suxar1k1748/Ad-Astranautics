package com.ad_astranautics.content.client;

import com.ad_astranautics.content.client.light.FlameDynamicLightManager;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

public final class ContentClientInitializer {

    private ContentClientInitializer() {}

    public static void registerConfigScreen(ModContainer modContainer) {
        modContainer.registerExtensionPoint(IConfigScreenFactory.class, (container, screen) -> ConfigMenuScreen.createScreen(screen));
        FlameDynamicLightManager.register();
    }
}
