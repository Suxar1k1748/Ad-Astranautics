package com.ad_astranautics.core;

import com.ad_astranautics.core.api.AdAstranauticsModule;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforgespi.language.ModFileScanData;
import org.objectweb.asm.Type;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.ad_astranautics.core.compat.AdAstraCompat;
import com.ad_astranautics.core.config.Config;
import com.ad_astranautics.core.sable.shipyard.SpaceSubLevelTickets;
import net.neoforged.fml.config.ModConfig;

@Mod(AdAstranauticsMod.MODID)
public class AdAstranauticsMod {
    public static final String MODID = AdAstranauticsConstants.MODID;
    public static final Logger LOGGER = LoggerFactory.getLogger(MODID);

    private static final Type MODULE_ENTRY = Type.getType(AdAstranauticsModule.Entry.class);

    public AdAstranauticsMod(IEventBus modEventBus, ModContainer modContainer) {
        SpaceSubLevelTickets.init();
        modContainer.registerConfig(ModConfig.Type.CLIENT, Config.CLIENT_SPEC);
        modContainer.registerConfig(ModConfig.Type.SERVER, Config.SERVER_SPEC);

        initModules(modEventBus, modContainer);

        modEventBus.addListener(this::commonSetup);
    }

    // ищем модули через скан аннотаций, чтобы ядро не тянуло прямую зависимость от модуля контента
    private static void initModules(IEventBus modEventBus, ModContainer modContainer) {
        ModFileScanData scan = ModList.get().getModFileById(MODID).getFile().getScanResult();
        for (ModFileScanData.AnnotationData data : scan.getAnnotations()) {
            if (!MODULE_ENTRY.equals(data.annotationType())) continue;
            String className = data.clazz().getClassName();
            try {
                Class<?> cls = Class.forName(className, true, AdAstranauticsMod.class.getClassLoader());
                AdAstranauticsModule module = (AdAstranauticsModule) cls.getDeclaredConstructor().newInstance();
                module.init(modEventBus, modContainer);
                LOGGER.info("[AdAstranautics] Module '{}' initialized ({}).", data.annotationData().get("value"), className);
            } catch (ReflectiveOperationException | ClassCastException e) {
                throw new IllegalStateException("Failed to initialize Ad Astranautics module " + className, e);
            }
        }
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        LOGGER.info("[AdAstranautics] Mod core setup initialized!");
        if (CorePhysicsBridge.isModLoaded("ad_astra")) {
            AdAstraCompat.registerEvents();
        }
    }
}
