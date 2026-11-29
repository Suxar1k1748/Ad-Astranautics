package com.ad_astranautics.fixes.sable;

import com.ad_astranautics.core.sable.shipyard.ShipyardContext;
import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.function.Function;

/**
 * Общие хелперы для межмерного разрешения блоков, партнёров и контекста верфи.
 */
public final class CrossDimBlockHelper {

    private CrossDimBlockHelper() {}

    /**
     * Определяет, в каком измерении (верфь или обычный мир) находится блок {@code pos}.
     */
    public static Level resolveBlockLevel(@Nullable ServerPlayer player, Level fallbackLevel, BlockPos pos) {
        if (player == null || pos == null) {
            return fallbackLevel;
        }
        MinecraftServer server = player.getServer();
        ServerLevel playerLevel = player.serverLevel();
        if (server != null && (ShipyardManager.isStoredInShipyard(playerLevel, pos) || ShipyardManager.isShipyardPlot(pos))) {
            ServerLevel shipyard = ShipyardManager.getShipyardLevel(server);
            if (shipyard != null) {
                return shipyard;
            }
        }
        return fallbackLevel;
    }

    public static boolean isLoaded(@Nullable ServerPlayer player, Level level, BlockPos pos, Function<Level, Boolean> original) {
        Level target = resolveBlockLevel(player, level, pos);
        return original.apply(target);
    }

    @Nullable
    public static BlockEntity getBlockEntity(@Nullable ServerPlayer player, Level level, BlockPos pos, Function<Level, BlockEntity> original) {
        Level target = resolveBlockLevel(player, level, pos);
        return original.apply(target);
    }

    /**
     * Запускает обработчик взаимодействия под активным контекстом корабля в верфи.
     */
    public static void withBlockContext(@Nullable ServerPlayer player, Level fallbackLevel, BlockPos pos, Runnable action) {
        Level resolved = resolveBlockLevel(player, fallbackLevel, pos);
        if (resolved instanceof ServerLevel serverTarget && player != null && serverTarget != player.serverLevel()) {
            ServerSubLevel ship = ShipyardManager.resolveSubLevel(serverTarget, pos);
            ShipyardContext.withShipRedirect(serverTarget, ship, null, action);
        } else {
            action.run();
        }
    }

    @Nullable
    public static SubLevel resolveContainingSubLevel(@Nullable BlockEntity be) {
        if (be == null || be.getLevel() == null) {
            return null;
        }
        return ShipyardManager.resolveAnySubLevel(be.getLevel(), be.getBlockPos());
    }

    @Nullable
    public static Level resolveGameplayLevel(@Nullable Level level, @Nullable BlockPos pos) {
        SubLevel sub = ShipyardManager.resolveAnySubLevel(level, pos);
        if (sub != null && sub.getLevel() != null) {
            return sub.getLevel();
        }
        return level;
    }

    @Nullable
    public static Level resolveGameplayLevel(@Nullable BlockEntity be) {
        if (be == null) {
            return null;
        }
        return resolveGameplayLevel(be.getLevel(), be.getBlockPos());
    }

    @Nullable
    public static Level resolvePartnerLevel(@Nullable BlockEntity self, @Nullable BlockPos partnerPos) {
        if (self == null || partnerPos == null || self.getLevel() == null) {
            return null;
        }
        Level selfLevel = self.getLevel();
        if (!(selfLevel instanceof ServerLevel serverLevel) || serverLevel.getServer() == null) {
            return selfLevel;
        }
        MinecraftServer server = serverLevel.getServer();
        if (ShipyardManager.isShipyardLevel(serverLevel)) {
            if (ShipyardManager.isShipyardPlot(partnerPos)) {
                return serverLevel;
            }
            SubLevel mySub = resolveContainingSubLevel(self);
            if (mySub != null && mySub.getLevel() != null) {
                return mySub.getLevel();
            }
            return selfLevel;
        }
        if (ShipyardManager.isShipyardPlot(partnerPos)) {
            ServerSubLevel partnerShip = ShipyardManager.resolveSubLevel(server, partnerPos);
            if (partnerShip != null && partnerShip.getLevel() == serverLevel) {
                ServerLevel shipyard = ShipyardManager.getShipyardLevel(server);
                if (shipyard != null) {
                    return shipyard;
                }
            }
        }
        return selfLevel;
    }

    @Nullable
    public static <T extends BlockEntity> T resolvePartnerBlockEntity(
            @Nullable BlockEntity self,
            @Nullable BlockPos partnerPos,
            Class<T> partnerClass
    ) {
        Level targetLevel = resolvePartnerLevel(self, partnerPos);
        if (targetLevel == null || partnerPos == null) {
            return null;
        }
        BlockEntity be = targetLevel.getBlockEntity(partnerPos);
        return partnerClass.isInstance(be) ? partnerClass.cast(be) : null;
    }
}
