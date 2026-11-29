package com.ad_astranautics.fixes.adastra.flag;

import com.ad_astranautics.core.flag.FlagWaypointManager;
import earth.terrarium.adastra.common.blockentities.flag.FlagBlockEntity;
import earth.terrarium.adastra.common.blocks.FlagBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.block.state.BlockState;

import java.util.UUID;

public final class AdAstraFlagSupport {

    private AdAstraFlagSupport() {}

    public static void registerServerLookup() {
        FlagWaypointManager.registerServerFlagLookup(AdAstraFlagSupport::inspect);
    }

    public static FlagWaypointManager.FlagBlockInfo inspect(ServerLevel level, BlockPos upperPos) {
        BlockState state = level.getBlockState(upperPos);
        if (!(state.getBlock() instanceof FlagBlock)) {
            return new FlagWaypointManager.FlagBlockInfo(false, null, "", "", 0xFFFFFF);
        }
        String blockId = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        int colorRgb = FlagColorHelper.resolveColorRgb(state.getBlock());
        UUID ownerId = null;
        String ownerName = "";
        if (level.getBlockEntity(upperPos) instanceof FlagBlockEntity flagBe) {
            ResolvableProfile profile = flagBe.getOwner();
            if (profile != null) {
                ownerId = profile.id().orElse(null);
                ownerName = profile.name().orElse("");
            }
        }
        return new FlagWaypointManager.FlagBlockInfo(true, ownerId, ownerName, blockId, colorRgb);
    }
}
