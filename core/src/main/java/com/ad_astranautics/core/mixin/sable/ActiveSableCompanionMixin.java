package com.ad_astranautics.core.mixin.sable;

import com.ad_astranautics.core.sable.bridge.ShipSeatExtension;
import com.ad_astranautics.core.sable.bridge.SubLevelContainerBridge;
import dev.ryanhcode.sable.ActiveSableCompanion;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.UUID;

@Mixin(value = ActiveSableCompanion.class, remap = false)
public abstract class ActiveSableCompanionMixin {

    // сидячие в кресле уже в мировых координатах, поэтому getVehicleSubLevel ищет субуровень корабля через привязку кресла
    @Inject(method = "getEyePositionInterpolated", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$getEyePositionInterpolated(Entity entity, float partialTicks, CallbackInfoReturnable<Vec3> cir) {
        if (entity != null && entity.getVehicle() instanceof ShipSeatExtension seat && seat.ad_astranautics$isBoundToShip()) {
            cir.setReturnValue(entity.getEyePosition(partialTicks));
        }
    }

    @Inject(method = "getVehicleSubLevel(Lnet/minecraft/world/entity/Entity;)Ldev/ryanhcode/sable/sublevel/SubLevel;", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$getVehicleSubLevel(Entity entity, CallbackInfoReturnable<SubLevel> cir) {
        if (entity != null && entity.getVehicle() instanceof ShipSeatExtension seat && seat.ad_astranautics$isBoundToShip()) {
            UUID shipUuid = seat.ad_astranautics$getShipUuid();
            if (shipUuid != null) {
                if (entity.level().isClientSide()) {
                    SubLevelContainer container = SubLevelContainer.getContainer(entity.level());
                    if (container instanceof SubLevelContainerBridge bridge) {
                        cir.setReturnValue(bridge.ad_astranautics$getSubLevel(shipUuid));
                        return;
                    }
                } else {
                    ServerSubLevel ssl = (ServerSubLevel) seat.ad_astranautics$getSubLevel();
                    if (ssl == null) {
                        SubLevelContainer c = SubLevelContainer.getContainer(entity.level());
                        if (c instanceof SubLevelContainerBridge bridge) {
                            ssl = (ServerSubLevel) bridge.ad_astranautics$getSubLevel(shipUuid);
                        }
                    }
                    if (ssl != null) {
                        cir.setReturnValue(ssl);
                        return;
                    }
                }
            }
        }
    }
}
