package com.ad_astranautics.core.mixin.sable;

import com.ad_astranautics.core.sable.shipyard.ShipyardContext;
import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Делегирует raycast с верфи в реальное измерение корабля (с приоритетом выше Sable @Overwrite).
 */
@Mixin(value = BlockGetter.class, priority = 1200)
public interface BlockGetterClipMixin {

    @Inject(method = "clip", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$delegateShipyardClip(ClipContext clipContext, CallbackInfoReturnable<BlockHitResult> cir) {
        if (!(this instanceof ServerLevel self) || clipContext == null || !ShipyardManager.isShipyardLevel(self)) {
            return;
        }
        // движки и прочие модули помечают doNotProject чтобы проверить только сырые блоки плота на верфи
        if (clipContext instanceof ClipContextExtension ext && ext.sable$doNotProject()) {
            return;
        }
        BlockPos fromPos = BlockPos.containing(clipContext.getFrom());
        ServerLevel gameplayLevel = ShipyardContext.resolveGameplayLevel(self, fromPos);
        if (gameplayLevel == null || gameplayLevel == self) {
            return;
        }
        if (ShipyardContext.enterDelegation()) {
            try {
                cir.setReturnValue(gameplayLevel.clip(clipContext));
            } finally {
                ShipyardContext.exitDelegation();
            }
        }
    }
}
