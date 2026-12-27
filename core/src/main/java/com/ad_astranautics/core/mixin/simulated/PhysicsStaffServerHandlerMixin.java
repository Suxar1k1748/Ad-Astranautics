package com.ad_astranautics.core.mixin.simulated;

import com.ad_astranautics.core.server.ShipTeleportHandler;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler;
import net.minecraft.server.level.ServerLevel;
import org.joml.Quaterniondc;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.UUID;

@Mixin(value = PhysicsStaffServerHandler.class, remap = false)
public abstract class PhysicsStaffServerHandlerMixin {

    @Shadow
    private ServerLevel level;

    @Inject(method = "drag", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$ignoreDragDuringRecentTeleport(
            UUID playerUUID,
            UUID subLevelUUID,
            Vector3dc playerRelativeGoal,
            Vector3dc localAnchor,
            Quaterniondc orientation,
            CallbackInfo ci
    ) {
        if (this.level != null && subLevelUUID != null
                && ShipTeleportHandler.isRecentlyTeleported(subLevelUUID, this.level.getGameTime(), 20L)) {
            ci.cancel();
        }
    }
}
