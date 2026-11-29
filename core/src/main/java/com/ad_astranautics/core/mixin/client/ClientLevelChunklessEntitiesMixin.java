package com.ad_astranautics.core.mixin.client;

import com.ad_astranautics.core.space.ChunklessEntities;
import com.ad_astranautics.core.util.SpaceUtil;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.TransientEntitySectionManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientLevel.class)
public abstract class ClientLevelChunklessEntitiesMixin {

    @Shadow @Final private TransientEntitySectionManager<Entity> entityStorage;

    // в космосе чанки вокруг не грузятся, без этого сущности перестанут тикать
    @Inject(method = "<init>", at = @At("TAIL"))
    private void ad_astranautics$entitiesWithoutChunks(CallbackInfo ci) {
        if (SpaceUtil.isSpaceLevel((ClientLevel) (Object) this)) {
            ((ChunklessEntities.ClientManager) this.entityStorage).ad_astranautics$tickWithoutChunks();
        }
    }
}
