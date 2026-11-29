package com.ad_astranautics.content;

import com.ad_astranautics.core.AdAstranauticsConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;
import com.ad_astranautics.content.block.entity.ModBlockEntities;
import com.ad_astranautics.content.block.entity.SteelEngineBlockEntity;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.fluids.FluidUtil;

public class ModBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(AdAstranauticsConstants.MODID);

    public static final DeferredBlock<Block> STEEL_ENGINE = BLOCKS.register("steel_engine",
            () -> new SteelEngineBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).requiresCorrectToolForDrops().strength(5.0F, 6.0F).noOcclusion().lightLevel(SteelEngineBlock::getLightEmission)));

    public static class SteelEngineBlock extends Block implements EntityBlock {
        public static final DirectionProperty FACING = BlockStateProperties.FACING;
        public static final IntegerProperty POWER = BlockStateProperties.POWER;
        public static final BooleanProperty LIT = BlockStateProperties.LIT;

        public static Direction placementFacing(BlockPlaceContext context) {
            Direction look = context.getNearestLookingDirection();
            boolean sneaking = context.getPlayer() != null && context.getPlayer().isSecondaryUseActive();
            return sneaking ? look.getOpposite() : look;
        }

        public static int getLightEmission(BlockState state) {
            if (!state.hasProperty(POWER) || !state.hasProperty(LIT) || !state.getValue(LIT)) {
                return 0;
            }
            int power = state.getValue(POWER);
            if (power <= 0) return 0;
            return 4;
        }

        private static final VoxelShape SHAPE_NORTH = Shapes.or(
                Block.box(2.5, 2.25, 0.0, 13.5, 13.25, 4.0),
                Block.box(3.5, 3.25, 4.0, 12.5, 12.25, 10.0),
                Block.box(2.5, 2.25, 10.0, 13.5, 13.25, 16.0)
        );
        private static final VoxelShape SHAPE_SOUTH = Shapes.or(
                Block.box(2.5, 2.25, 12.0, 13.5, 13.25, 16.0),
                Block.box(3.5, 3.25, 6.0, 12.5, 12.25, 12.0),
                Block.box(2.5, 2.25, 0.0, 13.5, 13.25, 6.0)
        );
        private static final VoxelShape SHAPE_EAST = Shapes.or(
                Block.box(12.0, 2.25, 2.5, 16.0, 13.25, 13.5),
                Block.box(6.0, 3.25, 3.5, 12.0, 12.25, 12.5),
                Block.box(0.0, 2.25, 2.5, 6.0, 13.25, 13.5)
        );
        private static final VoxelShape SHAPE_WEST = Shapes.or(
                Block.box(0.0, 2.25, 2.5, 4.0, 13.25, 13.5),
                Block.box(4.0, 3.25, 3.5, 10.0, 12.25, 12.5),
                Block.box(10.0, 2.25, 2.5, 16.0, 13.25, 13.5)
        );
        private static final VoxelShape SHAPE_UP = Shapes.or(
                Block.box(2.5, 12.0, 2.25, 13.5, 16.0, 13.25),
                Block.box(3.5, 6.0, 3.25, 12.5, 12.0, 12.25),
                Block.box(2.5, 0.0, 2.25, 13.5, 6.0, 13.25)
        );
        private static final VoxelShape SHAPE_DOWN = Shapes.or(
                Block.box(2.5, 0.0, 2.75, 13.5, 4.0, 13.75),
                Block.box(3.5, 4.0, 3.75, 12.5, 10.0, 12.75),
                Block.box(2.5, 10.0, 2.75, 13.5, 16.0, 13.75)
        );

        public SteelEngineBlock(Properties properties) {
            super(properties);
            this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(POWER, 0).setValue(LIT, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(FACING, POWER, LIT);
        }

        @Override
        protected BlockState rotate(BlockState state, Rotation rotation) {
            return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
        }

        @Override
        protected BlockState mirror(BlockState state, Mirror mirror) {
            return state.rotate(mirror.getRotation(state.getValue(FACING)));
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            int signal = context.getLevel().getBestNeighborSignal(context.getClickedPos());
            return this.defaultBlockState()
                    .setValue(FACING, placementFacing(context))
                    .setValue(POWER, signal)
                    .setValue(LIT, false);
        }

        @Override
        protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighborBlock, BlockPos neighborPos, boolean movedByPiston) {
            super.neighborChanged(state, level, pos, neighborBlock, neighborPos, movedByPiston);
            if (!level.isClientSide()) {
                int bestSignal = level.getBestNeighborSignal(pos);
                boolean lit = false;
                if (level.getBlockEntity(pos) instanceof SteelEngineBlockEntity engine) {
                    lit = engine.isRunning();
                }
                if (state.getValue(POWER) != bestSignal || state.getValue(LIT) != lit) {
                    level.setBlock(pos, state.setValue(POWER, bestSignal).setValue(LIT, lit), Block.UPDATE_ALL);
                }
            }
        }

        @Override
        protected ItemInteractionResult useItemOn(
                ItemStack stack,
                BlockState state,
                Level level,
                BlockPos pos,
                Player player,
                InteractionHand hand,
                BlockHitResult hitResult
        ) {
            if (stack.isEmpty()) {
                return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            }
            if (FluidUtil.getFluidHandler(stack).isEmpty()) {
                return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
            }
            if (level.isClientSide) {
                return ItemInteractionResult.SUCCESS;
            }
            boolean success = FluidUtil.interactWithFluidHandler(player, hand, level, pos, hitResult.getDirection());
            return success
                    ? ItemInteractionResult.SUCCESS
                    : ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        }

        @Override
        public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            Direction facing = state.getValue(FACING);
            return switch (facing) {
                case NORTH -> SHAPE_NORTH;
                case SOUTH -> SHAPE_SOUTH;
                case EAST -> SHAPE_EAST;
                case WEST -> SHAPE_WEST;
                case UP -> SHAPE_UP;
                case DOWN -> SHAPE_DOWN;
            };
        }

        @org.jetbrains.annotations.Nullable
        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new SteelEngineBlockEntity(pos, state);
        }

        @org.jetbrains.annotations.Nullable
        @Override
        public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
                Level level,
                BlockState state,
                BlockEntityType<T> type
        ) {
            if (type != ModBlockEntities.STEEL_ENGINE.get()) return null;
            return (lvl, pos, st, be) -> {
                if (be instanceof SteelEngineBlockEntity engine) {
                    engine.tick();
                }
            };
        }
    }
}
