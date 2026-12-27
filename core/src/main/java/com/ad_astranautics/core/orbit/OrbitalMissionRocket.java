package com.ad_astranautics.core.orbit;

import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

public interface OrbitalMissionRocket {

    boolean ad_astranautics$isOrbitalMission();

    void ad_astranautics$startOrbitalMission(
            ItemStack flagStack,
            @Nullable UUID ownerId,
            String ownerName,
            String originDimension
    );

    ItemStack ad_astranautics$getMissionFlag();

    @Nullable
    UUID ad_astranautics$getMissionOwnerId();

    String ad_astranautics$getMissionOwnerName();

    String ad_astranautics$getOriginDimension();

    boolean ad_astranautics$isSpaceArrivalPhase();

    void ad_astranautics$beginSpaceArrival(double targetY, int totalTicks);

    int ad_astranautics$getSpaceArrivalTicks();

    void ad_astranautics$setSpaceArrivalTicks(int ticks);

    double ad_astranautics$getArrivalTargetY();
}
