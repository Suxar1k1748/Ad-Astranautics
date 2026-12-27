package com.ad_astranautics.fixes.adastra;

import com.simibubi.create.api.contraption.BlockMovementChecks;
import com.simibubi.create.api.contraption.BlockMovementChecks.CheckResult;
import dev.simulated_team.simulated.index.SimBlockMovementChecks;
import earth.terrarium.adastra.common.blocks.FlagBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.fml.ModList;

import java.util.List;

// чтобы двублочный флаг Ad Astra собирался и двигался целиком, даже если приклеен только за одну половину
public final class FlagAssemblyCompat {

    private static boolean registered;

    private FlagAssemblyCompat() {}

    public static synchronized void register() {
        if (registered) {
            return;
        }
        registered = true;

        if (!ModList.get().isLoaded("ad_astra")) {
            return;
        }

        BlockMovementChecks.registerAttachedCheck(FlagAssemblyCompat::checkFlagHalfAttached);

        if (ModList.get().isLoaded("simulated")) {
            SimulatedCompat.register();
        }
    }

    private static CheckResult checkFlagHalfAttached(BlockState state, Level level, BlockPos pos, Direction direction) {
        Direction expected = expectedDirection(state);
        if (expected == null || direction != expected) {
            return CheckResult.PASS;
        }
        return isMatchingHalfPresent(state, level, pos.relative(expected)) ? CheckResult.SUCCESS : CheckResult.PASS;
    }

    private static Direction expectedDirection(BlockState state) {
        if (!(state.getBlock() instanceof FlagBlock) || !state.hasProperty(FlagBlock.HALF)) {
            return null;
        }
        return state.getValue(FlagBlock.HALF) == DoubleBlockHalf.LOWER ? Direction.UP : Direction.DOWN;
    }

    private static BlockPos findMatchingOtherHalf(BlockState state, Level level, BlockPos pos) {
        Direction expected = expectedDirection(state);
        if (expected == null) {
            return null;
        }
        BlockPos otherPos = pos.relative(expected);
        return isMatchingHalfPresent(state, level, otherPos) ? otherPos : null;
    }

    private static boolean isMatchingHalfPresent(BlockState state, Level level, BlockPos otherPos) {
        BlockState otherState = level.getBlockState(otherPos);
        return otherState.is(state.getBlock())
                && otherState.hasProperty(FlagBlock.HALF)
                && otherState.getValue(FlagBlock.HALF) != state.getValue(FlagBlock.HALF);
    }

    private static final class SimulatedCompat {
        private static void register() {
            SimBlockMovementChecks.registerAdditionalBlocks((state, level, pos, forced) -> {
                BlockPos otherPos = findMatchingOtherHalf(state, level, pos);
                return otherPos != null && !forced.contains(otherPos) ? List.of(otherPos) : List.of();
            });

            SimBlockMovementChecks.registerAttachedCheck((state, level, pos, offset) -> {
                Direction expected = expectedDirection(state);
                if (expected == null) {
                    return CheckResult.PASS;
                }
                if (offset.getX() != expected.getStepX()
                        || offset.getY() != expected.getStepY()
                        || offset.getZ() != expected.getStepZ()) {
                    return CheckResult.PASS;
                }
                return isMatchingHalfPresent(state, level, pos.relative(expected))
                        ? CheckResult.SUCCESS
                        : CheckResult.PASS;
            });
        }
    }
}
