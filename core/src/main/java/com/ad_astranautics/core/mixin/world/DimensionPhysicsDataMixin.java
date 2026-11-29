package com.ad_astranautics.core.mixin.world;

import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysics;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import earth.terrarium.adastra.api.systems.GravityApi;
import earth.terrarium.adastra.api.systems.OxygenApi;
import net.minecraft.world.level.Level;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;
import com.ad_astranautics.core.gravity.GravityFieldManager;
import com.ad_astranautics.core.sable.shipyard.ShipyardContext;
import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import com.ad_astranautics.core.util.SpaceUtil;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3dc;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Unique;

@Mixin(DimensionPhysicsData.class)
public class DimensionPhysicsDataMixin {

    @Unique
    @Nullable
    private static ServerLevel ad_astranautics$resolveGameplayLevel(@Nullable Level level, @Nullable Vector3dc pos) {
        if (!ShipyardManager.isShipyardLevel(level)) {
            return null;
        }
        BlockPos blockPos = pos != null ? BlockPos.containing(pos.x(), pos.y(), pos.z()) : null;
        ServerLevel gameplayLevel = ShipyardContext.resolveGameplayLevel(level, blockPos);
        return gameplayLevel != level ? gameplayLevel : null;
    }

    @Unique
    @Nullable
    private static Vector3dc ad_astranautics$projectPlotPosIfNeeded(Level level, @Nullable Vector3dc pos) {
        if (pos == null) {
            return null;
        }
        BlockPos blockPos = BlockPos.containing(pos.x(), pos.y(), pos.z());
        if (!ShipyardManager.isShipyardPlot(blockPos)) {
            return pos;
        }
        ServerSubLevel ship = ShipyardManager.resolveSubLevel(level, blockPos);
        if (ship != null && !ship.isRemoved()) {
            return ship.logicalPose().transformPosition(pos, new Vector3d());
        }
        return pos;
    }

    @Inject(method = "of", at = @At("HEAD"), cancellable = true, remap = false)
    private static void ad_astranautics$spaceDimensionPhysics(Level level, CallbackInfoReturnable<DimensionPhysics> cir) {
        ServerLevel gameplayLevel = ad_astranautics$resolveGameplayLevel(level, null);
        if (gameplayLevel != null && ShipyardContext.enterDelegation()) {
            try {
                cir.setReturnValue(DimensionPhysicsData.of(gameplayLevel));
            } finally {
                ShipyardContext.exitDelegation();
            }
            return;
        }
        if (SpaceUtil.isSpaceLevel(level)) {
            cir.setReturnValue(new DimensionPhysics(
                level.dimension().location(),
                Integer.MAX_VALUE,
                Optional.of(0.0f),
                Optional.of(new Vector3f(0.0f, 0.0f, 0.0f)),
                Optional.of(0.0),
                Optional.empty(),
                Optional.of(new Vector3f(0.0f, 0.0f, 0.0f)),
                true
            ));
        }
    }

    @Inject(method = "getDefault", at = @At("HEAD"), cancellable = true, remap = false)
    private static void ad_astranautics$spaceDefaultDimensionPhysics(Level level, CallbackInfoReturnable<DimensionPhysics> cir) {
        ServerLevel gameplayLevel = ad_astranautics$resolveGameplayLevel(level, null);
        if (gameplayLevel != null && ShipyardContext.enterDelegation()) {
            try {
                cir.setReturnValue(DimensionPhysicsData.getDefault(gameplayLevel));
            } finally {
                ShipyardContext.exitDelegation();
            }
            return;
        }
        if (SpaceUtil.isSpaceLevel(level)) {
            cir.setReturnValue(new DimensionPhysics(
                level.dimension().location(),
                Integer.MAX_VALUE,
                Optional.of(0.0f),
                Optional.of(new Vector3f(0.0f, 0.0f, 0.0f)),
                Optional.of(0.0),
                Optional.empty(),
                Optional.of(new Vector3f(0.0f, 0.0f, 0.0f)),
                true
            ));
        }
    }

