package com.ad_astranautics.core.mixin.client;

import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.ad_astranautics.core.util.SpaceUtil;

@Mixin(ClientChunkCache.class)
public abstract class ClientChunkCacheMixin {

    @Shadow @Final private LevelChunk emptyChunk;
    @Shadow @Final ClientLevel level;

    // в космосе сервер не держит сетку пустых чанков, отдаем emptyChunk вместо null чтобы клиент не падал
    @Inject(method = "getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/LevelChunk;", at = @At("RETURN"), cancellable = true)
    private void ad_astranautics$fakeSpaceChunks(int x, int z, ChunkStatus status, boolean load, CallbackInfoReturnable<LevelChunk> cir) {
        if (cir.getReturnValue() == null && SpaceUtil.isSpaceLevel(this.level)) {
            cir.setReturnValue(this.emptyChunk);
        }
    }
}
