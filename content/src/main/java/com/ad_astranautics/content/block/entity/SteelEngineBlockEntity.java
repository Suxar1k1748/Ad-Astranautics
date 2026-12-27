package com.ad_astranautics.content.block.entity;

import com.ad_astranautics.content.ModBlocks.SteelEngineBlock;
import com.ad_astranautics.core.config.Config;
import com.ad_astranautics.core.orbit.OrbitalMechanics;
import com.ad_astranautics.core.sable.plot.PlotLifecycleHelper;
import com.ad_astranautics.core.util.SpaceUtil;
import com.google.common.collect.ImmutableList;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBoard;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsFormatter;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import earth.terrarium.adastra.common.registry.ModFluids;
import net.createmod.catnip.math.VecHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.List;
import com.ad_astranautics.content.client.SteelEngineClientHelper;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.neoforged.fml.loading.FMLEnvironment;
import org.joml.Vector3dc;

public class SteelEngineBlockEntity extends SmartBlockEntity {

    public static final int TANK_CAPACITY = 3000;
    public static final int SPEED_STEP = 5;
    public static final int FINE_SPEED_NOTCH_MAX = 40;
    public static final int COARSE_SPEED_STEP = 50;
    public static final int MIN_SPEED_NOTCH = 1;
    public static final int MID_SPEED_NOTCH = 50;
    public static final int MAX_SPEED_NOTCH = 100;
    public static final int DEFAULT_SPEED_NOTCH = MAX_SPEED_NOTCH;
    public static final int UNLIMITED_SPEED_BPS = Integer.MAX_VALUE;

    public static final double[] SPEED_TABLE = new double[] {
        0.0, 13.0, 27.0, 40.0, 53.0, 67.0, 80.0, 93.0,
        107.0, 120.0, 133.0, 147.0, 160.0, 173.0, 187.0, 200.0
    };

    public static final double[] FUEL_RATES = new double[] {
        0.00, 0.04, 0.18, 0.40, 0.71, 1.11, 1.60, 2.18,
        2.84, 3.60, 4.44, 5.38, 6.40, 7.51, 8.71, 10.00
    };

    public static final float MAX_FLAME_LENGTH = 4.5f;

    public static double getDialFraction(int notch) {
        int clamped = Math.clamp(notch, MIN_SPEED_NOTCH, MAX_SPEED_NOTCH);
        return (clamped - MIN_SPEED_NOTCH) / (double) (MAX_SPEED_NOTCH - MIN_SPEED_NOTCH);
    }

    public static double computeFuelDialMultiplier(int notch) {
        int clamped = Math.clamp(notch, MIN_SPEED_NOTCH, MAX_SPEED_NOTCH);
        if (clamped <= MID_SPEED_NOTCH) {
            return 0.20 + 0.80 * ((clamped - MIN_SPEED_NOTCH) / (double) (MID_SPEED_NOTCH - MIN_SPEED_NOTCH));
        }
        return 1.00 + 1.00 * ((clamped - MID_SPEED_NOTCH) / (double) (MAX_SPEED_NOTCH - MID_SPEED_NOTCH));
    }

    public static double computeFuelRatePerSec(int power, int notch) {
        int clampedPower = Math.clamp(power, 0, 15);
        return FUEL_RATES[clampedPower] * computeFuelDialMultiplier(notch);
    }

    public static float getFlameLength(int power, int notch) {
        int clampedPower = Math.clamp(power, 0, 15);
        if (clampedPower <= 0) return 0.0f;
        float dialScale = 0.30f + 0.70f * (float) getDialFraction(notch);
        return (clampedPower / 15.0f) * MAX_FLAME_LENGTH * dialScale;
    }

    private static final double[][] RAY_OFFSETS = new double[][] {
        { 0.0, 0.0 },
        { 0.16, 0.16 },
        { 0.16, -0.16 },
        { -0.16, 0.16 },
        { -0.16, -0.16 }
    };

    public static final float[][] FLAME_COLORS = new float[][] {
        { 0.00f, 0.00f, 0.00f },
        { 0.85f, 0.12f, 0.04f },
        { 0.92f, 0.22f, 0.05f },
        { 0.98f, 0.32f, 0.06f },
        { 1.00f, 0.42f, 0.08f },
        { 1.00f, 0.52f, 0.10f },
        { 1.00f, 0.60f, 0.12f },
        { 1.00f, 0.68f, 0.14f },
        { 1.00f, 0.74f, 0.16f },
        { 1.00f, 0.78f, 0.18f },
        { 1.00f, 0.82f, 0.22f },
        { 1.00f, 0.85f, 0.25f },
        { 1.00f, 0.88f, 0.30f },
        { 1.00f, 0.90f, 0.35f },
        { 1.00f, 0.92f, 0.42f },
        { 1.00f, 0.94f, 0.50f }
    };

