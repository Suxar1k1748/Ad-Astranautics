package com.ad_astranautics.core.mixin.world;

import com.ad_astranautics.core.mixin.core.EntityAccessor;
import com.ad_astranautics.core.sable.shipyard.PlotLightingHelper;
import com.ad_astranautics.core.sable.shipyard.ShipyardContext;
import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.ad_astranautics.core.util.SpaceUtil;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.index.SableTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import org.joml.Vector3d;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mixin(value = ServerLevel.class, priority = 900)
public abstract class ServerLevelEntitySpawnMixin {

    @Inject(method = "addFreshEntity", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$redirectShipyardDropSpawn(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (entity instanceof Player) {
            return;
        }

        ServerLevel self = (ServerLevel) (Object) this;
        if (ShipyardManager.isShipyardLevel(self)) {
            ServerSubLevel subLevel = ad_astranautics$resolveShipyardEntityOwner(self, entity);

            ad_astranautics$log("shipyard", entity, subLevel);
            if (subLevel != null && !subLevel.isRemoved() && subLevel.getLevel() instanceof ServerLevel gameplayLevel && gameplayLevel != self) {
                // Рамки картины и клей должны жить в игровом мире на плотовых координатах чтобы Sable рендерил их на корабле
                if (ad_astranautics$isRetainedPlotEntity(entity)) {
                    PlotLightingHelper.ensureChunkEntityTicking(gameplayLevel, entity.chunkPosition());
                    ((EntityAccessor) entity).ad_astranautics$setLevel(gameplayLevel);
                    entity.setOldPosAndRot();
                    cir.setReturnValue(gameplayLevel.addFreshEntity(entity));
                    return;
                }
                ad_astranautics$transformEntityToWorld(entity, subLevel, gameplayLevel);
                if (!(entity instanceof ItemEntity || entity instanceof ExperienceOrb) && ad_astranautics$LOGGER.isDebugEnabled()) {
                    ad_astranautics$LOGGER.debug("[SpawnDiag]   -> moved to {} at {}", gameplayLevel.dimension().location(), entity.position());
                }
                cir.setReturnValue(gameplayLevel.addFreshEntity(entity));
            }
        } else if (ShipyardManager.isShipyardPlot(entity.blockPosition())) {
            if (ad_astranautics$isRetainedPlotEntity(entity)) {
                PlotLightingHelper.ensureChunkEntityTicking(self, entity.chunkPosition());
                return;
            }
            ServerSubLevel subLevel = ShipyardManager.resolveSubLevel(self.getServer(), entity.blockPosition());
            ad_astranautics$log(self.dimension().location().toString(), entity, subLevel);
            if (subLevel != null && !subLevel.isRemoved() && subLevel.getLevel() == self) {
                ad_astranautics$transformEntityToWorld(entity, subLevel, self);
                if (ad_astranautics$LOGGER.isDebugEnabled()) {
                    ad_astranautics$LOGGER.debug("[SpawnDiag]   -> moved to world {}", entity.position());
                }
            }
        }
    }

    @Unique
    private static boolean ad_astranautics$isRetainedPlotEntity(Entity entity) {
        return entity instanceof BlockAttachedEntity
                || entity instanceof HangingEntity
                || entity.getClass().getName().contains("GlueEntity")
                || entity.getType().is(SableTags.RETAIN_IN_SUB_LEVEL);
    }

    @Unique
    private static ServerSubLevel ad_astranautics$resolveShipyardEntityOwner(ServerLevel shipyard, Entity entity) {
        BlockPos pos = entity.blockPosition();
        ServerSubLevel subLevel = ShipyardManager.resolveSubLevel(shipyard.getServer(), pos);
        if (subLevel != null) {
            return subLevel;
        }
        BlockPos prevPos = BlockPos.containing(entity.xo, entity.yo, entity.zo);
        if (!prevPos.equals(pos)) {
            subLevel = ShipyardManager.resolveSubLevel(shipyard.getServer(), prevPos);
            if (subLevel != null) {
                return subLevel;
            }
        }
        ShipyardContext.Context ctx = ShipyardContext.get();
        if (ctx != null && ctx.hitResult() != null) {
            subLevel = ShipyardManager.resolveSubLevel(shipyard.getServer(), ctx.hitResult().getBlockPos());
            if (subLevel != null) {
                return subLevel;
            }
        }
        Vec3 p = entity.position();
        ServerSubLevel closest = null;
        double bestDistSq = Double.MAX_VALUE;
        for (ServerSubLevel candidate : ShipyardManager.getRegisteredShips()) {
            if (candidate == null || candidate.isRemoved() || candidate.getLevel() == shipyard) {
                continue;
            }
            BoundingBox3dc wb = candidate.boundingBox();
            if (wb != null && p.x >= wb.minX() - 4.0 && p.x <= wb.maxX() + 4.0
                    && p.y >= wb.minY() - 4.0 && p.y <= wb.maxY() + 4.0
                    && p.z >= wb.minZ() - 4.0 && p.z <= wb.maxZ() + 4.0) {
                double dSq = candidate.logicalPose().position().distanceSquared(p.x, p.y, p.z);
                if (dSq < bestDistSq) {
                    bestDistSq = dSq;
                    closest = candidate;
                }
            }
        }
        return closest;
    }

    @Unique
    private static final Logger ad_astranautics$LOGGER = LoggerFactory.getLogger("AdAstranautics/Spawn");

    @Unique
    private static void ad_astranautics$log(String where, Entity entity, ServerSubLevel ship) {
        if ((entity instanceof ItemEntity || entity instanceof ExperienceOrb) || !ad_astranautics$LOGGER.isDebugEnabled()) return;
        ad_astranautics$LOGGER.debug("[SpawnDiag] {} added in {} at plot {} -> ship {} (in {})",
                entity.getType().getDescriptionId(), where, entity.position(),
                ship == null ? "none" : ship.getUniqueId().toString().substring(0, 8),
                ship == null || ship.getLevel() == null ? "-" : ship.getLevel().dimension().location());
    }

    // Если Sable уже выкинул сущность за пределы плота меняем только level чтобы не унести её повторным пересчётом
    private static void ad_astranautics$transformEntityToWorld(Entity entity, ServerSubLevel subLevel, ServerLevel targetLevel) {
        if (subLevel.getPlot() == null || !subLevel.getPlot().contains(entity.position())) {
            if (targetLevel != null && entity.level() != targetLevel) {
                ((EntityAccessor) entity).ad_astranautics$setLevel(targetLevel);
            }
            return;
        }
        Vec3 localPos = entity.position();
        Vec3 worldPos = subLevel.logicalPose().transformPosition(localPos);

        Vec3 vel = entity.getDeltaMovement();
        Vector3d localVelJoml = new Vector3d(vel.x, vel.y, vel.z);
        subLevel.logicalPose().orientation().transform(localVelJoml);
        Vector3d shipVel = subLevel.latestLinearVelocity;
        // latestLinearVelocity в блоках в секунду а deltaMovement в блоках за тик
        double finalVx = localVelJoml.x + (shipVel != null ? shipVel.x * 0.05 : 0.0);
        double finalVy = localVelJoml.y + (shipVel != null ? shipVel.y * 0.05 : 0.0);
        double finalVz = localVelJoml.z + (shipVel != null ? shipVel.z * 0.05 : 0.0);
        Vec3 worldVel = new Vec3(finalVx, finalVy, finalVz);

        Vec3 localLook = Vec3.directionFromRotation(entity.getXRot(), entity.getYRot());
        Vector3d worldLookJoml = new Vector3d(localLook.x, localLook.y, localLook.z);
        subLevel.logicalPose().orientation().transform(worldLookJoml);
        float worldYaw = (float) (Mth.atan2(-worldLookJoml.x, worldLookJoml.z) * (180.0 / Math.PI));
        float worldPitch = (float) (Mth.atan2(-worldLookJoml.y, Math.sqrt(worldLookJoml.x * worldLookJoml.x + worldLookJoml.z * worldLookJoml.z)) * (180.0 / Math.PI));

        if (targetLevel != null && entity.level() != targetLevel) {
            ((EntityAccessor) entity).ad_astranautics$setLevel(targetLevel);
        }
        entity.setPos(worldPos.x, worldPos.y, worldPos.z);
        entity.xo = worldPos.x;
        entity.yo = worldPos.y;
        entity.zo = worldPos.z;
        entity.setDeltaMovement(worldVel);
        entity.setYRot(worldYaw);
        entity.setXRot(worldPitch);
        entity.yRotO = worldYaw;
        entity.xRotO = worldPitch;
    }

    @Inject(method = "isPositionEntityTicking", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$spaceIsPositionEntityTicking(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        ServerLevel self = (ServerLevel) (Object) this;
        if (SpaceUtil.isSpaceLevel(self)) {
            cir.setReturnValue(true);
        } else if (pos.getY() > 319 || pos.getY() < -64) {
            long chunkLong = ChunkPos.asLong(pos);
            if (self.getChunkSource().isPositionTicking(chunkLong)) {
                cir.setReturnValue(true);
            }
        }
    }
}
