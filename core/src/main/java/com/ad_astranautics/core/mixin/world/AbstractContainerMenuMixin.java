package com.ad_astranautics.core.mixin.world;

import com.ad_astranautics.core.sable.bridge.ShipyardMenuExtension;
import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractContainerMenu.class)
public abstract class AbstractContainerMenuMixin implements ShipyardMenuExtension {

    @Unique
    private ServerSubLevel ad_astranautics$subLevel;
    @Unique
    private BlockPos ad_astranautics$shipBlockPos;

    @Override
    public void ad_astranautics$setShipContext(ServerSubLevel subLevel, BlockPos pos) {
        this.ad_astranautics$subLevel = subLevel;
        this.ad_astranautics$shipBlockPos = pos;
    }

    @Override
    public ServerSubLevel ad_astranautics$getSubLevel() {
        return this.ad_astranautics$subLevel;
    }

    @Override
    public BlockPos ad_astranautics$getShipBlockPos() {
        return this.ad_astranautics$shipBlockPos;
    }

    // блок меню лежит на плоту в верфи, а игрок в игровом мире, поэтому переводим центр блока через позу корабля
    @Inject(
            method = "stillValid(Lnet/minecraft/world/inventory/ContainerLevelAccess;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/block/Block;)Z",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void ad_astranautics$crossDimensionMenuStillValid(ContainerLevelAccess access, Player player, Block targetBlock, CallbackInfoReturnable<Boolean> cir) {
        if (access == null || player == null || player.getServer() == null) return;

        access.evaluate((level, pos) -> {
            if (ShipyardManager.isShipyardPlot(pos)) {
                ServerSubLevel subLevel = ShipyardManager.getSubLevelForPlot(player.getServer(), pos);
                if (subLevel == null) {
                    subLevel = ShipyardManager.getShipForChunk(pos.getX() >> 4, pos.getZ() >> 4);
                }
                if (subLevel != null && !subLevel.isRemoved() && subLevel.getLevel() == player.level()) {
                    if (!level.getBlockState(pos).is(targetBlock)) {
                        cir.setReturnValue(false);
                        return true;
                    }
                    Vec3 worldPos = subLevel.logicalPose().transformPosition(Vec3.atCenterOf(pos));
                    double reach = player.blockInteractionRange() + 4.0;
                    cir.setReturnValue(player.getEyePosition().distanceToSqr(worldPos) <= reach * reach);
                    return true;
                }
            }
            return false;
        });
    }
}
