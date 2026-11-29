package com.ad_astranautics.fixes.mixin.createaddition;

import com.ad_astranautics.fixes.createaddition.CreateAdditionCompatHelper;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.mrh0.createaddition.energy.network.WireGraph", remap = false)
public abstract class WireGraphMixin {

    @Shadow
    @Final
    private ServerLevel level;

    @Shadow
    @Final
    private Long2ObjectOpenHashMap<Object> loadedNodes;

    @Inject(method = "findLoadedNode", at = @At("HEAD"), cancellable = true)
    private static void ad_astranautics$findCrossDimensionLoadedNode(
            ServerLevel level,
            BlockPos pos,
            CallbackInfoReturnable<Object> cir
    ) {
        Object node = CreateAdditionCompatHelper.findCrossDimensionLoadedNode(level, pos);
        if (node != null) {
            cir.setReturnValue(node);
        }
    }

    @Inject(method = "nodeLoaded", at = @At("HEAD"), cancellable = true)
    private static void ad_astranautics$routeNodeLoaded(
            Level level,
            @Coerce Object node,
            CallbackInfo ci
    ) {
        if (CreateAdditionCompatHelper.forwardNodeLoaded(level, node)) {
            ci.cancel();
        }
    }

    @Inject(method = "nodeChanged", at = @At("HEAD"), cancellable = true)
    private static void ad_astranautics$routeNodeChanged(
            Level level,
            @Coerce Object node,
            CallbackInfo ci
    ) {
        if (CreateAdditionCompatHelper.forwardNodeChanged(level, node)) {
            ci.cancel();
        }
    }

    @Inject(method = "nodeRemoved", at = @At("HEAD"), cancellable = true)
    private static void ad_astranautics$routeNodeRemoved(
            Level level,
            @Coerce Object node,
            CallbackInfo ci
    ) {
        if (CreateAdditionCompatHelper.forwardNodeRemoved(level, node)) {
            ci.cancel();
        }
    }

    @Inject(method = "nodeUnloaded", at = @At("HEAD"))
    private static void ad_astranautics$routeNodeUnloaded(
            Level level,
            @Coerce Object node,
            CallbackInfo ci
    ) {
        CreateAdditionCompatHelper.forwardNodeUnloaded(level, node);
    }

    @Inject(method = "chunkLoaded", at = @At("HEAD"), cancellable = true)
    private static void ad_astranautics$routeChunkLoaded(
            ServerLevel level,
            LevelChunk chunk,
            CallbackInfo ci
    ) {
        if (CreateAdditionCompatHelper.forwardChunkLoaded(level, chunk)) {
            ci.cancel();
        }
    }

    @Inject(method = "getNetwork", at = @At("HEAD"), cancellable = true)
    private static void ad_astranautics$routeGetNetwork(
            Level level,
            @Coerce Object node,
            int port,
            CallbackInfoReturnable<Object> cir
    ) {
        boolean[] handled = new boolean[1];
        Object net = CreateAdditionCompatHelper.resolveCrossDimNetwork(level, node, port, handled);
        if (handled[0]) {
            cir.setReturnValue(net);
        }
    }

    @Inject(method = "getBridgeThroughput", at = @At("HEAD"), cancellable = true)
    private static void ad_astranautics$routeBridgeThroughput(
            Level level,
            BlockPos pos,
            CallbackInfoReturnable<Integer> cir
    ) {
        Integer value = CreateAdditionCompatHelper.resolveBridgeStat(level, pos, false);
        if (value != null) {
            cir.setReturnValue(value);
        }
    }

    @Inject(method = "getBridgeDemand", at = @At("HEAD"), cancellable = true)
    private static void ad_astranautics$routeBridgeDemand(
            Level level,
            BlockPos pos,
            CallbackInfoReturnable<Integer> cir
    ) {
        Integer value = CreateAdditionCompatHelper.resolveBridgeStat(level, pos, true);
        if (value != null) {
            cir.setReturnValue(value);
        }
    }

    @Inject(method = "isLoaded", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$checkPlotNodeLoaded(long posLong, CallbackInfoReturnable<Boolean> cir) {
        Boolean loaded = CreateAdditionCompatHelper.isPlotNodeLoadedInShipyard(this.level, posLong, this.loadedNodes);
        if (loaded != null) {
            cir.setReturnValue(loaded);
        }
    }

    @Inject(method = "loadedNode", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$findPlotLoadedNode(long posLong, CallbackInfoReturnable<Object> cir) {
        Object node = CreateAdditionCompatHelper.findPlotLoadedNodeInShipyard(this.level, posLong, this.loadedNodes);
        if (node != null) {
            cir.setReturnValue(node);
        }
    }
}
