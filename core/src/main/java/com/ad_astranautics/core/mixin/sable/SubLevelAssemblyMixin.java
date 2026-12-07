package com.ad_astranautics.core.mixin.sable;

import com.ad_astranautics.core.sable.bridge.HeatMapManagerExtension;
import com.ad_astranautics.core.sable.plot.PlotLifecycleHelper;
import com.ad_astranautics.core.sable.plot.PlotLightingHelper;
import com.ad_astranautics.core.sable.plot.SpaceShipSavedData;
import com.ad_astranautics.core.sable.plot.SpaceSubLevelTickets;
import com.ad_astranautics.core.util.SpaceUtil;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = SubLevelAssemblyHelper.class, remap = false)
public abstract class SubLevelAssemblyMixin {

    @Inject(method = "assembleBlocks", at = @At("RETURN"))
    private static void ad_astranautics$finalizeNativeAssembly(
            ServerLevel level,
            BlockPos anchor,
            Iterable<BlockPos> blocks,
            BoundingBox3ic bounds,
            CallbackInfoReturnable<ServerSubLevel> cir
    ) {
        ServerSubLevel subLevel = cir.getReturnValue();
        if (subLevel == null || level == null || subLevel.isRemoved()) {
            return;
        }
        ((HeatMapManagerExtension) subLevel.getHeatMapManager()).ad_astranautics$finalizeStructureComponents();

        if (anchor != null) {
            CompoundTag userTag = subLevel.getUserDataTag();
            if (userTag == null) {
                userTag = new CompoundTag();
                subLevel.setUserDataTag(userTag);
            }
            userTag.putInt("ad_astranautics$home_x", anchor.getX());
            userTag.putInt("ad_astranautics$home_y", anchor.getY());
            userTag.putInt("ad_astranautics$home_z", anchor.getZ());
        }

        PlotLightingHelper.relightPlot(subLevel.getPlot());
        PlotLightingHelper.registerHoldersInChunkMap(level, subLevel.getPlot());

        SubLevel containing = anchor != null ? Sable.HELPER.getContaining(level, anchor) : null;
        PlotLifecycleHelper.syncNewSubLevelImmediately(level, subLevel, blocks, containing);

        if (SpaceUtil.isSpaceLevel(level)) {
            SpaceSubLevelTickets.ensurePersistent(level, subLevel);
            SpaceShipSavedData.get(level).recordShip(subLevel);
        }
    }
}
