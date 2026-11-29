package com.ad_astranautics.fixes.mixin.create;

import com.ad_astranautics.core.sable.bridge.ShipSeatExtension;
import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import com.ad_astranautics.core.util.ShipPoseUtil;
import com.simibubi.create.content.contraptions.actors.seat.SeatBlock;
import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.ad_astranautics.core.diagnostics.SpaceDiagnostics;
import com.ad_astranautics.core.physics.SpacePhysicsManager;
import com.ad_astranautics.core.util.SpaceUtil;
import net.minecraft.network.protocol.game.ClientboundAnimatePacket;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3d;

@Mixin(value = SeatBlock.class, remap = false)
public abstract class CreateSeatBlockMixin {

    @Inject(method = "sitDown", at = @At("HEAD"), cancellable = true)
    private static void ad_astranautics$sitDownOnShip(Level level, BlockPos pos, Entity entity, CallbackInfo ci) {
        if (ShipyardManager.isShipyardPlotOrCoordinates(pos)) {
            if (level.isClientSide()) {
                ci.cancel();
                return;
            }
            ServerLevel serverLevel = (ServerLevel) level;
            ServerSubLevel subLevel = ShipyardManager.getSubLevelForPlot(serverLevel.getServer(), pos);
            if (subLevel == null) {
                subLevel = ShipyardManager.getShipForChunk(pos.getX() >> 4, pos.getZ() >> 4);
            }
            if (subLevel != null && !subLevel.isRemoved()) {
                ShipPoseUtil.ensureRotationPoint(subLevel);
                Vec3 localCenter = Vec3.atBottomCenterOf(pos);
                Vec3 worldPos = subLevel.logicalPose().transformPosition(localCenter);

                ServerLevel gameplayLevel = (ServerLevel) entity.level();
                if (subLevel.getLevel() != gameplayLevel) {
                    ci.cancel();
                    return;
                }

                AABB searchBox = new AABB(
                        worldPos.x - 3.0, worldPos.y - 3.0, worldPos.z - 3.0,
                        worldPos.x + 3.0, worldPos.y + 3.0, worldPos.z + 3.0
                );
                SeatEntity seat = null;
                for (SeatEntity se : gameplayLevel.getEntitiesOfClass(SeatEntity.class, searchBox)) {
                    if (se.isAlive() && se instanceof ShipSeatExtension ext && ext.ad_astranautics$isBoundToShip()) {
                        if (subLevel.getUniqueId().equals(ext.ad_astranautics$getShipUuid()) && pos.equals(ext.ad_astranautics$getPlotBlockPos())) {
                            seat = se;
                            break;
                        }
                    }
                }

                Vector3d fwd = subLevel.logicalPose().orientation().transform(new Vector3d(0, 0, 1), new Vector3d());
                float shipYaw = (float) Math.toDegrees(Math.atan2(-fwd.x, fwd.z));
                boolean wasReused = (seat != null);

                if (seat != null) {
                    if (seat.hasPassenger(entity)) {

                        if (entity instanceof ServerPlayer sp) {
                            if (!sp.isSpectator() && sp.getAbilities().flying) {
                                sp.getAbilities().flying = false;
                                sp.onUpdateAbilities();
                            }
                            gameplayLevel.getChunkSource().chunkMap.move(sp);
                            sp.connection.send(new ClientboundSetPassengersPacket(seat));
                        }
                        ci.cancel();
                        return;
                    }
                    if (seat.isVehicle()) {
                        Entity passenger = seat.getFirstPassenger();
                        if (passenger instanceof Player && passenger != entity) {

                            ci.cancel();
                            return;
                        }
                        seat.ejectPassengers();
                    }

                    seat.setPos(worldPos.x, worldPos.y, worldPos.z);
                    seat.setYRot(shipYaw);
                    seat.yRotO = shipYaw;
                } else {

                    if (entity.getVehicle() != null) {
                        entity.stopRiding();
                    }
                    entity.setPos(worldPos.x, worldPos.y, worldPos.z);
                    entity.xo = worldPos.x;
                    entity.yo = worldPos.y;
                    entity.zo = worldPos.z;
                    entity.setDeltaMovement(Vec3.ZERO);
                    if (entity instanceof ServerPlayer sp) {
                        if (!sp.isSpectator() && sp.getAbilities().flying) {
                            sp.getAbilities().flying = false;
                            sp.onUpdateAbilities();
                        }
                        gameplayLevel.getChunkSource().chunkMap.move(sp);
                    }

                    seat = new SeatEntity(gameplayLevel);
                    seat.setPos(worldPos.x, worldPos.y, worldPos.z);
                    seat.setYRot(shipYaw);
                    seat.yRotO = shipYaw;

                    ((ShipSeatExtension) seat).ad_astranautics$bindToSubLevel(subLevel, pos);
                    gameplayLevel.addFreshEntity(seat);
                }

                if (entity.getVehicle() != null && entity.getVehicle() != seat) {
                    entity.stopRiding();
                }

                if (SpaceDiagnostics.isEnabled()) {
                    SpaceDiagnostics.logSeatAction("SIT_DOWN", entity.getScoreboardName(), seat.getId(), subLevel.getUniqueId(), "plotPos=" + pos + " worldPos=" + worldPos + " isReused=" + wasReused);
                }

                entity.setPos(worldPos.x, worldPos.y, worldPos.z);
                entity.xo = worldPos.x;
                entity.yo = worldPos.y;
                entity.zo = worldPos.z;
                entity.setDeltaMovement(Vec3.ZERO);
                seat.setDeltaMovement(Vec3.ZERO);
                if (entity instanceof ServerPlayer sp) {
                    if (!sp.isSpectator() && sp.getAbilities().flying) {
                        sp.getAbilities().flying = false;
                        sp.onUpdateAbilities();
                    }

                    gameplayLevel.getChunkSource().chunkMap.move(sp);
                }
                entity.startRiding(seat, true);

                if (entity instanceof ServerPlayer sp) {

                    ClientboundSetPassengersPacket passPkt =
                            new ClientboundSetPassengersPacket(seat);
                    sp.connection.send(passPkt);
                    gameplayLevel.getChunkSource().broadcast(seat, passPkt);
                    sp.swing(InteractionHand.MAIN_HAND, true);
                    sp.connection.send(new ClientboundAnimatePacket(sp, 0));
                } else if (entity instanceof LivingEntity le) {
                    le.swing(InteractionHand.MAIN_HAND, true);
                }

                if (entity instanceof TamableAnimal ta) {
                    ta.setInSittingPose(true);
                }

                if (SpaceUtil.isSpaceLevel(gameplayLevel)) {
                    SpacePhysicsManager.getInstance().wakeUp(subLevel);
                }
                ci.cancel();
            }
        }
    }
}
