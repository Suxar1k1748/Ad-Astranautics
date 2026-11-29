package com.ad_astranautics.core.util;

import com.ad_astranautics.core.config.Config;

public final class ShipAerodynamics {

    public static final double EARTH_UNIVERSAL_LINEAR_DRAG = 0.09;
    // подрезает максималку двигателей примерно до 300к бл/с, на малых скоростях не мешает
    public static final double COSMIC_QUADRATIC_DRAG = 2.5e-8;

    private ShipAerodynamics() {}

    // демпфирование на стыковочных скоростях плюс квадратичное торможение на сверхвысоких, не больше 0.5 за подшаг
    public static double computeSpaceLinearDecelFraction(double speed, double mass, double timeStep) {
        if (speed <= 1e-4 || timeStep <= 0.0) return 0.0;
        double refMass = Math.max(1.0, Config.getEngineReferenceMass());
        double safeMass = mass > 0.0 ? mass : refMass;
        double massRatio = refMass / safeMass;
        double massExponent = Config.getSpaceDragMassExponent();
        double linearMassFactor = (massExponent > 0.0)
                ? Math.clamp(Math.pow(massRatio, massExponent), 0.03, 1.25)
                : 1.0;

        double decelFraction = 0.0;
        double baseLinearDrag = Config.getSpaceLinearDrag() * linearMassFactor;
        if (baseLinearDrag > 0.0) {
            double refSpeed = Config.getSpaceDragReferenceSpeed();
            double speedExponent = Config.getSpaceDragSpeedExponent();
            double speedFactor = (speedExponent > 0.0 && refSpeed > 0.0)
                    ? 1.0 / (1.0 + Math.pow(speed / refSpeed, speedExponent))
                    : 1.0;
            decelFraction += -Math.expm1(-(baseLinearDrag * speedFactor) * timeStep);
        }

        double areaFactor = Math.clamp(Math.pow(massRatio, 1.0 / 3.0), 0.25, 1.25);
        double cosmicDecel = COSMIC_QUADRATIC_DRAG * areaFactor * speed * speed * timeStep;
        return Math.min(0.5, decelFraction + cosmicDecel / speed);
    }

    public static double computePlanetaryAeroDecel(double speed, double airPressure, double mass) {
        if (speed <= 1e-3 || airPressure <= 1e-4) return 0.0;
        double refMass = Math.max(1.0, Config.getEngineReferenceMass());
        double safeMass = mass > 0.0 ? mass : refMass;
        double massRatio = refMass / safeMass;
        double quadCoeff;
        if (safeMass < refMass) {
            // для легких кораблей калибруем так, чтобы один движок упирался в ~200 бл/с при 1 атм
            double singleEngineEarth = Math.min(50.0 * massRatio, Config.getEngineMaxAcceleration());
            double neededQuadAt200 = Math.max(4.0, singleEngineEarth - EARTH_UNIVERSAL_LINEAR_DRAG * 200.0);
            quadCoeff = neededQuadAt200 / (200.0 * 200.0);
        } else {
            quadCoeff = Config.getEarthAeroDrag() * Math.pow(massRatio, 0.35);
        }
        return airPressure * quadCoeff * speed * speed;
    }

    public static double computeTotalPlanetaryDecel(double speed, double airPressure, double universalLinearDrag, double mass) {
        return Math.max(0.0, universalLinearDrag) * speed + computePlanetaryAeroDecel(speed, airPressure, mass);
    }
}