    @Inject(method = "getGravity(Lnet/minecraft/world/level/Level;Lorg/joml/Vector3dc;Lorg/joml/Vector3d;)Lorg/joml/Vector3d;", at = @At("HEAD"), cancellable = true, remap = false)
    private static void ad_astranautics$getGravityFromAdAstra(Level level, Vector3dc pos, Vector3d dest, CallbackInfoReturnable<Vector3d> cir) {
        if (level == null || dest == null) return;
        ServerLevel gameplayLevel = ad_astranautics$resolveGameplayLevel(level, pos);
        if (gameplayLevel != null && ShipyardContext.enterDelegation()) {
            try {
                Vector3dc effectivePos = ad_astranautics$projectPlotPosIfNeeded(level, pos);
                cir.setReturnValue(DimensionPhysicsData.getGravity(gameplayLevel, effectivePos, dest));
            } finally {
                ShipyardContext.exitDelegation();
            }
            return;
        }
        if (pos != null && (pos.x() != 0.0 || pos.y() != 0.0 || pos.z() != 0.0)) {
            Vec3 worldVec = new Vec3(pos.x(), pos.y(), pos.z());
            GravityFieldManager.GravityFieldResult field = GravityFieldManager.getGravityFieldAt(level, worldVec);
            if (field.isArtificial()) {
                Vector3d down = field.downDirection();
                double strength = 11.0 * field.multiplier();
                cir.setReturnValue(dest.set(down.x() * strength, down.y() * strength, down.z() * strength));
                return;
            }
        }

        if (SpaceUtil.isSpaceLevel(level)) {
            cir.setReturnValue(dest.set(0.0, 0.0, 0.0));
            return;
        }

        if (level.dimension() == Level.OVERWORLD) {
            return;
        }

        float adAstraGravity;
        try {
            adAstraGravity = GravityApi.API.getGravity(level);
        } catch (RuntimeException ignored) {
            return;
        }

        if (Math.abs(adAstraGravity) < 0.001f) {
            cir.setReturnValue(dest.set(0.0, 0.0, 0.0));
        } else {
            // Переводим множитель Ad Astra в ускорение Sable с базой 11.0
            cir.setReturnValue(dest.set(0.0, -adAstraGravity * 11.0, 0.0));
        }
    }

    @Inject(method = "getUniversalDrag", at = @At("HEAD"), cancellable = true, remap = false)
    private static void ad_astranautics$removeSpaceDrag(ServerLevel level, CallbackInfoReturnable<Double> cir) {
        ServerLevel gameplayLevel = ad_astranautics$resolveGameplayLevel(level, null);
        if (gameplayLevel != null && ShipyardContext.enterDelegation()) {
            try {
                cir.setReturnValue(DimensionPhysicsData.getUniversalDrag(gameplayLevel));
            } finally {
                ShipyardContext.exitDelegation();
            }
            return;
        }
        if (SpaceUtil.isSpaceLevel(level)) {
            cir.setReturnValue(0.0);
            return;
        }
        if (level.dimension() == Level.OVERWORLD) {
            return;
        }
        try {
            if (Math.abs(GravityApi.API.getGravity(level)) < 0.001f) {
                cir.setReturnValue(0.0);
                return;
            }
            double atmo = ad_astranautics$planetAtmosphereFactor(level);
            if (atmo <= 0.0) {
                // На безатмосферных планетах ставим 0.01 для гашения дрейфа у поверхности без торможения взлёта
                cir.setReturnValue(0.01);
            } else {
                cir.setReturnValue(Math.clamp(0.09 * atmo, 0.02, 0.14));
            }
        } catch (RuntimeException ignored) {
            // Если данные планеты ещё не подгрузились оставляем стандартное сопротивление
        }
    }

    @Inject(method = "getAirPressure(Lnet/minecraft/world/level/Level;Lorg/joml/Vector3dc;)D", at = @At("HEAD"), cancellable = true, remap = false)
    private static void ad_astranautics$delegateShipyardAirPressure(Level level, Vector3dc pos, CallbackInfoReturnable<Double> cir) {
        if (SpaceUtil.isSpaceLevel(level)) {
            cir.setReturnValue(0.0);
            return;
        }
        ServerLevel gameplayLevel = ad_astranautics$resolveGameplayLevel(level, pos);
        if (gameplayLevel != null && ShipyardContext.enterDelegation()) {
            try {
                Vector3dc effectivePos = ad_astranautics$projectPlotPosIfNeeded(level, pos);
                cir.setReturnValue(DimensionPhysicsData.getAirPressure(gameplayLevel, effectivePos));
            } finally {
                ShipyardContext.exitDelegation();
            }
        }
    }

    @Inject(method = "getAirPressure(Lnet/minecraft/world/level/Level;Lorg/joml/Vector3dc;)D", at = @At("RETURN"), cancellable = true, remap = false)
    private static void ad_astranautics$scalePlanetaryAirPressure(Level level, Vector3dc pos, CallbackInfoReturnable<Double> cir) {
        if (level == null || level.dimension() == Level.OVERWORLD) {
            return;
        }
        if (SpaceUtil.isSpaceLevel(level)) {
            cir.setReturnValue(0.0);
            return;
        }
        double factor = ad_astranautics$planetAtmosphereFactor(level);
        if (factor != 1.0) {
            cir.setReturnValue(Math.max(0.0, cir.getReturnValue() * factor));
        }
    }

    private static double ad_astranautics$planetAtmosphereFactor(Level level) {
        if (level.dimension() == Level.OVERWORLD) return 1.0;
        if (SpaceUtil.isSpaceLevel(level)) return 0.0;
        String path = level.dimension().location().getPath();
        if (path.contains("orbit")) return 0.0;
        try {
            if (Math.abs(GravityApi.API.getGravity(level)) < 0.001f) {
                return 0.0;
            }
        } catch (RuntimeException ignored) {
        }
        if (path.contains("venus")) return 1.6;
        if (path.contains("mars")) return 0.15;
        if (path.contains("moon") || path.contains("mercury")) return 0.0;
        try {
            return OxygenApi.API.hasOxygen(level) ? 0.65 : 0.0;
        } catch (RuntimeException ignored) {
            return 1.0;
        }
    }
}

