package com.ad_astranautics.fixes.mixin.simulated;

import com.ad_astranautics.fixes.sable.CrossDimBlockHelper;
import dev.simulated_team.simulated.content.blocks.spring.SpringBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(value = SpringBlockEntity.class, remap = false)
public abstract class SpringBlockEntityMixin {

    @Shadow protected BlockPos partnerPos;

    @Inject(method = "getPairedSpring", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$crossDimensionPairedSpring(CallbackInfoReturnable<SpringBlockEntity> cir) {
        SpringBlockEntity self = (SpringBlockEntity) (Object) this;
        SpringBlockEntity partner = CrossDimBlockHelper.resolvePartnerBlockEntity(self, this.partnerPos, SpringBlockEntity.class);
        if (partner != null) {
            cir.setReturnValue(partner);
        }
    }

    @Redirect(
            method = "tryChangeLengthOrError",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;getBlockEntity(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/entity/BlockEntity;"
            )
    )
    private BlockEntity ad_astranautics$redirectTryChangeLengthGetBlockEntity(Level instance, BlockPos pos) {
        SpringBlockEntity self = (SpringBlockEntity) (Object) this;
        if (this.partnerPos != null && pos.equals(this.partnerPos)) {
            SpringBlockEntity partner = self.getPairedSpring();
            if (partner != null) {
                return partner;
            }
        }
        return instance.getBlockEntity(pos);
    }
}
