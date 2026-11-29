package com.ad_astranautics.fixes.mixin.adastra;

import earth.terrarium.adastra.api.events.AdAstraEvents;
import earth.terrarium.adastra.common.config.AdAstraConfig;
import earth.terrarium.adastra.common.items.armor.SpaceSuitItem;
import earth.terrarium.adastra.common.systems.TemperatureApiImpl;
import earth.terrarium.adastra.common.tags.ModEntityTypeTags;
import earth.terrarium.adastra.common.tags.ModItemTags;
import earth.terrarium.adastra.common.utils.ModUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.ad_astranautics.core.CorePhysicsBridge;
import com.ad_astranautics.core.oxygen.OxygenFieldManager;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import earth.terrarium.adastra.api.systems.TemperatureApi;
import net.minecraft.world.level.Level;

@Mixin(TemperatureApiImpl.class)
public class TemperatureApiImplMixin {

    @Inject(method = "getTemperature(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)S", at = @At("HEAD"), cancellable = true, remap = false)
    private void getTemperatureBlock(Level level, BlockPos pos, CallbackInfoReturnable<Short> cir) {
        if (OxygenFieldManager.hasOxygen(level, pos)) {
            cir.setReturnValue((short) 22);
        }
    }

    @Inject(method = "getTemperature(Lnet/minecraft/world/entity/Entity;)S", at = @At("HEAD"), cancellable = true, remap = false)
    private void getTemperatureForEntity(Entity entity, CallbackInfoReturnable<Short> cir) {
        if (OxygenFieldManager.hasOxygenForEntity(entity)) {
            cir.setReturnValue((short) 22);
            return;
        }
        var sublevel = Sable.HELPER.getTrackingSubLevel(entity);
        if (sublevel instanceof SubLevel sl && sl.getLevel() != null) {
            short defaultTemp = TemperatureApi.API.getTemperature(sl.getLevel(), entity.blockPosition());
            for (BlockPos pos : CorePhysicsBridge.getEntityLocalBlocks(entity, sl)) {
                short shipTemp = TemperatureApi.API.getTemperature(sl.getLevel(), pos);
                if (shipTemp != defaultTemp) {
                    cir.setReturnValue(shipTemp);
                    return;
                }
            }
            cir.setReturnValue(defaultTemp);
        }
    }

    @Inject(method = "entityTick", at = @At("HEAD"), cancellable = true, remap = false)
    private void entityTickShip(ServerLevel level, LivingEntity entity, CallbackInfo ci) {
        if (OxygenFieldManager.hasOxygenForEntity(entity)) {
            ci.cancel();
            return;
        }
        var sublevel = Sable.HELPER.getTrackingSubLevel(entity);
        if (sublevel == null) sublevel = Sable.HELPER.getContaining(entity);
        if (sublevel instanceof ServerSubLevel sl && sl.getLevel() != null) {
            ci.cancel();

            if (AdAstraConfig.disableTemperature) return;
            if (entity.getType().is(ModEntityTypeTags.CAN_SURVIVE_IN_SPACE)) return;
            if (SpaceSuitItem.hasFullSet(entity, ModItemTags.SPACE_RESISTANT_ARMOR)) return;

            var localBlocks = CorePhysicsBridge.getEntityLocalBlocks(entity, sl);
            boolean anyBlock = false;
            boolean isHot = true;
            boolean isCold = true;
            for (BlockPos pos : localBlocks) {
                anyBlock = true;
                if (!TemperatureApi.API.isHot(sl.getLevel(), pos)) isHot = false;
                if (!TemperatureApi.API.isCold(sl.getLevel(), pos)) isCold = false;
            }
            if (!anyBlock) {
                isHot = TemperatureApi.API.isHot(sl.getLevel(), entity.blockPosition());
                isCold = TemperatureApi.API.isCold(sl.getLevel(), entity.blockPosition());
            }

            if (isHot) {
                if (entity.getType().is(ModEntityTypeTags.CAN_SURVIVE_EXTREME_HEAT)) return;
                if (SpaceSuitItem.hasFullSet(entity, ModItemTags.HEAT_RESISTANT_ARMOR)) return;
                if (entity.hasEffect(MobEffects.FIRE_RESISTANCE)) return;
                if (AdAstraEvents.HotTemperatureTickEvent.fire(sl.getLevel(), entity)) {
                    entity.hurt(entity.damageSources().onFire(), 6.0f);
                    entity.setRemainingFireTicks(200);
                }
            } else if (isCold) {
                if (entity.getType().is(ModEntityTypeTags.CAN_SURVIVE_EXTREME_COLD)) return;
                if (SpaceSuitItem.hasFullSet(entity, ModItemTags.FREEZE_RESISTANT_ARMOR)) return;
                if (AdAstraEvents.ColdTemperatureTickEvent.fire(sl.getLevel(), entity)) {
                    entity.hurt(entity.damageSources().freeze(), 3.0f);
                    entity.setTicksFrozen(Math.min(entity.getTicksRequiredToFreeze() + 20, entity.getTicksFrozen() + 50));
                    ModUtils.sendParticles(sl.getLevel(), ParticleTypes.SNOWFLAKE, entity.getX(), entity.getY() + 1.0, entity.getZ(), 1, Mth.randomBetween(sl.getLevel().random, -1.0f, 1.0f) * 0.085f, 0.05, Mth.randomBetween(sl.getLevel().random, -1.0f, 1.0f) * 0.085f, 0.0);
                }
            }
        }
    }
}
