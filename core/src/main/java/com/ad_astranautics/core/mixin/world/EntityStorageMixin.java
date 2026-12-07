package com.ad_astranautics.core.mixin.world;

import com.ad_astranautics.core.util.SpaceUtil;
import com.ad_astranautics.core.world.SpaceRegionCache;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.EntityStorage;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.entity.ChunkEntities;
import net.minecraft.world.level.storage.LevelResource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.file.Path;

@Mixin(EntityStorage.class)
public abstract class EntityStorageMixin {

    @Shadow
    @Final
    private ServerLevel level;

    @Shadow
    @Final
    private LongSet emptyChunks;

    @Unique
    private Path ad_astranautics$entitiesFolder;

    @Unique
    private Path ad_astranautics$getEntitiesFolder() {
        if (this.ad_astranautics$entitiesFolder == null && this.level != null && this.level.getServer() != null) {
            Path root = this.level.getServer().getWorldPath(LevelResource.ROOT);
            this.ad_astranautics$entitiesFolder = DimensionType.getStorageFolder(this.level.dimension(), root).resolve("entities");
        }
        return this.ad_astranautics$entitiesFolder;
    }

    @Inject(method = "storeEntities", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$skipEmptyEntityStoreInSpace(ChunkEntities<Entity> entities, CallbackInfo ci) {
        if (SpaceUtil.isSpaceLevel(this.level)) {
            Path folder = ad_astranautics$getEntitiesFolder();
            ChunkPos pos = entities.getPos();
            if (entities.isEmpty()) {
                if (folder != null && !SpaceRegionCache.regionFileExists(folder, pos.getRegionX(), pos.getRegionZ())) {
                    // Не копим миллионы координат пустого космоса в emptyChunks, пока .mca не существует
                    ci.cancel();
                }
            } else if (folder != null) {
                // Фиксируем регион сразу на серверном потоке до асинхронной записи IOWorker чтобы потом не пропустить очистку пустого чанка
                SpaceRegionCache.recordRegionExists(folder, pos.getRegionX(), pos.getRegionZ());
            }
        }
    }
}
