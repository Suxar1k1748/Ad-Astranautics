package com.ad_astranautics.core.mixin.sable;

import com.ad_astranautics.core.sable.plot.PlotGridConstants;
import com.ad_astranautics.core.util.SpaceUtil;
import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunkSection;
import dev.ryanhcode.sable.sublevel.system.ticket.PhysicsChunkTicketManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.UUID;

@Mixin(value = PhysicsChunkTicketManager.class, remap = false)
public abstract class PhysicsChunkTicketManagerMixin {

    @Unique
    private static boolean ad_astranautics$isPlotOrShipSection(ServerLevel level, SectionPos sectionPos) {
        int cx = sectionPos.x();
        int cz = sectionPos.z();
        if (PlotGridConstants.isPlotGridChunk(cx, cz)) {
            return true;
        }
        ServerSubLevelContainer container = ServerSubLevelContainer.getContainer(level);
        return container != null && container.getPlot(cx, cz) != null;
    }

    // в пустом космосе нечего грузить, без этого Sable считает корабль выгруженным и морозит физику
    @Inject(method = "isChunkLoadedEnough", at = @At("HEAD"), cancellable = true)
    private static void ad_astranautics$spaceIsAlwaysLoaded(ServerLevel level, int x, int z, CallbackInfoReturnable<Boolean> cir) {
        if (SpaceUtil.isSpaceLevel(level)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "addTicketForSection", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$cancelSpaceSectionTicket(ServerLevel level, SectionPos sectionPos, CallbackInfo ci) {
        if (SpaceUtil.isSpaceLevel(level) && !ad_astranautics$isPlotOrShipSection(level, sectionPos)) {
            ci.cancel();
        }
    }

    @Inject(method = "addSectionIfNotTracked", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$cancelSpaceSectionTrack(ServerLevel level, LevelChunkSection section, SectionPos sectionPos, PhysicsPipeline pipeline, CallbackInfo ci) {
        if (SpaceUtil.isSpaceLevel(level) && !ad_astranautics$isPlotOrShipSection(level, sectionPos)) {
            ci.cancel();
        }
    }

    @Inject(method = "inhabitChunk", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$cancelSpaceInhabitChunk(ServerLevel level, DistanceManager distanceManager, UUID subLevelId, long gameTime, long chunkLong, int x, int z, CallbackInfo ci) {
        if (SpaceUtil.isSpaceLevel(level)) {
            ci.cancel();
        }
    }
}
