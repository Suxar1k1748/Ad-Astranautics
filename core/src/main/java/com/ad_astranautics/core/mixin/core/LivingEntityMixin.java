package com.ad_astranautics.core.mixin.core;

import com.ad_astranautics.core.CorePhysicsBridge;
import com.ad_astranautics.core.config.Config;
import com.ad_astranautics.core.oxygen.OxygenFieldManager;
import com.ad_astranautics.core.sable.ShipVolumeTracker;
import com.ad_astranautics.core.util.SpaceUtil;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import dev.ryanhcode.sable.sublevel.SubLevel;
import earth.terrarium.adastra.common.constants.PlanetConstants;
import earth.terrarium.adastra.common.registry.ModDamageSources;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = LivingEntity.class, priority = 1500)
public abstract class LivingEntityMixin {

    @Inject(method = "hurt", at = @At("HEAD"), cancellable = true)
    private void adAstranautics$cancelSpaceDamage(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        LivingEntity living = (LivingEntity) (Object) this;
        if (SpaceUtil.isSpaceLevel(living.level())) {
            // глушим только урон пустотой, /kill трогать нельзя
            if (source.is(DamageTypes.FELL_OUT_OF_WORLD)) {
                cir.setReturnValue(false);
                return;
            }
        }
        boolean isOxygenOrAmbientCold = source.is(ModDamageSources.OXYGEN)
                || (source.is(DamageTypes.FREEZE) && !living.isInPowderSnow);
        if (isOxygenOrAmbientCold) {
            SubLevelAccess sublevel = CorePhysicsBridge.getCachedSubLevel(living);
            if (sublevel instanceof SubLevel && OxygenFieldManager.hasOxygenForEntity(living)) {
                cir.setReturnValue(false);
            }
        }
    }

    // после ванильного travel перенаправляем гравитацию вдоль локального низа наклонённого корабля
    @Inject(method = "travel", at = @At("RETURN"))
    private void applyTiltedArtificialGravity(Vec3 travelVector, CallbackInfo ci) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (self.isSpectator() || self.isNoGravity() || self.isInWaterOrBubble() || self.isInLava() || self.onClimbable() || self.isFallFlying()) {
            return;
        }
        if (self instanceof Player player && player.getAbilities().flying) {
            return;
        }
        if (!Config.isLocalShipGravityDirectionEnabled()) {
            return;
        }

        CorePhysicsBridge.ActiveGravityResult result = CorePhysicsBridge.getGravityForEntity(self);
        if (result != null && result.sl() != null && result.downDirection() != null) {
            float customGrav = result.gravity();
            if (customGrav <= PlanetConstants.ZERO_GRAVITY_THRESHOLD) {
                return;
            }

            Vector3d down = result.downDirection();
            if (down.y() > -0.98) {
                double gravityStrength = 0.08 * customGrav;
                Vec3 currentMotion = self.getDeltaMovement();

                // убираем ванильную гравитацию по Y только в воздухе, на земле её уже обнулила коллизия
                double verticalUndo = self.onGround() ? 0.0 : gravityStrength;
                double correctedY = currentMotion.y + verticalUndo;

                Vec3 newMotion = new Vec3(
                        currentMotion.x + down.x() * gravityStrength,
                        correctedY + down.y() * gravityStrength,
                        currentMotion.z + down.z() * gravityStrength
                );
                self.setDeltaMovement(newMotion);
            }
        }
    }

    // вызываем после sable$beforeAnimation (Sable priority = 1000), чтобы сверять удержание уже с применённым переносом
    @Inject(method = "travel", at = @At("RETURN"))
    private void ad_astranautics$reconcileShipAfterTravel(Vec3 travelVector, CallbackInfo ci) {
        ShipVolumeTracker.reconcilePostTravel((LivingEntity) (Object) this);
    }
}
