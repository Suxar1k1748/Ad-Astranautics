package com.ad_astranautics.core.mixin.adastra;

import com.ad_astranautics.core.oxygen.OxygenFieldManager;
import earth.terrarium.adastra.common.blockentities.base.MachineBlockEntity;
import earth.terrarium.adastra.common.blockentities.machines.OxygenDistributorBlockEntity;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Set;

@Mixin(OxygenDistributorBlockEntity.class)
public abstract class OxygenDistributorBlockEntityMixin {

    @Shadow(remap = false) private boolean shouldSyncPositions;

    @Inject(method = "clearOxygenBlocks", at = @At("RETURN"), remap = false)
    private void onClearOxygenBlocks(CallbackInfo ci) {
        this.shouldSyncPositions = true;
        ((MachineBlockEntity) (Object) this).sync();
        OxygenFieldManager.unregisterDistributor((OxygenDistributorBlockEntity) (Object) this);
    }

    @Inject(method = "resetLastDistributedBlocks", at = @At("RETURN"), remap = false)
    private void onResetLastDistributedBlocks(Set<BlockPos> positions, CallbackInfo ci) {
        OxygenFieldManager.registerDistributor((OxygenDistributorBlockEntity) (Object) this);
    }
}
