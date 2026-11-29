package com.ad_astranautics.fixes.mixin.simulated;

import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import dev.ryanhcode.sable.ActiveSableCompanion;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.simulated_team.simulated.content.entities.launched_plunger.LaunchedPlungerEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ActiveSableCompanion.class, remap = false)
public abstract class ActiveSableCompanionSimulatedMixin {

    @Inject(method = "getContaining(Lnet/minecraft/world/entity/Entity;)Ldev/ryanhcode/sable/sublevel/SubLevel;", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$getContainingPlunger(Entity entity, CallbackInfoReturnable<SubLevel> cir) {
        if (entity instanceof LaunchedPlungerEntity plunger && plunger.isPlunged()) {
            BlockPos plungedPos = plunger.getData(LaunchedPlungerEntity.PLUNGED_BLOCK_POS);
            if (ShipyardManager.isShipyardPlot(plungedPos) && entity.level() instanceof ServerLevel serverLevel) {
                ServerSubLevel sub = ShipyardManager.resolveSubLevel(serverLevel.getServer(), plungedPos);
                if (sub != null && !sub.isRemoved()) {
                    cir.setReturnValue(sub);
                }
            }
        }
    }
}
