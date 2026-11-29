package com.ad_astranautics.core.command;

import com.ad_astranautics.core.sable.shipyard.SpaceBlockSpawner;
import com.ad_astranautics.core.util.SpaceUtil;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.blocks.BlockInput;
import net.minecraft.commands.arguments.blocks.BlockStateArgument;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

public class SpaceCommands {

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext buildContext) {
        dispatcher.register(Commands.literal("spacetp")
                .requires(source -> source.hasPermission(2))
                .then(Commands.argument("x", DoubleArgumentType.doubleArg())
                        .then(Commands.argument("y_or_z", DoubleArgumentType.doubleArg())
                                .executes(context -> {
                                    double x = DoubleArgumentType.getDouble(context, "x");
                                    double z = DoubleArgumentType.getDouble(context, "y_or_z");
                                    ServerPlayer player = context.getSource().getPlayerOrException();
                                    double y = player.getY();
                                    if (!SpaceUtil.isSpaceLevel(player.serverLevel()) || y < 500.0) {
                                        y = 1000.0;
                                    }
                                    return teleportToSpace(context.getSource(), player, x, y, z);
                                })
                                .then(Commands.argument("z", DoubleArgumentType.doubleArg())
                                        .executes(context -> {
                                            double x = DoubleArgumentType.getDouble(context, "x");
                                            double y = DoubleArgumentType.getDouble(context, "y_or_z");
                                            double z = DoubleArgumentType.getDouble(context, "z");
                                            ServerPlayer player = context.getSource().getPlayerOrException();
                                            return teleportToSpace(context.getSource(), player, x, y, z);
                                        })
                                )
                        )
                )
        );

        dispatcher.register(Commands.literal("spacespawnblock")
                .requires(source -> source.hasPermission(2))
                .executes(context -> {
                    ServerPlayer player = context.getSource().getPlayerOrException();
                    return spawnPhysicalBlock(context.getSource(), player, Blocks.IRON_BLOCK.defaultBlockState());
                })
                .then(Commands.argument("block", BlockStateArgument.block(buildContext))
                        .executes(context -> {
                            ServerPlayer player = context.getSource().getPlayerOrException();
                            BlockInput blockInput = BlockStateArgument.getBlock(context, "block");
                            return spawnPhysicalBlock(context.getSource(), player, blockInput.getState());
                        })
                )
        );

        dispatcher.register(Commands.literal("spaceblock")
                .requires(source -> source.hasPermission(2))
                .executes(context -> {
                    ServerPlayer player = context.getSource().getPlayerOrException();
                    return spawnPhysicalBlock(context.getSource(), player, Blocks.IRON_BLOCK.defaultBlockState());
                })
                .then(Commands.argument("block", BlockStateArgument.block(buildContext))
                        .executes(context -> {
                            ServerPlayer player = context.getSource().getPlayerOrException();
                            BlockInput blockInput = BlockStateArgument.getBlock(context, "block");
                            return spawnPhysicalBlock(context.getSource(), player, blockInput.getState());
                        })
                )
        );

        dispatcher.register(Commands.literal("spacecoords")
                .executes(context -> {
                    ServerPlayer player = context.getSource().getPlayerOrException();
                    context.getSource().sendSuccess(() -> Component.literal(
                            String.format("§6[Ad Astranautics] §aCoordinates: §b[%.1f, %.1f, %.1f]",
                                    player.getX(), player.getY(), player.getZ())
                    ), false);
                    return 1;
                })
        );
    }

    private static int teleportToSpace(CommandSourceStack source, ServerPlayer player, double x, double y, double z) {
        MinecraftServer server = source.getServer();
        ResourceKey<Level> spaceDim = ResourceKey.create(
                Registries.DIMENSION,
                ResourceLocation.fromNamespaceAndPath("ad_astranautics", "space")
        );
        ServerLevel spaceLevel = server.getLevel(spaceDim);
        if (spaceLevel == null) {
            source.sendFailure(Component.literal("§c[Ad Astranautics] Space dimension (ad_astranautics:space) is not loaded!"));
            return 0;
        }

        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                || Math.abs(x) > SpaceUtil.SOFT_EDGE_START
                || Math.abs(y) > SpaceUtil.SOFT_EDGE_START
                || Math.abs(z) > SpaceUtil.SOFT_EDGE_START) {
            source.sendFailure(Component.literal(String.format(
                    "§c[Ad Astranautics] [%.0f, %.0f, %.0f] is invalid or beyond the edge of space (±%.0f)",
                    x, y, z, SpaceUtil.SOFT_EDGE_START)));
            return 0;
        }

        player.stopRiding();
        player.teleportTo(spaceLevel, x, y, z, player.getYRot(), player.getXRot());
        player.xo = x;
        player.yo = y;
        player.zo = z;

        source.sendSuccess(() -> Component.literal(
                String.format("§a[Ad Astranautics] Teleported to [§e%.0f, %.0f, %.0f§a]", x, y, z)
        ), true);

        return 1;
    }

    private static int spawnPhysicalBlock(CommandSourceStack source, ServerPlayer player, BlockState state) {
        ServerSubLevel subLevel = SpaceBlockSpawner.spawnPhysicsBlock(player, state);
        if (subLevel == null) {
            source.sendFailure(Component.literal("§c[Ad Astranautics] Failed to spawn physical block. Ensure shipyard dimension is loaded!"));
            return 0;
        }

        String blockName = state.getBlock().getName().getString();
        boolean inSpace = SpaceUtil.isSpaceLevel(player.serverLevel());
        source.sendSuccess(() -> Component.literal(
                String.format("§a[Ad Astranautics] Physical block §e%s §aspawned with Sable physics%s!",
                        blockName, inSpace ? " in outer space" : "")
        ), true);

        return 1;
    }
}
