package com.ad_astranautics.core.mixin.sable;

import com.ad_astranautics.core.util.SpaceUtil;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ryanhcode.sable.Sable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerGamePacketListenerMixin {

    @Shadow public ServerPlayer player;

    // на быстрых кораблях (и в космосе, и в атмосфере) серверная проверка коллизий ложно откидывает игрока назад из-за лага позы
    @Inject(
            method = "isPlayerCollidingWithAnythingNew",
            at = @At("HEAD"),
            cancellable = true
    )
    private void ad_astranautics$noCollisionInSpace(
            LevelReader levelReader,
            AABB aabb,
            double x,
            double y,
            double z,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (this.player != null && (SpaceUtil.isSpaceLevel(this.player.serverLevel())
                || Sable.HELPER.getTrackingSubLevel(this.player) != null)) {
            cir.setReturnValue(false);
        }
    }

    @WrapOperation(
            method = "handleUseItemOn",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/level/ServerPlayer;canInteractWithBlock(Lnet/minecraft/core/BlockPos;D)Z"
            )
    )
    private boolean ad_astranautics$wrapCanInteractInUseItemOn(ServerPlayer player, BlockPos pos, double dist, Operation<Boolean> original) {
        if (SpaceUtil.isSablePlotChunk(player.level(), pos)) {
            return original.call(player, pos, dist);
        }
        if (SpaceUtil.isSpaceLevel(player.level())) {
            // в космосе вне плота строить нельзя
            return false;
        }
        return original.call(player, pos, dist);
    }
}
