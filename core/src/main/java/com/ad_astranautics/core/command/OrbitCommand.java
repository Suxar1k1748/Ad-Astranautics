package com.ad_astranautics.core.command;

import com.ad_astranautics.core.orbit.OrbitManager;
import com.ad_astranautics.core.network.OrbitSyncPayload;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import com.ad_astranautics.core.orbit.OrbitSavedData;

public class OrbitCommand {

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("orbit")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("speed")
                        .then(Commands.argument("multiplier", DoubleArgumentType.doubleArg(0.0, 10000.0))
                                .executes(context -> {
                                    double speed = DoubleArgumentType.getDouble(context, "multiplier");
                                    OrbitManager.setSpeedMultiplier(speed);
                                    OrbitSavedData.get(context.getSource().getServer().overworld()).setDirty();

                                    PacketDistributor.sendToAllPlayers(OrbitSyncPayload.create(context.getSource().getServer()));

                                    context.getSource().sendSuccess(() -> Component.literal("Orbit speed set to " + speed + "x"), true);
                                    return 1;
                                })
                        )
                )
        );
    }
}
