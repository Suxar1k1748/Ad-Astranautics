package com.ad_astranautics.core.mixin.simulated;

import com.ad_astranautics.core.util.ShipPoseUtil;
import com.ad_astranautics.core.util.SpaceUtil;
import dev.simulated_team.simulated.content.blocks.throttle_lever.ThrottleLeverBlockEntity;
import dev.simulated_team.simulated.content.blocks.throttle_lever.ThrottleLeverClientGripHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ThrottleLeverClientGripHandler.class, remap = false)
public abstract class ThrottleLeverClientGripHandlerMixin {

    // simulated проверяет дистанцию в мировых координатах и сбрасывает хват на плотах Sable
    @Inject(method = "isInvalid", at = @At("HEAD"), cancellable = true, require = 0)
    private static void ad_astranautics$shipAwareThrottleGripCheck(
            ThrottleLeverBlockEntity be,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (be == null || be.isRemoved() || be.getLevel() == null) {
            return;
        }
        BlockPos pos = be.getBlockPos();
        if (!SpaceUtil.isSablePlotChunk(be.getLevel(), pos)) {
            return;
        }
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            cir.setReturnValue(true);
            return;
        }
        Boolean inRange = ShipPoseUtil.isPlayerInPlotInteractionRange(
                player, new AABB(pos), pos, player.blockInteractionRange() + 2.0
        );
        if (inRange != null) {
            cir.setReturnValue(!inRange);
        }
    }
}
