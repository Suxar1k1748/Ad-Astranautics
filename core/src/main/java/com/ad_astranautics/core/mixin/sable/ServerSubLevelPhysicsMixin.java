package com.ad_astranautics.core.mixin.sable;

import com.ad_astranautics.core.config.Config;
import com.ad_astranautics.core.gravity.GravityFieldManager;
import com.ad_astranautics.core.sable.shipyard.ShipyardContext;
import com.ad_astranautics.core.util.SpaceUtil;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ryanhcode.sable.SableConfig;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.ad_astranautics.core.diagnostics.SpaceDiagnostics;
import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import com.ad_astranautics.core.util.PhysicsStaffTracker;
import com.ad_astranautics.core.util.SafeLog;
import com.ad_astranautics.core.util.ShipAerodynamics;
import dev.ryanhcode.sable.api.physics.mass.MassTracker;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.util.LevelAccelerator;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import org.joml.Vector3d;

@Mixin(ServerSubLevel.class)
public abstract class ServerSubLevelPhysicsMixin {

    @WrapMethod(method = "prePhysicsTick", remap = false)
    private void ad_astranautics$withShipTickContext(
            SubLevelPhysicsSystem physicsSystem,
            RigidBodyHandle handle,
            double timeStep,
            Operation<Void> original
    ) {
        ShipyardContext.withShipTick((ServerSubLevel) (Object) this, true, () -> original.call(physicsSystem, handle, timeStep));
    }

    @Inject(method = "applyQueuedForces", at = @At("HEAD"), remap = false)
    private void ad_astranautics$applyCustomGravity(SubLevelPhysicsSystem physicsSystem, RigidBodyHandle handle, double timeStep, CallbackInfo ci) {
        ServerSubLevel subLevel = (ServerSubLevel) (Object) this;
        if (PhysicsStaffTracker.isSubLevelBeingDragged(subLevel.getUniqueId())) {
            try {
                physicsSystem.getPipeline().wakeUp(subLevel);
                subLevel.setLastNetworkedStopped(false);
                if (SpaceDiagnostics.ENABLED) {
                    SpaceDiagnostics.recordMotionIntent(
                            subLevel.getUniqueId(), "PhysicsStaffTracker/ServerSubLevelPhysics", 1.0, 1.0);
                }
            } catch (RuntimeException e) {
                SafeLog.caught("ServerSubLevelPhysicsMixin.wakeDragged", e);
            }
        }
        GravityFieldManager.applySubLevelGravity(subLevel, handle, timeStep);
        ad_astranautics$applyAerodynamicAndSpaceDamping(subLevel, handle, timeStep);
    }

    private static void ad_astranautics$applyAerodynamicAndSpaceDamping(ServerSubLevel subLevel, RigidBodyHandle handle, double timeStep) {
        if (handle == null || !handle.isValid() || subLevel.getLevel() == null || timeStep <= 0.0) return;

        double refMass = Math.max(1.0, Config.getEngineReferenceMass());
        double mass = refMass;
        if (subLevel.getMassTracker() != null) {
            double trackerMass = subLevel.getMassTracker().getMass();
            if (trackerMass > 0.0) {
                mass = trackerMass;
            }
        }
        double massRatio = refMass / mass;
        boolean inSpace = SpaceUtil.isSpaceLevel(subLevel.getLevel());

        Vector3d linearDelta = new Vector3d();
        Vector3d angularDelta = new Vector3d();
        boolean apply = false;

        Vector3d v = handle.getLinearVelocity(new Vector3d());
        double speedSq = v.lengthSquared();

        if (inSpace) {
            if (speedSq > 1e-8) {
                double speed = Math.sqrt(speedSq);
                double decelFraction = ShipAerodynamics
                        .computeSpaceLinearDecelFraction(speed, mass, timeStep);
                if (decelFraction > 0.0) {
                    linearDelta.set(v).mul(-decelFraction);
                    apply = true;
                }
            }

            double massExponent = Config.getSpaceDragMassExponent();
            double angularMassFactor = (massExponent > 0.0)
                    ? Math.clamp(Math.pow(massRatio, massExponent * 0.5), 0.15, 2.0)
                    : 1.0;
            double angularDamping = Math.max(Config.getSpaceAngularDamping(), 0.22) * angularMassFactor;
            if (angularDamping > 0.0) {
                Vector3d w = handle.getAngularVelocity(new Vector3d());
                if (w.lengthSquared() > 1e-12) {
                    double ka = -Math.expm1(-angularDamping * timeStep);
                    angularDelta.set(w).mul(-ka);
                    apply = true;
                }
            }
        } else {
            double pressure = DimensionPhysicsData
                    .getAirPressure(subLevel.getLevel(), subLevel.logicalPose().position());
            if (pressure > 1e-4) {
                if (speedSq > 1e-6) {
                    double speed = Math.sqrt(speedSq);
                    double aAero = ShipAerodynamics
                            .computePlanetaryAeroDecel(speed, pressure, mass);
                    double dv = Math.min(aAero * timeStep, speed * 0.5);
                    if (dv > 0.0) {
                        linearDelta.set(v).mul(-(dv / speed));
                        apply = true;
                    }
                }
                // гасим вращение в атмосфере чтобы корабль не крутился бесконечно
                Vector3d w = handle.getAngularVelocity(new Vector3d());
                if (w.lengthSquared() > 1e-10) {
                    double aeroAngDamping = 0.35 * pressure * Math.clamp(Math.pow(massRatio, 0.25), 0.25, 1.5);
                    double ka = -Math.expm1(-aeroAngDamping * timeStep);
                    angularDelta.set(w).mul(-ka);
                    apply = true;
                }
            }
        }

        if (apply) {
            handle.addLinearAndAngularVelocity(linearDelta, angularDelta);
        }
    }

