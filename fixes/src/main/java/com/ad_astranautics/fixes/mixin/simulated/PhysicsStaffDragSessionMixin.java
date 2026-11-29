package com.ad_astranautics.fixes.mixin.simulated;

import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.physics.constraint.ConstraintJointAxis;
import dev.ryanhcode.sable.api.physics.constraint.FreeConstraintConfiguration;
import dev.ryanhcode.sable.api.physics.constraint.PhysicsConstraintHandle;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.simulated_team.simulated.config.server.physics.SimPhysics;
import dev.simulated_team.simulated.service.SimConfigService;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.UUID;
import com.ad_astranautics.core.diagnostics.SpaceDiagnostics;
import com.ad_astranautics.core.util.PhysicsStaffTracker;
import net.minecraft.world.phys.Vec3;

@Mixin(targets = "dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler$DragSession", remap = false)
public abstract class PhysicsStaffDragSessionMixin {

    @Shadow
    @Final
    private UUID playerUUID;

    @Shadow
    @Final
    private Vector3d plotAnchor;

    @Shadow
    @Final
    private Vector3d playerRelativeGoal;

    @Shadow
    @Final
    private Vector3d localGoal;

    @Shadow
    @Final
    private Quaterniond orientation;

    @Shadow
    @Final
    private ServerSubLevel subLevel;

    @Shadow
    private PhysicsConstraintHandle constraint;

    @Inject(method = "physicsTick", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$physicsTick(final SubLevelPhysicsSystem physicsSystem, CallbackInfo ci) {
        ci.cancel();
        if (this.subLevel == null || this.subLevel.isRemoved() || this.subLevel.getLevel() == null) {
            if (this.constraint != null) {
                this.constraint.remove();
                this.constraint = null;
            }
            if (this.subLevel != null) {
                PhysicsStaffTracker.untrack(this.subLevel.getUniqueId());
            }
            return;
        }

        final Player player = this.subLevel.getLevel().getPlayerByUUID(this.playerUUID);
        final SimPhysics config = SimConfigService.INSTANCE.server().physics;

        if (player == null) {
            if (this.constraint != null) {
                this.constraint.remove();
                this.constraint = null;
            }
            PhysicsStaffTracker.untrack(this.subLevel.getUniqueId());
            return;
        }

        PhysicsStaffTracker.track(this.subLevel.getUniqueId());
        final double partialTick = physicsSystem.getPartialPhysicsTick();

        final Vec3 eyePos = player.getEyePosition((float) partialTick);
        this.localGoal.set(this.playerRelativeGoal).add(eyePos.x, eyePos.y, eyePos.z);

        final PhysicsPipeline pipeline = physicsSystem.getPipeline();
        if (this.constraint != null) {
            this.constraint.remove();
            this.constraint = null;
        }
        final FreeConstraintConfiguration freeConfig = new FreeConstraintConfiguration(this.localGoal, this.plotAnchor, this.orientation);
        this.constraint = pipeline.addConstraint(null, this.subLevel, freeConfig);

        if (this.constraint != null) {
            final float angularStiffness = config.physicsStaffAngularStiffness.getF();
            final float angularDamping = config.physicsStaffAngularDamping.getF();

            final float linearStiffness = config.physicsStaffLinearStiffness.getF();
            final float linearDamping = config.physicsStaffLinearDamping.getF();

            for (final ConstraintJointAxis angularAxis : ConstraintJointAxis.ANGULAR) {
                this.constraint.setMotor(angularAxis, 0.0, angularStiffness, angularDamping, false, 0.0);
            }

            this.constraint.setMotor(ConstraintJointAxis.LINEAR_X, 0.0, linearStiffness, linearDamping, false, 0.0);
            this.constraint.setMotor(ConstraintJointAxis.LINEAR_Y, 0.0, linearStiffness, linearDamping, false, 0.0);
            this.constraint.setMotor(ConstraintJointAxis.LINEAR_Z, 0.0, linearStiffness, linearDamping, false, 0.0);
            if (SpaceDiagnostics.ENABLED) {
                double goalGap = this.localGoal.distance(this.subLevel.logicalPose().position());
                SpaceDiagnostics.recordMotionIntent(
                        this.subLevel.getUniqueId(), "PhysicsStaffDragSession", goalGap, 1.0);
            }
        }
    }

    @Inject(method = "attachConstraint", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$attachConstraint(final SubLevelPhysicsSystem physicsSystem, CallbackInfo ci) {
        ci.cancel();
    }
}
