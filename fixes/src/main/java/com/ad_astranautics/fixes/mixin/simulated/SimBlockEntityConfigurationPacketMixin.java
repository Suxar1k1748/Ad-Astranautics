package com.ad_astranautics.fixes.mixin.simulated;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.simulated_team.simulated.network.packets.helpers.SimBlockEntityConfigurationPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(value = SimBlockEntityConfigurationPacket.class, remap = false)
public abstract class SimBlockEntityConfigurationPacketMixin {

    @Shadow
    public abstract BlockPos getPos();

    @Shadow
    protected abstract int maxRangeSqr();

    @WrapOperation(
            method = "handle",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;distanceToSqr(Lnet/minecraft/world/phys/Vec3;)D"),
            remap = false
    )
    private double ad_astranautics$transformedDistanceCheck(ServerPlayer player, Vec3 centerPos, Operation<Double> original) {
        BlockPos pos = this.getPos();
        if (player.canInteractWithBlock(pos, Math.sqrt(Math.max(1, this.maxRangeSqr())))) {
            return 0.0;
        }
        return original.call(player, centerPos);
    }
}
