package com.ad_astranautics.core.mixin.world;

import com.ad_astranautics.core.space.ChunklessEntities;
import com.ad_astranautics.core.util.SpaceUtil;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerLevel.class)
public abstract class ServerLevelChunklessEntitiesMixin {

    @Shadow @Final private PersistentEntitySectionManager<Entity> entityManager;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void ad_astranautics$entitiesWithoutChunks(CallbackInfo ci) {
        ServerLevel self = (ServerLevel) (Object) this;
        if (SpaceUtil.isSpaceLevel(self)) {
            ((ChunklessEntities.ServerManager) this.entityManager).ad_astranautics$tickWithoutChunks();
        }
    }

    @Inject(method = "shouldTickBlocksAt(J)Z", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$spacePlotShouldTickBlocksAt(long chunkPos, CallbackInfoReturnable<Boolean> cir) {
        ServerLevel self = (ServerLevel) (Object) this;
        int x = ChunkPos.getX(chunkPos);
        int z = ChunkPos.getZ(chunkPos);
        if (SpaceUtil.isSablePlotChunk(self, x, z)) {
            SubLevelContainer container = SubLevelContainer.getContainer(self);
            if (container != null && container.getChunkHolder(new ChunkPos(x, z)) != null) {
                cir.setReturnValue(true);
            }
        }
    }
}
