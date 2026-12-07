package com.ad_astranautics.fixes.mixin.entityculling;

import com.ad_astranautics.fixes.entityculling.EntityCullingCompatHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.List;

@Pseudo
@Mixin(targets = "dev.tr7zw.entityculling.CullTask", remap = false)
public abstract class CullTaskMixin {

    @SuppressWarnings("rawtypes")
    @ModifyVariable(method = "setBlockEntities", at = @At("HEAD"), argsOnly = true, require = 0)
    private List ad_astranautics$appendSubLevelBlockEntities(List blockEntities) {
        return EntityCullingCompatHelper.appendSubLevelBlockEntities(blockEntities);
    }
}
