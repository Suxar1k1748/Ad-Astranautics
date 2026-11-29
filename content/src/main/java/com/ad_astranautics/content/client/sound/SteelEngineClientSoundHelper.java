package com.ad_astranautics.content.client.sound;

import com.ad_astranautics.content.block.entity.SteelEngineBlockEntity;
import net.minecraft.client.Minecraft;
import java.util.Map;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.WeakHashMap;

public class SteelEngineClientSoundHelper {
    private static final Map<SteelEngineBlockEntity, SteelEngineSoundInstance> ACTIVE_SOUNDS = Collections
            .synchronizedMap(new WeakHashMap<>());

    public static void updateSound(SteelEngineBlockEntity engine, boolean active) {
        if (Minecraft.getInstance().isPaused()) {
            return;
        }
        SteelEngineSoundInstance current = ACTIVE_SOUNDS.get(engine);
        if (active) {
            if (current == null || current.isStopped()) {
                SteelEngineSoundInstance newSound = new SteelEngineSoundInstance(engine);
                ACTIVE_SOUNDS.put(engine, newSound);
                Minecraft.getInstance().getSoundManager().play(newSound);
            }
        } else if (current != null && current.isStopped()) {
            ACTIVE_SOUNDS.remove(engine);
        }
    }

    public static void stopSound(SteelEngineBlockEntity engine) {
        SteelEngineSoundInstance sound = ACTIVE_SOUNDS.remove(engine);
        if (sound != null) {
            sound.stopPlaying();
            Minecraft.getInstance().getSoundManager().stop(sound);
        }
    }

    public static void clearAll() {
        var soundManager = Minecraft.getInstance().getSoundManager();
        List<SteelEngineSoundInstance> snapshot;
        synchronized (ACTIVE_SOUNDS) {
            snapshot = new ArrayList<>(ACTIVE_SOUNDS.values());
            ACTIVE_SOUNDS.clear();
        }
        for (SteelEngineSoundInstance sound : snapshot) {
            if (sound != null) {
                sound.stopPlaying();
                soundManager.stop(sound);
            }
        }
    }
}
