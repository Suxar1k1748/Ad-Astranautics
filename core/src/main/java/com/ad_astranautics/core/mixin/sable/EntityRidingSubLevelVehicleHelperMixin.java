package com.ad_astranautics.core.mixin.sable;

import com.ad_astranautics.core.sable.bridge.ShipSeatExtension;
import dev.ryanhcode.sable.mixinhelpers.entity.entity_riding_sub_level_vehicle.EntityRidingSubLevelVehicleHelper;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// сиденья уже в мировых координатах, если прогнать через матрицу Sable координаты улетят в NaN и снесет плот
@Mixin(value = EntityRidingSubLevelVehicleHelper.class, remap = false)
public abstract class EntityRidingSubLevelVehicleHelperMixin {

    @Inject(method = "kickRidingEntity(Lnet/minecraft/world/entity/Entity;Ldev/ryanhcode/sable/sublevel/SubLevel;)Lnet/minecraft/world/phys/Vec3;", at = @At("HEAD"), cancellable = true)
    private static void ad_astranautics$suppressKickForSeated(Entity entity, SubLevel subLevel,
            CallbackInfoReturnable<Vec3> cir) {
        if (entity != null) {
            Entity vehicle = entity.getVehicle();
            if (vehicle instanceof ShipSeatExtension seat && seat.ad_astranautics$isBoundToShip()) {
                cir.setReturnValue(entity.position());
                return;
            }
            if (entity instanceof ShipSeatExtension seat && seat.ad_astranautics$isBoundToShip()) {
                cir.setReturnValue(entity.position());
                return;
            }
        }
    }

    @Inject(method = "kickRidingEntity(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Ldev/ryanhcode/sable/sublevel/SubLevel;)Lnet/minecraft/world/phys/Vec3;", at = @At("HEAD"), cancellable = true)
    private static void ad_astranautics$suppressKickForSeatedPos(Entity entity, Vec3 position, SubLevel subLevel,
            CallbackInfoReturnable<Vec3> cir) {
        if (entity != null) {
            Entity vehicle = entity.getVehicle();
            if (vehicle instanceof ShipSeatExtension seat && seat.ad_astranautics$isBoundToShip()) {
                cir.setReturnValue(position != null ? position : entity.position());
                return;
            }
            if (entity instanceof ShipSeatExtension seat && seat.ad_astranautics$isBoundToShip()) {
                cir.setReturnValue(position != null ? position : entity.position());
                return;
            }
        }
    }
}
