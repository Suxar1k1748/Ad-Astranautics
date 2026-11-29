package com.ad_astranautics.fixes.mixin.createaddition;

import com.ad_astranautics.fixes.createaddition.CreateAdditionCompatHelper;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.mrh0.createaddition.rendering.WireNodeRenderer", remap = false)
public abstract class WireNodeRendererMixin {

    @Inject(method = "getRenderBoundingBox", at = @At("RETURN"), cancellable = true)
    private void ad_astranautics$clampCrossPlotBoundingBox(
            BlockEntity be,
            CallbackInfoReturnable<AABB> cir
    ) {
        AABB clamped = CreateAdditionCompatHelper.clampWireRenderBoundingBox(be, cir.getReturnValue());
        if (clamped != cir.getReturnValue()) {
            cir.setReturnValue(clamped);
        }
    }
}
