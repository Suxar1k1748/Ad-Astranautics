package com.ad_astranautics.fixes.mixin.simulated;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.simulated_team.simulated.content.blocks.physics_assembler.PhysicsAssemblerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import com.ad_astranautics.core.util.SafeLog;
import dev.ryanhcode.sable.api.physics.constraint.ConstraintJointAxis;
import dev.ryanhcode.sable.api.physics.constraint.FreeConstraintHandle;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(value = PhysicsAssemblerBlockEntity.class, remap = false)
public abstract class PhysicsAssemblerBlockEntityMixin extends BlockEntity {

    public PhysicsAssemblerBlockEntityMixin(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Shadow
    public abstract SubLevel getSubLevel();

    @Shadow
    protected abstract void stopDisassembling();

    @Inject(
            method = "placeIntoWorld",
            at = @At(
                    value = "INVOKE",
                    target = "Ldev/simulated_team/simulated/util/SimAssemblyHelper;disassembleSubLevel(Lnet/minecraft/world/level/Level;Ldev/ryanhcode/sable/sublevel/SubLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/Rotation;Z)V"
            )
    )
    private void ad_astranautics$detachConstraintBeforeDisassembly(CallbackInfo ci) {
        this.stopDisassembling();
    }

    @WrapOperation(
            method = "stopDisassembling",
            at = @At(
                    value = "INVOKE",
                    target = "Ldev/ryanhcode/sable/api/physics/constraint/FreeConstraintHandle;remove()V"
            )
    )
    private void ad_astranautics$safeRemoveDisassemblyConstraint(
            FreeConstraintHandle instance,
            Operation<Void> original
    ) {
        try {
            if (instance.isValid()) {
                original.call(instance);
            }
        } catch (RuntimeException e) {
            SafeLog.caught("PhysicsAssembler.removeConstraint", e);
        }
    }

    @Unique
    private Level ad_astranautics$resolveAssemblerLevel(Level fallback) {
        SubLevel subLevel = this.getSubLevel();
        return (subLevel != null && subLevel.getLevel() != null) ? subLevel.getLevel() : fallback;
    }

    @Redirect(
            method = {"throwDisassemblyExceptions", "placeIntoWorld"},
            at = @At(
                    value = "FIELD",
                    target = "Ldev/simulated_team/simulated/content/blocks/physics_assembler/PhysicsAssemblerBlockEntity;level:Lnet/minecraft/world/level/Level;"
            )
    )
    private Level ad_astranautics$redirectLevelField(PhysicsAssemblerBlockEntity instance) {
        return ad_astranautics$resolveAssemblerLevel(this.level);
    }

    @Redirect(
            method = "assembleOrDisassemble",
            at = @At(
                    value = "INVOKE",
                    target = "Ldev/simulated_team/simulated/content/blocks/physics_assembler/PhysicsAssemblerBlockEntity;getLevel()Lnet/minecraft/world/level/Level;"
            )
    )
    private Level ad_astranautics$redirectLevelInAssembleOrDisassemble(PhysicsAssemblerBlockEntity instance) {
        return ad_astranautics$resolveAssemblerLevel(this.getLevel());
    }

    @WrapOperation(
            method = {"startDisassembling", "tickDisassembling"},
            at = @At(
                    value = "INVOKE",
                    target = "Ldev/ryanhcode/sable/api/physics/constraint/FreeConstraintHandle;setMotor(Ldev/ryanhcode/sable/api/physics/constraint/ConstraintJointAxis;DDDZD)V"
            )
    )
    private void ad_astranautics$safeSetDisassemblyMotor(
            FreeConstraintHandle instance,
            ConstraintJointAxis axis,
            double target,
            double stiffness,
            double damping,
            boolean isVelocity,
            double maxForce,
            Operation<Void> original
    ) {
        if (instance == null) {
            return;
        }
        if (stiffness > 1500.0) {
            stiffness = 1200.0;
            damping = 120.0;
        }
        if (stiffness > 600.0 && (axis == ConstraintJointAxis.LINEAR_X || axis == ConstraintJointAxis.LINEAR_Y || axis == ConstraintJointAxis.LINEAR_Z)) {
            stiffness = 500.0;
            damping = 50.0;
        }
        if (Double.isNaN(target) || Double.isInfinite(target)) {
            target = 0.0;
        }
        original.call(instance, axis, target, stiffness, damping, isVelocity, maxForce);
    }
}
