package com.ad_astranautics.fixes.mixin.aeroworks;

import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import com.ad_astranautics.fixes.aeroworks.AeroworksCompatHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.UUID;

@Mixin(targets = "com.mred231.aeroworks.content.controls.console.ConsoleBlockEntity", remap = false)
public abstract class ConsoleBlockEntityMixin {

    @Inject(method = "playerInRange", at = @At("HEAD"), cancellable = true)
    private static void ad_astranautics$crossDimensionalPlayerInRange(
            Player player,
            Level world,
            BlockPos pos,
            CallbackInfoReturnable<Boolean> cir
    ) {
        AeroworksCompatHelper.crossDimensionalPlayerInRange(player, world, pos, cir);
    }

    @Redirect(
            method = "tick",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;getPlayerByUUID(Ljava/util/UUID;)Lnet/minecraft/world/entity/player/Player;"
            )
    )
    private Player ad_astranautics$resolveShipyardPlayerByUUID(Level level, UUID uuid) {
        if (uuid != null && ShipyardManager.isShipyardLevel(level) && level instanceof ServerLevel serverLevel) {
            return serverLevel.getServer().getPlayerList().getPlayer(uuid);
        }
        return level.getPlayerByUUID(uuid);
    }
}
