package com.ad_astranautics.core.mixin.client;

import net.minecraft.client.particle.Particle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Particle.class)
public interface ParticleAccessor {
    @Accessor("x") double ad_astranautics$getX();
    @Accessor("y") double ad_astranautics$getY();
    @Accessor("z") double ad_astranautics$getZ();
    @Accessor("xo") void ad_astranautics$setXo(double v);
    @Accessor("yo") void ad_astranautics$setYo(double v);
    @Accessor("zo") void ad_astranautics$setZo(double v);
}
