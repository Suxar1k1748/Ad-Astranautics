package com.ad_astranautics.core.mixin.client;

import com.ad_astranautics.core.client.ShipSeatCameraState;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MouseHandler.class)
public abstract class MouseHandlerSeatTurnMixin {

    @WrapOperation(
            method = "turnPlayer",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"
            )
    )
    private void ad_astranautics$onTurnPlayer(LocalPlayer player, double yRot, double xRot, Operation<Void> original) {
        if (ShipSeatCameraState.isSeatedOnShip) {
            float f = (float) xRot * 0.15F;
            float f1 = (float) yRot * 0.15F;
            ShipSeatCameraState.turn(f1, f);
        } else {
            original.call(player, yRot, xRot);
        }
    }
}
