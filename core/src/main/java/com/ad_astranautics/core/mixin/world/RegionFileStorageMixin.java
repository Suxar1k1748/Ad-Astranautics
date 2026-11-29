package com.ad_astranautics.core.mixin.world;

import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import com.ad_astranautics.core.world.SpaceRegionCache;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StreamTagVisitor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.RegionFileStorage;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import javax.annotation.Nullable;
import java.nio.file.Path;

@Mixin(RegionFileStorage.class)
public abstract class RegionFileStorageMixin {

    @Shadow
    @Final
    private RegionStorageInfo info;

    @Shadow
    @Final
    private Path folder;

    @Unique
    private boolean ad_astranautics$isNoDiskChunk(ChunkPos chunkPos) {
        if (this.info != null && this.info.dimension() != null) {
            ResourceLocation dim = this.info.dimension().location();
            if ("ad_astranautics".equals(dim.getNamespace())) {
                if ("space".equals(dim.getPath())) {
                    return true;
                }
                if ("shipyard".equals(dim.getPath())) {
                    return !ShipyardManager.isShipyardPlot(chunkPos.x, chunkPos.z);
                }
            }
        }
        return false;
    }

    @Unique
    private boolean ad_astranautics$regionFileExists(int regX, int regZ) {
        return SpaceRegionCache.regionFileExists(this.folder, regX, regZ);
    }

    @Inject(method = "read", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$skipReadingMissingSpaceRegion(ChunkPos chunkPos, CallbackInfoReturnable<CompoundTag> cir) {
        if (ad_astranautics$isNoDiskChunk(chunkPos)
                && !ad_astranautics$regionFileExists(chunkPos.getRegionX(), chunkPos.getRegionZ())) {
            cir.setReturnValue(null);
        }
    }

    @Inject(method = "scanChunk", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$skipScanningMissingSpaceRegion(ChunkPos chunkPos, StreamTagVisitor visitor, CallbackInfo ci) {
        if (ad_astranautics$isNoDiskChunk(chunkPos)
                && !ad_astranautics$regionFileExists(chunkPos.getRegionX(), chunkPos.getRegionZ())) {
            ci.cancel();
        }
    }

    @Inject(method = "write", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$skipEmptySpaceRegionWrite(ChunkPos chunkPos, @Nullable CompoundTag chunkData, CallbackInfo ci) {
        if (!ad_astranautics$isNoDiskChunk(chunkPos) || this.folder == null) {
            return;
        }
        int regX = chunkPos.getRegionX();
        int regZ = chunkPos.getRegionZ();
        if (chunkData == null) {
            if (!ad_astranautics$regionFileExists(regX, regZ)) {
                ci.cancel();
            }
        } else if (this.info != null && "shipyard".equals(this.info.dimension().location().getPath())) {
            // Фантомные чанки за пределами плотов в верфи на диск не пишем
            ci.cancel();
        } else {
            SpaceRegionCache.recordRegionExists(this.folder, regX, regZ);
        }
    }
}
