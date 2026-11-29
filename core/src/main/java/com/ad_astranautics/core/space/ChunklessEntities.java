package com.ad_astranautics.core.space;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

// в космосе нет пустых чанков, а без них ванильные секции сущностей не тикают ни на сервере, ни на клиенте
// поэтому в space все секции принудительно считаются тикающими через миксины и AllChunks без создания чанков в памяти
public final class ChunklessEntities {

    private ChunklessEntities() {}

    public interface ServerManager {
        void ad_astranautics$tickWithoutChunks();
    }

    public interface ClientManager {
        void ad_astranautics$tickWithoutChunks();
    }

    public static final class AllChunks extends LongOpenHashSet {
        @Override
        public boolean contains(long k) {
            return true;
        }
    }
}
