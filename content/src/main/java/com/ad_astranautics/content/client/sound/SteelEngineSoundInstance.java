package com.ad_astranautics.content.client.sound;

import com.ad_astranautics.content.ModBlocks.SteelEngineBlock;
import com.ad_astranautics.content.block.entity.SteelEngineBlockEntity;
import dev.ryanhcode.sable.sound.MovingSoundInstanceDelegate;
import dev.ryanhcode.sable.sound.SoundInstanceDelegated;
import earth.terrarium.adastra.common.registry.ModSoundEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public class SteelEngineSoundInstance extends AbstractTickableSoundInstance implements SoundInstanceDelegated {

    private final java.lang.ref.WeakReference<SteelEngineBlockEntity> engineRef;
    @Nullable
    private MovingSoundInstanceDelegate sableDelegate;

    public SteelEngineSoundInstance(SteelEngineBlockEntity engine) {
        super(ModSoundEvents.ROCKET.get(), SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
        this.engineRef = new java.lang.ref.WeakReference<>(engine);
        this.looping = true;
        syncLocalOrWorldPosition(engine);
        this.volume = 0.01f;
        this.pitch = 0.8f;
    }

    private void syncLocalOrWorldPosition(SteelEngineBlockEntity engine) {
        if (engine == null) return;
        BlockPos pos = engine.getBlockPos();
        if (pos != null) {
            Vec3 center = pos.getCenter();
            this.x = center.x;
            this.y = center.y;
            this.z = center.z;
        }
    }

    @Override
    public @Nullable MovingSoundInstanceDelegate getDelegate() {
        return this.sableDelegate;
    }

    @Override
    public void setDelegate(@Nullable MovingSoundInstanceDelegate delegate) {
        this.sableDelegate = delegate;
    }

    @Override
    public boolean canPlaySound() {
        return !this.isStopped() && !Minecraft.getInstance().isPaused();
    }

    @Override
    public void tick() {
        if (Minecraft.getInstance().isPaused()) {
            return;
        }
        SteelEngineBlockEntity engine = this.engineRef.get();
        if (engine == null || engine.isRemoved() || engine.getLevel() == null) {
            this.stop();
            return;
        }

        int power = 0;
        if (engine.getBlockState().hasProperty(SteelEngineBlock.POWER)) {
            power = engine.getBlockState().getValue(SteelEngineBlock.POWER);
        }
        boolean lit = engine.getBlockState().hasProperty(SteelEngineBlock.LIT) && engine.getBlockState().getValue(SteelEngineBlock.LIT);
        boolean active = power > 0 && (lit || engine.isRunning() || engine.getFluidAmount() > 0);

        if (!active) {
            this.volume = Math.max(0.0f, this.volume - 0.08f);
            if (this.volume <= 0.0f) {
                this.stop();
            }
            return;
        }

        float targetVolume = 0.15f + (power / 15.0f) * 1.85f;
        float targetPitch = 0.65f + (power / 15.0f) * 0.55f;

        this.volume += (targetVolume - this.volume) * 0.15f;
        this.pitch += (targetPitch - this.pitch) * 0.15f;

        syncLocalOrWorldPosition(engine);
    }

    public void stopPlaying() {
        this.stop();
    }
}
