package com.ad_astranautics.core.mixin.client;

import com.ad_astranautics.core.client.notice.HeightWarningScreen;
import com.ad_astranautics.core.orbit.OrbitManager;
import com.mojang.serialization.Lifecycle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.client.gui.screens.worldselection.WorldOpenFlows;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.world.level.levelgen.WorldDimensions;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.List;

@Mixin(CreateWorldScreen.class)
public abstract class CreateWorldScreenMixin extends Screen {

    @Shadow
    @Final
    private WorldCreationUiState uiState;

    @Shadow
    @Nullable
    private PackRepository tempDataPackRepository;

    protected CreateWorldScreenMixin(Component title) {
        super(title);
    }

    @Redirect(
            method = "onCreate",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/screens/worldselection/WorldOpenFlows;confirmWorldCreation(Lnet/minecraft/client/Minecraft;Lnet/minecraft/client/gui/screens/worldselection/CreateWorldScreen;Lcom/mojang/serialization/Lifecycle;Ljava/lang/Runnable;Z)V"
            )
    )
    private void ad_astranautics$confirmWithHeightCheck(
            Minecraft minecraft,
            CreateWorldScreen screen,
            Lifecycle lifecycle,
            Runnable loadWorld,
            boolean skipWarnings
    ) {
        Runnable wrappedLoad = () -> {
            WorldCreationContext ctx = this.uiState.getSettings();
            WorldDimensions.Complete baked = ctx.selectedDimensions().bake(ctx.datapackDimensions());
            List<OrbitManager.HeightWarning> warnings = ad_astranautics$evaluateCreateWarnings(baked);
            if (warnings.isEmpty()) {
                loadWorld.run();
                return;
            }
            HeightWarningScreen.openPreJoin(minecraft, warnings, decision -> {
                if (decision == HeightWarningScreen.Decision.CANCEL) {
                    OrbitManager.clearPendingPreJoinChatMessage();
                    minecraft.setScreen(this);
                    return;
                }
                OrbitManager.handlePreJoinDecision(decision == HeightWarningScreen.Decision.AUTO_ADJUST, warnings);
                loadWorld.run();
            });
        };
        WorldOpenFlows.confirmWorldCreation(minecraft, screen, lifecycle, wrappedLoad, skipWarnings);
    }

    @Unique
    private List<OrbitManager.HeightWarning> ad_astranautics$evaluateCreateWarnings(WorldDimensions.Complete baked) {
        if (this.tempDataPackRepository != null) {
            List<PackResources> packs = this.tempDataPackRepository.openAllSelected();
            try (CloseableResourceManager rm = new MultiPackResourceManager(PackType.SERVER_DATA, packs)) {
                return OrbitManager.evaluateWarningsForWorld(baked.dimensions(), rm);
            }
        }
        return OrbitManager.evaluateWarningsForStems(baked.dimensions());
    }
}
