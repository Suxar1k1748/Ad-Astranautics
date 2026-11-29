package com.ad_astranautics.core.mixin.world;

import com.ad_astranautics.core.sable.shipyard.ShipyardContext;
import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import com.ad_astranautics.core.space.ChunklessEntities;
import com.ad_astranautics.core.util.SpaceUtil;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockEventData;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import net.minecraft.world.level.material.Fluid;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.UUID;

@Mixin(ServerLevel.class)
public abstract class ServerLevelChunklessEntitiesMixin {

    @Shadow @Final private PersistentEntitySectionManager<Entity> entityManager;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void ad_astranautics$entitiesWithoutChunks(CallbackInfo ci) {
        ServerLevel self = (ServerLevel) (Object) this;
        if (SpaceUtil.isSpaceLevel(self) || ShipyardManager.isShipyardLevel(self)) {
            ((ChunklessEntities.ServerManager) this.entityManager).ad_astranautics$tickWithoutChunks();
        }
    }

    @Inject(method = "shouldTickBlocksAt(J)Z", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$shipyardShouldTickBlocksAt(long chunkPos, CallbackInfoReturnable<Boolean> cir) {
        ServerLevel self = (ServerLevel) (Object) this;
        int x = ChunkPos.getX(chunkPos);
        int z = ChunkPos.getZ(chunkPos);
        if (ShipyardManager.isShipyardPlotChunkActive(self, x, z)) {
            cir.setReturnValue(true);
            return;
        }
        if (ShipyardManager.isStoredInShipyard(self, x, z) && self.getServer() != null) {
            ServerLevel shipyard = ShipyardManager.getShipyardLevel(self.getServer());
            if (shipyard != null && shipyard != self) {
                cir.setReturnValue(shipyard.shouldTickBlocksAt(chunkPos));
            }
        }
    }

    @WrapMethod(method = "tickBlock")
    private void ad_astranautics$wrapTickBlock(BlockPos pos, Block block, Operation<Void> original) {
        ServerLevel self = (ServerLevel) (Object) this;
        if (!ShipyardManager.isShipyardLevel(self)) {
            original.call(pos, block);
            return;
        }
        ServerSubLevel ship = ShipyardManager.resolveSubLevel(self, pos);
        ShipyardContext.withShipTick(ship, true, () -> original.call(pos, block));
    }

    @WrapMethod(method = "tickFluid")
    private void ad_astranautics$wrapTickFluid(BlockPos pos, Fluid fluid, Operation<Void> original) {
        ServerLevel self = (ServerLevel) (Object) this;
        if (!ShipyardManager.isShipyardLevel(self)) {
            original.call(pos, fluid);
            return;
        }
        ServerSubLevel ship = ShipyardManager.resolveSubLevel(self, pos);
        ShipyardContext.withShipTick(ship, true, () -> original.call(pos, fluid));
    }

    @WrapMethod(method = "tickChunk")
    private void ad_astranautics$wrapTickChunk(LevelChunk chunk, int randomTickSpeed, Operation<Void> original) {
        ServerLevel self = (ServerLevel) (Object) this;
        if (!ShipyardManager.isShipyardLevel(self)) {
            original.call(chunk, randomTickSpeed);
            return;
        }
        ServerSubLevel ship = ShipyardManager.getShipForChunk(chunk.getPos().x, chunk.getPos().z);
        if (ship == null || ship.isRemoved()) {
            ship = ShipyardManager.resolveSubLevel(self, chunk.getPos().getWorldPosition());
        }
        // отключаем глобальную погоду в tickChunk, чтобы верфь не спавнила молнии внутри плота
        ShipyardContext.withShipTick(ship, false, () -> original.call(chunk, randomTickSpeed));
    }

    @WrapMethod(method = "doBlockEvent")
    private boolean ad_astranautics$wrapDoBlockEvent(BlockEventData event, Operation<Boolean> original) {
        ServerLevel self = (ServerLevel) (Object) this;
        if (!ShipyardManager.isShipyardLevel(self) || event == null) {
            return original.call(event);
        }
        ServerSubLevel ship = ShipyardManager.resolveSubLevel(self, event.pos());
        return ShipyardContext.withShipTick(ship, true, () -> original.call(event));
    }

    @Inject(method = "getEntity(Ljava/util/UUID;)Lnet/minecraft/world/entity/Entity;", at = @At("RETURN"), cancellable = true)
    private void ad_astranautics$fallbackGetEntityByUuid(UUID uuid, CallbackInfoReturnable<Entity> cir) {
        if (cir.getReturnValue() != null || uuid == null) {
            return;
        }
        ServerLevel self = (ServerLevel) (Object) this;
        ServerLevel gameplayLevel = ShipyardContext.resolveGameplayLevel(self, null);
        if (gameplayLevel != null && ShipyardContext.enterDelegation()) {
            try {
                cir.setReturnValue(gameplayLevel.getEntity(uuid));
            } finally {
                ShipyardContext.exitDelegation();
            }
        }
    }

    @Inject(method = "getEntity(I)Lnet/minecraft/world/entity/Entity;", at = @At("RETURN"), cancellable = true)
    private void ad_astranautics$fallbackGetEntityById(int id, CallbackInfoReturnable<Entity> cir) {
        if (cir.getReturnValue() != null) {
            return;
        }
        ServerLevel self = (ServerLevel) (Object) this;
        ServerLevel gameplayLevel = ShipyardContext.resolveGameplayLevel(self, null);
        if (gameplayLevel != null && ShipyardContext.enterDelegation()) {
            try {
                cir.setReturnValue(gameplayLevel.getEntity(id));
            } finally {
                ShipyardContext.exitDelegation();
            }
        }
    }
}
