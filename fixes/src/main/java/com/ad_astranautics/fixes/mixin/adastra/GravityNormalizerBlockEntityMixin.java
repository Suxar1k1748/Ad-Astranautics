package com.ad_astranautics.fixes.mixin.adastra;

import com.ad_astranautics.core.mixin.adastra.GravityNormalizerBlockEntityAccessor;
import earth.terrarium.adastra.common.blockentities.machines.GravityNormalizerBlockEntity;
import earth.terrarium.adastra.common.blockentities.base.EnergyContainerMachineBlockEntity;
import earth.terrarium.common_storage_lib.storage.base.UpdateManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.ad_astranautics.core.gravity.GravityFieldManager;
import earth.terrarium.adastra.api.systems.GravityApi;
import earth.terrarium.adastra.common.blockentities.base.MachineBlockEntity;
import java.util.Set;

@Mixin(GravityNormalizerBlockEntity.class)
public abstract class GravityNormalizerBlockEntityMixin {

    @Shadow(remap = false) private boolean shouldSyncPositions;

    @Inject(method = "clearGravityBlocks", at = @At("RETURN"), remap = false)
    private void onClearGravityBlocks(CallbackInfo ci) {
        this.shouldSyncPositions = true;
        ((MachineBlockEntity) (Object) this).sync();
        GravityFieldManager.unregisterNormalizer((GravityNormalizerBlockEntity) (Object) this);
    }

    @Inject(method = "resetLastDistributedBlocks", at = @At("RETURN"), remap = false)
    private void onResetLastDistributedBlocks(Set<BlockPos> positions, CallbackInfo ci) {
        GravityFieldManager.registerNormalizer((GravityNormalizerBlockEntity) (Object) this);
    }

    @Inject(method = "setTargetGravity", at = @At("RETURN"), remap = false)
    private void onSetTargetGravity(float targetGravity, CallbackInfo ci) {
        GravityNormalizerBlockEntity self = (GravityNormalizerBlockEntity) (Object) this;
        self.setChanged();
        ((MachineBlockEntity) (Object) this).sync();
        Set<BlockPos> blocks = ((GravityNormalizerBlockEntityAccessor) self).getLastDistributedBlocks();
        if (self.getLevel() != null && !self.getLevel().isClientSide() && blocks != null && !blocks.isEmpty()) {
            GravityApi.API.setGravity(self.getLevel(), blocks, targetGravity);
        }
        GravityFieldManager.onNormalizerUpdated(self);
    }
}
