package com.ad_astranautics.fixes.mixin.adastra;

import com.ad_astranautics.core.flag.FlagWaypointManager;
import com.ad_astranautics.fixes.adastra.flag.AdAstraFlagSupport;
import earth.terrarium.adastra.common.blocks.FlagBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FlagBlock.class)
public abstract class FlagBlockMixin {

    @Inject(method = "useWithoutItem", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$openWaypointScreen(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            BlockHitResult hit,
            CallbackInfoReturnable<InteractionResult> cir
    ) {
        if (level.isClientSide()) {
            cir.setReturnValue(InteractionResult.SUCCESS);
            return;
        }
        if (level instanceof ServerLevel serverLevel && player instanceof ServerPlayer serverPlayer) {
            BlockPos upperPos = state.getValue(FlagBlock.HALF) == DoubleBlockHalf.LOWER ? pos.above() : pos;
            FlagWaypointManager.FlagBlockInfo info = AdAstraFlagSupport.inspect(serverLevel, upperPos);
            if (info.validFlag()) {
                FlagWaypointManager.openScreenForPlayer(
                        serverPlayer,
                        serverLevel,
                        upperPos,
                        info.ownerId(),
                        info.ownerName(),
                        info.blockId(),
                        info.colorRgb()
                );
            }
            cir.setReturnValue(InteractionResult.CONSUME);
        }
    }
}
