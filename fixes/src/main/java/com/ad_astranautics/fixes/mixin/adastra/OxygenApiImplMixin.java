package com.ad_astranautics.fixes.mixin.adastra;

import com.ad_astranautics.core.oxygen.OxygenFieldManager;
import earth.terrarium.adastra.common.systems.OxygenApiImpl;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = OxygenApiImpl.class, remap = false)
public abstract class OxygenApiImplMixin {

    @Inject(method = "hasOxygen(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)Z", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$hasOxygenBlock(Level level, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        if (OxygenFieldManager.hasOxygen(level, pos)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "hasOxygen(Lnet/minecraft/world/entity/Entity;)Z", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$hasOxygenEntity(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (OxygenFieldManager.hasOxygenForEntity(entity)) {
            cir.setReturnValue(true);
        }
    }
}
