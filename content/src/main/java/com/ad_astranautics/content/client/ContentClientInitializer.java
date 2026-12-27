package com.ad_astranautics.content.client;

import com.ad_astranautics.content.client.ponder.AdAstranauticsPonderPlugin;
import net.createmod.ponder.foundation.PonderIndex;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

public final class ContentClientInitializer {

    private ContentClientInitializer() {}

    public static void registerConfigScreen(ModContainer modContainer) {
        modContainer.registerExtensionPoint(IConfigScreenFactory.class, (container, screen) -> ConfigMenuScreen.createScreen(screen));
    }

    public static void registerPonder(IEventBus modEventBus) {
        if (!ModList.get().isLoaded("ponder")) {
            return;
        }
        modEventBus.addListener((FMLClientSetupEvent event) ->
                event.enqueueWork(() -> PonderIndex.addPlugin(new AdAstranauticsPonderPlugin()))
        );
    }
}
