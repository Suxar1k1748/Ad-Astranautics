package com.ad_astranautics.fixes.mixin.aeroworks;

import com.ad_astranautics.fixes.aeroworks.AeroworksCompatHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "com.mred231.aeroworks.content.joystick.JoystickBlockEntity", remap = false)
public abstract class JoystickBlockEntityMixin {

    @Inject(method = "playerInRange", at = @At("HEAD"), cancellable = true)
    private static void ad_astranautics$crossDimensionalPlayerInRange(
            Player player,
            Level world,
            BlockPos pos,
            CallbackInfoReturnable<Boolean> cir
    ) {
        AeroworksCompatHelper.crossDimensionalPlayerInRange(player, world, pos, cir);
    }
}
