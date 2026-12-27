package com.ad_astranautics.core.flag;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.UUID;

public final class FlagWaypointCommand {

    private FlagWaypointCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(
                Commands.literal("flagwaypoint")
                        .then(Commands.literal("accept")
                                .then(Commands.argument("id", StringArgumentType.word())
                                        .executes(ctx -> {
                                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                                            UUID id = parseUuid(ctx.getSource(), StringArgumentType.getString(ctx, "id"));
                                            if (id == null) return 0;
                                            return FlagWaypointManager.acceptInvite(player, id) ? 1 : 0;
                                        })
                                )
                        )
                        .then(Commands.literal("remove")
                                .then(Commands.argument("id", StringArgumentType.word())
                                        .executes(ctx -> {
                                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                                            UUID id = parseUuid(ctx.getSource(), StringArgumentType.getString(ctx, "id"));
                                            if (id == null) return 0;
                                            return FlagWaypointManager.removeViewerWaypoint(player, id) ? 1 : 0;
                                        })
                                )
                        )
                        .then(Commands.literal("list")
                                .executes(ctx -> {
                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                    List<FlagWaypointView> list = FlagWaypointManager.getVisibleWaypoints(player);
                                    if (list.isEmpty()) {
                                        ctx.getSource().sendSuccess(
                                                () -> Component.translatable("ad_astranautics.flag_waypoint.list_empty")
                                                        .withStyle(ChatFormatting.GRAY),
                                                false
                                        );
                                        return 0;
                                    }
                                    ctx.getSource().sendSuccess(
                                            () -> Component.translatable("ad_astranautics.flag_waypoint.list_header", list.size())
                                                    .withStyle(ChatFormatting.GOLD),
                                            false
                                    );
                                    for (FlagWaypointView view : list) {
                                        Component line = Component.literal("• ")
                                                .append(FlagWaypointManager.displayNameComponent(view.name()))
                                                .withStyle(s -> s.withColor(TextColor.fromRgb(view.colorRgb())))
                                                .append(Component.literal(" (" + view.dim().location().getPath() + ", ")
                                                        .withStyle(ChatFormatting.GRAY))
                                                .append(FlagWaypointPresets.formatPresetLabel(view.maxDistance())
                                                        .copy().withStyle(ChatFormatting.AQUA))
                                                .append(Component.literal(")").withStyle(ChatFormatting.GRAY));
                                        ctx.getSource().sendSuccess(() -> line, false);
                                    }
                                    return list.size();
                                })
                        )
        );
    }

    private static UUID parseUuid(CommandSourceStack source, String raw) {
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException e) {
            source.sendFailure(Component.translatable("ad_astranautics.flag_waypoint.invite_missing"));
            return null;
        }
    }
}
