package com.ad_astranautics.fixes.mixin.adastra;

import com.ad_astranautics.core.orbit.OrbitManager;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension;
import dev.ryanhcode.sable.sublevel.SubLevel;
import earth.terrarium.adastra.common.blockentities.machines.SolarPanelBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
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
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.ad_astranautics.core.util.SpaceUtil;
import earth.terrarium.adastra.common.blockentities.base.ContainerMachineBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;

@Mixin(SolarPanelBlockEntity.class)
public abstract class SolarPanelBlockEntityMixin extends BlockEntity {

    @Unique
    private static final double AD_ASTRANAUTICS$OCCLUSION_TRACE_DISTANCE = 64.0;

    public SolarPanelBlockEntityMixin(BlockEntityType<?> type, BlockPos pos, BlockState blockState) {
        super(type, pos, blockState);
    }

    @Shadow public abstract void distributeToChargeSlots();
    @Shadow public abstract void generateEnergy(long generationRate);

    @Inject(method = "serverTick", at = @At("HEAD"), cancellable = true, remap = false)
    private void spaceServerTick(ServerLevel level, long time, BlockState state, BlockPos pos, CallbackInfo ci) {
        SubLevelAccess myShip = Sable.HELPER.getContaining(this);
        Level effectiveLevel = level;
        if (myShip instanceof SubLevel subLevel) {
            effectiveLevel = subLevel.getLevel();
        }

        if (effectiveLevel == null || !SpaceUtil.isSpaceLevel(effectiveLevel)) {
            return;
        }
        ci.cancel();

        if (!((ContainerMachineBlockEntity) (Object) this).canFunction()) return;

        Vec3 localStart = Vec3.atCenterOf(pos);
        Vec3 globalStart = myShip != null ? myShip.logicalPose().transformPosition(localStart) : localStart;

        long totalEnergy = 0;

        for (OrbitManager.Planet sun : OrbitManager.getPlanets()) {
            if (!sun.isStar) continue;

            double maxRange = sun.name.equals("sun") ? 25000000.0 : 6000000.0;
            Vec3 sunPos = new Vec3(sun.x, sun.surfaceY, sun.z);
            Vec3 toSun = sunPos.subtract(globalStart);
            double dist = toSun.length();

            if (dist <= maxRange && dist > 1.0e-3 && !ad_astranautics$isStarOccluded(level, effectiveLevel, myShip, pos, localStart, globalStart, toSun.scale(1.0 / dist))) {
                totalEnergy += 32;
            }
        }

        if (totalEnergy > 0) {
            generateEnergy(totalEnergy);
        }

        distributeToChargeSlots();
    }

    @Unique
    private boolean ad_astranautics$isStarOccluded(
            ServerLevel blockLevel,
            Level effectiveLevel,
            SubLevelAccess myShip,
            BlockPos panelPos,
            Vec3 localStart,
            Vec3 globalStart,
            Vec3 globalDir
    ) {
        if (myShip != null) {
            Vector3d localDirJ = myShip.logicalPose().orientation().transformInverse(new Vector3d(globalDir.x, globalDir.y, globalDir.z), new Vector3d());
            Vec3 localDir = new Vec3(localDirJ.x, localDirJ.y, localDirJ.z);
            ClipContext localCtx = new ClipContext(
                    localStart.add(localDir.scale(0.55)),
                    localStart.add(localDir.scale(AD_ASTRANAUTICS$OCCLUSION_TRACE_DISTANCE)),
                    ClipContext.Block.VISUAL,
                    ClipContext.Fluid.NONE,
                    CollisionContext.empty()
            );
            BlockHitResult localHit = blockLevel.clip(localCtx);
            if (localHit.getType() != HitResult.Type.MISS && !panelPos.equals(localHit.getBlockPos())) {
                return true;
            }
        }

        ClipContext worldCtx = new ClipContext(
                globalStart.add(globalDir.scale(0.55)),
                globalStart.add(globalDir.scale(AD_ASTRANAUTICS$OCCLUSION_TRACE_DISTANCE)),
                ClipContext.Block.VISUAL,
                ClipContext.Fluid.NONE,
                CollisionContext.empty()
        );
        if (myShip instanceof SubLevel sl) {
            ((ClipContextExtension) worldCtx).sable$setIgnoredSubLevel(sl);
        }
        BlockHitResult worldHit = effectiveLevel.clip(worldCtx);
        return worldHit.getType() != HitResult.Type.MISS && (myShip != null || !panelPos.equals(worldHit.getBlockPos()));
    }
}
