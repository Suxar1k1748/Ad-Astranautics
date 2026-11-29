package com.ad_astranautics.core.mixin.sable;

import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.EntityMovementExtension;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = FallingBlockEntity.class, priority = 1100)
public abstract class FallingBlockEntitySableFixMixin {

    // если блок вылетел ниже плота, сбрасываем привязку к кораблю чтобы он проверял реальную землю в мире
    @Inject(
            method = "tick",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/item/FallingBlockEntity;onGround()Z",
                    shift = At.Shift.BEFORE
            )
    )
    private void ad_astranautics$fixFallingBlockGroundCheck(CallbackInfo ci, @Local(ordinal = 0) LocalRef<BlockPos> blockPos) {
        FallingBlockEntity self = (FallingBlockEntity) (Object) this;
        if (self.level() instanceof ServerLevel sl && !ShipyardManager.isShipyardLevel(sl)) {
            SubLevel tracking = Sable.HELPER.getTrackingSubLevel(self);
            if (tracking != null && tracking.getPlot() != null && tracking.getPlot().getBoundingBox() != null) {
                Vec3 localPos = tracking.logicalPose().transformPositionInverse(self.position());
                if (localPos.y < tracking.getPlot().getBoundingBox().minY() - 0.5) {
                    blockPos.set(self.blockPosition());
                    if (self instanceof EntityMovementExtension ext) {
                        ext.sable$setTrackingSubLevel(null);
                    }
                }
            }
        }
    }
}
