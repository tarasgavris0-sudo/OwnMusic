package com.ownmusic;

import net.minecraft.client.audio.ISound;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

/** Forge 1.12.2 has no mixin layer here; client tick and sound hooks use events. */
public final class ClientEventHandler {

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            OwnMusicClient.tick();
        }
    }

    @SubscribeEvent
    public void onPlaySound(PlaySoundEvent event) {
        ISound sound = event.getSound();
        if (sound != null && OwnMusicClient.shouldCancelVanillaMusic(sound)) {
            event.setResultSound(null);
        }
    }
}
