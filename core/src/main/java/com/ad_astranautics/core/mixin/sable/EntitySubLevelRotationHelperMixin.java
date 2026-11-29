// Entity orientation interpolation adapted from Sable EntitySubLevelRotationHelper
// Copyright ryanhcode, PolyForm Shield License 1.0.0, see NOTICE.md
package com.ad_astranautics.core.mixin.sable;

import com.ad_astranautics.core.sable.bridge.ShipSeatExtension;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.mixinhelpers.camera.camera_rotation.EntitySubLevelRotationHelper;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.joml.Quaterniond;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.Function;

@Mixin(value = EntitySubLevelRotationHelper.class, remap = false)
public abstract class EntitySubLevelRotationHelperMixin {

    // отключаем поворот от Sable для сидящих в кресле, иначе двойная трансформация
    @Inject(method = "getSubLevelInheritedOrientation", at = @At("HEAD"), cancellable = true)
    private static void ad_astranautics$seatOrientation(Entity cameraEntity, Function<SubLevel, Pose3dc> poseProvider,
            EntitySubLevelRotationHelper.Type type, CallbackInfoReturnable<Quaterniond> cir) {
        if (cameraEntity == null)
            return;

        if (cameraEntity.level().isClientSide() && type == EntitySubLevelRotationHelper.Type.CAMERA
                && cameraEntity instanceof Player player && player.isLocalPlayer()) {
            if (!EntitySubLevelRotationHelper.shouldCameraRotate()) {
                return;
            }
        }

        Entity vehicle = cameraEntity.getVehicle();
        if (vehicle instanceof ShipSeatExtension seat && seat.ad_astranautics$isBoundToShip()) {
            cir.setReturnValue(null);
        }
    }
}
