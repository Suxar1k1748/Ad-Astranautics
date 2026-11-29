package com.ad_astranautics.core.space;

import net.minecraft.server.level.TicketType;

import java.util.UUID;

public final class SpaceChunkStreamer {

    private SpaceChunkStreamer() {}

    public static final TicketType<UUID> SPACE_SHIP_CHUNKS = TicketType.create("ad_astranautics:space_ship_chunks", UUID::compareTo, 40);
    public static final TicketType<UUID> SPACE_PLAYER_CHUNKS = TicketType.create("ad_astranautics:space_player_chunks", UUID::compareTo, 40);
}
