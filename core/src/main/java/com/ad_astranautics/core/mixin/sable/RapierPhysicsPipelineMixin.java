package com.ad_astranautics.core.mixin.sable;

import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.PhysicsPipelineBody;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.ad_astranautics.core.diagnostics.SpaceDiagnostics;
import com.ad_astranautics.core.physics.NoOpConstraintHandle;
import dev.ryanhcode.sable.api.physics.constraint.PhysicsConstraintConfiguration;
import dev.ryanhcode.sable.api.physics.constraint.PhysicsConstraintHandle;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Unique;

@Mixin(targets = "dev.ryanhcode.sable.physics.impl.rapier.RapierPhysicsPipeline", remap = false)
public abstract class RapierPhysicsPipelineMixin {

    @Shadow @Final private ServerLevel level;
    @Shadow @Final private Int2ObjectMap<ServerSubLevel> activeSubLevels;

    @Unique
    private long ad_astranautics$stepStartNs;

    @Inject(method = "physicsTick(D)V", at = @At("HEAD"))
    private void ad_astranautics$onPhysicsTickBegin(double dt, CallbackInfo ci) {
        if (SpaceDiagnostics.ENABLED) {
            this.ad_astranautics$stepStartNs = System.nanoTime();
            SpaceDiagnostics.onPhysicsStepBegin(this.level);
        }
    }

    @Inject(method = "physicsTick(D)V", at = @At("RETURN"))
    private void ad_astranautics$onPhysicsTickEnd(double dt, CallbackInfo ci) {
        if (SpaceDiagnostics.ENABLED) {
            SpaceDiagnostics.onPhysicsStepEnd(this.level, this.ad_astranautics$stepStartNs);
        }
    }

    @Inject(method = "handleBlockChange", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$ignoreShipyardBlockChange(
            SectionPos sectionPos,
            LevelChunkSection chunk,
            int x, int y, int z,
            BlockState oldState, BlockState newState,
            CallbackInfo ci
    ) {
        if (ShipyardManager.isShipyardLevel(this.level)) {
            ci.cancel();
        }
    }

    // штатный add не проверяет дубли, повторная вставка оставляет сиротский коллайдер и роняет Rapier в dispatcher.rs
    @Inject(method = "add(Ldev/ryanhcode/sable/sublevel/ServerSubLevel;Ldev/ryanhcode/sable/companion/math/Pose3dc;)V", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$preventDoubleAdd(ServerSubLevel subLevel, Pose3dc pose, CallbackInfo ci) {
        if (subLevel != null && this.activeSubLevels.containsKey(subLevel.getRuntimeId())) {
            Sable.LOGGER.warn("Ignoring duplicate physics add of sub-level {} (id={})", subLevel.getUniqueId(), subLevel.getRuntimeId());
            ci.cancel();
        }
    }

    @WrapOperation(
            method = "remove(Ldev/ryanhcode/sable/sublevel/ServerSubLevel;)V",
            at = @At(value = "INVOKE", target = "Ldev/ryanhcode/sable/physics/impl/rapier/Rapier3D;removeSubLevel(JI)V")
    )
    private void ad_astranautics$safeRemoveSubLevel(long sceneHandle, int bodyId, Operation<Void> original) {
        if (this.activeSubLevels.containsKey(bodyId)) {
            original.call(sceneHandle, bodyId);
        }
    }

    @WrapOperation(
            method = "handleChunkSectionRemoval",
            at = @At(value = "INVOKE", target = "Ldev/ryanhcode/sable/physics/impl/rapier/Rapier3D;removeChunk(JIIIZ)V")
    )
    private void ad_astranautics$safeRemoveChunk(long sceneHandle, int x, int y, int z, boolean isGlobal, Operation<Void> original) {
        if (!ShipyardManager.isShipyardLevel(this.level)) {
            original.call(sceneHandle, x, y, z, isGlobal);
        }
    }

    @WrapOperation(
            method = "handleChunkSectionAddition",
            at = @At(value = "INVOKE", target = "Ldev/ryanhcode/sable/physics/impl/rapier/Rapier3D;addChunk(JIII[IZI)V")
    )
    private void ad_astranautics$safeAddChunk(long sceneHandle, int x, int y, int z, int[] array, boolean global, int id, Operation<Void> original) {
        if (ShipyardManager.isShipyardLevel(this.level)) {
            return;
        }
        if (array == null || array.length != 4096) {
            return;
        }
        boolean finalGlobal = global;
        int finalId = id;
        if (ShipyardManager.isShipyardPlot(x, z)) {
            finalGlobal = false;
            if (finalId < 0) {
                ServerSubLevel ship = ShipyardManager.getShipForChunk(x, z);
                if (ship != null) {
                    finalId = ship.getRuntimeId();
                }
            }
        } else if (!finalGlobal && finalId < 0) {
            // нативные плоты приходят с id = -1, ищем саб-уровень по плоту
            ServerSubLevelContainer container = SubLevelContainer.getContainer(this.level);
            LevelPlot plot = container != null ? container.getPlot(x, z) : null;
            if (plot != null && plot.getSubLevel() instanceof ServerSubLevel subLevel) {
                finalId = subLevel.getRuntimeId();
            }
        }
        if (!finalGlobal && (finalId < 0 || !this.activeSubLevels.containsKey(finalId))) {
            // все равно шлем с -1, иначе PhysicsChunkTicketManager разъедется с нативным кэшем
            finalId = -1;
        }
        original.call(sceneHandle, x, y, z, array, finalGlobal, finalId);
    }

    @Inject(method = "addConstraint", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$guardAddConstraint(
            PhysicsPipelineBody bodyA,
            PhysicsPipelineBody bodyB,
            PhysicsConstraintConfiguration<?> configuration,
            CallbackInfoReturnable<PhysicsConstraintHandle> cir
    ) {
        if (bodyA instanceof ServerSubLevel ssa && !this.activeSubLevels.containsKey(ssa.getRuntimeId())) {
            cir.setReturnValue(new NoOpConstraintHandle());
            return;
        }
        if (bodyB instanceof ServerSubLevel ssb && !this.activeSubLevels.containsKey(ssb.getRuntimeId())) {
            cir.setReturnValue(new NoOpConstraintHandle());
            return;
        }
        if (configuration != null) {
            ServerSubLevelContainer container = ServerSubLevelContainer.getContainer(this.level);
            if (container != null) {
                try {
                    configuration.validate(container, bodyA, bodyB);
                } catch (IllegalArgumentException | IllegalStateException e) {
                    Sable.LOGGER.warn("Rejected invalid physics constraint before native submission: {}", e.getMessage());
                    cir.setReturnValue(new NoOpConstraintHandle());
                }
            }
        }
    }

    @Inject(method = "getLinearVelocity", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$guardGetLinearVelocity(PhysicsPipelineBody body, Vector3d dest, CallbackInfoReturnable<Vector3d> cir) {
        if (body instanceof ServerSubLevel ssl && !this.activeSubLevels.containsKey(ssl.getRuntimeId())) {
            cir.setReturnValue(dest.zero());
        }
    }

    @Inject(method = "getAngularVelocity", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$guardGetAngularVelocity(PhysicsPipelineBody body, Vector3d dest, CallbackInfoReturnable<Vector3d> cir) {
        if (body instanceof ServerSubLevel ssl && !this.activeSubLevels.containsKey(ssl.getRuntimeId())) {
            cir.setReturnValue(dest.zero());
        }
    }
}
