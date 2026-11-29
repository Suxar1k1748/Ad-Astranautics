package com.ad_astranautics.fixes.mixin.simulated;

import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.simulated_team.simulated.util.SimMovementContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = SimMovementContext.class, remap = false)
public class SimMovementContextMixin {

    @Inject(method = "getMovementContext", at = @At("HEAD"), cancellable = true)
    private static void ad_astranautics$crossDimensionalMovementContext(Level level, Vec3 position, CallbackInfoReturnable<SimMovementContext> cir) {
        if (position == null) return;
        BlockPos pos = BlockPos.containing(position.x, position.y, position.z);

        if (ShipyardManager.isShipyardPlot(pos) && level instanceof ServerLevel serverLevel) {
            ServerSubLevel subLevel = ShipyardManager.resolveSubLevel(serverLevel.getServer(), pos);
            if (subLevel != null && !subLevel.isRemoved()) {
                Pose3d logicalPose = subLevel.logicalPose();
                Vec3 globalPosition = logicalPose.transformPosition(position);
                Quaterniond orientation = logicalPose.orientation();
                Level effectiveLevel = subLevel.getLevel() != null ? subLevel.getLevel() : level;
                cir.setReturnValue(new SimMovementContext(effectiveLevel, position, globalPosition, orientation, subLevel));
            }
        }
    }
}
