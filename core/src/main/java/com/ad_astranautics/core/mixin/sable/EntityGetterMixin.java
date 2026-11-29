package com.ad_astranautics.core.mixin.sable;

import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.EntityGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.UUID;
import net.minecraft.world.entity.player.Player;

@Mixin(value = EntityGetter.class, priority = 1500)
public interface EntityGetterMixin {

    // блоки ставятся в верфи а игроки стоят в игровом мире, переводим боксы туда
    // обратно для проверки коллизии
    @Inject(method = "isUnobstructed", at = @At("HEAD"), cancellable = true)
    default void ad_astranautics$checkShipyardCrossDimensionalCollision(@Nullable Entity pEntity, VoxelShape voxelShape,
            CallbackInfoReturnable<Boolean> cir) {
        if (voxelShape.isEmpty()) {
            return;
        }
        if (!(this instanceof Level level)) {
            return;
        }
        if (!ShipyardManager.isShipyardLevel(level)) {
            return;
        }

        AABB bounds = voxelShape.bounds();
        BlockPos centerPos = BlockPos.containing(bounds.getCenter());

        ServerSubLevel subLevel = null;
        if (level instanceof ServerLevel serverLevel) {
            subLevel = ShipyardManager.getSubLevelForPlot(serverLevel.getServer(), centerPos);
            if (subLevel == null) {
                subLevel = ShipyardManager.getShipForChunk(centerPos.getX() >> 4, centerPos.getZ() >> 4);
            }
        }

        if (subLevel == null || subLevel.isRemoved()) {
            return;
        }
        Level gameplayLevel = subLevel.getLevel();
        if (gameplayLevel == null) {
            return;
        }

        BoundingBox3d worldBox = new BoundingBox3d(bounds);
        worldBox.transform(subLevel.logicalPose(), worldBox);
        worldBox.expand(0.5, worldBox);

        AABB queryAABB = worldBox.toMojang();
        List<Entity> candidateEntities = gameplayLevel.getEntities(pEntity, queryAABB);

        for (Entity entity : candidateEntities) {
            if (entity.isRemoved() || !entity.blocksBuilding) {
                continue;
            }
            if (pEntity != null && entity.isPassengerOfSameVehicle(pEntity)) {
                continue;
            }

            BoundingBox3d entityPlotBox = new BoundingBox3d(entity.getBoundingBox());
            entityPlotBox.transformInverse(subLevel.logicalPose(), entityPlotBox);
            entityPlotBox.expand(-0.046875, entityPlotBox);

            AABB plotEntityAABB = entityPlotBox.toMojang();
            if (Shapes.joinIsNotEmpty(voxelShape, Shapes.create(plotEntityAABB), BooleanOp.AND)) {
                cir.setReturnValue(false);
                return;
            }
        }
    }

    @Inject(method = "getPlayerByUUID", at = @At("HEAD"), cancellable = true)
    default void ad_astranautics$delegateShipyardPlayerByUUID(UUID uuid, CallbackInfoReturnable<Player> cir) {
        if (this instanceof Level level && ShipyardManager.isShipyardLevel(level) && level.getServer() != null) {
            Player player = level.getServer().getPlayerList().getPlayer(uuid);
            if (player != null) {
                cir.setReturnValue(player);
            }
        }
    }
}
