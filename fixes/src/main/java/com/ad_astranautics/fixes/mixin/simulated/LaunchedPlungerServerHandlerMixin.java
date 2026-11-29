package com.ad_astranautics.fixes.mixin.simulated;

import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import dev.ryanhcode.sable.ActiveSableCompanion;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.simulated_team.simulated.content.entities.launched_plunger.LaunchedPlungerEntity;
import dev.simulated_team.simulated.content.entities.launched_plunger.LaunchedPlungerServerHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = LaunchedPlungerServerHandler.class, remap = false)
public abstract class LaunchedPlungerServerHandlerMixin {

    @Redirect(
            method = "physicsTickAllPlungers",
            at = @At(value = "INVOKE", target = "Ldev/ryanhcode/sable/ActiveSableCompanion;getContaining(Lnet/minecraft/world/entity/Entity;)Ldev/ryanhcode/sable/sublevel/SubLevel;")
    )
    private static SubLevel ad_astranautics$getContainingPlunger(ActiveSableCompanion helper, Entity entity) {
        if (entity instanceof LaunchedPlungerEntity plunger && plunger.isPlunged()) {
            BlockPos plungedPos = plunger.getData(LaunchedPlungerEntity.PLUNGED_BLOCK_POS);
            if (ShipyardManager.isShipyardPlot(plungedPos) && entity.level().getServer() != null) {
                ServerSubLevel subLevel = ShipyardManager.getSubLevelForPlot(entity.level().getServer(), plungedPos);
                if (subLevel == null) {
                    subLevel = ShipyardManager.getShipForChunk(plungedPos.getX() >> 4, plungedPos.getZ() >> 4);
                }
                if (subLevel != null && !subLevel.isRemoved()) {
                    return subLevel;
                }
            }
            SubLevel containing = helper.getContaining(entity.level(), entity.position());
            if (containing != null && !containing.isRemoved()) {
                return containing;
            }
        }
        return helper.getContaining(entity);
    }
}
