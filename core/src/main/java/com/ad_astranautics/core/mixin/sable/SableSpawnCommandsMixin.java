package com.ad_astranautics.core.mixin.sable;

import com.ad_astranautics.core.sable.shipyard.ShipyardStructureSpawner;
import com.ad_astranautics.core.sable.shipyard.SpaceBlockSpawner;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.Suggestions;
import dev.ryanhcode.sable.command.SableSpawnCommands;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.util.SchematicLoader;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import com.ad_astranautics.core.sable.shipyard.ShipyardManager;

@Mixin(value = SableSpawnCommands.class, remap = false)
public abstract class SableSpawnCommandsMixin {

    private static final SuggestionProvider<CommandSourceStack> SUGGEST_ALL_STRUCTURES = (ctx, builder) -> {
        ServerLevel level = ctx.getSource().getLevel();
        Set<ResourceLocation> ids = new LinkedHashSet<>();
        ids.add(ShipyardStructureSpawner.AD_ASTRA_SPACE_STATION);
        level.getStructureManager().listTemplates().forEach(ids::add);

        return SchematicLoader.getSchematics(ctx.getSource().getServer()).thenCompose(schematics -> {
            for (ResourceLocation rl : schematics) {
                String path = rl.getPath();
                if (path.startsWith("schematics/") && path.endsWith(".nbt")) {
                    String trimmed = path.substring("schematics/".length(), path.length() - ".nbt".length());
                    ids.add(ResourceLocation.fromNamespaceAndPath(rl.getNamespace(), trimmed));
                }
            }
            SharedSuggestionProvider.suggestResource(ids, builder);
            return builder.buildFuture();
        });
    };

    @Redirect(
            method = "register",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/brigadier/builder/RequiredArgumentBuilder;suggests(Lcom/mojang/brigadier/suggestion/SuggestionProvider;)Lcom/mojang/brigadier/builder/RequiredArgumentBuilder;"
            )
    )
    private static RequiredArgumentBuilder<CommandSourceStack, ?> ad_astranautics$suggestStructuresInSchematic(
            RequiredArgumentBuilder<CommandSourceStack, ?> builder,
            SuggestionProvider<CommandSourceStack> original
    ) {
        return builder.suggests((ctx, suggestionsBuilder) -> {
            CompletableFuture<Suggestions> base = original.getSuggestions(ctx, suggestionsBuilder);
            return base.thenApply(ignored -> {
                String remaining = suggestionsBuilder.getRemaining().toLowerCase(Locale.ROOT);
                String[] extra = {"space_station", "\"ad_astra:space_station\""};
                for (String s : extra) {
                    if (s.toLowerCase(Locale.ROOT).startsWith(remaining)
                            || s.replace("\"", "").toLowerCase(Locale.ROOT).startsWith(remaining)) {
                        suggestionsBuilder.suggest(s);
                    }
                }
                return suggestionsBuilder.build();
            });
        });
    }

    @Inject(method = "register", at = @At("TAIL"))
    private static void ad_astranautics$registerStructureCommands(
            LiteralArgumentBuilder<CommandSourceStack> parent,
            CommandBuildContext context,
            CallbackInfo ci
    ) {
        LiteralArgumentBuilder<CommandSourceStack> structureCmd = Commands.literal("structure")
                .then(Commands.argument("structure", ResourceLocationArgument.id())
                        .suggests(SUGGEST_ALL_STRUCTURES)
                        .executes(ctx -> spawnById(ctx, ResourceLocationArgument.getId(ctx, "structure"), null))
                        .then(Commands.argument("name", StringArgumentType.string())
                                .executes(ctx -> spawnById(
                                        ctx,
                                        ResourceLocationArgument.getId(ctx, "structure"),
                                        StringArgumentType.getString(ctx, "name")
                                ))));

        LiteralArgumentBuilder<CommandSourceStack> stationCmd = Commands.literal("space_station")
                .executes(ctx -> spawnById(ctx, ShipyardStructureSpawner.AD_ASTRA_SPACE_STATION, null))
                .then(Commands.argument("name", StringArgumentType.string())
                        .executes(ctx -> spawnById(
                                ctx,
                                ShipyardStructureSpawner.AD_ASTRA_SPACE_STATION,
                                StringArgumentType.getString(ctx, "name")
                        )));

        parent.then(Commands.literal("spawn")
                .then(structureCmd)
                .then(stationCmd));
    }

    @Inject(method = "spawnBlock", at = @At("HEAD"), cancellable = true)
    private static void ad_astranautics$spawnBlockInShipyard(
            CommandContext<CommandSourceStack> ctx,
            BlockState blockState,
            String customName,
            CallbackInfoReturnable<Integer> cir
    ) {
        CommandSourceStack source = ctx.getSource();
        ServerLevel level = source.getLevel();
        if (ShipyardManager.getShipyardLevel(level.getServer()) == null) {
            return;
        }
        ServerSubLevel subLevel = SpaceBlockSpawner.spawnPhysicsBlock(level, source.getPosition(), blockState);
        if (subLevel == null) {
            source.sendFailure(Component.literal("Failed to spawn physical block"));
            cir.setReturnValue(0);
            return;
        }
        if (customName != null && !customName.isBlank()) {
            subLevel.setName(customName);
        }
        source.sendSuccess(() -> Component.translatable("commands.sable.spawn.success", blockState.getBlock().getName()), true);
        cir.setReturnValue(1);
    }

    @Inject(method = "executeSpawnSchematicCommand", at = @At("HEAD"), cancellable = true)
    private static void ad_astranautics$spawnSchematicCenteredAndPhysical(
            CommandContext<CommandSourceStack> ctx,
            CallbackInfoReturnable<Integer> cir
    ) {
        CommandSourceStack source = ctx.getSource();
        ServerLevel level = source.getLevel();
        String name = StringArgumentType.getString(ctx, "name");
        StructureTemplate template = ShipyardStructureSpawner.resolveByCommandName(level, name);
        if (template == null) {
            source.sendFailure(Component.translatable("commands.sable.place_schematic.failure"));
            cir.setReturnValue(0);
            return;
        }
        cir.setReturnValue(finishSpawn(source, level, template, name));
    }

    private static int spawnById(CommandContext<CommandSourceStack> ctx, ResourceLocation id, String customName) {
        CommandSourceStack source = ctx.getSource();
        ServerLevel level = source.getLevel();
        StructureTemplate template = ShipyardStructureSpawner.resolveStructureTemplate(level, id);
        if (template == null) {
            source.sendFailure(Component.literal("Couldn't find structure: " + id));
            return 0;
        }
        String label = (customName != null && !customName.isBlank()) ? customName : id.getPath();
        return finishSpawn(source, level, template, label);
    }

    private static int finishSpawn(
            CommandSourceStack source,
            ServerLevel level,
            StructureTemplate template,
            String name
    ) {
        ServerSubLevel subLevel = ShipyardStructureSpawner.spawnStructure(level, template, source.getPosition(), name);
        if (subLevel == null) {
            source.sendFailure(Component.literal("Failed to spawn physical structure '" + name + "'"));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("commands.sable.place_schematic.success"), true);
        return 1;
    }
}
