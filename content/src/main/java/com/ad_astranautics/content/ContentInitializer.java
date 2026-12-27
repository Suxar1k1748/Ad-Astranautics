package com.ad_astranautics.content;

import com.ad_astranautics.core.api.AdAstranauticsModule;
import com.ad_astranautics.content.block.entity.ModBlockEntities;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import com.ad_astranautics.content.client.ContentClientInitializer;
import net.neoforged.fml.loading.FMLEnvironment;

@AdAstranauticsModule.Entry("content")
public class ContentInitializer implements AdAstranauticsModule {

    @Override
    public void init(IEventBus modEventBus, ModContainer modContainer) {
        ModBlocks.BLOCKS.register(modEventBus);
        ModItems.ITEMS.register(modEventBus);
        ModBlockEntities.BLOCK_ENTITIES.register(modEventBus);

        if (FMLEnvironment.dist.isClient()) {
            ContentClientInitializer.registerConfigScreen(modContainer);
            ContentClientInitializer.registerPonder(modEventBus);
        }

        modEventBus.addListener(ContentInitializer::addCreative);
        modEventBus.addListener(ContentInitializer::registerCapabilities);
    }

    private static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                Capabilities.FluidHandler.BLOCK,
                ModBlockEntities.STEEL_ENGINE.get(),
                (be, side) -> be.getFluidHandler(side)
        );
    }

    private static void addCreative(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey().location().getNamespace().equals("ad_astra") || event.getTabKey() == CreativeModeTabs.BUILDING_BLOCKS) {
            event.accept(ModItems.STEEL_ENGINE);
        }
    }
}
