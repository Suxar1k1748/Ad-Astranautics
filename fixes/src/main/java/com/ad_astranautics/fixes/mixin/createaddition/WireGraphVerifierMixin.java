package com.ad_astranautics.fixes.mixin.createaddition;

import com.ad_astranautics.fixes.createaddition.CreateAdditionCompatHelper;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.mrh0.createaddition.energy.network.WireGraphVerifier", remap = false)
public abstract class WireGraphVerifierMixin {

    @Shadow
    private ServerLevel level;

    @Shadow
    private LongOpenHashSet unresolved;

    @Inject(method = "readFromDisk", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$skipCrossDimensionDiskRead(long posLong, CallbackInfo ci) {
        if (CreateAdditionCompatHelper.shouldSkipVerifierChunkRead(this.level, posLong)) {
            if (this.unresolved != null) {
                this.unresolved.add(posLong);
            }
            ci.cancel();
        }
    }
}
