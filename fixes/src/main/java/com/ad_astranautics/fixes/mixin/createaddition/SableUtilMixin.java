package com.ad_astranautics.fixes.mixin.createaddition;

import com.ad_astranautics.fixes.createaddition.CreateAdditionCompatHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

@Pseudo
@Mixin(targets = "com.mrh0.createaddition.compat.sable.SableUtil", remap = false)
public abstract class SableUtilMixin {

    @Inject(method = "isInSubLevel", at = @At("HEAD"), cancellable = true)
    private static void ad_astranautics$isPlotInShipyardSubLevel(
            Level level,
            BlockPos pos,
            CallbackInfoReturnable<Boolean> cir
    ) {
        Boolean inSubLevel = CreateAdditionCompatHelper.isPlotInShipyardSubLevel(level, pos);
        if (inSubLevel != null) {
            cir.setReturnValue(inSubLevel);
        }
    }

    @Inject(method = "lookupWireNode", at = @At("HEAD"), cancellable = true)
    private static void ad_astranautics$lookupCrossDimWireNode(
            Level level,
            BlockPos pos,
            CallbackInfoReturnable<Object> cir
    ) {
        Object node = CreateAdditionCompatHelper.lookupCrossDimWireNode(level, pos);
        if (node != null) {
            cir.setReturnValue(node);
        }
    }

    @SuppressWarnings("rawtypes")
    @Inject(method = "getLoadedWireNode", at = @At("HEAD"), cancellable = true)
    private static void ad_astranautics$getLoadedCrossDimWireNode(
            Level level,
            BlockPos pos,
            Map cachedNodes,
            CallbackInfoReturnable<Object> cir
    ) {
        Object node = CreateAdditionCompatHelper.getLoadedCrossDimWireNode(level, pos, cachedNodes);
        if (node != null) {
            cir.setReturnValue(node);
        }
    }

    @Inject(method = "localNodeDistSq", at = @At("HEAD"), cancellable = true)
    private static void ad_astranautics$resolveDistLevel(
            Level level,
            BlockPos posA,
            Vec3 offA,
            BlockPos posB,
            Vec3 offB,
            CallbackInfoReturnable<Double> cir
    ) {
        Level effective = CreateAdditionCompatHelper.resolveParentLevel(level, posA, posB);
        if (effective != level) {
            cir.setReturnValue(CreateAdditionCompatHelper.invokeLocalNodeDistSq(effective, posA, offA, posB, offB));
        }
    }

    @Inject(method = "localDown", at = @At("HEAD"), cancellable = true)
    private static void ad_astranautics$resolveDownLevel(
            Level level,
            BlockPos pos,
            float partialTick,
            CallbackInfoReturnable<Vec3> cir
    ) {
        Level effective = CreateAdditionCompatHelper.resolveParentLevel(level, pos, null);
        if (effective != level) {
            cir.setReturnValue(CreateAdditionCompatHelper.invokeLocalDown(effective, pos, partialTick));
        }
    }

    @Inject(method = "transformRelativeTo", at = @At("HEAD"), cancellable = true)
    private static void ad_astranautics$resolveTransformLevel(
            Level level,
            BlockPos pos,
            Vec3 vec,
            float partialTick,
            CallbackInfoReturnable<Vec3> cir
    ) {
        Level effective = CreateAdditionCompatHelper.resolveParentLevel(level, pos, null);
        if (effective != level) {
            cir.setReturnValue(CreateAdditionCompatHelper.invokeTransformRelativeTo(effective, pos, vec, partialTick));
        }
    }

    @Inject(method = "nodeWireOffsetRelativeTo", at = @At("HEAD"), cancellable = true)
    private static void ad_astranautics$resolveOffsetLevel(
            Level level,
            BlockPos originPos,
            BlockPos targetPos,
            Vec3 offset,
            float partialTick,
            CallbackInfoReturnable<Vec3> cir
    ) {
        Level effective = CreateAdditionCompatHelper.resolveParentLevel(level, originPos, targetPos);
        if (effective != level) {
            cir.setReturnValue(CreateAdditionCompatHelper.invokeNodeWireOffsetRelativeTo(
                    effective, originPos, targetPos, offset, partialTick
            ));
        }
    }
}
