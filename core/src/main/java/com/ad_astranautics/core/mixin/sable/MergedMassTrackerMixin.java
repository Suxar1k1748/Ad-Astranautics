package com.ad_astranautics.core.mixin.sable;

import dev.ryanhcode.sable.api.physics.mass.MergedMassTracker;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.server.level.ServerLevel;
import org.joml.Matrix3d;
import org.joml.Matrix3dc;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Objects;

@Mixin(value = MergedMassTracker.class, remap = false)
public abstract class MergedMassTrackerMixin {

    @Shadow @Final private ServerSubLevel subLevel;
    @Shadow private Vector3d centerOfMass;
    @Shadow private Vector3d lastCenterOfMass;
    @Shadow private Matrix3d inertiaTensor;
    @Shadow private Matrix3d lastInertiaTensor;
    @Shadow private double mass;
    @Shadow private double lastMass;

    // при изменении массы сдвигаем позу в double и синхроним lastPose, чтобы сдвиг центра масс не дал паразитный импульс
    @Inject(method = "uploadData", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$cleanUploadData(CallbackInfo ci) {
        if (this.subLevel == null || this.centerOfMass == null || this.inertiaTensor == null
                || (this.mass == this.lastMass && Objects.equals(this.lastCenterOfMass, this.centerOfMass) && Objects.equals(this.lastInertiaTensor, this.inertiaTensor))) {
            return;
        }
        ci.cancel();

        if (this.lastCenterOfMass == null || this.lastInertiaTensor == null) {
            this.lastCenterOfMass = new Vector3d((Vector3dc) this.centerOfMass);
            this.lastInertiaTensor = new Matrix3d((Matrix3dc) this.inertiaTensor);
        }

        ServerLevel level = this.subLevel.getLevel();
        if (level == null) return;
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) return;
        SubLevelPhysicsSystem physicsSystem = container.physicsSystem();
        if (physicsSystem == null || physicsSystem.getPipeline() == null) return;

        Vector3d movement = this.centerOfMass.sub((Vector3dc) this.lastCenterOfMass, new Vector3d());
        Pose3d pose = this.subLevel.logicalPose();

        boolean wasStopped = this.subLevel.getLastNetworkedStopped() || this.subLevel.latestLinearVelocity.lengthSquared() < 0.001;

        if (movement.lengthSquared() > 0.0) {
            Vector3d worldShift = pose.orientation().transform(movement, new Vector3d());
            pose.position().add((Vector3dc) worldShift);
            pose.rotationPoint().set((Vector3dc) this.centerOfMass);

            // выравниваем lastPose сразу, иначе updatePose посчитает перестройку корабля за движение
            this.subLevel.updateLastPose();

            if (wasStopped) {
                this.subLevel.latestLinearVelocity.zero();
                this.subLevel.latestAngularVelocity.zero();
            }
            // сбрасываем флаг остановки, чтобы клиенты получили свежие rotationPoint и position
            this.subLevel.setLastNetworkedStopped(false);

            physicsSystem.getPipeline().teleport(this.subLevel, (Vector3dc) pose.position(), (Quaterniondc) pose.orientation());
            if (wasStopped) {
                physicsSystem.getPipeline().resetVelocity(this.subLevel);
                this.subLevel.setLastNetworkedStopped(false);
            }
        } else {
            boolean rotationPointChanged = pose.rotationPoint().distanceSquared((Vector3dc) this.centerOfMass) > 1.0e-9;
            pose.rotationPoint().set((Vector3dc) this.centerOfMass);
            if (rotationPointChanged) {
                this.subLevel.updateLastPose();
                this.subLevel.setLastNetworkedStopped(false);
            }
        }

        this.lastMass = this.mass;
        this.lastCenterOfMass.set((Vector3dc) this.centerOfMass);
        this.lastInertiaTensor.set((Matrix3dc) this.inertiaTensor);

        physicsSystem.getPipeline().onStatsChanged(this.subLevel);
    }
}
