package com.ad_astranautics.core.mixin.client;

import dev.ryanhcode.sable.mixinterface.particle.ParticleExtension;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleOptions;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ParticleEngine.class)
public class ParticleEngineMixin {

    // на нулевом тике Sable ставит xo/yo/zo по logicalPose вместо lastPose
    // откатываем прошлую позицию в lastPose чтобы частица не прыгала вперед корабля
    @Inject(method = "createParticle", at = @At("RETURN"))
    private void ad_astranautics$alignSubLevelParticleOldPos(
            ParticleOptions particleData,
            double x, double y, double z,
            double xSpeed, double ySpeed, double zSpeed,
            CallbackInfoReturnable<Particle> cir
    ) {
        Particle particle = cir.getReturnValue();
        if (particle instanceof ParticleExtension ext
                && ext.sable$getTrackingSubLevel() instanceof ClientSubLevel csl
                && csl.lastPose() != null
                && csl.logicalPose() != null) {
            ParticleAccessor acc = (ParticleAccessor) particle;
            Vector3d plotPos = csl.logicalPose().transformPositionInverse(
                    new Vector3d(acc.ad_astranautics$getX(), acc.ad_astranautics$getY(), acc.ad_astranautics$getZ())
            );
            Vector3d prevWorldPos = csl.lastPose().transformPosition(plotPos, new Vector3d());
            acc.ad_astranautics$setXo(prevWorldPos.x);
            acc.ad_astranautics$setYo(prevWorldPos.y);
            acc.ad_astranautics$setZo(prevWorldPos.z);
        }
    }
}
