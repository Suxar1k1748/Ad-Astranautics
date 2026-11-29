package com.ad_astranautics.core.mixin.client;

import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import com.ad_astranautics.core.util.SpaceUtil;

@Mixin(DebugScreenOverlay.class)
public abstract class DebugScreenOverlayMixin {

    @Inject(method = "getGameInformation", at = @At("RETURN"))
    private void ad_astranautics$addSpaceInfo(CallbackInfoReturnable<List<String>> cir) {
        List<String> list = cir.getReturnValue();
        if (list == null || list.isEmpty()) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && SpaceUtil.isSpaceLevel(mc.level)) {
            list.remove("Waiting for chunk...");
        }
    }

    @Inject(method = "getSystemInformation", at = @At("RETURN"))
    private void ad_astranautics$addShipyardStorageInfo(CallbackInfoReturnable<List<String>> cir) {
        List<String> list = cir.getReturnValue();
        if (list == null || list.isEmpty()) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.hitResult == null || mc.hitResult.getType() != HitResult.Type.BLOCK) {
            return;
        }

        if (!(mc.hitResult instanceof BlockHitResult bhr)) {
            return;
        }

        BlockPos targetPos = bhr.getBlockPos();

        SubLevel subLevel = Sable.HELPER.getContaining(mc.level, targetPos);
        if (subLevel == null) {
            return;
        }

        boolean isReallyInShipyard = false;
        if (ShipyardManager.isShipyardPlotOrCoordinates(targetPos) || (subLevel.getPlot() != null && subLevel.getPlot().contains(new ChunkPos(targetPos)))) {
            BlockState clientState = mc.level.getBlockState(targetPos);
            if (!clientState.isAir()) {
                isReallyInShipyard = true;
            }
        }

        if (!isReallyInShipyard) {
            return;
        }

        for (int i = 0; i < list.size(); i++) {
            String line = list.get(i);
            if (line.contains("Targeted Block:")) {
                list.add(i + 1, "Sub-Level Storage: ad_astranautics:shipyard");
                break;
            }
        }
    }
}
