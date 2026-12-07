package com.ad_astranautics.fixes.mixin.entityculling;

import com.ad_astranautics.fixes.entityculling.EntityCullingCompatHelper;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "dev.tr7zw.entityculling.EntityCullingModBase", remap = false)
public abstract class EntityCullingModBaseMixin {

    @Inject(method = "prefetchEntityData", at = @At("RETURN"), require = 0)
    private void ad_astranautics$projectPlotEntityData(Entity entity, CallbackInfoReturnable<Object> cir) {
        EntityCullingCompatHelper.projectPlotEntity(entity, cir.getReturnValue());
    }
}
