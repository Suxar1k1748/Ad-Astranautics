package com.ad_astranautics.core.sable.bridge;

import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;

// контекст корабля для менюшек на верфи, чтобы работала проверка дистанции stillValid
public interface ShipyardMenuExtension {
    void ad_astranautics$setShipContext(ServerSubLevel subLevel, BlockPos pos);
    ServerSubLevel ad_astranautics$getSubLevel();
    BlockPos ad_astranautics$getShipBlockPos();
}
