package com.ad_astranautics.fixes.mixin.createaddition;

import com.ad_astranautics.core.sable.teleport.ShipDimensionTeleporter;
import com.ad_astranautics.fixes.createaddition.CreateAdditionCompatHelper;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.server.level.ServerLevel;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Collection;

@Mixin(value = ShipDimensionTeleporter.class, remap = false)
public abstract class ShipDimensionTeleporterCreateAdditionMixin {

    @Inject(method = "executeSeamlessMigration", at = @At("RETURN"))
    private static void ad_astranautics$migrateWireGraphAfterTeleport(
            Collection<ServerSubLevel> compoundSubLevels,
            ServerSubLevelContainer sourceContainer,
            ServerSubLevelContainer destinationContainer,
            Vector3d center,
            Vector3d targetPosition,
            Quaterniondc deltaRotation,
            CallbackInfo ci
    ) {
        ServerLevel destLevel = destinationContainer != null ? destinationContainer.getLevel() : null;
        if (destLevel == null || compoundSubLevels == null) {
            return;
        }
        for (ServerSubLevel subLevel : compoundSubLevels) {
            if (subLevel != null && !subLevel.isRemoved()) {
                CreateAdditionCompatHelper.migrateShipWireGraph(subLevel, destLevel);
            }
        }
    }
}
