package com.ad_astranautics.core.mixin.core;

import com.ad_astranautics.core.gravity.GravityFieldManager;
import com.ad_astranautics.core.oxygen.OxygenFieldManager;
import earth.terrarium.adastra.common.blockentities.machines.GravityNormalizerBlockEntity;
import earth.terrarium.adastra.common.blockentities.machines.OxygenDistributorBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BlockEntity.class)
public abstract class BlockEntityMixin {

    @Inject(method = "clearRemoved", at = @At("RETURN"))
    private void ad_astranautics$clearRemoved(CallbackInfo ci) {
        BlockEntity be = (BlockEntity) (Object) this;
        if (be.getLevel() == null) return;
        if (be instanceof GravityNormalizerBlockEntity normalizer) {
            GravityFieldManager.registerNormalizer(normalizer);
        } else if (be instanceof OxygenDistributorBlockEntity distributor) {
            OxygenFieldManager.registerDistributor(distributor);
        }
    }

    @Inject(method = "setRemoved", at = @At("RETURN"))
    private void ad_astranautics$setRemoved(CallbackInfo ci) {
        BlockEntity be = (BlockEntity) (Object) this;
        if (be.getLevel() == null) return;
        if (be instanceof GravityNormalizerBlockEntity normalizer) {
            GravityFieldManager.unregisterNormalizer(normalizer);
        } else if (be instanceof OxygenDistributorBlockEntity distributor) {
            OxygenFieldManager.unregisterDistributor(distributor);
        }
    }
}
