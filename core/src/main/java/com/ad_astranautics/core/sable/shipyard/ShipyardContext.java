// Architectural patterns adapted from Immersive Portals.
// Copyright qouteall. Licensed under Apache License 2.0, see NOTICE.md.
package com.ad_astranautics.core.sable.shipyard;

import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Supplier;

/**
 * Потоковый контекст текущего корабля и перенаправления взаимодействий между миром и верфью.
 */
public final class ShipyardContext {

    public record Context(ServerLevel level, @Nullable BlockHitResult hitResult) {}

    public record ShipFrame(
            @Nullable ServerSubLevel ship,
            @Nullable ServerLevel gameplayLevel,
            boolean allowWeatherDelegation
    ) {}

    private static final int MAX_DELEGATION_DEPTH = 4;

    private static final ThreadLocal<Context> REDIRECT_CONTEXT = ThreadLocal.withInitial(() -> null);
    private static final ThreadLocal<Deque<ShipFrame>> SHIP_STACK = ThreadLocal.withInitial(ArrayDeque::new);
    // ограничиваем вложенность делегации верфь <-> реальный мир от циклов при взаимных коллбеках
    private static final ThreadLocal<int[]> DELEGATION_DEPTH = ThreadLocal.withInitial(() -> new int[1]);

    private ShipyardContext() {}

    @Nullable
    public static Context get() {
        return REDIRECT_CONTEXT.get();
    }

    @Nullable
    public static ServerLevel getActualLevel() {
        Context ctx = REDIRECT_CONTEXT.get();
        return ctx != null ? ctx.level() : null;
    }

    @Nullable
    public static ServerSubLevel getActiveShip() {
        ShipFrame frame = SHIP_STACK.get().peekFirst();
        if (frame != null && frame.ship() != null && !frame.ship().isRemoved()) {
            return frame.ship();
        }
        Context ctx = REDIRECT_CONTEXT.get();
        if (ctx != null && ctx.level() != null && ctx.hitResult() != null && ShipyardManager.isShipyardLevel(ctx.level())) {
            ServerSubLevel ship = ShipyardManager.resolveSubLevel(ctx.level().getServer(), ctx.hitResult().getBlockPos());
            if (ship != null && !ship.isRemoved()) {
                return ship;
            }
        }
        return null;
    }

    @Nullable
    public static ServerLevel getGameplayLevel() {
        ShipFrame frame = SHIP_STACK.get().peekFirst();
        if (frame == null) {
            return null;
        }
        return extractGameplayLevel(frame.ship(), frame.gameplayLevel());
    }

    public static boolean shouldDelegateWeather() {
        ShipFrame frame = SHIP_STACK.get().peekFirst();
        return frame != null && frame.allowWeatherDelegation();
    }

    @Nullable
    public static ServerLevel resolveGameplayLevel(@Nullable Level level) {
        return resolveGameplayLevel(level, null);
    }

    @Nullable
    public static ServerLevel resolveGameplayLevel(@Nullable Level level, @Nullable BlockPos pos) {
        if (level == null || !ShipyardManager.isShipyardLevel(level)) {
            return null;
        }
        if (pos != null && ShipyardManager.isShipyardPlot(pos)) {
            ServerSubLevel byPos = ShipyardManager.resolveSubLevel(level, pos);
            ServerLevel byPosLevel = extractGameplayLevel(byPos, null);
            if (byPosLevel != null && byPosLevel != level) {
                return byPosLevel;
            }
        }
        ServerLevel active = getGameplayLevel();
        return active != level ? active : null;
    }

    @Nullable
    public static ServerSubLevel resolveShip(@Nullable Level level, @Nullable BlockPos pos) {
        if (level != null && pos != null && ShipyardManager.isShipyardPlot(pos)) {
            ServerSubLevel byPos = ShipyardManager.resolveSubLevel(level, pos);
            if (byPos != null && !byPos.isRemoved()) {
                return byPos;
            }
        }
        return getActiveShip();
    }

    public static boolean enterDelegation() {
        int[] depth = DELEGATION_DEPTH.get();
        if (depth[0] >= MAX_DELEGATION_DEPTH) {
            return false;
        }
        depth[0]++;
        return true;
    }

    public static void exitDelegation() {
        int[] depth = DELEGATION_DEPTH.get();
        if (depth[0] > 0) {
            depth[0]--;
        }
    }

    public static boolean isDelegating() {
        return DELEGATION_DEPTH.get()[0] > 0;
    }

    public static void withShip(@Nullable ServerSubLevel ship, Runnable runnable) {
        withShipTick(ship, true, runnable);
    }

    public static <T> T withShip(@Nullable ServerSubLevel ship, Supplier<T> supplier) {
        return withShipTick(ship, true, supplier);
    }

