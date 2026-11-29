package com.ad_astranautics.fixes;

import org.objectweb.asm.tree.ClassNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.LoadingModList;
import org.spongepowered.asm.service.MixinService;

public class FixesMixinPlugin implements IMixinConfigPlugin {
    private static final Logger LOGGER = LoggerFactory.getLogger("AdAstranautics/Fixes");
    private static final Map<String, Boolean> MOD_LOADED_CACHE = new ConcurrentHashMap<>();

    @Override
    public void onLoad(String mixinPackage) {
        LOGGER.info("[AdAstranautics] Fixes & Compatibility Mixin Plugin initialized for package: {}", mixinPackage);
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        String requiredMod = determineRequiredMod(mixinClassName);
        if (requiredMod == null) {
            return true;
        }

        boolean isLoaded = isModLoaded(requiredMod);
        if (!isLoaded) {
            LOGGER.debug("[AdAstranautics] Skipping mixin '{}' because mod '{}' is not loaded.", mixinClassName, requiredMod);
            return false;
        }

        if ("aeroworks".equals(requiredMod)
                && (mixinClassName.endsWith(".ConsoleBlockEntityMixin") || mixinClassName.endsWith(".JoystickBlockEntityMixin"))
                && !hasDeclaredMethod(targetClassName, "playerInRange")) {
            LOGGER.debug("[AdAstranautics] Skipping mixin '{}' because '{}' has no 'playerInRange' method.", mixinClassName, targetClassName);
            return false;
        }
        if ("immediatelyfast".equals(requiredMod)
                && targetClassName.startsWith("net.createmod.")
                && !isClassPresent("net.createmod.catnip.render.DefaultSuperRenderTypeBuffer")) {
            LOGGER.debug("[AdAstranautics] Skipping mixin '{}' because Catnip/Create is not present.", mixinClassName);
            return false;
        }

        LOGGER.info("[AdAstranautics] Applying compat mixin '{}' for active mod '{}'.", mixinClassName, requiredMod);
        return true;
    }

    private static boolean hasDeclaredMethod(String className, String methodName) {
        try {
            ClassNode node = MixinService.getService()
                    .getBytecodeProvider()
                    .getClassNode(className);
            return node.methods.stream().anyMatch(m -> methodName.equals(m.name));
        } catch (java.io.IOException | ClassNotFoundException e) {
            return false;
        }
    }

    private static String determineRequiredMod(String mixinClassName) {
        if (mixinClassName.endsWith(".VanillaSubLevelRenderDispatcherMixin")
                || mixinClassName.endsWith(".ReachAroundSubLevelRenderDispatcherMixin")) {
            return null;
        }
        if (mixinClassName.contains(".aeroworks.")) return "aeroworks";
        if (mixinClassName.contains(".aeronautics.")) return "aeronautics";
        if (mixinClassName.contains(".offroad.")) return "offroad";
        if (mixinClassName.contains(".simulated.")) return "simulated";
        if (mixinClassName.contains(".createaddition.")) return "createaddition";
        if (mixinClassName.contains(".create.")) return "create";
        if (mixinClassName.contains(".entityculling.")) return "entityculling";
        if (mixinClassName.contains(".sodium.")) return "sodium";
        if (mixinClassName.contains(".immediatelyfast.")) return "immediatelyfast";
        if (mixinClassName.contains(".adastra.")) return "ad_astra";
        if (mixinClassName.contains(".gravity.")) return "ad_astra";
        return null;
    }

    public static boolean isModLoaded(String modId) {
        return MOD_LOADED_CACHE.computeIfAbsent(modId, id -> {
            LoadingModList loadingMods = LoadingModList.get();
            if (loadingMods != null && loadingMods.getModFileById(id) != null) {
                return true;
            }
            ModList modList = ModList.get();
            if (modList != null && modList.isLoaded(id)) {
                return true;
            }

            switch (id) {
                case "aeroworks":
                    return isClassPresent("com.mred231.aeroworks.Aeroworks")
                            || isClassPresent("com.mred231.aeroworks.AeroworksMod");
                case "aeronautics":
                    return isClassPresent("dev.eriksonn.aeronautics.AeronauticsMod");
                case "offroad":
                    return isClassPresent("dev.ryanhcode.offroad.Offroad");
                case "simulated":
                    return isClassPresent("dev.simulated_team.simulated.SimulatedMod");
                case "createaddition":
                    return isClassPresent("com.mrh0.createaddition.CreateAddition");
                case "create":
                    return isClassPresent("com.simibubi.create.Create");
                case "entityculling":
                    return isClassPresent("dev.tr7zw.entityculling.EntityCullingModBase");
                case "sodium":
                    return isClassPresent("net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer");
                case "immediatelyfast":
                    return isClassPresent("net.raphimc.immediatelyfast.ImmediatelyFast");
                case "ad_astra":
                    return isClassPresent("earth.terrarium.adastra.AdAstra");
                default:
                    return false;
            }
        });
    }

    private static boolean isClassPresent(String className) {
        try {
            return MixinService.getService()
                    .getBytecodeProvider()
                    .getClassNode(className) != null;
        } catch (java.io.IOException | ClassNotFoundException e) {
            return false;
        }
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
