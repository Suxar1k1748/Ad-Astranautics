package com.ad_astranautics.fixes.mixin.simulated;

import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import com.ad_astranautics.fixes.sable.CrossDimBlockHelper;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.simulated_team.simulated.content.blocks.docking_connector.DockingConnectorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Pseudo
@Mixin(value = DockingConnectorBlockEntity.class, remap = false)
public abstract class DockingConnectorBlockEntityMixin {

    @Unique
    private static final ThreadLocal<Boolean> ad_astranautics$UNDOCKING_PARTNER = ThreadLocal.withInitial(() -> false);

    @Unique
    private DockingConnectorBlockEntity ad_astranautics$pendingPartner;

    @Inject(method = "getOtherConnector", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$crossDimensionOtherConnector(CallbackInfoReturnable<DockingConnectorBlockEntity> cir) {
        DockingConnectorBlockEntity self = (DockingConnectorBlockEntity) (Object) this;
        if (self.otherConnectorPosition == null || self.getLevel() == null) {
            return;
        }
        DockingConnectorBlockEntity partner = CrossDimBlockHelper.resolvePartnerBlockEntity(
                self, self.otherConnectorPosition, DockingConnectorBlockEntity.class);
        if (partner != null) {
            cir.setReturnValue(partner);
        }
    }

    @Redirect(
            method = "tick",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;getBlockEntity(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/entity/BlockEntity;"
            )
    )
    private BlockEntity ad_astranautics$redirectTickGetBlockEntity(Level instance, BlockPos pos) {
        DockingConnectorBlockEntity self = (DockingConnectorBlockEntity) (Object) this;
        if (self.otherConnectorPosition != null && pos.equals(self.otherConnectorPosition)) {
            DockingConnectorBlockEntity other = self.getOtherConnector();
            if (other != null) {
                return other;
            }
        }
        return instance.getBlockEntity(pos);
    }

    @Inject(method = "sable$getConnectionDependencies", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$crossDimensionConnectionDependencies(CallbackInfoReturnable<Iterable<SubLevel>> cir) {
        DockingConnectorBlockEntity self = (DockingConnectorBlockEntity) (Object) this;
        if (self.otherConnectorSubLevelId == null || self.getLevel() == null) {
            cir.setReturnValue(null);
            return;
        }

        Level effectiveLevel = CrossDimBlockHelper.resolveGameplayLevel(self);
        SubLevelContainer container = SubLevelContainer.getContainer(effectiveLevel);
        if (container != null) {
            SubLevel otherSubLevel = container.getSubLevel(self.otherConnectorSubLevelId);
            if (otherSubLevel != null) {
                cir.setReturnValue(List.of(otherSubLevel));
                return;
            }
        }

        if (self.getLevel() instanceof ServerLevel serverLevel && serverLevel.getServer() != null) {
            ServerSubLevelContainer shipContainer = ShipyardManager.getShipyardContainer(serverLevel.getServer());
            if (shipContainer != null) {
                SubLevel otherSub = shipContainer.getSubLevel(self.otherConnectorSubLevelId);
                if (otherSub != null) {
                    cir.setReturnValue(List.of(otherSub));
                }
            }
        }
    }

    @Redirect(
            method = "attachConstraints",
            at = @At(
                    value = "INVOKE",
                    target = "Ldev/ryanhcode/sable/api/sublevel/SubLevelContainer;getContainer(Lnet/minecraft/server/level/ServerLevel;)Ldev/ryanhcode/sable/api/sublevel/ServerSubLevelContainer;"
            )
    )
    private ServerSubLevelContainer ad_astranautics$redirectAttachConstraintsContainer(ServerLevel level) {
        DockingConnectorBlockEntity self = (DockingConnectorBlockEntity) (Object) this;
        Level effectiveLevel = CrossDimBlockHelper.resolveGameplayLevel(level, self.getBlockPos());
        if (effectiveLevel instanceof ServerLevel targetLevel && targetLevel != level) {
            return SubLevelContainer.getContainer(targetLevel);
        }
        return SubLevelContainer.getContainer(level);
    }

    @Inject(method = "updateState", at = @At("TAIL"))
    private void ad_astranautics$ensureUnDockedWhenUnpowered(CallbackInfo ci) {
        DockingConnectorBlockEntity self = (DockingConnectorBlockEntity) (Object) this;
        if (!self.powered && self.getLevel() != null && !self.getLevel().isClientSide) {
            boolean hasHandle = ((DockingConnectorBlockEntityAccessor) self).ad_astranautics$getConstraintHandle() != null;
            if (self.hasOtherConnector() || hasHandle) {
                self.unDock();
            }
        }
    }

    @Inject(method = "unDock", at = @At("HEAD"))
    private void ad_astranautics$capturePartnerBeforeUnDock(CallbackInfo ci) {
        DockingConnectorBlockEntity self = (DockingConnectorBlockEntity) (Object) this;
        if (!Boolean.TRUE.equals(ad_astranautics$UNDOCKING_PARTNER.get()) && self.hasOtherConnector()) {
            this.ad_astranautics$pendingPartner = self.getOtherConnector();
        } else {
            this.ad_astranautics$pendingPartner = null;
        }
    }

    @Inject(method = "unDock", at = @At("TAIL"))
    private void ad_astranautics$unDockPartnerAndRemoveConstraint(CallbackInfo ci) {
        DockingConnectorBlockEntity partner = this.ad_astranautics$pendingPartner;
        this.ad_astranautics$pendingPartner = null;
        if (partner != null && !partner.isRemoved() && partner.hasOtherConnector()) {
            boolean prev = Boolean.TRUE.equals(ad_astranautics$UNDOCKING_PARTNER.get());
            ad_astranautics$UNDOCKING_PARTNER.set(true);
            try {
                partner.unDock();
            } finally {
                ad_astranautics$UNDOCKING_PARTNER.set(prev);
            }
        }
    }
}
