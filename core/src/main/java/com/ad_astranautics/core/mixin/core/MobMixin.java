package com.ad_astranautics.core.mixin.core;

import com.ad_astranautics.core.util.SpaceUtil;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Mob.class)
public class MobMixin {

    @Inject(method = "checkDespawn", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$cancelDespawnInSpace(CallbackInfo ci) {
        Mob mob = (Mob) (Object) this;
        if (SpaceUtil.isSpaceLevel(mob.level())) {
            ci.cancel();
        }
    }
}