    public static final float[][] CRYO_FLAME_COLORS = new float[][] {
        { 0.00f, 0.00f, 0.00f },
        { 0.30f, 0.78f, 0.98f },
        { 0.34f, 0.81f, 0.98f },
        { 0.38f, 0.84f, 0.99f },
        { 0.42f, 0.86f, 0.99f },
        { 0.46f, 0.89f, 0.99f },
        { 0.50f, 0.91f, 1.00f },
        { 0.54f, 0.93f, 1.00f },
        { 0.58f, 0.94f, 1.00f },
        { 0.62f, 0.95f, 1.00f },
        { 0.66f, 0.96f, 1.00f },
        { 0.70f, 0.97f, 1.00f },
        { 0.73f, 0.98f, 1.00f },
        { 0.76f, 0.98f, 1.00f },
        { 0.79f, 0.99f, 1.00f },
        { 0.82f, 0.99f, 1.00f }
    };

    private boolean wasTankEmpty = true;
    private int lastSyncedFluidAmount = -1;
    private boolean lastSyncedCryoFuel = false;

    private final FluidTank tank = new FluidTank(TANK_CAPACITY, SteelEngineBlockEntity::isRocketFuel) {
        @Override
        protected void onContentsChanged() {
            setChanged();
            int amount = this.getFluidAmount();
            boolean isEmptyNow = amount <= 0;
            boolean isCryoNow = isCryoFuel(this.getFluid());
            if (isEmptyNow != wasTankEmpty
                    || isCryoNow != lastSyncedCryoFuel
                    || lastSyncedFluidAmount < 0
                    || Math.abs(amount - lastSyncedFluidAmount) >= 150) {
                wasTankEmpty = isEmptyNow;
                lastSyncedCryoFuel = isCryoNow;
                lastSyncedFluidAmount = amount;
                if (level != null && !level.isClientSide()) {
                    BlockState state = getBlockState();
                    level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_ALL);
                }
            }
        }
    };

    private double fuelRemainder = 0.0;
    private boolean isRunning = false;
    private BlockPos lastMeltPos = null;
    private int meltTicks = 0;

    public float prevFlameLength = 0.0f;
    public float activeFlameLength = 0.0f;
    public float clippedFlameLength = 0.0f;
    public float deflectedLength = 0.0f;
    public boolean hasImpact = false;
    public Vec3 impactPoint = null;
    public Direction impactNormal = null;
    public Level hitLevel = null;
    public boolean hitInShipLocalSpace = false;
    public float clientPower = 0.0f;
    public long lastClientTickGameTime = -1;

    protected ScrollValueBehaviour speedLimitBehaviour;

    public SteelEngineBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.STEEL_ENGINE.get(), pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        this.speedLimitBehaviour = new SteelEngineSpeedScrollBehaviour(
                Component.translatable("block.ad_astranautics.steel_engine.speed_limit"),
                this,
                new SteelEngineSpeedValueBox()
        );
        behaviours.add(this.speedLimitBehaviour);
    }

    public static int notchToSpeedBps(int notch) {
        int clamped = Math.clamp(notch, MIN_SPEED_NOTCH, MAX_SPEED_NOTCH);
        if (clamped >= MAX_SPEED_NOTCH) {
            return UNLIMITED_SPEED_BPS;
        }
        if (clamped <= FINE_SPEED_NOTCH_MAX) {
            return clamped * SPEED_STEP;
        }
        return FINE_SPEED_NOTCH_MAX * SPEED_STEP + (clamped - FINE_SPEED_NOTCH_MAX) * COARSE_SPEED_STEP;
    }

    public static int speedBpsToNotch(int bps) {
        if (bps <= 0 || bps >= UNLIMITED_SPEED_BPS) {
            return MAX_SPEED_NOTCH;
        }
        int fineMaxBps = FINE_SPEED_NOTCH_MAX * SPEED_STEP;
        if (bps <= fineMaxBps) {
            return Math.clamp((bps + SPEED_STEP / 2) / SPEED_STEP, MIN_SPEED_NOTCH, FINE_SPEED_NOTCH_MAX);
        }
        int offset = (bps - fineMaxBps + COARSE_SPEED_STEP / 2) / COARSE_SPEED_STEP;
        return Math.clamp(FINE_SPEED_NOTCH_MAX + offset, FINE_SPEED_NOTCH_MAX + 1, MAX_SPEED_NOTCH - 1);
    }

    public int getSpeedDialNotch() {
        if (this.speedLimitBehaviour == null) {
            return MAX_SPEED_NOTCH;
        }
        return Math.clamp(this.speedLimitBehaviour.getValue(), MIN_SPEED_NOTCH, MAX_SPEED_NOTCH);
    }

    public float getEffectiveFlameLength(int power) {
        return getFlameLength(power, getSpeedDialNotch());
    }

    public int getSpeedLimitBps() {
        if (this.speedLimitBehaviour == null) {
            return UNLIMITED_SPEED_BPS;
        }
        return notchToSpeedBps(this.speedLimitBehaviour.getValue());
    }

    public void setSpeedLimitBps(int bps) {
        if (this.speedLimitBehaviour == null) return;
        this.speedLimitBehaviour.setValue(speedBpsToNotch(bps));
    }

    private static String formatSpeedValue(int notch) {
        int bps = notchToSpeedBps(notch);
        if (bps >= UNLIMITED_SPEED_BPS) {
            return Component.translatable("ad_astranautics.unit.max").getString();
        }
        return bps + " " + Component.translatable("ad_astranautics.unit.bps").getString();
    }

    private static class SteelEngineSpeedScrollBehaviour extends ScrollValueBehaviour {
        SteelEngineSpeedScrollBehaviour(Component label, SmartBlockEntity be, ValueBoxTransform slot) {
            super(label, be, slot);
            between(MIN_SPEED_NOTCH, MAX_SPEED_NOTCH);
            this.value = DEFAULT_SPEED_NOTCH;
            withFormatter(SteelEngineBlockEntity::formatSpeedValue);
        }

        @Override
        public ValueSettingsBoard createBoard(Player player, BlockHitResult hitResult) {
            return new ValueSettingsBoard(
                    this.label,
                    MAX_SPEED_NOTCH,
                    10,
                    ImmutableList.of(this.label),
                    new ValueSettingsFormatter(vs -> Component.literal(formatSpeedValue(vs.value())))
            );
        }
    }

    private static class SteelEngineSpeedValueBox extends ValueBoxTransform.Sided {
        @Override
        protected Vec3 getSouthLocation() {
            return VecHelper.voxelSpace(8.0, 8.0, 15.6);
        }

        @Override
        protected boolean isSideActive(BlockState state, Direction side) {
            return state.hasProperty(SteelEngineBlock.FACING) && side == state.getValue(SteelEngineBlock.FACING);
        }
    }

    public static boolean isCryoFuel(FluidStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        Fluid fluid = stack.getFluid();
        if (fluid == ModFluids.CRYO_FUEL.get() || fluid == ModFluids.FLOWING_CRYO_FUEL.get()) {
            return true;
        }
        ResourceLocation key = BuiltInRegistries.FLUID.getKey(fluid);
        return key != null && "ad_astra".equals(key.getNamespace()) && key.getPath().contains("cryo_fuel");
    }

    public static boolean isRocketFuel(FluidStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        if (isCryoFuel(stack)) {
            return true;
        }
        Fluid fluid = stack.getFluid();
        if (fluid == ModFluids.FUEL.get() || fluid == ModFluids.FLOWING_FUEL.get()) {
            return true;
        }
        ResourceLocation key = BuiltInRegistries.FLUID.getKey(fluid);
        if (key != null && "ad_astra".equals(key.getNamespace()) && key.getPath().contains("fuel")) {
            return true;
        }
        return false;
    }

    public boolean isRunningCryoFuel() {
        return isCryoFuel(tank.getFluid());
    }

    public FluidTank getTank() {
        return tank;
    }

    public IFluidHandler getFluidHandler(@Nullable Direction side) {
        return tank;
    }

    public boolean isRunning() {
        return isRunning;
    }

    public void setRunningState(boolean running) {
        this.isRunning = running;
    }

    public boolean isBlocked() {
        if (level == null) return false;
        Direction facing = getBlockState().getValue(SteelEngineBlock.FACING);
        Direction exhaustDir = facing.getOpposite();
        BlockPos nozzlePos = worldPosition.relative(exhaustDir);
        BlockState adj = level.getBlockState(nozzlePos);
        return !adj.isAir() && adj.blocksMotion() && (adj.isSolidRender(level, nozzlePos) || adj.isFaceSturdy(level, nozzlePos, facing));
    }

    public int getFluidAmount() {
        return tank.getFluidAmount();
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level != null) {
            tick(this.level, this.worldPosition, this.getBlockState());
        }
    }

    public void tick(Level level, BlockPos pos, BlockState state) {
        int power = state.hasProperty(SteelEngineBlock.POWER) ? state.getValue(SteelEngineBlock.POWER) : 0;
        boolean lit = state.hasProperty(SteelEngineBlock.LIT) && state.getValue(SteelEngineBlock.LIT);
        boolean hasFuel = tank.getFluidAmount() > 0;

        if (level.isClientSide()) {
            boolean active = lit || (power > 0 && (hasFuel || isRunning));
            if (FMLEnvironment.dist.isClient()) {
                SteelEngineClientHelper.clientTick(this, power, hasFuel || lit, active);
            }
        } else {
            boolean active = power > 0 && hasFuel;
            serverTick(power, hasFuel, active, state);
        }
    }

    public void updateRaycast(int power, Direction exhaustDir) {
        updateRaycast(power, exhaustDir, null);
    }

    private void updateRaycast(int power, Direction exhaustDir, @Nullable SubLevel knownContaining) {
        int notch = getSpeedDialNotch();
        float nominalLength = getFlameLength(power, notch);
        if (nominalLength <= 0.0f) {
            this.clippedFlameLength = 0.0f;
            this.hasImpact = false;
            this.impactPoint = null;
            this.impactNormal = null;
            this.hitLevel = null;
            this.hitInShipLocalSpace = false;
            this.deflectedLength = 0.0f;
            return;
        }

        Vec3 rayStartCenter = new Vec3(
            worldPosition.getX() + 0.5 + exhaustDir.getStepX() * 0.505,
            worldPosition.getY() + 0.484 + exhaustDir.getStepY() * 0.505,
            worldPosition.getZ() + 0.5 + exhaustDir.getStepZ() * 0.505
        );
        double rayReach = Math.max(0.1, nominalLength - 0.21);
        Vec3 rayEndCenter = rayStartCenter.add(
            exhaustDir.getStepX() * rayReach,
            exhaustDir.getStepY() * rayReach,
            exhaustDir.getStepZ() * rayReach
        );

        Vec3 right, up;
        if (exhaustDir.getAxis() == Direction.Axis.Y) {
            right = new Vec3(1, 0, 0);
            up = new Vec3(0, 0, 1);
        } else if (exhaustDir.getAxis() == Direction.Axis.Z) {
            right = new Vec3(1, 0, 0);
            up = new Vec3(0, 1, 0);
        } else {
            right = new Vec3(0, 0, 1);
            up = new Vec3(0, 1, 0);
        }

        double minDistance = rayReach;
        BlockHitResult bestHit = null;

        var containing = knownContaining != null ? knownContaining : resolveSubLevel();
        Level parentLevel = (containing instanceof SubLevel sl) ? sl.getLevel() : null;
        boolean parentIsSpace = parentLevel != null && SpaceUtil.isSpaceLevel(parentLevel);
        boolean skipParentClip = false;
        if (parentIsSpace) {
            SubLevelContainer slContainer = SubLevelContainer.getContainer(parentLevel);

            if (slContainer == null || slContainer.getAllSubLevels().size() <= 1) {
                skipParentClip = true;
            } else {
                Vec3 gStartCenter = Sable.HELPER.projectOutOfSubLevel(level, rayStartCenter);
                Vec3 gEndCenter = Sable.HELPER.projectOutOfSubLevel(level, rayEndCenter);
                if (gStartCenter != null && gEndCenter != null) {
                    AABB searchBox = new AABB(gStartCenter, gEndCenter).inflate(1.5);
                    boolean anyOtherNear = false;
                    for (SubLevel other : slContainer.getAllSubLevels()) {
                        if (other == null || other == containing || other.isRemoved()) continue;
                        BoundingBox3dc bb = other.boundingBox();
                        if (bb != null && bb.maxX() >= searchBox.minX && bb.minX() <= searchBox.maxX
                                && bb.maxY() >= searchBox.minY && bb.minY() <= searchBox.maxY
                                && bb.maxZ() >= searchBox.minZ && bb.minZ() <= searchBox.maxZ) {
                            anyOtherNear = true;
                            break;
                        }
                    }
                    skipParentClip = !anyOtherNear;
                }
            }
        }

        Level bestHitLevel = null;
        for (int i = 0; i < RAY_OFFSETS.length; i++) {
            double[] off = RAY_OFFSETS[i];
            Vec3 offsetVec = right.scale(off[0]).add(up.scale(off[1]));
            Vec3 rStart = rayStartCenter.add(offsetVec);
            Vec3 rEnd = rayEndCenter.add(offsetVec);

            ClipContext shipCtx = new ClipContext(
                rStart, rEnd,
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                CollisionContext.empty()
            );
            ((ClipContextExtension) shipCtx).sable$setDoNotProject(true);
            BlockHitResult hit = level.clip(shipCtx);

            if (hit.getType() != HitResult.Type.MISS) {
                if (!hit.getBlockPos().equals(worldPosition)) {
                    double dist = hit.getLocation().distanceTo(rStart);
                    if (dist < minDistance) {
                        minDistance = dist;
                        bestHit = hit;
                        bestHitLevel = level;
                    }
                }
            }

            if (parentLevel != null && !skipParentClip) {
                Vec3 gStart = Sable.HELPER.projectOutOfSubLevel(level, rStart);
                Vec3 gEnd = Sable.HELPER.projectOutOfSubLevel(level, rEnd);
                if (gStart != null && gEnd != null) {
                    ClipContext worldCtx = new ClipContext(
                        gStart, gEnd,
                        ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE,
                        CollisionContext.empty()
                    );
                    if (containing != null) {
                        ((ClipContextExtension) worldCtx).sable$setIgnoredSubLevel(containing);
                    }
                    if (parentIsSpace) {
                        ((ClipContextExtension) worldCtx).sable$setIgnoreMainLevel(true);
                    }
                    BlockHitResult gHit = parentLevel.clip(worldCtx);
                    if (gHit.getType() != HitResult.Type.MISS) {
                        double dist = gHit.getLocation().distanceTo(gStart);
                        if (dist < minDistance) {
                            minDistance = dist;
                            bestHit = gHit;
                            bestHitLevel = parentLevel;
                        }
                    }
                }
            }

            if (i == 0 && minDistance < 0.5) {
                break;
            }
        }

        if (bestHit != null && minDistance < rayReach) {

            this.clippedFlameLength = (float) (minDistance + 0.21);
            this.hasImpact = true;
            this.impactPoint = bestHit.getLocation();
            this.impactNormal = bestHit.getDirection();
            this.hitLevel = bestHitLevel != null ? bestHitLevel : level;
            this.hitInShipLocalSpace = (bestHitLevel == null || bestHitLevel == level);
            this.deflectedLength = Math.max(0.0f, nominalLength - this.clippedFlameLength);
        } else {
            this.clippedFlameLength = nominalLength;
            this.hasImpact = false;
            this.impactPoint = null;
            this.impactNormal = null;
            this.hitLevel = null;
            this.hitInShipLocalSpace = false;
            this.deflectedLength = 0.0f;
        }
    }

    private void serverTick(int power, boolean hasFuel, boolean active, BlockState state) {
        boolean litState = state.hasProperty(SteelEngineBlock.LIT) && state.getValue(SteelEngineBlock.LIT);
        if (active != this.isRunning || active != litState) {
            this.isRunning = active;
            setChanged();
            if (state.hasProperty(SteelEngineBlock.LIT)) {
                level.setBlock(worldPosition, state.setValue(SteelEngineBlock.LIT, active), Block.UPDATE_CLIENTS);
            } else {
                level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_ALL);
            }
        }

        if (!active) {
            this.lastMeltPos = null;
            this.meltTicks = 0;
            return;
        }

        double ratePerSec = computeFuelRatePerSec(power, getSpeedDialNotch());
        fuelRemainder += (ratePerSec / 20.0);
        if (fuelRemainder >= 1.0) {
            int drainAmount = (int) fuelRemainder;
            tank.drain(drainAmount, IFluidHandler.FluidAction.EXECUTE);
            fuelRemainder -= drainAmount;
            setChanged();
        }

        Direction facing = state.getValue(SteelEngineBlock.FACING);
        Direction exhaustDir = facing.getOpposite();
        SubLevel containingSubLevel = resolveSubLevel();

        updateRaycast(power, exhaustDir, containingSubLevel);

        float beamLength = this.clippedFlameLength;
        if (beamLength > 0.2f) {
            Vec3 start = new Vec3(
                worldPosition.getX() + 0.5 + exhaustDir.getStepX() * 0.30,
                worldPosition.getY() + 0.484 + exhaustDir.getStepY() * 0.30,
                worldPosition.getZ() + 0.5 + exhaustDir.getStepZ() * 0.30
            );
            Vec3 end = start.add(
                exhaustDir.getStepX() * beamLength,
                exhaustDir.getStepY() * beamLength,
                exhaustDir.getStepZ() * beamLength
            );

            AABB beamAABB = new AABB(start, end).inflate(0.40);
            Vec3 pushVec = new Vec3(exhaustDir.getStepX(), exhaustDir.getStepY(), exhaustDir.getStepZ());
            applyBeamDamage(level, beamAABB, start, end, pushVec, power);

            if (containingSubLevel != null) {
                Level parentLevel = containingSubLevel.getLevel();
                if (parentLevel != null) {
                    Vec3 gStart = Sable.HELPER.projectOutOfSubLevel(level, start);
                    Vec3 gEnd = Sable.HELPER.projectOutOfSubLevel(level, end);
                    if (gStart != null && gEnd != null) {
                        Vec3 gPush = gEnd.subtract(gStart).normalize();
                        AABB gAABB = new AABB(gStart, gEnd).inflate(0.40);
                        applyBeamDamage(parentLevel, gAABB, gStart, gEnd, gPush, power);
                    }
                }
            }
        }

        if (this.hasImpact && this.impactPoint != null && this.impactNormal != null) {
            Level targetLevel = this.hitLevel != null ? this.hitLevel : level;
            BlockPos hitPos = BlockPos.containing(this.impactPoint.subtract(
                this.impactNormal.getStepX() * 0.05,
                this.impactNormal.getStepY() * 0.05,
                this.impactNormal.getStepZ() * 0.05
            ));
            BlockState hitState = targetLevel.getBlockState(hitPos);

            BlockPos firePos = hitPos.relative(this.impactNormal);
            if (targetLevel.isEmptyBlock(firePos)) {
                if (hitState.ignitedByLava() || hitState.is(BlockTags.PLANKS)
                    || hitState.is(BlockTags.LOGS) || hitState.is(BlockTags.LEAVES)
                    || hitState.is(BlockTags.WOOL)) {
                    targetLevel.setBlockAndUpdate(firePos, Blocks.FIRE.defaultBlockState());
                }
            }

            if (power >= 14) {
                if (hitPos.equals(lastMeltPos)) {
                    meltTicks++;
                } else {
                    lastMeltPos = hitPos;
                    meltTicks = 0;
                }

                if (meltTicks >= 50) {
                    meltTicks = 0;
                    BlockState melted = null;
                    if (hitState.is(Blocks.COBBLESTONE) || hitState.is(Blocks.COBBLED_DEEPSLATE)) {
                        melted = Blocks.MAGMA_BLOCK.defaultBlockState();
                    } else if (hitState.is(Blocks.STONE_BRICKS)) {
                        melted = Blocks.CRACKED_STONE_BRICKS.defaultBlockState();
                    } else if (hitState.is(Blocks.DEEPSLATE_BRICKS)) {
                        melted = Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState();
                    } else if (hitState.is(Blocks.DEEPSLATE_TILES)) {
                        melted = Blocks.CRACKED_DEEPSLATE_TILES.defaultBlockState();
                    } else if (hitState.is(Blocks.STONE)) {
                        melted = Blocks.COBBLESTONE.defaultBlockState();
                    } else if (hitState.is(BlockTags.SAND)) {
                        melted = Blocks.GLASS.defaultBlockState();
                    } else if (hitState.is(BlockTags.ICE)) {
                        melted = Blocks.WATER.defaultBlockState();
                    }

                    if (melted != null) {
                        targetLevel.setBlockAndUpdate(hitPos, melted);
                        targetLevel.playSound(null, hitPos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.8f, 1.2f);
                    }
                }
            }
        }

        if (containingSubLevel instanceof ServerSubLevel ship && !ship.isRemoved() && ship.getLevel() != null) {
            applyThrust(ship, facing, power);
        }
    }

    @Nullable
    private SubLevel resolveSubLevel() {
        var access = Sable.HELPER.getContaining(this);
        if (access instanceof SubLevel sl) {
            return sl;
        }
        return level != null && !level.isClientSide() && level.getServer() != null
                ? PlotLifecycleHelper.resolveSubLevel(level.getServer(), worldPosition)
                : null;
    }

    public static final double ENGINE_GIMBAL_DEADZONE = 1.0;

    private static final double MAX_ENGINE_ANGULAR_SPEED = 2.5;

    private static double softTrimOffset(double offset, double deadzone) {
        double abs = Math.abs(offset);
        if (abs <= deadzone) {
            return 0.0;
        }
        return Math.copySign(abs - deadzone, offset);
    }

    public static double computeSpaceThrustEfficiency(double currentSpeedAlongAxis, double spaceTargetBps) {
        if (currentSpeedAlongAxis <= 0.0) {
            return 1.0;
        }
        double knee = Math.max(200.0, spaceTargetBps * 0.63);
        double ratio = currentSpeedAlongAxis / knee;
        double r2 = ratio * ratio;
        return 1.0 / (1.0 + r2 * r2);
    }

    public static double computeThrustAccel(int power, int speedLimitBps, double currentSpeed, double airPressure, double mass) {
        if (power <= 0) return 0.0;
        double safeMass = mass > 0.0 ? mass : 1000.0;
        double baseAccel = 15.0 + (Math.clamp(power, 0, 15) / 15.0) * 35.0;
        double accel = baseAccel;
        if (Config.isEngineConstantForceThrust()) {
            double refMass = Math.max(1.0, Config.getEngineReferenceMass());
            double maxAccel = Config.getEngineMaxAcceleration();
            accel = Math.min(baseAccel * (refMass / safeMass), maxAccel);
        }

        double vacuumBlend = Math.clamp(1.0 - Math.max(0.0, airPressure) / 0.1, 0.0, 1.0);
        if (vacuumBlend > 0.0) {
            double eff = computeSpaceThrustEfficiency(currentSpeed, Config.getEngineSpaceMaxSpeed());
            accel *= 1.0 - vacuumBlend * (1.0 - eff);
        }

        if (speedLimitBps > 0 && speedLimitBps < UNLIMITED_SPEED_BPS) {
            double governorCap = speedLimitBps * (Math.clamp(power, 0, 15) / 15.0);
            double maxDeltaVPerSec = Math.max(0.0, (governorCap - currentSpeed) / 0.05);
            accel = Math.min(accel, maxDeltaVPerSec);
        }
        return Math.max(0.0, accel);
    }

    private void applyThrust(ServerSubLevel ship, Direction facing, int power) {
        SubLevelPhysicsSystem ps = SubLevelPhysicsSystem.get(ship.getLevel());
        RigidBodyHandle handle = ps != null ? ps.getPhysicsHandle(ship) : null;
        if (handle == null) return;

        double mass = (ship.getMassTracker() != null) ? ship.getMassTracker().getMass() : 1000.0;
        if (!(mass > 0.0)) mass = 1000.0;

        Vector3d localThrustDir = new Vector3d(facing.getStepX(), facing.getStepY(), facing.getStepZ());
        Vector3d worldVelocity = handle.getLinearVelocity(new Vector3d());
        boolean inSpace = SpaceUtil.isSpaceLevel(ship.getLevel());
        if (inSpace) {
            var pos = ship.logicalPose().position();
            worldVelocity.sub(OrbitalMechanics.computeSoiVelocity(new Vec3(pos.x(), pos.y(), pos.z())));
        }
        Vector3d localVelocity = ship.logicalPose().orientation().transformInverse(worldVelocity, new Vector3d());
        double currentSpeed = localVelocity.dot(localThrustDir);

        double airPressure = inSpace
                ? 0.0
                : DimensionPhysicsData
                        .getAirPressure(ship.getLevel(), ship.logicalPose().position());

        double accel = computeThrustAccel(power, getSpeedLimitBps(), currentSpeed, airPressure, mass);
        double deltaV = accel * 0.05;
        if (deltaV <= 0.0) return;

        Vector3d impulse = new Vector3d(localThrustDir).mul(mass * deltaV);
        Vector3d torque = new Vector3d();
        double torqueMult = Config.getEngineTorqueMultiplier() * 0.4;
        if (torqueMult > 0.0 && ship.getMassTracker() != null && ship.getMassTracker().getCenterOfMass() != null) {
            Vector3dc com = ship.getMassTracker().getCenterOfMass();

            Vector3d lever = new Vector3d(
                    softTrimOffset(worldPosition.getX() + 0.5 - com.x(), ENGINE_GIMBAL_DEADZONE),
                    softTrimOffset(worldPosition.getY() + 0.5 - com.y(), ENGINE_GIMBAL_DEADZONE),
                    softTrimOffset(worldPosition.getZ() + 0.5 - com.z(), ENGINE_GIMBAL_DEADZONE)
            );
            lever.cross(impulse, torque).mul(torqueMult);
            double torqueSq = torque.lengthSquared();
            if (torqueSq > 1e-12) {
                Vector3d angVelWorld = handle.getAngularVelocity(new Vector3d());
                Vector3d localAngVel = ship.logicalPose().orientation().transformInverse(angVelWorld, new Vector3d());
                double torqueMag = Math.sqrt(torqueSq);
                Vector3d torqueAxis = new Vector3d(torque).div(torqueMag);
                double spinAlong = localAngVel.dot(torqueAxis);
                if (spinAlong >= MAX_ENGINE_ANGULAR_SPEED) {
                    torque.zero();
                } else if (spinAlong > MAX_ENGINE_ANGULAR_SPEED * 0.5) {
                    double ramp = (MAX_ENGINE_ANGULAR_SPEED - spinAlong) / (MAX_ENGINE_ANGULAR_SPEED * 0.5);
                    torque.mul(ramp);
                }
            }
        }

        ps.getPipeline().wakeUp(ship);
        ship.setLastNetworkedStopped(false);
        handle.applyLinearAndAngularImpulse(impulse, torque, true);
        if (SpaceUtil.isSpaceLevel(ship.getLevel())) {
            OrbitalMechanics.notifyExternalThrust(ship.getUniqueId(), deltaV, ship.getLevel().getGameTime());
        }
    }

    private void applyBeamDamage(Level targetLevel, AABB aabb, Vec3 beamStart, Vec3 beamEnd, Vec3 pushVec, int power) {
        List<LivingEntity> victims = targetLevel.getEntitiesOfClass(
            LivingEntity.class,
            aabb,
            e -> !e.isSpectator() && e.isAlive() && isWithinBeamRadius(e.getBoundingBox(), beamStart, beamEnd, 0.42)
        );

        float damage = 5.0f + (power / 15.0f) * 15.0f;
        double pushForce = 0.12 + (power / 15.0) * 0.25;

        for (LivingEntity victim : victims) {
            victim.hurt(targetLevel.damageSources().lava(), damage);
            victim.igniteForSeconds(4 + power);

            victim.push(
                pushVec.x * pushForce,
                pushVec.y * pushForce + 0.12,
                pushVec.z * pushForce
            );
            victim.hurtMarked = true;
        }
    }

    private static boolean isWithinBeamRadius(AABB entityBox, Vec3 segStart, Vec3 segEnd, double radius) {
        Vec3 ab = segEnd.subtract(segStart);
        double abLenSq = ab.lengthSqr();
        if (abLenSq < 1.0e-8) {
            return entityBox.inflate(radius).contains(segStart);
        }
        Vec3 center = entityBox.getCenter();
        double t = Math.clamp(center.subtract(segStart).dot(ab) / abLenSq, 0.0, 1.0);
        Vec3 closest = segStart.add(ab.scale(t));
        double expand = radius + 0.25;
        return closest.x >= entityBox.minX - expand && closest.x <= entityBox.maxX + expand
                && closest.y >= entityBox.minY - expand && closest.y <= entityBox.maxY + expand
                && closest.z >= entityBox.minZ - expand && closest.z <= entityBox.maxZ + expand;
    }

    public Vec3 getRenderWorldPosition() {
        if (FMLEnvironment.dist.isClient()) {
            return SteelEngineClientHelper.getRenderWorldPosition(this);
        }
        return worldPosition != null ? worldPosition.getCenter() : Vec3.ZERO;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && level.isClientSide() && FMLEnvironment.dist.isClient()) {
            BlockState state = getBlockState();
            int power = state.hasProperty(SteelEngineBlock.POWER) ? state.getValue(SteelEngineBlock.POWER) : 0;
            boolean lit = state.hasProperty(SteelEngineBlock.LIT) && state.getValue(SteelEngineBlock.LIT);
            if (power > 0 && (lit || isRunning || tank.getFluidAmount() > 0)) {
                SteelEngineClientHelper.clientTick(this, power, lit, true);
            }
        }
    }

    @Override
    public void invalidate() {
        super.invalidate();
        if (level != null && level.isClientSide() && FMLEnvironment.dist.isClient()) {
            SteelEngineClientHelper.onRemoved(this);
        }
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.put("Tank", tank.writeToNBT(registries, new CompoundTag()));
        tag.putDouble("FuelRemainder", fuelRemainder);
        tag.putBoolean("IsRunning", isRunning);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (!tag.contains("ScrollValue") && this.speedLimitBehaviour != null) {
            this.speedLimitBehaviour.value = DEFAULT_SPEED_NOTCH;
        }
        if (tag.contains("Tank")) {
            tank.readFromNBT(registries, tag.getCompound("Tank"));
        }
        wasTankEmpty = tank.getFluidAmount() <= 0;
        lastSyncedCryoFuel = isCryoFuel(tank.getFluid());
        lastSyncedFluidAmount = tank.getFluidAmount();
        fuelRemainder = tag.getDouble("FuelRemainder");
        isRunning = tag.getBoolean("IsRunning");
    }
}
