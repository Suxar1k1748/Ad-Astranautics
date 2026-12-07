package com.ad_astranautics.core.world;

import net.minecraft.server.level.ServerLevel;

// помечает DistanceManager космоса еще в конструкторе до первого тика
public interface SpaceDistanceManagerDuck {

    void ad_astranautics$markSpaceIfNeeded(ServerLevel level);

    boolean ad_astranautics$isSpace();

    void ad_astranautics$purgeStaleTickets();

    int ad_astranautics$getTicketChunkCount();

    int ad_astranautics$getForcedTicketChunkCount();
}
