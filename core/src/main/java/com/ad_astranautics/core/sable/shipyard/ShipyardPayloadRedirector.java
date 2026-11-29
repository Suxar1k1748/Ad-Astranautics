package com.ad_astranautics.core.sable.shipyard;

import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Автоматически извлекает координаты плота (BlockPos / BlockHitResult) из входящих CustomPacketPayload
 * по паттерну пакетного редиректа Immersive Portals.
 */
public final class ShipyardPayloadRedirector {

    public record RedirectTarget(
            ServerLevel shipyard,
            ServerSubLevel ship,
            @Nullable BlockHitResult hitResult
    ) {}

    private static final MethodHandle[] EMPTY = new MethodHandle[0];
    private static final ConcurrentHashMap<Class<?>, MethodHandle[]> EXTRACTOR_CACHE = new ConcurrentHashMap<>();

    private ShipyardPayloadRedirector() {}

    @Nullable
    public static RedirectTarget resolve(@Nullable ServerPlayer player, @Nullable CustomPacketPayload payload) {
        if (player == null || payload == null) {
            return null;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return null;
        }
        ServerLevel shipyard = ShipyardManager.getShipyardLevel(server);
        if (shipyard == null) {
            return null;
        }

        MethodHandle[] getters = EXTRACTOR_CACHE.computeIfAbsent(payload.getClass(), ShipyardPayloadRedirector::buildExtractors);
        if (getters.length == 0) {
            return null;
        }

        BlockHitResult hit = null;
        BlockPos plotPos = null;
        for (MethodHandle getter : getters) {
            try {
                Object value = getter.invoke(payload);
                if (value instanceof BlockHitResult bhr) {
                    BlockPos pos = bhr.getBlockPos();
                    if (ShipyardManager.isShipyardPlot(pos)) {
                        hit = bhr;
                        plotPos = pos;
                        break;
                    }
                } else if (value instanceof BlockPos pos && plotPos == null && ShipyardManager.isShipyardPlot(pos)) {
                    plotPos = pos;
                }
            } catch (Throwable ignored) {
            }
        }
        if (plotPos == null) {
            return null;
        }
        ServerSubLevel ship = ShipyardManager.resolveSubLevel(server, plotPos);
        if (ship == null || ship.isRemoved()) {
            return null;
        }
        return new RedirectTarget(shipyard, ship, hit);
    }

    private static MethodHandle[] buildExtractors(Class<?> payloadClass) {
        MethodHandles.Lookup lookup = MethodHandles.lookup();
        List<MethodHandle> hits = new ArrayList<>(2);
        List<MethodHandle> positions = new ArrayList<>(2);
        for (Class<?> c = payloadClass; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field field : c.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) {
                    continue;
                }
                Class<?> type = field.getType();
                boolean isHit = BlockHitResult.class.isAssignableFrom(type);
                boolean isPos = !isHit && BlockPos.class.isAssignableFrom(type);
                if (!isHit && !isPos) {
                    continue;
                }
                if (!field.trySetAccessible()) {
                    continue;
                }
                try {
                    MethodHandle handle = lookup.unreflectGetter(field);
                    if (isHit) {
                        hits.add(handle);
                    } else {
                        positions.add(handle);
                    }
                } catch (IllegalAccessException ignored) {
                }
            }
        }
        if (hits.isEmpty() && positions.isEmpty()) {
            return EMPTY;
        }
        hits.addAll(positions);
        return hits.toArray(EMPTY);
    }
}
