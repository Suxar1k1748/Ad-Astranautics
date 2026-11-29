package com.ad_astranautics.fixes.mixin.adastra;

import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import com.ad_astranautics.core.util.SpaceUtil;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import earth.terrarium.adastra.common.utils.floodfill.FloodFill3D;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import com.ad_astranautics.core.sable.shipyard.ShipyardConstants;
import com.ad_astranautics.fixes.adastra.FloodFillPlotCache;

@Mixin(value = FloodFill3D.class, remap = false)
public abstract class FloodFill3DMixin {

    @Unique
    private static BlockState resolveWorldBlockIfAir(Level level, BlockPos pos, BlockState state) {
        if (!state.isAir()) {
            return state;
        }

        int x = pos.getX();
        int z = pos.getZ();
        if (!ShipyardConstants.isPlotGridBlock(x, z)) {
            return state;
        }

        MinecraftServer server = level.getServer();
        if (server == null) {
            return state;
        }

        FloodFillPlotCache cache = FloodFillPlotCache.CACHE.get();
        long chunkKey = ChunkPos.asLong(x >> 4, z >> 4);
        ServerSubLevel ssl;
        ServerSubLevel prevSub = cache.cachedSubLevelRef.get();
        Level prevGameplay = cache.cachedGameplayLevelRef.get();

        boolean cacheValid = cache.cachedServerRef.get() == server
                && cache.lastChunkKey == chunkKey
                && (prevSub == null
                    || (!prevSub.isRemoved() && prevSub.getLevel() == prevGameplay));

        if (cacheValid) {
            if (cache.isSpaceOrShipyard || prevSub == null) {
                return state;
            }
            ssl = prevSub;
        } else {
            cache.cachedServerRef = new java.lang.ref.WeakReference<>(server);
            cache.lastChunkKey = chunkKey;
            ssl = ShipyardManager.getSubLevelForPlot(server, pos);
            if (ssl == null && Sable.HELPER.getContaining(level, pos) instanceof ServerSubLevel s) {
                ssl = s;
            }
            cache.cachedSubLevelRef = new java.lang.ref.WeakReference<>(ssl);
            if (ssl == null || ssl.isRemoved()) {
                cache.cachedSubLevelRef = new java.lang.ref.WeakReference<>(null);
                cache.cachedGameplayLevelRef = new java.lang.ref.WeakReference<>(null);
                cache.isSpaceOrShipyard = true;
                return state;
            }
            Level gameplayLevel = ssl.getLevel();
            cache.cachedGameplayLevelRef = new java.lang.ref.WeakReference<>(gameplayLevel);
            if (gameplayLevel == null || ShipyardManager.isShipyardLevel(gameplayLevel) || SpaceUtil.isSpaceLevel(gameplayLevel)) {
                cache.isSpaceOrShipyard = true;
                return state;
            }
            cache.isSpaceOrShipyard = false;
        }

        Level gameplayLevel = ssl.getLevel();
        if (gameplayLevel == null) {
            return state;
        }

        Pose3dc pose = ssl.logicalPose();
        cache.tempPos.set(x + 0.5, pos.getY() + 0.5, z + 0.5);
        pose.transformPosition(cache.tempPos, cache.tempPos);

        int wx = (int) Math.floor(cache.tempPos.x);
        int wy = (int) Math.floor(cache.tempPos.y);
        int wz = (int) Math.floor(cache.tempPos.z);

        cache.tempBlockPos.set(wx, wy, wz);
        if (gameplayLevel.hasChunkAt(cache.tempBlockPos)) {
            BlockState worldState = gameplayLevel.getBlockState(cache.tempBlockPos);
            if (!worldState.isAir()) {
                return worldState;
            }
        }

        return state;
    }

    @Redirect(
        method = "run",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"),
        remap = false
    )
    private static BlockState sable$checkWorldBlocksIfPlotAir(Level level, BlockPos pos) {
        return resolveWorldBlockIfAir(level, pos, level.getBlockState(pos));
    }

    @Redirect(
        method = "lambda$static$0",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"),
        remap = false,
        require = 1
    )
    private static BlockState sable$checkWorldBlocksInSeal(Level level, BlockPos pos) {
        return resolveWorldBlockIfAir(level, pos, level.getBlockState(pos));
    }
}
