package com.ad_astranautics.core.api;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

// контракт для опциональных модулей, ядро на них не ссылается и находит через аннотацию Entry
public interface AdAstranauticsModule {

    void init(IEventBus modEventBus, ModContainer modContainer);

    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.TYPE)
    @interface Entry {
        String value();
    }
}
