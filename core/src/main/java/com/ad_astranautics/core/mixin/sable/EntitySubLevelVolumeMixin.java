package com.ad_astranautics.core.mixin.sable;

import com.ad_astranautics.core.sable.ShipVolumeTracker;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Entity.class, priority = 1500)
public abstract class EntitySubLevelVolumeMixin {

    @Inject(method = "move", at = @At("RETURN"))
    private void ad_astranautics$reconcileShipVolumeAfterMove(MoverType type, Vec3 movement, CallbackInfo ci) {
        ShipVolumeTracker.reconcileAfterEntityMove((Entity) (Object) this);
    }
}
