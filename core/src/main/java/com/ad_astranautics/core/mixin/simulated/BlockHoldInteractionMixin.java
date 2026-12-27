package com.ad_astranautics.core.mixin.simulated;

import com.ad_astranautics.core.util.ShipPoseUtil;
import dev.simulated_team.simulated.util.hold_interaction.BlockHoldInteraction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Position;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = BlockHoldInteraction.class, remap = false)
public abstract class BlockHoldInteractionMixin {

    @Shadow
    public static double getInteractionRange(Player player) {
        throw new AssertionError();
    }

    // на скорости пакет рычага отстаёт на тик, поэтому считаем дистанцию в координатах корабля
    @Inject(
            method = "inInteractionRange(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/core/Position;D)Z",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private static void ad_astranautics$shipAwareHoldRangePos(
            Player player,
            Position pos,
            double bonus,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (player == null || pos == null) return;
        ad_astranautics$checkPlotHoldRange(player, pos.x(), pos.y(), pos.z(), bonus, cir);
    }

    @Inject(
            method = "inInteractionRange(Lnet/minecraft/world/entity/player/Player;Lorg/joml/Vector3dc;D)Z",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private static void ad_astranautics$shipAwareHoldRangeVec(
            Player player,
            Vector3dc pos,
            double bonus,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (player == null || pos == null) return;
        ad_astranautics$checkPlotHoldRange(player, pos.x(), pos.y(), pos.z(), bonus, cir);
    }

    private static void ad_astranautics$checkPlotHoldRange(
            Player player,
            double x,
            double y,
            double z,
            double bonus,
            CallbackInfoReturnable<Boolean> cir
    ) {
        BlockPos blockPos = BlockPos.containing(x, y, z);
        double reach = getInteractionRange(player) + bonus;
        Boolean inRange = ShipPoseUtil.isPlayerInPlotInteractionRange(
                player, AABB.ofSize(new Vec3(x, y, z), 1.0, 1.0, 1.0), blockPos, reach
        );
        if (inRange != null) {
            cir.setReturnValue(inRange);
        }
    }
}
