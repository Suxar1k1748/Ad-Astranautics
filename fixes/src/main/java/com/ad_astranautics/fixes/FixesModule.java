package com.ad_astranautics.fixes;

import com.ad_astranautics.core.api.AdAstranauticsModule;
import com.ad_astranautics.fixes.adastra.FlagAssemblyCompat;
import com.ad_astranautics.fixes.memory.MemoryCompatManager;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;

@AdAstranauticsModule.Entry("fixes")
public class FixesModule implements AdAstranauticsModule {

    @Override
    public void init(IEventBus modEventBus, ModContainer modContainer) {
        MemoryCompatManager.register();
        modEventBus.addListener((FMLCommonSetupEvent event) -> event.enqueueWork(FlagAssemblyCompat::register));
    }
}
