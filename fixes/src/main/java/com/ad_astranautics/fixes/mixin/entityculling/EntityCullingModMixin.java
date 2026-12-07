package com.ad_astranautics.fixes.mixin.entityculling;

import com.ad_astranautics.fixes.entityculling.EntityCullingCompatHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "dev.tr7zw.entityculling.EntityCullingMod", remap = false)
public abstract class EntityCullingModMixin {

    @Inject(method = "setupAABB", at = @At("RETURN"), cancellable = true, require = 0)
    private void ad_astranautics$projectPlotBlockEntityAabb(
            BlockEntity entity,
            BlockPos pos,
            CallbackInfoReturnable<AABB> cir
    ) {
        AABB projected = EntityCullingCompatHelper.projectSetupAABB(pos, cir.getReturnValue());
        if (projected != cir.getReturnValue()) {
            cir.setReturnValue(projected);
        }
    }
}