    public static void withShipTick(@Nullable ServerSubLevel ship, boolean allowWeatherDelegation, Runnable runnable) {
        if (ship == null || ship.isRemoved()) {
            runnable.run();
            return;
        }
        Deque<ShipFrame> stack = SHIP_STACK.get();
        ServerLevel gameplay = extractGameplayLevel(ship, null);
        ShipFrame top = stack.peekFirst();
        if (top != null && top.ship() == ship && top.gameplayLevel() == gameplay && top.allowWeatherDelegation() == allowWeatherDelegation) {
            runnable.run();
            return;
        }
        stack.addFirst(new ShipFrame(ship, gameplay, allowWeatherDelegation));
        try {
            runnable.run();
        } finally {
            stack.pollFirst();
        }
    }

    public static <T> T withShipTick(@Nullable ServerSubLevel ship, boolean allowWeatherDelegation, Supplier<T> supplier) {
        if (ship == null || ship.isRemoved()) {
            return supplier.get();
        }
        Deque<ShipFrame> stack = SHIP_STACK.get();
        ServerLevel gameplay = extractGameplayLevel(ship, null);
        ShipFrame top = stack.peekFirst();
        if (top != null && top.ship() == ship && top.gameplayLevel() == gameplay && top.allowWeatherDelegation() == allowWeatherDelegation) {
            return supplier.get();
        }
        stack.addFirst(new ShipFrame(ship, gameplay, allowWeatherDelegation));
        try {
            return supplier.get();
        } finally {
            stack.pollFirst();
        }
    }

    public static void withRedirect(ServerLevel level, @Nullable BlockHitResult hitResult, Runnable runnable) {
        ServerSubLevel ship = resolveShipForRedirect(level, null, hitResult);
        withShipRedirect(level, ship, hitResult, runnable);
    }

    public static <T> T withRedirect(ServerLevel level, @Nullable BlockHitResult hitResult, Supplier<T> supplier) {
        ServerSubLevel ship = resolveShipForRedirect(level, null, hitResult);
        return withShipRedirect(level, ship, hitResult, supplier);
    }

    public static void withShipRedirect(
            ServerLevel level,
            @Nullable ServerSubLevel ship,
            @Nullable BlockHitResult hitResult,
            Runnable runnable
    ) {
        ServerSubLevel resolvedShip = resolveShipForRedirect(level, ship, hitResult);
        Context prev = REDIRECT_CONTEXT.get();
        REDIRECT_CONTEXT.set(new Context(level, hitResult));
        try {
            withShipTick(resolvedShip, true, runnable);
        } finally {
            REDIRECT_CONTEXT.set(prev);
        }
    }

    public static <T> T withShipRedirect(
            ServerLevel level,
            @Nullable ServerSubLevel ship,
            @Nullable BlockHitResult hitResult,
            Supplier<T> supplier
    ) {
        ServerSubLevel resolvedShip = resolveShipForRedirect(level, ship, hitResult);
        Context prev = REDIRECT_CONTEXT.get();
        REDIRECT_CONTEXT.set(new Context(level, hitResult));
        try {
            return withShipTick(resolvedShip, true, supplier);
        } finally {
            REDIRECT_CONTEXT.set(prev);
        }
    }

    /**
     * Восстанавливает заранее захваченный контекст верфи в отложенной задаче (например enqueueWork).
     */
    public static void withCapturedContext(
            @Nullable Context capturedContext,
            @Nullable ServerSubLevel capturedShip,
            Runnable runnable
    ) {
        if (capturedContext != null) {
            withShipRedirect(capturedContext.level(), capturedShip, capturedContext.hitResult(), runnable);
        } else if (capturedShip != null) {
            withShip(capturedShip, runnable);
        } else {
            runnable.run();
        }
    }

    public static <T> T withCapturedContext(
            @Nullable Context capturedContext,
            @Nullable ServerSubLevel capturedShip,
            Supplier<T> supplier
    ) {
        if (capturedContext != null) {
            return withShipRedirect(capturedContext.level(), capturedShip, capturedContext.hitResult(), supplier);
        }
        if (capturedShip != null) {
            return withShip(capturedShip, supplier);
        }
        return supplier.get();
    }

    @Nullable
    private static ServerSubLevel resolveShipForRedirect(
            @Nullable ServerLevel level,
            @Nullable ServerSubLevel ship,
            @Nullable BlockHitResult hitResult
    ) {
        if (ship != null && !ship.isRemoved()) {
            return ship;
        }
        if (level != null && hitResult != null && ShipyardManager.isShipyardLevel(level)) {
            ServerSubLevel resolved = ShipyardManager.resolveSubLevel(level.getServer(), hitResult.getBlockPos());
            if (resolved != null && !resolved.isRemoved()) {
                return resolved;
            }
        }
        return null;
    }

    @Nullable
    private static ServerLevel extractGameplayLevel(@Nullable ServerSubLevel ship, @Nullable ServerLevel fallback) {
        if (ship != null && !ship.isRemoved() && ship.getLevel() instanceof ServerLevel sl && !ShipyardManager.isShipyardLevel(sl)) {
            return sl;
        }
        return fallback != null && !ShipyardManager.isShipyardLevel(fallback) ? fallback : null;
    }
}
