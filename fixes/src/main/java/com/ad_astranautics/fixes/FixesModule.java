package com.ad_astranautics.fixes;

import com.ad_astranautics.core.api.AdAstranauticsModule;
import com.ad_astranautics.fixes.memory.MemoryCompatManager;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;

@AdAstranauticsModule.Entry("fixes")
public class FixesModule implements AdAstranauticsModule {

    @Override
    public void init(IEventBus modEventBus, ModContainer modContainer) {
        MemoryCompatManager.register();
    }
}
