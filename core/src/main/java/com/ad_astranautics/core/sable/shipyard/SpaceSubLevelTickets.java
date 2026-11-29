package com.ad_astranautics.core.sable.shipyard;

import com.ad_astranautics.core.AdAstranauticsConstants;
import com.ad_astranautics.core.util.SpaceUtil;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.ticket.SubLevelLoadingTicketType;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Unit;
import org.jetbrains.annotations.Nullable;

/**
 * Реестр и помощник для персистентных тикетов загрузки кораблей в космосе.
 * Нужен, чтобы Sable сохранял указатели и поднимал космо-корабли через {@code loadForceLoadedSubLevels()}.
 */
public final class SpaceSubLevelTickets {

    public static final SubLevelLoadingTicketType<Unit> SPACE_PERSISTENT = SubLevelLoadingTicketType.create(
            ResourceLocation.fromNamespaceAndPath(AdAstranauticsConstants.MODID, "space_persistent"),
            Unit.CODEC
    );

    private SpaceSubLevelTickets() {
    }

    /** Гарантирует раннюю регистрацию типа тикета до загрузки любых миров. */
    public static void init() {
    }

    public static boolean ensurePersistent(@Nullable ServerLevel level, @Nullable ServerSubLevel subLevel) {
        if (level == null || subLevel == null || subLevel.isRemoved() || !SpaceUtil.isSpaceLevel(level)) {
            return false;
        }
        ServerSubLevelContainer container = ServerSubLevelContainer.getContainer(level);
        if (container == null) {
            return false;
        }
        return container.addForceLoadTicket(subLevel, SPACE_PERSISTENT, Unit.INSTANCE);
    }

    public static boolean clearPersistent(@Nullable ServerLevel level, @Nullable ServerSubLevel subLevel) {
        if (level == null || subLevel == null) {
            return false;
        }
        ServerSubLevelContainer container = ServerSubLevelContainer.getContainer(level);
        if (container == null) {
            return false;
        }
        return container.removeForceLoadTicket(subLevel, SPACE_PERSISTENT, Unit.INSTANCE);
    }
}
