package com.ad_astranautics.fixes.mixin.aeronautics;

import com.ad_astranautics.fixes.client.ClientPoseHelper;
import com.ad_astranautics.fixes.sable.CrossDimBlockHelper;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.eriksonn.aeronautics.content.blocks.propeller.behaviour.PropellerActorBehaviour;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.fml.loading.FMLEnvironment;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = PropellerActorBehaviour.class, remap = false)
public abstract class PropellerActorBehaviourMixin {

    @Unique
    private Level ad_astranautics$resolveWorldLevel(Level instance) {
        PropellerActorBehaviour self = (PropellerActorBehaviour) (Object) this;
        return CrossDimBlockHelper.resolveGameplayLevel(instance, self.getPos());
    }

    @Redirect(
            method = "createHitParticle",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;clip(Lnet/minecraft/world/level/ClipContext;)Lnet/minecraft/world/phys/BlockHitResult;"
            )
    )
    private net.minecraft.world.phys.BlockHitResult ad_astranautics$redirectCreateHitParticleClip(
            Level instance,
            net.minecraft.world.level.ClipContext ctx
    ) {
        Level targetWorld = ad_astranautics$resolveWorldLevel(instance);
        if (targetWorld == null) {
            return net.minecraft.world.phys.BlockHitResult.miss(
                    ctx.getTo(), net.minecraft.core.Direction.UP, BlockPos.containing(ctx.getTo()));
        }
        return targetWorld.clip(ctx);
    }

    @Redirect(
            method = "spawnParticles",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V"
            )
    )
    private void ad_astranautics$projectPropellerParticles(Level instance, ParticleOptions data, double x, double y, double z, double vx, double vy, double vz) {
        if (instance == null) return;
        PropellerActorBehaviour self = (PropellerActorBehaviour) (Object) this;
        SubLevel sub = com.ad_astranautics.core.sable.shipyard.ShipyardManager.resolveAnySubLevel(instance, self.getPos());
        if (sub == null) {
            instance.addParticle(data, x, y, z, vx, vy, vz);
            return;
        }
        Vector3d pos = new Vector3d(x, y, z);
        Vector3d vel = new Vector3d(vx, vy, vz);
        boolean transformed = FMLEnvironment.dist.isClient()
                && ClientPoseHelper.transformParticleWithRenderPose(sub, pos, vel);
        if (!transformed && sub.logicalPose() != null) {
            sub.logicalPose().transformPosition(pos);
            sub.logicalPose().orientation().transform(vel);
        }
        Level targetWorld = sub.getLevel() != null ? sub.getLevel() : instance;
        if (targetWorld != null) {
            targetWorld.addParticle(data, pos.x, pos.y, pos.z, vel.x, vel.y, vel.z);
        }
    }

    @Redirect(
            method = "createHitParticle",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"
            )
    )
    private BlockState ad_astranautics$redirectCreateHitParticleGetBlockState(Level instance, BlockPos pos) {
        Level targetWorld = ad_astranautics$resolveWorldLevel(instance);
        return targetWorld != null ? targetWorld.getBlockState(pos) : Blocks.AIR.defaultBlockState();
    }

    @Redirect(
            method = "createHitParticle",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;getFluidState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/material/FluidState;"
            )
    )
    private FluidState ad_astranautics$redirectCreateHitParticleGetFluidState(Level instance, BlockPos pos) {
        Level targetWorld = ad_astranautics$resolveWorldLevel(instance);
        return targetWorld != null ? targetWorld.getFluidState(pos) : Fluids.EMPTY.defaultFluidState();
    }

    @WrapOperation(
            method = "createHitParticle",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V"
            )
    )
    private void ad_astranautics$redirectCreateHitParticleAddParticle(Level instance, ParticleOptions data, double x, double y, double z, double vx, double vy, double vz, Operation<Void> original) {
        Level targetWorld = ad_astranautics$resolveWorldLevel(instance);
        if (targetWorld != null) {
            targetWorld.addParticle(data, x, y, z, vx, vy, vz);
        }
    }
}
