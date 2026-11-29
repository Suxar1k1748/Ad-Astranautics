package com.ad_astranautics.core.mixin.world;

import com.ad_astranautics.core.sable.shipyard.ShipyardContext;
import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Делегирует чтение биома с плота верфи в реальную позицию корабля в gameplay-измерении.
 */
@Mixin(LevelReader.class)
public interface ShipyardLevelReaderMixin {

    @Inject(method = "getBiome", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$delegateShipyardBiome(BlockPos pos, CallbackInfoReturnable<Holder<Biome>> cir) {
        if (!(this instanceof ServerLevel self) || pos == null || !ShipyardManager.isShipyardLevel(self)) {
            return;
        }
        ServerLevel gameplayLevel = ShipyardContext.resolveGameplayLevel(self, pos);
        if (gameplayLevel == null || gameplayLevel == self) {
            return;
        }
        BlockPos lookupPos = pos;
        if (ShipyardManager.isShipyardPlot(pos)) {
            ServerSubLevel ship = ShipyardManager.resolveSubLevel(self, pos);
            if (ship != null && !ship.isRemoved()) {
                lookupPos = BlockPos.containing(ship.logicalPose().transformPosition(Vec3.atCenterOf(pos)));
            }
        }
        if (ShipyardContext.enterDelegation()) {
            try {
                cir.setReturnValue(gameplayLevel.getBiome(lookupPos));
            } finally {
                ShipyardContext.exitDelegation();
            }
        }
    }
}
