package com.ad_astranautics.core.space;

import net.minecraft.server.level.TicketType;

import java.util.UUID;

public final class SpaceChunkStreamer {

    private SpaceChunkStreamer() {}

    public static final TicketType<UUID> SPACE_SHIP_CHUNKS = TicketType.create("ad_astranautics:space_ship_chunks", UUID::compareTo, 40);
    public static final TicketType<UUID> SPACE_PLAYER_CHUNKS = TicketType.create("ad_astranautics:space_player_chunks", UUID::compareTo, 40);
    // обновляется каждые 10 тиков, чтобы ракета-миссия тикала даже без игроков рядом
    public static final TicketType<UUID> ORBITAL_MISSION_CHUNKS = TicketType.create("ad_astranautics:orbital_mission_chunks", UUID::compareTo, 100);
}
