package com.ad_astranautics.fixes;

import com.ad_astranautics.core.api.AdAstranauticsModule;
import com.ad_astranautics.fixes.adastra.flag.AdAstraFlagSupport;
import com.ad_astranautics.fixes.adastra.flag.FlagWaypointScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLEnvironment;

@AdAstranauticsModule.Entry("fixes")
public final class FixesModule implements AdAstranauticsModule {

    @Override
    public void init(IEventBus modEventBus, ModContainer modContainer) {
        if (ModList.get().isLoaded("ad_astra")) {
            AdAstraFlagSupport.registerServerLookup();
            if (FMLEnvironment.dist == Dist.CLIENT && ModList.get().isLoaded("create")) {
                ClientInit.register();
            }
        }
    }

    private static final class ClientInit {
        private static void register() {
            FlagWaypointScreen.registerOpener();
        }
    }
}
