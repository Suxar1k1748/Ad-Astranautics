package com.ad_astranautics.core.util;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

public final class SafeLog {

    private static final Logger LOGGER = LoggerFactory.getLogger("AdAstranautics/Recovered");
    private static final Map<String, AtomicInteger> COUNTS = new ConcurrentHashMap<>();

    private SafeLog() {}

    public static void caught(String site, Throwable t) {
        int n = COUNTS.computeIfAbsent(site, k -> new AtomicInteger()).incrementAndGet();
        if (n == 1) {
            LOGGER.warn("[AdAstranautics] Recovered from an exception at {} (further ones are counted):", site, t);
        } else if (n % 1000 == 0) {
            LOGGER.warn("[AdAstranautics] {} exceptions so far at {}; latest: {}", n, site, t.toString());
        }
    }
}
