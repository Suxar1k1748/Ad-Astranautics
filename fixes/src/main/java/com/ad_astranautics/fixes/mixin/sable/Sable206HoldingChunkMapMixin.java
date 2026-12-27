package com.ad_astranautics.fixes.mixin.sable;

import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.storage.HoldingSubLevel;
import dev.ryanhcode.sable.sublevel.storage.holding.GlobalSavedSubLevelPointer;
import dev.ryanhcode.sable.sublevel.storage.holding.SubLevelHoldingChunkMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectMap;
import it.unimi.dsi.fastutil.objects.ObjectSet;
import net.minecraft.server.level.ServerLevel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.UUID;

// фикс только для sable 2.0.6, в версии 2.0.7 починено
@Mixin(value = SubLevelHoldingChunkMap.class, remap = false)
public abstract class Sable206HoldingChunkMapMixin {

    private static final Logger LOGGER = LoggerFactory.getLogger("AdAstranautics/Fixes");

    @Shadow
    @Final
    private ServerLevel level;
    @Shadow
    @Final
    private ServerSubLevelContainer container;
    @Shadow
    @Final
    private Object2ObjectMap<UUID, HoldingSubLevel> allHoldingSubLevels;
    @Shadow
    @Final
    private ObjectSet<GlobalSavedSubLevelPointer> queuedDeletion;

    @Inject(method = "loadHoldingSubLevel", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$skipDuplicateInSameContainer(HoldingSubLevel holding, CallbackInfo ci) {
        if (holding == null || this.container == null) {
            return;
        }
        UUID uuid = holding.data().uuid();
        SubLevel live = this.container.getSubLevel(uuid);
        if (live != null) {
            this.allHoldingSubLevels.remove(uuid);
            if (holding.pointer() != null && this.queuedDeletion != null) {
                this.queuedDeletion.add(holding.pointer());
            }
            LOGGER.warn(
                    "Dropping stale holding copy of sub-level {} in {}: already loaded in container (Sable 2.0.6 fix).",
                    uuid, this.level != null ? this.level.dimension().location() : "?");
            ci.cancel();
        }
    }
}
