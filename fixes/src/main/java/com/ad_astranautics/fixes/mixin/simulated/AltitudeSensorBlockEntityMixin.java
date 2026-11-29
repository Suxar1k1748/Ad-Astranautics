package com.ad_astranautics.fixes.mixin.simulated;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.JOMLConversion;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.simulated_team.simulated.content.blocks.altitude_sensor.AltitudeSensorBlockEntity;
import net.minecraft.core.Vec3i;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(value = AltitudeSensorBlockEntity.class, remap = false)
public abstract class AltitudeSensorBlockEntityMixin {

    @Inject(method = "getWorldHeight", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$crossDimensionWorldHeight(CallbackInfoReturnable<Float> cir) {
        AltitudeSensorBlockEntity self = (AltitudeSensorBlockEntity) (Object) this;
        SubLevel subLevel = Sable.HELPER.getContaining(self);
        if (subLevel != null && subLevel.getLevel() != null && subLevel.getLevel() != self.getLevel()) {
            Vector3d worldPos = subLevel.logicalPose().transformPosition(JOMLConversion.atCenterOf((Vec3i) self.getBlockPos()), new Vector3d());
            cir.setReturnValue((float) worldPos.y);
        }
    }

    @Inject(method = "toWorldHeight", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$crossDimensionToWorldHeight(float normalHeight, CallbackInfoReturnable<Float> cir) {
        AltitudeSensorBlockEntity self = (AltitudeSensorBlockEntity) (Object) this;
        SubLevel subLevel = Sable.HELPER.getContaining(self);
        if (subLevel != null && subLevel.getLevel() != null && subLevel.getLevel() != self.getLevel()) {
            Level gameplayLevel = subLevel.getLevel();
            cir.setReturnValue(Mth.map(normalHeight, 0.0f, 1.0f, (float) gameplayLevel.getMinBuildHeight(), (float) gameplayLevel.getMaxBuildHeight()));
        }
    }

    @Inject(method = "toNormalHeight", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$crossDimensionToNormalHeight(float worldHeight, CallbackInfoReturnable<Float> cir) {
        AltitudeSensorBlockEntity self = (AltitudeSensorBlockEntity) (Object) this;
        SubLevel subLevel = Sable.HELPER.getContaining(self);
        if (subLevel != null && subLevel.getLevel() != null && subLevel.getLevel() != self.getLevel()) {
            Level gameplayLevel = subLevel.getLevel();
            cir.setReturnValue(Mth.map(worldHeight, (float) gameplayLevel.getMinBuildHeight(), (float) gameplayLevel.getMaxBuildHeight(), 0.0f, 1.0f));
        }
    }

    @Inject(method = "getAirPressure", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$crossDimensionAirPressure(CallbackInfoReturnable<Double> cir) {
        AltitudeSensorBlockEntity self = (AltitudeSensorBlockEntity) (Object) this;
        SubLevel subLevel = Sable.HELPER.getContaining(self);
        if (subLevel != null && subLevel.getLevel() != null && subLevel.getLevel() != self.getLevel()) {
            Vector3d worldPos = subLevel.logicalPose().transformPosition(JOMLConversion.atCenterOf((Vec3i) self.getBlockPos()), new Vector3d());
            cir.setReturnValue(DimensionPhysicsData.getAirPressure(subLevel.getLevel(), (Vector3dc) worldPos));
        }
    }
}
