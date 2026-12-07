package com.ad_astranautics.core.mixin.world;

import com.ad_astranautics.core.util.SpaceUtil;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.mixinterface.plot.SubLevelContainerHolder;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ChunkResult;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.EmptyLevelChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import javax.annotation.Nullable;
import java.util.concurrent.CompletableFuture;

@Mixin(value = ServerChunkCache.class, priority = 1100)
public abstract class ServerChunkCacheMixin {

    @Shadow
    @Final
    ServerLevel level;

    @Shadow
    @Final
    public ChunkMap chunkMap;

    @Shadow
    @Final
    private long[] lastChunkPos;

    @Shadow
    @Final
    private ChunkAccess[] lastChunk;

    @Shadow
    @Nullable
    abstract ChunkHolder getVisibleChunkIfPresent(long chunkPos);

    @Unique
    private EmptyLevelChunk ad_astranautics$emptySpaceChunk;

    @Unique
    private EmptyLevelChunk ad_astranautics$getOrCreateEmptySpaceChunk() {
        if (this.ad_astranautics$emptySpaceChunk == null) {
            var voidBiome = this.level.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.THE_VOID);
            this.ad_astranautics$emptySpaceChunk = new EmptyLevelChunk(this.level, ChunkPos.ZERO, voidBiome);
        }
        return this.ad_astranautics$emptySpaceChunk;
    }

    @Inject(method = "getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$spaceEmptyChunk(int x, int z, ChunkStatus status, boolean load, CallbackInfoReturnable<ChunkAccess> cir) {
        if (load && SpaceUtil.isSpaceLevel(this.level) && !SpaceUtil.isSablePlotChunk(this.level, x, z)) {
            LevelChunk existing = ((ServerChunkCache) (Object) this).getChunkNow(x, z);
            if (existing == null) {
                ChunkHolder holder = this.getVisibleChunkIfPresent(ChunkPos.asLong(x, z));
                if (holder != null) {
                    existing = holder.getTickingChunk();
                }
            }
            if (existing != null) {
                cir.setReturnValue(existing);
            } else {
                // Возвращаем общий пустой чанк вместо создания ChunkHolder вне плотов в космосе
                cir.setReturnValue(ad_astranautics$getOrCreateEmptySpaceChunk());
            }
        }
    }

    @Inject(method = "getChunkFutureMainThread", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$spaceChunkFutureMainThread(int x, int z, ChunkStatus chunkStatus, boolean load, CallbackInfoReturnable<CompletableFuture<ChunkResult<ChunkAccess>>> cir) {
        if (load && SpaceUtil.isSpaceLevel(this.level) && !SpaceUtil.isSablePlotChunk(this.level, x, z)) {
            cir.setReturnValue(CompletableFuture.completedFuture(ChunkResult.of(ad_astranautics$getOrCreateEmptySpaceChunk())));
        }
    }

    @Inject(method = "isPositionTicking", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$spacePlotIsPositionTicking(long chunkPos, CallbackInfoReturnable<Boolean> cir) {
        int x = ChunkPos.getX(chunkPos);
        int z = ChunkPos.getZ(chunkPos);
        if (SpaceUtil.isSablePlotChunk(this.level, x, z)) {
            SubLevelContainer container = SubLevelContainer.getContainer(this.level);
            if (container != null && container.getChunkHolder(new ChunkPos(x, z)) != null) {
                cir.setReturnValue(true);
            }
        }
    }

    // обходим 4-слотовый кэш ServerChunkCache для плотов, иначе при переиспользовании слотов вернётся старый чанк
    @Inject(
            method = "getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;",
            at = @At("HEAD"),
            cancellable = true,
            order = 1100
    )
    private void ad_astranautics$bypassStalePlotCache(
            int x,
            int z,
            ChunkStatus requiredStatus,
            boolean load,
            CallbackInfoReturnable<ChunkAccess> cir
    ) {
        if (!(this.level instanceof SubLevelContainerHolder holder)) {
            return;
        }
        SubLevelContainer container = holder.sable$getPlotContainer();
        if (container == null || !container.inBounds(x, z)) {
            return;
        }
        LevelChunk plotChunk = container.getChunk(new ChunkPos(x, z));
        if (plotChunk != null) {
            cir.setReturnValue(plotChunk);
            return;
        }
        long key = ChunkPos.asLong(x, z);
        for (int i = 0; i < 4; i++) {
            if (this.lastChunkPos[i] == key) {
                this.lastChunkPos[i] = ChunkPos.INVALID_CHUNK_POS;
                this.lastChunk[i] = null;
            }
        }
    }

    @Inject(method = "storeInCache", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$skipCachingPlotChunks(
            long chunkPos,
            ChunkAccess chunk,
            ChunkStatus status,
            CallbackInfo ci
    ) {
        if (!(this.level instanceof SubLevelContainerHolder holder)) {
            return;
        }
        SubLevelContainer container = holder.sable$getPlotContainer();
        if (container != null && container.inBounds(ChunkPos.getX(chunkPos), ChunkPos.getZ(chunkPos))) {
            ci.cancel();
        }
    }
}
