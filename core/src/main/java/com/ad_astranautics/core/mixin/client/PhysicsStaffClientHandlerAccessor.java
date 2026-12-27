package com.ad_astranautics.core.mixin.client;

import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffClientHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(value = PhysicsStaffClientHandler.class, remap = false)
public interface PhysicsStaffClientHandlerAccessor {

    @Invoker("reset")
    void ad_astranautics$reset();
}
