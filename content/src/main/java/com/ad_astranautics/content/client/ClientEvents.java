package com.ad_astranautics.content.client;

import com.ad_astranautics.core.AdAstranauticsConstants;
import com.ad_astranautics.content.ModBlocks.SteelEngineBlock;
import com.ad_astranautics.content.block.entity.ModBlockEntities;
import com.ad_astranautics.content.block.entity.SteelEngineBlockEntity;
import com.ad_astranautics.content.client.render.SteelEngineRenderer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

import java.util.Set;
import com.ad_astranautics.content.client.render.HeatDistortionHelper;
import com.ad_astranautics.content.client.sound.SteelEngineClientSoundHelper;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

@EventBusSubscriber(modid = AdAstranauticsConstants.MODID, value = Dist.CLIENT)
public class ClientEvents {

    public static final Set<SteelEngineBlockEntity> CLIENT_ACTIVE_ENGINES =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(ModBlockEntities.STEEL_ENGINE.get(), SteelEngineRenderer::new);
    }

    @SubscribeEvent
    public static void onRenderFramePre(RenderFrameEvent.Pre event) {
        HeatDistortionHelper.onNewFrame();
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(true);
            SteelEngineRenderer.renderActiveFlames(event.getCamera(), partialTick);
        }
    }

    @SubscribeEvent
    public static void onClientLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        CLIENT_ACTIVE_ENGINES.clear();
        SteelEngineClientSoundHelper.clearAll();
        HeatDistortionHelper.release();
    }

    @SubscribeEvent
    public static void onClientLoggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
        CLIENT_ACTIVE_ENGINES.clear();
        SteelEngineClientSoundHelper.clearAll();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide() && event.getLevel() == Minecraft.getInstance().level) {
            CLIENT_ACTIVE_ENGINES.clear();
            SteelEngineClientSoundHelper.clearAll();
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            CLIENT_ACTIVE_ENGINES.clear();
            SteelEngineClientSoundHelper.clearAll();
            return;
        }
        if (mc.isPaused()) {
            return;
        }

        List<SteelEngineBlockEntity> snapshot;
        synchronized (CLIENT_ACTIVE_ENGINES) {
            snapshot = new ArrayList<>(CLIENT_ACTIVE_ENGINES);
        }
        for (SteelEngineBlockEntity engine : snapshot) {
            if (engine.isRemoved() || engine.getLevel() == null) {
                CLIENT_ACTIVE_ENGINES.remove(engine);
                SteelEngineClientSoundHelper.stopSound(engine);
                continue;
            }

            int power = 0;
            if (engine.getBlockState().hasProperty(SteelEngineBlock.POWER)) {
                power = engine.getBlockState().getValue(SteelEngineBlock.POWER);
            }
            boolean lit = engine.getBlockState().hasProperty(SteelEngineBlock.LIT) && engine.getBlockState().getValue(SteelEngineBlock.LIT);
            boolean active = power > 0 && (lit || engine.isRunning() || engine.getFluidAmount() > 0);

            if (!active) {
                CLIENT_ACTIVE_ENGINES.remove(engine);
                SteelEngineClientSoundHelper.stopSound(engine);
                continue;
            }

            ClientSubLevel csl = Sable.HELPER.getContainingClient(engine.getBlockPos());
            if (csl != null) {
                SteelEngineClientHelper.clientTick(engine, power, lit, active);
            }
            SteelEngineClientSoundHelper.updateSound(engine, true);
        }
    }

    @SubscribeEvent
    public static void onComputeCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (CLIENT_ACTIVE_ENGINES.isEmpty()) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.isPaused()) return;
        ClientLevel currentLevel = mc.level;
        if (currentLevel == null) {
            CLIENT_ACTIVE_ENGINES.clear();
            return;
        }

        Vec3 camPos = event.getCamera().getPosition();
        float maxShake = 0.0f;

        synchronized (CLIENT_ACTIVE_ENGINES) {
            var it = CLIENT_ACTIVE_ENGINES.iterator();
            while (it.hasNext()) {
                SteelEngineBlockEntity engine = it.next();
                if (engine.isRemoved() || engine.getLevel() == null) {
                    it.remove();
                    continue;
                }

                Vec3 enginePos = null;
                ClientSubLevel csl = Sable.HELPER.getContainingClient(engine.getBlockPos());
                if (csl != null && csl.getLevel() == currentLevel) {
                    enginePos = SteelEngineClientHelper.getRenderWorldPosition(engine, (float) event.getPartialTick());
                } else if (engine.getLevel() == currentLevel) {
                    enginePos = engine.getBlockPos().getCenter();
                } else {
                    Vec3 localCenter = engine.getBlockPos().getCenter();
                    Vec3 projected = Sable.HELPER.projectOutOfSubLevel(engine.getLevel(), localCenter);
                    if (projected != null) {
                        enginePos = projected;
                    }
                }

                if (enginePos == null) {
                    continue;
                }

                int power = 0;
                if (engine.getBlockState().hasProperty(SteelEngineBlock.POWER)) {
                    power = engine.getBlockState().getValue(SteelEngineBlock.POWER);
                }
                boolean lit = engine.getBlockState().hasProperty(SteelEngineBlock.LIT) && engine.getBlockState().getValue(SteelEngineBlock.LIT);
                boolean active = power > 0 && (lit || engine.isRunning() || engine.getFluidAmount() > 0);
                if (power < 5 || engine.isBlocked() || !active) {
                    continue;
                }

                double dist = camPos.distanceTo(enginePos);

                double maxDist;
                float minStrength;
                float maxStrength;
                float rangeFraction;

                if (power <= 8) {

                    maxDist = 3.0;
                    minStrength = 0.05f;
                    maxStrength = 0.12f;
                    rangeFraction = (power - 5) / 3.0f;
                } else if (power <= 12) {

                    maxDist = 4.5;
                    minStrength = 0.14f;
                    maxStrength = 0.24f;
                    rangeFraction = (power - 9) / 3.0f;
                } else {

                    maxDist = 6.5;
                    minStrength = 0.26f;
                    maxStrength = 0.40f;
                    rangeFraction = (power - 13) / 2.0f;
                }

                if (dist <= maxDist) {
                    float distFalloff = (float) (1.0 - (dist / maxDist));
                    float strength = minStrength + rangeFraction * (maxStrength - minStrength);
                    float shake = strength * distFalloff;
                    if (shake > maxShake) {
                        maxShake = shake;
                    }
                }
            }
        }

        if (maxShake > 0.001f) {
            double time = ((currentLevel.getGameTime() % 2400L) + event.getPartialTick()) * 3.0;
            float shakeYaw = (float) (Math.sin(time * 29.0) * Math.cos(time * 17.0)) * maxShake * 0.65f;
            float shakePitch = (float) (Math.cos(time * 31.0) * Math.sin(time * 19.0)) * maxShake * 0.65f;
            float shakeRoll = (float) (Math.sin(time * 23.0)) * maxShake * 0.40f;

            event.setYaw(event.getYaw() + shakeYaw);
            event.setPitch(event.getPitch() + shakePitch);
            event.setRoll(event.getRoll() + shakeRoll);
        }
    }
}
