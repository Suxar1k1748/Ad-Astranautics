package com.ad_astranautics.core.mixin.world;

import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import com.ad_astranautics.core.util.SpaceUtil;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.mixinterface.plot.SubLevelContainerHolder;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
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
import net.minecraft.world.level.chunk.LightChunk;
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
import java.util.function.Consumer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.LightLayer;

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

    @Unique
    @Nullable
    private ServerLevel ad_astranautics$resolveStoredShipyard(int x, int z) {
        if (!ShipyardManager.isStoredInShipyard(this.level, x, z) || this.level.getServer() == null) {
            return null;
        }
        ServerLevel shipyard = ShipyardManager.getShipyardLevel(this.level.getServer());
        return shipyard != null && shipyard != this.level ? shipyard : null;
    }

    @Inject(method = "hasChunk", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$spaceHasChunk(int x, int z, CallbackInfoReturnable<Boolean> cir) {
        ServerLevel shipyard = ad_astranautics$resolveStoredShipyard(x, z);
        if (shipyard != null) {
            cir.setReturnValue(shipyard.getChunkSource().hasChunk(x, z));
        }
    }

    @Inject(method = "getChunkNow", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$spaceEmptyChunkNow(int x, int z, CallbackInfoReturnable<LevelChunk> cir) {
        ServerLevel shipyard = ad_astranautics$resolveStoredShipyard(x, z);
        if (shipyard != null) {
            LevelChunk sc = shipyard.getChunkSource().getChunkNow(x, z);
            if (sc != null) {
                cir.setReturnValue(sc);
            }
        }
    }

    @Inject(method = "getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$spaceEmptyChunk(int x, int z, ChunkStatus status, boolean load, CallbackInfoReturnable<ChunkAccess> cir) {
        ServerLevel shipyard = ad_astranautics$resolveStoredShipyard(x, z);
        if (shipyard != null) {
            ChunkAccess sc = shipyard.getChunkSource().getChunk(x, z, status, load);
            if (sc != null) {
                cir.setReturnValue(sc);
            }
        } else if (load && SpaceUtil.isSpaceLevel(this.level)
                && !ShipyardManager.isShipyardLevel(this.level) && !SpaceUtil.isSablePlotChunk(this.level, x, z)) {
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
                // Возвращаем общий пустой чанк вместо создания ChunkHolder
                cir.setReturnValue(ad_astranautics$getOrCreateEmptySpaceChunk());
            }
        } else if (load && ShipyardManager.isShipyardLevel(this.level) && !ShipyardManager.isShipyardPlot(x, z)) {
            LevelChunk existing = ((ServerChunkCache) (Object) this).getChunkNow(x, z);
            if (existing != null) {
                cir.setReturnValue(existing);
            } else {
                // Не плодим фантомные чанки в верфи при дальних рейкастах вне плотов
                cir.setReturnValue(ad_astranautics$getOrCreateEmptySpaceChunk());
            }
        }
    }

    @Inject(method = "getChunkFutureMainThread", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$spaceChunkFutureMainThread(int x, int z, ChunkStatus chunkStatus, boolean load, CallbackInfoReturnable<CompletableFuture<ChunkResult<ChunkAccess>>> cir) {
        ServerLevel shipyard = ad_astranautics$resolveStoredShipyard(x, z);
        if (shipyard != null) {
            ChunkAccess sc = shipyard.getChunkSource().getChunk(x, z, chunkStatus, load);
            if (sc != null) {
                cir.setReturnValue(CompletableFuture.completedFuture(ChunkResult.of(sc)));
            }
        } else if (load && ((SpaceUtil.isSpaceLevel(this.level) && !ShipyardManager.isShipyardLevel(this.level) && !SpaceUtil.isSablePlotChunk(this.level, x, z))
                || (ShipyardManager.isShipyardLevel(this.level) && !ShipyardManager.isShipyardPlot(x, z)))) {
            cir.setReturnValue(CompletableFuture.completedFuture(ChunkResult.of(ad_astranautics$getOrCreateEmptySpaceChunk())));
        }
    }

    @Inject(method = "getChunkForLighting", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$spaceChunkForLighting(int x, int z, CallbackInfoReturnable<LightChunk> cir) {
        ServerLevel shipyard = ad_astranautics$resolveStoredShipyard(x, z);
        if (shipyard != null) {
            LightChunk lc = shipyard.getChunkSource().getChunkForLighting(x, z);
            if (lc != null) {
                cir.setReturnValue(lc);
            }
        }
    }

    @Inject(method = "isPositionTicking", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$spaceIsPositionTicking(long chunkPos, CallbackInfoReturnable<Boolean> cir) {
        int x = ChunkPos.getX(chunkPos);
        int z = ChunkPos.getZ(chunkPos);
        if (ShipyardManager.isShipyardPlotChunkActive(this.level, x, z)) {
            cir.setReturnValue(true);
            return;
        }
        ServerLevel shipyard = ad_astranautics$resolveStoredShipyard(x, z);
        if (shipyard != null) {
            cir.setReturnValue(shipyard.getChunkSource().isPositionTicking(chunkPos));
        }
    }

    @Inject(method = "getFullChunk", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$spaceGetFullChunk(long pos, Consumer<LevelChunk> consumer, CallbackInfo ci) {
        int x = ChunkPos.getX(pos);
        int z = ChunkPos.getZ(pos);
        ServerLevel shipyard = ad_astranautics$resolveStoredShipyard(x, z);
        if (shipyard != null) {
            LevelChunk sc = shipyard.getChunkSource().getChunkNow(x, z);
            if (sc != null) {
                consumer.accept(sc);
                ci.cancel();
            }
        }
    }

    @Inject(method = "getVisibleChunkIfPresent", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$spaceGetVisibleChunkIfPresent(long chunkPos, CallbackInfoReturnable<ChunkHolder> cir) {
        int x = ChunkPos.getX(chunkPos);
        int z = ChunkPos.getZ(chunkPos);
        ServerLevel shipyard = ad_astranautics$resolveStoredShipyard(x, z);
        if (shipyard != null) {
            ServerSubLevelContainer sc = ShipyardManager.getShipyardContainer(this.level.getServer());
            if (sc != null) {
                PlotChunkHolder holder = sc.getChunkHolder(new ChunkPos(x, z));
                if (holder != null) {
                    cir.setReturnValue(holder);
                    return;
                }
            }
            ChunkHolder ch = shipyard.getChunkSource().chunkMap.getVisibleChunkIfPresent(chunkPos);
            if (ch != null) {
                cir.setReturnValue(ch);
            }
        }
    }

    // Движок света корабля висит на верфи поэтому пересылаем обновления секций в игровой мир для рассылки пакетов клиентам
    @Inject(method = "onLightUpdate", at = @At("HEAD"))
    private void ad_astranautics$forwardShipyardLightUpdateToGameplay(
            LightLayer type,
            SectionPos pos,
            CallbackInfo ci
    ) {
        if (pos == null || !ShipyardManager.isShipyardLevel(this.level)) {
            return;
        }
        ServerSubLevel ship = ShipyardManager.getShipForChunk(pos.x(), pos.z());
        if (ship != null && !ship.isRemoved()
                && ship.getLevel() instanceof ServerLevel activeLevel && activeLevel != this.level) {
            activeLevel.getChunkSource().onLightUpdate(type, pos);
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
