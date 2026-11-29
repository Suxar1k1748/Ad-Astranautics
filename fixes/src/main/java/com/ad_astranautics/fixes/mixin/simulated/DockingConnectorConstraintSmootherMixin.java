package com.ad_astranautics.fixes.mixin.simulated;

import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.PhysicsPipelineBody;
import dev.ryanhcode.sable.api.physics.constraint.FixedConstraintConfiguration;
import dev.ryanhcode.sable.api.physics.constraint.FixedConstraintHandle;
import dev.ryanhcode.sable.api.physics.constraint.PhysicsConstraintConfiguration;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.JOMLConversion;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.simulated_team.simulated.content.blocks.docking_connector.DockingConnectorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Position;
import net.minecraft.core.Vec3i;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.ad_astranautics.core.util.SafeLog;
import com.ad_astranautics.core.util.SpaceUtil;

@Pseudo
@Mixin(targets = "dev.simulated_team.simulated.content.blocks.docking_connector.DockingConnectorBlockEntity$ConstraintSmoother", remap = false)
public abstract class DockingConnectorConstraintSmootherMixin {

    @Shadow public abstract BlockPos otherConnectorPos();
    @Shadow public abstract Quaterniond targetRelativeOrientation();
    @Shadow public abstract Vector3d initialRelativePosition();
    @Shadow public abstract Quaterniond initialRelativeOrientation();

    @Inject(method = "step", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$crossDimensionStep(
            ServerSubLevelContainer ignoredContainer,
            DockingConnectorBlockEntity connector,
            double lerpFactor,
            CallbackInfo ci
    ) {
        if (connector == null || connector.getLevel() == null) return;
        DockingConnectorBlockEntity other = connector.getOtherConnector();
        if (other == null) return;

        BlockPos pos = connector.getBlockPos();
        BlockPos otherPos = this.otherConnectorPos();

        ServerSubLevel thisSubLevel = ShipyardManager.resolveAnySubLevel(connector.getLevel(), pos) instanceof ServerSubLevel ssl ? ssl : null;
        ServerSubLevel otherSubLevel = ShipyardManager.resolveAnySubLevel(other.getLevel(), otherPos) instanceof ServerSubLevel ssl ? ssl : null;

        if (thisSubLevel == null) return;

        ServerLevel effectivePhysicsLevel = (thisSubLevel.getLevel() instanceof ServerLevel sl) ? sl : (ServerLevel) connector.getLevel();
        ServerSubLevelContainer physicsContainer = SubLevelContainer.getContainer(effectivePhysicsLevel);
        if (physicsContainer == null) return;

        Vector3d anchorPos = JOMLConversion.toJOML((Position) connector.getTipPosition());
        Vector3d otherAnchorPos = JOMLConversion.toJOML((Position) other.getTipPosition());
        Vector3d otherTipPos = new Vector3d(otherAnchorPos);
        double rotationLerpFactor = Mth.clamp(lerpFactor * 2.0, 0.0, 1.0);

        DockingConnectorBlockEntityAccessor accessor = (DockingConnectorBlockEntityAccessor) connector;
        FixedConstraintHandle existingHandle = accessor.ad_astranautics$getConstraintHandle();
        if (existingHandle != null) {
            existingHandle.remove();
            accessor.ad_astranautics$setConstraintHandle(null);
        }

        otherAnchorPos.fma(1.0 - lerpFactor, (Vector3dc) this.initialRelativePosition());
        FixedConstraintConfiguration constraint = new FixedConstraintConfiguration(
                (Vector3dc) anchorPos,
                (Vector3dc) otherAnchorPos,
                (Quaterniondc) this.initialRelativeOrientation().slerp(
                        (Quaterniondc) this.targetRelativeOrientation(),
                        rotationLerpFactor,
                        new Quaterniond()
                )
        );

        FixedConstraintHandle newHandle = (FixedConstraintHandle) physicsContainer.physicsSystem().getPipeline().addConstraint(
                (PhysicsPipelineBody) thisSubLevel,
                (PhysicsPipelineBody) otherSubLevel,
                (PhysicsConstraintConfiguration) constraint
        );
        accessor.ad_astranautics$setConstraintHandle(newHandle);

        if (otherSubLevel != null && SpaceUtil.isSpaceLevel(effectivePhysicsLevel)) {
            Vector3d thisWorldTip = thisSubLevel.logicalPose().transformPosition(anchorPos, new Vector3d());
            Vector3d otherWorldTip = otherSubLevel.logicalPose().transformPosition(otherTipPos, new Vector3d());
            Vector3d delta = thisWorldTip.sub(otherWorldTip, new Vector3d());
            double mass = (otherSubLevel.getMassTracker() != null && otherSubLevel.getMassTracker().getMass() > 0.0)
                    ? otherSubLevel.getMassTracker().getMass() : 1000.0;
            try {
                physicsContainer.physicsSystem().getPipeline().applyImpulse(
                        (PhysicsPipelineBody) otherSubLevel,
                        otherTipPos,
                        delta.mul(mass * 2.0 * Math.max(0.1, lerpFactor))
                );
            } catch (RuntimeException e) {
                SafeLog.caught("DockingConnectorConstraintSmoother.impulse", e);
            }
        }

        ci.cancel();
    }
}
