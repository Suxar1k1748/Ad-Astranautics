package com.ad_astranautics.core.mixin.sable;

import com.ad_astranautics.core.sable.ShipVolumeTracker;
import com.ad_astranautics.core.util.SpaceUtil;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.ryanhcode.sable.ActiveSableCompanion;
import dev.ryanhcode.sable.api.math.LevelReusedVectors;
import dev.ryanhcode.sable.api.math.OrientedBoundingBox3d;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.entity_collision.SubLevelEntityCollision;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import it.unimi.dsi.fastutil.objects.ObjectSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = SubLevelEntityCollision.class, remap = false)
public abstract class SubLevelEntityCollisionMixin {

    @Inject(method = "collide", at = @At("HEAD"), cancellable = true)
    private static void ad_astranautics$attachShipVolumeBeforeCollide(
            Entity entity,
            Vec3 collisionMotionMoj,
            Vec3 velocityMotionMoj,
            LevelReusedVectors sink,
            CallbackInfoReturnable<SubLevelEntityCollision.CollisionInfo> cir
    ) {
        if (entity == null || !SpaceUtil.isSpaceLevel(entity.level())) {
            return;
        }
        ShipVolumeTracker.prepareBeforeCollide(entity);
        SubLevelEntityCollision.CollisionInfo localInfo =
                ShipVolumeTracker.tryCollideInLocalSpace(entity, collisionMotionMoj, sink);
        if (localInfo != null) {
            cir.setReturnValue(localInfo);
        }
    }

    @WrapOperation(
            method = "collide",
            at = @At(
                    value = "INVOKE",
                    target = "Ldev/ryanhcode/sable/ActiveSableCompanion;getAllIntersecting(Lnet/minecraft/world/level/Level;Ldev/ryanhcode/sable/companion/math/BoundingBox3dc;)Ljava/lang/Iterable;"
            )
    )
    private static Iterable<SubLevel> ad_astranautics$includeSweptShips(
            ActiveSableCompanion companion,
            Level level,
            BoundingBox3dc considerationBounds,
            Operation<Iterable<SubLevel>> original
    ) {
        Iterable<SubLevel> base = original.call(companion, level, considerationBounds);
        if (!SpaceUtil.isSpaceLevel(level)) {
            return base;
        }
        ObjectOpenHashSet<SubLevel> expanded = new ObjectOpenHashSet<>();
        for (SubLevel s : base) {
            if (s != null) {
                expanded.add(s);
            }
        }
        ShipVolumeTracker.expandIntersectingSubLevels(level, considerationBounds, expanded);
        return expanded;
    }

    @WrapOperation(
            method = "collide",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/core/BlockPos;betweenClosed(Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/BlockPos;)Ljava/lang/Iterable;"
            )
    )
    private static Iterable<BlockPos> ad_astranautics$clampSubLevelBlockScan(
            BlockPos min,
            BlockPos max,
            Operation<Iterable<BlockPos>> original,
            @Local(argsOnly = true) Entity entity
    ) {
        if (entity == null || !SpaceUtil.isSpaceLevel(entity.level())) {
            return original.call(min, max);
        }
        Iterable<BlockPos> clamped = ShipVolumeTracker.clampSubLevelCollisionBlocks(entity, min, max);
        return clamped != null ? clamped : original.call(min, max);
    }

    @ModifyVariable(
            method = "collide",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/Entity;position()Lnet/minecraft/world/phys/Vec3;",
                    ordinal = 1
            ),
            index = 18
    )
    private static int ad_astranautics$adaptiveSubsteps(
            int substeps,
            @Local(argsOnly = true) Entity entity,
            @Local(argsOnly = true, ordinal = 0) Vec3 collisionMotionMoj,
            @Local(ordinal = 0) ObjectSet<SubLevel> intersecting
    ) {
        if (entity == null || !SpaceUtil.isSpaceLevel(entity.level())) {
            return substeps;
        }
        return ShipVolumeTracker.computeAdaptiveSubsteps(entity, intersecting, collisionMotionMoj, substeps);
    }

    // исправляем дрейф localBounds на быстрых кораблях: расширяем контекстный бокс до текущей позиции сущности на подшаге
    @WrapOperation(
            method = "collide",
            at = @At(
                    value = "INVOKE",
                    target = "Ldev/ryanhcode/sable/companion/math/BoundingBox3d;set(Ldev/ryanhcode/sable/companion/math/BoundingBox3dc;)Ldev/ryanhcode/sable/companion/math/BoundingBox3d;",
                    ordinal = 1
            )
    )
    private static BoundingBox3d ad_astranautics$includeSubstepEntityBounds(
            BoundingBox3d rotatedContextBounds,
            BoundingBox3dc fullContextBounds,
            Operation<BoundingBox3d> original,
            @Local(argsOnly = true) Entity entity,
            @Local(ordinal = 0) OrientedBoundingBox3d entityBoundsOBB
    ) {
        BoundingBox3d res = original.call(rotatedContextBounds, fullContextBounds);
        if (entity != null && SpaceUtil.isSpaceLevel(entity.level()) && entityBoundsOBB != null) {
            Vector3d obbPos = entityBoundsOBB.getPosition();
            ShipVolumeTracker.expandSubstepContextBounds(entity, res, new Vec3(obbPos.x, obbPos.y, obbPos.z));
        }
        return res;
    }

    @Inject(method = "collide", at = @At("RETURN"))
    private static void ad_astranautics$preserveShipVolumeTracking(
            Entity entity,
            Vec3 collisionMotionMoj,
            Vec3 velocityMotionMoj,
            LevelReusedVectors sink,
            CallbackInfoReturnable<SubLevelEntityCollision.CollisionInfo> cir
    ) {
        if (entity != null && SpaceUtil.isSpaceLevel(entity.level())) {
            ShipVolumeTracker.reconcilePostCollide(entity, cir.getReturnValue());
        }
    }
}
