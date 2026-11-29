package com.ad_astranautics.core.mixin.client;

import com.ad_astranautics.core.client.ShipSeatCameraState;
import com.ad_astranautics.core.sable.bridge.ShipSeatExtension;
import dev.ryanhcode.sable.ActiveSableCompanion;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Position;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Помогает камерным миксинам Sable находить субуровень плота по мировому SeatEntity во время setup/zoom камеры.
 */
@Mixin(value = ActiveSableCompanion.class, remap = false)
public abstract class ClientSableCompanionMixin {

    @Inject(
            method = "getContaining(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/Position;)Ldev/ryanhcode/sable/sublevel/SubLevel;",
            at = @At("HEAD"),
            cancellable = true
    )
    private void ad_astranautics$resolveSeatVehicleShipDuringCameraSetup(
            Level level,
            Position pos,
            CallbackInfoReturnable<SubLevel> cir
    ) {
        if (level == null || !level.isClientSide() || pos == null || !ShipSeatCameraState.isResolvingSeatLookup()) {
            return;
        }
        Entity cam = Minecraft.getInstance().cameraEntity;
        if (cam == null) {
            return;
        }
        Entity vehicle = cam.getVehicle();
        if (vehicle instanceof ShipSeatExtension seat
                && seat.ad_astranautics$isBoundToShip()
                && pos == vehicle.position()) {
            SubLevel ship = ((ActiveSableCompanion) (Object) this).getVehicleSubLevel(cam);
            if (ship != null && !ship.isRemoved()) {
                cir.setReturnValue(ship);
            }
        }
    }
}
