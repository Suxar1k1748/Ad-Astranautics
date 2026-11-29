package com.ad_astranautics.core.mixin.sable;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ryanhcode.sable.api.physics.mass.MassTracker;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.serialization.SubLevelSerializer;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;

@Mixin(value = SubLevelSerializer.class, remap = false)
public abstract class SubLevelSerializerMixin {

    // плоты верфи далеко от нуля, так что CoM ближе 1000 в квадрате значит мусор, подставляем rotationPoint или центр плота
    @WrapOperation(
            method = "serialize",
            at = @At(
                    value = "INVOKE",
                    target = "Ldev/ryanhcode/sable/api/physics/mass/MassTracker;getCenterOfMass()Lorg/joml/Vector3dc;"
            )
    )
    private static Vector3dc ad_astranautics$nullSafeCenterOfMass(MassTracker instance, Operation<Vector3dc> original, ServerSubLevel subLevel, List<UUID> dependencies) {
        Vector3dc com = original.call(instance);
        if (com == null || com.lengthSquared() < 1000.0) {
            if (subLevel.logicalPose().rotationPoint().lengthSquared() >= 1000.0) {
                return new Vector3d(subLevel.logicalPose().rotationPoint());
            }
            if (subLevel.getPlot() != null && subLevel.getPlot().getCenterBlock() != null) {
                BlockPos cb = subLevel.getPlot().getCenterBlock();
                return new Vector3d(cb.getX() + 0.5, cb.getY() + 0.5, cb.getZ() + 0.5);
            }
        }
        return com;
    }
}
