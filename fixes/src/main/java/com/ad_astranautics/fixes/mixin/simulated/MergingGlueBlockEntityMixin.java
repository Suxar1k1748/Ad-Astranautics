package com.ad_astranautics.fixes.mixin.simulated;

import com.ad_astranautics.fixes.sable.CrossDimBlockHelper;
import dev.simulated_team.simulated.content.blocks.merging_glue.MergingGlueBlockEntity;
import dev.simulated_team.simulated.index.SimBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(value = MergingGlueBlockEntity.class, remap = false)
public abstract class MergingGlueBlockEntityMixin {

    @Shadow private BlockPos partnerPosition;

    @Unique
    private static final ThreadLocal<Boolean> ad_astranautics$BREAKING_PARTNER = ThreadLocal.withInitial(() -> false);

    @Inject(method = "getPartnerGlue", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$crossDimensionPartnerGlue(CallbackInfoReturnable<MergingGlueBlockEntity> cir) {
        MergingGlueBlockEntity self = (MergingGlueBlockEntity) (Object) this;
        MergingGlueBlockEntity partner = CrossDimBlockHelper.resolvePartnerBlockEntity(
                self, this.partnerPosition, MergingGlueBlockEntity.class);
        if (partner != null) {
            cir.setReturnValue(partner);
        }
    }

    @Inject(method = "breakGlue", at = @At("HEAD"))
    private void ad_astranautics$destroyCrossDimensionPartner(CallbackInfo ci) {
        if (Boolean.TRUE.equals(ad_astranautics$BREAKING_PARTNER.get())) {
            return;
        }
        MergingGlueBlockEntity self = (MergingGlueBlockEntity) (Object) this;
        Level targetLevel = CrossDimBlockHelper.resolvePartnerLevel(self, this.partnerPosition);
        if (targetLevel != null && targetLevel != self.getLevel()
                && targetLevel.getBlockState(this.partnerPosition).getBlock() == SimBlocks.MERGING_GLUE.get()) {
            ad_astranautics$BREAKING_PARTNER.set(true);
            try {
                targetLevel.destroyBlock(this.partnerPosition, true);
            } finally {
                ad_astranautics$BREAKING_PARTNER.set(false);
            }
        }
    }
}
