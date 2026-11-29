package com.ad_astranautics.core.physics;

import dev.ryanhcode.sable.api.physics.constraint.ConstraintJointAxis;
import dev.ryanhcode.sable.api.physics.constraint.FixedConstraintHandle;
import dev.ryanhcode.sable.api.physics.constraint.FreeConstraintHandle;
import dev.ryanhcode.sable.api.physics.constraint.GenericConstraintHandle;
import dev.ryanhcode.sable.api.physics.constraint.RotaryConstraintHandle;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

// заглушка вместо null для констрейнтов до регистрации тела в физике, спасает от NPE в других модах
public final class NoOpConstraintHandle implements FreeConstraintHandle, FixedConstraintHandle, RotaryConstraintHandle, GenericConstraintHandle {

    private boolean valid = true;

    @Override
    public void getJointImpulses(Vector3d linear, Vector3d angular) {
        if (linear != null) linear.zero();
        if (angular != null) angular.zero();
    }

    @Override
    public void setContactsEnabled(boolean enabled) {
    }

    @Override
    public void setMotor(ConstraintJointAxis axis, double target, double stiffness, double damping, boolean isVelocity, double maxForce) {
    }

    @Override
    public void setFrame1(Vector3dc localPosition, Quaterniondc localOrientation) {
    }

    @Override
    public void setFrame2(Vector3dc localPosition, Quaterniondc localOrientation) {
    }

    @Override
    public void setLimit(ConstraintJointAxis axis, double min, double max) {
    }

    @Override
    public void lockAxes(ConstraintJointAxis... axes) {
    }

    @Override
    public void remove() {
        this.valid = false;
    }

    @Override
    public boolean isValid() {
        return this.valid;
    }
}
