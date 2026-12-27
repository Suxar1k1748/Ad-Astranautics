package com.ad_astranautics.core.flag;

import com.ad_astranautics.core.AdAstranauticsConstants;
import com.ad_astranautics.core.network.OpenFlagWaypointS2CPayload;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelObserver;
import dev.ryanhcode.sable.neoforge.event.ForgeSableSubLevelContainerReadyEvent;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import earth.terrarium.adastra.common.blocks.FlagBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.UUID;

@EventBusSubscriber(modid = AdAstranauticsConstants.MODID)
public final class FlagWaypointEvents {

    private FlagWaypointEvents() {}

    @SubscribeEvent
    public static void onSubLevelContainerReady(ForgeSableSubLevelContainerReadyEvent event) {
        if (!(event.getLevel() instanceof ServerLevel serverLevel)) {
            return;
        }
        SubLevelContainer container = event.getContainer();
        if (container == null) {
            return;
        }
        container.addObserver(new SubLevelObserver() {
            @Override
            public void onSubLevelRemoved(SubLevel subLevel, SubLevelRemovalReason reason) {
                if (reason == SubLevelRemovalReason.REMOVED && subLevel instanceof ServerSubLevel ssl) {
                    FlagWaypointManager.onSubLevelPermanentlyRemoved(serverLevel.getServer(), ssl);
                }
            }
        });
    }

    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (!event.getEntity().isShiftKeyDown()) return;
        ItemStack stack = event.getItemStack();
        if (!FlagItemData.isFlagStack(stack)) return;

        if (event.getEntity() instanceof ServerPlayer serverPlayer) {
            sendOpenItemScreen(serverPlayer, stack, event.getHand());
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!event.getEntity().isShiftKeyDown()) return;
        ItemStack stack = event.getItemStack();
        if (!FlagItemData.isFlagStack(stack)) return;

        if (event.getEntity() instanceof ServerPlayer serverPlayer) {
            sendOpenItemScreen(serverPlayer, stack, event.getHand());
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
    }

    @SubscribeEvent
    public static void onBlockPlaced(BlockEvent.EntityPlaceEvent event) {
        if (event.isCanceled()) return;
        BlockState placed = event.getPlacedBlock();
        if (!(placed.getBlock() instanceof FlagBlock)) return;
        if (!(event.getLevel() instanceof ServerLevel serverLevel)) return;
        if (!(event.getEntity() instanceof ServerPlayer player)) return;

        ItemStack usedStack = resolvePlacedFlagStack(player, placed);
        if (usedStack.isEmpty()) return;

        FlagItemData.FlagConfig cfg = FlagItemData.readFromStack(usedStack);
        if (!cfg.configured()) return;

        BlockPos pos = event.getPos();
        BlockPos upperPos = placed.getValue(FlagBlock.HALF) == DoubleBlockHalf.LOWER ? pos.above() : pos;
        if (!(serverLevel.getBlockState(upperPos).getBlock() instanceof FlagBlock)) return;

        String blockId = BuiltInRegistries.BLOCK.getKey(placed.getBlock()).toString();
        int colorRgb = FlagColorHelper.resolveColorRgb(placed.getBlock());
        FlagWaypointManager.saveFromClient(
                player,
                serverLevel.dimension(),
                upperPos,
                blockId,
                colorRgb,
                cfg.name(),
                cfg.maxDistance(),
                false,
                cfg.visibleDimensions()
        );
    }

    private static ItemStack resolvePlacedFlagStack(ServerPlayer player, BlockState placed) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack s = player.getItemInHand(hand);
            if (FlagItemData.isFlagStack(s)
                    && s.getItem() instanceof BlockItem bi
                    && bi.getBlock() == placed.getBlock()) {
                return s;
            }
        }
        return ItemStack.EMPTY;
    }

    private static void sendOpenItemScreen(ServerPlayer player, ItemStack stack, InteractionHand hand) {
        FlagItemData.FlagConfig cfg = FlagItemData.readFromStack(stack);
        String blockId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        int colorRgb = (stack.getItem() instanceof BlockItem bi)
                ? FlagColorHelper.resolveColorRgb(bi.getBlock())
                : 0xFFFFFF;
        PacketDistributor.sendToPlayer(player, new OpenFlagWaypointS2CPayload(
                new UUID(0L, 0L),
                player.level().dimension(),
                BlockPos.ZERO,
                blockId,
                colorRgb,
                cfg.name(),
                cfg.maxDistance(),
                cfg.configured(),
                false,
                true,
                hand.ordinal(),
                FlagWaypointPresets.collectServerDimensions(player.server),
                cfg.visibleDimensions()
        ));
    }
}
