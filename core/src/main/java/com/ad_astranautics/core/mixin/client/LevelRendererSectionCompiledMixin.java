package com.ad_astranautics.core.mixin.client;

import com.ad_astranautics.core.sable.shipyard.ShipyardConstants;
import com.ad_astranautics.core.util.SpaceUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = LevelRenderer.class, priority = 900)
public class LevelRendererSectionCompiledMixin {

    // приоритет 900 до Sable чтобы сущности в нескомпилированных пустых секциях не пропадали
    @Inject(method = "isSectionCompiled", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$bypassSectionCompiledCheck(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && (SpaceUtil.isSpaceLevel(mc.level)
                || ShipyardConstants.isPlotGridBlock(pos.getX(), pos.getZ())
                || pos.getY() >= mc.level.getMaxBuildHeight()
                || pos.getY() < mc.level.getMinBuildHeight())) {
            cir.setReturnValue(true);
        }
    }
}