    // поднимаем потолок удаления по Y, в космосе убираем лимит совсем
    @Redirect(
            method = "tick",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/neoforged/neoforge/common/ModConfigSpec$DoubleValue;getAsDouble()D"
            ),
            remap = false,
            require = 2
    )
    private double ad_astranautics$expandYRange(ModConfigSpec.DoubleValue config) {
        ServerSubLevel subLevel = (ServerSubLevel) (Object) this;
        if (subLevel.getLevel() != null && SpaceUtil.isSpaceLevel(subLevel.getLevel())) {
            if (config == SableConfig.SUB_LEVEL_REMOVE_MIN) {
                return -1e12;
            }
            if (config == SableConfig.SUB_LEVEL_REMOVE_MAX) {
                return 1e12;
            }
        } else {
            if (config == SableConfig.SUB_LEVEL_REMOVE_MAX) {
                return Math.max(config.getAsDouble(), 10000.0);
            }
        }
        return config.getAsDouble();
    }

    @WrapOperation(
        method = "tick",
        at = @At(
            value = "INVOKE",
            target = "Ldev/ryanhcode/sable/sublevel/ServerSubLevel;markRemoved()V"
        ),
        remap = false
    )
    private void ad_astranautics$guardSubLevelRemoval(ServerSubLevel instance, Operation<Void> original) {
        if (instance.getLevel() != null) {
            if (SpaceUtil.isSpaceLevel(instance.getLevel())) {
                return;
            }
            BoundingBox3dc bounds = instance.boundingBox();
            if (bounds != null && !Double.isNaN(bounds.minY()) && !Double.isNaN(bounds.maxY())) {
                if (bounds.minY() > -2000.0D && bounds.maxY() < 10000.0D) {
                    return;
                }
            }
        }
        original.call(instance);
    }

    // берем блоки для расчета массы из верфи, в игровом мире на этих координатах пусто
    @WrapOperation(
            method = "buildMassTracker",
            at = @At(
                    value = "INVOKE",
                    target = "Ldev/ryanhcode/sable/api/physics/mass/MassTracker;build(Lnet/minecraft/world/level/BlockGetter;Ldev/ryanhcode/sable/companion/math/BoundingBox3ic;)Ldev/ryanhcode/sable/api/physics/mass/MassTracker;"
            ),
            remap = false
    )
    private MassTracker ad_astranautics$buildMassTrackerFromShipyard(
            BlockGetter blockGetter,
            BoundingBox3ic bounds,
            Operation<MassTracker> original
    ) {
        ServerSubLevel subLevel = (ServerSubLevel) (Object) this;
        if (subLevel.getLevel() != null && subLevel.getLevel().getServer() != null
                && ShipyardManager.hasShipyardChunk(subLevel.getPlot())) {
            ServerLevel shipyard = ShipyardManager.getShipyardLevel(subLevel.getLevel().getServer());
            if (shipyard != null) {
                return original.call(new LevelAccelerator(shipyard), bounds);
            }
        }
        return original.call(blockGetter, bounds);
    }
}
