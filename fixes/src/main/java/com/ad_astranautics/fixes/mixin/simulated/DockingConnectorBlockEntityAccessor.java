package com.ad_astranautics.fixes.mixin.simulated;

import dev.ryanhcode.sable.api.physics.constraint.FixedConstraintHandle;
import dev.simulated_team.simulated.content.blocks.docking_connector.DockingConnectorBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

@Pseudo
@Mixin(value = DockingConnectorBlockEntity.class, remap = false)
public interface DockingConnectorBlockEntityAccessor {

    @Accessor("constraintHandle")
    FixedConstraintHandle ad_astranautics$getConstraintHandle();

    @Accessor("constraintHandle")
    void ad_astranautics$setConstraintHandle(FixedConstraintHandle handle);
}
