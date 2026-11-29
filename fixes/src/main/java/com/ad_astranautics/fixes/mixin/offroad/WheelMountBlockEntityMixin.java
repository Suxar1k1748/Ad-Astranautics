package com.ad_astranautics.fixes.mixin.offroad;

import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.ryanhcode.offroad.content.blocks.wheel_mount.WheelMountBlockEntity;
import dev.ryanhcode.sable.ActiveSableCompanion;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.JOMLConversion;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Position;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(value = WheelMountBlockEntity.class, remap = false)
public abstract class WheelMountBlockEntityMixin {

    @WrapOperation(
            method = "computeMaxExtensionToTerrain",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;clip(Lnet/minecraft/world/level/ClipContext;)Lnet/minecraft/world/phys/BlockHitResult;"
            ),
            remap = false
    )
    private BlockHitResult ad_astranautics$crossDimensionWheelClip(
            Level levelInstance,
            ClipContext clipContext,
            Operation<BlockHitResult> original,
            @Local(argsOnly = true) Pose3dc pose
    ) {
        BlockEntity self = (BlockEntity) (Object) this;
        SubLevel subLevel = Sable.HELPER.getContaining((BlockEntity) self);
        if (subLevel != null && subLevel.getLevel() != null && (subLevel.getLevel() != self.getLevel() || ShipyardManager.isShipyardPlot(self.getBlockPos()))) {
            Level gameplayLevel = subLevel.getLevel();

            Vec3 worldStart = pose.transformPosition(clipContext.getFrom());
            Vec3 worldEnd = pose.transformPosition(clipContext.getTo());

            ClipContext worldClip = new ClipContext(
                    worldStart,
                    worldEnd,
                    ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE,
                    CollisionContext.empty()
            );
            ((ClipContextExtension) worldClip).sable$setIgnoredSubLevel(subLevel);

            return gameplayLevel.clip(worldClip);
        }
        return original.call(levelInstance, clipContext);
    }

    @WrapOperation(
            method = "computeMaxExtensionToTerrain",
            at = @At(
                    value = "INVOKE",
                    target = "Ldev/ryanhcode/sable/ActiveSableCompanion;getContaining(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/Position;)Ldev/ryanhcode/sable/sublevel/SubLevel;"
            ),
            remap = false
    )
    private SubLevel ad_astranautics$crossDimensionGetContaining(
            ActiveSableCompanion companion,
            Level level,
            Position pos,
            Operation<SubLevel> original
    ) {
        BlockEntity self = (BlockEntity) (Object) this;
        SubLevel subLevel = Sable.HELPER.getContaining((BlockEntity) self);
        if (subLevel != null && subLevel.getLevel() != null && (subLevel.getLevel() != self.getLevel() || ShipyardManager.isShipyardPlot(self.getBlockPos()))) {
            return original.call(companion, subLevel.getLevel(), pos);
        }
        return original.call(companion, level, pos);
    }

    @WrapOperation(
            method = {"sable$physicsTick", "computeMaxExtension"},
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"
            ),
            remap = false
    )
    private BlockState ad_astranautics$wrapGroundBlockState(
            Level instance,
            BlockPos pos,
            Operation<BlockState> original
    ) {
        BlockEntity self = (BlockEntity) (Object) this;
        SubLevel subLevel = Sable.HELPER.getContaining((BlockEntity) self);
        if (subLevel != null && subLevel.getLevel() != null && (subLevel.getLevel() != self.getLevel() || ShipyardManager.isShipyardPlot(self.getBlockPos()))) {
            return subLevel.getLevel().getBlockState(pos);
        }
        return original.call(instance, pos);
    }

    @WrapOperation(
            method = {"sable$physicsTick", "tick"},
            at = @At(
                    value = "INVOKE",
                    target = "Ldev/ryanhcode/sable/ActiveSableCompanion;getVelocity(Lnet/minecraft/world/level/Level;Lorg/joml/Vector3d;)Lorg/joml/Vector3d;"
            ),
            remap = false
    )
    private Vector3d ad_astranautics$wrapGroundVelocity(
            ActiveSableCompanion companion,
            Level level,
            Vector3d pos,
            Operation<Vector3d> original
    ) {
        BlockEntity self = (BlockEntity) (Object) this;
        SubLevel subLevel = Sable.HELPER.getContaining((BlockEntity) self);
        if (subLevel != null && subLevel.getLevel() != null && (subLevel.getLevel() != self.getLevel() || ShipyardManager.isShipyardPlot(self.getBlockPos()))) {
            return original.call(companion, subLevel.getLevel(), pos);
        }
        return original.call(companion, level, pos);
    }
}
