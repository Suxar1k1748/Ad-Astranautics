package com.ad_astranautics.fixes.aeroworks;

import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

public final class AeroworksCompatHelper {

    private AeroworksCompatHelper() {}

    public static void crossDimensionalPlayerInRange(
            Player player,
            Level world,
            BlockPos pos,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (ShipyardManager.isShipyardPlot(pos) && player != null && player.getServer() != null) {
            ServerSubLevel subLevel = ShipyardManager.resolveSubLevel(player.getServer(), pos);
            if (subLevel != null && !subLevel.isRemoved() && subLevel.getLevel() == player.level()) {
                Vec3 worldBlockPos = subLevel.logicalPose().transformPosition(Vec3.atCenterOf(pos));
                double range = player.blockInteractionRange() + 4.0;
                boolean inRange = player.getEyePosition().distanceToSqr(worldBlockPos) < range * range;
                cir.setReturnValue(inRange);
            }
        }
    }
}
