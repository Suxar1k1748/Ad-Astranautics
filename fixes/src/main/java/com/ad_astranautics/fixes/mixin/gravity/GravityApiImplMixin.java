package com.ad_astranautics.fixes.mixin.gravity;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import earth.terrarium.adastra.api.events.AdAstraEvents;
import earth.terrarium.adastra.api.systems.GravityApi;
import earth.terrarium.adastra.common.config.AdAstraConfig;
import earth.terrarium.adastra.common.systems.GravityApiImpl;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.ad_astranautics.core.gravity.GravityFieldManager;
import earth.terrarium.adastra.mixins.common.LivingEntityAccessor;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.FlyingAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GravityApiImpl.class)
public abstract class GravityApiImplMixin {

    @Inject(method = "getGravity(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)F", at = @At("HEAD"), cancellable = true, remap = false)
    private void ad_astranautics$getGravityAtBlockPos(Level level, BlockPos pos, CallbackInfoReturnable<Float> cir) {
        if (pos != null) {
            Vec3 worldVec = Vec3.atCenterOf(pos);
            GravityFieldManager.GravityFieldResult field = GravityFieldManager.getGravityFieldAt(level, worldVec);
            if (field.isArtificial()) {
                cir.setReturnValue(field.multiplier());
            }
        }
    }

    @Inject(method = "getGravity(Lnet/minecraft/world/entity/Entity;)F", at = @At("HEAD"), cancellable = true, remap = false)
    private void ad_astranautics$getGravityForEntity(Entity entity, CallbackInfoReturnable<Float> cir) {
        if (entity != null) {
            if (AdAstraConfig.disableGravity) {
                cir.setReturnValue(1.0f);
                return;
            }
            float fallback = ((GravityApiImpl) (Object) this).getGravity(entity.level());
            float grav = GravityFieldManager.getGravityForEntity(entity, fallback);
            cir.setReturnValue(AdAstraEvents.EntityGravityEvent.fire(entity, grav));
        }
    }

    @Inject(method = "entityTick", at = @At("HEAD"), cancellable = true, remap = false)
    private void ad_astranautics$smoothSpaceControls(Level level, LivingEntity entity, Vec3 travelVector, BlockPos movementAffectingPos, CallbackInfo ci) {
        if (AdAstraConfig.disableGravity) {
            return;
        }
        if (!entity.isControlledByLocalInstance()) {
            return;
        }

        ci.cancel();

        boolean touchingSomething = entity.onGround() || Sable.HELPER.getTrackingSubLevel(entity) != null;
        if (!touchingSomething) {
            for (Direction direction : Direction.values()) {
                BlockPos pos = movementAffectingPos.relative(direction);
                if (!level.getBlockState(pos).isAir()) {
                    touchingSomething = true;
                    break;
                }
            }
        }

        float ySpeed = 0.0f;
        if ((touchingSomething || level.getGameTime() % 10L == 0L) && entity instanceof Player player) {
            if (player.isShiftKeyDown()) {
                ySpeed = -0.01f;
            } else if (((LivingEntityAccessor) player).isJumping()) {
                ySpeed = 0.01f;
            }
        }

        if (!touchingSomething) {
            travelVector = travelVector.scale(0.12f);
        }

        float friction = level.getBlockState(movementAffectingPos).getBlock().getFriction();
        float speed = touchingSomething ? (entity.onGround() ? friction * 0.91f : 0.91f) : (entity.onGround() ? friction * 0.999f : 0.999f);

        Vec3 movementVector = entity.handleRelativeFrictionAndCalculateMovement(travelVector, friction);
        double downSpeed = movementVector.y;
        if (entity.level().isClientSide() && !entity.level().hasChunkAt(movementAffectingPos)) {
            downSpeed = entity.getY() > (double) entity.level().getMinBuildHeight() ? -0.1 : 0.0;
        }
        downSpeed += (double) ySpeed;

        if (entity.shouldDiscardFriction()) {
            entity.setDeltaMovement(movementVector.x, downSpeed, movementVector.z);
        } else {

            entity.setDeltaMovement(movementVector.x * (double) speed, downSpeed * 0.98, movementVector.z * (double) speed);
        }
        entity.calculateEntityAnimation(entity instanceof FlyingAnimal);
    }
}
