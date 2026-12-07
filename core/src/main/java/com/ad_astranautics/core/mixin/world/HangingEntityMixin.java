package com.ad_astranautics.core.mixin.world;

import com.ad_astranautics.core.sable.plot.PlotGridConstants;
import net.minecraft.world.entity.decoration.HangingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HangingEntity.class)
public abstract class HangingEntityMixin {

    // recreateFromPacket ставит oldPos в угол блока до сдвига к стене а без тиков на плоту рамки интерполируются внутрь блока
    @Inject(method = "recalculateBoundingBox", at = @At("TAIL"))
    private void ad_astranautics$syncOldPosOnShipPlot(CallbackInfo ci) {
        HangingEntity self = (HangingEntity) (Object) this;
        if (self.level() != null && self.level().isClientSide
                && PlotGridConstants.isPlotGridBlock(self.blockPosition().getX(), self.blockPosition().getZ())) {
            self.setOldPosAndRot();
        }
    }
}
