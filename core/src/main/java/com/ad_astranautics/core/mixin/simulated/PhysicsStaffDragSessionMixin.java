package com.ad_astranautics.core.mixin.simulated;

import com.ad_astranautics.core.physics.SpacePhysicsManager;
import com.ad_astranautics.core.util.PhysicsStaffTracker;
import com.ad_astranautics.core.util.SpaceUtil;
import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.physics.constraint.ConstraintJointAxis;
import dev.ryanhcode.sable.api.physics.constraint.FreeConstraintConfiguration;
import dev.ryanhcode.sable.api.physics.constraint.PhysicsConstraintHandle;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.JOMLConversion;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.simulated_team.simulated.config.server.physics.SimPhysics;
import dev.simulated_team.simulated.service.SimConfigService;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.UUID;

@Mixin(targets = "dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler$DragSession", remap = false)
public abstract class PhysicsStaffDragSessionMixin {

    @Unique private static final double ad_astranautics$MAX_SPACE_THROW_SPEED = 120.0;
    @Unique private static final double ad_astranautics$MAX_SPACE_THROW_ANGULAR = 8.0;

    @Shadow @Final private UUID playerUUID;
    @Shadow @Final private Vector3d plotAnchor;
    @Shadow @Final private Vector3d playerRelativeGoal;
    @Shadow @Final private Vector3d localGoal;
    @Shadow @Final private Quaterniond orientation;
    @Shadow @Final private ServerSubLevel subLevel;
    @Shadow private PhysicsConstraintHandle constraint;

    @Inject(method = "physicsTick", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$trackAndAnchorAtWorldGoal(SubLevelPhysicsSystem physicsSystem, CallbackInfo ci) {
        if (this.subLevel == null) {
            return;
        }
        ServerLevel level = this.subLevel.getLevel();
        if (this.subLevel.isRemoved() || level == null) {
            PhysicsStaffTracker.untrack(this.subLevel.getUniqueId());
            if (this.constraint != null) {
                this.constraint.remove();
                this.constraint = null;
            }
            ci.cancel();
            return;
        }

        Player player = level.getPlayerByUUID(this.playerUUID);
        if (player == null || player.level() != level) {
            PhysicsStaffTracker.untrack(this.subLevel.getUniqueId());
            if (this.constraint != null) {
                this.constraint.remove();
                this.constraint = null;
            }
            ci.cancel();
            return;
        }

        PhysicsStaffTracker.track(this.subLevel.getUniqueId());
        ci.cancel();

        if (this.constraint != null) {
            this.constraint.remove();
            this.constraint = null;
        }

        Quaterniond safeOrientation = ad_astranautics$normalizeSafe(this.orientation);

        double pt = physicsSystem.getPartialPhysicsTick();
        double eyeX = Mth.lerp(pt, player.xOld, player.getX());
        double eyeY = Mth.lerp(pt, player.yOld, player.getY()) + player.getEyeHeight();
        double eyeZ = Mth.lerp(pt, player.zOld, player.getZ());
        Vector3d worldGoal = new Vector3d(this.playerRelativeGoal).add(eyeX, eyeY, eyeZ);

        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        // якорим joint в worldGoal вместо (0,0,0), иначе поворот умножит миллионные координаты на float-кватернион
        boolean anchoredAtWorldGoal = container == null || !container.inBounds(worldGoal);

        PhysicsPipeline pipeline = physicsSystem.getPipeline();
        Vector3dc pos1 = anchoredAtWorldGoal ? worldGoal : JOMLConversion.ZERO;
        this.constraint = pipeline.addConstraint(null, this.subLevel, new FreeConstraintConfiguration(pos1, this.plotAnchor, safeOrientation));

        if (this.constraint == null || !this.constraint.isValid()) {
            return;
        }

        SimPhysics phys = SimConfigService.INSTANCE.server().physics;
        float angStiffness = phys.physicsStaffAngularStiffness.getF();
        float angDamping = phys.physicsStaffAngularDamping.getF();
        float linStiffness = phys.physicsStaffLinearStiffness.getF();
        float linDamping = phys.physicsStaffLinearDamping.getF();

        for (ConstraintJointAxis axis : ConstraintJointAxis.ANGULAR) {
            this.constraint.setMotor(axis, 0.0, angStiffness, angDamping, false, 0.0);
        }

        if (anchoredAtWorldGoal) {
            this.localGoal.set(worldGoal);
            this.constraint.setMotor(ConstraintJointAxis.LINEAR_X, 0.0, linStiffness, linDamping, false, 0.0);
            this.constraint.setMotor(ConstraintJointAxis.LINEAR_Y, 0.0, linStiffness, linDamping, false, 0.0);
            this.constraint.setMotor(ConstraintJointAxis.LINEAR_Z, 0.0, linStiffness, linDamping, false, 0.0);
        } else {
            this.localGoal.set(worldGoal);
            safeOrientation.transformInverse(this.localGoal);
            this.constraint.setMotor(ConstraintJointAxis.LINEAR_X, this.localGoal.x, linStiffness, linDamping, false, 0.0);
            this.constraint.setMotor(ConstraintJointAxis.LINEAR_Y, this.localGoal.y, linStiffness, linDamping, false, 0.0);
            this.constraint.setMotor(ConstraintJointAxis.LINEAR_Z, this.localGoal.z, linStiffness, linDamping, false, 0.0);
        }
    }

    @Inject(method = "onRemoved", at = @At("HEAD"))
    private void ad_astranautics$untrackOnRemoved(CallbackInfo ci) {
        if (this.subLevel != null) {
            PhysicsStaffTracker.untrack(this.subLevel.getUniqueId());
            if (!this.subLevel.isRemoved() && SpaceUtil.isSpaceLevel(this.subLevel.getLevel())) {
                Vector3d lin = SpacePhysicsManager.getInstance().getLinearVelocity(this.subLevel);
                Vector3d ang = SpacePhysicsManager.getInstance().getAngularVelocity(this.subLevel);
                Vector3d clampedLin = null;
                Vector3d clampedAng = null;
                double linLen = lin.length();
                if (Double.isFinite(linLen) && linLen > ad_astranautics$MAX_SPACE_THROW_SPEED) {
                    clampedLin = lin.mul(ad_astranautics$MAX_SPACE_THROW_SPEED / linLen);
                }
                double angLen = ang.length();
                if (Double.isFinite(angLen) && angLen > ad_astranautics$MAX_SPACE_THROW_ANGULAR) {
                    clampedAng = ang.mul(ad_astranautics$MAX_SPACE_THROW_ANGULAR / angLen);
                }
                if (clampedLin != null || clampedAng != null) {
                    SpacePhysicsManager.getInstance().setVelocities(this.subLevel, clampedLin, clampedAng);
                }
            }
        }
    }

    @Unique
    private static Quaterniond ad_astranautics$normalizeSafe(@Nullable Quaterniondc q) {
        if (q == null) {
            return new Quaterniond();
        }
        double lenSq = q.lengthSquared();
        if (!Double.isFinite(lenSq) || lenSq <= 1e-12) {
            return new Quaterniond();
        }
        return new Quaterniond(q).normalize();
    }
}
