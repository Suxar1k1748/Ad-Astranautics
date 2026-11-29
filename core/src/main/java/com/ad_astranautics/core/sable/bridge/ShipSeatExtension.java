package com.ad_astranautics.core.sable.bridge;

import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

public interface ShipSeatExtension {

    void ad_astranautics$bindToSubLevel(ServerSubLevel subLevel, BlockPos plotBlockPos);

    @Nullable
    ServerSubLevel ad_astranautics$getSubLevel();

    @Nullable
    UUID ad_astranautics$getShipUuid();

    @Nullable
    BlockPos ad_astranautics$getPlotBlockPos();

    boolean ad_astranautics$isBoundToShip();
}
