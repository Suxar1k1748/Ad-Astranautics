package com.ad_astranautics.core.mixin.world;

import com.ad_astranautics.core.sable.plot.PlotGridConstants;
import com.ad_astranautics.core.space.ChunklessEntities;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import net.minecraft.world.level.entity.Visibility;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PersistentEntitySectionManager.class)
public class PersistentEntitySectionManagerMixin<T extends EntityAccess> implements ChunklessEntities.ServerManager {

    @Shadow
    @Final
    EntitySectionStorage<T> sectionStorage;

    @Shadow
    @Final
    private Long2ObjectMap<Visibility> chunkVisibility;

    @Unique
    private boolean ad_astranautics$withoutChunks;

    @Override
    public void ad_astranautics$tickWithoutChunks() {
        this.ad_astranautics$withoutChunks = true;
        this.chunkVisibility.defaultReturnValue(Visibility.TICKING);
    }

    @Inject(method = "updateChunkStatus(Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/world/level/entity/Visibility;)V",
            at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$pruneHiddenSpaceVisibility(ChunkPos pos, Visibility visibility, CallbackInfo ci) {
        if (this.ad_astranautics$withoutChunks && visibility == Visibility.HIDDEN && pos != null) {
            // defaultReturnValue уже TICKING, удаляем HIDDEN-записи вместо накопления в chunkVisibility
            this.chunkVisibility.remove(pos.toLong());
            ci.cancel();
        }
    }

    @ModifyVariable(method = "updateChunkStatus(Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/world/level/entity/Visibility;)V",
            at = @At("HEAD"), argsOnly = true)
    private Visibility ad_astranautics$alwaysTickingInSpace(Visibility visibility, ChunkPos pos) {
        if (this.ad_astranautics$withoutChunks) {
            return Visibility.TICKING;
        }
        if (visibility == Visibility.HIDDEN && pos != null && PlotGridConstants.isPlotGridChunk(pos.x, pos.z)) {
            return Visibility.TICKING;
        }
        return visibility;
    }

    // Разрешаем тикинг на любой высоте Y проверяя только горизонтальную колонку чанка или плот
    @Inject(method = "canPositionTick(Lnet/minecraft/core/BlockPos;)Z", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$safeCanPositionTick(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        Visibility v = this.chunkVisibility.get(ChunkPos.asLong(pos));
        cir.setReturnValue((v != null && v.isTicking()) || PlotGridConstants.isPlotGridBlock(pos.getX(), pos.getZ()));
    }

    @Inject(method = "canPositionTick(Lnet/minecraft/world/level/ChunkPos;)Z", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$safeCanChunkTick(ChunkPos chunkPos, CallbackInfoReturnable<Boolean> cir) {
        if (chunkPos == null) {
            cir.setReturnValue(false);
            return;
        }
        Visibility v = this.chunkVisibility.get(chunkPos.toLong());
        cir.setReturnValue((v != null && v.isTicking()) || PlotGridConstants.isPlotGridChunk(chunkPos.x, chunkPos.z));
    }

    @Inject(method = "areEntitiesLoaded(J)Z", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$areEntitiesLoadedWithoutChunks(long chunkPos, CallbackInfoReturnable<Boolean> cir) {
        if (this.ad_astranautics$withoutChunks) {
            cir.setReturnValue(true);
        }
    }
}
