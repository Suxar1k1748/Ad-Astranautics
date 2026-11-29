package com.ad_astranautics.core.mixin.sable;

import com.ad_astranautics.core.sable.shipyard.PlotLightingHelper;
import com.ad_astranautics.core.sable.shipyard.ShipyardAssemblyPipeline;
import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = SubLevelAssemblyHelper.class, remap = false)
public abstract class SubLevelAssemblyMixin {

    @Inject(method = "assembleBlocks", at = @At("HEAD"), cancellable = true)
    private static void ad_astranautics$assembleIntoShipyard(
            ServerLevel level,
            BlockPos anchor,
            Iterable<BlockPos> blocks,
            BoundingBox3ic bounds,
            CallbackInfoReturnable<ServerSubLevel> cir
    ) {
        ServerSubLevel subLevel = ShipyardAssemblyPipeline.assemble(level, anchor, blocks, bounds);
        if (subLevel != null) {
            cir.setReturnValue(subLevel);
        }
    }

    @Inject(method = "assembleBlocks", at = @At("RETURN"))
    private static void ad_astranautics$relightFallbackAssembly(
            ServerLevel level,
            BlockPos anchor,
            Iterable<BlockPos> blocks,
            BoundingBox3ic bounds,
            CallbackInfoReturnable<ServerSubLevel> cir
    ) {
        ServerSubLevel subLevel = cir.getReturnValue();
        if (subLevel != null && level != null
                && (ShipyardManager.getShipyardLevel(level.getServer()) == null
                || ShipyardManager.isShipyardLevel(level))) {
            PlotLightingHelper.relightPlot(subLevel.getPlot());
        }
    }
}
