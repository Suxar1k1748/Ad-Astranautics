package com.ad_astranautics.fixes;

import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.LoadingModList;
import org.apache.maven.artifact.versioning.DefaultArtifactVersion;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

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
        if (mixinClassName.contains(".perf.lazybuffers.")) {
            if (isModLoaded("sodium") || isModLoaded("embeddium")) {
                LOGGER.info("[AdAstranautics] Skipping lazy chunk buffer mixin '{}' because Sodium/Embeddium is loaded.", mixinClassName);
                return false;
            }
            ClassNode targetNode = getClassNode(targetClassName);
            if (targetNode == null || !isTargetCompatible(mixinClassName, targetNode)) {
                LOGGER.warn("[AdAstranautics] Skipping lazy chunk buffer mixin '{}' because target '{}' shape changed.",
                        mixinClassName, targetClassName);
                return false;
            }
            LOGGER.info("[AdAstranautics] Applying lazy chunk buffer mixin '{}' (Sodium/Embeddium not detected).", mixinClassName);
            return true;
        }
        if (mixinClassName.contains(".perf.")) {
            if (isModLoaded("modernfix")) {
                LOGGER.info("[AdAstranautics] Skipping built-in perf mixin '{}' because 'modernfix' is loaded.", mixinClassName);
                return false;
            }
            ClassNode targetNode = getClassNode(targetClassName);
            if (targetNode == null || !isTargetCompatible(mixinClassName, targetNode)) {
                LOGGER.warn("[AdAstranautics] Skipping built-in perf mixin '{}' because target '{}' shape changed.",
                        mixinClassName, targetClassName);
                return false;
            }
            LOGGER.info("[AdAstranautics] Applying soft-compat perf mixin '{}' (modernfix not detected).", mixinClassName);
            return true;
        }
        String requiredMod = determineRequiredMod(mixinClassName);
        if (requiredMod == null) {
            if (mixinClassName.endsWith(".VanillaSubLevelRenderDispatcherMixin")
                    || mixinClassName.endsWith(".ReachAroundSubLevelRenderDispatcherMixin")) {
                ClassNode targetNode = getClassNode(targetClassName);
                if (targetNode == null || !isTargetCompatible(mixinClassName, targetNode)) {
                    LOGGER.warn("[AdAstranautics] Skipping renderer compat mixin '{}' because target '{}' changed.",
                            mixinClassName, targetClassName);
                    return false;
                }
            }
            return true;
        }

        boolean isLoaded = isModLoaded(requiredMod);
        if (!isLoaded) {
            LOGGER.debug("[AdAstranautics] Skipping mixin '{}' because mod '{}' is not loaded.", mixinClassName, requiredMod);
            return false;
        }

        if ("immediatelyfast".equals(requiredMod)
                && targetClassName.startsWith("net.createmod.")
                && !isClassPresent("net.createmod.catnip.render.DefaultSuperRenderTypeBuffer")) {
            LOGGER.debug("[AdAstranautics] Skipping mixin '{}' because Catnip/Create is not present.", mixinClassName);
            return false;
        }

        if (mixinClassName.endsWith(".Sable206HoldingChunkMapMixin") && !isSableBefore207()) {
            LOGGER.info("[AdAstranautics] Skipping '{}' because Sable 2.0.7+ already includes this fix.", mixinClassName);
            return false;
        }

        ClassNode targetNode = getClassNode(targetClassName);
        if (targetNode == null) {
            LOGGER.warn("[AdAstranautics] Skipping compat mixin '{}' because target class '{}' was not found.",
                    mixinClassName, targetClassName);
            return false;
        }
        if (!isTargetCompatible(mixinClassName, targetNode)) {
            LOGGER.warn("[AdAstranautics] Skipping compat mixin '{}': target '{}' shape changed in active mod '{}' (soft-compat mode).",
                    mixinClassName, targetClassName, requiredMod);
            return false;
        }

        LOGGER.info("[AdAstranautics] Applying compat mixin '{}' for active mod '{}'.", mixinClassName, requiredMod);
        return true;
    }

    public static boolean isTargetCompatible(String mixinClassName, ClassNode targetNode) {
        if (mixinClassName == null || targetNode == null) {
            return false;
        }
        if (mixinClassName.endsWith(".SodiumWorldRendererCompatMixin")) {
            if (!hasField(targetNode, "level", "Lnet/minecraft/client/multiplayer/ClientLevel;")) {
                return false;
            }
            boolean hasDraw = hasMethod(targetNode, "drawChunkLayer", null);
            MethodNode setupTerrain = findMethod(targetNode, "setupTerrain", null);
            boolean hasPairedSetupHooks = setupTerrain != null
                    && hasMethodInsn(setupTerrain, "processChunkEvents", "()V")
                    && hasMethodInsn(setupTerrain, "prepareFrame", "(Lorg/joml/Vector3dc;)V");
            return hasDraw || hasPairedSetupHooks;
        }
        if (mixinClassName.endsWith(".RenderSectionManagerCompatMixin")) {
            return hasMethod(targetNode, "markGraphDirty", null)
                    || hasMethod(targetNode, "processGFNIMovement", null);
        }
        if (mixinClassName.endsWith(".VanillaSubLevelRenderDispatcherMixin")) {
            return hasMethod(targetNode, "updateCulling", null)
                    || hasMethod(targetNode, "renderSectionLayer", null)
                    || hasMethod(targetNode, "renderAfterSections", null)
                    || hasMethod(targetNode, "renderBlockEntities", null);
        }
        if (mixinClassName.endsWith(".ReachAroundSubLevelRenderDispatcherMixin")) {
            return hasMethod(targetNode, "preRenderChunks", null);
        }
        if (mixinClassName.endsWith(".PlayerNoTickLoaderMixin")) {
            return hasMethod(targetNode, "addSource", "(Lnet/minecraft/world/level/ChunkPos;)V")
                    || hasMethod(targetNode, "tick", "()V")
                    || hasMethod(targetNode, "loadChunk", "(II)Ljava/util/concurrent/CompletableFuture;");
        }
        if (mixinClassName.endsWith(".ArrayPoolMixin")) {
            return hasMethod(targetNode, "get", "(I)Letcodehome/freeterraforged/concurrent/Resource;");
        }
        if (mixinClassName.endsWith(".CullTaskMixin")) {
            return hasMethod(targetNode, "setBlockEntities", null);
        }
        if (mixinClassName.endsWith(".EntityCullingModBaseMixin")) {
            return hasMethod(targetNode, "prefetchEntityData", null);
        }
        if (mixinClassName.endsWith(".EntityCullingModMixin")) {
            return hasMethod(targetNode, "setupAABB", null);
        }
        if (mixinClassName.endsWith(".DefaultSuperRenderTypeBufferMixin")) {
            return hasMethod(targetNode, "draw", "()V");
        }
        if (mixinClassName.endsWith(".Sable206HoldingChunkMapMixin")) {
            return hasMethod(targetNode, "loadHoldingSubLevel", null);
        }
        if (mixinClassName.endsWith(".ServerSpinWaitMixin")) {
            return hasMethod(targetNode, "waitUntilNextTick", "()V")
                    && hasMethod(targetNode, "waitForTasks", "()V")
                    && hasField(targetNode, "nextTickTimeNanos", "J");
        }
        if (mixinClassName.endsWith(".IntegratedServerPriorityMixin")) {
            return hasMethod(targetNode, "initServer", "()Z");
        }
        if (mixinClassName.endsWith(".RenderSectionLazyBuffersMixin")) {
            return hasField(targetNode, "buffers", "Ljava/util/Map;")
                    && hasMethod(targetNode, "releaseBuffers", "()V")
                    && hasMethod(targetNode, "<init>", null);
        }
        if (mixinClassName.endsWith(".SectionRenderDispatcherLazyBuffersMixin")) {
            return hasField(targetNode, "toUpload", "Ljava/util/Queue;")
                    && hasField(targetNode, "closed", "Z");
        }
        if (mixinClassName.endsWith(".RebuildTaskLazyBufferMixin")) {
            return hasField(targetNode, "this$1", "Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher$RenderSection;")
                    && hasMethod(targetNode, "lambda$doTask$0", null);
        }
        if (mixinClassName.endsWith(".ResortTransparencyLazyBufferMixin")) {
            return hasField(targetNode, "this$1", "Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher$RenderSection;")
                    && hasMethod(targetNode, "doTask", null);
        }
        if (mixinClassName.endsWith(".LevelRendererPerfMixin")) {
            return hasField(targetNode, "lastViewDistance", "I")
                    && hasMethod(targetNode, "allChanged", "()V");
        }
        return true;
    }

    private static boolean hasField(ClassNode node, String name, String desc) {
        if (node.fields == null) {
            return false;
        }
        for (FieldNode f : node.fields) {
            if (name.equals(f.name) && (desc == null || desc.equals(f.desc))) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasMethod(ClassNode node, String name, String desc) {
        return findMethod(node, name, desc) != null;
    }

    private static MethodNode findMethod(ClassNode node, String name, String desc) {
        if (node.methods == null) {
            return null;
        }
        for (MethodNode m : node.methods) {
            if (name.equals(m.name) && (desc == null || desc.equals(m.desc))) {
                return m;
            }
        }
        return null;
    }

    private static boolean hasMethodInsn(MethodNode method, String name, String desc) {
        if (method.instructions == null) {
            return false;
        }
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof MethodInsnNode minsn
                    && name.equals(minsn.name)
                    && (desc == null || desc.equals(minsn.desc))) {
                return true;
            }
        }
        return false;
    }

    private static String determineRequiredMod(String mixinClassName) {
        if (mixinClassName.endsWith(".VanillaSubLevelRenderDispatcherMixin")
                || mixinClassName.endsWith(".ReachAroundSubLevelRenderDispatcherMixin")) {
            return null;
        }
        if (mixinClassName.contains(".entityculling.")) return "entityculling";
        if (mixinClassName.contains(".immediatelyfast.")) return "immediatelyfast";
        if (mixinClassName.contains(".sodium.")) return "sodium";
        if (mixinClassName.contains(".c2me.")) return "c2me";
        if (mixinClassName.contains(".freeterraforged.")) return "freeterraforged";
        if (mixinClassName.contains(".sable.")) return "sable";
        return null;
    }

    // отключаем патч на sable 2.0.7+, проверяем и версию, и появление removeHoldingSubLevel
    private static boolean isSableBefore207() {
        LoadingModList loadingMods = LoadingModList.get();
        if (loadingMods != null) {
            var file = loadingMods.getModFileById("sable");
            if (file != null && file.versionString() != null && !file.versionString().isBlank()) {
                try {
                    DefaultArtifactVersion current = new DefaultArtifactVersion(file.versionString());
                    if (current.compareTo(new DefaultArtifactVersion("2.0.7")) >= 0) {
                        return false;
                    }
                } catch (RuntimeException ignored) {
                }
            }
        }
        ClassNode holdingChunk = getClassNode("dev.ryanhcode.sable.sublevel.storage.holding.SubLevelHoldingChunk");
        if (holdingChunk != null && hasMethod(holdingChunk, "removeHoldingSubLevel", null)) {
            return false;
        }
        return true;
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

            if ("sodium".equals(id)) {
                return isClassPresent("net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer");
            }
            if ("immediatelyfast".equals(id)) {
                return isClassPresent("net.raphimc.immediatelyfast.ImmediatelyFast");
            }
            if ("c2me".equals(id)) {
                return isClassPresent("com.ishland.c2me.notickvd.common.PlayerNoTickLoader");
            }
            if ("freeterraforged".equals(id)) {
                return isClassPresent("etcodehome.freeterraforged.concurrent.pool.ArrayPool");
            }
            return false;
        });
    }

    private static boolean isClassPresent(String className) {
        return getClassNode(className) != null;
    }

    private static ClassNode getClassNode(String className) {
        try {
            return MixinService.getService()
                    .getBytecodeProvider()
                    .getClassNode(className);
        } catch (java.io.IOException | ClassNotFoundException e) {
            return null;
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
